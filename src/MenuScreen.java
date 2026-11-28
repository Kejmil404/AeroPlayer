import java.util.Vector;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

/** Menu "Opcje" wysuwane nad biezacym ekranem. */
final class MenuScreen extends Screen {
    private final String title;
    private final Vector labels = new Vector();
    private final Vector actions = new Vector();
    private int sel;

    MenuScreen(String title) {
        this.title = title;
        opaque = false;
    }

    MenuScreen add(String label, Runnable action) {
        labels.addElement(label);
        actions.addElement(action);
        return this;
    }

    /** Opcje dla utworu. inNowPlaying = wywolane z ekranu odtwarzania. */
    static MenuScreen forTrack(final UI ui, final Track t, boolean inNowPlaying, boolean inAlbum) {
        MenuScreen m = new MenuScreen(t.title);
        if (inNowPlaying) {
            m.add("Kolejka", new Runnable() {
                public void run() { ui.push(new QueueScreen()); }
            });
        } else if (Engine.count() > 0) {
            m.add("Teraz odtwarzane", new Runnable() {
                public void run() { ui.openNowPlaying(); }
            });
        }
        m.add("Edytuj tagi utworu", new Runnable() {
            public void run() { EditForm.track(t, inNowPlayingFlag(ui)); }
        });
        if (t.alb != null) {
            m.add("Edytuj ca\u0142y album", new Runnable() {
                public void run() { EditForm.album(t.alb, inNowPlayingFlag(ui)); }
            });
            if (!inAlbum) {
                m.add("Przejd\u017A do albumu", new Runnable() {
                    public void run() { ui.push(new AlbumScreen(t.alb)); }
                });
            }
        }
        if (t.art != null) {
            m.add("Przejd\u017A do wykonawcy", new Runnable() {
                public void run() { ui.push(new ArtistScreen(t.art)); }
            });
        }
        return m;
    }

    static MenuScreen forAlbum(final UI ui, final Album a) {
        MenuScreen m = new MenuScreen(a.name);
        if (Engine.count() > 0) {
            m.add("Teraz odtwarzane", new Runnable() {
                public void run() { ui.openNowPlaying(); }
            });
        }
        m.add("Odtw\u00F3rz", new Runnable() {
            public void run() { Engine.setQueue(a.tracks, 0, false); ui.openNowPlaying(); }
        });
        m.add("Odtw\u00F3rz losowo", new Runnable() {
            public void run() { Engine.setQueue(a.tracks, -1, true); ui.openNowPlaying(); }
        });
        m.add("Edytuj ca\u0142y album", new Runnable() {
            public void run() { EditForm.album(a, false); }
        });
        return m;
    }

    /** Czy pod menu lezy ekran odtwarzania (po zapisie tam wrocimy). */
    private static boolean inNowPlayingFlag(UI ui) {
        return ui.top() instanceof NowPlayingScreen;
    }

    void paint(Graphics g) {
        int W = Theme.W, H = Theme.H;
        int lh = Theme.MENU;
        int n = labels.size();
        int th = Theme.fSB.getHeight() + 10;
        int ph = th + n * lh + 6;
        int pw = W - 16;
        int x = 8, y = H - Theme.FTR - ph - 6;
        Theme.dim(g, 0, H);
        g.drawImage(Settings.light ? Theme.glass(pw, ph, 0xFFFFFF, 0xE8, 0xF4, 8, true)
                                   : Theme.glass(pw, ph, Img.mix(Theme.cAccentLo, 0x000000, 100), 0xEC, 0xF6, 8, true),
                    x, y, TL);
        g.setFont(Theme.fSB);
        g.setColor(Theme.cHi);
        g.drawString(Text.fit(Theme.fSB, title, pw - 16), x + 10, y + 5, TL);
        int iy = y + th;
        for (int i = 0; i < n; i++) {
            boolean s = i == sel;
            if (s) g.drawImage(Theme.sel(pw - 8, lh - 2), x + 4, iy + i * lh + 1, TL);
            g.setFont(s ? Theme.fMB : Theme.fM);
            g.setColor(s ? Theme.cSelText : Theme.cText);
            g.drawString(Text.fit(Theme.fM, (String) labels.elementAt(i), pw - 24), x + 12,
                         iy + i * lh + (lh - Theme.fM.getHeight()) / 2, TL);
        }
        g.setColor(Theme.cBg);
        g.fillRect(0, H - Theme.FTR, W, Theme.FTR);
        Theme.footer(g, "Wybierz", "Wstecz", false);
    }

    boolean key(int k, int ga, boolean rep) {
        int n = labels.size();
        if (ga == Canvas.UP) { sel = (sel + n - 1) % n; return true; }
        if (ga == Canvas.DOWN) { sel = (sel + 1) % n; return true; }
        if (rep) return true;
        if (ga == Canvas.FIRE || k == LSK) {
            Runnable r = (Runnable) actions.elementAt(sel);
            ui.pop();
            r.run();
            return true;
        }
        if (isBack(k)) {
            ui.pop();
            return true;
        }
        return true;
    }
}
