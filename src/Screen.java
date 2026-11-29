import javax.microedition.lcdui.Graphics;

/** Bazowy ekran. Cala logika wykonuje sie w watku zdarzen (paint/key). */
abstract class Screen {
    static final int LSK = -6, RSK = -7, CLR = -8;
    static final int TL = Graphics.TOP | Graphics.LEFT;

    UI ui;
    boolean opaque = true;

    void shown() { }
    void hidden() { }

    abstract void paint(Graphics g);

    /** true = potrzebna kolejna klatka animacji (~30 fps). */
    boolean animating() { return false; }

    /** Obszar przerysowywany w klatkach animacji (null = caly ekran). */
    int[] dirtyRect() { return null; }

    /** Okres odswiezania w spoczynku (ms), 0 = tylko po zdarzeniu. */
    int idleMs() { return 0; }

    /** Zwraca true, jesli klawisz obsluzony. */
    boolean key(int k, int ga, boolean rep) { return false; }

    void keyUp(int k, int ga, int repeats) { }

    static boolean isBack(int k) {
        return k == RSK || k == CLR;
    }

    static void bg(Graphics g) {
        g.drawImage(Theme.bg, 0, 0, TL);
    }

    /** Wygladzone zblizanie wartosci (animacja) - zwraca nowa wartosc. */
    static int ease(int cur, int target) {
        if (!Settings.anim) return target;
        int d = target - cur;
        if (d == 0) return cur;
        int step = d / 3;
        if (step == 0) step = d > 0 ? 1 : -1;
        return cur + step;
    }
}
