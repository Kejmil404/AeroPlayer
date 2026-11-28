import java.io.IOException;
import java.io.OutputStream;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;

/**
 * Zapis tagow ID3 do pliku MP3 bezposrednio na telefonie.
 *
 * Plik jest przepisywany strumieniowo do pliku tymczasowego (stala, mala ilosc pamieci,
 * okladki i pozostale ramki sa kopiowane bez zmian), a potem podmieniany.
 * Jesli cokolwiek sie nie uda, oryginal zostaje nietkniety.
 */
final class TagWriter {

    /** Zmiany: null / -1 = bez zmian, "" = usun. */
    static final class Edit {
        String title, artist, album, albumArtist;
        int track = -1, year = -1;

        boolean empty() {
            return title == null && artist == null && album == null && albumArtist == null && track < 0 && year < 0;
        }
    }

    static boolean canWrite(Track t) {
        return t.file.toLowerCase().endsWith(".mp3");
    }

    /** Zwraca null przy sukcesie albo opis bledu. */
    static String write(Track t, Edit e) {
        String path = t.path();
        String tmpName = t.file + ".aptmp";
        String tmp = Library.dirs[t.dir] + tmpName;
        int ver;
        long kept;
        try {
            // przebieg 1: policz rozmiar ramek, ktore zostaja
            Src s = new Src(Files.in(path), 4096);
            try {
                long[] r = frames(s, e, null);
                ver = (int) r[0];
                kept = r[1];
            } finally {
                s.close();
            }
        } catch (Throwable x) {
            return "Odczyt: " + x.toString();
        }
        int newVer = ver == 4 ? 4 : 3;
        byte[] add = newFrames(e, newVer);
        int pad = 1024;
        long total = kept + add.length + pad;

        FileConnection out = null;
        OutputStream os = null;
        Src s = null;
        try {
            out = Files.open(tmp, Connector.READ_WRITE);
            if (out.exists()) out.delete();
            out.create();
            os = out.openOutputStream();
            Out o = new Out(os);
            o.write('I'); o.write('D'); o.write('3');
            o.write(newVer); o.write(0); o.write(0);
            o.int32(syncsafeEnc((int) total));
            // nowe ramki tekstowe na poczatku (szybsze skanowanie), potem reszta starych
            o.write(add, 0, add.length);
            // przebieg 2: kopiuj pozostawione ramki
            s = new Src(Files.in(path), 4096);
            long[] r = frames(s, e, o);
            for (int i = 0; i < pad; i++) o.write(0);
            // dane audio
            s.unsync = false;
            if (r[2] < s.raw) {
                // plik bez tagu - zacznij kopiowanie od poczatku
                s.close();
                s = new Src(Files.in(path), 4096);
            }
            long left = r[2] - s.raw;
            if (left > 0) s.skip(left);
            byte[] b = new byte[8192];
            int n;
            while ((n = s.readSome(b, 0, b.length)) > 0) o.write(b, 0, n);
            o.flush();
        } catch (Throwable x) {
            if (s != null) s.close();
            close(os);
            Files.close(out);
            delete(tmp);
            return "Zapis: " + x.toString();
        }
        s.close();
        close(os);
        Files.close(out);

        // podmiana pliku
        if (!delete(path)) {
            try { Thread.sleep(400); } catch (InterruptedException x) { }
            if (!delete(path)) {
                delete(tmp);
                return "Plik jest zaj\u0119ty (odtwarzany?)";
            }
        }
        FileConnection fc = null;
        try {
            fc = Files.open(tmp, Connector.READ_WRITE);
            fc.rename(t.file);
        } catch (Throwable x) {
            return "Nie uda\u0142o si\u0119 zmieni\u0107 nazwy " + tmpName + " \u2013 zmie\u0144 j\u0105 r\u0119cznie";
        } finally {
            Files.close(fc);
        }
        return null;
    }

    /**
     * Przechodzi przez ramki starego tagu. Gdy o != null - kopiuje te, ktore zostaja.
     * Zwraca {wersja, bajty pozostawionych ramek, koniec tagu (surowy offset)}.
     */
    private static long[] frames(Src s, Edit e, Out o) throws IOException {
        long[] r = { 3, 0, 0 };
        byte[] h = new byte[10];
        int got = 0;
        for (; got < 10; got++) {
            int b = s.read();
            if (b < 0) break;
            h[got] = (byte) b;
        }
        if (got < 10 || h[0] != 'I' || h[1] != 'D' || h[2] != '3') {
            r[2] = 0; // brak tagu - audio od poczatku
            return r;
        }
        int ver = h[3];
        int flags = h[5] & 0xFF;
        int size = syncsafe(((h[6] & 0x7F) << 21) | ((h[7] & 0x7F) << 14) | ((h[8] & 0x7F) << 7) | (h[9] & 0x7F), true);
        long tagEnd = 10 + size + (ver == 4 && (flags & 0x10) != 0 ? 10 : 0);
        r[0] = ver;
        r[2] = tagEnd;
        if (ver < 2 || ver > 4) return r;
        if ((flags & 0x80) != 0 && ver < 4) s.unsync = true;
        if ((flags & 0x40) != 0 && ver >= 3) {
            int ext = s.u32();
            s.skip(ver == 4 ? syncsafe(ext) - 4 : ext);
        }
        int hdr = ver == 2 ? 6 : 10;
        byte[] buf = new byte[4096];
        while (s.raw + hdr <= 10 + size) {
            int id, fsize, fflags = 0;
            int szRaw = 0;
            if (ver == 2) {
                id = s.u24();
                fsize = s.u24();
            } else {
                id = s.u32();
                szRaw = s.u32();
                fsize = (ver == 4 && (szRaw & 0x80808080) == 0) ? syncsafe(szRaw) : szRaw;
                fflags = s.u16();
            }
            if (id == 0 || fsize <= 0 || fsize > size) break;
            long startRaw = s.raw, startPos = s.pos;
            boolean drop;
            int outId = id;
            String mime = null;
            if (ver == 2) {
                outId = map22(id);
                drop = outId == 0 || replaced(outId, e);
                if (id == 0x504943) { outId = 0x41504943; drop = false; } // PIC -> APIC
            } else {
                drop = replaced(id, e);
            }
            if (!drop) {
                if (ver == 2 && id == 0x504943) {
                    // PIC: enc, format(3), ... -> APIC: enc, mime\0, ...
                    int enc = s.u8();
                    int f1 = s.u8(), f2 = s.u8(), f3 = s.u8();
                    mime = (f1 == 'P' && f2 == 'N') ? "image/png" : "image/jpeg";
                    int newSize = fsize - 3 + mime.length() + 1;
                    if (o != null) {
                        o.int32(outId); o.int32(newSize); o.int16(0);
                        o.write(enc);
                        for (int i = 0; i < mime.length(); i++) o.write(mime.charAt(i));
                        o.write(0);
                    }
                    r[1] += 10 + newSize;
                    copy(s, o, fsize - 4, buf);
                } else {
                    if (o != null) {
                        o.int32(outId);
                        if (ver == 2) { o.int32(fsize); o.int16(0); }
                        else { o.int32(szRaw); o.int16(fflags); }
                    }
                    r[1] += 10 + fsize;
                    copy(s, o, fsize, buf);
                }
            }
            // koniec ramki
            if (ver == 4) {
                long left = startRaw + fsize - s.raw;
                if (left > 0) s.skip(left);
            } else {
                long left = startPos + fsize - s.pos;
                if (left > 0) s.skip(left);
            }
        }
        s.unsync = false;
        return r;
    }

    private static void copy(Src s, Out o, int n, byte[] buf) throws IOException {
        while (n > 0) {
            int k = n > buf.length ? buf.length : n;
            s.readFully(buf, 0, k);
            if (o != null) o.write(buf, 0, k);
            n -= k;
        }
    }

    private static final int TIT2 = 0x54495432, TPE1 = 0x54504531, TALB = 0x54414C42, TPE2 = 0x54504532,
            TRCK = 0x5452434B, TYER = 0x54594552, TDRC = 0x54445243;

    private static boolean replaced(int id, Edit e) {
        switch (id) {
            case TIT2: return e.title != null;
            case TPE1: return e.artist != null;
            case TALB: return e.album != null;
            case TPE2: return e.albumArtist != null;
            case TRCK: return e.track >= 0;
            case TYER: case TDRC: return e.year >= 0;
        }
        return false;
    }

    /** Ramki ID3v2.2 -> v2.3 (najczestsze; reszta jest pomijana). */
    private static int map22(int id) {
        switch (id) {
            case 0x545432: return TIT2;
            case 0x545031: return TPE1;
            case 0x54414C: return TALB;
            case 0x545032: return TPE2;
            case 0x54524B: return TRCK;
            case 0x545945: return TYER;
            case 0x545041: return 0x54504F53; // TPOS
            case 0x54434F: return 0x54434F4E; // TCON
            case 0x434F4D: return 0x434F4D4D; // COMM
            case 0x544C45: return 0x544C454E; // TLEN
        }
        return 0;
    }

    private static byte[] newFrames(Edit e, int ver) {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        text(bo, TIT2, e.title, ver);
        text(bo, TPE1, e.artist, ver);
        text(bo, TALB, e.album, ver);
        text(bo, TPE2, e.albumArtist, ver);
        if (e.track >= 0) text(bo, TRCK, e.track > 0 ? Integer.toString(e.track) : "", ver);
        if (e.year >= 0) text(bo, ver == 4 ? TDRC : TYER, e.year > 0 ? Integer.toString(e.year) : "", ver);
        return bo.toByteArray();
    }

    private static void text(java.io.ByteArrayOutputStream bo, int id, String v, int ver) {
        if (v == null || v.length() == 0) return;
        boolean ascii = true;
        for (int i = 0; i < v.length(); i++) if (v.charAt(i) > 127) { ascii = false; break; }
        byte[] data;
        if (ascii) {
            data = new byte[v.length() + 1];
            data[0] = 0;
            for (int i = 0; i < v.length(); i++) data[i + 1] = (byte) v.charAt(i);
        } else if (ver == 4) {
            byte[] u = utf8(v);
            data = new byte[u.length + 1];
            data[0] = 3;
            System.arraycopy(u, 0, data, 1, u.length);
        } else {
            data = new byte[3 + v.length() * 2];
            data[0] = 1;
            data[1] = (byte) 0xFF;
            data[2] = (byte) 0xFE;
            for (int i = 0; i < v.length(); i++) {
                char c = v.charAt(i);
                data[3 + i * 2] = (byte) c;
                data[4 + i * 2] = (byte) (c >> 8);
            }
        }
        int sz = ver == 4 ? syncsafeEnc(data.length) : data.length;
        bo.write(id >> 24); bo.write(id >> 16); bo.write(id >> 8); bo.write(id);
        bo.write(sz >> 24); bo.write(sz >> 16); bo.write(sz >> 8); bo.write(sz);
        bo.write(0); bo.write(0);
        bo.write(data, 0, data.length);
    }

    private static byte[] utf8(String s) {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x80) b.write(c);
            else if (c < 0x800) { b.write(0xC0 | (c >> 6)); b.write(0x80 | (c & 0x3F)); }
            else { b.write(0xE0 | (c >> 12)); b.write(0x80 | ((c >> 6) & 0x3F)); b.write(0x80 | (c & 0x3F)); }
        }
        return b.toByteArray();
    }

    /** Dekoduje syncsafe (gdy decoded=true wartosc juz zdekodowana). */
    private static int syncsafe(int v, boolean decoded) {
        return decoded ? v : syncsafe(v);
    }

    private static int syncsafe(int v) {
        return ((v >> 24) & 0x7F) << 21 | ((v >> 16) & 0x7F) << 14 | ((v >> 8) & 0x7F) << 7 | (v & 0x7F);
    }

    private static int syncsafeEnc(int v) {
        return ((v >> 21) & 0x7F) << 24 | ((v >> 14) & 0x7F) << 16 | ((v >> 7) & 0x7F) << 8 | (v & 0x7F);
    }

    private static boolean delete(String path) {
        FileConnection fc = null;
        try {
            fc = Files.open(path, Connector.READ_WRITE);
            if (fc.exists()) fc.delete();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            Files.close(fc);
        }
    }

    private static void close(OutputStream os) {
        if (os != null) try { os.close(); } catch (Throwable t) { }
    }

    /** Buforowany zapis (CLDC nie ma BufferedOutputStream). */
    private static final class Out {
        private final OutputStream os;
        private final byte[] b = new byte[8192];
        private int n;

        Out(OutputStream os) { this.os = os; }

        void write(int v) throws IOException {
            if (n == b.length) flush0();
            b[n++] = (byte) v;
        }

        void write(byte[] d, int off, int len) throws IOException {
            if (len >= b.length) {
                flush0();
                os.write(d, off, len);
                return;
            }
            if (n + len > b.length) flush0();
            System.arraycopy(d, off, b, n, len);
            n += len;
        }

        void int32(int v) throws IOException {
            write(v >> 24); write(v >> 16); write(v >> 8); write(v);
        }

        void int16(int v) throws IOException {
            write(v >> 8); write(v);
        }

        private void flush0() throws IOException {
            if (n > 0) os.write(b, 0, n);
            n = 0;
        }

        void flush() throws IOException {
            flush0();
            os.flush();
        }
    }
}
