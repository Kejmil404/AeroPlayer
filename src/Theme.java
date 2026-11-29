import java.util.Hashtable;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Motyw "aero": wszystkie gradienty, szklane panele i kule sa renderowane RAZ
 * (przy starcie / zmianie koloru) do obrazkow, a potem tylko kopiowane na ekran.
 */
final class Theme {
    static int W, H;
    static Font fS, fSB, fM, fMB, fL;
    static int HDR, FTR, ROW, MENU;
    // uklad ekranu odtwarzania (liczony raz, z uwzglednieniem rozmiaru czcionek telefonu)
    static int npOb, npOs, npGap, npCy, npNotchW, npNotchD, npFloor, npTy;
    static Font npLabel;
    static int cAccent, cAccentHi, cAccentLo, cText, cDim, cSelText, cBg;
    static int cHi;             // akcent czytelny na tle (jasny w ciemnym motywie, ciemny w jasnym)
    static int serial;          // zmienia sie przy kazdej przebudowie
    static Image bg;

    private static final Hashtable cache = new Hashtable();

    static final int[] HUES = { 205, 188, 168, 140, 95, 50, 32, 18, 0, 340, 318, 285, 255, 228, -1 };
    static final String[] NAMES = { "Aero niebieski", "Turkus", "Morski", "Zielony", "Limonka", "Z\u0142oty",
        "Pomara\u0144cz", "Mied\u017A", "Czerwony", "Malina", "R\u00F3\u017C", "Fiolet", "Indygo", "Szafir", "Grafit" };

    static int hsv(int h, int s, int v) {
        if (h < 0) { s = 0; h = 0; }
        h %= 360;
        int region = h / 60, rem = (h % 60) * 255 / 60;
        int p = (v * (255 - s)) / 255;
        int q = (v * (255 - (s * rem) / 255)) / 255;
        int t = (v * (255 - (s * (255 - rem)) / 255)) / 255;
        int r, g, b;
        switch (region) {
            case 0: r = v; g = t; b = p; break;
            case 1: r = q; g = v; b = p; break;
            case 2: r = p; g = v; b = t; break;
            case 3: r = p; g = q; b = v; break;
            case 4: r = t; g = p; b = v; break;
            default: r = v; g = p; b = q;
        }
        return (r << 16) | (g << 8) | b;
    }

    static synchronized void build(int w, int h) {
        W = w;
        H = h;
        fS = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        fSB = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_SMALL);
        fM = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_MEDIUM);
        fMB = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_MEDIUM);
        fL = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, Font.SIZE_LARGE);
        HDR = fSB.getHeight() + 8;
        FTR = fS.getHeight() + 8;
        int list = Math.max(28, Math.min(40, w * 15 / 100));
        ROW = Math.max(list + 6, fM.getHeight() + fS.getHeight() + 6);
        MENU = Math.max(fM.getHeight() + 12, 28);

        // --- ekran odtwarzania: od dolu - przyciski w wcieciu paska, nad nimi czas, postep, tytul
        npNotchD = Math.max(6, FTR - 4);
        int slant = Math.max(2, npNotchD / 3);
        // napisy na pasku: pogrubione, a gdy nie ma miejsca - zwykle
        npLabel = fSB;
        if (w - 2 * (Math.max(fSB.stringWidth("Opcje"), fSB.stringWidth("Wstecz")) + 10) < 2 * (19 + 4 + 28 + slant + 3)) npLabel = fS;
        int labels = Math.max(npLabel.stringWidth("Opcje"), npLabel.stringWidth("Wstecz")) + 10;
        int avail = w - 2 * labels;
        // przyciski nie moga wchodzic na napisy; moga lekko zachodzic na skosy wciecia
        int ob = Math.min(46, w * 19 / 100);
        while (ob > 28 && ob / 2 + 4 + ob * 3 / 4 > avail / 2 - 2) ob -= 2;
        npOb = ob;
        npOs = ob * 3 / 4;
        npNotchW = Math.min(avail, w * 64 / 100);
        int room = avail / 2 - 2 - (npOb / 2 + 4 + npOs);
        npGap = npOb / 2 + npOs / 2 + 4 + Math.min(6, Math.max(0, room));
        npCy = h - FTR + npNotchD - 2 - npOb / 2;
        int timesY = npCy - npOb / 2 - 4 - fS.getHeight();
        int py = timesY - 8;
        npTy = py - 7 - fS.getHeight() - 1 - fMB.getHeight();
        npFloor = npTy - 6;
        int main = Math.min(w * 62 / 100, npFloor - HDR - 6);
        if (main < 60) main = 60;
        Covers.SZ[Covers.MAIN] = main;
        Covers.SZ[Covers.SIDE] = main * 68 / 100;
        Covers.SZ[Covers.GRID] = (w - 8) / 3 - 12;
        Covers.SZ[Covers.LIST] = list;

        int idx = Settings.color;
        if (idx < 0 || idx >= HUES.length) idx = 0;
        int hue = HUES[idx];
        boolean light = Settings.light;
        cAccent = hsv(hue, 190, 230);
        cAccentHi = hsv(hue, 110, 255);
        cAccentLo = hsv(hue, 230, 120);
        if (light) {
            cText = 0x101820;
            cDim = hsv(hue, 60, 90);
            cBg = hsv(hue, 30, 245);
        } else {
            cText = 0xFFFFFF;
            cDim = hsv(hue, 35, 200);
            cBg = hsv(hue, 200, 40);
        }
        cSelText = 0xFFFFFF;
        cHi = light ? hsv(hue, 220, 150) : cAccentHi;
        cache.clear();
        bg = null;
        System.gc();
        bg = makeBg();
        serial++;
        Covers.themeChanged();
    }

    /** Buduje motyw, jesli jeszcze nie istnieje (np. przed pierwszym rysowaniem). */
    static synchronized void ensure(int w, int h) {
        if (bg == null || w != W || h != H) build(w, h);
    }

    // ------------------------------------------------------------ tlo
    private static Image makeBg() {
        int idx = Settings.color;
        if (idx < 0 || idx >= HUES.length) idx = 0;
        int hue = HUES[idx];
        boolean light = Settings.light;
        int top, bot, glow;
        if (light) {
            top = hsv(hue, 45, 255);
            bot = hsv(hue, 95, 215);
            glow = 0xFFFFFF;
        } else {
            top = hsv(hue, 210, 105);
            bot = hsv(hue, 230, 22);
            glow = hsv(hue, 120, 255);
        }
        Image im = Image.createImage(W, H);
        Graphics g = im.getGraphics();
        int[] row = new int[W];
        int cx = W / 2, cy = H / 6;
        int R2 = (W * 9 / 10) * (W * 9 / 10);
        int glowMax = light ? 150 : 90;
        int streak = light ? 34 : 20;
        for (int y = 0; y < H; y++) {
            int base = Img.mix(top, bot, y * 256 / H);
            int dy = (y - cy) * (y - cy);
            for (int x = 0; x < W; x++) {
                int c = base;
                int d2 = (x - cx) * (x - cx) + dy * 2;
                if (d2 < R2) {
                    int t = 256 - d2 * 256 / R2;
                    c = Img.mix(c, glow, (t * t >> 8) * glowMax >> 8);
                }
                // ukosne "promienie" jak w Aero
                int u = (x * 3 + y * 2) % 260;
                if (u < 46) {
                    int s = u < 23 ? u : 46 - u;
                    c = Img.mix(c, 0xFFFFFF, s * streak / 23);
                } else if (u > 150 && u < 168) {
                    int s = u < 159 ? u - 150 : 168 - u;
                    c = Img.mix(c, 0xFFFFFF, s * streak / 18);
                }
                if (((x + y) & 1) == 0) c = Img.mix(c, 0x808080, 2);
                row[x] = c;
            }
            g.drawRGB(row, 0, W, 0, y, W, 1, false);
        }
        return im;
    }

    // ------------------------------------------------------------ szklo
    /**
     * Szklany prostokat z polyskiem. color = kolor bazowy, a1/a2 = przezroczystosc gora/dol,
     * r = promien rogow.
     */
    static Image glass(int w, int h, int color, int a1, int a2, int r, boolean shine) {
        if (w <= 0 || h <= 0) return null;
        String key = w + "x" + h + ":" + color + ":" + a1 + ":" + a2 + ":" + r + (shine ? "s" : "");
        Image im = (Image) cache.get(key);
        if (im != null) return im;
        int[] p = new int[w * h];
        int gloss = Settings.gloss;
        int half = h * 48 / 100;
        int edge = Img.mix(color, 0xFFFFFF, 140);
        for (int y = 0; y < h; y++) {
            int a = a1 + (a2 - a1) * y / Math.max(1, h - 1);
            int c = color;
            int ca = a;
            if (shine && gloss > 0 && y < half) {
                int t = (gloss == 2 ? 120 : 60) * (half - y) / half;
                c = Img.mix(c, 0xFFFFFF, t);
                ca = a + (255 - a) * t / 400;
            } else if (shine && gloss > 0 && y == half) {
                c = Img.mix(c, 0x000000, 30);
            }
            for (int x = 0; x < w; x++) {
                int alpha = ca, col = c;
                // rogi
                if (r > 0) {
                    int dx = x < r ? r - x : (x >= w - r ? x - (w - r - 1) : 0);
                    int dy = y < r ? r - y : (y >= h - r ? y - (h - r - 1) : 0);
                    if (dx > 0 && dy > 0) {
                        int d2 = dx * dx + dy * dy;
                        if (d2 > r * r) { p[y * w + x] = 0; continue; }
                        if (d2 > (r - 1) * (r - 1)) { col = edge; alpha = Math.min(255, alpha + 60); }
                    }
                }
                if (y == 0 || x == 0 || x == w - 1) { col = Img.mix(col, edge, 160); alpha = Math.min(255, alpha + 70); }
                else if (y == h - 1) { col = Img.mix(col, 0x000000, 60); alpha = Math.min(255, alpha + 50); }
                else if (y == 1) { col = Img.mix(col, 0xFFFFFF, 90); }
                p[y * w + x] = (alpha << 24) | (col & 0xFFFFFF);
            }
        }
        im = Image.createRGBImage(p, w, h, true);
        cache.put(key, im);
        return im;
    }

    /** Pasek zaznaczenia w kolorze akcentu. */
    static Image sel(int w, int h) {
        return glass(w, h, cAccent, 0xC8, 0xF0, 4, true);
    }

    /** Neutralny szklany panel. */
    static Image panel(int w, int h) {
        return Settings.light ? glass(w, h, 0xFFFFFF, 0x70, 0xA0, 6, true)
                              : glass(w, h, 0x000000, 0x40, 0x70, 6, true);
    }

    static Image bar(int w, int h) {
        return Settings.light ? glass(w, h, Img.mix(cAccent, 0xFFFFFF, 170), 0xC0, 0xE0, 0, true)
                              : glass(w, h, Img.mix(cAccentLo, 0x000000, 120), 0xB0, 0xE0, 0, true);
    }

    /** Lsniaca kula (przyciski odtwarzacza). */
    static Image orb(int d, int color) {
        String key = "orb" + d + ":" + color;
        Image im = (Image) cache.get(key);
        if (im != null) return im;
        int[] p = new int[d * d];
        int r = d / 2;
        int r2 = r * r;
        int dark = Img.mix(color, 0x000000, 110);
        int gloss = Settings.gloss;
        for (int y = 0; y < d; y++) {
            for (int x = 0; x < d; x++) {
                int dx = x - r, dy = y - r;
                int dd = dx * dx + dy * dy;
                if (dd > r2) continue;
                int c = Img.mix(color, dark, (y * 256 / d));
                // dolna poswiata
                int by = y - d * 3 / 4;
                if (by > 0) c = Img.mix(c, Img.mix(color, 0xFFFFFF, 80), by * 256 / (d / 4 + 1) / 2);
                // gorny polysk (elipsa)
                if (gloss > 0) {
                    int ex = dx * 100 / (r * 80 / 100 + 1);
                    int ey = (y - d * 28 / 100) * 100 / (r * 50 / 100 + 1);
                    int e2 = ex * ex + ey * ey;
                    if (e2 < 10000) {
                        int t = (10000 - e2) * (gloss == 2 ? 170 : 100) / 10000;
                        if (y < d * 45 / 100) c = Img.mix(c, 0xFFFFFF, t);
                    }
                }
                int a = 255;
                if (dd > (r - 1) * (r - 1)) { a = 160; c = Img.mix(c, 0xFFFFFF, 60); }
                p[y * d + x] = (a << 24) | c;
            }
        }
        im = Image.createRGBImage(p, d, d, true);
        cache.put(key, im);
        return im;
    }

    // ------------------------------------------------------------ elementy wspolne
    static void header(Graphics g, String title, String right) {
        g.drawImage(bar(W, HDR), 0, 0, Graphics.TOP | Graphics.LEFT);
        int ty = (HDR - fSB.getHeight()) / 2;
        int rw = 0;
        if (right != null) {
            g.setFont(fS);
            rw = fS.stringWidth(right) + 8;
            g.setColor(Settings.light ? cDim : 0xD0E0F0);
            g.drawString(right, W - 5, ty + 1, Graphics.TOP | Graphics.RIGHT);
        }
        g.setFont(fSB);
        shadowText(g, Text.fit(fSB, title, W - 12 - rw), 6, ty, Graphics.TOP | Graphics.LEFT,
                   Settings.light ? 0x0C1A2A : 0xFFFFFF);
    }

    static void footer(Graphics g, String left, String right, boolean mini) {
        int y = H - FTR;
        g.drawImage(bar(W, FTR), 0, y, Graphics.TOP | Graphics.LEFT);
        int ty = y + (FTR - fS.getHeight()) / 2;
        int col = Settings.light ? 0x0C1A2A : 0xFFFFFF;
        g.setFont(fSB);
        int lw = 0, rw = 0;
        if (left != null) {
            shadowText(g, left, 5, ty, Graphics.TOP | Graphics.LEFT, col);
            lw = fSB.stringWidth(left) + 10;
        }
        if (right != null) {
            shadowText(g, right, W - 5, ty, Graphics.TOP | Graphics.RIGHT, col);
            rw = fSB.stringWidth(right) + 10;
        }
        if (mini) {
            Track t = Engine.current();
            if (t != null && Engine.state != Engine.IDLE) {
                int x0 = Math.max(lw, rw) + 2;
                int w = W - 2 * x0;
                if (w > 30) {
                    g.setFont(fS);
                    g.setColor(Settings.light ? cDim : 0xC8D8E8);
                    int icon = fS.getHeight() - 6;
                    String s = Text.fit(fS, t.title, w - icon - 4);
                    int sw = fS.stringWidth(s) + icon + 4;
                    int sx = (W - sw) / 2;
                    Icons.draw(g, Engine.state == Engine.PLAYING ? Icons.PLAY : Icons.PAUSE,
                               sx, ty + 3, icon, cHi);
                    g.drawString(s, sx + icon + 4, ty, Graphics.TOP | Graphics.LEFT);
                }
            }
        }
    }

    /**
     * Dolny pasek z wcieciem na srodku (pod przyciskami odtwarzacza).
     * Ksztalt liczony raz do obrazka z przezroczystoscia.
     */
    static void footerNotch(Graphics g, String left, String right) {
        int y = H - FTR;
        String key = "notch" + W + ":" + FTR + ":" + npNotchW + ":" + npNotchD;
        Image im = (Image) cache.get(key);
        if (im == null) {
            im = notchBar(W, FTR, npNotchW, npNotchD);
            cache.put(key, im);
        }
        g.drawImage(im, 0, y, Graphics.TOP | Graphics.LEFT);
        int ty = y + (FTR - fS.getHeight()) / 2;
        int col = Settings.light ? 0x0C1A2A : 0xFFFFFF;
        g.setFont(npLabel);
        ty = y + (FTR - npLabel.getHeight()) / 2;
        if (left != null) shadowText(g, left, 5, ty, Graphics.TOP | Graphics.LEFT, col);
        if (right != null) shadowText(g, right, W - 5, ty, Graphics.TOP | Graphics.RIGHT, col);
    }

    private static Image notchBar(int w, int h, int nw, int nd) {
        int color = Settings.light ? Img.mix(cAccent, 0xFFFFFF, 170) : Img.mix(cAccentLo, 0x000000, 120);
        int a1 = Settings.light ? 0xC0 : 0xB0, a2 = Settings.light ? 0xE0 : 0xE0;
        int x0 = (w - nw) / 2, x1 = x0 + nw;
        int slant = Math.max(2, nd / 3);
        int[] top = new int[w];
        for (int x = 0; x < w; x++) {
            int t = 0;
            if (x >= x0 && x < x1) {
                int d = Math.min(x - x0, x1 - 1 - x);
                t = d >= slant ? nd : nd * d / slant;
            }
            top[x] = t;
        }
        int[] p = new int[w * h];
        int gl = Settings.gloss;
        int edge = Img.mix(color, 0xFFFFFF, 150);
        for (int x = 0; x < w; x++) {
            int t = top[x];
            int hh = h - t;
            int half = hh * 48 / 100;
            for (int y = t; y < h; y++) {
                int ly = y - t;
                int a = a1 + (a2 - a1) * ly / Math.max(1, hh - 1);
                int c = color;
                if (gl > 0 && ly < half) {
                    int k = (gl == 2 ? 120 : 60) * (half - ly) / Math.max(1, half);
                    c = Img.mix(c, 0xFFFFFF, k);
                    a = a + (255 - a) * k / 400;
                }
                // jasna krawedz wzdluz calego konturu (takze skosow)
                boolean onEdge = ly == 0 || (x > 0 && top[x - 1] > y) || (x < w - 1 && top[x + 1] > y);
                if (onEdge) { c = Img.mix(c, edge, 170); a = Math.min(255, a + 80); }
                else if (ly == 1) c = Img.mix(c, 0xFFFFFF, 80);
                p[y * w + x] = (a << 24) | (c & 0xFFFFFF);
            }
        }
        return Image.createRGBImage(p, w, h, true);
    }

    static void shadowText(Graphics g, String s, int x, int y, int anchor, int col) {
        if (!Settings.light) {
            g.setColor(0x000000);
            g.drawString(s, x + 1, y + 1, anchor);
        }
        g.setColor(col);
        g.drawString(s, x, y, anchor);
    }

    /** Pasek postepu (szklany rowek + wypelnienie w kolorze akcentu). */
    static void progress(Graphics g, int x, int y, int w, int h, int permille) {
        Image track = Settings.light ? glass(w, h, 0x000000, 0x30, 0x50, h / 2, false)
                                     : glass(w, h, 0xFFFFFF, 0x30, 0x40, h / 2, false);
        g.drawImage(track, x, y, Graphics.TOP | Graphics.LEFT);
        int fw = w * permille / 1000;
        if (fw > 0) {
            int cx = g.getClipX(), cy = g.getClipY(), cw = g.getClipWidth(), ch = g.getClipHeight();
            g.clipRect(x, y, fw, h);
            g.drawImage(glass(w, h, cAccent, 0xF0, 0xFF, h / 2, true), x, y, Graphics.TOP | Graphics.LEFT);
            g.setClip(cx, cy, cw, ch);
        }
    }

    private static Image dimTile;

    /** Przyciemnienie obszaru (pod oknami dialogowymi) - mala kafelka zamiast duzego obrazka. */
    static void dim(Graphics g, int y, int h) {
        if (dimTile == null || dimTile.getWidth() != W) {
            int[] p = new int[W * 16];
            for (int i = 0; i < p.length; i++) p[i] = 0x90000000;
            dimTile = Image.createRGBImage(p, W, 16, true);
        }
        int cx = g.getClipX(), cy = g.getClipY(), cw = g.getClipWidth(), ch = g.getClipHeight();
        g.clipRect(0, y, W, h);
        for (int yy = y; yy < y + h; yy += 16) g.drawImage(dimTile, 0, yy, Graphics.TOP | Graphics.LEFT);
        g.setClip(cx, cy, cw, ch);
    }

    static void scrollbar(Graphics g, int x, int y, int h, int first, int visible, int total) {
        if (total <= visible || h < 10) return;
        g.drawImage(Settings.light ? glass(3, h, 0x000000, 0x20, 0x20, 0, false)
                                   : glass(3, h, 0xFFFFFF, 0x20, 0x20, 0, false), x, y, Graphics.TOP | Graphics.LEFT);
        int th = Math.max(12, h * visible / total);
        int ty = y + (h - th) * first / Math.max(1, total - visible);
        g.setColor(cHi);
        g.fillRect(x, ty, 3, th);
    }
}
