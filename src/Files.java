import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Enumeration;
import java.util.Vector;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.io.file.FileSystemRegistry;

/**
 * Pomocnicze operacje na plikach (JSR-75).
 * Sciezki trzymamy w postaci "e:/Muzyka/plik.mp3" (bez file:///, nieescapowane).
 */
final class Files {

    /** Czy ostatnio dzialal adres escapowany (%20) - zapamietujemy, zeby nie probowac dwa razy. */
    private static int mode = 0; // 0 = nie wiadomo, 1 = escapowany, 2 = surowy

    static String escaped(String path) {
        StringBuffer sb = new StringBuffer(path.length() + 16);
        sb.append("file:///");
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '/' || c == ':' || c == '-' || c == '_' || c == '.' || c == '~'
                    || c == '!' || c == '*' || c == '\'' || c == '(' || c == ')') {
                sb.append(c);
            } else if (c < 0x80) {
                hex(sb, c);
            } else if (c < 0x800) {
                hex(sb, 0xC0 | (c >> 6));
                hex(sb, 0x80 | (c & 0x3F));
            } else {
                hex(sb, 0xE0 | (c >> 12));
                hex(sb, 0x80 | ((c >> 6) & 0x3F));
                hex(sb, 0x80 | (c & 0x3F));
            }
        }
        return sb.toString();
    }

    private static void hex(StringBuffer sb, int v) {
        sb.append('%');
        sb.append("0123456789ABCDEF".charAt((v >> 4) & 15));
        sb.append("0123456789ABCDEF".charAt(v & 15));
    }

    static String raw(String path) {
        return "file:///" + path;
    }

    /** Adres w formacie, ktory zadzialal ostatnio (dla odtwarzacza). */
    static String url(String path) {
        return mode == 2 ? raw(path) : escaped(path);
    }

    static String altUrl(String path) {
        return mode == 2 ? escaped(path) : raw(path);
    }

    static FileConnection open(String path, int access) throws IOException {
        String a = url(path);
        boolean plain = a.equals(altUrl(path)); // brak znakow do escapowania
        try {
            FileConnection fc = (FileConnection) Connector.open(a, access);
            if (plain || access != Connector.READ || fc.exists()) {
                if (mode == 0 && !plain) mode = 1;
                return fc;
            }
            // plik "nie istnieje" - moze telefon nie rozumie %20 albo odwrotnie
            close(fc);
        } catch (IOException e) {
            if (a.equals(altUrl(path))) throw e;
        } catch (IllegalArgumentException e) {
            if (a.equals(altUrl(path))) throw new IOException(e.toString());
        }
        FileConnection fc = (FileConnection) Connector.open(altUrl(path), access);
        if (access == Connector.READ && !fc.exists()) {
            close(fc);
            return (FileConnection) Connector.open(a, access);
        }
        mode = mode == 2 ? 1 : 2;
        return fc;
    }

    /** Strumien wejsciowy zamykajacy przy okazji polaczenie. */
    static InputStream in(String path) throws IOException {
        final FileConnection fc = open(path, Connector.READ);
        final InputStream is;
        try {
            is = fc.openInputStream();
        } catch (IOException e) {
            try { fc.close(); } catch (Throwable t) { }
            throw e;
        }
        return new InputStream() {
            public int read() throws IOException { return is.read(); }
            public int read(byte[] b, int o, int l) throws IOException { return is.read(b, o, l); }
            public long skip(long n) throws IOException { return is.skip(n); }
            public int available() throws IOException { return is.available(); }
            public void close() throws IOException {
                try { is.close(); } finally { fc.close(); }
            }
        };
    }

    static Vector roots() {
        Vector v = new Vector();
        try {
            Enumeration e = FileSystemRegistry.listRoots();
            while (e.hasMoreElements()) {
                String r = (String) e.nextElement();
                if (!r.endsWith("/")) r = r + "/";
                v.addElement(r);
            }
        } catch (Throwable t) { }
        return v;
    }

    /** Lista podkatalogow/plikow; katalogi koncza sie na "/". */
    static Vector list(String dir) {
        Vector v = new Vector();
        FileConnection fc = null;
        try {
            fc = open(dir, Connector.READ);
            Enumeration e = fc.list();
            while (e.hasMoreElements()) v.addElement(e.nextElement());
        } catch (Throwable t) {
        } finally {
            close(fc);
        }
        return v;
    }

    static void close(FileConnection fc) {
        if (fc != null) try { fc.close(); } catch (Throwable t) { }
    }

    static byte[] read(String path, int max) {
        FileConnection fc = null;
        InputStream in = null;
        try {
            fc = open(path, Connector.READ);
            if (!fc.exists()) return null;
            long size = fc.fileSize();
            if (size <= 0 || size > max) return null;
            byte[] b = new byte[(int) size];
            in = fc.openInputStream();
            int o = 0;
            while (o < b.length) {
                int r = in.read(b, o, b.length - o);
                if (r <= 0) break;
                o += r;
            }
            return o == b.length ? b : null;
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Throwable t) { }
            close(fc);
        }
    }

    static boolean write(String path, byte[] data) {
        FileConnection fc = null;
        OutputStream out = null;
        try {
            fc = open(path, Connector.READ_WRITE);
            if (fc.exists()) fc.truncate(0);
            else fc.create();
            out = fc.openOutputStream();
            out.write(data);
            out.flush();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (out != null) try { out.close(); } catch (Throwable t) { }
            close(fc);
        }
    }

    static boolean mkdirs(String dir) {
        // dir: "e:/AeroPlayer/cache/"
        int start = dir.indexOf('/') + 1;
        boolean ok = true;
        while (start > 0 && start < dir.length()) {
            int next = dir.indexOf('/', start);
            if (next < 0) break;
            String part = dir.substring(0, next + 1);
            FileConnection fc = null;
            try {
                fc = open(part, Connector.READ_WRITE);
                if (!fc.exists()) fc.mkdir();
            } catch (Throwable t) {
                ok = false;
            } finally {
                close(fc);
            }
            start = next + 1;
        }
        return ok;
    }

    static void deleteFiles(String dir) {
        Vector v = list(dir);
        for (int i = 0; i < v.size(); i++) {
            String n = (String) v.elementAt(i);
            if (n.endsWith("/")) continue;
            FileConnection fc = null;
            try {
                fc = open(dir + n, Connector.READ_WRITE);
                fc.delete();
            } catch (Throwable t) {
            } finally {
                close(fc);
            }
        }
    }
}
