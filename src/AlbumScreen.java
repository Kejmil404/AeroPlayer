import javax.microedition.lcdui.Graphics;

/** Album: duzy naglowek z okladka i lista utworow. */
final class AlbumScreen extends ListScreen {
    private final Album a;
    private String info;

    AlbumScreen(Album a) {
        this.a = a;
        title = a.name;
        mixed = Library.mixedArt(a);
        long total = 0;
        for (int i = 0; i < a.tracks.length; i++) total += a.tracks[i].dur;
        int y = a.tracks[0].year;
        info = (y > 0 ? y + " \u00B7 " : "") + a.tracks.length + " utw." + (total > 0 ? " \u00B7 " + Text.time(total) : "");
    }

    private final boolean mixed;

    int count() { return a.tracks.length; }
    /** "Playlista jako album" - kazdy utwor ma swoja okladke, wiec pokazujemy miniatury. */
    boolean thumbs() { return mixed; }
    Album art(int i) { return a.tracks[i].pic(); }

    String label(int i) {
        Track t = a.tracks[i];
        int n = t.trackNo % 1000;
        return (n > 0 ? Text.two(n) + ". " : "") + t.title;
    }

    String sub(int i) {
        Track t = a.tracks[i];
        if (t.artist.length() > 0 && !t.artist.equals(a.artist)) return t.artist;
        return null;
    }

    String right(int i) {
        int d = a.tracks[i].dur;
        return d > 0 ? Text.time(d) : null;
    }

    String jumpText(int i) { return a.tracks[i].title; }

    private int rh = -1;

    int rowH() {
        // gdy jakis utwor ma innego wykonawce - wiersze dwulinijkowe
        if (rh < 0) {
            if (mixed) return rh = Theme.ROW;
            rh = Theme.MENU;
            for (int i = 0; i < a.tracks.length; i++) if (sub(i) != null) { rh = Theme.ROW - 4; break; }
        }
        return rh;
    }

    int marked() {
        Track c = Engine.current();
        if (c == null || c.alb != a) return -1;
        for (int i = 0; i < a.tracks.length; i++) if (a.tracks[i] == c) return i;
        return -1;
    }

    Track optTrack(int i) { return a.tracks[i]; }
    boolean inAlbum() { return true; }

    void select(int i) {
        Engine.setQueue(a.tracks, i, false);
        ui.openNowPlaying();
    }

    int headH() {
        return Covers.SZ[Covers.GRID] + 14;
    }

    void paintHead(Graphics g, int y) {
        int cs = Covers.SZ[Covers.GRID];
        g.drawImage(Theme.panel(Theme.W - 8, headH() - 4), 4, y + 3, TL);
        Album pic = mixed && sel < a.tracks.length ? a.tracks[sel].pic() : a;
        g.drawImage(Covers.get(pic, Covers.GRID), 10, y + 7, TL);
        int tx = 10 + cs + 10, tw = Theme.W - tx - 10;
        g.setFont(Theme.fMB);
        Theme.shadowText(g, Text.fit(Theme.fMB, a.name, tw), tx, y + 10, TL, Theme.cText);
        g.setFont(Theme.fS);
        g.setColor(Theme.cHi);
        g.drawString(Text.fit(Theme.fS, a.artist, tw), tx, y + 12 + Theme.fMB.getHeight(), TL);
        g.setColor(Theme.cDim);
        g.drawString(Text.fit(Theme.fS, info, tw), tx, y + 14 + Theme.fMB.getHeight() + Theme.fS.getHeight(), TL);
    }
}
