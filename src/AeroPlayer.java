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
