/** Album: grupa utworow + zrodlo okladki. */
final class Album {
    int id;             // indeks w Library.albums (zmienia sie po skanowaniu)
    String name, artist;
    Track[] tracks;
    Track artTrack;     // utwor z osadzona okladka
    String artFile;     // albo plik obrazka w katalogu (folder.jpg itp.)
    int cacheKey;       // stabilny klucz cache na karcie

    boolean hasArt() {
        return artTrack != null || artFile != null;
    }
}
