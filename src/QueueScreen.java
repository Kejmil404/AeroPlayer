/** Kolejka odtwarzania w aktualnej kolejnosci (takze losowej). */
final class QueueScreen extends ListScreen {
    QueueScreen() {
        title = "Kolejka";
        sel = Math.max(0, Engine.pos);
    }

    int count() { return Engine.count(); }
    String label(int i) { return Engine.atPos(i).title; }
    String sub(int i) { return Engine.atPos(i).who(); }
    Album art(int i) { return Engine.atPos(i).pic(); }
    int marked() { return Engine.pos; }

    String right(int i) {
        return i == Engine.pos ? null : Integer.toString(i + 1);
    }

    String headerRight() {
        return (Engine.shuffle ? "losowo \u00B7 " : "") + count() + " utw.";
    }

    String leftSoft() { return Engine.shuffle ? "Po kolei" : "Losowo"; }

    void leftAction() {
        Engine.setShuffle(!Engine.shuffle);
        sel = Math.max(0, Engine.pos);
        ui.toast(Engine.shuffle ? "Odtwarzanie losowe" : "Odtwarzanie po kolei");
    }

    void select(int i) {
        Engine.playPos(i);
        ui.openNowPlaying();
    }
}
