import javax.microedition.lcdui.Graphics;

/** Ikony rysowane prymitywami - zero plikow graficznych, skaluja sie do kazdego rozmiaru. */
final class Icons {
    static final int PLAY = 0, PAUSE = 1, NEXT = 2, PREV = 3, SHUFFLE = 4, REPEAT = 5, REPEAT1 = 6,
                     NOTE = 7, ALBUM = 8, ARTIST = 9, LIST = 10, STATS = 11, GEAR = 12, QUEUE = 13,
                     FOLDER = 14, SCAN = 15, NOW = 16, CHECK = 17, BACK = 18, INFO = 19, DICE = 20;

    static void draw(Graphics g, int id, int x, int y, int s, int c) {
        g.setColor(c);
        int h = s / 2;
        switch (id) {
            case PLAY:
                g.fillTriangle(x + s / 6, y, x + s / 6, y + s, x + s, y + h);
                break;
            case PAUSE: {
                int w = Math.max(2, s / 3);
                g.fillRect(x + s / 8, y, w, s);
                g.fillRect(x + s - s / 8 - w, y, w, s);
                break;
            }
            case NEXT: {
                int bw = Math.max(2, s / 6);
                g.fillTriangle(x, y, x, y + s, x + h, y + h);
                g.fillTriangle(x + h - 1, y, x + h - 1, y + s, x + s - bw, y + h);
                g.fillRect(x + s - bw, y, bw, s);
                break;
            }
            case PREV: {
                int bw = Math.max(2, s / 6);
                g.fillRect(x, y, bw, s);
                g.fillTriangle(x + h + 1, y, x + h + 1, y + s, x + bw, y + h);
                g.fillTriangle(x + s, y, x + s, y + s, x + h, y + h);
                break;
            }
            case SHUFFLE: {
                int t = Math.max(1, s / 8);
                thick(g, x, y + s / 4, x + s - s / 4, y + s - s / 4, t);
                thick(g, x, y + s - s / 4, x + s - s / 4, y + s / 4, t);
                g.fillTriangle(x + s - s / 4 - 1, y, x + s - s / 4 - 1, y + h, x + s, y + s / 4);
                g.fillTriangle(x + s - s / 4 - 1, y + h, x + s - s / 4 - 1, y + s, x + s, y + s - s / 4);
                break;
            }
            case REPEAT:
            case REPEAT1: {
                int t = Math.max(1, s / 7);
                g.fillRect(x, y + s / 4, s - s / 4, t);
                g.fillRect(x + s / 4, y + s - s / 4 - t, s - s / 4, t);
                g.fillRect(x, y + s / 4, t, s / 3);
                g.fillRect(x + s - t, y + s - s / 4 - s / 3, t, s / 3);
                g.fillTriangle(x + s - s / 4, y, x + s - s / 4, y + h, x + s, y + s / 4 + t / 2);
                g.fillTriangle(x + s / 4, y + h, x + s / 4, y + s, x, y + s - s / 4 - t / 2);
                if (id == REPEAT1) {
                    g.fillRect(x + h - t / 2, y + s / 4 + t + 1, Math.max(1, t), s / 2 - t - 2);
                }
                break;
            }
            case NOTE: {
                int hw = s / 2, hh = s * 2 / 5;
                g.fillArc(x, y + s - hh, hw, hh, 0, 360);
                int st = Math.max(1, s / 8);
                g.fillRect(x + hw - st, y, st, s - hh / 2);
                g.fillRect(x + hw - st, y, s / 3 + st, Math.max(2, s / 6));
                break;
            }
            case ALBUM: {
                g.drawRect(x, y, s - 1, s - 1);
                g.drawRect(x + 1, y + 1, s - 3, s - 3);
                g.fillArc(x + s / 5, y + s / 5, s - 2 * (s / 5), s - 2 * (s / 5), 0, 360);
                g.setColor(0x000000);
                g.fillArc(x + h - 1, y + h - 1, 3, 3, 0, 360);
                break;
            }
            case ARTIST: {
                int hd = s * 9 / 20;
                g.fillArc(x + (s - hd) / 2, y, hd, hd, 0, 360);
                g.fillArc(x + s / 10, y + hd + 1, s - s / 5, s, 0, 180);
                break;
            }
            case LIST:
            case QUEUE: {
                int t = Math.max(1, s / 6);
                for (int i = 0; i < 3; i++) {
                    int yy = y + s / 8 + i * (s * 3 / 8);
                    g.fillRect(x, yy, t + 1, t + 1);
                    g.fillRect(x + t * 2 + 1, yy, s - t * 2 - 1, t + 1);
                }
                if (id == QUEUE) g.fillTriangle(x + s - s / 3, y + s - s / 3, x + s - s / 3, y + s, x + s, y + s - s / 6);
                break;
            }
            case STATS: {
                int w = Math.max(2, s / 5);
                g.fillRect(x, y + s * 3 / 5, w, s * 2 / 5);
                g.fillRect(x + w + w / 2 + 1, y + s / 5, w, s * 4 / 5);
                g.fillRect(x + 2 * (w + w / 2 + 1), y + s * 2 / 5, w, s * 3 / 5);
                break;
            }
            case GEAR: {
                int t = Math.max(2, s / 5);
                g.fillRect(x + h - t / 2, y, t, s);
                g.fillRect(x, y + h - t / 2, s, t);
                g.fillTriangle(x + 1, y + 1, x + t + 1, y + 1, x + 1, y + t + 1);
                g.fillTriangle(x + s - 2, y + 1, x + s - t - 2, y + 1, x + s - 2, y + t + 1);
                g.fillTriangle(x + 1, y + s - 2, x + t + 1, y + s - 2, x + 1, y + s - t - 2);
                g.fillTriangle(x + s - 2, y + s - 2, x + s - t - 2, y + s - 2, x + s - 2, y + s - t - 2);
                g.fillArc(x + s / 6, y + s / 6, s - s / 3, s - s / 3, 0, 360);
                g.setColor(Img.mix(c, 0x000000, 160));
                g.fillArc(x + s * 3 / 8, y + s * 3 / 8, s - s * 3 / 4, s - s * 3 / 4, 0, 360);
                break;
            }
            case FOLDER: {
                g.fillRect(x, y + s / 5, s * 2 / 5, s / 5);
                g.fillRect(x, y + s / 3, s, s - s / 3 - s / 8);
                break;
            }
            case SCAN: {
                g.drawArc(x, y, s - 1, s - 1, 30, 300);
                g.drawArc(x + 1, y + 1, s - 3, s - 3, 30, 300);
                g.fillTriangle(x + s - 1, y + s / 6, x + s - s / 3, y + s / 6, x + s - 1, y + h);
                break;
            }
            case NOW: {
                int w = Math.max(2, s / 5);
                g.fillRect(x, y + s / 3, w, s - s / 3);
                g.fillRect(x + w + 2, y, w, s);
                g.fillRect(x + 2 * (w + 2), y + h, w, s - h);
                g.fillRect(x + 3 * (w + 2), y + s / 4, w, s - s / 4);
                break;
            }
            case CHECK:
                thick(g, x, y + h, x + s / 3, y + s - 1, Math.max(1, s / 6));
                thick(g, x + s / 3, y + s - 1, x + s - 1, y + 1, Math.max(1, s / 6));
                break;
            case BACK:
                g.fillTriangle(x, y + h, x + h, y, x + h, y + s);
                g.fillRect(x + h, y + s / 3, h, s / 3);
                break;
            case INFO:
                g.drawArc(x, y, s - 1, s - 1, 0, 360);
                g.fillRect(x + h - 1, y + s * 2 / 5, 2, s / 2 - 1);
                g.fillRect(x + h - 1, y + s / 5, 2, 2);
                break;
            case DICE: {
                g.drawRoundRect(x, y, s - 1, s - 1, s / 4, s / 4);
                int d = Math.max(2, s / 6);
                g.fillRect(x + s / 4 - d / 2, y + s / 4 - d / 2, d, d);
                g.fillRect(x + h - d / 2, y + h - d / 2, d, d);
                g.fillRect(x + s - s / 4 - d / 2, y + s - s / 4 - d / 2, d, d);
                break;
            }
        }
    }

    private static void thick(Graphics g, int x1, int y1, int x2, int y2, int t) {
        for (int i = 0; i < t; i++) {
            g.drawLine(x1, y1 + i, x2, y2 + i);
        }
    }
}
