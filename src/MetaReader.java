import java.io.IOException;
import java.io.InputStream;

/**
 * Odczyt metadanych: ID3v2.2/2.3/2.4, ID3v1, MP4/M4A (iTunes).
 * Okladki nie sa wczytywane - zapisujemy tylko ich polozenie w pliku,
 * zeby dekoder mogl je pozniej odczytac strumieniowo.
 */
final class MetaReader {
    static final int AF_V22 = 1, AF_UNSYNC_TAG = 2, AF_UNSYNC_FRAME = 4, AF_MP4 = 8, AF_DLI = 16;

    String title, artist, album, albumArtist;
    int track, disc, year, durMs;
    int artOff, artLen, artFlags, artType;

    private int ver;

    void reset() {
        title = artist = album = albumArtist = "";
        track = disc = year = durMs = 0;
        artOff = -1; artLen = 0; artFlags = 0; artType = -1;
    }

    /** Czyta tagi z pliku. Zwraca false przy bledzie IO. */
    boolean read(InputStream in, String path, long fileSize) {
        reset();
        String low = path.toLowerCase();
        boolean mp4 = low.endsWith(".m4a") || low.endsWith(".mp4") || low.endsWith(".aac")
                   || low.endsWith(".3gp") || low.endsWith(".m4b");
        Src s = null;
        try {
            s = new Src(in, 2048);
            if (mp4 && !low.endsWith(".aac")) {
                readMp4(s, fileSize);
            } else {
                boolean had = readId3v2(s);
                if (!had && fileSize > 128 && low.endsWith(".mp3")) {
                    s.skip(fileSize - 128 - s.raw);
                    readId3v1(s);
                }
            }
            return true;
        } catch (Throwable e) {
            return title.length() > 0;
        }
    }

    // -------------------------------------------------------------- ID3v2
    private boolean readId3v2(Src s) throws IOException {
        if (s.u8() != 'I' || s.u8() != 'D' || s.u8() != '3') return false;
        ver = s.u8();
        s.u8(); // revision
        int flags = s.u8();
        int size = syncsafe(s.u32());
        long tagEnd = 10 + size;
        if (ver < 2 || ver > 4) return false;
        boolean tagUnsync = (flags & 0x80) != 0;
        if (tagUnsync && ver < 4) s.unsync = true;

        if ((flags & 0x40) != 0 && ver >= 3) {
            int ext = s.u32();
            if (ver == 4) s.skip(syncsafe(ext) - 4);
            else s.skip(ext);
        }

        byte[] tmp = new byte[512];
        int hdr = ver == 2 ? 6 : 10;
        while (s.raw + hdr <= tagEnd) {
            int id, fsize, fflags = 0;
            if (ver == 2) {
                id = s.u24();
                fsize = s.u24();
            } else {
                id = s.u32();
                int sz = s.u32();
                fsize = (ver == 4 && (sz & 0x80808080) == 0) ? syncsafe(sz) : sz;
                fflags = s.u16();
            }
            if (id == 0 || fsize <= 0 || fsize > size) break; // padding

            boolean frameUnsync = ver == 4 && ((fflags & 0x0002) != 0 || tagUnsync);
            boolean dli = ver == 4 && (fflags & 0x0001) != 0;
            boolean compressed = ver == 4 ? (fflags & 0x000C) != 0 : (fflags & 0x00C0) != 0;
            long startRaw = s.raw, startPos = s.pos;
            // pozycja konca ramki: w v2.4 rozmiar surowy, w v2.3 logiczny
            boolean rawSized = ver == 4;

            int kind = frameKind(id);
            if (kind == K_PIC && !compressed) {
                notePicture(s, id, fsize, startRaw, startPos, frameUnsync, dli);
            } else if (kind > 0 && !compressed && fsize <= 4096) {
                if (tmp.length < fsize) tmp = new byte[fsize];
                boolean old = s.unsync;
                if (frameUnsync) s.unsync = true;
                int n = readFrame(s, tmp, fsize, rawSized, startRaw);
                s.unsync = old;
                int off = 0;
                if (dli && n > 4) { off = 4; n -= 4; }
                handleText(kind, tmp, off, n);
            }
            // przejdz na koniec ramki
            if (rawSized) {
                boolean old = s.unsync;
                s.unsync = false;
                long left = startRaw + fsize - s.raw;
                if (left > 0) s.skip(left);
                s.unsync = old;
            } else {
                long left = startPos + fsize - s.pos;
                if (left > 0) s.skip(left);
            }
            if (artOff >= 0 && title.length() > 0 && artist.length() > 0 && album.length() > 0
                    && artType == 3 && track > 0 && year > 0) {
                // mamy wszystko co trzeba - nie czytaj dalej (oszczedza czas skanowania)
                break;
            }
        }
        s.unsync = false;
        return true;
    }

    private int readFrame(Src s, byte[] d, int fsize, boolean rawSized, long startRaw) throws IOException {
        if (!rawSized || !s.unsync) {
            s.readFully(d, 0, fsize);
            return fsize;
        }
        int n = 0;
        while (s.raw < startRaw + fsize) {
            int b = s.read();
            if (b < 0) break;
            d[n++] = (byte) b;
        }
        return n;
    }

    private void notePicture(Src s, int id, int fsize, long startRaw, long startPos,
                             boolean frameUnsync, boolean dli) throws IOException {
        // naglowek APIC: enc, mime\0, typ, opis\0 ... dane
        boolean old = s.unsync;
        if (frameUnsync) s.unsync = true;
        int type = 0;
        try {
            if (dli) { s.u8(); s.u8(); s.u8(); s.u8(); }
            s.u8(); // kodowanie
            if (ver == 2) {
                s.u8(); s.u8(); s.u8();
            } else {
                int c, guard = 0;
                while ((c = s.u8()) != 0 && guard++ < 64) { }
            }
            type = s.u8();
        } finally {
            s.unsync = old;
        }
        boolean better = artOff < 0 || (type == 3 && artType != 3);
        if (!better) return;
        artType = type;
        artFlags = 0;
        if (ver == 2) artFlags |= AF_V22;
        if (dli) artFlags |= AF_DLI;
        if (s.unsync && ver < 4) {
            artFlags |= AF_UNSYNC_TAG;
            artOff = (int) startPos;
        } else {
            if (frameUnsync) artFlags |= AF_UNSYNC_FRAME;
            artOff = (int) startRaw;
        }
        artLen = fsize;
    }

    private static final int K_TITLE = 1, K_ARTIST = 2, K_ALBUM = 3, K_TRACK = 4, K_AARTIST = 5,
                             K_YEAR = 6, K_DISC = 7, K_LEN = 8, K_PIC = 99;

    private int frameKind(int id) {
        if (ver == 2) {
            switch (id) {
                case 0x545432: return K_TITLE;   // TT2
                case 0x545031: return K_ARTIST;  // TP1
                case 0x54414C: return K_ALBUM;   // TAL
                case 0x54524B: return K_TRACK;   // TRK
                case 0x545032: return K_AARTIST; // TP2
                case 0x545945: return K_YEAR;    // TYE
                case 0x545041: return K_DISC;    // TPA
                case 0x544C45: return K_LEN;     // TLE
                case 0x504943: return K_PIC;     // PIC
            }
            return 0;
        }
        switch (id) {
            case 0x54495432: return K_TITLE;   // TIT2
            case 0x54504531: return K_ARTIST;  // TPE1
            case 0x54414C42: return K_ALBUM;   // TALB
            case 0x5452434B: return K_TRACK;   // TRCK
            case 0x54504532: return K_AARTIST; // TPE2
            case 0x54594552: return K_YEAR;    // TYER
            case 0x54445243: return K_YEAR;    // TDRC
            case 0x54504F53: return K_DISC;    // TPOS
            case 0x544C454E: return K_LEN;     // TLEN
            case 0x41504943: return K_PIC;     // APIC
        }
        return 0;
    }

    private void handleText(int kind, byte[] b, int off, int len) {
        String v = Text.id3(b, off, len);
        if (v.length() == 0) return;
        switch (kind) {
            case K_TITLE: title = v; break;
            case K_ARTIST: artist = v; break;
            case K_ALBUM: album = v; break;
            case K_AARTIST: albumArtist = v; break;
            case K_TRACK: track = leadingInt(v); break;
            case K_DISC: disc = leadingInt(v); break;
            case K_YEAR: year = leadingInt(v); break;
            case K_LEN: durMs = leadingInt(v); break;
        }
    }

    static int leadingInt(String s) {
        int v = 0, i = 0, n = s.length();
        while (i < n && s.charAt(i) == ' ') i++;
        boolean any = false;
        while (i < n) {
            char c = s.charAt(i++);
            if (c < '0' || c > '9') break;
            v = v * 10 + (c - '0');
            any = true;
            if (v > 100000000) break;
        }
        return any ? v : 0;
    }

    /** Jak leadingInt, ale z obsluga znaku (+/-). */
    static int leadingIntSigned(String s) {
        s = s.trim();
        if (s.startsWith("-")) return -leadingInt(s.substring(1));
        if (s.startsWith("+")) return leadingInt(s.substring(1));
        return leadingInt(s);
    }

    private static int syncsafe(int v) {
        return ((v >> 24) & 0x7F) << 21 | ((v >> 16) & 0x7F) << 14 | ((v >> 8) & 0x7F) << 7 | (v & 0x7F);
    }

    // -------------------------------------------------------------- ID3v1
    private void readId3v1(Src s) throws IOException {
        byte[] b = new byte[128];
        s.readFully(b, 0, 128);
        if (b[0] != 'T' || b[1] != 'A' || b[2] != 'G') return;
        title = Text.latin(b, 3, 30).trim();
        artist = Text.latin(b, 33, 30).trim();
        album = Text.latin(b, 63, 30).trim();
        year = leadingInt(Text.latin(b, 93, 4));
        if (b[125] == 0 && b[126] != 0) track = b[126] & 0xFF;
    }

    // -------------------------------------------------------------- MP4
    private static final int A_MOOV = 0x6D6F6F76, A_UDTA = 0x75647461, A_META = 0x6D657461,
            A_ILST = 0x696C7374, A_MVHD = 0x6D766864, A_DATA = 0x64617461,
            A_NAM = 0xA96E616D, A_ART = 0xA9415254, A_AART = 0x61415254, A_ALB = 0xA9616C62,
            A_DAY = 0xA9646179, A_TRKN = 0x74726B6E, A_DISK = 0x6469736B, A_COVR = 0x636F7672;

    private boolean moovDone;

    private void readMp4(Src s, long fileSize) throws IOException {
        moovDone = false;
        atoms(s, fileSize, 0, 0);
    }

    private void atoms(Src s, long end, int depth, int parent) throws IOException {
        while (!moovDone && s.pos + 8 <= end) {
            long start = s.pos;
            long size = s.u32() & 0xFFFFFFFFL;
            int type = s.u32();
            if (size == 1) {
                size = ((long) s.u32() << 32) | (s.u32() & 0xFFFFFFFFL);
            } else if (size == 0) {
                size = end - start;
            }
            if (size < 8) return;
            long aend = start + size;
            if (type == A_MOOV || type == A_UDTA || type == A_ILST) {
                atoms(s, aend, depth + 1, type);
                if (type == A_MOOV) moovDone = true;
            } else if (type == A_META) {
                s.skip(4);
                atoms(s, aend, depth + 1, type);
            } else if (type == A_MVHD) {
                int v = s.u8();
                s.skip(3);
                long ts, dur;
                if (v == 1) {
                    s.skip(16);
                    ts = s.u32() & 0xFFFFFFFFL;
                    dur = ((long) s.u32() << 32) | (s.u32() & 0xFFFFFFFFL);
                } else {
                    s.skip(8);
                    ts = s.u32() & 0xFFFFFFFFL;
                    dur = s.u32() & 0xFFFFFFFFL;
                }
                if (ts > 0) durMs = (int) (dur * 1000 / ts);
            } else if (parent == A_ILST) {
                item(s, type, aend);
            }
            long left = aend - s.pos;
            if (left > 0) s.skip(left);
            if (s.pos >= end) return;
        }
    }

    private void item(Src s, int type, long end) throws IOException {
        // item -> 'data' (size, 'data', ver+typ(4), locale(4), payload)
        while (s.pos + 16 <= end) {
            long start = s.pos;
            int size = s.u32();
            int t = s.u32();
            if (size < 8) return;
            if (t == A_DATA) {
                s.skip(8);
                int plen = size - 16;
                if (type == A_COVR) {
                    if (artOff < 0) {
                        artOff = (int) s.pos;
                        artLen = plen;
                        artFlags = AF_MP4;
                        artType = 3;
                    }
                } else if (plen > 0 && plen <= 1024) {
                    byte[] b = new byte[plen];
                    s.readFully(b, 0, plen);
                    switch (type) {
                        case A_NAM: title = Text.utf8(b, 0, plen).trim(); break;
                        case A_ART: artist = Text.utf8(b, 0, plen).trim(); break;
                        case A_AART: albumArtist = Text.utf8(b, 0, plen).trim(); break;
                        case A_ALB: album = Text.utf8(b, 0, plen).trim(); break;
                        case A_DAY: year = leadingInt(Text.utf8(b, 0, plen)); break;
                        case A_TRKN: if (plen >= 4) track = ((b[2] & 0xFF) << 8) | (b[3] & 0xFF); break;
                        case A_DISK: if (plen >= 4) disc = ((b[2] & 0xFF) << 8) | (b[3] & 0xFF); break;
                    }
                }
                return;
            }
            long left = start + size - s.pos;
            if (left > 0) s.skip(left);
        }
    }

    // -------------------------------------------------------------- nazwa pliku
    /** Gdy brak tagow: "Wykonawca - Tytul.mp3", "01 - Tytul.mp3", "01. Tytul.mp3". */
    void fromFileName(String name) {
        String n = name;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = n.replace('_', ' ').trim();
        int num = 0, i = 0;
        while (i < n.length() && i < 3 && n.charAt(i) >= '0' && n.charAt(i) <= '9') {
            num = num * 10 + (n.charAt(i) - '0');
            i++;
        }
        if (i > 0 && i < n.length()) {
            char c = n.charAt(i);
            if (c == ' ' || c == '.' || c == '-') {
                if (track == 0) track = num;
                n = n.substring(i);
                while (n.length() > 0 && (n.charAt(0) == ' ' || n.charAt(0) == '.' || n.charAt(0) == '-')) {
                    n = n.substring(1);
                }
            }
        }
        int sep = n.indexOf(" - ");
        if (sep > 0) {
            if (artist.length() == 0) artist = n.substring(0, sep).trim();
            n = n.substring(sep + 3).trim();
        }
        if (title.length() == 0) title = n.length() > 0 ? n : name;
    }
}
