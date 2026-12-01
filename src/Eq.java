import javax.microedition.media.Control;
import javax.microedition.media.Player;

/**
 * Korektor dzwieku. Uzywa korektora telefonu (JSR-234 EqualizerControl) -
 * dzwiek jest dekodowany sprzetowo, wiec programowa korekcja w Javie nie jest mozliwa.
 * Nasze 5 pasm (60 Hz ... 14 kHz) jest przeliczane na pasma, ktore ma telefon.
 */
final class Eq {
    static final String[] NAMES = { "Normalny", "Bas", "Mocny bas", "Rock", "Pop", "Jazz", "Klasyka",
                                    "Wokal", "Taneczny", "Akustyczny", "W\u0142asny" };
    static final int CUSTOM = 10;
    static final int[] FREQ = { 60, 230, 910, 3600, 14000 };
    static final String[] FLABEL = { "60", "230", "910", "3,6k", "14k" };
    private static final int[][] P = {
        { 0, 0, 0, 0, 0 },
        { 5, 3, 0, 0, 0 },
        { 8, 5, 1, 0, 1 },
        { 5, 2, -2, 2, 5 },
        { -1, 2, 4, 2, -1 },
        { 3, 2, -1, 2, 3 },
        { 4, 2, -1, 2, 4 },
        { -2, -1, 3, 4, 1 },
        { 6, 4, 0, 2, 4 },
        { 3, 1, 1, 3, 2 },
    };
    static final int MIN_DB = -12, MAX_DB = 12;

    private static EqBackend be;
    private static boolean tried;
    static volatile boolean available;
    static String info = "Uruchom odtwarzanie, \u017Ceby sprawdzi\u0107 korektor";
    static String controls = "";

    static int level(int band) {
        int p = Settings.eqPreset;
        if (p < 0 || p > CUSTOM) p = 0;
        return p == CUSTOM ? Settings.eqCustom[band] : P[p][band];
    }

    /** Podpina korektor do nowego odtwarzacza (wolane przez Engine po prefetch). */
    static void attach(Player pl) {
        if (!tried) {
            tried = true;
            try {
                be = (EqBackend) Class.forName("AmmsEq").newInstance();
            } catch (Throwable t) {
                be = null;   // brak JSR-234 w telefonie
            }
        }
        // diagnostyka: jakie kontrolki ma odtwarzacz
        try {
            Control[] cs = pl.getControls();
            StringBuffer sb = new StringBuffer();
            for (int i = 0; cs != null && i < cs.length; i++) {
                String n = cs[i].getClass().getName();
                int dot = n.lastIndexOf('.');
                if (sb.length() > 0) sb.append(", ");
                sb.append(dot >= 0 ? n.substring(dot + 1) : n);
            }
            controls = sb.toString();
        } catch (Throwable t) { }
        boolean ok = false;
        try {
            ok = be != null && be.attach(pl);
        } catch (Throwable t) {
            ok = false;
        }
        available = ok;
        if (ok) {
            info = "Korektor telefonu: " + be.describe();
            apply();
        } else {
            String amms = null;
            try { amms = System.getProperty("microedition.amms.version"); } catch (Throwable t) { }
            info = be == null ? "Telefon nie ma API korektora (JSR-234)"
                 : "Telefon nie udost\u0119pnia korektora aplikacjom" + (amms != null ? " (AMMS " + amms + ")" : "");
        }
    }

    static void detach() {
        try { if (be != null) be.detach(); } catch (Throwable t) { }
        available = false;
    }

    /** Ustawia biezace poziomy na korektorze telefonu. */
    static void apply() {
        if (!available) return;
        try {
            if (!Settings.eqOn) {
                for (int b = 0; b < be.bands(); b++) be.level(b, 0);
                be.enable(false);
                return;
            }
            be.enable(true);
            int min = be.minMb(), max = be.maxMb();
            for (int b = 0; b < be.bands(); b++) {
                int mB = interp(be.freq(b)) * 100 / 10;  // interp zwraca dB*10
                if (mB < min) mB = min;
                if (mB > max) mB = max;
                be.level(b, mB);
            }
        } catch (Throwable t) { }
    }

    /** Poziom (dB*10) dla dowolnej czestotliwosci - interpolacja w skali log miedzy naszymi pasmami. */
    private static int interp(int hz) {
        if (hz <= FREQ[0]) return level(0) * 10;
        if (hz >= FREQ[4]) return level(4) * 10;
        for (int i = 0; i < 4; i++) {
            if (hz <= FREQ[i + 1]) {
                // przyblizony log2 przez liczenie oktaw w 1/16
                int a = log16(FREQ[i]), b = log16(FREQ[i + 1]), x = log16(hz);
                int t = (x - a) * 256 / Math.max(1, b - a);
                return (level(i) * 10 * (256 - t) + level(i + 1) * 10 * t) / 256;
            }
        }
        return 0;
    }

    /** log2(v) * 16 (calkowite przyblizenie). */
    private static int log16(int v) {
        int r = 0;
        while (v >= 2) { v >>= 1; r += 16; }
        return r;
    }

    /**
     * Ponowne ustawienie po starcie odtwarzania. Telefon potrafi zignorowac ustawienia
     * zadane przed start() (stad "trzeba wylaczyc i wlaczyc"), wiec po chwili
     * przelaczamy korektor tak samo, jak robi to recznie uzytkownik.
     */
    static void applyAfterStart() {
        if (!available || !Settings.eqOn) return;
        Thread t = new Thread(new Runnable() {
            public void run() {
                try { Thread.sleep(300); } catch (InterruptedException e) { }
                try {
                    if (!available) return;
                    be.enable(false);
                    apply();
                } catch (Throwable x) { }
            }
        });
        t.start();
    }

    static void preset(int p) {
        Settings.eqPreset = p;
        apply();
    }

    /** Zmiana pojedynczego pasma - przechodzi na ustawienia "Wlasne". */
    static void adjust(int band, int delta) {
        if (Settings.eqPreset != CUSTOM) {
            for (int i = 0; i < 5; i++) Settings.eqCustom[i] = level(i);
            Settings.eqPreset = CUSTOM;
        }
        int v = Settings.eqCustom[band] + delta;
        if (v < MIN_DB) v = MIN_DB;
        if (v > MAX_DB) v = MAX_DB;
        Settings.eqCustom[band] = v;
        apply();
    }
}
