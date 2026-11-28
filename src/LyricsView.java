import java.util.Vector;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Tekst piosenki na ekranie odtwarzania.
 * Zsynchronizowany: biezaca linia na srodku, plynne przewijanie, podswietlanie slow (jesli sa w pliku).
 * Niezsynchronizowany: zwykle przewijanie gora/dol.
 */
final class LyricsView {
    final Track track;
    final Lyrics y;
    private Vector segs;            // {String tekst, int linia, int odZnaku}
    private int segW = -1;
    private int scroll;             // px
    private boolean inited;
    private int target;
    private long manualUntil;
    private int lastLine = -2;

    private static final int LEAD_MS = 150;   // tekst odrobine przed glosem wyglada naturalniej

    LyricsView(Track t, Lyrics y) {
        track = t;
        this.y = y;
    }

    private int lh() {
        return Theme.fM.getHeight() + 3;
    }

    /** Lamanie linii do szerokosci (liczone raz). */
    private void layout(int w) {
        segs = new Vector();
        segW = w;
        Font f = Theme.fMB;   // liczymy szerokosc pogrubionej - wtedy biezaca linia tez sie miesci
        for (int i = 0; i < y.text.length; i++) {
            String s = y.text[i];
            if (s.length() == 0) {
                segs.addElement(new Object[] { "", new Integer(i), new Integer(0) });
                continue;
            }
            int pos = 0;
            while (pos < s.length()) {
                int end = s.length();
                if (f.substringWidth(s, pos, end - pos) > w) {
                    // najdluzszy fragment konczacy sie na spacji
                    int lo = pos + 1, hi = end;
                    while (lo < hi) {
                        int mid = (lo + hi + 1) >> 1;
                        if (f.substringWidth(s, pos, mid - pos) <= w) lo = mid; else hi = mid - 1;
                    }
                    int cut = lo;
                    int sp = s.lastIndexOf(' ', cut);
                    if (sp > pos) cut = sp + 1;
                    end = cut;
                }
                segs.addElement(new Object[] { s.substring(pos, end).trim(), new Integer(i), new Integer(pos) });
                pos = end;
            }
        }
    }

    void scrollBy(int lines) {
        if (segs == null) return;
        scroll += lines * lh();
        target = scroll;
        manualUntil = System.currentTimeMillis() + 5000;
    }

    boolean animating() {
        return Settings.anim && scroll != target;
    }

    /** Okres odswiezania: czesciej, gdy jest synchronizacja slow. */
    int idleMs() {
        if (!y.synced || Engine.state != Engine.PLAYING) return 0;
        return y.wordEnd != null ? 120 : 250;
    }

    void paint(Graphics g, int x, int top, int w, int h) {
        int lh = lh();
        if (segs == null || segW != w - 16) layout(w - 16);
        g.drawImage(Theme.panel(w, h), x, top, Screen.TL);
        int cx0 = g.getClipX(), cy0 = g.getClipY(), cw0 = g.getClipWidth(), ch0 = g.getClipHeight();
        g.clipRect(x + 2, top + 3, w - 4, h - 6);

        long now = System.currentTimeMillis();
        long pos = Engine.posMs() + LEAD_MS;
        int cur = y.synced ? y.lineAt(pos) : -1;
        int total = segs.size() * lh;
        if (y.text.length == 0 || y.instrumental) {
            g.setFont(Theme.fM);
            g.setColor(Theme.cDim);
            g.drawString(y.instrumental ? "\u266A Utw\u00F3r instrumentalny \u266A" : "Pusty plik tekstu",
                         x + w / 2, top + h / 2 - Theme.fM.getHeight() / 2, Graphics.TOP | Graphics.HCENTER);
            g.setClip(cx0, cy0, cw0, ch0);
            return;
        }
        // cel przewijania
        if (y.synced && now > manualUntil) {
            int first = firstSeg(cur < 0 ? 0 : cur);
            int nseg = segCount(cur < 0 ? 0 : cur);
            target = first * lh - (h / 2 - (nseg * lh) / 2);
        }
        int minS, maxS;
        if (y.synced) {
            minS = -(h / 2 - lh);
            maxS = Math.max(minS, total - h / 2);
        } else {
            minS = 0;
            maxS = Math.max(0, total - h + 12);
        }
        if (target < minS) target = minS;
        if (target > maxS) target = maxS;
        if (!inited || !Settings.anim || now <= manualUntil) scroll = target;
        else if (cur != lastLine && Math.abs(scroll - target) > h) scroll = target; // skok (przewijanie utworu)
        else scroll = Screen.ease(scroll, target);
        lastLine = cur;
        inited = true;

        int baseY = top + 6 - scroll;
        int firstVisible = Math.max(0, (scroll - 6) / lh);
        int sung = cur >= 0 ? y.sungChars(cur, pos) : -1;
        for (int i = firstVisible; i < segs.size(); i++) {
            int yy = baseY + i * lh;
            if (yy > top + h) break;
            Object[] s = (Object[]) segs.elementAt(i);
            String t = (String) s[0];
            int line = ((Integer) s[1]).intValue();
            if (t.length() == 0) {
                if (y.synced && line == cur) {
                    g.setFont(Theme.fM);
                    g.setColor(Theme.cHi);
                    g.drawString("\u266A \u266A \u266A", x + w / 2, yy, Graphics.TOP | Graphics.HCENTER);
                }
                continue;
            }
            boolean isCur = y.synced && line == cur;
            Font f = isCur ? Theme.fMB : Theme.fM;
            g.setFont(f);
            int col;
            if (!y.synced) col = Theme.cText;
            else if (isCur) col = Settings.light ? 0x000000 : 0xFFFFFF;
            else if (line < cur) col = Img.mix(Theme.cDim, Settings.light ? 0xFFFFFF : 0x000000, 60);
            else col = Theme.cDim;
            int tw = f.stringWidth(t);
            int tx = x + (w - tw) / 2;
            if (isCur && sung >= 0) {
                int from = ((Integer) s[2]).intValue();
                String full = y.text[line];
                // ile znakow tego fragmentu jest zaspiewane (po przycieciu spacji)
                int lead = 0;
                while (from + lead < full.length() && full.charAt(from + lead) == ' ') lead++;
                int k = sung - from - lead;
                if (k > t.length()) k = t.length();
                if (k > 0) {
                    Theme.shadowText(g, t.substring(0, k), tx, yy, Screen.TL, Theme.cHi);
                    if (k < t.length()) {
                        Theme.shadowText(g, t.substring(k), tx + f.substringWidth(t, 0, k), yy, Screen.TL, col);
                    }
                    continue;
                }
            }
            if (isCur) Theme.shadowText(g, t, tx, yy, Screen.TL, col);
            else {
                g.setColor(col);
                g.drawString(t, tx, yy, Screen.TL);
            }
        }
        g.setClip(cx0, cy0, cw0, ch0);
        if (!y.synced) Theme.scrollbar(g, x + w - 5, top + 4, h - 8, Math.max(0, scroll), h, Math.max(total, 1));
    }

    private int firstSeg(int line) {
        for (int i = 0; i < segs.size(); i++) {
            if (((Integer) ((Object[]) segs.elementAt(i))[1]).intValue() == line) return i;
        }
        return 0;
    }

    private int segCount(int line) {
        int n = 0;
        for (int i = 0; i < segs.size(); i++) {
            int l = ((Integer) ((Object[]) segs.elementAt(i))[1]).intValue();
            if (l == line) n++;
            else if (l > line) break;
        }
        return Math.max(1, n);
    }
}
