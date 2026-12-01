import java.io.IOException;

/**
 * Dekompresja DEFLATE (RFC 1951) - CLDC nie ma java.util.zip.
 * Dziala strumieniowo: read() oddaje kolejne bajty, w pamieci tylko okno 32 KB.
 */
final class Inflate {
    /** Zrodlo skompresowanych bajtow (-1 = koniec). */
    interface In {
        int next() throws IOException;
    }

    private final In in;
    private int bitBuf, bitCnt;
    private boolean eof;

    private final byte[] win = new byte[32768];
    private int wpos;

    private static final int HEADER = 0, STORED = 1, HUFF = 2, DONE = 3;
    private int state = HEADER;
    private boolean last;
    private int storedLeft;
    private int copyLen, copyDist;
    private Huff lit, dist;

    private static Huff FIXED_LIT, FIXED_DIST;

    private static final int[] LBASE = { 3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31,
        35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258 };
    private static final int[] LEXT = { 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2,
        3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0 };
    private static final int[] DBASE = { 1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193,
        257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577 };
    private static final int[] DEXT = { 0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6,
        7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13 };
    private static final int[] CLORDER = { 16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15 };

    /** Kanoniczne drzewo Huffmana z tablica szybkiego dekodowania (9 bitow). */
    private static final class Huff {
        final int[] fast = new int[512];   // (dlugosc << 16) | symbol, 0 = kod dluzszy
        final short[] count = new short[16];
        final short[] sym;

        Huff(int[] lens, int n) {
            sym = new short[n];
            for (int i = 0; i < n; i++) count[lens[i]]++;
            count[0] = 0;
            short[] offs = new short[16];
            for (int l = 1; l < 16; l++) offs[l] = (short) (offs[l - 1] + count[l - 1]);
            for (int i = 0; i < n; i++) if (lens[i] != 0) sym[offs[lens[i]]++] = (short) i;
            // tablica szybka: kody sa czytane od najmlodszego bitu, wiec odwracamy
            int code = 0;
            int[] next = new int[16];
            for (int l = 1; l < 16; l++) {
                code = (code + count[l - 1]) << 1;
                next[l] = code;
            }
            for (int i = 0; i < n; i++) {
                int l = lens[i];
                if (l == 0 || l > 9) continue;
                int c = next[l]++;
                int r = 0;
                for (int b = 0; b < l; b++) r |= ((c >> b) & 1) << (l - 1 - b);
                for (int k = r; k < 512; k += 1 << l) fast[k] = (l << 16) | i;
            }
        }
    }

    Inflate(In in) {
        this.in = in;
        synchronized (Inflate.class) {
            if (FIXED_LIT == null) {
                int[] l = new int[288];
                for (int i = 0; i < 144; i++) l[i] = 8;
                for (int i = 144; i < 256; i++) l[i] = 9;
                for (int i = 256; i < 280; i++) l[i] = 7;
                for (int i = 280; i < 288; i++) l[i] = 8;
                FIXED_LIT = new Huff(l, 288);
                int[] d = new int[30];
                for (int i = 0; i < 30; i++) d[i] = 5;
                FIXED_DIST = new Huff(d, 30);
            }
        }
    }

    /** Pomija naglowek zlib (2 bajty). */
    void zlibHeader() throws IOException {
        int cmf = in.next(), flg = in.next();
        if ((cmf & 15) != 8 || ((cmf << 8) | flg) % 31 != 0) throw new IOException("zlib");
        if ((flg & 0x20) != 0) throw new IOException("zlib dict");
    }

    private void need(int n) throws IOException {
        while (bitCnt < n) {
            int b = eof ? -1 : in.next();
            if (b < 0) { eof = true; b = 0; }
            bitBuf |= b << bitCnt;
            bitCnt += 8;
        }
    }

    private int bits(int n) throws IOException {
        if (n == 0) return 0;
        need(n);
        int v = bitBuf & ((1 << n) - 1);
        bitBuf >>>= n;
        bitCnt -= n;
        return v;
    }

    private int decode(Huff h) throws IOException {
        need(9);
        int e = h.fast[bitBuf & 511];
        if (e != 0) {
            int l = e >>> 16;
            bitBuf >>>= l;
            bitCnt -= l;
            return e & 0xFFFF;
        }
        // wolna sciezka (kody > 9 bitow) - bit po bicie
        int code = 0, first = 0, index = 0;
        for (int l = 1; l < 16; l++) {
            code |= bits(1);
            int c = h.count[l];
            if (code - c < first) return h.sym[index + (code - first)];
            index += c;
            first += c;
            first <<= 1;
            code <<= 1;
        }
        throw new IOException("huff");
    }

    private void dynamic() throws IOException {
        int nlen = bits(5) + 257, ndist = bits(5) + 1, ncode = bits(4) + 4;
        int[] cl = new int[19];
        for (int i = 0; i < ncode; i++) cl[CLORDER[i]] = bits(3);
        Huff ch = new Huff(cl, 19);
        int[] lens = new int[nlen + ndist];
        int i = 0;
        while (i < nlen + ndist) {
            int sym = decode(ch);
            if (sym < 16) {
                lens[i++] = sym;
            } else {
                int rep, val = 0;
                if (sym == 16) {
                    if (i == 0) throw new IOException("rep");
                    val = lens[i - 1];
                    rep = 3 + bits(2);
                } else if (sym == 17) {
                    rep = 3 + bits(3);
                } else {
                    rep = 11 + bits(7);
                }
                while (rep-- > 0 && i < lens.length) lens[i++] = val;
            }
        }
        int[] ll = new int[nlen];
        int[] dl = new int[ndist];
        System.arraycopy(lens, 0, ll, 0, nlen);
        System.arraycopy(lens, nlen, dl, 0, ndist);
        lit = new Huff(ll, nlen);
        dist = new Huff(dl, ndist);
    }

    private void put(byte b) {
        win[wpos] = b;
        wpos = (wpos + 1) & 32767;
    }

    /** Czyta do len bajtow; zwraca liczbe albo -1 na koncu. */
    int read(byte[] out, int off, int len) throws IOException {
        int n = 0;
        while (n < len) {
            if (copyLen > 0) {
                int src = (wpos - copyDist) & 32767;
                while (copyLen > 0 && n < len) {
                    byte b = win[src];
                    src = (src + 1) & 32767;
                    put(b);
                    out[off + n++] = b;
                    copyLen--;
                }
                continue;
            }
            switch (state) {
                case DONE:
                    return n == 0 ? -1 : n;
                case HEADER: {
                    last = bits(1) == 1;
                    int type = bits(2);
                    if (type == 0) {
                        bitBuf = 0;   // wyrownanie do bajtu
                        bitCnt = 0;
                        int l = in.next() | (in.next() << 8);
                        in.next();
                        in.next();
                        storedLeft = l;
                        state = STORED;
                    } else if (type == 1) {
                        lit = FIXED_LIT;
                        dist = FIXED_DIST;
                        state = HUFF;
                    } else if (type == 2) {
                        dynamic();
                        state = HUFF;
                    } else {
                        throw new IOException("block");
                    }
                    break;
                }
                case STORED:
                    if (storedLeft == 0) {
                        state = last ? DONE : HEADER;
                        break;
                    }
                    int b = in.next();
                    if (b < 0) { state = DONE; break; }
                    put((byte) b);
                    out[off + n++] = (byte) b;
                    storedLeft--;
                    break;
                case HUFF: {
                    int sym = decode(lit);
                    if (sym < 256) {
                        put((byte) sym);
                        out[off + n++] = (byte) sym;
                    } else if (sym == 256) {
                        state = last ? DONE : HEADER;
                    } else {
                        sym -= 257;
                        if (sym >= 29) throw new IOException("len");
                        copyLen = LBASE[sym] + bits(LEXT[sym]);
                        int ds = decode(dist);
                        if (ds >= 30) throw new IOException("dist");
                        copyDist = DBASE[ds] + bits(DEXT[ds]);
                    }
                    break;
                }
            }
            if (eof && state != DONE && copyLen == 0 && bitCnt <= 0) throw new IOException("eof");
        }
        return n;
    }
}
