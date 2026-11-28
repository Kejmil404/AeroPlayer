import java.util.Vector;
import javax.microedition.lcdui.Graphics;

/** Okno dialogowe nad poprzednim ekranem. action == null -> tylko informacja (OK). */
final class ConfirmScreen extends Screen {
    private final String msg;
    private final Runnable action;
    private Vector lines;

    ConfirmScreen(String msg, Runnable action) {
        this.msg = msg;
        this.action = action;
        opaque = false;
    }

    private Vector wrap(String s, int w) {
        Vector v = new Vector();
        int start = 0;
        while (start <= s.length()) {
            int nl = s.indexOf('\n', start);
            String para = nl < 0 ? s.substring(start) : s.substring(start, nl);
            String cur = "";
            int i = 0;
            while (i < para.length()) {
                int sp = para.indexOf(' ', i);
                String word = sp < 0 ? para.substring(i) : para.substring(i, sp);
                String test = cur.length() == 0 ? word : cur + " " + word;
                if (Theme.fM.stringWidth(test) > w && cur.length() > 0) {
                    v.addElement(cur);
                    cur = word;
                } else {
                    cur = test;
                }
                i = sp < 0 ? para.length() : sp + 1;
            }
            v.addElement(cur);
            if (nl < 0) break;
            start = nl + 1;
        }
        return v;
    }

    void paint(Graphics g) {
        int W = Theme.W, H = Theme.H;
        int pw = W - 24;
        if (lines == null) lines = wrap(msg, pw - 20);
        int lh = Theme.fM.getHeight();
        int ph = lines.size() * lh + 24;
        int x = 12, y = (H - ph) / 2;
        // przyciemnienie tla
        Theme.dim(g, 0, H);
        g.setColor(Theme.cBg);
        g.fillRect(0, H - Theme.FTR, W, Theme.FTR);
        g.drawImage(Settings.light ? Theme.glass(pw, ph, 0xFFFFFF, 0xE8, 0xF4, 8, true)
                                   : Theme.glass(pw, ph, Img.mix(Theme.cAccentLo, 0x000000, 100), 0xE8, 0xF4, 8, true),
                    x, y, TL);
        g.setFont(Theme.fM);
        for (int i = 0; i < lines.size(); i++) {
            Theme.shadowText(g, (String) lines.elementAt(i), W / 2, y + 12 + i * lh, Graphics.TOP | Graphics.HCENTER,
                             Settings.light ? 0x101820 : 0xFFFFFF);
        }
        Theme.footer(g, action != null ? "Tak" : "OK", action != null ? "Nie" : null, false);
    }

    boolean key(int k, int ga, boolean rep) {
        if (rep) return true;
        if (k == LSK || ga == javax.microedition.lcdui.Canvas.FIRE) {
            ui.pop();
            if (action != null) action.run();
            return true;
        }
        if (isBack(k)) {
            ui.pop();
            return true;
        }
        return true;
    }
}
