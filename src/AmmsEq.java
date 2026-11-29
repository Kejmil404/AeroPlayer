import javax.microedition.amms.GlobalManager;
import javax.microedition.amms.control.audioeffect.EqualizerControl;
import javax.microedition.media.Control;
import javax.microedition.media.Player;

/**
 * Korektor z JSR-234 (AMMS). Ladowany przez Class.forName - jesli telefon nie ma AMMS,
 * ta klasa po prostu sie nie zaladuje i reszta aplikacji dziala dalej.
 */
final class AmmsEq implements EqBackend {
    private static final String NAME = "javax.microedition.amms.control.audioeffect.EqualizerControl";
    private EqualizerControl eq;
    private String source = "";

    public boolean attach(Object player) {
        eq = null;
        try {
            Control c = ((Player) player).getControl(NAME);
            if (c instanceof EqualizerControl) {
                eq = (EqualizerControl) c;
                source = "odtwarzacz";
            }
        } catch (Throwable t) { }
        if (eq == null) {
            try {
                Control c = GlobalManager.getControl(NAME);
                if (c instanceof EqualizerControl) {
                    eq = (EqualizerControl) c;
                    source = "globalny";
                }
            } catch (Throwable t) { }
        }
        return eq != null && eq.getNumberOfBands() > 0;
    }

    public void detach() {
        eq = null;
    }

    public int bands() {
        return eq == null ? 0 : eq.getNumberOfBands();
    }

    public int freq(int band) {
        return eq == null ? 0 : eq.getCenterFreq(band) / 1000;
    }

    public int minMb() {
        return eq == null ? -1200 : eq.getMinBandLevel();
    }

    public int maxMb() {
        return eq == null ? 1200 : eq.getMaxBandLevel();
    }

    public void level(int band, int mB) {
        if (eq == null) return;
        try { eq.setBandLevel(mB, band); } catch (Throwable t) { }
    }

    public void enable(boolean on) {
        if (eq == null) return;
        try { eq.setEnabled(on); } catch (Throwable t) { }
    }

    public String describe() {
        if (eq == null) return "brak";
        StringBuffer sb = new StringBuffer();
        sb.append(bands()).append(" pasm (").append(source).append("), ");
        sb.append(minMb() / 100).append("..").append(maxMb() / 100).append(" dB");
        return sb.toString();
    }
}
