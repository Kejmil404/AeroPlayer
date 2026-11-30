import java.util.Vector;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Pelnoekranowe plotno, stos ekranow i petla animacji.
 * Petla rysuje tylko wtedy, gdy cos sie zmienilo albo trwa animacja -
 * w spoczynku aplikacja nie zuzywa procesora.
 */
final class UI extends Canvas implements Runnable {
    static UI I;
    final AeroPlayer midlet;
    private final Vector stack = new Vector();
    private final Object lock = new Object();
    private volatile boolean dirty = true;
    private volatile boolean anim;
    private volatile boolean visible = true;
    private int repeats;
    static int lastKey;

    private String toast;
    private long toastUntil, volUntil;

    UI(AeroPlayer m) {
        I = this;
        midlet = m;
        setFullScreenMode(true);
        Thread t = new Thread(this);
        t.start();
    }

    static void wake() {
        UI u = I;
        if (u != null) u.request();
    }

    void request() {
        synchronized (lock) {
            dirty = true;
            lock.notify();
        }
    }

    // ------------------------------------------------------------ stos ekranow
    Screen top() {
        synchronized (stack) {
            return stack.size() == 0 ? null : (Screen) stack.lastElement();
        }
    }

    Screen below(Screen s) {
        synchronized (stack) {
            int i = stack.indexOf(s);
            return i > 0 ? (Screen) stack.elementAt(i - 1) : null;
        }
    }

    void push(Screen s) {
        Screen old = top();
        if (old != null) old.hidden();
        s.ui = this;
        synchronized (stack) { stack.addElement(s); }
        s.shown();
        request();
    }

    void pop() {
        Screen s;
        synchronized (stack) {
            if (stack.size() <= 1) return;
            s = (Screen) stack.lastElement();
            stack.removeElementAt(stack.size() - 1);
        }
        s.hidden();
        Screen t = top();
        if (t != null) t.shown();
        request();
    }

    void root(Screen s) {
        synchronized (stack) {
            for (int i = stack.size() - 1; i >= 0; i--) ((Screen) stack.elementAt(i)).hidden();
            stack.removeAllElements();
        }
        push(s);
    }

    /** Otwiera ekran odtwarzania (bez dublowania na stosie). */
    void openNowPlaying() {
        if (Engine.count() == 0) {
            toast("Kolejka jest pusta");
            return;
        }
        synchronized (stack) {
            for (int i = 0; i < stack.size(); i++) {
                if (stack.elementAt(i) instanceof NowPlayingScreen) {
                    while (stack.size() > i + 1) {
                        Screen s = (Screen) stack.lastElement();
                        stack.removeElementAt(stack.size() - 1);
                        s.hidden();
                    }
                    ((Screen) stack.lastElement()).shown();
                    request();
                    return;
                }
            }
        }
        push(new NowPlayingScreen());
    }

    void toast(String s) {
        toast = s;
        toastUntil = System.currentTimeMillis() + 1400;
        request();
    }

    void showVolume() {
        volUntil = System.currentTimeMillis() + 1200;
        request();
    }

    // ------------------------------------------------------------ rysowanie
    protected void paint(Graphics g) {
        int w = getWidth(), h = getHeight();
        Theme.ensure(w, h);
        Screen s = top();
        long now = System.currentTimeMillis();
        if (s == null) {
            g.drawImage(Theme.bg, 0, 0, Screen.TL);
            anim = false;
            return;
        }
        // zachowaj obszar przycinania od systemu (czesciowe przerysowanie przy animacji)
        int cx = g.getClipX(), cy = g.getClipY(), cw = g.getClipWidth(), ch = g.getClipHeight();
        if (!s.opaque) {
            Screen b = below(s);
            if (b != null) b.paint(g);
            g.setClip(cx, cy, cw, ch);
        }
        s.paint(g);
        g.setClip(cx, cy, cw, ch);
        boolean ov = false;
        if (volUntil > now) {
            paintVolume(g);
            ov = true;
        }
        if (toastUntil > now && toast != null) {
            paintToast(g);
            ov = true;
        }
        anim = s.animating() || ov;
    }

    private void paintToast(Graphics g) {
        int tw = Theme.fS.stringWidth(toast) + 24;
        if (tw > Theme.W - 16) tw = Theme.W - 16;
        int th = Theme.fS.getHeight() + 10;
        int x = (Theme.W - tw) / 2, y = Theme.HDR + 8;
        g.drawImage(Theme.glass(tw, th, 0x000000, 0xC0, 0xD8, th / 2, true), x, y, Screen.TL);
        g.setFont(Theme.fS);
        g.setColor(0xFFFFFF);
        g.drawString(Text.fit(Theme.fS, toast, tw - 16), Theme.W / 2, y + 5, Graphics.TOP | Graphics.HCENTER);
    }

    private void paintVolume(Graphics g) {
        int pw = Theme.W * 3 / 4, ph = Theme.fS.getHeight() + 22;
        int x = (Theme.W - pw) / 2, y = Theme.H - Theme.FTR - ph - 12;
        g.drawImage(Theme.glass(pw, ph, 0x000000, 0xC0, 0xD8, 8, true), x, y, Screen.TL);
        g.setFont(Theme.fS);
        g.setColor(0xFFFFFF);
        g.drawString("G\u0142o\u015Bno\u015B\u0107 " + Engine.volume + "%", Theme.W / 2, y + 4, Graphics.TOP | Graphics.HCENTER);
        Theme.progress(g, x + 10, y + ph - 12, pw - 20, 6, Engine.volume * 10);
    }

    protected void showNotify() {
        visible = true;
        request();
    }

    protected void hideNotify() {
        visible = false;
    }

    protected void sizeChanged(int w, int h) {
        request();
    }

    public void run() {
        Thread.currentThread().setPriority(Thread.MAX_PRIORITY);
        boolean partial = false;
        while (true) {
            long t0 = System.currentTimeMillis();
            Covers.hold = anim && visible;
            if (visible && (dirty || anim || partial)) {
                Screen ts = top();
                int[] r = anim && !dirty && ts != null ? ts.dirtyRect() : null;
                dirty = false;
                if (r != null) {
                    repaint(r[0], r[1], r[2], r[3]);
                    partial = true;
                } else {
                    repaint();
                    partial = false;
                }
                serviceRepaints();
            }
            long wait;
            Screen s = top();
            if (anim && visible) {
                wait = 33 - (System.currentTimeMillis() - t0);
                if (wait < 5) wait = 5;
            } else {
                wait = s == null ? 0 : s.idleMs();
                if (!visible) wait = 0;
            }
            synchronized (lock) {
                if (!dirty) {
                    try {
                        if (wait > 0) lock.wait(wait);
                        else if (!anim || !visible) lock.wait();
                    } catch (InterruptedException e) { }
                }
                if (wait > 0 && !anim) dirty = true;
            }
        }
    }

    // ------------------------------------------------------------ klawisze
    private int ga(int k) {
        if (k >= KEY_NUM0 && k <= KEY_NUM9) return 0;
        if (k == KEY_STAR || k == KEY_POUND) return 0;
        try {
            return getGameAction(k);
        } catch (Throwable t) {
            return 0;
        }
    }

    protected void keyPressed(int k) {
        repeats = 0;
        handle(k, false);
    }

    protected void keyRepeated(int k) {
        repeats++;
        handle(k, true);
    }

    protected void keyReleased(int k) {
        Screen s = top();
        if (s != null) s.keyUp(k, ga(k), repeats);
        repeats = 0;
        request();
    }

    private void handle(int k, boolean rep) {
        lastKey = k;
        // klawisze glosnosci Sony Ericsson
        if (k == -36 || k == -37) {
            // glosnosc systemowa: nie przejmujemy klawiszy - niech obsluzy je telefon
            if (Settings.sysVolume) return;
            Engine.setVolume(Engine.volume + (k == -36 ? 5 : -5));
            showVolume();
            return;
        }
        Screen s = top();
        if (s == null) return;
        int ga = ga(k);
        if (!s.key(k, ga, rep) && !rep) {
            if (k == KEY_STAR) {
                if (Engine.count() > 0) {
                    Engine.toggle();
                    toast(Engine.state == Engine.PLAYING ? "Pauza" : "Odtwarzanie");
                }
            } else if (k == KEY_POUND) {
                openNowPlaying();
            } else if (Screen.isBack(k)) {
                pop();
            }
        }
        request();
    }

    /** Ekran powitalny podczas wczytywania. */
    static void splash(Graphics g, String msg) {
        g.drawImage(Theme.bg, 0, 0, Screen.TL);
        int d = Theme.W / 3;
        Image orb = Theme.orb(d, Theme.cAccent);
        int y = Theme.H / 2 - d;
        g.drawImage(orb, (Theme.W - d) / 2, y, Screen.TL);
        Icons.draw(g, Icons.NOTE, (Theme.W - d / 2) / 2 + 2, y + d / 4, d / 2, 0xFFFFFF);
        g.setFont(Theme.fL);
        Theme.shadowText(g, "AeroPlayer", Theme.W / 2, y + d + 10, Graphics.TOP | Graphics.HCENTER, Theme.cText);
        g.setFont(Theme.fS);
        g.setColor(Theme.cDim);
        g.drawString(msg, Theme.W / 2, y + d + 14 + Theme.fL.getHeight(), Graphics.TOP | Graphics.HCENTER);
    }
}
