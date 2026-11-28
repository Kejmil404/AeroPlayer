import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Uniwersalna lista z miniaturami okladek, plynnym przewijaniem
 * i skakaniem po literach klawiszami 2-9 (jak w T9).
 */
abstract class ListScreen extends Screen {
    String title = "";
    int sel;
    private int scroll = -1, selPos = -1;
    private int lastDigit = -1;

    abstract int count();
    abstract String label(int i);
    abstract void select(int i);

    String sub(int i) { return null; }
    Album art(int i) { return null; }
    int icon(int i) { return -1; }
    String right(int i) { return null; }
    boolean thumbs() { return true; }
    int marked() { return -1; }
    /** Utwor, dla ktorego lewy klawisz otwiera menu "Opcje" (null = brak menu). */
    Track optTrack(int i) { return null; }
    boolean inAlbum() { return false; }

    String leftSoft() {
        if (count() > 0 && optTrack(sel) != null) return "Opcje";
        return Engine.count() > 0 ? "Odtwarzane" : null;
    }

    void leftAction() {
        Track t = count() > 0 ? optTrack(sel) : null;
        if (t != null) ui.push(MenuScreen.forTrack(ui, t, false, inAlbum()));
        else ui.openNowPlaying();
    }
    String rightSoft() { return "Wstecz"; }
    String emptyText() { return "Brak element\u00F3w"; }
    String headerRight() { return count() > 0 ? (sel + 1) + "/" + count() : null; }
    int headH() { return 0; }
    /** Dodatkowe miejsce zarezerwowane nad stopka. */
    int extraBottom() { return 0; }
    void paintHead(Graphics g, int y) { }
    /** Tekst do skakania po literach. */
    String jumpText(int i) { return label(i); }

    int rowH() {
        return thumbs() ? Theme.ROW : Theme.MENU;
    }

    void paint(Graphics g) {
        bg(g);
        int rh = rowH();
        int top = Theme.HDR + headH();
        int bottom = Theme.H - Theme.FTR - extraBottom();
        int view = bottom - top;
        int n = count();
        if (sel >= n) sel = n - 1;
        if (sel < 0) sel = 0;

        // cel przewijania - zaznaczenie zawsze widoczne, z zapasem jednego wiersza
        int total = n * rh;
        int target = scroll < 0 ? 0 : scroll;
        int sy = sel * rh;
        int margin = view > rh * 3 ? rh : 0;
        if (sy - margin < target) target = sy - margin;
        if (sy + rh + margin > target + view) target = sy + rh + margin - view;
        if (target > total - view) target = total - view;
        if (target < 0) target = 0;
        if (scroll < 0) { scroll = target; selPos = sy; }
        scroll = ease(scroll, target);
        selPos = ease(selPos, sy);

        if (headH() > 0) paintHead(g, Theme.HDR);

        g.setClip(0, top, Theme.W, view);
        if (n == 0) {
            g.setFont(Theme.fM);
            g.setColor(Theme.cDim);
            g.drawString(emptyText(), Theme.W / 2, top + view / 2 - Theme.fM.getHeight() / 2,
                         Graphics.TOP | Graphics.HCENTER);
        } else {
            int sw = Theme.W - 8;
            g.drawImage(Theme.sel(sw, rh - 2), 4, top + selPos - scroll + 1, TL);
            int first = scroll / rh;
            int mk = marked();
            for (int i = first; i < n; i++) {
                int y = top + i * rh - scroll;
                if (y >= bottom) break;
                paintRow(g, i, y, rh, i == sel, i == mk);
            }
        }
        g.setClip(0, 0, Theme.W, Theme.H);
        Theme.scrollbar(g, Theme.W - 4, top + 2, view - 4, scroll, view, Math.max(total, 1));
        Theme.header(g, title, headerRight());
        Theme.footer(g, leftSoft(), rightSoft(), true);
    }

    void paintRow(Graphics g, int i, int y, int rh, boolean s, boolean mark) {
        int x = 10;
        if (thumbs()) {
            int ls = Covers.SZ[Covers.LIST];
            Album a = art(i);
            int ic = icon(i);
            if (a != null || ic < 0) {
                Image im = Covers.get(a, Covers.LIST);
                g.drawImage(im, 8, y + (rh - ls) / 2, TL);
            } else {
                int is = ls * 3 / 5;
                g.drawImage(Theme.orb(ls, s ? Theme.cAccentHi : Theme.cAccent), 8, y + (rh - ls) / 2, TL);
                Icons.draw(g, ic, 8 + (ls - is) / 2, y + (rh - is) / 2, is, 0xFFFFFF);
            }
            x = 8 + ls + 8;
        } else {
            int ic = icon(i);
            if (ic >= 0) {
                int is = Theme.fM.getHeight() - 4;
                Icons.draw(g, ic, 12, y + (rh - is) / 2, is, s ? 0xFFFFFF : Theme.cHi);
                x = 12 + is + 10;
            }
        }
        int maxW = Theme.W - x - 10;
        String r = right(i);
        Font fr = Theme.fS;
        if (r != null) {
            int rw = fr.stringWidth(r);
            g.setFont(fr);
            g.setColor(s ? 0xE8F4FF : Theme.cDim);
            g.drawString(r, Theme.W - 10, y + (rh - fr.getHeight()) / 2, Graphics.TOP | Graphics.RIGHT);
            maxW -= rw + 6;
        }
        String l = label(i);
        String su = sub(i);
        Font f = s || mark ? Theme.fMB : Theme.fM;
        int col = s ? Theme.cSelText : (mark ? Theme.cHi : Theme.cText);
        if (mark && !s) {
            Icons.draw(g, Icons.PLAY, Theme.W - 16, y + rh / 2 - 4, 8, Theme.cHi);
        }
        g.setFont(f);
        if (su != null) {
            int th = f.getHeight() + Theme.fS.getHeight();
            int ty = y + (rh - th) / 2;
            g.setColor(col);
            g.drawString(Text.fit(f, l, maxW), x, ty, TL);
            g.setFont(Theme.fS);
            g.setColor(s ? 0xD8ECFF : Theme.cDim);
            g.drawString(Text.fit(Theme.fS, su, maxW), x, ty + f.getHeight(), TL);
        } else {
            g.setColor(col);
            g.drawString(Text.fit(f, l, maxW), x, y + (rh - f.getHeight()) / 2, TL);
        }
    }

    boolean animating() {
        if (!Settings.anim) return false;
        int rh = rowH();
        int view = Theme.H - Theme.FTR - Theme.HDR - headH() - extraBottom();
        int total = count() * rh;
        int sy = sel * rh;
        if (selPos != sy) return true;
        int t = scroll;
        int margin = view > rh * 3 ? rh : 0;
        if (sy - margin < t) return true;
        if (sy + rh + margin > t + view && t < total - view) return true;
        return false;
    }

    boolean key(int k, int ga, boolean rep) {
        int n = count();
        if (k == LSK) {
            if (!rep && leftSoft() != null) leftAction();
            return true;
        }
        if (isBack(k)) {
            if (!rep) back();
            return true;
        }
        if (k >= Canvas.KEY_NUM2 && k <= Canvas.KEY_NUM9 && !rep && n > 0) {
            jump(k - Canvas.KEY_NUM0);
            return true;
        }
        if (n == 0) return false;
        // przyspieszanie przy trzymaniu klawisza
        int step = rep ? (n > 200 ? 4 : 2) : 1;
        if (ga == Canvas.UP) {
            if (sel == 0 && !rep) sel = n - 1;
            else sel = Math.max(0, sel - step);
            lastDigit = -1;
            return true;
        }
        if (ga == Canvas.DOWN) {
            if (sel == n - 1 && !rep) sel = 0;
            else sel = Math.min(n - 1, sel + step);
            lastDigit = -1;
            return true;
        }
        if (ga == Canvas.LEFT) {
            sel = Math.max(0, sel - pageRows());
            return true;
        }
        if (ga == Canvas.RIGHT) {
            sel = Math.min(n - 1, sel + pageRows());
            return true;
        }
        if (ga == Canvas.FIRE && !rep) {
            select(sel);
            return true;
        }
        return false;
    }

    void back() {
        ui.pop();
    }

    private int pageRows() {
        int view = Theme.H - Theme.FTR - Theme.HDR - headH() - extraBottom();
        return Math.max(1, view / rowH() - 1);
    }

    private void jump(int digit) {
        int n = count();
        int start = digit == lastDigit ? sel + 1 : 0;
        lastDigit = digit;
        for (int k = 0; k < n; k++) {
            int i = (start + k) % n;
            if (Text.onKey(Text.initial(jumpText(i)), digit)) {
                sel = i;
                return;
            }
        }
        ui.toast("Brak pozycji na t\u0119 liter\u0119");
    }

    void resetScroll() {
        scroll = -1;
    }
}
