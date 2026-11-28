import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/** "Twoje podsumowanie" w stylu Spotify Wrapped - strony z okladkami i wykresami. */
final class WrappedScreen extends Screen {
    private static final int PAGES = 8;
    private int page, px = 0;
    private boolean year = true;
    private Stats.Summary s;
    private int yearNo;

    WrappedScreen() {
        yearNo = Stats.currentYear();
        compute();
    }

    private void compute() {
        s = Stats.summary(year, 5);
    }

    void paint(Graphics g) {
        bg(g);
        int W = Theme.W;
        int target = page * W;
        px = ease(px, target);
        int first = px / W;
        for (int p = first; p <= first + 1 && p < PAGES; p++) {
            int x = p * W - px;
            if (x >= W || x <= -W) continue;
            g.setClip(0, Theme.HDR, W, Theme.H - Theme.HDR - Theme.FTR);
            g.translate(x, 0);
            if (s.totalMs <= 0) empty(g);
            else drawPage(g, p);
            g.translate(-x, 0);
        }
        g.setClip(0, 0, W, Theme.H);
        // kropki stron
        int dy = Theme.H - Theme.FTR - 8;
        int dw = PAGES * 10;
        for (int i = 0; i < PAGES; i++) {
            int x = (W - dw) / 2 + i * 10 + 2;
            g.setColor(i == page ? Theme.cHi : (Settings.light ? 0xA0B0C0 : 0x506070));
            g.fillArc(x, dy, i == page ? 7 : 5, i == page ? 7 : 5, 0, 360);
        }
        Theme.header(g, year ? "Podsumowanie " + yearNo : "Podsumowanie: ca\u0142y czas", (page + 1) + "/" + PAGES);
        Theme.footer(g, year ? "Ca\u0142y czas" : "Ten rok", "Wstecz", false);
    }

    boolean animating() {
        return Settings.anim && px != page * Theme.W;
    }

    boolean key(int k, int ga, boolean rep) {
        if (k == LSK) {
            if (!rep) {
                year = !year;
                compute();
                ui.toast(year ? "Statystyki z roku " + yearNo : "Statystyki od pocz\u0105tku");
            }
            return true;
        }
        if (isBack(k)) {
            if (!rep) ui.pop();
            return true;
        }
        if (ga == Canvas.RIGHT || ga == Canvas.DOWN) {
            if (page < PAGES - 1) page++;
            return true;
        }
        if (ga == Canvas.LEFT || ga == Canvas.UP) {
            if (page > 0) page--;
            return true;
        }
        if ((ga == Canvas.FIRE || k == Canvas.KEY_NUM5) && !rep) {
            Stats.Summary big = Stats.summary(year, 25);
            if (big.topTracks.length > 0) {
                Engine.setQueue(big.topTracks, 0, false);
                ui.toast("Twoje top " + big.topTracks.length);
                ui.openNowPlaying();
            }
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------ strony
    private int top() { return Theme.HDR + 8; }

    private void caption(Graphics g, String s, int y) {
        g.setFont(Theme.fSB);
        g.setColor(Theme.cHi);
        g.drawString(s.toUpperCase(), Theme.W / 2, y, Graphics.TOP | Graphics.HCENTER);
    }

    private void big(Graphics g, String s, int y, int col) {
        g.setFont(Theme.fL);
        Theme.shadowText(g, Text.fit(Theme.fL, s, Theme.W - 16), Theme.W / 2, y, Graphics.TOP | Graphics.HCENTER, col);
    }

    private void small(Graphics g, String s, int y) {
        g.setFont(Theme.fS);
        g.setColor(Theme.cDim);
        g.drawString(Text.fit(Theme.fS, s, Theme.W - 16), Theme.W / 2, y, Graphics.TOP | Graphics.HCENTER);
    }

    private void empty(Graphics g) {
        int y = Theme.H / 2 - 30;
        big(g, "Jeszcze nic", y, Theme.cText);
        small(g, "Pos\u0142uchaj troch\u0119 muzyki,", y + Theme.fL.getHeight() + 6);
        small(g, "a tu pojawi si\u0119 podsumowanie.", y + Theme.fL.getHeight() + 8 + Theme.fS.getHeight());
    }

    private static String minutes(long ms) {
        return Text.num(ms / 60000);
    }

    private void drawPage(Graphics g, int p) {
        int W = Theme.W;
        int y = top();
        int txt = Theme.cText;
        switch (p) {
            case 0: {
                caption(g, year ? "Tw\u00F3j rok " + yearNo : "Od pocz\u0105tku", y);
                y += Theme.fSB.getHeight() + 8;
                int gs = Covers.SZ[Covers.GRID];
                int mw = gs * 2 + 4;
                int x0 = (W - mw) / 2;
                for (int i = 0; i < 4; i++) {
                    Album a = i < s.topAlbums.length ? s.topAlbums[i] : null;
                    int x = x0 + (i % 2) * (gs + 4), yy = y + (i / 2) * (gs + 4);
                    g.drawImage(Covers.get(a, Covers.GRID), x, yy, TL);
                }
                y += mw + 8;
                big(g, minutes(s.totalMs), y, txt);
                y += Theme.fL.getHeight();
                small(g, "minut s\u0142uchania", y);
                y += Theme.fS.getHeight() + 4;
                small(g, s.tracksPlayed + " utwor\u00F3w \u00B7 " + s.artistsPlayed + " wykonawc\u00F3w", y);
                break;
            }
            case 1: {
                caption(g, "Wykonawca numer 1", y);
                y += Theme.fSB.getHeight() + 6;
                if (s.topArtists.length == 0) break;
                Album a = s.topArtistAlbum;
                y = bigCover(g, a, y);
                big(g, s.topArtists[0].name, y, txt);
                y += Theme.fL.getHeight() + 2;
                small(g, minutes(s.topArtistMs[0]) + " min \u00B7 " + s.topArtistPlays[0] + " odtworze\u0144", y);
                break;
            }
            case 2: {
                caption(g, "Top wykonawcy", y);
                y += Theme.fSB.getHeight() + 6;
                long max = s.topArtistMs.length > 0 ? s.topArtistMs[0] : 1;
                for (int i = 0; i < s.topArtists.length; i++) {
                    Artist a = s.topArtists[i];
                    y = rankRow(g, i, a.cover(), a.name, minutes(s.topArtistMs[i]) + " min",
                                (int) (s.topArtistMs[i] * 1000 / Math.max(1, max)), y);
                }
                break;
            }
            case 3: {
                caption(g, "Utw\u00F3r numer 1", y);
                y += Theme.fSB.getHeight() + 6;
                if (s.topTracks.length == 0) break;
                Track t = s.topTracks[0];
                y = bigCover(g, t.pic(), y);
                big(g, t.title, y, txt);
                y += Theme.fL.getHeight() + 2;
                small(g, t.who() + " \u00B7 " + s.topTrackPlays[0] + "\u00D7", y);
                break;
            }
            case 4: {
                caption(g, "Top utwory", y);
                y += Theme.fSB.getHeight() + 6;
                int max = s.topTrackPlays.length > 0 ? s.topTrackPlays[0] : 1;
                for (int i = 0; i < s.topTracks.length; i++) {
                    Track t = s.topTracks[i];
                    y = rankRow(g, i, t.pic(), t.title, s.topTrackPlays[i] + "\u00D7",
                                s.topTrackPlays[i] * 1000 / Math.max(1, max), y);
                }
                small(g, "\u015Arodek: odtw\u00F3rz Twoje top 25", Theme.H - Theme.FTR - 14 - Theme.fS.getHeight());
                break;
            }
            case 5: {
                caption(g, "Top albumy", y);
                y += Theme.fSB.getHeight() + 6;
                int gs = Covers.SZ[Covers.GRID];
                int cw = (W - 24) / 2;
                for (int i = 0; i < 4 && i < s.topAlbums.length; i++) {
                    Album a = s.topAlbums[i];
                    int x = 8 + (i % 2) * (cw + 8);
                    int yy = y + (i / 2) * (gs + Theme.fS.getHeight() * 2 + 12);
                    g.drawImage(Covers.get(a, Covers.GRID), x + (cw - gs) / 2, yy, TL);
                    int bd = 18;
                    g.drawImage(Theme.orb(bd, Theme.cAccent), x + (cw - gs) / 2 - 5, yy - 5, TL);
                    g.setFont(Theme.fSB);
                    g.setColor(0xFFFFFF);
                    g.drawString(Integer.toString(i + 1), x + (cw - gs) / 2 - 5 + bd / 2, yy - 5 + (bd - Theme.fSB.getHeight()) / 2,
                                 Graphics.TOP | Graphics.HCENTER);
                    g.setFont(Theme.fSB);
                    g.setColor(txt);
                    g.drawString(Text.fit(Theme.fSB, a.name, cw), x + cw / 2, yy + gs + 3, Graphics.TOP | Graphics.HCENTER);
                    g.setFont(Theme.fS);
                    g.setColor(Theme.cDim);
                    g.drawString(Text.fit(Theme.fS, a.artist, cw), x + cw / 2, yy + gs + 3 + Theme.fSB.getHeight(),
                                 Graphics.TOP | Graphics.HCENTER);
                }
                break;
            }
            case 6: {
                caption(g, "Kiedy s\u0142uchasz", y);
                y += Theme.fSB.getHeight() + 8;
                int ph = Theme.H / 3;
                int pw = W - 16;
                g.drawImage(Theme.panel(pw, ph), 8, y, TL);
                int max = 1, peak = 0;
                for (int h = 0; h < 24; h++) if (s.hours[h] > max) { max = s.hours[h]; peak = h; }
                int bw = (pw - 16) / 24;
                int bx = 8 + (pw - bw * 24) / 2;
                int base = y + ph - 8 - Theme.fS.getHeight();
                int hmax = ph - 20 - Theme.fS.getHeight();
                for (int h = 0; h < 24; h++) {
                    int bh = s.hours[h] * hmax / max;
                    if (bh < 1 && s.hours[h] > 0) bh = 1;
                    g.setColor(h == peak ? Theme.cHi : Img.mix(Theme.cAccent, Settings.light ? 0xFFFFFF : 0x000000, 70));
                    g.fillRect(bx + h * bw + 1, base - bh, bw - 2, bh);
                    if (bh > 3) {
                        g.setColor(Img.mix(Theme.cAccentHi, 0xFFFFFF, 120));
                        g.drawLine(bx + h * bw + 1, base - bh, bx + h * bw + bw - 2, base - bh);
                    }
                }
                g.setFont(Theme.fS);
                g.setColor(Theme.cDim);
                for (int h = 0; h < 24; h += 6) g.drawString(Integer.toString(h), bx + h * bw, base + 2, TL);
                y += ph + 8;
                big(g, partOfDay(peak), y, txt);
                y += Theme.fL.getHeight() + 2;
                small(g, "najwi\u0119cej o " + peak + ":00\u2013" + ((peak + 1) % 24) + ":00", y);
                break;
            }
            case 7: {
                caption(g, "W skr\u00F3cie", y);
                y += Theme.fSB.getHeight() + 8;
                int pw = W - 16;
                int lh = Theme.fS.getHeight() + Theme.fMB.getHeight() + 6;
                int ph = lh * 4 + 12;
                g.drawImage(Theme.panel(pw, ph), 8, y, TL);
                int yy = y + 8;
                yy = stat(g, "Wykonawca", s.topArtists.length > 0 ? s.topArtists[0].name : "-", yy);
                yy = stat(g, "Utw\u00F3r", s.topTracks.length > 0 ? s.topTracks[0].title : "-", yy);
                yy = stat(g, "Album", s.topAlbums.length > 0 ? s.topAlbums[0].name : "-", yy);
                stat(g, "S\u0142uchanie", minutes(s.totalMs) + " min \u00B7 " + Text.num(s.plays) + " odtworze\u0144", yy);
                break;
            }
        }
    }

    private int stat(Graphics g, String label, String value, int y) {
        g.setFont(Theme.fS);
        g.setColor(Theme.cHi);
        g.drawString(label, 18, y, TL);
        g.setFont(Theme.fMB);
        Theme.shadowText(g, Text.fit(Theme.fMB, value, Theme.W - 36), 18, y + Theme.fS.getHeight(), TL, Theme.cText);
        return y + Theme.fS.getHeight() + Theme.fMB.getHeight() + 6;
    }

    private int bigCover(Graphics g, Album a, int y) {
        int M = Covers.SZ[Covers.MAIN];
        int avail = Theme.H - Theme.FTR - 16 - y - Theme.fL.getHeight() - Theme.fS.getHeight() - 10;
        boolean useMain = M <= avail;
        int size = useMain ? M : Covers.SZ[Covers.GRID];
        Image im = Covers.get(a, useMain ? Covers.MAIN : Covers.GRID);
        g.drawImage(im, (Theme.W - size) / 2, y, TL);
        int bd = 26;
        g.drawImage(Theme.orb(bd, Theme.cAccent), (Theme.W - size) / 2 - 8, y - 4, TL);
        g.setFont(Theme.fMB);
        g.setColor(0xFFFFFF);
        g.drawString("1", (Theme.W - size) / 2 - 8 + bd / 2, y - 4 + (bd - Theme.fMB.getHeight()) / 2,
                     Graphics.TOP | Graphics.HCENTER);
        return y + size + 8;
    }

    private int rankRow(Graphics g, int i, Album a, String name, String right, int permille, int y) {
        int rh = Covers.SZ[Covers.LIST] + 8;
        int ls = Covers.SZ[Covers.LIST];
        g.setFont(Theme.fL);
        g.setColor(i == 0 ? Theme.cHi : Theme.cDim);
        g.drawString(Integer.toString(i + 1), 18, y + (rh - Theme.fL.getHeight()) / 2, Graphics.TOP | Graphics.HCENTER);
        g.drawImage(Covers.get(a, Covers.LIST), 32, y + 4, TL);
        int tx = 32 + ls + 8;
        int tw = Theme.W - tx - 10;
        g.setFont(Theme.fS);
        int rw = Theme.fS.stringWidth(right);
        g.setColor(Theme.cDim);
        g.drawString(right, Theme.W - 10, y + 4, Graphics.TOP | Graphics.RIGHT);
        g.setFont(Theme.fMB);
        Theme.shadowText(g, Text.fit(Theme.fMB, name, tw - rw - 6), tx, y + 3, TL, Theme.cText);
        int bw = (tw) * permille / 1000;
        if (bw < 4) bw = 4;
        g.drawImage(Theme.glass(bw, 6, Theme.cAccent, 0xE0, 0xFF, 3, true), tx, y + rh - 12, TL);
        return y + rh;
    }

    private static String partOfDay(int h) {
        if (h >= 5 && h < 12) return "Rano";
        if (h >= 12 && h < 18) return "Po po\u0142udniu";
        if (h >= 18 && h < 23) return "Wieczorem";
        return "Noc\u0105";
    }
}
