/** Wykonawca: "wszystkie utwory", "losowo" + jego albumy. */
final class ArtistScreen extends ListScreen {
    private final Artist a;

    ArtistScreen(Artist a) {
        this.a = a;
        title = a.name;
    }

    int count() { return a.albums.length + 2; }

    String label(int i) {
        if (i == 0) return "Wszystkie utwory";
        if (i == 1) return "Losowo";
        return a.albums[i - 2].name;
    }

    String sub(int i) {
        if (i == 0) return a.tracks.length + " utw.";
        if (i == 1) return "Wymieszaj utwory wykonawcy";
        Album al = a.albums[i - 2];
        int y = al.tracks[0].year;
        return (y > 0 ? y + " \u00B7 " : "") + al.tracks.length + " utw.";
    }

    Album art(int i) { return i < 2 ? null : a.albums[i - 2]; }
    int icon(int i) { return i == 0 ? Icons.NOTE : (i == 1 ? Icons.SHUFFLE : -1); }
    String jumpText(int i) { return i < 2 ? "" : a.albums[i - 2].name; }

    void select(int i) {
        if (i == 0) {
            ui.push(new TracksScreen(a.name, a.tracks, false));
        } else if (i == 1) {
            Engine.setQueue(a.tracks, -1, true);
            ui.openNowPlaying();
        } else {
            ui.push(new AlbumScreen(a.albums[i - 2]));
        }
    }
}
