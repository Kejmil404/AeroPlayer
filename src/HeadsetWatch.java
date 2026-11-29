/**
 * Pauza po odlaczeniu sluchawek.
 *
 * Java na telefonach nie ma standardowego "sluchawki podlaczone/odlaczone", wiec sluchamy
 * wszystkiego, co telefon moze zglosic:
 *  - zdarzen odtwarzacza (MMAPI) - niektore telefony zatrzymuja odtwarzacz albo wysylaja
 *    wlasne zdarzenie przy zmianie wyjscia audio,
 *  - czujnikow JSR-256 (jesli telefon wystawia sluchawki/akcesoria jako "czujnik").
 * Wszystko trafia do dziennika na ekranie "Test sluchawek", zeby sprawdzic, co robi konkretny model.
 */
final class HeadsetWatch {
    private static final String[] log = new String[16];
    private static int logN;
    static volatile String sensors = "nie sprawdzono";
    static volatile int changes;

    static void start() {
        try {
            Runnable r = (Runnable) Class.forName("SensorProbe").newInstance();
            Thread t = new Thread(r);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
        } catch (Throwable t) {
            sensors = "brak API czujnik\u00F3w (JSR-256)";
        }
    }

    static synchronized void log(String s) {
        long sec = System.currentTimeMillis() / 1000;
        String ts = Text.two((int) (sec / 60 % 60)) + ":" + Text.two((int) (sec % 60));
        System.arraycopy(log, 0, log, 1, log.length - 1);
        log[0] = ts + " " + s;
        if (logN < log.length) logN++;
        changes++;
        UI.wake();
    }

    static synchronized String[] entries() {
        String[] r = new String[logN];
        System.arraycopy(log, 0, r, 0, logN);
        return r;
    }

    /** Wolane przez Engine dla kazdego zdarzenia odtwarzacza. */
    static void playerEvent(String ev, Object data) {
        if ("durationUpdated".equals(ev)) return;
        String d = data == null ? "" : data.toString();
        if (d.length() > 40) d = d.substring(0, 40);
        log("odtwarzacz: " + ev + (d.length() > 0 ? " (" + d + ")" : ""));
        if (looksLikeUnplug(ev + " " + d)) pause("zdarzenie " + ev);
    }

    static void sensorChange(String name, boolean available) {
        log("czujnik " + name + (available ? " dost\u0119pny" : " NIEDOST\u0118PNY"));
        if (!available && isAudioAccessory(name)) pause("czujnik " + name);
    }

    static void sensorValue(String name, String value) {
        log("czujnik " + name + " = " + value);
        String l = value.toLowerCase();
        if (isAudioAccessory(name) && (l.equals("0") || l.equals("false") || l.indexOf("disconn") >= 0
                || l.indexOf("remov") >= 0 || l.indexOf("none") >= 0)) {
            pause("czujnik " + name);
        }
    }

    private static boolean isAudioAccessory(String s) {
        String l = s.toLowerCase();
        String[] dev = { "headset", "headphone", "earphone", "accessor", "jack", "audio", "hands", "a2dp", "bluetooth" };
        for (int i = 0; i < dev.length; i++) if (l.indexOf(dev[i]) >= 0) return true;
        return false;
    }

    static boolean looksLikeUnplug(String s) {
        String l = s.toLowerCase();
        if (!isAudioAccessory(l) && l.indexOf("output") < 0 && l.indexOf("route") < 0) return false;
        String[] off = { "remov", "disconn", "unplug", "unavailable", "detach", "lost", "off", "speaker" };
        for (int i = 0; i < off.length; i++) if (l.indexOf(off[i]) >= 0) return true;
        return false;
    }

    private static void pause(String why) {
        if (!Settings.autoPause) return;
        log("-> pauza (" + why + ")");
        if (Engine.state == Engine.PLAYING) {
            Engine.toggle();
            if (UI.I != null) UI.I.toast("Pauza: od\u0142\u0105czono s\u0142uchawki");
        }
    }
}
