import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Korektor: ustawienie wstepne + 5 suwakow.
 * Lewo/prawo = wybor (ustawienie / pasmo), gora/dol = zmiana, srodek = wl./wyl.
 */
final class EqScreen extends Screen {
    private int focus;               // 0 = ustawienie wstepne, 1..5 = pasma
    private final int[] shown = new int[5];   // animowane polozenie suwakow (dB*16)
    private boolean inited;

    void paint(Graphics g) {
        bg(g);
        int W = Theme.W, H = Theme.H;
        int top = Theme.HDR + 6;
        boolean on = Settings.eqOn;

        // --- ustawienie wstepne
        int rh = Theme.fMB.getHeight() + 12;
        int pw = W - 12;
        g.drawImage(focus == 0 ? Theme.sel(pw, rh) : Theme.panel(pw, rh), 6, top, TL);
        g.setFont(Theme.fMB);
        String name = Eq.NAMES[Math.max(0, Math.min(Eq.CUSTOM, Settings.eqPreset))];
        int c = focus == 0 ? Theme.cSelText : Theme.cText;
        Theme.shadowText(g, "\u2039  " + name + "  \u203A", W / 2, top + 6, Graphics.TOP | Graphics.HCENTER, c);

        // --- suwaki
        int sy = top + rh + 10;
        int infoH = Theme.fS.getHeight() * 2 + 8;
        int sh = H - Theme.FTR - infoH - sy - 6;
        g.drawImage(Theme.panel(pw, sh), 6, sy, TL);
        int labelH = Theme.fS.getHeight() + 2;
        int trackTop = sy + labelH + 6;
        int trackH = sh - labelH * 2 - 14;
        int colW = (pw - 8) / 5;
        // linia 0 dB
        int zeroY = trackTop + trackH / 2;
        g.setColor(Settings.light ? 0xA0A8B0 : 0x506070);
        g.drawLine(10, zeroY, W - 10, zeroY);
        for (int b = 0; b < 5; b++) {
            int target = Eq.level(b) * 16;
            if (!inited) shown[b] = target;
            shown[b] = ease(shown[b], target);
            int x = 10 + b * colW + colW / 2;
            boolean sel = focus == b + 1;
            // wartosc
            g.setFont(sel ? Theme.fSB : Theme.fS);
            g.setColor(sel ? Theme.cHi : Theme.cDim);
            int db = Eq.level(b);
            g.drawString((db > 0 ? "+" : "") + db, x, sy + 4, Graphics.TOP | Graphics.HCENTER);
            // rowek
            int tw = 6;
            g.drawImage(Settings.light ? Theme.glass(tw, trackH, 0x000000, 0x30, 0x50, 3, false)
                                       : Theme.glass(tw, trackH, 0xFFFFFF, 0x28, 0x40, 3, false),
                        x - tw / 2, trackTop, TL);
            // wypelnienie od 0 dB do wartosci
            int ky = zeroY - shown[b] * (trackH / 2) / (Eq.MAX_DB * 16);
            int y0 = Math.min(ky, zeroY), y1 = Math.max(ky, zeroY);
            if (y1 - y0 > 0 && on) {
                g.setColor(Theme.cAccent);
                g.fillRect(x - 2, y0, 4, y1 - y0);
            }
            // galka
            int kd = sel ? 20 : 16;
            Image orb = Theme.orb(kd, on ? (sel ? Theme.cAccentHi : Theme.cAccent) : (Settings.light ? 0xA0A8B0 : 0x4A5260));
            g.drawImage(orb, x - kd / 2, ky - kd / 2, TL);
            // czestotliwosc
            g.setFont(Theme.fS);
            g.setColor(sel ? Theme.cHi : Theme.cDim);
            g.drawString(Eq.FLABEL[b], x, sy + sh - labelH - 2, Graphics.TOP | Graphics.HCENTER);
        }
        inited = true;

        // --- informacja o sprzecie
        int iy = H - Theme.FTR - infoH;
        g.setFont(Theme.fS);
        g.setColor(Eq.available ? Theme.cHi : 0xFF9090);
        g.drawString(Text.fit(Theme.fS, Eq.available ? (on ? "Korektor w\u0142\u0105czony" : "Korektor wy\u0142\u0105czony")
                                                     : "Korektor niedost\u0119pny", W - 12),
                     W / 2, iy + 2, Graphics.TOP | Graphics.HCENTER);
        g.setColor(Theme.cDim);
        g.drawString(Text.fit(Theme.fS, Eq.info, W - 12), W / 2, iy + 4 + Theme.fS.getHeight(),
                     Graphics.TOP | Graphics.HCENTER);

        Theme.header(g, "Korektor", null);
        Theme.footer(g, on ? "Wy\u0142\u0105cz" : "W\u0142\u0105cz", "Wstecz", true);
    }

    boolean animating() {
        if (!Settings.anim) return false;
        for (int b = 0; b < 5; b++) if (shown[b] != Eq.level(b) * 16) return true;
        return false;
    }

    boolean key(int k, int ga, boolean rep) {
        if (k == LSK || ((ga == Canvas.FIRE || k == Canvas.KEY_NUM5) && !rep)) {
            if (!rep) {
                Settings.eqOn = !Settings.eqOn;
                Eq.apply();
                if (!Eq.available) ui.toast(Settings.eqOn ? "Zadzia\u0142a, je\u015Bli telefon ma korektor" : "Wy\u0142\u0105czony");
            }
            return true;
        }
        if (isBack(k)) {
            if (!rep) ui.pop();
            return true;
        }
        if (ga == Canvas.LEFT) { focus = (focus + 5) % 6; return true; }
        if (ga == Canvas.RIGHT) { focus = (focus + 1) % 6; return true; }
        if (ga == Canvas.UP || ga == Canvas.DOWN) {
            int d = ga == Canvas.UP ? 1 : -1;
            if (focus == 0) {
                int n = Eq.NAMES.length;
                Eq.preset((Settings.eqPreset - d + n) % n);
            } else {
                Eq.adjust(focus - 1, d);
            }
            if (!Settings.eqOn) {
                Settings.eqOn = true;
                Eq.apply();
            }
            return true;
        }
        if (k == Canvas.KEY_NUM0 && !rep) {
            Eq.preset(0);
            return true;
        }
        return false;
    }

    void hidden() {
        Settings.save();
    }
}
