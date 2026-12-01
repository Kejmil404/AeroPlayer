import java.io.IOException;
import java.io.InputStream;
import java.util.Hashtable;
import java.util.Vector;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Okladki: dekodowanie w tle, cache w pamieci (LRU z budzetem pikseli)
 * i na karcie (RGB565, gotowe rozmiary -> wczytanie trwa milisekundy).
 */
final class Covers implements Runnable {
    static final int MAIN = 0, SIDE = 1, GRID = 2, LIST = 3, MAIN_R = 4, SIDE_R = 5;
    static final int[] SZ = new int[4];
    /** Wstrzymanie ladowania na czas animacji (dekodowanie nie zabiera procesora klatkom). */
    static volatile boolean hold;

    private static final Hashtable mem = new Hashtable();      // Integer -> Image
    private static final Hashtable px = new Hashtable();       // Integer -> Integer(piksele)
    private static final Vector lru = new Vector();
    private static int memPx;
    static int budget = 150000;

    private static final Hashtable none = new Hashtable();     // albumy bez (dzialajacej) okladki
    private static final Vector queue = new Vector();
    private static final Hashtable queued = new Hashtable();
    private static Thread thread;
    private static int libVer = -1;

    private static Image[] ph = new Image[6];                  // zastepcze okladki
    private static Image blurImg;
    private static int blurId = -1, blurWant = -1, blurTheme;
    static volatile boolean diskOk = true;

    static void start() {
        if (thread != null) return;
        thread = new Thread(new Covers());
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    static String dir() {
        if (Settings.cacheRoot.length() == 0) {
            java.util.Vector r = Files.roots();
            String best = r.size() > 0 ? (String) r.elementAt(0) : "c:/";
            for (int i = 0; i < r.size(); i++) {
                String s = ((String) r.elementAt(i)).toLowerCase();
                if (s.startsWith("e:") || s.indexOf("card") >= 0) best = (String) r.elementAt(i);
            }
            Settings.cacheRoot = best + "AeroPlayer/cache/";
        }
        return Settings.cacheRoot;
    }

    // ------------------------------------------------------------ dostep z UI
    static Image get(Album a, int kind) {
        if (a == null) return placeholder(kind);
        checkLib();
        Integer k = new Integer(a.id * 8 + kind);
        Image im = (Image) mem.get(k);
        if (im != null) {
            touch(k);
            return im;
        }
        if (none.containsKey(new Integer(a.id)) || !a.hasArt()) return placeholder(kind);
        request(k);
        return kind >= MAIN_R ? null : placeholder(kind);
    }

    /** Obrazek tylko jesli juz jest w pamieci (null = jeszcze nie; zamawia ladowanie). */
    static Image peek(Album a, int kind) {
        if (a == null || !a.hasArt() || none.containsKey(new Integer(a.id))) return placeholder(kind);
        checkLib();
        Integer k = new Integer(a.id * 8 + kind);
        Image im = (Image) mem.get(k);
        if (im != null) { touch(k); return im; }
        request(k);
        return null;
    }

    /** Czeka, dopoki trwa animacja (wolane w petlach dekodowania). */
    static void pause() {
        while (hold) {
            try { Thread.sleep(30); } catch (InterruptedException e) { return; }
        }
    }

    /** Czy obrazek jest juz w pamieci (do decyzji o animacji). */
    static boolean ready(Album a, int kind) {
        if (a == null) return true;
        if (!a.hasArt() || none.containsKey(new Integer(a.id))) return true;
        return mem.containsKey(new Integer(a.id * 8 + kind));
    }

    static Image blur(Album a) {
        if (a == null) return null;
        if (blurId == a.id && blurImg != null && blurTheme == Theme.serial) return blurImg;
        if (!a.hasArt() || none.containsKey(new Integer(a.id))) return null;
        blurWant = a.id;
        wakeLoader();
        // do czasu przygotowania nowego tla zostaw poprzednie (bez mrugniecia)
        return blurTheme == Theme.serial ? blurImg : null;
    }

    static Image placeholder(int kind) {
        if (ph[kind] == null) buildPlaceholders();
        return ph[kind];
    }

    private static void touch(Integer k) {
        synchronized (lru) {
            int i = lru.indexOf(k);
            if (i >= 0 && i < lru.size() - 1) {
                lru.removeElementAt(i);
                lru.addElement(k);
            }
        }
    }

    private static void request(Integer k) {
        synchronized (queue) {
            if (queued.containsKey(k)) {
                // przesun na koniec (najwyzszy priorytet - LIFO)
                queue.removeElement(k);
                queue.addElement(k);
                return;
            }
            queue.addElement(k);
            queued.put(k, k);
            while (queue.size() > 40) {
                Object o = queue.elementAt(0);
                queue.removeElementAt(0);
                queued.remove(o);
            }
            queue.notify();
        }
    }

    private static void wakeLoader() {
        synchronized (queue) { queue.notify(); }
    }

    private static void checkLib() {
        if (libVer != Library.version) libraryChanged();
    }

    /** Po przebudowie biblioteki identyfikatory albumow sie zmieniaja. */
    static synchronized void libraryChanged() {
        libVer = Library.version;
        synchronized (lru) {
            mem.clear();
            px.clear();
            lru.removeAllElements();
            memPx = 0;
        }
        synchronized (queue) {
            queue.removeAllElements();
            queued.clear();
        }
        none.clear();
        blurImg = null;
        blurId = -1;
    }

    /** Po zmianie motywu: zastepcze okladki i przyciemnienie bocznych zaleza od kolorow. */
    static void themeChanged() {
        ph = new Image[6];
        synchronized (lru) {
            for (int i = lru.size() - 1; i >= 0; i--) {
                Integer k = (Integer) lru.elementAt(i);
                int kind = k.intValue() & 7;
                if (kind == SIDE || kind == SIDE_R || kind == MAIN || kind == MAIN_R) remove(i);
            }
        }
        blurImg = null;
        blurId = -1;
    }

    private static void remove(int i) {
        Integer k = (Integer) lru.elementAt(i);
        lru.removeElementAt(i);
        mem.remove(k);
        Integer p = (Integer) px.remove(k);
        if (p != null) memPx -= p.intValue();
    }

    private static void put(int key, Image im) {
        if (im == null) return;
        Integer k = new Integer(key);
        int p = im.getWidth() * im.getHeight();
        synchronized (lru) {
            if (mem.containsKey(k)) return;
            while (memPx + p > budget && lru.size() > 0) remove(0);
            mem.put(k, im);
            px.put(k, new Integer(p));
            lru.addElement(k);
            memPx += p;
        }
        UI.wake();
    }

    // ------------------------------------------------------------ watek ladujacy
    public void run() {
        while (true) {
            Integer k = null;
            int bw = -1;
            synchronized (queue) {
                if (queue.size() == 0 && blurWant < 0) {
                    try { queue.wait(); } catch (InterruptedException e) { }
                }
            }
            pause();
            synchronized (queue) {
                if (blurWant >= 0) {
                    bw = blurWant;
                    blurWant = -1;
                } else if (queue.size() > 0) {
                    k = (Integer) queue.elementAt(queue.size() - 1);
                    queue.removeElementAt(queue.size() - 1);
                    queued.remove(k);
                }
            }
            try {
                if (bw >= 0) makeBlur(bw);
                else if (k != null) load(k.intValue());
            } catch (OutOfMemoryError e) {
                synchronized (lru) { while (lru.size() > 0) remove(0); }
                blurImg = null;
                System.gc();
            } catch (Throwable t) {
            }
        }
    }

    private static Album album(int id) {
        return Library.artById(id);
    }

    private static void load(int key) {
        if (mem.containsKey(new Integer(key))) return;
        int id = key >> 3, kind = key & 7;
        Album a = album(id);
        if (a == null) return;
        int[] d = new int[2];
        int[] p;
        if (kind == GRID || kind == LIST) {
            p = pixels(a, false, d);
            if (p == null) { none.put(new Integer(id), Boolean.TRUE); UI.wake(); return; }
            int s = SZ[kind];
            p = Img.scale(p, d[0], d[1], s, s);
            Img.glassFrame(p, s, s, kind == GRID ? Settings.gloss : 0);
            put(key, Image.createRGBImage(p, s, s, false));
        } else {
            p = pixels(a, true, d);
            if (p == null) { none.put(new Integer(id), Boolean.TRUE); UI.wake(); return; }
            // duza i boczna wersja naraz - jeden odczyt z karty, karuzela ma od razu obie
            for (int v = 0; v < 2; v++) {
                boolean side = v == 1;
                if (mem.containsKey(new Integer(id * 8 + (side ? SIDE : MAIN)))) continue;
                int s = side ? SZ[SIDE] : SZ[MAIN];
                int[] q = Img.scale(p, d[0], d[1], s, s);
                if (q == p) { q = new int[p.length]; System.arraycopy(p, 0, q, 0, p.length); }
                if (side) Img.tone(q, Settings.light ? 200 : 150, Settings.light ? 40 : 0);
                Img.glassFrame(q, s, s, Settings.gloss);
                Image im = Image.createRGBImage(q, s, s, false);
                Image re = Img.reflection(q, s, s, s / 5, Settings.light ? 0x70 : 0x60);
                put(id * 8 + (side ? SIDE : MAIN), im);
                put(id * 8 + (side ? SIDE_R : MAIN_R), re);
                pause();
            }
        }
    }

    private static void makeBlur(int id) {
        Album a = album(id);
        if (a == null) return;
        if (blurId == id && blurImg != null && blurTheme == Theme.serial) return;
        int[] d = new int[2];
        int[] p = pixels(a, false, d);
        if (p == null) return;
        blurImg = null;
        Image im = Img.blurBackground(p, d[0], d[1], Theme.W, Theme.H, Settings.light, Theme.cAccent);
        blurImg = im;
        blurId = id;
        blurTheme = Theme.serial;
        UI.wake();
    }

    /** Piksele okladki: duza (L) albo mala (S). Z cache na karcie lub dekodowane. */
    private static int[] pixels(Album a, boolean large, int[] d) {
        int size = large ? SZ[MAIN] : SZ[GRID];
        String f = dir() + hex(a.cacheKey) + "_" + size + ".c";
        if (diskOk && Settings.coverCache) {
            byte[] b = Files.read(f, 4 + size * size * 2 + 16);
            if (b != null) {
                int[] p = Img.from565(b, d);
                if (p != null) return p;
            }
        }
        if (!generate(a)) return null;
        if (diskOk && Settings.coverCache) {
            byte[] b = Files.read(f, 4 + size * size * 2 + 16);
            if (b != null) {
                int[] p = Img.from565(b, d);
                if (p != null) return p;
            }
        }
        // cache na karcie nie dziala - dekodujemy za kazdym razem
        int[] p = decode(a, size, d);
        if (p == null) return null;
        int[] s = Img.scale(p, d[0], d[1], size, size);
        d[0] = d[1] = size;
        return s;
    }

    private static Object genLock = new Object();

    /** Dekoduje okladke i zapisuje oba rozmiary na karte. */
    static boolean generate(Album a) {
        synchronized (genLock) {
            if (SZ[MAIN] <= 0) return false;
            int[] d = new int[2];
            int[] p = decode(a, SZ[MAIN], d);
            if (p == null) return false;
            if (!diskOk || !Settings.coverCache) return true;
            int L = SZ[MAIN], S = SZ[GRID];
            int[] pl = Img.scale(p, d[0], d[1], L, L);
            p = null;
            int[] ps = Img.scale(pl, L, L, S, S);
            String base = dir() + hex(a.cacheKey) + "_";
            boolean ok = Files.write(base + L + ".c", Img.to565(pl, L, L));
            if (!ok) {
                Files.mkdirs(dir());
                ok = Files.write(base + L + ".c", Img.to565(pl, L, L));
            }
            if (!ok) {
                diskOk = false;
                return true;
            }
            Files.write(base + S + ".c", Img.to565(ps, S, S));
            return true;
        }
    }

    /** Dla skanera: przygotuj cache, jesli go nie ma. */
    static void prepare(Album a) {
        if (!a.hasArt() || !diskOk || !Settings.coverCache) return;
        String f = dir() + hex(a.cacheKey) + "_" + SZ[GRID] + ".c";
        javax.microedition.io.file.FileConnection fc = null;
        try {
            fc = Files.open(f, javax.microedition.io.Connector.READ);
            if (fc.exists()) return;
        } catch (Throwable t) {
        } finally {
            Files.close(fc);
        }
        try {
            if (!generate(a)) none.put(new Integer(a.id), Boolean.TRUE);
        } catch (OutOfMemoryError e) {
            System.gc();
        } catch (Throwable t) { }
    }

    static void clearDisk() {
        Files.deleteFiles(dir());
        libraryChanged();
    }

    private static String hex(int v) {
        String h = Integer.toHexString(v);
        while (h.length() < 8) h = "0" + h;
        return h;
    }

    // ------------------------------------------------------------ dekodowanie zrodla
    /** Zwraca kwadratowe piksele okladki >= ~0.8*target lub null. */
    static int[] decode(Album a, int target, int[] d) {
        int[] p = null;
        if (a.artTrack != null) p = decodeTrack(a.artTrack, target, d);
        if (p == null && a.artFile != null) p = decodeFile(a.artFile, target, d);
        if (p == null) return null;
        return Img.square(p, d);
    }

    private static int[] decodeTrack(Track t, int target, int[] d) {
        Src s = null;
        try {
            s = openArt(t);
            if (s == null) return null;
            int b0 = s.read(), b1 = s.read();
            if (b0 == 0x89 && b1 == 'P') {
                // PNG - wlasny dekoder strumieniowy (duze PNG nie mieszcza sie w pamieci telefonu)
                Png png = new Png();
                int[] p = null;
                try { p = png.decode(s, target, true); } catch (IOException e) { p = null; }
                if (p != null) {
                    d[0] = png.width;
                    d[1] = png.height;
                    return p;
                }
            }
            if (b0 == 0xFF && b1 == 0xD8) {
                Jpeg j = new Jpeg();
                int[] p = null;
                try {
                    p = j.decode(s, target, true);
                } catch (IOException e) {
                    p = null;
                }
                if (p != null) {
                    d[0] = j.width;
                    d[1] = j.height;
                    return p;
                }
            }
            // PNG / nieobslugiwany JPEG - sprobuj dekodera telefonu
            s.close();
            s = openArt(t);
            if (s == null) return null;
            return nativeDecode(s, target, d);
        } catch (OutOfMemoryError e) {
            System.gc();
            return null;
        } catch (Throwable e) {
            return null;
        } finally {
            if (s != null) s.close();
        }
    }

    /** Otwiera strumien ustawiony na poczatku danych obrazka w tagu. */
    private static Src openArt(Track t) throws IOException {
        InputStream in = Files.in(t.path());
        Src s = new Src(in, 4096);
        int f = t.artFlags;
        if ((f & MetaReader.AF_MP4) != 0) {
            s.skip(t.artOff);
            s.lend = s.pos + t.artLen;
            return s;
        }
        if ((f & MetaReader.AF_UNSYNC_TAG) != 0) {
            s.skip(10);
            s.unsync = true;
            s.skip(t.artOff - 10);
            s.lend = s.pos + t.artLen;
        } else {
            s.skip(t.artOff);
            if ((f & MetaReader.AF_UNSYNC_FRAME) != 0) {
                s.rend = s.raw + t.artLen;
                if ((f & MetaReader.AF_DLI) != 0) s.skip(4);
                s.unsync = true;
            } else {
                s.lend = s.pos + t.artLen;
                if ((f & MetaReader.AF_DLI) != 0) s.skip(4);
            }
        }
        // naglowek APIC / PIC
        int enc = s.u8();
        if ((f & MetaReader.AF_V22) != 0) {
            s.u8(); s.u8(); s.u8();
        } else {
            int c, guard = 0;
            while ((c = s.u8()) != 0 && guard++ < 64) { }
        }
        s.u8(); // typ obrazka
        if (enc == 1 || enc == 2) {
            int guard = 0;
            while (guard++ < 256) {
                int x = s.u8(), y = s.u8();
                if (x == 0 && y == 0) break;
            }
        } else {
            int c, guard = 0;
            while ((c = s.u8()) != 0 && guard++ < 256) { }
        }
        return s;
    }

    private static int[] decodeFile(String path, int target, int[] d) {
        Src s = null;
        try {
            s = new Src(Files.in(path), 4096);
            int b0 = s.read(), b1 = s.read();
            if (b0 == 0x89 && b1 == 'P') {
                // PNG - wlasny dekoder strumieniowy (duze PNG nie mieszcza sie w pamieci telefonu)
                Png png = new Png();
                int[] p = null;
                try { p = png.decode(s, target, true); } catch (IOException e) { p = null; }
                if (p != null) {
                    d[0] = png.width;
                    d[1] = png.height;
                    return p;
                }
            }
            if (b0 == 0xFF && b1 == 0xD8) {
                Jpeg j = new Jpeg();
                int[] p = null;
                try { p = j.decode(s, target, true); } catch (IOException e) { p = null; }
                if (p != null) {
                    d[0] = j.width;
                    d[1] = j.height;
                    return p;
                }
            }
            s.close();
            s = new Src(Files.in(path), 4096);
            return nativeDecode(s, target, d);
        } catch (OutOfMemoryError e) {
            System.gc();
            return null;
        } catch (Throwable e) {
            return null;
        } finally {
            if (s != null) s.close();
        }
    }

    private static int[] nativeDecode(Src s, int target, int[] d) throws IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[2048];
        int total = 0;
        while (true) {
            int n = 0;
            int c;
            while (n < buf.length && (c = s.read()) >= 0) buf[n++] = (byte) c;
            if (n == 0) break;
            bo.write(buf, 0, n);
            total += n;
            if (total > 400 * 1024) return null;
            if (n < buf.length) break;
        }
        byte[] b = bo.toByteArray();
        bo = null;
        Image im = Image.createImage(b, 0, b.length);
        b = null;
        return Img.fromImage(im, target, d);
    }

    // ------------------------------------------------------------ zastepcze okladki
    private static void buildPlaceholders() {
        Image[] n = new Image[6];
        for (int k = 0; k < 4; k++) {
            int s = SZ[k];
            if (s <= 0) s = 32;
            Image im = Image.createImage(s, s);
            Graphics g = im.getGraphics();
            int c1 = Theme.cAccent, c2 = Theme.cAccentLo;
            for (int y = 0; y < s; y++) {
                g.setColor(Img.mix(Img.mix(c1, 0xFFFFFF, 40), Img.mix(c2, 0x000000, 80), y * 256 / s));
                g.drawLine(0, y, s - 1, y);
            }
            // nuta
            g.setColor(0xFFFFFF);
            int u = Math.max(2, s / 8);
            int stem = Math.max(1, u / 3);
            int hw = u * 2, hh = u * 3 / 2;
            int hx = s / 2 - u, hy = s * 58 / 100;
            g.fillArc(hx, hy, hw, hh, 0, 360);
            int sx = hx + hw - stem, top = s * 24 / 100;
            g.fillRect(sx, top, stem, hy + hh / 2 - top);
            g.fillRect(sx, top, u + u / 2, Math.max(1, u / 2));
            int[] p = new int[s * s];
            im.getRGB(p, 0, s, 0, 0, s, s);
            if (k == SIDE) Img.tone(p, Settings.light ? 200 : 150, Settings.light ? 40 : 0);
            Img.glassFrame(p, s, s, Settings.gloss);
            n[k] = Image.createRGBImage(p, s, s, false);
            if (k == MAIN) n[MAIN_R] = Img.reflection(p, s, s, s / 5, 0x60);
            if (k == SIDE) n[SIDE_R] = Img.reflection(p, s, s, s / 5, 0x60);
        }
        ph = n;
    }
}
