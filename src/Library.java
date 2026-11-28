import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.Vector;
import javax.microedition.rms.RecordStore;

/** Biblioteka muzyki: utwory, albumy, wykonawcy. Zapisywana w RMS (bez pytan o uprawnienia). */
final class Library {
    static String[] dirs = new String[0];
    static Hashtable dirArt = new Hashtable();     // Integer(dir) -> nazwa pliku obrazka
    static Track[] tracks = new Track[0];          // posortowane po tytule
    static Album[] albums = new Album[0];          // posortowane po nazwie
    static Artist[] artists = new Artist[0];       // posortowane po nazwie
    static Album[] trackArt = new Album[0];        // okladki utworow innych niz okladka albumu
    static Hashtable byKey = new Hashtable();      // Integer(key) -> Track
    static boolean dirty;
    static int version;                            // rosnie przy kazdej przebudowie

    private static final String STORE = "ap_lib";
    private static final int VER = 3;
    private static final int CHUNK = 60;

    static Track find(int key) {
        return (Track) byKey.get(new Integer(key));
    }

    /** Album albo okladka utworu po identyfikatorze (dla cache okladek). */
    static Album artById(int id) {
        Album[] al = albums;
        if (id >= 0 && id < al.length) return al[id];
        Album[] ta = trackArt;
        id -= al.length;
        return id >= 0 && id < ta.length ? ta[id] : null;
    }

    /** Czy utwory albumu maja rozne okladki. */
    static boolean mixedArt(Album a) {
        for (int i = 0; i < a.tracks.length; i++) if (a.tracks[i].cover != null) return true;
        return false;
    }

    static String dirName(int dir) {
        String d = dirs[dir];
        int e = d.length() - 1;
        int s = d.lastIndexOf('/', e - 1);
        return d.substring(s + 1, e);
    }

    // ------------------------------------------------------------ budowanie
    static synchronized void build(Vector list, String[] newDirs, Hashtable newDirArt) {
        dirs = newDirs;
        dirArt = newDirArt;
        int n = list.size();
        Track[] all = new Track[n];
        list.copyInto(all);
        Hashtable keys = new Hashtable();
        for (int i = 0; i < n; i++) {
            Track t = all[i];
            t.key = t.path().hashCode();
            keys.put(new Integer(t.key), t);
        }
        byKey = keys;

        // --- albumy
        Hashtable groups = new Hashtable();
        Vector order = new Vector();
        for (int i = 0; i < n; i++) {
            Track t = all[i];
            String an = t.album.length() > 0 ? t.album : dirName(t.dir);
            String gk = Text.key(an) + "\u0001" + (t.albumArtist.length() > 0 ? Text.key(t.albumArtist) : "#" + t.dir);
            Vector g = (Vector) groups.get(gk);
            if (g == null) {
                g = new Vector();
                groups.put(gk, g);
                order.addElement(gk);
            }
            g.addElement(t);
        }
        Album[] al = new Album[order.size()];
        String[] ak = new String[al.length];
        for (int i = 0; i < al.length; i++) {
            Vector g = (Vector) groups.get(order.elementAt(i));
            Track[] tt = new Track[g.size()];
            g.copyInto(tt);
            String[] tk = new String[tt.length];
            for (int j = 0; j < tt.length; j++) {
                tk[j] = pad(tt[j].trackNo) + Text.key(tt[j].title);
            }
            Text.sort(tt, tk);
            Album a = new Album();
            Track f = tt[0];
            a.name = f.album.length() > 0 ? f.album : dirName(f.dir);
            a.tracks = tt;
            String aa = f.albumArtist;
            if (aa.length() == 0) {
                aa = f.artist;
                for (int j = 1; j < tt.length; j++) {
                    if (!Text.key(tt[j].artist).equals(Text.key(aa))) { aa = "R\u00F3\u017Cni wykonawcy"; break; }
                }
            }
            a.artist = aa.length() > 0 ? aa : "Nieznany wykonawca";
            for (int j = 0; j < tt.length; j++) {
                tt[j].alb = a;
                if (a.artTrack == null && tt[j].artOff >= 0 && tt[j].artLen > 16) a.artTrack = tt[j];
            }
            if (a.artTrack == null) {
                for (int j = 0; j < tt.length && a.artFile == null; j++) {
                    String img = (String) dirArt.get(new Integer(tt[j].dir));
                    if (img != null) a.artFile = dirs[tt[j].dir] + img;
                }
            }
            a.cacheKey = (a.name + "|" + a.artist + "|" + dirs[f.dir]).hashCode();
            al[i] = a;
            ak[i] = Text.key(a.name) + "\u0001" + Text.key(a.artist);
        }
        Text.sort(al, ak);
        for (int i = 0; i < al.length; i++) al[i].id = i;

        // --- wlasne okladki utworow (np. "playlista" zrobiona jako album):
        // utwor ma osadzona okladke o innym rozmiarze niz okladka albumu -> to inny obrazek
        Vector own = new Vector();
        for (int i = 0; i < al.length; i++) {
            Album a = al[i];
            for (int j = 0; j < a.tracks.length; j++) {
                Track t = a.tracks[j];
                t.cover = null;
                if (a.artTrack == null || t == a.artTrack || t.artOff < 0 || t.artLen <= 16) continue;
                if (t.artLen == a.artTrack.artLen) continue;
                Album h = new Album();
                h.name = a.name;
                h.artist = a.artist;
                h.tracks = new Track[] { t };
                h.artTrack = t;
                h.cacheKey = ("t|" + t.path()).hashCode();
                h.id = al.length + own.size();
                own.addElement(h);
                t.cover = h;
            }
        }
        Album[] ta = new Album[own.size()];
        own.copyInto(ta);

        // --- wykonawcy
        Hashtable ag = new Hashtable();
        Vector aorder = new Vector();
        for (int i = 0; i < n; i++) {
            Track t = all[i];
            String k = Text.key(t.who());
            Vector g = (Vector) ag.get(k);
            if (g == null) {
                g = new Vector();
                ag.put(k, g);
                aorder.addElement(k);
            }
            g.addElement(t);
        }
        Artist[] ar = new Artist[aorder.size()];
        String[] ark = new String[ar.length];
        for (int i = 0; i < ar.length; i++) {
            String k = (String) aorder.elementAt(i);
            Vector g = (Vector) ag.get(k);
            Track[] tt = new Track[g.size()];
            g.copyInto(tt);
            String[] tk = new String[tt.length];
            Vector albs = new Vector();
            for (int j = 0; j < tt.length; j++) {
                Album a = tt[j].alb;
                tk[j] = pad(a.id) + pad(tt[j].trackNo);
                if (!albs.contains(a)) albs.addElement(a);
            }
            Text.sort(tt, tk);
            Artist x = new Artist();
            x.name = tt[0].who();
            x.tracks = tt;
            x.albums = new Album[albs.size()];
            albs.copyInto(x.albums);
            String[] alk = new String[x.albums.length];
            for (int j = 0; j < alk.length; j++) {
                Album a = x.albums[j];
                int y = a.tracks[0].year;
                alk[j] = pad(y) + Text.key(a.name);
            }
            Text.sort(x.albums, alk);
            for (int j = 0; j < tt.length; j++) tt[j].art = x;
            ar[i] = x;
            ark[i] = k;
        }
        Text.sort(ar, ark);

        // --- utwory po tytule
        String[] tk = new String[n];
        for (int i = 0; i < n; i++) tk[i] = Text.key(all[i].title) + "\u0001" + Text.key(all[i].who());
        Text.sort(all, tk);

        tracks = all;
        albums = al;
        artists = ar;
        trackArt = ta;
        version++;
    }

    private static String pad(int v) {
        String s = Integer.toString(v < 0 ? 0 : v);
        while (s.length() < 6) s = "0" + s;
        return s;
    }

    // ------------------------------------------------------------ zapis / odczyt
    static synchronized void save() {
        try {
            try { RecordStore.deleteRecordStore(STORE); } catch (Throwable t) { }
            RecordStore rs = RecordStore.openRecordStore(STORE, true);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(VER);
            o.writeInt(dirs.length);
            for (int i = 0; i < dirs.length; i++) o.writeUTF(dirs[i]);
            o.writeInt(dirArt.size());
            Enumeration e = dirArt.keys();
            while (e.hasMoreElements()) {
                Integer k = (Integer) e.nextElement();
                o.writeInt(k.intValue());
                o.writeUTF((String) dirArt.get(k));
            }
            o.writeInt(tracks.length);
            o.flush();
            byte[] b = bo.toByteArray();
            rs.addRecord(b, 0, b.length);
            for (int c = 0; c < tracks.length; c += CHUNK) {
                bo.reset();
                int cnt = Math.min(CHUNK, tracks.length - c);
                o.writeInt(cnt);
                for (int i = c; i < c + cnt; i++) {
                    Track t = tracks[i];
                    o.writeInt(t.dir);
                    o.writeUTF(t.file);
                    o.writeUTF(t.title);
                    o.writeUTF(t.artist);
                    o.writeUTF(t.album);
                    o.writeUTF(t.albumArtist);
                    o.writeInt(t.trackNo);
                    o.writeShort(t.year);
                    o.writeInt(t.dur);
                    o.writeInt(t.size);
                    o.writeInt(t.artOff);
                    o.writeInt(t.artLen);
                    o.writeByte(t.artFlags);
                }
                o.flush();
                b = bo.toByteArray();
                rs.addRecord(b, 0, b.length);
            }
            rs.closeRecordStore();
            dirty = false;
        } catch (Throwable t) {
        }
    }

    static synchronized boolean load() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, false);
            int nrec = rs.getNumRecords();
            if (nrec < 1) return false;
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(rs.getRecord(1)));
            if (in.readInt() != VER) return false;
            String[] d = new String[in.readInt()];
            for (int i = 0; i < d.length; i++) d[i] = in.readUTF();
            Hashtable da = new Hashtable();
            int na = in.readInt();
            for (int i = 0; i < na; i++) {
                int k = in.readInt();
                da.put(new Integer(k), in.readUTF());
            }
            int total = in.readInt();
            Vector list = new Vector(total);
            dirs = d; // potrzebne w build() przez Track.path()
            for (int r = 2; r <= nrec; r++) {
                in = new DataInputStream(new ByteArrayInputStream(rs.getRecord(r)));
                int cnt = in.readInt();
                for (int i = 0; i < cnt; i++) {
                    Track t = new Track();
                    t.dir = in.readInt();
                    t.file = in.readUTF();
                    t.title = in.readUTF();
                    t.artist = in.readUTF();
                    t.album = in.readUTF();
                    t.albumArtist = in.readUTF();
                    t.trackNo = in.readInt();
                    t.year = in.readShort();
                    t.dur = in.readInt();
                    t.size = in.readInt();
                    t.artOff = in.readInt();
                    t.artLen = in.readInt();
                    t.artFlags = in.readByte();
                    if (t.dir >= 0 && t.dir < d.length) list.addElement(t);
                }
            }
            build(list, d, da);
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (rs != null) try { rs.closeRecordStore(); } catch (Throwable t) { }
        }
    }
}
