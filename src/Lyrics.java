import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.Vector;
import javax.microedition.rms.RecordStore;

/**
 * Teksty piosenek.
 *
 * Formaty:
 *  - Lyricsfile (*.lyricsfile.yaml, *.yaml) - format LRCLIB, ktory pobiera sie z lrc.red:
 *    metadata (title, artist, offset_ms, instrumental), lines (text, start_ms, end_ms, words),
 *    plain (tekst bez czasow). Brak "lines" = tekst niezsynchronizowany.
 *  - LRC (*.lrc): [mm:ss.xx]tekst, [offset:...], [ar:], [ti:], znaczniki slow <mm:ss.xx>.
 *  - TXT (*.txt) o tej samej nazwie co plik audio - zwykly tekst.
 *
 * Dopasowanie do utworu: ta sama nazwa pliku co utwor, albo tytul/wykonawca z metadanych
 * pliku tekstu, albo nazwa w stylu lrc.red ("Wykonawca_-_Tytul", polskie litery jako "_").
 */
final class Lyrics {
    boolean synced;
    boolean instrumental;
    String[] text = new String[0];
    int[] start = new int[0];
    /** Dla linii z synchronizacja slow: konce slow (pozycje znakow) i ich czasy startu. */
    int[][] wordEnd;
    int[][] wordStart;

    // ------------------------------------------------------------ dopasowanie / indeks
    private static Hashtable map = new Hashtable();   // Integer(track.key) -> sciezka
    private static final String STORE = "ap_lyr";

    static String pathFor(Track t) {
        return t == null ? null : (String) map.get(new Integer(t.key));
    }

    static boolean has(Track t) {
        return pathFor(t) != null;
    }

    static boolean isLyricsFile(String lower) {
        return lower.endsWith(".lrc") || lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".txt");
    }

    /** Nazwa bez rozszerzen (".lyricsfile.yaml" liczone jako jedno). */
    static String base(String name) {
        String l = name.toLowerCase();
        if (l.endsWith(".lyricsfile.yaml")) return name.substring(0, name.length() - 16);
        if (l.endsWith(".lyricsfile.yml")) return name.substring(0, name.length() - 15);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /**
     * Buduje indeks tekstow po skanowaniu.
     * files: Vector sciezek do plikow z tekstami (znalezionych w katalogach z muzyka).
     */
    static void index(Vector files, Track[] tracks) {
        Hashtable byBase = new Hashtable();     // "katalog|nazwa" -> sciezka
        Hashtable byMeta = new Hashtable();     // klucz(wykonawca|tytul) -> sciezka
        Hashtable byTitle = new Hashtable();    // klucz(tytul) -> sciezka lub "" gdy niejednoznaczne
        Vector skel = new Vector();             // {szkielet nazwy, sciezka}
        for (int i = 0; i < files.size(); i++) {
            String p = (String) files.elementAt(i);
            int slash = p.lastIndexOf('/');
            String dir = p.substring(0, slash + 1);
            String name = p.substring(slash + 1);
            String b = base(name);
            byBase.put(dir + "|" + b.toLowerCase(), p);
            if (name.toLowerCase().endsWith(".txt")) continue;   // txt tylko po nazwie
            String[] at = peekMeta(p);
            if (at != null && at[1].length() > 0) {
                byMeta.put(Text.key(at[0]) + "|" + Text.key(at[1]), p);
                String tk = Text.key(at[1]);
                byTitle.put(tk, byTitle.containsKey(tk) ? "" : p);
            }
            skel.addElement(new String[] { skeleton(b), p });
        }
        Hashtable m = new Hashtable();
        for (int i = 0; i < tracks.length; i++) {
            Track t = tracks[i];
            String dir = Library.dirs[t.dir];
            String p = (String) byBase.get(dir + "|" + base(t.file).toLowerCase());
            if (p == null) p = (String) byMeta.get(Text.key(t.artist) + "|" + Text.key(t.title));
            if (p == null) {
                String tp = (String) byTitle.get(Text.key(t.title));
                if (tp != null && tp.length() > 0) {
                    String[] at = peekMeta(tp);
                    String a1 = Text.key(at != null ? at[0] : ""), a2 = Text.key(t.artist);
                    if (a1.length() > 0 && a2.length() > 0 && (a1.startsWith(a2) || a2.startsWith(a1))) p = tp;
                }
            }
            if (p == null) {
                String want = skeleton(t.artist + " - " + t.title);
                for (int k = 0; k < skel.size() && p == null; k++) {
                    String[] s = (String[]) skel.elementAt(k);
                    if (wildMatch(s[0], want)) p = s[1];
                }
            }
            if (p != null) m.put(new Integer(t.key), p);
        }
        map = m;
        save();
    }

    /** "Fisz - Polepiony" -> "fisz_-_polepiony"; znaki spoza [a-z0-9-] -> '_'. */
    static String skeleton(String s) {
        String l = s.toLowerCase();
        StringBuffer sb = new StringBuffer(l.length());
        for (int i = 0; i < l.length(); i++) {
            char c = l.charAt(i);
            sb.append((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' ? c : '_');
        }
        return sb.toString();
    }

    /** '_' w nazwie pliku pasuje do dowolnego znaku (lrc.red zamienia tak polskie litery). */
    static boolean wildMatch(String file, String want) {
        if (file.length() != want.length()) return false;
        for (int i = 0; i < file.length(); i++) {
            char a = file.charAt(i), b = want.charAt(i);
            if (a != b && a != '_' && b != '_') return false;
        }
        return true;
    }

    /** Odczyt {wykonawca, tytul} z naglowka pliku tekstu (yaml: metadata, lrc: [ar:] [ti:]). */
    private static String[] peekMeta(String path) {
        byte[] b = Files.read(path, 256 * 1024);
        if (b == null) return null;
        int n = Math.min(b.length, 4096);
        String s = decode(b, n);
        String artist = "", title = "";
        if (path.toLowerCase().endsWith(".lrc")) {
            artist = lrcTag(s, "ar");
            title = lrcTag(s, "ti");
        } else {
            Vector lines = split(s);
            boolean inMeta = false;
            for (int i = 0; i < lines.size(); i++) {
                String ln = (String) lines.elementAt(i);
                if (ln.length() == 0) continue;
                int ind = indent(ln);
                String tr = ln.trim();
                if (ind == 0) {
                    inMeta = tr.startsWith("metadata:");
                    if (!inMeta && (tr.startsWith("lines:") || tr.startsWith("plain:"))) break;
                    continue;
                }
                if (!inMeta) continue;
                if (tr.startsWith("title:")) title = scalar(tr.substring(6));
                else if (tr.startsWith("artist:")) artist = scalar(tr.substring(7));
            }
        }
        return new String[] { artist, title };
    }

    private static String lrcTag(String s, String tag) {
        int i = s.indexOf("[" + tag + ":");
        if (i < 0) return "";
        int e = s.indexOf(']', i);
        if (e < 0) return "";
        return s.substring(i + tag.length() + 2, e).trim();
    }

    // ------------------------------------------------------------ wczytywanie
    static Lyrics load(Track t) {
        String p = pathFor(t);
        if (p == null) return null;
        byte[] b = Files.read(p, 256 * 1024);
        if (b == null) return null;
        String s = decode(b, b.length);
        String l = p.toLowerCase();
        Lyrics y;
        if (l.endsWith(".lrc")) y = parseLrc(s);
        else if (l.endsWith(".txt")) y = plain(split(s));
        else y = parseYaml(s);
        return y;
    }

    private static String decode(byte[] b, int n) {
        int off = 0;
        if (n >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) off = 3;
        if (n >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) return Text.utf16(b, 0, n, false);
        if (n >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) return Text.utf16(b, 0, n, true);
        return Text.utf8(b, off, n - off);
    }

    private static Vector split(String s) {
        Vector v = new Vector();
        int start = 0;
        for (int i = 0; i <= s.length(); i++) {
            if (i == s.length() || s.charAt(i) == '\n') {
                int e = i;
                if (e > start && s.charAt(e - 1) == '\r') e--;
                v.addElement(s.substring(start, e));
                start = i + 1;
            }
        }
        return v;
    }

    private static int indent(String s) {
        int i = 0;
        while (i < s.length() && s.charAt(i) == ' ') i++;
        return i;
    }

    private static Lyrics plain(Vector lines) {
        // obetnij puste linie na koncach
        int a = 0, z = lines.size();
        while (a < z && ((String) lines.elementAt(a)).trim().length() == 0) a++;
        while (z > a && ((String) lines.elementAt(z - 1)).trim().length() == 0) z--;
        Lyrics y = new Lyrics();
        y.text = new String[z - a];
        for (int i = a; i < z; i++) y.text[i - a] = ((String) lines.elementAt(i)).trim();
        y.start = new int[y.text.length];
        return y;
    }

    // ------------------------------------------------------------ YAML (Lyricsfile)
    /**
     * Prosty parser dokladnie tej struktury - nie ogolny YAML.
     * Obsluguje skalary zwykle, '...' i "..." (z \" \\ \n \t \\uXXXX) oraz blok "plain: |".
     */
    static Lyrics parseYaml(String s) {
        Vector lines = split(s);
        Vector tx = new Vector(), st = new Vector(), wt = new Vector(), ws = new Vector();
        Vector plainLines = null;
        int offset = 0;
        boolean instr = false;
        String section = "";
        int itemIndent = -1;
        String curText = null;
        int curStart = -1;
        Vector curWords = null, curWordStarts = null;
        boolean inWords = false;
        int wordsIndent = -1;
        String wText = null;
        int wStart = -1;

        for (int i = 0; i < lines.size(); i++) {
            String ln = (String) lines.elementAt(i);
            String tr = ln.trim();
            if (tr.length() == 0 || tr.startsWith("#")) continue;
            int ind = indent(ln);
            if (ind == 0) {
                // zamknij biezacy element
                if (curText != null || curStart >= 0) {
                    if (inWords && wText != null) { curWords.addElement(wText); curWordStarts.addElement(new Integer(wStart)); }
                    addLine(tx, st, wt, ws, curText, curStart, curWords, curWordStarts);
                    curText = null; curStart = -1; curWords = null; curWordStarts = null; inWords = false; wText = null;
                }
                int c = tr.indexOf(':');
                section = c > 0 ? tr.substring(0, c) : tr;
                if (section.equals("plain")) {
                    String v = tr.substring(c + 1).trim();
                    if (v.startsWith("|") || v.startsWith(">")) {
                        // blok: wszystkie kolejne linie z wcieciem > 0 (lub puste)
                        plainLines = new Vector();
                        int blockInd = -1;
                        int j = i + 1;
                        for (; j < lines.size(); j++) {
                            String pl = (String) lines.elementAt(j);
                            if (pl.trim().length() == 0) { plainLines.addElement(""); continue; }
                            int pi = indent(pl);
                            if (pi == 0) break;
                            if (blockInd < 0) blockInd = pi;
                            plainLines.addElement(pl.length() > blockInd ? pl.substring(Math.min(blockInd, pi)) : "");
                        }
                        i = j - 1;
                    } else if (v.length() > 0) {
                        plainLines = split(scalar(v));
                    }
                    section = "";
                }
                continue;
            }
            if (section.equals("metadata")) {
                if (tr.startsWith("offset_ms:")) offset = MetaReader.leadingIntSigned(scalar(tr.substring(10)));
                else if (tr.startsWith("instrumental:")) instr = scalar(tr.substring(13)).equals("true");
            } else if (section.equals("lines")) {
                if (tr.startsWith("- ") || tr.equals("-")) {
                    if (itemIndent < 0) itemIndent = ind;
                    if (ind == itemIndent) {
                        // nowa linia tekstu
                        if (curText != null || curStart >= 0) {
                            if (inWords && wText != null) { curWords.addElement(wText); curWordStarts.addElement(new Integer(wStart)); }
                            addLine(tx, st, wt, ws, curText, curStart, curWords, curWordStarts);
                        }
                        curText = null; curStart = -1; curWords = null; curWordStarts = null; inWords = false; wText = null;
                        tr = tr.substring(1).trim();
                        if (tr.length() == 0) continue;
                    } else if (inWords && ind >= wordsIndent) {
                        // nowe slowo
                        if (wText != null) { curWords.addElement(wText); curWordStarts.addElement(new Integer(wStart)); }
                        wText = null; wStart = -1;
                        tr = tr.substring(1).trim();
                        if (tr.length() == 0) continue;
                    }
                }
                if (inWords && ind > itemIndent + 2 && !tr.startsWith("words:")) {
                    if (wordsIndent < 0) wordsIndent = ind;
                    if (tr.startsWith("text:")) wText = scalar(tr.substring(5));
                    else if (tr.startsWith("start_ms:")) wStart = MetaReader.leadingIntSigned(scalar(tr.substring(9)));
                    continue;
                }
                if (tr.startsWith("text:")) curText = scalar(tr.substring(5));
                else if (tr.startsWith("start_ms:")) curStart = MetaReader.leadingIntSigned(scalar(tr.substring(9)));
                else if (tr.startsWith("words:")) {
                    String rest = tr.substring(6).trim();
                    if (!rest.equals("[]")) {
                        inWords = true;
                        wordsIndent = -1;
                        curWords = new Vector();
                        curWordStarts = new Vector();
                        wText = null;
                    }
                }
            }
        }
        if (curText != null || curStart >= 0) {
            if (inWords && wText != null) { curWords.addElement(wText); curWordStarts.addElement(new Integer(wStart)); }
            addLine(tx, st, wt, ws, curText, curStart, curWords, curWordStarts);
        }

        Lyrics y;
        if (tx.size() > 0) {
            y = new Lyrics();
            y.synced = true;
            int n = tx.size();
            y.text = new String[n];
            y.start = new int[n];
            y.wordEnd = new int[n][];
            y.wordStart = new int[n][];
            for (int i = 0; i < n; i++) {
                y.text[i] = (String) tx.elementAt(i);
                y.start[i] = ((Integer) st.elementAt(i)).intValue() - offset;
                y.wordEnd[i] = (int[]) wt.elementAt(i);
                y.wordStart[i] = (int[]) ws.elementAt(i);
                if (y.wordStart[i] != null) {
                    for (int k = 0; k < y.wordStart[i].length; k++) y.wordStart[i][k] -= offset;
                }
            }
            boolean anyWords = false;
            for (int i = 0; i < n; i++) if (y.wordEnd[i] != null) anyWords = true;
            if (!anyWords) { y.wordEnd = null; y.wordStart = null; }
            sortByTime(y);
        } else if (plainLines != null) {
            y = plain(plainLines);
        } else {
            y = new Lyrics();
        }
        y.instrumental = instr;
        return y;
    }

    private static void addLine(Vector tx, Vector st, Vector wt, Vector ws, String text, int start,
                                Vector words, Vector wstarts) {
        if (start < 0) return;
        int[] we = null, wsa = null;
        if (words != null && words.size() > 0) {
            StringBuffer sb = new StringBuffer();
            we = new int[words.size()];
            wsa = new int[words.size()];
            int last = start;
            for (int i = 0; i < words.size(); i++) {
                sb.append((String) words.elementAt(i));
                we[i] = sb.length();
                int w = ((Integer) wstarts.elementAt(i)).intValue();
                if (w < 0) w = last;
                wsa[i] = w;
                last = w;
            }
            if (text == null || text.length() == 0) text = sb.toString();
            else if (!text.equals(sb.toString())) { we = null; wsa = null; }  // niespojne - bez slow
        }
        tx.addElement(text == null ? "" : text);
        st.addElement(new Integer(start));
        wt.addElement(we);
        ws.addElement(wsa);
    }

    /** Wartosc skalarna YAML po dwukropku. */
    static String scalar(String v) {
        v = v.trim();
        if (v.length() == 0) return "";
        char q = v.charAt(0);
        if (q == '"') {
            StringBuffer sb = new StringBuffer();
            for (int i = 1; i < v.length(); i++) {
                char c = v.charAt(i);
                if (c == '"') break;
                if (c == '\\' && i + 1 < v.length()) {
                    char e = v.charAt(++i);
                    switch (e) {
                        case 'n': sb.append('\n'); break;
                        case 't': sb.append('\t'); break;
                        case 'r': break;
                        case '0': break;
                        case 'u':
                            if (i + 4 < v.length()) {
                                try { sb.append((char) Integer.parseInt(v.substring(i + 1, i + 5), 16)); }
                                catch (Exception x) { }
                                i += 4;
                            }
                            break;
                        case 'x':
                            if (i + 2 < v.length()) {
                                try { sb.append((char) Integer.parseInt(v.substring(i + 1, i + 3), 16)); }
                                catch (Exception x) { }
                                i += 2;
                            }
                            break;
                        default: sb.append(e);
                    }
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }
        if (q == '\'') {
            StringBuffer sb = new StringBuffer();
            for (int i = 1; i < v.length(); i++) {
                char c = v.charAt(i);
                if (c == '\'') {
                    if (i + 1 < v.length() && v.charAt(i + 1) == '\'') { sb.append('\''); i++; }
                    else break;
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }
        // zwykly skalar - komentarz " #" na koncu
        int h = v.indexOf(" #");
        if (h >= 0) v = v.substring(0, h).trim();
        if (v.equals("~") || v.equals("null")) return "";
        return v;
    }

    // ------------------------------------------------------------ LRC
    static Lyrics parseLrc(String s) {
        Vector lines = split(s);
        Vector tx = new Vector(), st = new Vector();
        Vector untimed = new Vector();
        int offset = 0;
        for (int i = 0; i < lines.size(); i++) {
            String ln = ((String) lines.elementAt(i)).trim();
            if (ln.length() == 0) { untimed.addElement(""); continue; }
            int p = 0;
            Vector times = new Vector();
            while (p < ln.length() && ln.charAt(p) == '[') {
                int e = ln.indexOf(']', p);
                if (e < 0) break;
                String tag = ln.substring(p + 1, e);
                int t = lrcTime(tag);
                if (t >= 0) times.addElement(new Integer(t));
                else if (tag.toLowerCase().startsWith("offset:")) offset = MetaReader.leadingIntSigned(tag.substring(7).trim());
                p = e + 1;
            }
            String text = stripWordTags(ln.substring(p)).trim();
            if (times.size() == 0) {
                if (p == 0) untimed.addElement(text);   // linia bez znacznikow
                continue;
            }
            for (int k = 0; k < times.size(); k++) {
                tx.addElement(text);
                st.addElement(times.elementAt(k));
            }
        }
        if (tx.size() == 0) return plain(untimed);
        Lyrics y = new Lyrics();
        y.synced = true;
        int n = tx.size();
        y.text = new String[n];
        y.start = new int[n];
        for (int i = 0; i < n; i++) {
            y.text[i] = (String) tx.elementAt(i);
            y.start[i] = ((Integer) st.elementAt(i)).intValue() - offset;
        }
        sortByTime(y);
        return y;
    }

    /** "mm:ss", "mm:ss.xx", "mm:ss.xxx", "mm:ss:xx" -> ms, albo -1. */
    static int lrcTime(String t) {
        int c = t.indexOf(':');
        if (c <= 0) return -1;
        for (int i = 0; i < c; i++) if (t.charAt(i) < '0' || t.charAt(i) > '9') return -1;
        int min = Integer.parseInt(t.substring(0, c));
        String r = t.substring(c + 1);
        int sep = r.indexOf('.');
        if (sep < 0) sep = r.indexOf(':');
        String secS = sep < 0 ? r : r.substring(0, sep);
        if (secS.length() == 0 || secS.length() > 2) return -1;
        for (int i = 0; i < secS.length(); i++) if (secS.charAt(i) < '0' || secS.charAt(i) > '9') return -1;
        int ms = 0;
        if (sep >= 0) {
            String f = r.substring(sep + 1);
            if (f.length() == 0 || f.length() > 3) return -1;
            for (int i = 0; i < f.length(); i++) if (f.charAt(i) < '0' || f.charAt(i) > '9') return -1;
            ms = Integer.parseInt(f);
            if (f.length() == 1) ms *= 100;
            else if (f.length() == 2) ms *= 10;
        }
        return min * 60000 + Integer.parseInt(secS) * 1000 + ms;
    }

    private static String stripWordTags(String s) {
        if (s.indexOf('<') < 0) return s;
        StringBuffer sb = new StringBuffer();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '<') {
                int e = s.indexOf('>', i);
                if (e > 0 && lrcTime(s.substring(i + 1, e)) >= 0) { i = e + 1; continue; }
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }

    private static void sortByTime(Lyrics y) {
        int n = y.text.length;
        for (int i = 1; i < n; i++) {
            int s = y.start[i];
            String t = y.text[i];
            int[] we = y.wordEnd != null ? y.wordEnd[i] : null;
            int[] ws = y.wordStart != null ? y.wordStart[i] : null;
            int j = i - 1;
            while (j >= 0 && y.start[j] > s) {
                y.start[j + 1] = y.start[j];
                y.text[j + 1] = y.text[j];
                if (y.wordEnd != null) { y.wordEnd[j + 1] = y.wordEnd[j]; y.wordStart[j + 1] = y.wordStart[j]; }
                j--;
            }
            y.start[j + 1] = s;
            y.text[j + 1] = t;
            if (y.wordEnd != null) { y.wordEnd[j + 1] = we; y.wordStart[j + 1] = ws; }
        }
    }

    // ------------------------------------------------------------ czas
    /** Indeks biezacej linii (-1 = przed pierwsza). */
    int lineAt(long ms) {
        int lo = 0, hi = start.length - 1, r = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >> 1;
            if (start[mid] <= ms) { r = mid; lo = mid + 1; }
            else hi = mid - 1;
        }
        return r;
    }

    /** Ile znakow linii jest juz "zaspiewane" (synchronizacja slow); -1 = brak danych. */
    int sungChars(int line, long ms) {
        if (wordEnd == null || line < 0 || wordEnd[line] == null) return -1;
        int[] ws = wordStart[line], we = wordEnd[line];
        int r = 0;
        for (int i = 0; i < ws.length; i++) {
            if (ws[i] <= ms) r = we[i];
            else break;
        }
        return r;
    }

    // ------------------------------------------------------------ zapis indeksu
    static void save() {
        RecordStore rs = null;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(1);
            o.writeInt(map.size());
            Enumeration e = map.keys();
            while (e.hasMoreElements()) {
                Integer k = (Integer) e.nextElement();
                o.writeInt(k.intValue());
                o.writeUTF((String) map.get(k));
            }
            o.flush();
            byte[] b = bo.toByteArray();
            rs = RecordStore.openRecordStore(STORE, true);
            if (rs.getNumRecords() == 0) rs.addRecord(b, 0, b.length);
            else rs.setRecord(1, b, 0, b.length);
        } catch (Throwable t) {
        } finally {
            if (rs != null) try { rs.closeRecordStore(); } catch (Throwable t) { }
        }
    }

    static void load() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, false);
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(rs.getRecord(1)));
            if (in.readInt() != 1) return;
            int n = in.readInt();
            Hashtable m = new Hashtable(n * 2 + 1);
            for (int i = 0; i < n; i++) {
                int k = in.readInt();
                m.put(new Integer(k), in.readUTF());
            }
            map = m;
        } catch (Throwable t) {
        } finally {
            if (rs != null) try { rs.closeRecordStore(); } catch (Throwable t) { }
        }
    }
}
