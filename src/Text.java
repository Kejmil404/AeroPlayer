import javax.microedition.lcdui.Font;

/** Dekodowanie tekstu z tagow, skracanie napisow, sortowanie z polskimi znakami. */
final class Text {

    /** true = bajty 0x80-0xFF w tagach Latin-1 traktujemy jak Windows-1250 (polskie tagi). */
    static boolean cp1250 = true;

    private static final String CP1250 =
        "\u20AC\u0081\u201A\u0083\u201E\u2026\u2020\u2021\u0088\u2030\u0160\u2039\u015A\u0164\u017D\u0179" +
        "\u0090\u2018\u2019\u201C\u201D\u2022\u2013\u2014\u0098\u2122\u0161\u203A\u015B\u0165\u017E\u017A" +
        "\u00A0\u02C7\u02D8\u0141\u00A4\u0104\u00A6\u00A7\u00A8\u00A9\u015E\u00AB\u00AC\u00AD\u00AE\u017B" +
        "\u00B0\u00B1\u02DB\u0142\u00B4\u00B5\u00B6\u00B7\u00B8\u0105\u015F\u00BB\u013D\u02DD\u013E\u017C" +
        "\u0154\u00C1\u00C2\u0102\u00C4\u0139\u0106\u00C7\u010C\u00C9\u0118\u00CB\u011A\u00CD\u00CE\u010E" +
        "\u0110\u0143\u0147\u00D3\u00D4\u0150\u00D6\u00D7\u0158\u016E\u00DA\u0170\u00DC\u00DD\u0162\u00DF" +
        "\u0155\u00E1\u00E2\u0103\u00E4\u013A\u0107\u00E7\u010D\u00E9\u0119\u00EB\u011B\u00ED\u00EE\u010F" +
        "\u0111\u0144\u0148\u00F3\u00F4\u0151\u00F6\u00F7\u0159\u016F\u00FA\u0171\u00FC\u00FD\u0163\u02D9";

    static String latin(byte[] b, int off, int len) {
        char[] c = new char[len];
        int n = 0;
        for (int i = 0; i < len; i++) {
            int v = b[off + i] & 0xFF;
            if (v == 0) break;
            c[n++] = (v >= 0x80 && cp1250) ? CP1250.charAt(v - 0x80) : (char) v;
        }
        return new String(c, 0, n);
    }

    static String utf8(byte[] b, int off, int len) {
        char[] c = new char[len];
        int n = 0, i = off, end = off + len;
        while (i < end) {
            int v = b[i++] & 0xFF;
            if (v == 0) break;
            if (v < 0x80) {
                c[n++] = (char) v;
            } else if ((v & 0xE0) == 0xC0 && i < end) {
                c[n++] = (char) (((v & 0x1F) << 6) | (b[i++] & 0x3F));
            } else if ((v & 0xF0) == 0xE0 && i + 1 < end) {
                c[n++] = (char) (((v & 0x0F) << 12) | ((b[i] & 0x3F) << 6) | (b[i + 1] & 0x3F));
                i += 2;
            } else if ((v & 0xF8) == 0xF0 && i + 2 < end) {
                i += 3;
                c[n++] = '?';
            } else {
                // niepoprawne UTF-8: potraktuj bajt jak Latin-1/1250
                c[n++] = cp1250 && v >= 0x80 ? CP1250.charAt(v - 0x80) : (char) v;
            }
        }
        return new String(c, 0, n);
    }

    static String utf16(byte[] b, int off, int len, boolean be) {
        int i = off, end = off + len;
        if (len >= 2) {
            int b0 = b[i] & 0xFF, b1 = b[i + 1] & 0xFF;
            if (b0 == 0xFF && b1 == 0xFE) { be = false; i += 2; }
            else if (b0 == 0xFE && b1 == 0xFF) { be = true; i += 2; }
        }
        char[] c = new char[len / 2 + 1];
        int n = 0;
        while (i + 1 < end) {
            int v = be ? (((b[i] & 0xFF) << 8) | (b[i + 1] & 0xFF))
                       : (((b[i + 1] & 0xFF) << 8) | (b[i] & 0xFF));
            i += 2;
            if (v == 0) break;
            if (v == 0xFEFF) continue;
            c[n++] = (char) v;
        }
        return new String(c, 0, n);
    }

    /** Tekst ramki ID3: pierwszy bajt = kodowanie. */
    static String id3(byte[] b, int off, int len) {
        if (len < 1) return "";
        int enc = b[off];
        String s;
        switch (enc) {
            case 1: s = utf16(b, off + 1, len - 1, false); break;
            case 2: s = utf16(b, off + 1, len - 1, true); break;
            case 3: s = utf8(b, off + 1, len - 1); break;
            default: s = latin(b, off + 1, len - 1);
        }
        return s.trim();
    }

    static String time(long ms) {
        if (ms < 0) return "--:--";
        int s = (int) (ms / 1000);
        int m = s / 60;
        s %= 60;
        if (m >= 60) {
            int h = m / 60;
            m %= 60;
            return h + ":" + (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
        }
        return m + ":" + (s < 10 ? "0" : "") + s;
    }

    /** Liczba z separatorem tysiecy (spacja). */
    static String num(long v) {
        String s = Long.toString(v);
        if (s.length() <= 3) return s;
        StringBuffer sb = new StringBuffer();
        int first = s.length() % 3;
        if (first > 0) sb.append(s.substring(0, first));
        for (int i = first; i < s.length(); i += 3) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(s.substring(i, i + 3));
        }
        return sb.toString();
    }

    /** Skraca tekst do szerokosci z wielokropkiem. */
    static String fit(Font f, String s, int w) {
        if (s == null) return "";
        if (f.stringWidth(s) <= w) return s;
        int ew = f.stringWidth("\u2026");
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >> 1;
            if (f.substringWidth(s, 0, mid) + ew <= w) lo = mid; else hi = mid - 1;
        }
        return s.substring(0, lo).trim() + "\u2026";
    }

    // ---- sortowanie z polskimi literami ----
    private static final String ORDER = "0123456789a\u0105bc\u0107de\u0119fghijkl\u0142mn\u0144o\u00F3pqrs\u015Btuvwxyz\u017A\u017C";

    /** Klucz sortowania: male litery, polskie znaki po swoich odpowiednikach, pomija "the ". */
    static String key(String s) {
        if (s == null) return "";
        String l = s.toLowerCase();
        if (l.startsWith("the ")) l = l.substring(4);
        StringBuffer sb = new StringBuffer(l.length());
        for (int i = 0; i < l.length(); i++) {
            char c = l.charAt(i);
            c = fold(c);
            int p = ORDER.indexOf(c);
            if (p >= 0) sb.append((char) ('0' + p));
            else if (c == ' ') sb.append(' ');
            else if (c > 127) sb.append((char) ('0' + 60 + (c & 31)));
            // pozostale znaki interpunkcyjne pomijamy
        }
        return sb.toString();
    }

    private static char fold(char c) {
        if (c >= 'A' && c <= 'Z') return (char) (c + 32);
        switch (c) {
            case '\u0104': return '\u0105';
            case '\u0106': return '\u0107';
            case '\u0118': return '\u0119';
            case '\u0141': return '\u0142';
            case '\u0143': return '\u0144';
            case '\u00D3': return '\u00F3';
            case '\u015A': return '\u015B';
            case '\u0179': return '\u017A';
            case '\u017B': return '\u017C';
            case '\u00E1': case '\u00E0': case '\u00E2': case '\u00E4': case '\u00E3': return 'a';
            case '\u00E9': case '\u00E8': case '\u00EA': case '\u00EB': return 'e';
            case '\u00ED': case '\u00EC': case '\u00EE': case '\u00EF': return 'i';
            case '\u00F2': case '\u00F4': case '\u00F6': case '\u00F5': return 'o';
            case '\u00FA': case '\u00F9': case '\u00FB': case '\u00FC': return 'u';
            case '\u00E7': return 'c';
            case '\u00F1': return 'n';
            case '\u00FD': return 'y';
            case '\u0161': return 's';
            case '\u017E': return 'z';
            case '\u010D': return 'c';
        }
        return c;
    }

    /** Pierwsza "litera" do szybkiego skakania (klawisze 2-9). */
    static char initial(String s) {
        if (s == null || s.length() == 0) return ' ';
        String l = s.toLowerCase();
        if (l.startsWith("the ") && l.length() > 4) l = l.substring(4);
        for (int i = 0; i < l.length(); i++) {
            char c = fold(l.charAt(i));
            if (c > ' ') return c;
        }
        return ' ';
    }

    private static final String[] KEYS = {
        "", "", "a\u0105bc\u0107", "de\u0119f", "ghi", "jkl\u0142", "mn\u0144o\u00F3", "pqrs\u015B", "tuv", "wxyz\u017A\u017C"
    };

    static boolean onKey(char c, int digit) {
        if (digit < 2 || digit > 9) return false;
        return KEYS[digit].indexOf(c) >= 0;
    }

    /** Sortuje obiekty wg kluczy (stabilny merge sort). */
    static void sort(Object[] items, String[] keys) {
        int n = items.length;
        if (n < 2) return;
        Object[] ti = new Object[n];
        String[] tk = new String[n];
        msort(items, keys, ti, tk, 0, n);
    }

    private static void msort(Object[] a, String[] k, Object[] ta, String[] tk, int lo, int hi) {
        if (hi - lo < 2) return;
        if (hi - lo <= 8) {
            for (int i = lo + 1; i < hi; i++) {
                Object o = a[i];
                String s = k[i];
                int j = i - 1;
                while (j >= lo && k[j].compareTo(s) > 0) {
                    a[j + 1] = a[j];
                    k[j + 1] = k[j];
                    j--;
                }
                a[j + 1] = o;
                k[j + 1] = s;
            }
            return;
        }
        int mid = (lo + hi) >> 1;
        msort(a, k, ta, tk, lo, mid);
        msort(a, k, ta, tk, mid, hi);
        if (k[mid - 1].compareTo(k[mid]) <= 0) return;
        int i = lo, j = mid, o = lo;
        while (i < mid && j < hi) {
            if (k[i].compareTo(k[j]) <= 0) { ta[o] = a[i]; tk[o++] = k[i++]; }
            else { ta[o] = a[j]; tk[o++] = k[j++]; }
        }
        while (i < mid) { ta[o] = a[i]; tk[o++] = k[i++]; }
        while (j < hi) { ta[o] = a[j]; tk[o++] = k[j++]; }
        System.arraycopy(ta, lo, a, lo, hi - lo);
        System.arraycopy(tk, lo, k, lo, hi - lo);
    }

    /** Zera z przodu: 7 -> "07". */
    static String two(int v) {
        return v < 10 ? "0" + v : Integer.toString(v);
    }
}
