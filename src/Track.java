/** Jeden utwor w bibliotece. */
final class Track {
    int dir;            // indeks katalogu w Library.dirs
    String file;        // nazwa pliku
    String title = "", artist = "", album = "", albumArtist = "";
    int trackNo;        // dysk*1000 + numer
    int year;
    int dur;            // ms, 0 = nieznany
    int size;           // rozmiar pliku (do szybkiego ponownego skanowania)
    int artOff = -1, artLen, artFlags;
    int key;            // hash sciezki - klucz statystyk i kolejki

    Album alb;          // nie zapisywane
    Artist art;
    Album cover;        // wlasna okladka utworu (gdy rozni sie od okladki albumu)

    /** Okladka do pokazania przy tym utworze. */
    Album pic() {
        return cover != null ? cover : alb;
    }

    String path() {
        return Library.dirs[dir] + file;
    }

    String who() {
        return artist.length() > 0 ? artist : "Nieznany wykonawca";
    }
}
