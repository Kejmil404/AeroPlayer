import java.io.IOException;

/**
 * Strumieniowy dekoder PNG ze zmniejszaniem w trakcie czytania.
 * W pamieci sa tylko dwa wiersze zrodla i jeden wiersz sum - okladka PNG 640x640
 * (521 KB pliku, 1,6 MB po rozpakowaniu) nie trafia do pamieci w calosci.
 * Obsluguje 8 i 16 bitow, szarosc, RGB, palete, kanal alfa (na czarne tlo). Bez przeplotu.
 */
final class Png {
    int width, height;

    private Src s;
    private int chunkLeft;
    private boolean inIdat;

    /** sigRead = true, jesli dwa pierwsze bajty (0x89 'P') zostaly juz przeczytane. */
    int[] decode(Src src, int target, boolean sigRead) throws IOException {
        s = src;
        if (!sigRead) {
            if (s.u8() != 0x89 || s.u8() != 'P') return null;
        }
        if (s.u8() != 'N' || s.u8() != 'G') return null;
        s.skip(4);
        int w = 0, h = 0, depth = 0, ctype = 0, interlace = 0;
        int[] pal = null;
        while (true) {
            int len = s.u32();
            int type = s.u32();
            if (type == 0x49484452) {          // IHDR
                w = s.u32();
                h = s.u32();
                depth = s.u8();
                ctype = s.u8();
                s.u8();
                s.u8();
                interlace = s.u8();
                s.skip(len - 13 + 4);
            } else if (type == 0x504C5445) {   // PLTE
                pal = new int[256];
                for (int i = 0; i < len / 3 && i < 256; i++) pal[i] = (s.u8() << 16) | (s.u8() << 8) | s.u8();
                s.skip(len - (len / 3) * 3 + 4);
            } else if (type == 0x49444154) {   // IDAT
                if (w <= 0 || h <= 0 || interlace != 0) return null;
                if (ctype == 3 && pal == null) return null;
                chunkLeft = len;
                inIdat = true;
                return pixels(w, h, depth, ctype, pal, target);
            } else if (type == 0x49454E44) {   // IEND
                return null;
            } else {
                s.skip(len + 4);
            }
        }
    }

    /** Kolejny bajt danych obrazu - przez granice wielu blokow IDAT. */
    private int next() throws IOException {
        while (chunkLeft == 0) {
            if (!inIdat) return -1;
            s.skip(4);                         // CRC
            int len = s.u32();
            int type = s.u32();
            if (type != 0x49444154) { inIdat = false; return -1; }
            chunkLeft = len;
        }
        chunkLeft--;
        return s.read();
    }

    private int[] pixels(int w, int h, int depth, int ctype, int[] pal, int target) throws IOException {
        int ch;
        switch (ctype) {
            case 0: ch = 1; break;
            case 2: ch = 3; break;
            case 3: ch = 1; break;
            case 4: ch = 2; break;
            case 6: ch = 4; break;
            default: return null;
        }
        if (depth != 1 && depth != 2 && depth != 4 && depth != 8 && depth != 16) return null;
        int bitsPx = ch * depth;
        int bpp = Math.max(1, bitsPx / 8);
        int rowBytes = (w * bitsPx + 7) / 8;
        int min = w < h ? w : h;
        int f = Math.max(1, min / Math.max(1, target));   // calkowity wspolczynnik: wynik >= target
        int ow = w / f, oh = h / f;
        if (ow < 1) ow = 1;
        if (oh < 1) oh = 1;
        int[] out = new int[ow * oh];
        int[] ar = new int[ow], ag = new int[ow], ab = new int[ow];
        byte[] prev = new byte[rowBytes], cur = new byte[rowBytes];

        Inflate inf = new Inflate(new Inflate.In() {
            public int next() throws IOException { return Png.this.next(); }
        });
        inf.zlibHeader();
        byte[] ft = new byte[1];
        int cnt = f * f;
        int usedW = ow * f;
        for (int y = 0; y < h; y++) {
            if (inf.read(ft, 0, 1) != 1) break;
            int got = 0;
            while (got < rowBytes) {
                int r = inf.read(cur, got, rowBytes - got);
                if (r <= 0) break;
                got += r;
            }
            unfilter(ft[0], cur, prev, bpp, rowBytes);
            int oy = y / f;
            if (oy < oh) {
                for (int x = 0; x < usedW; x++) {
                    int c = pixel(cur, x, depth, ctype, pal);
                    int o = x / f;
                    ar[o] += (c >> 16) & 255;
                    ag[o] += (c >> 8) & 255;
                    ab[o] += c & 255;
                }
                if (y % f == f - 1) {
                    int base = oy * ow;
                    for (int x = 0; x < ow; x++) {
                        out[base + x] = ((ar[x] / cnt) << 16) | ((ag[x] / cnt) << 8) | (ab[x] / cnt);
                        ar[x] = 0; ag[x] = 0; ab[x] = 0;
                    }
                }
            }
            byte[] t = prev; prev = cur; cur = t;
            if ((y & 15) == 15) {
                Thread.yield();
                Covers.pause();
            }
        }
        width = ow;
        height = oh;
        return out;
    }

    private static void unfilter(int type, byte[] cur, byte[] prev, int bpp, int n) {
        switch (type) {
            case 1:
                for (int i = bpp; i < n; i++) cur[i] = (byte) (cur[i] + cur[i - bpp]);
                break;
            case 2:
                for (int i = 0; i < n; i++) cur[i] = (byte) (cur[i] + prev[i]);
                break;
            case 3:
                for (int i = 0; i < n; i++) {
                    int a = i >= bpp ? cur[i - bpp] & 255 : 0;
                    cur[i] = (byte) (cur[i] + ((a + (prev[i] & 255)) >> 1));
                }
                break;
            case 4:
                for (int i = 0; i < n; i++) {
                    int a = i >= bpp ? cur[i - bpp] & 255 : 0;
                    int b = prev[i] & 255;
                    int c = i >= bpp ? prev[i - bpp] & 255 : 0;
                    int p = a + b - c;
                    int pa = p > a ? p - a : a - p, pb = p > b ? p - b : b - p, pc = p > c ? p - c : c - p;
                    int pr = (pa <= pb && pa <= pc) ? a : (pb <= pc ? b : c);
                    cur[i] = (byte) (cur[i] + pr);
                }
                break;
        }
    }

    private static int pixel(byte[] row, int x, int depth, int ctype, int[] pal) {
        if (depth < 8) {
            int ppb = 8 / depth;
            int v = (row[x / ppb] & 255) >> (8 - depth * (x % ppb + 1)) & ((1 << depth) - 1);
            if (ctype == 3) return pal[v];
            v = v * 255 / ((1 << depth) - 1);
            return v * 0x10101;
        }
        int step = depth == 16 ? 2 : 1;
        switch (ctype) {
            case 0: { int g = row[x * step] & 255; return g * 0x10101; }
            case 3: return pal[row[x] & 255];
            case 4: {
                int i = x * 2 * step;
                int g = row[i] & 255, a = row[i + step] & 255;
                g = g * a / 255;
                return g * 0x10101;
            }
            case 2: {
                int i = x * 3 * step;
                return ((row[i] & 255) << 16) | ((row[i + step] & 255) << 8) | (row[i + 2 * step] & 255);
            }
            default: {
                int i = x * 4 * step;
                int a = row[i + 3 * step] & 255;
                int r = (row[i] & 255) * a / 255, g = (row[i + step] & 255) * a / 255, b = (row[i + 2 * step] & 255) * a / 255;
                return (r << 16) | (g << 8) | b;
            }
        }
    }
}
