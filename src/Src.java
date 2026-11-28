import java.io.IOException;
import java.io.InputStream;

/**
 * Buforowany czytnik strumienia z obsluga "unsynchronisation" z ID3
 * i limitami (logicznym i surowym). Sledzi pozycje logiczna i surowa.
 */
final class Src {
    private InputStream in;
    private final byte[] buf;
    private int bp, bl;
    long pos;      // bajty zwrocone (po usunieciu unsync)
    long raw;      // bajty pobrane ze strumienia
    boolean unsync;
    private int prev = -1;
    long lend = Long.MAX_VALUE;  // logiczny koniec
    long rend = Long.MAX_VALUE;  // surowy koniec

    Src(InputStream in) {
        this(in, 4096);
    }

    Src(InputStream in, int bufSize) {
        this.in = in;
        buf = new byte[bufSize];
    }

    private int rawByte() throws IOException {
        if (raw >= rend) return -1;
        if (bp >= bl) {
            bl = in.read(buf, 0, buf.length);
            bp = 0;
            if (bl <= 0) { bl = 0; return -1; }
        }
        raw++;
        return buf[bp++] & 0xFF;
    }

    int read() throws IOException {
        if (pos >= lend) return -1;
        int b = rawByte();
        if (unsync && prev == 0xFF && b == 0x00) {
            b = rawByte();
        }
        if (b < 0) return -1;
        prev = b;
        pos++;
        return b;
    }

    void readFully(byte[] d, int off, int len) throws IOException {
        if (!unsync) {
            // szybka sciezka
            while (len > 0) {
                if (pos >= lend || raw >= rend) throw new IOException("EOF");
                if (bp >= bl) {
                    bl = in.read(buf, 0, buf.length);
                    bp = 0;
                    if (bl <= 0) { bl = 0; throw new IOException("EOF"); }
                }
                int n = bl - bp;
                if (n > len) n = len;
                long lim = lend - pos;
                if (n > lim) n = (int) lim;
                lim = rend - raw;
                if (n > lim) n = (int) lim;
                System.arraycopy(buf, bp, d, off, n);
                bp += n; off += n; len -= n;
                pos += n; raw += n;
                prev = d[off - 1] & 0xFF;
            }
            return;
        }
        for (int i = 0; i < len; i++) {
            int b = read();
            if (b < 0) throw new IOException("EOF");
            d[off + i] = (byte) b;
        }
    }

    /** Czyta do len bajtow (bez unsync), zwraca liczbe albo -1 na koncu pliku. */
    int readSome(byte[] d, int off, int len) throws IOException {
        if (unsync) {
            int n = 0;
            while (n < len) {
                int b = read();
                if (b < 0) break;
                d[off + n++] = (byte) b;
            }
            return n == 0 ? -1 : n;
        }
        if (bp >= bl) {
            bl = in.read(buf, 0, buf.length);
            bp = 0;
            if (bl <= 0) { bl = 0; return -1; }
        }
        int n = bl - bp;
        if (n > len) n = len;
        System.arraycopy(buf, bp, d, off, n);
        bp += n; pos += n; raw += n;
        return n;
    }

    /** Pomija n bajtow logicznych. Bez unsync korzysta z InputStream.skip (szybko). */
    void skip(long n) throws IOException {
        if (n <= 0) return;
        if (unsync) {
            while (n-- > 0) if (read() < 0) return;
            return;
        }
        int inBuf = bl - bp;
        if (n <= inBuf) {
            bp += (int) n; pos += n; raw += n;
            return;
        }
        bp = bl; pos += inBuf; raw += inBuf; n -= inBuf;
        while (n > 0) {
            long s = in.skip(n);
            if (s <= 0) {
                // niektore implementacje nie wspieraja skip - czytamy
                int r = in.read(buf, 0, (int) Math.min(buf.length, n));
                if (r <= 0) return;
                s = r;
            }
            n -= s; pos += s; raw += s;
        }
        prev = -1;
    }

    int u8() throws IOException {
        int b = read();
        if (b < 0) throw new IOException("EOF");
        return b;
    }

    int u16() throws IOException {
        return (u8() << 8) | u8();
    }

    int u24() throws IOException {
        return (u8() << 16) | (u8() << 8) | u8();
    }

    int u32() throws IOException {
        return (u8() << 24) | (u8() << 16) | (u8() << 8) | u8();
    }

    void close() {
        try { if (in != null) in.close(); } catch (Throwable t) { }
        in = null;
    }
}
