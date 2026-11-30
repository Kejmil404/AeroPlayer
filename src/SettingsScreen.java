import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;

/** Ustawienia: kolor i styl motywu, efekty, kodowanie tagow, folder muzyki, cache. */
final class SettingsScreen extends ListScreen {
    private static final int COLOR = 0, STYLE = 1, GLOSS = 2, ANIM = 3, BLUR = 4, EQ = 5, HEAD = 6, VOL = 7, ENC = 8, FOLDER = 9,
                             SCAN = 10, CACHE = 11, CLEAR = 12, RESET = 13, ABOUT = 14, N = 15;
    private boolean themeDirty, encChanged;

    SettingsScreen() {
        title = "Ustawienia";
    }

    int count() { return N; }
    boolean thumbs() { return false; }

    String label(int i) {
        switch (i) {
            case COLOR: return "Kolor motywu";
            case STYLE: return "Styl";
            case GLOSS: return "Po\u0142ysk";
            case ANIM: return "Animacje";
            case BLUR: return "T\u0142o z ok\u0142adki";
            case EQ: return "Korektor";
            case HEAD: return "S\u0142uchawki";
            case VOL: return "G\u0142o\u015bno\u015b\u0107";
            case ENC: return "Kodowanie tag\u00F3w";
            case FOLDER: return "Folder muzyki";
            case SCAN: return "Skanuj bibliotek\u0119";
            case CACHE: return "Cache ok\u0142adek";
            case CLEAR: return "Wyczy\u015B\u0107 cache ok\u0142adek";
            case RESET: return "Zeruj statystyki";
            case ABOUT: return "O programie";
        }
        return "";
    }

    String sub(int i) {
        switch (i) {
            case COLOR: return "\u2039 " + Theme.NAMES[Settings.color] + " \u203A";
            case STYLE: return Settings.light ? "\u2039 Jasny \u203A" : "\u2039 Ciemny \u203A";
            case GLOSS: return Settings.gloss == 0 ? "\u2039 Brak \u203A" : (Settings.gloss == 1 ? "\u2039 Delikatny \u203A" : "\u2039 Mocny \u203A");
            case ANIM: return Settings.anim ? "\u2039 W\u0142\u0105czone \u203A" : "\u2039 Wy\u0142\u0105czone (szybciej) \u203A";
            case BLUR: return Settings.blurBg ? "\u2039 W\u0142\u0105czone \u203A" : "\u2039 Wy\u0142\u0105czone \u203A";
            case EQ: return (Settings.eqOn ? "W\u0142\u0105czony: " : "Wy\u0142\u0105czony: ") + Eq.NAMES[Math.max(0, Math.min(Eq.CUSTOM, Settings.eqPreset))];
            case HEAD: return (Settings.autoPause ? "\u2039 Pauza po od\u0142\u0105czeniu \u203A" : "\u2039 Bez pauzy \u203A") + "  (\u015brodek: test)";
            case VOL: return Settings.sysVolume ? "\u2039 Tylko telefonu \u203A" : "\u2039 W\u0142asna w aplikacji \u203A";
            case ENC: return (Settings.cp1250 ? "\u2039 Windows-1250 (PL) \u203A" : "\u2039 ISO-8859-1 \u203A") + (encChanged ? " \u2013 zeskanuj" : "");
            case FOLDER: return Settings.musicRoot.length() == 0 ? "Wszystkie pami\u0119ci" : Settings.musicRoot;
            case SCAN: return Library.tracks.length + " utwor\u00F3w, " + Library.albums.length + " album\u00F3w";
            case CACHE: return Settings.coverCache ? (Covers.diskOk ? "\u2039 Na karcie \u203A" : "\u2039 B\u0142\u0105d zapisu \u2013 tylko RAM \u203A")
                                                   : "\u2039 Tylko pami\u0119\u0107 RAM \u203A";
            case CLEAR: return Covers.dir();
            case RESET: return "Usuwa histori\u0119 s\u0142uchania";
            case ABOUT: return "Wersja 1.0";
        }
        return null;
    }

    int rowH() {
        return Theme.fM.getHeight() + Theme.fS.getHeight() + 8;
    }

    int icon(int i) {
        switch (i) {
            case COLOR: case STYLE: case GLOSS: return Icons.GEAR;
            case ANIM: case BLUR: return Icons.NOW;
            case ENC: return Icons.LIST;
            case EQ: return Icons.STATS;
            case HEAD: return Icons.NOW;
            case VOL: return Icons.NOW;
            case FOLDER: return Icons.FOLDER;
            case SCAN: return Icons.SCAN;
            case CACHE: case CLEAR: return Icons.ALBUM;
            case RESET: return Icons.STATS;
            case ABOUT: return Icons.INFO;
        }
        return -1;
    }

    String leftSoft() { return null; }

    private int swatch() {
        return Math.min(14, (Theme.W - 20) / Theme.HUES.length - 2);
    }

    int extraBottom() {
        return sel == COLOR ? swatch() + 12 : 0;
    }

    void paint(Graphics g) {
        super.paint(g);
        // podglad palety kolorow przy zaznaczonej pozycji "Kolor motywu"
        if (sel == COLOR) {
            int n = Theme.HUES.length;
            int d = swatch();
            int tw = n * (d + 2);
            int x0 = (Theme.W - tw) / 2;
            int y = Theme.H - Theme.FTR - d - 6;
            g.drawImage(Theme.panel(tw + 10, d + 8), x0 - 5, y - 4, TL);
            for (int i = 0; i < n; i++) {
                int c = Theme.hsv(Theme.HUES[i], 190, 230);
                int x = x0 + i * (d + 2);
                g.setColor(c);
                g.fillArc(x, y, d, d, 0, 360);
                if (i == Settings.color) {
                    g.setColor(0xFFFFFF);
                    g.drawArc(x - 1, y - 1, d + 1, d + 1, 0, 360);
                }
            }
        }
    }

    boolean key(int k, int ga, boolean rep) {
        if (ga == Canvas.LEFT || ga == Canvas.RIGHT) {
            int d = ga == Canvas.LEFT ? -1 : 1;
            switch (sel) {
                case COLOR:
                    Settings.color = (Settings.color + d + Theme.HUES.length) % Theme.HUES.length;
                    themeDirty = true;
                    return true;
                case STYLE:
                    if (rep) return true;
                    Settings.light = !Settings.light;
                    themeDirty = true;
                    return true;
                case GLOSS:
                    if (rep) return true;
                    Settings.gloss = (Settings.gloss + d + 3) % 3;
                    themeDirty = true;
                    return true;
                case ANIM:
                    if (!rep) Settings.anim = !Settings.anim;
                    return true;
                case BLUR:
                    if (!rep) Settings.blurBg = !Settings.blurBg;
                    return true;
                case HEAD:
                    if (!rep) Settings.autoPause = !Settings.autoPause;
                    return true;
                case VOL:
                    if (!rep) {
                        Settings.sysVolume = !Settings.sysVolume;
                        Engine.applyVolume();
                    }
                    return true;
                case ENC:
                    if (!rep) {
                        Settings.cp1250 = !Settings.cp1250;
                        Text.cp1250 = Settings.cp1250;
                        encChanged = true;
                    }
                    return true;
                case CACHE:
                    if (!rep) {
                        Settings.coverCache = !Settings.coverCache;
                        Covers.diskOk = true;
                        Covers.libraryChanged();
                    }
                    return true;
            }
            return true;
        }
        return super.key(k, ga, rep);
    }

    void keyUp(int k, int ga, int repeats) {
        if (themeDirty) {
            themeDirty = false;
            Theme.build(Theme.W, Theme.H);
        }
    }

    void select(int i) {
        switch (i) {
            case COLOR: case STYLE: case GLOSS: case ANIM: case BLUR: case ENC: case CACHE: case VOL:
                key(0, Canvas.RIGHT, false);
                keyUp(0, Canvas.RIGHT, 0);
                break;
            case EQ:
                ui.push(new EqScreen());
                break;
            case HEAD:
                ui.push(new HeadsetScreen());
                break;
            case FOLDER:
                ui.push(new FolderScreen(null));
                break;
            case SCAN:
                ui.push(new ScanScreen(encChanged));
                encChanged = false;
                break;
            case CLEAR:
                ui.push(new ConfirmScreen("Usun\u0105\u0107 zapisane ok\u0142adki? Zostan\u0105 odtworzone przy przegl\u0105daniu.", new Runnable() {
                    public void run() {
                        Covers.clearDisk();
                        ui.toast("Cache wyczyszczony");
                    }
                }));
                break;
            case RESET:
                ui.push(new ConfirmScreen("Na pewno wyzerowa\u0107 ca\u0142\u0105 histori\u0119 s\u0142uchania?", new Runnable() {
                    public void run() {
                        Stats.reset();
                        ui.toast("Statystyki wyzerowane");
                    }
                }));
                break;
            case ABOUT:
                ui.push(new ConfirmScreen("AeroPlayer 1.0\nOdtwarzacz muzyki J2ME.\n\nPami\u0119\u0107: "
                        + (Runtime.getRuntime().freeMemory() / 1024) + " / " + (Runtime.getRuntime().totalMemory() / 1024)
                        + " KB\nOstatni klawisz: " + UI.lastKey
                        + "\nKorektor: " + Eq.info
                        + (Eq.controls.length() > 0 ? "\nKontrolki: " + Eq.controls : ""), null));
                break;
        }
    }

    void hidden() {
        Settings.save();
    }
}
