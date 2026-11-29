import java.io.IOException;

/**
 * Strumieniowy dekoder JPEG ze skalowaniem w trakcie dekodowania.
 *
 * - baseline / extended (SOF0, SOF1): pelne dekodowanie w skali 1/1, 1/2, 1/4 lub 1/8
 *   (zredukowane IDCT liczone tylko z potrzebnych wspolczynnikow),
 * - progressive (SOF2): tylko skany DC -> obraz w skali 1/8 (wystarcza na okladki
 *   z duzych plikow, a natywny dekoder telefonu czesto ich w ogole nie obsluguje).
 *
 * Pamiec: bufor jednego wiersza MCU + wynik w docelowej rozdzielczosci.
 * Duza okladka 1500x1500 nigdy nie jest trzymana w pamieci w calosci.
 */
final class Jpeg {
    int width, height;     // rozmiar wyniku
    int srcW, srcH;

    private Src s;
    private final int[][] qt = new int[4][];
    private final Huff[] dcT = new Huff[4], acT = new Huff[4];
    private int nc;
    private int[] cId, cH, cV, cQ, cTd, cTa, pred;
    private int hmax, vmax;
    private boolean progressive, adobeRgb;
    private int ri;           // restart interval
    private int bitBuf, bitCnt, marker = -1;
    private int eobrun;

    static final int[] ZZ = {
        0, 1, 8, 16, 9, 2, 3, 10, 17, 24, 32, 25, 18, 11, 4, 5,
        12, 19, 26, 33, 40, 48, 41, 34, 27, 20, 13, 6, 7, 14, 21, 28,
        35, 42, 49, 56, 57, 50, 43, 36, 29, 22, 15, 23, 30, 37, 44, 51,
        58, 59, 52, 45, 38, 31, 39, 46, 53, 60, 61, 54, 47, 55, 62, 63
    };

    private static int[][] IDCT;   // [N] -> tablica x*8+u (stalo-przecinkowo 1<<12)
    private static int[] CR_R, CB_B, CR_G, CB_G;

    private static final class Huff {
        final int[] look = new int[512];  // (len<<8)|val, 0 = dluzszy kod
        final int[] maxcode = new int[18];
        final int[] valptr = new int[17];
        final int[] mincode = new int[17];
        int[] vals;
    }

    private static synchronized void init() {
        if (IDCT != null) return;
        int[][] t = new int[9][];
        for (int n = 1; n <= 8; n <<= 1) {
            int[] tab = new int[64];
            for (int x = 0; x < n; x++) {
                for (int u = 0; u < n; u++) {
                    double cu = u == 0 ? 0.7071067811865476 : 1.0;
                    double v = cu / 2.0 * Math.cos((2 * x + 1) * u * Math.PI / (2.0 * n));
                    tab[x * 8 + u] = (int) Math.floor(v * 4096 + 0.5);
                }
            }
            t[n] = tab;
        }
        CR_R = new int[256]; CB_B = new int[256]; CR_G = new int[256]; CB_G = new int[256];
        for (int i = 0; i < 256; i++) {
            int c = i - 128;
            CR_R[i] = (91881 * c + 32768) >> 16;
            CB_B[i] = (116130 * c + 32768) >> 16;
            CR_G[i] = -46802 * c;
            CB_G[i] = -22554 * c + 32768;
        }
        IDCT = t;
    }

    /**
     * Dekoduje JPEG. target = najmniejszy pozadany bok wyniku (np. 148).
     * soiRead = true, jesli bajty FF D8 zostaly juz przeczytane.
     * Zwraca piksele RGB albo null, gdy format nieobslugiwany.
     */
    int[] decode(Src src, int target, boolean soiRead) throws IOException {
        init();
        s = src;
        if (!soiRead) {
            if (s.u8() != 0xFF || s.u8() != 0xD8) return null;
        }
        int[][] dcs = null;   // dla progressive
        int[] dcQ = null;
        while (true) {
            int m = nextMarker();
            if (m < 0) break;
            switch (m) {
                case 0xC0: case 0xC1: case 0xC2:
                    if (!sof(m == 0xC2)) return null;
                    if (progressive) {
                        dcs = new int[nc][];
                        dcQ = new int[nc];
                        for (int c = 0; c < nc; c++) dcs[c] = new int[mcusX() * cH[c] * mcusY() * cV[c]];
                    }
                    break;
                case 0xC3: case 0xC5: case 0xC6: case 0xC7: case 0xC9: case 0xCA:
                case 0xCB: case 0xCD: case 0xCE: case 0xCF:
                    return null; // bezstratny / arytmetyczny
                case 0xC4: dht(); break;
                case 0xDB: dqt(); break;
                case 0xDD: s.u16(); ri = s.u16(); break;
                case 0xEE: app14(); break;
                case 0xDA: {
                    if (nc == 0) return null;
                    int[] sc = sos();
                    if (sc == null) return null;
                    if (!progressive) {
                        if (sc[0] != nc) return null; // nieprzeplatane skany baseline - rzadkie
                        return baseline(target);
                    }
                    for (int c = 0; c < nc; c++) if (dcQ[c] == 0 && qt[cQ[c]] != null) dcQ[c] = qt[cQ[c]][0];
                    progScan(sc, dcs);
                    break;
                }
                case 0xD9:
                    if (progressive && dcs != null) return fromDc(dcs, dcQ);
                    return null;
                case 0xD8:
                case 0xD0: case 0xD1: case 0xD2: case 0xD3: case 0xD4: case 0xD5: case 0xD6: case 0xD7:
                case 0x01:
                    break;
                default: {
                    int len = s.u16();
                    s.skip(len - 2);
                }
            }
        }
        if (progressive && dcs != null) return fromDc(dcs, dcQ);
        return null;
    }

    private int mcusX() { return (srcW + hmax * 8 - 1) / (hmax * 8); }
    private int mcusY() { return (srcH + vmax * 8 - 1) / (vmax * 8); }

    private int nextMarker() throws IOException {
        if (marker >= 0) {
            int m = marker;
            marker = -1;
            return m;
        }
        int b;
        do {
            b = s.read();
            if (b < 0) return -1;
        } while (b != 0xFF);
        do {
            b = s.read();
            if (b < 0) return -1;
        } while (b == 0xFF);
        return b;
    }

    private boolean sof(boolean prog) throws IOException {
        s.u16();
        int prec = s.u8();
        srcH = s.u16();
        srcW = s.u16();
        nc = s.u8();
        if (prec != 8 || srcW <= 0 || srcH <= 0 || (nc != 1 && nc != 3)) return false;
        progressive = prog;
        cId = new int[nc]; cH = new int[nc]; cV = new int[nc]; cQ = new int[nc];
        cTd = new int[nc]; cTa = new int[nc]; pred = new int[nc];
        hmax = vmax = 1;
        for (int i = 0; i < nc; i++) {
            cId[i] = s.u8();
            int hv = s.u8();
            cH[i] = hv >> 4;
            cV[i] = hv & 15;
            cQ[i] = s.u8() & 3;
            if (cH[i] < 1 || cH[i] > 4 || cV[i] < 1 || cV[i] > 4) return false;
            if (cH[i] > hmax) hmax = cH[i];
            if (cV[i] > vmax) vmax = cV[i];
        }
        if (nc == 1) { cH[0] = cV[0] = 1; hmax = vmax = 1; }
        return true;
    }

    private void app14() throws IOException {
        int len = s.u16();
        if (len >= 14) {
            int a = s.u8(), d = s.u8(), o = s.u8(), b = s.u8(), e = s.u8();
            s.skip(6);
            int transform = s.u8();
            if (a == 'A' && d == 'd' && o == 'o' && b == 'b' && e == 'e' && transform == 0) adobeRgb = true;
            s.skip(len - 2 - 12);
        } else {
            s.skip(len - 2);
        }
    }

    private void dqt() throws IOException {
        int len = s.u16() - 2;
        while (len > 0) {
            int pq = s.u8();
            int id = pq & 3;
            boolean wide = (pq >> 4) != 0;
            int[] q = new int[64];
            for (int k = 0; k < 64; k++) q[ZZ[k]] = wide ? s.u16() : s.u8();
            qt[id] = q;
            len -= 1 + (wide ? 128 : 64);
        }
    }

    private void dht() throws IOException {
        int len = s.u16() - 2;
        while (len > 0) {
            int tc = s.u8();
            int[] counts = new int[17];
            int total = 0;
            for (int i = 1; i <= 16; i++) { counts[i] = s.u8(); total += counts[i]; }
            Huff h = new Huff();
            h.vals = new int[total];
            for (int i = 0; i < total; i++) h.vals[i] = s.u8();
            int code = 0, k = 0;
            for (int l = 1; l <= 16; l++) {
                h.valptr[l] = k;
                h.mincode[l] = code;
                for (int j = 0; j < counts[l]; j++) {
                    if (l <= 9) {
                        int shift = 9 - l;
                        int base = code << shift;
                        int e = (l << 8) | h.vals[k];
                        for (int f = 0; f < (1 << shift); f++) h.look[base + f] = e;
                    }
                    code++;
                    k++;
                }
                h.maxcode[l] = counts[l] > 0 ? code - 1 : -1;
                code <<= 1;
            }
            h.maxcode[17] = 0x7FFFFFFF;
            if ((tc >> 4) == 0) dcT[tc & 3] = h; else acT[tc & 3] = h;
            len -= 17 + total;
        }
    }

    /** Zwraca {ile komponentow, idx..., Ss, Se, Ah, Al}. */
    private int[] sos() throws IOException {
        s.u16();
        int n = s.u8();
        int[] r = new int[n + 5];
        r[0] = n;
        for (int i = 0; i < n; i++) {
            int id = s.u8();
            int t = s.u8();
            int ci = -1;
            for (int c = 0; c < nc; c++) if (cId[c] == id) ci = c;
            if (ci < 0) return null;
            cTd[ci] = t >> 4;
            cTa[ci] = t & 15;
            r[1 + i] = ci;
        }
        r[n + 1] = s.u8();
        r[n + 2] = s.u8();
        int a = s.u8();
        r[n + 3] = a >> 4;
        r[n + 4] = a & 15;
        bitCnt = 0;
        bitBuf = 0;
        marker = -1;
        eobrun = 0;
        for (int c = 0; c < nc; c++) pred[c] = 0;
        return r;
    }

    // ------------------------------------------------------------ bity
    private void fill() throws IOException {
        while (bitCnt <= 24) {
            int b = 0;
            if (marker < 0) {
                b = s.read();
                if (b < 0) {
                    b = 0;
                    marker = 0xD9;
                } else if (b == 0xFF) {
                    int b2 = s.read();
                    while (b2 == 0xFF) b2 = s.read();
                    if (b2 == 0) b = 0xFF;
                    else { marker = b2 < 0 ? 0xD9 : b2; b = 0; }
                }
            }
            bitBuf = (bitBuf << 8) | b;
            bitCnt += 8;
        }
    }

    private int bits(int n) throws IOException {
        if (bitCnt < n) fill();
        bitCnt -= n;
        return (bitBuf >>> bitCnt) & ((1 << n) - 1);
    }

    private int ext(int n) throws IOException {
        if (n == 0) return 0;
        int v = bits(n);
        if (v < (1 << (n - 1))) v += (-1 << n) + 1;
        return v;
    }

    private int huff(Huff h) throws IOException {
        if (h == null) throw new IOException("huff");
        if (bitCnt < 16) fill();
        int look = (bitBuf >>> (bitCnt - 9)) & 511;
        int e = h.look[look];
        if (e != 0) {
            bitCnt -= e >> 8;
            return e & 255;
        }
        int l = 10;
        int code = (bitBuf >>> (bitCnt - 10)) & 1023;
        while (l <= 16 && code > h.maxcode[l]) {
            l++;
            code = (bitBuf >>> (bitCnt - l)) & ((1 << l) - 1);
        }
        if (l > 16) throw new IOException("bad huff");
        bitCnt -= l;
        return h.vals[h.valptr[l] + code - h.mincode[l]];
    }

    private void restart() throws IOException {
        bitCnt = 0;
        bitBuf = 0;
        if (marker >= 0xD0 && marker <= 0xD7) {
            marker = -1;
        } else if (marker < 0) {
            // szukaj RSTn w strumieniu
            int m = nextMarker();
            if (m < 0xD0 || m > 0xD7) marker = m;
        }
        for (int c = 0; c < nc; c++) pred[c] = 0;
        eobrun = 0;
    }

    // ------------------------------------------------------------ baseline
    private int[] baseline(int target) throws IOException {
        int min = srcW < srcH ? srcW : srcH;
        int n = 8;
        // najmniejsza skala, ktora daje >= 80% celu
        while (n > 1 && (min * (n >> 1)) / 8 >= target * 4 / 5) n >>= 1;
        if (min <= target) n = 8;
        int mx = mcusX(), my = mcusY();
        width = (srcW * n + 7) / 8;
        height = (srcH * n + 7) / 8;
        int[] out = new int[width * height];
        byte[][] rows = new byte[nc][];
        int[] stride = new int[nc];
        int[][] xmap = new int[nc][];
        for (int c = 0; c < nc; c++) {
            stride[c] = mx * cH[c] * n;
            rows[c] = new byte[stride[c] * cV[c] * n];
            int[] xm = new int[width];
            for (int x = 0; x < width; x++) xm[x] = x * cH[c] / hmax;
            xmap[c] = xm;
        }
        int[] blk = new int[64];
        int[] tmp = new int[64];
        int[] tab = IDCT[n];
        int mcuRows = vmax * n;
        int restartLeft = ri;
        for (int y = 0; y < my; y++) {
            for (int x = 0; x < mx; x++) {
                if (ri > 0) {
                    if (restartLeft == 0) { restart(); restartLeft = ri; }
                    restartLeft--;
                }
                for (int c = 0; c < nc; c++) {
                    int[] q = qt[cQ[c]];
                    if (q == null) return null;
                    Huff dc = dcT[cTd[c]], ac = acT[cTa[c]];
                    byte[] row = rows[c];
                    int st = stride[c];
                    for (int by = 0; by < cV[c]; by++) {
                        for (int bx = 0; bx < cH[c]; bx++) {
                            block(c, q, dc, ac, blk, n);
                            idct(blk, tmp, tab, n, row, by * n * st + (x * cH[c] + bx) * n, st);
                        }
                    }
                }
            }
            // konwersja kolorow wiersza MCU
            int y0 = y * mcuRows;
            for (int ly = 0; ly < mcuRows; ly++) {
                int oy = y0 + ly;
                if (oy >= height) break;
                int o = oy * width;
                if (nc == 1) {
                    byte[] r0 = rows[0];
                    int b0 = ly * stride[0];
                    for (int xx = 0; xx < width; xx++) {
                        int v = r0[b0 + xx] & 0xFF;
                        out[o + xx] = (v << 16) | (v << 8) | v;
                    }
                } else {
                    byte[] r0 = rows[0], r1 = rows[1], r2 = rows[2];
                    int b0 = (ly * cV[0] / vmax) * stride[0];
                    int b1 = (ly * cV[1] / vmax) * stride[1];
                    int b2 = (ly * cV[2] / vmax) * stride[2];
                    int[] m0 = xmap[0], m1 = xmap[1], m2 = xmap[2];
                    for (int xx = 0; xx < width; xx++) {
                        out[o + xx] = rgb(r0[b0 + m0[xx]] & 0xFF, r1[b1 + m1[xx]] & 0xFF, r2[b2 + m2[xx]] & 0xFF);
                    }
                }
            }
            if ((y & 3) == 3) Thread.yield();
            Covers.pause();
        }
        return out;
    }

    private int rgb(int Y, int cb, int cr) {
        int r, g, b;
        if (adobeRgb) {
            r = Y; g = cb; b = cr;
        } else {
            r = Y + CR_R[cr];
            g = Y + ((CB_G[cb] + CR_G[cr]) >> 16);
            b = Y + CB_B[cb];
            if (r < 0) r = 0; else if (r > 255) r = 255;
            if (g < 0) g = 0; else if (g > 255) g = 255;
            if (b < 0) b = 0; else if (b > 255) b = 255;
        }
        return (r << 16) | (g << 8) | b;
    }

    private static final int[] ZERO = new int[64];

    private void block(int c, int[] q, Huff dc, Huff ac, int[] blk, int n) throws IOException {
        System.arraycopy(ZERO, 0, blk, 0, 64);
        int t = huff(dc);
        pred[c] += ext(t);
        blk[0] = pred[c] * q[0];
        for (int k = 1; k < 64; ) {
            int rs = huff(ac);
            int r = rs >> 4, sz = rs & 15;
            if (sz == 0) {
                if (r != 15) break;
                k += 16;
                continue;
            }
            k += r;
            if (k > 63) break;
            int v = ext(sz);
            int z = ZZ[k];
            if ((z & 7) < n && (z >> 3) < n) blk[z] = v * q[z];
            k++;
        }
    }

    /** Zredukowane IDCT n x n, zapis do bufora wiersza. */
    private static void idct(int[] blk, int[] tmp, int[] tab, int n, byte[] dst, int off, int stride) {
        if (n == 1) {
            int v = ((blk[0] + 4) >> 3) + 128;
            if (v < 0) v = 0; else if (v > 255) v = 255;
            dst[off] = (byte) v;
            return;
        }
        // wiersze
        for (int v = 0; v < n; v++) {
            int r = v * 8;
            boolean zero = true;
            for (int u = 1; u < n; u++) if (blk[r + u] != 0) { zero = false; break; }
            if (zero) {
                int d = (blk[r] * tab[0]) >> 9;
                for (int x = 0; x < n; x++) tmp[r + x] = d;
                continue;
            }
            for (int x = 0; x < n; x++) {
                int sum = 0;
                int tb = x * 8;
                for (int u = 0; u < n; u++) sum += tab[tb + u] * blk[r + u];
                tmp[r + x] = sum >> 9;
            }
        }
        // kolumny
        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                int sum = 0;
                int tb = y * 8;
                for (int v = 0; v < n; v++) sum += tab[tb + v] * tmp[v * 8 + x];
                int val = ((sum + 16384) >> 15) + 128;
                if (val < 0) val = 0; else if (val > 255) val = 255;
                dst[off + y * stride + x] = (byte) val;
            }
        }
    }

    // ------------------------------------------------------------ progressive (tylko DC)
    private void progScan(int[] sc, int[][] dcs) throws IOException {
        int n = sc[0];
        int ss = sc[n + 1], ah = sc[n + 3], al = sc[n + 4];
        if (ss != 0) {
            skipEntropy();
            return;
        }
        int mx = mcusX(), my = mcusY();
        int restartLeft = ri;
        if (n == 1) {
            int c = sc[1];
            int bw = mx * cH[c];
            int compW = (srcW * cH[c] + hmax - 1) / hmax;
            int compH = (srcH * cV[c] + vmax - 1) / vmax;
            int bxN = (compW + 7) / 8, byN = (compH + 7) / 8;
            int[] d = dcs[c];
            for (int by = 0; by < byN; by++) {
                for (int bx = 0; bx < bxN; bx++) {
                    if (ri > 0) {
                        if (restartLeft == 0) { restart(); restartLeft = ri; }
                        restartLeft--;
                    }
                    int i = by * bw + bx;
                    if (ah == 0) {
                        pred[c] += ext(huff(dcT[cTd[c]]));
                        d[i] = pred[c] << al;
                    } else if (bits(1) != 0) {
                        d[i] |= 1 << al;
                    }
                }
            }
        } else {
            for (int y = 0; y < my; y++) {
                for (int x = 0; x < mx; x++) {
                    if (ri > 0) {
                        if (restartLeft == 0) { restart(); restartLeft = ri; }
                        restartLeft--;
                    }
                    for (int k = 0; k < n; k++) {
                        int c = sc[1 + k];
                        int bw = mx * cH[c];
                        int[] d = dcs[c];
                        for (int v = 0; v < cV[c]; v++) {
                            for (int h = 0; h < cH[c]; h++) {
                                int i = (y * cV[c] + v) * bw + x * cH[c] + h;
                                if (ah == 0) {
                                    pred[c] += ext(huff(dcT[cTd[c]]));
                                    d[i] = pred[c] << al;
                                } else if (bits(1) != 0) {
                                    d[i] |= 1 << al;
                                }
                            }
                        }
                    }
                }
            }
        }
        // marker po skanie zostanie odczytany przez nextMarker()
        if (marker < 0) {
            bitCnt = 0;
        }
    }

    /** Pomija dane skanu AC (nie sa potrzebne do miniatury). */
    private void skipEntropy() throws IOException {
        while (true) {
            int b = s.read();
            if (b < 0) { marker = 0xD9; return; }
            if (b != 0xFF) continue;
            int b2 = s.read();
            while (b2 == 0xFF) b2 = s.read();
            if (b2 < 0) { marker = 0xD9; return; }
            if (b2 == 0 || (b2 >= 0xD0 && b2 <= 0xD7)) continue;
            marker = b2;
            return;
        }
    }

    private int[] fromDc(int[][] dcs, int[] dcQ) {
        width = (srcW + 7) / 8;
        height = (srcH + 7) / 8;
        int[] out = new int[width * height];
        int mx = mcusX();
        int[] v = new int[3];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                for (int c = 0; c < nc; c++) {
                    int bw = mx * cH[c];
                    int bx = x * cH[c] / hmax, by = y * cV[c] / vmax;
                    int dc = dcs[c][by * bw + bx] * dcQ[c];
                    int val = ((dc + 4) >> 3) + 128;
                    if (val < 0) val = 0; else if (val > 255) val = 255;
                    v[c] = val;
                }
                out[y * width + x] = nc == 1 ? (v[0] * 0x10101) : rgb(v[0], v[1], v[2]);
            }
        }
        return out;
    }
}
