import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Random;
import java.util.Vector;
import javax.microedition.media.Manager;
import javax.microedition.media.Player;
import javax.microedition.media.PlayerListener;
import javax.microedition.media.control.VolumeControl;
import javax.microedition.rms.RecordStore;

/**
 * Odtwarzanie (MMAPI) i kolejka. Wszystkie blokujace operacje na Playerze
 * wykonuje wlasny watek - interfejs nigdy nie czeka.
 */
final class Engine implements PlayerListener, Runnable {
    static final int IDLE = 0, LOADING = 1, PLAYING = 2, PAUSED = 3;

    static Track[] q = new Track[0];   // kolejka w kolejnosci zrodlowej
    static int[] order = new int[0];   // pozycja odtwarzania -> indeks w q
    static int pos = -1;
    static boolean shuffle;
    static int repeat;                 // 0 brak, 1 wszystko, 2 jeden
    static int volume = 70;
    static volatile int state = IDLE;
    static volatile long durMs = -1;
    static volatile String error;
    static volatile int changeCount;   // rosnie przy kazdej zmianie utworu
    static int lastDir;                // +1 nastepny, -1 poprzedni, 0 skok

    private static long baseMs, baseWall;
    private static long listenMs, listenStart;
    private static long resumeMs;      // pozycja do wznowienia po starcie aplikacji
    private static boolean interrupted;
    private static int failCount;

    private static Player player;
    private static VolumeControl vol;
    private static final Engine I = new Engine();
    private static final Vector cmds = new Vector();
    private static Thread thread;
    private static final Random rnd = new Random();

    private static final int C_PLAY = 1, C_TOGGLE = 2, C_SEEK = 3, C_END = 4, C_NEXT = 5, C_PREV = 6,
                             C_RESUME = 7, C_STOP = 8, C_ERRNEXT = 9, C_DETACH = 10;

    static void start() {
        if (thread != null) return;
        shuffle = Settings.shuffle;
        repeat = Settings.repeat;
        volume = Settings.volume;
        thread = new Thread(I);
        thread.start();
    }

    // ------------------------------------------------------------ API dla UI
    static Track current() {
        if (pos < 0 || pos >= order.length) return null;
        return q[order[pos]];
    }

    /** Utwor wzgledem biezacego (dla karuzeli okladek). */
    static Track at(int off) {
        int n = order.length;
        if (n == 0 || pos < 0) return null;
        int p = pos + off;
        if (p < 0 || p >= n) {
            if (repeat != 1 || n < 2) return null;
            p = ((p % n) + n) % n;
        }
        return q[order[p]];
    }

    static int count() {
        return order.length;
    }

    static Track atPos(int p) {
        return q[order[p]];
    }

    static long posMs() {
        long v = baseMs;
        if (state == PLAYING) v += System.currentTimeMillis() - baseWall;
        if (durMs > 0 && v > durMs) v = durMs;
        return v < 0 ? 0 : v;
    }

    static synchronized void setQueue(Track[] tracks, int start, boolean shuffleNow) {
        q = tracks;
        if (shuffleNow) shuffle = true;
        order = new int[tracks.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        if (shuffle) shuffleOrder(start < 0 ? rnd.nextInt(order.length) : start);
        else pos = start < 0 ? 0 : start;
        lastDir = 0;
        post(C_PLAY, pos);
    }

    static void playPos(int p) {
        lastDir = p == pos + 1 ? 1 : (p == pos - 1 ? -1 : 0);
        post(C_PLAY, p);
    }

    static void toggle() { post(C_TOGGLE, 0); }

    /**
     * Zwalnia plik biezacego utworu (np. przed zapisem tagow). Zwraca true, jesli gral -
     * wtedy po zapisie wystarczy toggle(), zeby wznowic od tego samego miejsca.
     */
    static boolean detach(Track t) {
        if (current() != t || player == null) return false;
        boolean was = state == PLAYING;
        post(C_DETACH, 0);
        for (int i = 0; i < 60 && player != null; i++) {
            try { Thread.sleep(50); } catch (InterruptedException e) { }
        }
        return was;
    }
    static void next() { post(C_NEXT, 0); }
    static void prev() { post(C_PREV, 0); }
    static void seekTo(long ms) { post(C_SEEK, (int) ms); }

    static void setVolume(int v) {
        if (v < 0) v = 0;
        if (v > 100) v = 100;
        volume = v;
        Settings.volume = v;
        applyVolume();
    }

    /** W trybie glosnosci systemowej odtwarzacz gra na 100%, a o glosnosci decyduje tylko telefon. */
    static void applyVolume() {
        try { if (vol != null) vol.setLevel(Settings.sysVolume ? 100 : volume); } catch (Throwable t) { }
    }

    static synchronized void setShuffle(boolean on) {
        if (on == shuffle || order.length == 0) { shuffle = on; return; }
        int cur = pos >= 0 && pos < order.length ? order[pos] : 0;
        shuffle = on;
        if (on) {
            shuffleOrder(cur);
        } else {
            for (int i = 0; i < order.length; i++) order[i] = i;
            pos = cur;
        }
        Settings.shuffle = on;
        changeCount++;
    }

    static void setRepeat(int r) {
        repeat = r;
        Settings.repeat = r;
    }

    /** Ustawia kolejnosc losowa z wybranym utworem na poczatku. */
    private static void shuffleOrder(int first) {
        int n = order.length;
        for (int i = 0; i < n; i++) order[i] = i;
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = order[i]; order[i] = order[j]; order[j] = t;
        }
        for (int i = 0; i < n; i++) {
            if (order[i] == first) {
                int t = order[0]; order[0] = order[i]; order[i] = t;
                break;
            }
        }
        pos = 0;
    }

    private static void post(int c, int arg) {
        synchronized (cmds) {
            // kolejne "dalej"/"wstecz" sie kumuluja, ale zbedne przewijania nie
            if (c == C_SEEK) {
                for (int i = cmds.size() - 1; i >= 0; i--) {
                    int[] x = (int[]) cmds.elementAt(i);
                    if (x[0] == C_SEEK) cmds.removeElementAt(i);
                }
            }
            cmds.addElement(new int[] { c, arg });
            cmds.notify();
        }
    }

    // ------------------------------------------------------------ watek
    public void run() {
        while (true) {
            int[] c = null;
            synchronized (cmds) {
                if (cmds.size() == 0) {
                    try { cmds.wait(state == PLAYING ? 1500 : 0); } catch (InterruptedException e) { }
                }
                if (cmds.size() > 0) {
                    c = (int[]) cmds.elementAt(0);
                    cmds.removeElementAt(0);
                }
            }
            try {
                if (c == null) {
                    resync();
                    continue;
                }
                exec(c[0], c[1]);
            } catch (Throwable t) {
                error = t.toString();
            }
            UI.wake();
        }
    }

    private static void resync() {
        Player p = player;
        if (p != null && state == PLAYING) {
            try {
                long t = p.getMediaTime();
                if (t >= 0) {
                    baseMs = t / 1000;
                    baseWall = System.currentTimeMillis();
                }
            } catch (Throwable e) { }
        }
        if (Stats.dirty) Stats.save();
    }

    private static void exec(int c, int arg) {
        switch (c) {
            case C_PLAY:
                load(arg, true, 0);
                break;
            case C_TOGGLE:
                if (state == PLAYING) {
                    pause();
                } else if (state == PAUSED && player != null) {
                    resume();
                } else if (order.length > 0) {
                    load(pos < 0 ? 0 : pos, true, resumeMs);
                    resumeMs = 0;
                }
                break;
            case C_SEEK:
                if (player == null) {
                    if (order.length > 0) load(pos < 0 ? 0 : pos, false, arg);
                    break;
                }
                try {
                    long ms = arg;
                    if (ms < 0) ms = 0;
                    if (durMs > 0 && ms > durMs - 500) ms = durMs - 500;
                    player.setMediaTime(ms * 1000);
                    baseMs = ms;
                    baseWall = System.currentTimeMillis();
                } catch (Throwable t) { }
                break;
            case C_NEXT:
            case C_ERRNEXT:
                if (order.length == 0) break;
                if (pos + 1 < order.length) { lastDir = 1; load(pos + 1, c == C_ERRNEXT || state != PAUSED, 0); }
                else if (repeat == 1 || c == C_NEXT) { lastDir = 1; load(0, c == C_ERRNEXT || state != PAUSED, 0); }
                break;
            case C_PREV:
                if (order.length == 0) break;
                if (posMs() > 3000 && player != null) {
                    exec(C_SEEK, 0);
                } else if (pos > 0) {
                    lastDir = -1;
                    load(pos - 1, state != PAUSED, 0);
                } else if (repeat == 1) {
                    lastDir = -1;
                    load(order.length - 1, state != PAUSED, 0);
                } else {
                    exec(C_SEEK, 0);
                }
                break;
            case C_END:
                finishListen();
                if (repeat == 2) {
                    lastDir = 0;
                    load(pos, true, 0);
                } else if (pos + 1 < order.length) {
                    lastDir = 1;
                    load(pos + 1, true, 0);
                } else if (repeat == 1 && order.length > 0) {
                    lastDir = 1;
                    load(0, true, 0);
                } else {
                    closePlayer();
                    state = IDLE;
                    baseMs = 0;
                }
                break;
            case C_RESUME:
                if (interrupted && state == PAUSED) resume();
                interrupted = false;
                break;
            case C_DETACH: {
                long p = posMs();
                finishListen();
                closePlayer();
                resumeMs = p;
                baseMs = p;
                state = IDLE;
                break;
            }
            case C_STOP:
                finishListen();
                closePlayer();
                state = IDLE;
                break;
        }
    }

    private static void load(int p, boolean play, long startMs) {
        if (p < 0 || p >= order.length) return;
        finishListen();
        closePlayer();
        pos = p;
        changeCount++;
        state = LOADING;
        error = null;
        durMs = -1;
        baseMs = startMs;
        UI.wake();
        Track t = q[order[p]];
        try {
            Player pl = create(t.path());
            pl.addPlayerListener(I);
            pl.realize();
            pl.prefetch();
            player = pl;
            Eq.attach(pl);
            try {
                vol = (VolumeControl) pl.getControl("VolumeControl");
                applyVolume();
            } catch (Throwable e) { vol = null; }
            long d = pl.getDuration();
            if (d > 0) {
                durMs = d / 1000;
                if (Math.abs(t.dur - durMs) > 1000) { t.dur = (int) durMs; Library.dirty = true; }
            } else if (t.dur > 0) {
                durMs = t.dur;
            }
            if (startMs > 0) {
                try { pl.setMediaTime(startMs * 1000); } catch (Throwable e) { }
            }
            baseMs = startMs;
            if (play) {
                pl.start();
                Eq.applyAfterStart();
                state = PLAYING;
                baseWall = System.currentTimeMillis();
                listenStart = baseWall;
            } else {
                state = PAUSED;
            }
            failCount = 0;
        } catch (Throwable e) {
            closePlayer();
            state = PAUSED;
            error = "Nie mo\u017Cna odtworzy\u0107: " + t.file;
            if (play && ++failCount < 5 && order.length > 1) post(C_ERRNEXT, 0);
        }
    }

    private static Player create(String path) throws Exception {
        try {
            return Manager.createPlayer(Files.url(path));
        } catch (Exception e) {
            return Manager.createPlayer(Files.altUrl(path));
        }
    }

    private static void pause() {
        try {
            player.stop();
        } catch (Throwable t) { }
        baseMs = posMs();
        long now = System.currentTimeMillis();
        listenMs += now - listenStart;
        state = PAUSED;
    }

    private static void resume() {
        try {
            player.start();
            Eq.applyAfterStart();
            state = PLAYING;
            baseWall = System.currentTimeMillis();
            listenStart = baseWall;
        } catch (Throwable t) {
            // player mogl zostac zwolniony (np. po rozmowie) - zaladuj ponownie
            load(pos, true, baseMs);
        }
    }

    private static void finishListen() {
        Track t = current();
        if (state == PLAYING) listenMs += System.currentTimeMillis() - listenStart;
        if (t != null && listenMs > 0) Stats.record(t, listenMs, durMs > 0 ? durMs : t.dur);
        listenMs = 0;
    }

    private static void closePlayer() {
        Player p = player;
        player = null;
        vol = null;
        Eq.detach();
        if (p != null) {
            try { p.removePlayerListener(I); } catch (Throwable t) { }
            try { p.stop(); } catch (Throwable t) { }
            try { p.close(); } catch (Throwable t) { }
        }
    }

    public void playerUpdate(Player p, String ev, Object data) {
        if (p != player) return;
        HeadsetWatch.playerEvent(ev, data);
        if (ev == PlayerListener.END_OF_MEDIA || END_OF_MEDIA.equals(ev)) {
            post(C_END, 0);
        } else if (DEVICE_UNAVAILABLE.equals(ev)) {
            if (state == PLAYING) {
                baseMs = posMs();
                listenMs += System.currentTimeMillis() - listenStart;
                state = PAUSED;
                interrupted = true;
            }
        } else if (DEVICE_AVAILABLE.equals(ev)) {
            post(C_RESUME, 0);
        } else if (ERROR.equals(ev)) {
            error = "B\u0142\u0105d odtwarzania";
            post(C_ERRNEXT, 0);
        } else if (DURATION_UPDATED.equals(ev)) {
            try {
                long d = p.getDuration();
                if (d > 0) durMs = d / 1000;
            } catch (Throwable t) { }
        } else if (STOPPED.equals(ev)) {
            // zatrzymany przez system (np. inna aplikacja) - nie przez nas
            if (state == PLAYING) {
                baseMs = posMs();
                listenMs += System.currentTimeMillis() - listenStart;
                state = PAUSED;
            }
        }
        UI.wake();
    }

    // ------------------------------------------------------------ stan kolejki
    static void shutdown() {
        finishListen();
        saveState();
        closePlayer();
        Stats.save();
        if (Library.dirty) Library.save();
    }

    static void saveState() {
        RecordStore rs = null;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            int n = Math.min(q.length, 2000);
            o.writeInt(1);
            o.writeInt(n);
            for (int i = 0; i < n; i++) o.writeInt(q[i].key);
            boolean ordOk = order.length == n;
            o.writeBoolean(ordOk);
            if (ordOk) for (int i = 0; i < n; i++) o.writeShort(order[i]);
            o.writeInt(pos);
            o.writeLong(state == IDLE ? 0 : posMs());
            o.flush();
            byte[] b = bo.toByteArray();
            rs = RecordStore.openRecordStore("ap_queue", true);
            if (rs.getNumRecords() == 0) rs.addRecord(b, 0, b.length);
            else rs.setRecord(1, b, 0, b.length);
        } catch (Throwable t) {
        } finally {
            if (rs != null) try { rs.closeRecordStore(); } catch (Throwable t) { }
        }
    }

    /** Przywraca kolejke z poprzedniego uruchomienia (bez odtwarzania). */
    static void restoreState() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore("ap_queue", false);
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(rs.getRecord(1)));
            if (in.readInt() != 1) return;
            int n = in.readInt();
            Track[] t = new Track[n];
            int[] map = new int[n];
            int m = 0;
            for (int i = 0; i < n; i++) {
                Track x = Library.find(in.readInt());
                map[i] = x == null ? -1 : m;
                if (x != null) t[m++] = x;
            }
            boolean ordOk = in.readBoolean();
            int[] ord = new int[m];
            if (ordOk) {
                int k = 0;
                for (int i = 0; i < n; i++) {
                    int v = in.readShort();
                    if (v >= 0 && v < n && map[v] >= 0 && k < m) ord[k++] = map[v];
                }
                if (k != m) ordOk = false;
            }
            int p = in.readInt();
            long ms = in.readLong();
            if (m == 0) return;
            Track[] qq = new Track[m];
            System.arraycopy(t, 0, qq, 0, m);
            if (!ordOk) for (int i = 0; i < m; i++) ord[i] = i;
            if (p < 0 || p >= m) { p = 0; ms = 0; }
            q = qq;
            order = ord;
            pos = p;
            resumeMs = ms;
            baseMs = ms;
            state = IDLE;
            changeCount++;
        } catch (Throwable t) {
        } finally {
            if (rs != null) try { rs.closeRecordStore(); } catch (Throwable t) { }
        }
    }
}
