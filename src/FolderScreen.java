import java.util.Vector;

/** Wybor folderu z muzyka. dir == null -> lista pamieci. */
final class FolderScreen extends ListScreen {
    private final String dir;
    private final Vector items = new Vector();

    FolderScreen(String dir) {
        this.dir = dir;
        title = dir == null ? "Wybierz pami\u0119\u0107" : dir;
        if (dir == null) {
            Vector r = Files.roots();
            for (int i = 0; i < r.size(); i++) items.addElement(r.elementAt(i));
        } else {
            Vector v = Files.list(dir);
            for (int i = 0; i < v.size(); i++) {
                String n = (String) v.elementAt(i);
                if (n.endsWith("/")) items.addElement(n);
            }
            // sortuj alfabetycznie
            Object[] a = new Object[items.size()];
            String[] k = new String[a.length];
            items.copyInto(a);
            for (int i = 0; i < a.length; i++) k[i] = Text.key((String) a[i]);
            Text.sort(a, k);
            items.removeAllElements();
            for (int i = 0; i < a.length; i++) items.addElement(a[i]);
        }
    }

    int count() { return items.size() + 1; }
    boolean thumbs() { return false; }

    String label(int i) {
        if (i == 0) return dir == null ? "Wszystkie pami\u0119ci" : "[ Wybierz ten folder ]";
        String n = (String) items.elementAt(i - 1);
        return n.endsWith("/") ? n.substring(0, n.length() - 1) : n;
    }

    int icon(int i) { return i == 0 ? Icons.CHECK : Icons.FOLDER; }
    String leftSoft() { return dir == null ? null : "Wybierz"; }
    void leftAction() { choose(dir); }

    void select(int i) {
        if (i == 0) {
            choose(dir == null ? "" : dir);
            return;
        }
        String n = (String) items.elementAt(i - 1);
        ui.push(new FolderScreen(dir == null ? n : dir + n));
    }

    private void choose(String path) {
        Settings.musicRoot = path;
        Settings.save();
        // zamknij wszystkie ekrany wyboru folderu
        while (ui.top() instanceof FolderScreen) ui.pop();
        ui.toast(path.length() == 0 ? "Muzyka: wszystkie pami\u0119ci" : "Muzyka: " + path);
        ui.push(new ScanScreen(false));
    }
}
