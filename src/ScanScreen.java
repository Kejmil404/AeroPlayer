import javax.microedition.lcdui.Graphics;

/** Postep skanowania (faza plikow i faza okladek). */
final class ScanScreen extends Screen {
    private final Scanner sc = new Scanner();
    private boolean finished;
    private long spin;

    ScanScreen(boolean force) {
        sc.force = force;
        sc.start();
    }

    void paint(Graphics g) {
        bg(g);
        int W = Theme.W, H = Theme.H;
        int d = W / 4;
        int y = H / 4;
        spin = System.currentTimeMillis() / 250;
        g.drawImage(Theme.orb(d, Theme.cAccent), (W - d) / 2, y, TL);
        // obracajacy sie luk
        g.setColor(0xFFFFFF);
        int a = (int) ((spin * 30) % 360);
        g.drawArc((W - d) / 2 + 6, y + 6, d - 13, d - 13, a, 90);
        g.drawArc((W - d) / 2 + 7, y + 7, d - 15, d - 15, a, 90);
        Icons.draw(g, sc.phase == 2 ? Icons.ALBUM : Icons.SCAN, (W - d / 3) / 2, y + d / 3, d / 3, 0xFFFFFF);

        int ty = y + d + 14;
        g.setFont(Theme.fMB);
        String head;
        if (sc.done) head = sc.cancel ? "Przerwano" : "Gotowe!";
        else if (sc.phase == 2) head = "Przygotowanie ok\u0142adek";
        else head = "Szukanie muzyki";
        Theme.shadowText(g, head, W / 2, ty, Graphics.TOP | Graphics.HCENTER, Theme.cText);
        ty += Theme.fMB.getHeight() + 6;
        g.setFont(Theme.fS);
        g.setColor(Theme.cHi);
        String line = sc.phase == 2 ? sc.coverDone + " / " + sc.coverTotal + " album\u00F3w"
                                    : sc.found + " utwor\u00F3w";
        g.drawString(line, W / 2, ty, Graphics.TOP | Graphics.HCENTER);
        ty += Theme.fS.getHeight() + 4;
        g.setColor(Theme.cDim);
        g.drawString(Text.fit(Theme.fS, sc.current, W - 16), W / 2, ty, Graphics.TOP | Graphics.HCENTER);
        ty += Theme.fS.getHeight() + 10;
        int pm = sc.phase == 2 && sc.coverTotal > 0 ? sc.coverDone * 1000 / sc.coverTotal : -1;
        if (pm >= 0) Theme.progress(g, 20, ty, W - 40, 6, pm);
        if (sc.phase == 2 && !sc.done) {
            ty += 14;
            g.setColor(Theme.cDim);
            g.drawString(Text.fit(Theme.fS, "Ok\u0142adki zapisuj\u0105 si\u0119 na karcie \u2013", W - 16), W / 2, ty, Graphics.TOP | Graphics.HCENTER);
            g.drawString(Text.fit(Theme.fS, "potem przewijanie jest p\u0142ynne.", W - 16), W / 2, ty + Theme.fS.getHeight(),
                         Graphics.TOP | Graphics.HCENTER);
        }

        Theme.header(g, "Biblioteka", null);
        String r = sc.done ? "OK" : (sc.phase == 2 ? "Pomi\u0144" : "Anuluj");
        Theme.footer(g, null, r, false);

        if (sc.done && !finished) {
            finished = true;
            Settings.save();
        }
    }

    /** Kilka klatek na sekunde wystarczy - procesor ma skanowac, nie animowac. */
    int idleMs() {
        return sc.done ? 0 : 250;
    }

    boolean key(int k, int ga, boolean rep) {
        if (rep) return true;
        if (isBack(k) || k == LSK || ga == javax.microedition.lcdui.Canvas.FIRE) {
            if (sc.done) {
                close();
            } else if (sc.phase == 2) {
                sc.skipCovers = true;
            } else if (isBack(k)) {
                sc.cancel = true;
            }
            return true;
        }
        return true;
    }

    private void close() {
        ui.root(new HomeScreen());
    }
}
