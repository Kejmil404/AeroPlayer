/** Lista utworow (wszystkie / wykonawcy). Wybor = odtworz liste od tego utworu. */
final class TracksScreen extends ListScreen {
    private final Track[] tracks;
    private final boolean showArtist;

    TracksScreen(String title, Track[] tracks, boolean showArtist) {
        this.title = title;
        this.tracks = tracks;
        this.showArtist = showArtist;
    }

    int count() { return tracks.length; }
    String label(int i) { return tracks[i].title; }

    String sub(int i) {
        Track t = tracks[i];
        return showArtist ? t.who() : t.alb.name;
    }

    Album art(int i) { return tracks[i].pic(); }

    String right(int i) {
        int d = tracks[i].dur;
        return d > 0 ? Text.time(d) : null;
    }

    private int mk = -1, mkChange = -1;

    int marked() {
        if (mkChange != Engine.changeCount) {
            mkChange = Engine.changeCount;
            mk = -1;
            Track c = Engine.current();
            for (int i = 0; c != null && i < tracks.length; i++) if (tracks[i] == c) { mk = i; break; }
        }
        return mk;
    }

    Track optTrack(int i) { return tracks[i]; }

    void select(int i) {
        Engine.setQueue(tracks, i, false);
        ui.openNowPlaying();
    }
}
