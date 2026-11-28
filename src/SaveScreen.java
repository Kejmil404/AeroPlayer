import java.util.Vector;
import javax.microedition.lcdui.Graphics;

/** Zapis zmian tagow w tle z paskiem postepu. */
final class SaveScreen extends Screen implements Runnable {
    private final Vector jobs;
    private final Track focus;
    private final boolean backToPlayer;
    private volatile int done, failed;
    private volatile String current = "", lastError;
    private volatile boolean finished;

    SaveScreen(Vector jobs, Track focus, boolean backToPlayer) {
        this.jobs = jobs;
        this.focus = focus;
        this.backToPlayer = backToPlayer;
        Thread t = new Thread(this);
        t.start();
    }

    public void run() {
        boolean resume = false;
        for (int i = 0; i < jobs.size(); i++) {
            Object[] j = (Object[]) jobs.elementAt(i);
            Track t = (Track) j[0];
            TagWriter.Edit e = (TagWriter.Edit) j[1];
            current = t.title;
            UI.wake();
            if (Engine.detach(t)) resume = true;
            String err = null;
            if (TagWriter.canWrite(t)) {
                err = TagWriter.write(t, e);
                if (err == null) Scanner.reread(t);
            } else {
                apply(t, e);   // np. M4A - tylko w bibliotece aplikacji
            }
            if (err != null) {
                failed++;
                lastError = err;
            }
            done = i + 1;
            UI.wake();
        }
        current = "Porz\u0105dkowanie biblioteki\u2026";
        UI.wake();
        Track[] all = Library.tracks;
        Vector v = new Vector(all.length);
        for (int i = 0; i < all.length; i++) v.addElement(all[i]);
        Library.build(v, Library.dirs, Library.dirArt);
        Library.save();
        Covers.libraryChanged();
        if (resume) Engine.toggle();
        current = failed == 0 ? "" : failed + " plik\u00F3w nie zapisano";
        finished = true;
        UI.wake();
    }

    private static void apply(Track t, TagWriter.Edit e) {
        if (e.title != null) t.title = e.title;
        if (e.artist != null) t.artist = e.artist;
        if (e.album != null) t.album = e.album;
        if (e.albumArtist != null) t.albumArtist = e.albumArtist;
        if (e.track >= 0) t.trackNo = (t.trackNo / 1000) * 1000 + e.track;
        if (e.year >= 0) t.year = e.year;
    }

    void paint(Graphics g) {
        bg(g);
        int W = Theme.W, H = Theme.H;
        int y = H / 3;
        g.setFont(Theme.fMB);
        Theme.shadowText(g, finished ? (failed == 0 ? "Zapisano" : "Zapisano z b\u0142\u0119dami") : "Zapisywanie tag\u00F3w\u2026",
                         W / 2, y, Graphics.TOP | Graphics.HCENTER, Theme.cText);
        y += Theme.fMB.getHeight() + 8;
        g.setFont(Theme.fS);
        g.setColor(Theme.cHi);
        g.drawString(done + " / " + jobs.size(), W / 2, y, Graphics.TOP | Graphics.HCENTER);
        y += Theme.fS.getHeight() + 4;
        g.setColor(Theme.cDim);
        g.drawString(Text.fit(Theme.fS, current, W - 16), W / 2, y, Graphics.TOP | Graphics.HCENTER);
        y += Theme.fS.getHeight() + 10;
        Theme.progress(g, 20, y, W - 40, 6, jobs.size() > 0 ? done * 1000 / jobs.size() : 0);
        if (lastError != null) {
            y += 16;
            g.setColor(0xFF8080);
            g.drawString(Text.fit(Theme.fS, lastError, W - 16), W / 2, y, Graphics.TOP | Graphics.HCENTER);
        }
        Theme.header(g, "Edycja tag\u00F3w", null);
        Theme.footer(g, null, finished ? "OK" : null, false);
    }

    int idleMs() {
        return finished ? 0 : 300;
    }

    boolean key(int k, int ga, boolean rep) {
        if (finished && !rep && (isBack(k) || k == LSK || ga == javax.microedition.lcdui.Canvas.FIRE)) {
            close();
        }
        return true;
    }

    private void close() {
        // biblioteka zostala przebudowana - stare ekrany list sa nieaktualne
        ui.root(new HomeScreen());
        if (backToPlayer && Engine.count() > 0) {
            ui.openNowPlaying();
        } else if (focus.alb != null) {
            ui.push(new AlbumScreen(focus.alb));
        }
        if (failed == 0) ui.toast(done == 1 ? "Zapisano tagi" : "Zapisano " + done + " plik\u00F3w");
    }
}
