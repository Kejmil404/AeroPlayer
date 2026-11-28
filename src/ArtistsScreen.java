/** Lista wykonawcow z okladka ich albumu. */
final class ArtistsScreen extends ListScreen {
    ArtistsScreen() {
        title = "Wykonawcy";
    }

    int count() { return Library.artists.length; }
    String label(int i) { return Library.artists[i].name; }

    String sub(int i) {
        Artist a = Library.artists[i];
        int na = a.albums.length, nt = a.tracks.length;
        return na + (na == 1 ? " album" : (na % 10 >= 2 && na % 10 <= 4 && (na % 100 < 10 || na % 100 >= 20) ? " albumy" : " album\u00F3w"))
            + " \u00B7 " + nt + (nt == 1 ? " utw\u00F3r" : (nt % 10 >= 2 && nt % 10 <= 4 && (nt % 100 < 10 || nt % 100 >= 20) ? " utwory" : " utwor\u00F3w"));
    }

    Album art(int i) { return Library.artists[i].cover(); }

    void select(int i) {
        ui.push(new ArtistScreen(Library.artists[i]));
    }
}
