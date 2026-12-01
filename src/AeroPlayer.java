import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Graphics;
import javax.microedition.midlet.MIDlet;

/** AeroPlayer - odtwarzacz muzyki J2ME (Sony Ericsson JP-8, 240x320). */
public class AeroPlayer extends MIDlet {
    private Display display;
    static AeroPlayer I;
    private UI ui;
    private boolean started;

    protected void startApp() {
        if (started) {
            display.setCurrent(ui);
            return;
        }
        started = true;
        I = this;
        display = Display.getDisplay(this);
        Settings.load();
        Text.cp1250 = Settings.cp1250;
        ui = new UI(this);
        ui.push(new Splash());
        display.setCurrent(ui);
        new Thread(new Runnable() {
            public void run() {
                // poczekaj na pierwsze narysowanie (pelny ekran = wlasciwe rozmiary okladek)
                for (int i = 0; i < 30 && Theme.bg == null; i++) {
                    try { Thread.sleep(100); } catch (InterruptedException e) { }
                }
                Theme.ensure(ui.getWidth(), ui.getHeight());
                Stats.load();
                Library.load();
                Lyrics.load();
                Covers.start();
                Engine.start();
                startBacklightKeeper();
                HeadsetWatch.start();
                Engine.restoreState();
                ui.root(new HomeScreen());
                if (Library.tracks.length == 0) ui.push(new ScanScreen(false));
            }
        }).start();
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean unconditional) {
        shutdown();
    }

    private void shutdown() {
        try {
            Engine.shutdown();
            Settings.save();
        } catch (Throwable t) { }
    }

    void exit() {
        shutdown();
        notifyDestroyed();
    }

    /**
     * Ekran nie gasnie, gdy wyswietlany jest tekst piosenki: co kilka sekund odswiezamy
     * podswietlenie (Display.flashBacklight - standard MIDP 2.0, Sony Ericsson trzyma
     * wtedy ekran wlaczony).
     */
    private void startBacklightKeeper() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                boolean was = false;
                while (true) {
                    boolean want = false;
                    try {
                        Screen s = ui.top();
                        want = ui.isShown() && s instanceof NowPlayingScreen && ((NowPlayingScreen) s).lyricsShown();
                        // tylko przy zmianie stanu: Sony Ericsson przy kazdym wywolaniu
                        // "mrugal" ekranem, wiec jedno dlugie wlaczenie i jedno wylaczenie
                        if (want && !was) display.flashBacklight(Integer.MAX_VALUE);
                        else if (!want && was) display.flashBacklight(0);
                    } catch (Throwable e) { }
                    was = want;
                    try { Thread.sleep(1000); } catch (InterruptedException e) { }
                }
            }
        });
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** Pokazuje natywny ekran (np. formularz edycji) albo wraca do plotna (d == null). */
    void show(javax.microedition.lcdui.Displayable d) {
        display.setCurrent(d != null ? d : ui);
        if (d == null) ui.request();
    }

    /** Sony Ericsson: setCurrent(null) chowa aplikacje w tle (muzyka gra dalej). */
    void minimize() {
        Engine.saveState();
        Settings.save();
        display.setCurrent(null);
    }

    private static final class Splash extends Screen {
        void paint(Graphics g) {
            UI.splash(g, "Wczytywanie biblioteki\u2026");
        }
    }
}
