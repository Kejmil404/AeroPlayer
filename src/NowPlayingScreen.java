import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * Ekran odtwarzania: okladka na srodku, po bokach okladki poprzedniego
 * i nastepnego utworu (karuzela z odbiciami), rozmyte tlo z okladki.
 *
 * Klawisze: srodek/5 = pauza, lewo/prawo = poprzedni/nastepny (przytrzymaj = przewijanie),
 * gora/dol = glosnosc, 1 = losowo, 3 = powtarzanie, 4/6 = -/+10 s, 2 = kolejka, 0 = album.
 */
final class NowPlayingScreen extends Screen {
    private int shownChange = -1;
    private long animStart;
    private int animDir;
    private static final int ANIM_MS = 300;

    private int holdDir;
    private boolean seeking;
    private long seekMs;

    private long mqStart;
    private Track mqTrack;

    void paint(Graphics g) {
        long now = System.currentTimeMillis();
        if (shownChange != Engine.changeCount) {
            if (shownChange != -1 && Settings.anim && Engine.lastDir != 0) {
                animDir = Engine.lastDir;
                animStart = now;
            }
            shownChange = Engine.changeCount;
        }
        int t256 = 256;
        if (animDir != 0) {
            long el = now - animStart;
            if (el >= ANIM_MS) {
                animDir = 0;
            } else {
                int t = (int) (el * 256 / ANIM_MS);
                t256 = 256 - ((256 - t) * (256 - t) >> 8);   // ease-out
            }
        }
        Track cur = Engine.current();
        int W = Theme.W, H = Theme.H;
        int M = Covers.SZ[Covers.MAIN], S = Covers.SZ[Covers.SIDE];
        int floor = Theme.npFloor;
        int cx = W / 2;
        int dx1 = M / 2 + S / 2 - S * 45 / 100;
        int dx2 = dx1 + S;
        // przy animacji przerysowywany jest tylko pas z okladkami - reszte pomijamy
        int clipY = g.getClipY(), clipB = clipY + g.getClipHeight();

        // --- tlo
        Image blur = null;
        if (Settings.blurBg && cur != null) blur = Covers.blur(cur.pic());
        if (blur != null) g.drawImage(blur, 0, 0, TL);
        else bg(g);

        // dociagnij sasiednie okladki (najpierw dalsze, biezaca na koncu = najwyzszy priorytet)
        if (cur != null && animDir == 0) {
            prefetch(Engine.at(2), Covers.SIDE);
            prefetch(Engine.at(-2), Covers.SIDE);
            prefetch(Engine.at(1), Covers.MAIN);
            prefetch(Engine.at(-1), Covers.MAIN);
        }

        LyricsView view = lyricsFor(cur);
        if (view != null) {
            // --- tekst piosenki zamiast okladek
            int lt = Theme.HDR + 4;
            view.paint(g, 6, lt, W - 12, floor + 2 - lt);
        } else {
            // --- karuzela: kolejnosc rysowania od najdalszych
            int[] offs = { -2, 2, -1, 1, 0 };
            if (animDir != 0) {
                for (int i = 0; i < offs.length; i++) {
                    for (int j = i + 1; j < offs.length; j++) {
                        if (absF(offs[j], t256) > absF(offs[i], t256)) {
                            int x = offs[i]; offs[i] = offs[j]; offs[j] = x;
                        }
                    }
                }
            }
            for (int k = 0; k < offs.length; k++) {
                int o = offs[k];
                Track t = cur == null ? null : Engine.at(o);
                if (t == null && o != 0) continue;
                int f = o * 256 + animDir * (256 - t256);   // pozycja w slotach *256
                if (animDir == 0 && (o == 2 || o == -2)) continue;
                int af = f < 0 ? -f : f;
                if (af > 2 * 256 - 20) continue;
                int x;
                if (af <= 256) x = cx + dx1 * f / 256;
                else x = cx + (f < 0 ? -1 : 1) * (dx1 + (dx2 - dx1) * (af - 256) / 256);
                boolean big = af < 128;
                Album a = t == null ? null : t.pic();
                int size = big ? M : S;
                Image im = Covers.peek(a, big ? Covers.MAIN : Covers.SIDE);
                Image re = Covers.peek(a, big ? Covers.MAIN_R : Covers.SIDE_R);
                if (im == null && big) {
                    // duza jeszcze sie wczytuje - pokaz boczna, zamiast "nutki"
                    im = Covers.peek(a, Covers.SIDE);
                    re = Covers.peek(a, Covers.SIDE_R);
                    size = S;
                }
                if (im == null) {
                    im = Covers.placeholder(big ? Covers.MAIN : Covers.SIDE);
                    re = Covers.placeholder(big ? Covers.MAIN_R : Covers.SIDE_R);
                    size = big ? M : S;
                }
                int top = floor - size;
                g.drawImage(im, x - size / 2, top, TL);
                if (re != null) g.drawImage(re, x - size / 2, floor, TL);
            }
        }

        if (clipY < Theme.HDR) {
            Theme.header(g, "Teraz odtwarzane", Engine.count() > 0 ? (Engine.pos + 1) + "/" + Engine.count() : null);
        }

        // --- tytul / wykonawca
        int ty = Theme.npTy;
        int col = Settings.light ? 0x0C1A2A : 0xFFFFFF;
        if (cur != null) {
            if (mqTrack != cur) { mqTrack = cur; mqStart = now; }
            g.setFont(Theme.fMB);
            String title = cur.title;
            int tw = Theme.fMB.stringWidth(title);
            int avail = W - 20;
            if (tw <= avail || !Settings.anim) {
                Theme.shadowText(g, Text.fit(Theme.fMB, title, avail), cx, ty, Graphics.TOP | Graphics.HCENTER, col);
            } else {
                int off = marquee(now, tw - avail + 12);
                int ox = g.getClipX(), oy = g.getClipY(), ow = g.getClipWidth(), oh = g.getClipHeight();
                g.clipRect(10, ty, avail, Theme.fMB.getHeight() + 1);
                Theme.shadowText(g, title, 10 - off, ty, TL, col);
                g.setClip(ox, oy, ow, oh);
            }
            g.setFont(Theme.fS);
            String sub = cur.who() + (cur.alb != null ? "  \u2014  " + cur.alb.name : "");
            g.setColor(Theme.cHi);
            g.drawString(Text.fit(Theme.fS, sub, W - 20), cx, ty + Theme.fMB.getHeight() + 1,
                         Graphics.TOP | Graphics.HCENTER);
        } else {
            g.setFont(Theme.fMB);
            Theme.shadowText(g, "Nic nie gra", cx, ty, Graphics.TOP | Graphics.HCENTER, col);
        }

        // --- postep
        int py = ty + Theme.fMB.getHeight() + 1 + Theme.fS.getHeight() + 7;
        if (clipB <= py) return;
        long d = Engine.durMs > 0 ? Engine.durMs : (cur != null ? cur.dur : 0);
        long p = seeking ? seekMs : Engine.posMs();
        int pm = d > 0 ? (int) Math.min(1000, p * 1000 / d) : 0;
        // losowo / powtarzanie po bokach paska postepu
        int ms = Math.max(10, Theme.fS.getHeight() - 4);
        int on = Theme.cHi;
        int off = Settings.light ? 0x8090A0 : 0x7080A0;
        Icons.draw(g, Icons.SHUFFLE, 10, py + 3 - ms / 2, ms, Engine.shuffle ? on : off);
        Icons.draw(g, Engine.repeat == 2 ? Icons.REPEAT1 : Icons.REPEAT, W - 10 - ms, py + 3 - ms / 2, ms,
                   Engine.repeat > 0 ? on : off);
        Theme.progress(g, 16 + ms, py, W - 32 - 2 * ms, 6, pm);
        g.setFont(Theme.fS);
        g.setColor(Settings.light ? Theme.cDim : 0xD8E4F0);
        g.drawString(Text.time(p), 16 + ms, py + 8, TL);
        g.drawString(d > 0 ? "-" + Text.time(Math.max(0, d - p)) : "--:--", W - 16 - ms, py + 8, Graphics.TOP | Graphics.RIGHT);
        if (Engine.state == Engine.LOADING) {
            g.drawString("\u2026", cx, py + 8, Graphics.TOP | Graphics.HCENTER);
        } else if (Engine.error != null) {
            g.setColor(0xFF8080);
            g.drawString(Text.fit(Theme.fS, Engine.error, W / 2), cx, py + 8, Graphics.TOP | Graphics.HCENTER);
        } else if (cur != null && Lyrics.has(cur)) {
            g.setColor(Settings.light ? Theme.cDim : 0xB8C8D8);
            g.drawString(view != null ? "# ok\u0142adka" : "# tekst", cx, py + 8, Graphics.TOP | Graphics.HCENTER);
        }

        // --- pasek z wcieciem i przyciski w wcieciu
        Theme.footerNotch(g, "Opcje", "Wstecz");
        int ob = Theme.npOb, os = Theme.npOs, gap = Theme.npGap;
        int cy = Theme.npCy;
        boolean playing = Engine.state == Engine.PLAYING;
        int dim = Settings.light ? 0xB8C4D0 : 0x404A58;
        g.drawImage(Theme.orb(os, Img.mix(Theme.cAccent, dim, 150)), cx - gap - os / 2, cy - os / 2, TL);
        g.drawImage(Theme.orb(os, Img.mix(Theme.cAccent, dim, 150)), cx + gap - os / 2, cy - os / 2, TL);
        g.drawImage(Theme.orb(ob, Theme.cAccent), cx - ob / 2, cy - ob / 2, TL);
        int is = ob * 2 / 5;
        Icons.draw(g, playing ? Icons.PAUSE : Icons.PLAY, cx - is / 2 + (playing ? 0 : 2), cy - is / 2, is, 0xFFFFFF);
        int ss = os * 2 / 5;
        Icons.draw(g, Icons.PREV, cx - gap - ss / 2, cy - ss / 2, ss, 0xFFFFFF);
        Icons.draw(g, Icons.NEXT, cx + gap - ss / 2, cy - ss / 2, ss, 0xFFFFFF);
    }

    /** W trakcie animacji karuzeli przerysowujemy tylko pas z okladkami i tytulem. */
    int[] dirtyRect() {
        if (animDir == 0) return null;
        int top = Theme.HDR;
        int bottom = Theme.npTy + Theme.fMB.getHeight() + Theme.fS.getHeight() + 3;
        return new int[] { 0, top, Theme.W, bottom - top };
    }

    private int absF(int o, int t256) {
        return Math.abs(o * 256 + animDir * (256 - t256));
    }

    private void prefetch(Track t, int kind) {
        if (t != null) Covers.get(t.pic(), kind);
    }

    /** Przesuniecie przewijanego tytulu (pauza - jazda - pauza). */
    private int marquee(long now, int dist) {
        long el = (now - mqStart) % (3000 + dist * 40L);
        if (el < 1500) return 0;
        el -= 1500;
        int o = (int) (el / 40);
        return o > dist ? dist : o;
    }

    // ------------------------------------------------------------ tekst piosenki
    private boolean lyrMode;
    private LyricsView lv;
    private Track lvMiss;

    /** Widok tekstu dla biezacego utworu, gdy tryb tekstu wlaczony i tekst istnieje. */
    private LyricsView lyricsFor(Track cur) {
        if (!lyrMode || cur == null) return null;
        if (lv != null && lv.track == cur) return lv;
        if (lvMiss == cur) return null;
        lv = null;
        Lyrics y = Lyrics.has(cur) ? Lyrics.load(cur) : null;
        if (y == null) {
            lvMiss = cur;
            return null;
        }
        lv = new LyricsView(cur, y);
        return lv;
    }

    void toggleLyrics() {
        Track cur = Engine.current();
        if (!lyrMode && !Lyrics.has(cur)) {
            ui.toast("Brak tekstu \u2013 wgraj .lyricsfile.yaml lub .lrc i zeskanuj");
            return;
        }
        lyrMode = !lyrMode;
        lvMiss = null;
    }

    boolean lyricsShown() {
        return lyrMode && lv != null && lv.track == Engine.current();
    }

    boolean animating() {
        if (lyricsShown() && lv.animating()) return true;
        return animDir != 0;
    }

    int idleMs() {
        if (lyricsShown()) {
            int li = lv.idleMs();
            if (li > 0) return li;
        }
        Track c = Engine.current();
        if (c != null && Settings.anim && Engine.state == Engine.PLAYING
                && Theme.fMB.stringWidth(c.title) > Theme.W - 20) return 80;
        if (Engine.state == Engine.PLAYING || Engine.state == Engine.LOADING) return 500;
        return 0;
    }

    boolean key(int k, int ga, boolean rep) {
        if (k == LSK) {
            Track t = Engine.current();
            if (!rep && t != null) {
                MenuScreen m = MenuScreen.forTrack(ui, t, true, false);
                m.add("Korektor", new Runnable() {
                    public void run() { ui.push(new EqScreen()); }
                });
                if (Lyrics.has(t)) {
                    m.add(lyricsShown() ? "Poka\u017C ok\u0142adk\u0119" : "Poka\u017C tekst", new Runnable() {
                        public void run() { toggleLyrics(); }
                    });
                }
                ui.push(m);
            }
            return true;
        }
        if (ga == Canvas.LEFT || ga == Canvas.RIGHT) {
            int dir = ga == Canvas.LEFT ? -1 : 1;
            if (!rep) {
                holdDir = dir;
                seeking = false;
            } else if (holdDir == dir) {
                if (!seeking) {
                    seeking = true;
                    seekMs = Engine.posMs();
                }
                seekMs += dir * 5000;
                long d = Engine.durMs;
                if (seekMs < 0) seekMs = 0;
                if (d > 0 && seekMs > d - 1000) seekMs = d - 1000;
            }
            return true;
        }
        if ((ga == Canvas.UP || ga == Canvas.DOWN) && lyricsShown()) {
            lv.scrollBy(ga == Canvas.UP ? -2 : 2);
            return true;
        }
        if (k == Canvas.KEY_POUND) {
            if (!rep) toggleLyrics();
            return true;
        }
        if (ga == Canvas.UP || ga == Canvas.DOWN) {
            if (Settings.sysVolume) {
                if (!rep) ui.toast("G\u0142o\u015Bno\u015B\u0107: przyciski z boku telefonu");
                return true;
            }
            Engine.setVolume(Engine.volume + (ga == Canvas.UP ? 5 : -5));
            ui.showVolume();
            return true;
        }
        if (rep) return false;
        if (ga == Canvas.FIRE || k == Canvas.KEY_NUM5) {
            Engine.toggle();
            return true;
        }
        switch (k) {
            case Canvas.KEY_NUM1:
                Engine.setShuffle(!Engine.shuffle);
                Engine.lastDir = 0;
                ui.toast(Engine.shuffle ? "Losowo: w\u0142\u0105czone" : "Losowo: wy\u0142\u0105czone");
                return true;
            case Canvas.KEY_NUM3:
                Engine.setRepeat((Engine.repeat + 1) % 3);
                ui.toast(Engine.repeat == 0 ? "Powtarzanie: wy\u0142\u0105czone"
                         : Engine.repeat == 1 ? "Powtarzanie: wszystkie" : "Powtarzanie: jeden utw\u00F3r");
                return true;
            case Canvas.KEY_NUM4:
                Engine.seekTo(Math.max(0, Engine.posMs() - 10000));
                return true;
            case Canvas.KEY_NUM6:
                Engine.seekTo(Engine.posMs() + 10000);
                return true;
            case Canvas.KEY_NUM2:
                ui.push(new QueueScreen());
                return true;
            case Canvas.KEY_NUM0: {
                Track t = Engine.current();
                if (t != null && t.alb != null) ui.push(new AlbumScreen(t.alb));
                return true;
            }
            case Canvas.KEY_NUM8: {
                Track t = Engine.current();
                if (t != null && t.art != null) ui.push(new ArtistScreen(t.art));
                return true;
            }
        }
        return false;
    }

    void keyUp(int k, int ga, int repeats) {
        if ((ga == Canvas.LEFT || ga == Canvas.RIGHT) && holdDir != 0) {
            if (seeking) {
                Engine.seekTo(seekMs);
            } else if (holdDir > 0) {
                Engine.next();
            } else {
                Engine.prev();
            }
            holdDir = 0;
            seeking = false;
        }
    }
}
