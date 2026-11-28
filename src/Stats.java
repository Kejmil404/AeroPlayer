import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Calendar;
import java.util.Date;
import java.util.Enumeration;
import java.util.Hashtable;
import javax.microedition.rms.RecordStore;

/** Statystyki sluchania (cale zycie + biezacy rok), "podsumowanie" w stylu Wrapped. */
final class Stats {
    static final class E {
        int plays, ms, yPlays, yMs, last;
    }

    static final class Summary {
        boolean year;
        long totalMs;
        int plays, tracksPlayed, artistsPlayed;
        Track[] topTracks = new Track[0];
        int[] topTrackPlays = new int[0];
        Artist[] topArtists = new Artist[0];
        long[] topArtistMs = new long[0];
        int[] topArtistPlays = new int[0];
        Album[] topAlbums = new Album[0];
        long[] topAlbumMs = new long[0];
        int[] hours = new int[24];
        Album topArtistAlbum;   // najczesciej sluchany album wykonawcy #1
    }

    static Hashtable map = new Hashtable();
    static int year;
    static int[] hours = new int[24], hoursAll = new int[24];   // sekundy
    static boolean dirty;
    static long since;                                          // data pierwszego wpisu (s)

    private static final String STORE = "ap_stats";
    private static final int VER = 1;

    static int currentYear() {
        Calendar c = Calendar.getInstance();
        c.setTime(new Date());
        return c.get(Calendar.YEAR);
    }

    private static void checkYear() {
        int y = currentYear();
        if (y != year) {
            year = y;
            Enumeration e = map.elements();
            while (e.hasMoreElements()) {
                E x = (E) e.nextElement();
                x.yPlays = 0;
                x.yMs = 0;
            }
            for (int i = 0; i < 24; i++) hours[i] = 0;
            dirty = true;
        }
    }

    static synchronized void record(Track t, long ms, long dur) {
        if (t == null || ms < 3000) return;
        checkYear();
        Integer k = new Integer(t.key);
        E e = (E) map.get(k);
        if (e == null) {
            e = new E();
            map.put(k, e);
        }
        boolean counted = ms >= 30000 || (dur > 0 && ms * 2 >= dur);
        e.ms += (int) ms;
        e.yMs += (int) ms;
        if (counted) {
            e.plays++;
            e.yPlays++;
        }
        long now = System.currentTimeMillis();
        e.last = (int) (now / 1000);
        if (since == 0) since = now / 1000;
        Calendar c = Calendar.getInstance();
        c.setTime(new Date(now));
        int h = c.get(Calendar.HOUR_OF_DAY);
        hours[h] += (int) (ms / 1000);
        hoursAll[h] += (int) (ms / 1000);
        dirty = true;
    }

    static synchronized void reset() {
        map = new Hashtable();
        hours = new int[24];
        hoursAll = new int[24];
        since = 0;
        dirty = true;
        save();
    }

    static synchronized void save() {
        if (!dirty) return;
        RecordStore rs = null;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream(map.size() * 24 + 256);
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(VER);
            o.writeInt(year);
            o.writeLong(since);
            for (int i = 0; i < 24; i++) o.writeInt(hours[i]);
            for (int i = 0; i < 24; i++) o.writeInt(hoursAll[i]);
            o.writeInt(map.size());
            Enumeration e = map.keys();
            while (e.hasMoreElements()) {
                Integer k = (Integer) e.nextElement();
                E x = (E) map.get(k);
                o.writeInt(k.intValue());
                o.writeInt(x.plays);
                o.writeInt(x.ms);
                o.writeInt(x.yPlays);
                o.writeInt(x.yMs);
                o.writeInt(x.last);
            }
            o.flush();
            byte[] b = bo.toByteArray();
            rs = RecordStore.openRecordStore(STORE, true);
            if (rs.getNumRecords() == 0) rs.addRecord(b, 0, b.length);
            else rs.setRecord(1, b, 0, b.length);
            dirty = false;
        } catch (Throwable t) {
        } finally {
            if (rs != null) try { rs.closeRecordStore(); } catch (Throwable t) { }
        }
    }

    static synchronized void load() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, false);
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(rs.getRecord(1)));
            if (in.readInt() != VER) return;
            year = in.readInt();
            since = in.readLong();
            for (int i = 0; i < 24; i++) hours[i] = in.readInt();
            for (int i = 0; i < 24; i++) hoursAll[i] = in.readInt();
            int n = in.readInt();
            Hashtable m = new Hashtable(n * 2 + 1);
            for (int i = 0; i < n; i++) {
                int k = in.readInt();
                E x = new E();
                x.plays = in.readInt();
                x.ms = in.readInt();
                x.yPlays = in.readInt();
                x.yMs = in.readInt();
                x.last = in.readInt();
                m.put(new Integer(k), x);
            }
            map = m;
        } catch (Throwable t) {
        } finally {
            if (rs != null) try { rs.closeRecordStore(); } catch (Throwable t) { }
        }
        checkYear();
    }

    static int plays(Track t) {
        E e = (E) map.get(new Integer(t.key));
        return e == null ? 0 : e.plays;
    }

    // ------------------------------------------------------------ podsumowanie
    static synchronized Summary summary(boolean yearOnly, int topN) {
        checkYear();
        Summary s = new Summary();
        s.year = yearOnly;
        Track[] all = Library.tracks;
        int n = all.length;
        int[] tp = new int[n];
        int[] tms = new int[n];
        Hashtable artMs = new Hashtable(), artPlays = new Hashtable(), albMs = new Hashtable();
        for (int i = 0; i < n; i++) {
            E e = (E) map.get(new Integer(all[i].key));
            if (e == null) continue;
            int p = yearOnly ? e.yPlays : e.plays;
            int ms = yearOnly ? e.yMs : e.ms;
            if (ms <= 0) continue;
            tp[i] = p;
            tms[i] = ms;
            s.totalMs += ms;
            s.plays += p;
            s.tracksPlayed++;
            add(artMs, all[i].art, ms);
            add(artPlays, all[i].art, p);
            add(albMs, all[i].alb, ms);
        }
        s.artistsPlayed = artMs.size();
        // top utwory: wg odtworzen, potem czasu
        int[] idx = topIdx(tp, tms, topN);
        s.topTracks = new Track[idx.length];
        s.topTrackPlays = new int[idx.length];
        for (int i = 0; i < idx.length; i++) {
            s.topTracks[i] = all[idx[i]];
            s.topTrackPlays[i] = tp[idx[i]];
        }
        // top wykonawcy / albumy: wg czasu
        Object[] ak = new Object[artMs.size()];
        long[] av = new long[ak.length];
        fill(artMs, ak, av);
        int[] ai = topIdxL(av, topN);
        s.topArtists = new Artist[ai.length];
        s.topArtistMs = new long[ai.length];
        s.topArtistPlays = new int[ai.length];
        for (int i = 0; i < ai.length; i++) {
            s.topArtists[i] = (Artist) ak[ai[i]];
            s.topArtistMs[i] = av[ai[i]];
            Long p = (Long) artPlays.get(ak[ai[i]]);
            s.topArtistPlays[i] = p == null ? 0 : (int) p.longValue();
        }
        Object[] bk = new Object[albMs.size()];
        long[] bv = new long[bk.length];
        fill(albMs, bk, bv);
        int[] bi = topIdxL(bv, topN);
        s.topAlbums = new Album[bi.length];
        s.topAlbumMs = new long[bi.length];
        for (int i = 0; i < bi.length; i++) {
            s.topAlbums[i] = (Album) bk[bi[i]];
            s.topAlbumMs[i] = bv[bi[i]];
        }
        if (s.topArtists.length > 0) {
            Artist a = s.topArtists[0];
            long best = -1;
            for (int i = 0; i < a.albums.length; i++) {
                Long v = (Long) albMs.get(a.albums[i]);
                long x = v == null ? 0 : v.longValue();
                if (x > best || (x == best && a.albums[i].hasArt() && !s.topArtistAlbum.hasArt())) {
                    best = x;
                    s.topArtistAlbum = a.albums[i];
                }
            }
        }
        int[] h = yearOnly ? hours : hoursAll;
        System.arraycopy(h, 0, s.hours, 0, 24);
        return s;
    }

    private static void add(Hashtable h, Object k, int v) {
        if (k == null) return;
        Long o = (Long) h.get(k);
        h.put(k, new Long((o == null ? 0 : o.longValue()) + v));
    }

    private static void fill(Hashtable h, Object[] k, long[] v) {
        Enumeration e = h.keys();
        int i = 0;
        while (e.hasMoreElements()) {
            Object o = e.nextElement();
            k[i] = o;
            v[i++] = ((Long) h.get(o)).longValue();
        }
    }

    private static int[] topIdx(int[] a, int[] b, int n) {
        int cnt = 0;
        for (int i = 0; i < a.length; i++) if (b[i] > 0 && a[i] > 0) cnt++;
        if (n > cnt) n = cnt;
        int[] r = new int[n];
        boolean[] used = new boolean[a.length];
        for (int k = 0; k < n; k++) {
            int best = -1;
            for (int i = 0; i < a.length; i++) {
                if (used[i] || a[i] <= 0) continue;
                if (best < 0 || a[i] > a[best] || (a[i] == a[best] && b[i] > b[best])) best = i;
            }
            used[best] = true;
            r[k] = best;
        }
        return r;
    }

    private static int[] topIdxL(long[] a, int n) {
        if (n > a.length) n = a.length;
        int[] r = new int[n];
        boolean[] used = new boolean[a.length];
        for (int k = 0; k < n; k++) {
            int best = -1;
            for (int i = 0; i < a.length; i++) {
                if (used[i]) continue;
                if (best < 0 || a[i] > a[best]) best = i;
            }
            used[best] = true;
            r[k] = best;
        }
        return r;
    }
}
