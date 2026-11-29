import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/** Operacje na pikselach: skalowanie, kadrowanie, odbicia, rozmyte tlo, format cache. */
final class Img {

    /** Wycina kwadrat ze srodka. dims[0..1] = w,h (wejscie i wyjscie). */
    static int[] square(int[] p, int[] dims) {
        int w = dims[0], h = dims[1];
        if (w == h) return p;
        int s = w < h ? w : h;
        // lekko prostokatne okladki (np. 500x498) - nie tniemy, tylko skalujemy
        if ((w > h ? w - h : h - w) * 50 < s) return p;
        int x0 = (w - s) / 2, y0 = (h - s) / 2;
        int[] o = new int[s * s];
        for (int y = 0; y < s; y++) System.arraycopy(p, (y + y0) * w + x0, o, y * s, s);
        dims[0] = dims[1] = s;
        return o;
    }

    /** Skalowanie: usrednianie powierzchni przy zmniejszaniu, dwuliniowe przy powiekszaniu. */
    static int[] scale(int[] src, int sw, int sh, int dw, int dh) {
        if (sw == dw && sh == dh) return src;
        if (dw > sw || dh > sh) return bilinear(src, sw, sh, dw, dh);
        int[] dst = new int[dw * dh];
        int[] xs = new int[dw + 1];
        for (int x = 0; x <= dw; x++) xs[x] = x * sw / dw;
        int[] ar = new int[dw], ag = new int[dw], ab = new int[dw];
        for (int y = 0; y < dh; y++) {
            int y0 = y * sh / dh, y1 = (y + 1) * sh / dh;
            if (y1 <= y0) y1 = y0 + 1;
            for (int x = 0; x < dw; x++) { ar[x] = 0; ag[x] = 0; ab[x] = 0; }
            for (int sy = y0; sy < y1; sy++) {
                int row = sy * sw;
                for (int x = 0; x < dw; x++) {
                    int x0 = xs[x], x1 = xs[x + 1];
                    if (x1 <= x0) x1 = x0 + 1;
                    int r = 0, g = 0, b = 0;
                    for (int sx = x0; sx < x1; sx++) {
                        int c = src[row + sx];
                        r += (c >> 16) & 255;
                        g += (c >> 8) & 255;
                        b += c & 255;
                    }
                    ar[x] += r; ag[x] += g; ab[x] += b;
                }
            }
            int o = y * dw;
            int rows = y1 - y0;
            for (int x = 0; x < dw; x++) {
                int x0 = xs[x], x1 = xs[x + 1];
                if (x1 <= x0) x1 = x0 + 1;
                int cnt = rows * (x1 - x0);
                dst[o + x] = ((ar[x] / cnt) << 16) | ((ag[x] / cnt) << 8) | (ab[x] / cnt);
            }
        }
        return dst;
    }

    static int[] bilinear(int[] src, int sw, int sh, int dw, int dh) {
        int[] dst = new int[dw * dh];
        for (int y = 0; y < dh; y++) {
            int fy = ((y * 2 + 1) * sh * 128 / dh - 128);   // *256
            if (fy < 0) fy = 0;
            int y0 = fy >> 8, wy = fy & 255;
            int y1 = y0 + 1 < sh ? y0 + 1 : y0;
            for (int x = 0; x < dw; x++) {
                int fx = ((x * 2 + 1) * sw * 128 / dw - 128);
                if (fx < 0) fx = 0;
                int x0 = fx >> 8, wx = fx & 255;
                int x1 = x0 + 1 < sw ? x0 + 1 : x0;
                dst[y * dw + x] = mix(mix(src[y0 * sw + x0], src[y0 * sw + x1], wx),
                                      mix(src[y1 * sw + x0], src[y1 * sw + x1], wx), wy);
            }
        }
        return dst;
    }

    /** Miesza dwa kolory RGB, t = 0..256 (0 = a). */
    static int mix(int a, int b, int t) {
        int it = 256 - t;
        int r = (((a >> 16) & 255) * it + ((b >> 16) & 255) * t) >> 8;
        int g = (((a >> 8) & 255) * it + ((b >> 8) & 255) * t) >> 8;
        int bl = ((a & 255) * it + (b & 255) * t) >> 8;
        return (r << 16) | (g << 8) | bl;
    }

    /** Przyciemnia / rozjasnia. f = 0..256 (mnoznik), add = skladnik dodany do kazdego kanalu. */
    static void tone(int[] p, int f, int add) {
        for (int i = 0; i < p.length; i++) {
            int c = p[i];
            int r = (((c >> 16) & 255) * f >> 8) + add;
            int g = (((c >> 8) & 255) * f >> 8) + add;
            int b = ((c & 255) * f >> 8) + add;
            if (r > 255) r = 255; if (g > 255) g = 255; if (b > 255) b = 255;
            p[i] = (r << 16) | (g << 8) | b;
        }
    }

    /** Odbicie lustrzane dolnej czesci obrazka z zanikajaca przezroczystoscia. */
    static Image reflection(int[] p, int w, int h, int rh, int a0) {
        int[] o = new int[w * rh];
        for (int y = 0; y < rh; y++) {
            int a = a0 * (rh - y) / rh;
            a = a * (rh - y) / rh; // zanik kwadratowy - ladniejszy
            int src = (h - 1 - y) * w;
            int al = a << 24;
            for (int x = 0; x < w; x++) o[y * w + x] = al | (p[src + x] & 0xFFFFFF);
        }
        return Image.createRGBImage(o, w, rh, true);
    }

    /** Dodaje cienka jasna ramke + polysk w gornej czesci (szklany wyglad okladki). */
    static void glassFrame(int[] p, int w, int h, int gloss) {
        for (int x = 0; x < w; x++) {
            p[x] = mix(p[x], 0xFFFFFF, 110);
            p[(h - 1) * w + x] = mix(p[(h - 1) * w + x], 0x000000, 90);
        }
        for (int y = 0; y < h; y++) {
            p[y * w] = mix(p[y * w], 0xFFFFFF, 70);
            p[y * w + w - 1] = mix(p[y * w + w - 1], 0x000000, 60);
        }
        if (gloss <= 0) return;
        // ukosny refleks swiatla w gornej czesci
        int lim = h * 45 / 100;
        int strength = gloss == 1 ? 26 : 46;
        for (int y = 1; y < lim; y++) {
            int t = strength * (lim - y) / lim;
            int edge = w - (y * w / lim) / 2;
            for (int x = 1; x < edge && x < w - 1; x++) {
                int i = y * w + x;
                p[i] = mix(p[i], 0xFFFFFF, t);
            }
        }
    }

    // ------------------------------------------------------------ cache: RGB565
    static byte[] to565(int[] p, int w, int h) {
        byte[] b = new byte[4 + w * h * 2];
        b[0] = (byte) (w >> 8); b[1] = (byte) w; b[2] = (byte) (h >> 8); b[3] = (byte) h;
        int o = 4;
        for (int i = 0; i < w * h; i++) {
            int c = p[i];
            int v = ((c >> 8) & 0xF800) | ((c >> 5) & 0x07E0) | ((c >> 3) & 0x001F);
            b[o++] = (byte) (v >> 8);
            b[o++] = (byte) v;
        }
        return b;
    }

    /** dims[0..1] dostaja wymiary. */
    static int[] from565(byte[] b, int[] dims) {
        if (b == null || b.length < 4) return null;
        int w = ((b[0] & 255) << 8) | (b[1] & 255);
        int h = ((b[2] & 255) << 8) | (b[3] & 255);
        if (w <= 0 || h <= 0 || b.length < 4 + w * h * 2) return null;
        int[] p = new int[w * h];
        int o = 4;
        for (int i = 0; i < w * h; i++) {
            int v = ((b[o] & 255) << 8) | (b[o + 1] & 255);
            o += 2;
            int r = (v >> 11) & 31, g = (v >> 5) & 63, bl = v & 31;
            p[i] = (((r << 3) | (r >> 2)) << 16) | (((g << 2) | (g >> 4)) << 8) | ((bl << 3) | (bl >> 2));
        }
        dims[0] = w;
        dims[1] = h;
        return p;
    }

    // ------------------------------------------------------------ natywny obraz -> piksele
    /** Pobiera piksele z obrazu pasami, od razu zmniejszajac do maxSide (oszczedza pamiec). */
    static int[] fromImage(Image im, int maxSide, int[] dims) {
        int w = im.getWidth(), h = im.getHeight();
        if (maxSide < 16) maxSide = 16;
        int f = 1;
        while ((w / (f * 2)) >= maxSide && (h / (f * 2)) >= maxSide) f *= 2;
        int dw = w / f, dh = h / f;
        if (dw < 1) dw = 1;
        if (dh < 1) dh = 1;
        int[] out = new int[dw * dh];
        int[] band = new int[w * f];
        for (int y = 0; y < dh; y++) {
            im.getRGB(band, 0, w, 0, y * f, w, f);
            for (int x = 0; x < dw; x++) {
                int r = 0, g = 0, b = 0;
                for (int yy = 0; yy < f; yy++) {
                    int base = yy * w + x * f;
                    for (int xx = 0; xx < f; xx++) {
                        int c = band[base + xx];
                        r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255;
                    }
                }
                int n = f * f;
                out[y * dw + x] = ((r / n) << 16) | ((g / n) << 8) | (b / n);
            }
        }
        dims[0] = dw;
        dims[1] = dh;
        return out;
    }

    // ------------------------------------------------------------ rozmyte tlo
    /**
     * Buduje nieprzezroczyste tlo W x H z mocno rozmytej okladki.
     * Rysowane wierszami do mutowalnego obrazu - bez wielkiej tablicy.
     */
    static Image blurBackground(int[] p, int pw, int ph, int W, int H, boolean light, int tint) {
        int tw = 6, th = 8;
        int[] tiny = scale(p, pw, ph, tw, th);
        // wzmocnij nasycenie i przyciemnij/rozjasnij
        for (int i = 0; i < tiny.length; i++) {
            int c = tiny[i];
            c = mix(c, tint, 60);
            tiny[i] = light ? mix(c, 0xFFFFFF, 150) : mix(c, 0x000000, 120);
        }
        Image im = Image.createImage(W, H);
        Graphics g = im.getGraphics();
        int[] row = new int[W];
        int[] xi = new int[W], xw = new int[W];
        for (int x = 0; x < W; x++) {
            int fx = ((x * 2 + 1) * tw * 128 / W) - 128;
            if (fx < 0) fx = 0;
            xi[x] = fx >> 8;
            xw[x] = fx & 255;
        }
        int bottomStart = H * 55 / 100;
        for (int y = 0; y < H; y++) {
            int fy = ((y * 2 + 1) * th * 128 / H) - 128;
            if (fy < 0) fy = 0;
            int y0 = fy >> 8, wy = fy & 255;
            int y1 = y0 + 1 < th ? y0 + 1 : y0;
            // wygladzenie wagi (smoothstep) zeby nie bylo widac siatki
            wy = (wy * wy * (768 - 2 * wy)) >> 16;
            int shade = 0;
            if (y > bottomStart) shade = (y - bottomStart) * 110 / (H - bottomStart);
            for (int x = 0; x < W; x++) {
                int x0 = xi[x];
                int x1 = x0 + 1 < tw ? x0 + 1 : x0;
                int wx = xw[x];
                wx = (wx * wx * (768 - 2 * wx)) >> 16;
                int c = mix(mix(tiny[y0 * tw + x0], tiny[y0 * tw + x1], wx),
                            mix(tiny[y1 * tw + x0], tiny[y1 * tw + x1], wx), wy);
                if (shade > 0) c = mix(c, light ? 0xFFFFFF : 0x000000, shade);
                // delikatny szum - usuwa pasy (banding) na ekranie 18-bit
                if (((x ^ y) & 1) == 1) c = mix(c, 0x808080, 3);
                row[x] = c;
            }
            g.drawRGB(row, 0, W, 0, y, W, 1, false);
            if ((y & 15) == 0) Covers.pause();
        }
        return im;
    }
}
