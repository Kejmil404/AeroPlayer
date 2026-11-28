import java.util.Vector;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextField;

/**
 * Edycja tagow natywnym formularzem telefonu (normalne pisanie T9 z polskimi znakami).
 * Pojedynczy utwor albo caly album naraz.
 */
final class EditForm implements CommandListener {
    private final Form form;
    private final Command save = new Command("Zapisz", Command.OK, 1);
    private final Command cancel = new Command("Anuluj", Command.BACK, 2);
    private final Track track;
    private final Album album;
    private final boolean backToPlayer;
    private TextField fTitle, fArtist, fAlbum, fAArtist, fTrack, fYear;
    private String oTitle, oArtist, oAlbum, oAArtist, oTrack, oYear;

    private EditForm(Track t, Album a, boolean backToPlayer) {
        track = t;
        album = a;
        this.backToPlayer = backToPlayer;
        form = new Form(t != null ? "Edytuj utw\u00F3r" : "Edytuj album");
        if (t != null) {
            form.append(new StringItem(null, t.file + (TagWriter.canWrite(t) ? ""
                    : "\n(nie MP3 \u2013 zmiany tylko w aplikacji)")));
            int no = t.trackNo % 1000;
            oTitle = t.title;
            oArtist = t.artist;
            oAlbum = t.album;
            oAArtist = t.albumArtist;
            oTrack = no > 0 ? Integer.toString(no) : "";
            oYear = t.year > 0 ? Integer.toString(t.year) : "";
            fTitle = field("Tytu\u0142", oTitle, TextField.ANY);
            fArtist = field("Wykonawca", oArtist, TextField.ANY);
            fAlbum = field("Album", oAlbum, TextField.ANY);
            fAArtist = field("Wykonawca albumu", oAArtist, TextField.ANY);
            fTrack = field("Nr utworu", oTrack, TextField.NUMERIC);
            fYear = field("Rok", oYear, TextField.NUMERIC);
        } else {
            Track f = a.tracks[0];
            form.append(new StringItem(null, a.tracks.length + " utwor\u00F3w. Puste pole = bez zmian."));
            oAlbum = f.album.length() > 0 ? f.album : a.name;
            oAArtist = f.albumArtist;
            boolean sameYear = true;
            for (int i = 1; i < a.tracks.length; i++) if (a.tracks[i].year != f.year) sameYear = false;
            oYear = sameYear && f.year > 0 ? Integer.toString(f.year) : "";
            oArtist = "";
            fAlbum = field("Album", oAlbum, TextField.ANY);
            fAArtist = field("Wykonawca albumu", oAArtist, TextField.ANY);
            fArtist = field("Wykonawca wszystkich utwor\u00F3w", "", TextField.ANY);
            fYear = field("Rok", oYear, TextField.NUMERIC);
        }
        form.addCommand(save);
        form.addCommand(cancel);
        form.setCommandListener(this);
    }

    private TextField field(String label, String value, int type) {
        int max = type == TextField.NUMERIC ? 4 : 120;
        if (value.length() > max) value = value.substring(0, max);
        TextField f = new TextField(label, value, max, type);
        form.append(f);
        return f;
    }

    static void track(Track t, boolean backToPlayer) {
        AeroPlayer.I.show(new EditForm(t, null, backToPlayer).form);
    }

    static void album(Album a, boolean backToPlayer) {
        AeroPlayer.I.show(new EditForm(null, a, backToPlayer).form);
    }

    public void commandAction(Command c, Displayable d) {
        AeroPlayer.I.show(null);
        if (c != save) return;
        Vector jobs = new Vector();
        if (track != null) {
            TagWriter.Edit e = new TagWriter.Edit();
            e.title = changed(fTitle, oTitle);
            e.artist = changed(fArtist, oArtist);
            e.album = changed(fAlbum, oAlbum);
            e.albumArtist = changed(fAArtist, oAArtist);
            e.track = num(fTrack, oTrack);
            e.year = num(fYear, oYear);
            if (!e.empty()) jobs.addElement(new Object[] { track, e });
        } else {
            String al = changed(fAlbum, oAlbum);
            if (al != null && al.length() == 0) al = null;      // pusty = bez zmian
            String aa = changed(fAArtist, oAArtist);
            String ar = fArtist.getString().trim();
            int y = num(fYear, oYear);
            if (fYear.getString().trim().length() == 0) y = -1;
            for (int i = 0; i < album.tracks.length; i++) {
                Track t = album.tracks[i];
                TagWriter.Edit e = new TagWriter.Edit();
                if (al != null && !al.equals(t.album)) e.album = al;
                if (aa != null && !aa.equals(t.albumArtist)) e.albumArtist = aa;
                if (ar.length() > 0 && !ar.equals(t.artist)) e.artist = ar;
                if (y >= 0 && y != t.year) e.year = y;
                if (!e.empty()) jobs.addElement(new Object[] { t, e });
            }
        }
        if (jobs.size() == 0) {
            UI.I.toast("Bez zmian");
            return;
        }
        Track focus = track != null ? track : album.tracks[0];
        UI.I.push(new SaveScreen(jobs, focus, backToPlayer));
    }

    private static String changed(TextField f, String old) {
        String v = f.getString().trim();
        return v.equals(old) ? null : v;
    }

    private static int num(TextField f, String old) {
        String v = f.getString().trim();
        if (v.equals(old)) return -1;
        return v.length() == 0 ? 0 : MetaReader.leadingInt(v);
    }
}
