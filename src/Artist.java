/** Wykonawca: jego albumy i utwory. */
final class Artist {
    String name;
    Album[] albums;
    Track[] tracks;

    /** Album do ilustracji (pierwszy z okladka). */
    Album cover() {
        for (int i = 0; i < albums.length; i++) if (albums[i].hasArt()) return albums[i];
        return albums.length > 0 ? albums[0] : null;
    }
}
