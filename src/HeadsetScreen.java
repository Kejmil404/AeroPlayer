import java.util.Vector;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

/** Test sluchawek: dziennik zdarzen, zeby sprawdzic, co telefon zglasza po odlaczeniu. */
final class HeadsetScreen extends Screen {
    private Vector lines;
    private int seen = -1, scroll;

    private void build(int w) {
        lines = new Vector();
        add("W\u0142\u0105cz muzyk\u0119, od\u0142\u0105cz s\u0142uchawki i pod\u0142\u0105cz je z powrotem (to samo ze s\u0142uchawkami Bluetooth). "
            + "Poni\u017Cej pojawi si\u0119, co zg\u0142osi\u0142 telefon. Zr\u00F3b zdj\u0119cie i wy\u015Blij.", w, Theme.cDim);
        add("", w, 0);
        add("Pauza po od\u0142\u0105czeniu: " + (Settings.autoPause ? "w\u0142\u0105czona" : "wy\u0142\u0105czona"), w, Theme.cHi);
        add("Odtwarzacz: " + (Engine.state == Engine.PLAYING ? "gra" : Engine.state == Engine.PAUSED ? "pauza" : "zatrzymany")
            + ", ostatni klawisz: " + UI.lastKey, w, Theme.cText);
        add("", w, 0);
        add("Zdarzenia (najnowsze na g\u00F3rze):", w, Theme.cHi);
        String[] e = HeadsetWatch.entries();
        if (e.length == 0) add("\u2013 jeszcze nic \u2013", w, Theme.cDim);
        for (int i = 0; i < e.length; i++) add(e[i], w, Theme.cText);
        add("", w, 0);
        add("Czujniki: " + HeadsetWatch.sensors, w, Theme.cDim);
        add("Kontrolki odtwarzacza: " + (Eq.controls.length() > 0 ? Eq.controls : "?"), w, Theme.cDim);
    }

    private void add(String s, int w, int col) {
        if (s.length() == 0) { lines.addElement(new Object[] { "", new Integer(col) }); return; }
        int pos = 0;
        while (pos < s.length()) {
            int end = s.length();
            while (end > pos + 1 && Theme.fS.substringWidth(s, pos, end - pos) > w) {
                int sp = s.lastIndexOf(' ', end - 1);
                end = sp > pos ? sp : end - 1;
            }
            lines.addElement(new Object[] { s.substring(pos, end).trim(), new Integer(col) });
            pos = end;
            while (pos < s.length() && s.charAt(pos) == ' ') pos++;
        }
    }

    void paint(Graphics g) {
        bg(g);
        int W = Theme.W;
        if (lines == null || seen != HeadsetWatch.changes) {
            seen = HeadsetWatch.changes;
            build(W - 24);
        }
        int top = Theme.HDR + 4, h = Theme.H - Theme.FTR - top - 4;
        g.drawImage(Theme.panel(W - 8, h), 4, top, TL);
        int lh = Theme.fS.getHeight() + 1;
        int maxScroll = Math.max(0, lines.size() * lh - h + 10);
        if (scroll > maxScroll) scroll = maxScroll;
        if (scroll < 0) scroll = 0;
        g.setClip(4, top + 2, W - 8, h - 4);
        g.setFont(Theme.fS);
        for (int i = 0; i < lines.size(); i++) {
            int y = top + 5 + i * lh - scroll;
            if (y + lh < top) continue;
            if (y > top + h) break;
            Object[] l = (Object[]) lines.elementAt(i);
            g.setColor(((Integer) l[1]).intValue());
            g.drawString((String) l[0], 12, y, TL);
        }
        g.setClip(0, 0, W, Theme.H);
        Theme.header(g, "Test s\u0142uchawek", null);
        Theme.footer(g, Settings.autoPause ? "Wy\u0142\u0105cz" : "W\u0142\u0105cz", "Wstecz", true);
    }

    int idleMs() { return 500; }

    boolean key(int k, int ga, boolean rep) {
        if (k == LSK) {
            if (!rep) {
                Settings.autoPause = !Settings.autoPause;
                seen = -1;
            }
            return true;
        }
        if (isBack(k)) { if (!rep) ui.pop(); return true; }
        int lh = Theme.fS.getHeight() + 1;
        if (ga == Canvas.UP) { scroll -= lh * 3; return true; }
        if (ga == Canvas.DOWN) { scroll += lh * 3; return true; }
        if ((ga == Canvas.FIRE || k == Canvas.KEY_NUM5) && !rep) { Engine.toggle(); return true; }
        // pozostale klawisze tez zapisujemy - np. przycisk pilota na kablu sluchawek
        if (!rep && k != Canvas.KEY_STAR && k != Canvas.KEY_POUND) {
            HeadsetWatch.log("klawisz " + k);
            return true;
        }
        return false;
    }

    void hidden() { Settings.save(); }
}
