import java.util.Hashtable;
import java.util.Vector;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;

/**
 * Skanowanie kart pamieci w tle. Ponowne skanowanie jest szybkie: jesli plik
 * ma ten sam rozmiar co poprzednio, tagi nie sa czytane ponownie.
 * Faza 2: przygotowanie okladek w cache (opcjonalna, mozna pominac).
 */
final class Scanner implements Runnable {
    volatile boolean cancel, skipCovers, done;
    volatile int phase;          // 1 = pliki, 2 = okladki
    volatile int files, found, coverDone, coverTotal;
    volatile String current = "";
    boolean force;               // czytaj tagi od nowa (np. zmiana kodowania)
    boolean changed;

    private Vector dirList = new Vector();
    private Hashtable dirIdx = new Hashtable();
    private Hashtable dirArt = new Hashtable();
    private Vector out = new Vector();
    private Vector lyricFiles = new Vector();
    private Hashtable old = new Hashtable();
    private final MetaReader meta = new MetaReader();

    private static final String[] SKIP = {
        "system", "dcim", "pictures", "picture", "images", "image", "video", "videos",
        "themes", "private", "camera", "picture camera", "video camera", "wallpapers",
        "aeroplayer", "java", "games", "applications", "tmp", "temp", ".thumbnails"
    };

    private static final String[] ART = { "cover.jpg", "folder.jpg", "front.jpg", "album.jpg",
                                          "cover.jpeg", "folder.jpeg", "cover.png", "folder.png" };

    void start() {
        Thread t = new Thread(this);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
    }

    public void run() {
        try {
            phase = 1;
            if (!force) {
                for (int i = 0; i < Library.tracks.length; i++) {
                    Track t = Library.tracks[i];
                    old.put(t.path(), t);
                }
            }
            if (Settings.musicRoot.length() > 0) {
                walk(Settings.musicRoot, 0);
            } else {
                Vector roots = Files.roots();
                for (int i = 0; i < roots.size() && !cancel; i++) walk((String) roots.elementAt(i), 0);
            }
            if (cancel) { done = true; return; }
            String[] d = new String[dirList.size()];
            dirList.copyInto(d);
            current = "Porz\u0105dkowanie biblioteki\u2026";
            Library.build(out, d, dirArt);
            Library.save();
            current = "Dopasowywanie tekst\u00F3w\u2026";
            Lyrics.index(lyricFiles, Library.tracks);
            Covers.libraryChanged();
            changed = true;

            // ---- faza 2: okladki
            phase = 2;
            Album[] al = Library.albums;
            Album[] ta = Library.trackArt;   // wlasne okladki utworow ("playlisty")
            coverTotal = al.length + ta.length;
            for (int i = 0; i < coverTotal && !cancel && !skipCovers; i++) {
                Album a = i < al.length ? al[i] : ta[i - al.length];
                current = a.name;
                Covers.prepare(a);
                coverDone = i + 1;
                Thread.yield();
            }
        } catch (Throwable t) {
            current = "B\u0142\u0105d: " + t.toString();
        }
        done = true;
        UI.wake();
    }

    private void walk(String dir, int depth) {
        if (cancel || depth > 12) return;
        current = dir;
        UI.wake();
        Vector names = Files.list(dir);
        int myIdx = -1;
        String artName = null;
        int artRank = 99;
        for (int i = 0; i < names.size() && !cancel; i++) {
            String n = (String) names.elementAt(i);
            if (n.endsWith("/")) continue;
            String l = n.toLowerCase();
            if (isAudio(l)) {
                if (myIdx < 0) myIdx = dirIndex(dir);
                addFile(dir, n, myIdx);
            } else if (Lyrics.isLyricsFile(l)) {
                lyricFiles.addElement(dir + n);
            } else if (l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".png")) {
                int rank = 50;
                for (int k = 0; k < ART.length; k++) if (l.equals(ART[k])) rank = k;
                if (rank == 50 && (l.startsWith("albumart") && l.indexOf("large") > 0)) rank = 20;
                if (rank == 50 && l.startsWith("albumart")) rank = 40;
                if (rank < artRank) { artRank = rank; artName = n; }
            }
        }
        if (myIdx >= 0 && artName != null) dirArt.put(new Integer(myIdx), artName);
        for (int i = 0; i < names.size() && !cancel; i++) {
            String n = (String) names.elementAt(i);
            if (!n.endsWith("/")) continue;
            String l = n.substring(0, n.length() - 1).toLowerCase();
            if (skip(l)) continue;
            walk(dir + n, depth + 1);
        }
    }

    private static boolean skip(String l) {
        if (l.startsWith(".")) return true;
        for (int i = 0; i < SKIP.length; i++) if (SKIP[i].equals(l)) return true;
        return false;
    }

    static boolean isAudio(String l) {
        return l.endsWith(".mp3") || l.endsWith(".m4a") || l.endsWith(".aac") || l.endsWith(".mp4")
            || l.endsWith(".wav") || l.endsWith(".amr") || l.endsWith(".awb") || l.endsWith(".3gp")
            || l.endsWith(".mid") || l.endsWith(".midi") || l.endsWith(".wma") || l.endsWith(".m4b");
    }

    /** Przepisuje odczytane tagi do utworu. */
    static void fill(Track t, MetaReader meta, String name) {
        t.title = meta.title;
        t.artist = meta.artist;
        t.album = meta.album;
        t.albumArtist = meta.albumArtist;
        if (t.title.length() == 0 || t.artist.length() == 0) {
            meta.fromFileName(name);
            if (t.title.length() == 0) t.title = meta.title;
            if (t.artist.length() == 0) t.artist = meta.artist;
        }
        t.trackNo = meta.disc * 1000 + (meta.track > 999 ? 999 : meta.track);
        t.year = meta.year > 9999 ? 0 : meta.year;
        if (meta.durMs > 0) t.dur = meta.durMs;
        t.artOff = meta.artOff;
        t.artLen = meta.artLen;
        t.artFlags = meta.artFlags;
    }

    /** Ponowny odczyt tagow jednego pliku (po edycji). */
    static boolean reread(Track t) {
        FileConnection fc = null;
        java.io.InputStream in = null;
        try {
            fc = Files.open(t.path(), Connector.READ);
            long size = fc.fileSize();
            in = fc.openInputStream();
            MetaReader m = new MetaReader();
            m.read(in, t.path(), size);
            t.size = (int) size;
            fill(t, m, t.file);
            return true;
        } catch (Throwable e) {
            return false;
        } finally {
            if (in != null) try { in.close(); } catch (Throwable e) { }
            Files.close(fc);
        }
    }

    private int dirIndex(String dir) {
        Integer i = (Integer) dirIdx.get(dir);
        if (i != null) return i.intValue();
        int v = dirList.size();
        dirList.addElement(dir);
        dirIdx.put(dir, new Integer(v));
        return v;
    }

    private void addFile(String dir, String name, int di) {
        files++;
        String path = dir + name;
        long size = -1;
        FileConnection fc = null;
        java.io.InputStream in = null;
        Track t;
        try {
            fc = Files.open(path, Connector.READ);
            size = fc.fileSize();
            Track prev = (Track) old.get(path);
            if (prev != null && prev.size == (int) size && size > 0) {
                prev.dir = di;
                out.addElement(prev);
                found++;
                return;
            }
            t = new Track();
            t.dir = di;
            t.file = name;
            t.size = (int) size;
            in = fc.openInputStream();
            meta.read(in, path, size);
        } catch (Throwable e) {
            t = new Track();
            t.dir = di;
            t.file = name;
            t.size = (int) size;
            meta.reset();
        } finally {
            if (in != null) try { in.close(); } catch (Throwable e) { }
            Files.close(fc);
        }
        fill(t, meta, name);
        out.addElement(t);
        found++;
    }
}
