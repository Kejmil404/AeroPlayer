import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

/** Siatka okladek albumow 3 x N. */
final class AlbumGridScreen extends Screen {
    private int sel, scroll = -1, lastDigit = -1;
    private final Album[] al;

    AlbumGridScreen() {
        al = Library.albums;
    }

    private int cw() { return (Theme.W - 8) / 3; }
    private int ch() { return Covers.SZ[Covers.GRID] + 10 + Theme.fS.getHeight(); }
    private int infoH() { return Theme.fS.getHeight() + 8; }
    private int top() { return Theme.HDR + 2; }
    private int view() { return Theme.H - Theme.FTR - infoH() - top(); }

    private int target() {
        int row = sel / 3;
        int y = row * ch();
        int t = scroll < 0 ? 0 : scroll;
        int v = view();
        if (y < t) t = y;
        if (y + ch() > t + v) t = y + ch() - v;
        int total = ((al.length + 2) / 3) * ch();
        if (t > total - v) t = total - v;
        if (t < 0) t = 0;
        return t;
    }

    void paint(Graphics g) {
        bg(g);
        int t = target();
        if (scroll < 0) scroll = t;
        scroll = ease(scroll, t);
        int top = top(), v = view();
        int cw = cw(), ch = ch(), cs = Covers.SZ[Covers.GRID];
        g.setClip(0, top, Theme.W, v);
        int firstRow = scroll / ch;
        for (int r = firstRow; ; r++) {
            int y = top + r * ch - scroll;
            if (y >= top + v || r * 3 >= al.length) break;
            for (int c = 0; c < 3; c++) {
                int i = r * 3 + c;
                if (i >= al.length) break;
                int x = 4 + c * cw;
                boolean s = i == sel;
                if (s) g.drawImage(Theme.sel(cw - 2, ch - 2), x + 1, y + 1, TL);
                g.drawImage(Covers.get(al[i], Covers.GRID), x + (cw - cs) / 2, y + 4, TL);
                g.setFont(s ? Theme.fSB : Theme.fS);
                g.setColor(s ? Theme.cSelText : Theme.cText);
                g.drawString(Text.fit(s ? Theme.fSB : Theme.fS, al[i].name, cw - 6), x + cw / 2, y + cs + 6,
                             Graphics.TOP | Graphics.HCENTER);
            }
        }
        g.setClip(0, 0, Theme.W, Theme.H);
        int total = ((al.length + 2) / 3) * ch;
        Theme.scrollbar(g, Theme.W - 4, top + 2, v - 4, scroll, v, Math.max(1, total));
        // pasek informacji o zaznaczonym albumie
        int iy = Theme.H - Theme.FTR - infoH();
        g.drawImage(Theme.panel(Theme.W, infoH()), 0, iy, TL);
        if (al.length > 0) {
            Album a = al[sel];
            g.setFont(Theme.fS);
            g.setColor(Theme.cHi);
            String info = a.artist + " \u00B7 " + a.tracks.length + " utw.";
            g.drawString(Text.fit(Theme.fS, info, Theme.W - 12), Theme.W / 2, iy + 4, Graphics.TOP | Graphics.HCENTER);
        } else {
            g.setFont(Theme.fM);
            g.setColor(Theme.cDim);
            g.drawString("Brak album\u00F3w", Theme.W / 2, top + v / 2, Graphics.TOP | Graphics.HCENTER);
        }
        Theme.header(g, "Albumy", al.length > 0 ? (sel + 1) + "/" + al.length : null);
        Theme.footer(g, Engine.count() > 0 ? "Odtwarzane" : null, "Wstecz", true);
    }

    boolean animating() {
        return Settings.anim && scroll != target();
    }

    boolean key(int k, int ga, boolean rep) {
        int n = al.length;
        if (k == LSK) {
            if (!rep && Engine.count() > 0) ui.openNowPlaying();
            return true;
        }
        if (isBack(k)) {
            if (!rep) ui.pop();
            return true;
        }
        if (n == 0) return false;
        if (k >= Canvas.KEY_NUM2 && k <= Canvas.KEY_NUM9 && !rep) {
            int d = k - Canvas.KEY_NUM0;
            int start = d == lastDigit ? sel + 1 : 0;
            lastDigit = d;
            for (int j = 0; j < n; j++) {
                int i = (start + j) % n;
                if (Text.onKey(Text.initial(al[i].name), d)) { sel = i; return true; }
            }
            ui.toast("Brak album\u00F3w na t\u0119 liter\u0119");
            return true;
        }
        lastDigit = ga == 0 ? lastDigit : -1;
        switch (ga) {
            case Canvas.LEFT: sel = sel > 0 ? sel - 1 : (rep ? 0 : n - 1); return true;
            case Canvas.RIGHT: sel = sel < n - 1 ? sel + 1 : (rep ? n - 1 : 0); return true;
            case Canvas.UP: if (sel >= 3) sel -= 3; return true;
            case Canvas.DOWN: sel = Math.min(n - 1, sel + 3); return true;
            case Canvas.FIRE:
                if (!rep) ui.push(new AlbumScreen(al[sel]));
                return true;
        }
        return false;
    }
}
