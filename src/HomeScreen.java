import java.util.Calendar;
import java.util.Date;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/** Ekran glowny: karta "teraz gra" + menu. */
final class HomeScreen extends ListScreen {
    private static final int I_NOW = 0, I_ALBUMS = 1, I_ARTISTS = 2, I_TRACKS = 3, I_SHUFFLE = 4,
                             I_QUEUE = 5, I_WRAPPED = 6, I_SETTINGS = 7, I_SCAN = 8;
    private int[] items = new int[0];
    private int libVer = -1, cnt = -1;

    HomeScreen() {
        title = "AeroPlayer";
    }

    private void rebuild() {
        libVer = Library.version;
        cnt = Engine.count();
        int[] t = new int[9];
        int n = 0;
        if (Library.tracks.length == 0) {
            t[n++] = I_SCAN;
            t[n++] = I_SETTINGS;
        } else {
            if (cnt > 0) t[n++] = I_NOW;
            t[n++] = I_ALBUMS;
            t[n++] = I_ARTISTS;
            t[n++] = I_TRACKS;
            t[n++] = I_SHUFFLE;
            if (cnt > 0) t[n++] = I_QUEUE;
            t[n++] = I_WRAPPED;
            t[n++] = I_SETTINGS;
        }
        int old = sel < items.length ? items[sel] : -1;
        items = new int[n];
        System.arraycopy(t, 0, items, 0, n);
        sel = 0;
        for (int i = 0; i < n; i++) if (items[i] == old) sel = i;
    }

    void shown() {
        if (libVer != Library.version || cnt != Engine.count()) rebuild();
    }

    int count() {
        if (libVer != Library.version || cnt != Engine.count()) rebuild();
        return items.length;
    }

    boolean thumbs() { return false; }

    String label(int i) {
        switch (items[i]) {
            case I_NOW: return "Teraz odtwarzane";
            case I_ALBUMS: return "Albumy";
            case I_ARTISTS: return "Wykonawcy";
            case I_TRACKS: return "Wszystkie utwory";
            case I_SHUFFLE: return "Losowo wszystko";
            case I_QUEUE: return "Kolejka";
            case I_WRAPPED: return "Twoje podsumowanie";
            case I_SETTINGS: return "Ustawienia";
            case I_SCAN: return "Skanuj kart\u0119 pami\u0119ci";
        }
        return "";
    }

    String right(int i) {
        switch (items[i]) {
            case I_ALBUMS: return Integer.toString(Library.albums.length);
            case I_ARTISTS: return Integer.toString(Library.artists.length);
            case I_TRACKS: return Integer.toString(Library.tracks.length);
            case I_QUEUE: return Integer.toString(Engine.count());
        }
        return null;
    }

    int icon(int i) {
        switch (items[i]) {
            case I_NOW: return Icons.NOW;
            case I_ALBUMS: return Icons.ALBUM;
            case I_ARTISTS: return Icons.ARTIST;
            case I_TRACKS: return Icons.NOTE;
            case I_SHUFFLE: return Icons.SHUFFLE;
            case I_QUEUE: return Icons.QUEUE;
            case I_WRAPPED: return Icons.STATS;
            case I_SETTINGS: return Icons.GEAR;
            case I_SCAN: return Icons.SCAN;
        }
        return -1;
    }

    void select(int i) {
        switch (items[i]) {
            case I_NOW: ui.openNowPlaying(); break;
            case I_ALBUMS: ui.push(new AlbumGridScreen()); break;
            case I_ARTISTS: ui.push(new ArtistsScreen()); break;
            case I_TRACKS: ui.push(new TracksScreen("Wszystkie utwory", Library.tracks, true)); break;
            case I_SHUFFLE:
                if (Library.tracks.length > 0) {
                    Engine.setQueue(Library.tracks, -1, true);
                    ui.openNowPlaying();
                }
                break;
            case I_QUEUE: ui.push(new QueueScreen()); break;
            case I_WRAPPED: ui.push(new WrappedScreen()); break;
            case I_SETTINGS: ui.push(new SettingsScreen()); break;
            case I_SCAN: ui.push(new ScanScreen(false)); break;
        }
    }

    String leftSoft() { return "Ukryj"; }
    void leftAction() { ui.midlet.minimize(); }
    String rightSoft() { return "Wyjd\u017A"; }

    void back() {
        if (Engine.state == Engine.PLAYING) {
            ui.push(new ConfirmScreen("Zamkn\u0105\u0107 odtwarzacz? Muzyka przestanie gra\u0107.", new Runnable() {
                public void run() { ui.midlet.exit(); }
            }));
        } else {
            ui.midlet.exit();
        }
    }

    String headerRight() {
        Calendar c = Calendar.getInstance();
        c.setTime(new Date());
        return c.get(Calendar.HOUR_OF_DAY) + ":" + Text.two(c.get(Calendar.MINUTE));
    }

    int idleMs() {
        return Engine.state == Engine.PLAYING ? 1000 : 15000;
    }

    // ------------------------------------------------------------ karta "teraz gra"
    int headH() {
        return Covers.SZ[Covers.GRID] + 20;
    }

    void paintHead(Graphics g, int y) {
        int h = headH() - 6;
        int w = Theme.W - 8;
        g.drawImage(Theme.panel(w, h), 4, y + 4, TL);
        Track t = Engine.current();
        int cs = Covers.SZ[Covers.GRID];
        int cx = 10, cy = y + 4 + (h - cs) / 2;
        int tx = cx + cs + 10;
        int tw = Theme.W - tx - 12;
        if (t == null) {
            g.drawImage(Covers.placeholder(Covers.GRID), cx, cy, TL);
            g.setFont(Theme.fMB);
            g.setColor(Theme.cText);
            g.drawString(Library.tracks.length == 0 ? "Biblioteka jest pusta" : "Nic teraz nie gra",
                         tx, cy + 4, TL);
            g.setFont(Theme.fS);
            g.setColor(Theme.cDim);
            g.drawString(Text.fit(Theme.fS, Library.tracks.length == 0 ? "Zeskanuj kart\u0119 pami\u0119ci"
                         : "Wybierz album lub losuj", tw), tx, cy + 6 + Theme.fMB.getHeight(), TL);
            return;
        }
        Image im = Covers.get(t.pic(), Covers.GRID);
        g.drawImage(im, cx, cy, TL);
        g.setFont(Theme.fMB);
        Theme.shadowText(g, Text.fit(Theme.fMB, t.title, tw), tx, cy + 2, TL, Theme.cText);
        g.setFont(Theme.fS);
        g.setColor(Theme.cDim);
        g.drawString(Text.fit(Theme.fS, t.who(), tw), tx, cy + 3 + Theme.fMB.getHeight(), TL);
        int py = cy + cs - 10;
        long d = Engine.durMs > 0 ? Engine.durMs : t.dur;
        int pm = d > 0 ? (int) (Engine.posMs() * 1000 / d) : 0;
        int iconS = 9;
        Icons.draw(g, Engine.state == Engine.PLAYING ? Icons.PLAY : Icons.PAUSE, tx, py - 2, iconS, Theme.cHi);
        Theme.progress(g, tx + iconS + 6, py, tw - iconS - 6, 5, pm);
    }
}
