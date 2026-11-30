#!/usr/bin/env python3
"""
Pobieranie tekstow piosenek z LRCLIB (z tej samej bazy korzysta lrc.red) dla AeroPlayer.

Tryb 1 - folder z muzyka (najlepszy, dopasowanie po tagach i dlugosci utworu):
    python3 lyrics_fetch.py /media/kamil/W595/Music/Fisz
  Obok kazdego pliku audio zapisuje plik tekstu o tej samej nazwie:
    05 - track.mp3  ->  05 - track.lyricsfile.yaml  (albo .lrc / .txt)

Tryb 2 - caly album po nazwie (bez plikow audio):
    python3 lyrics_fetch.py --album "Fisz" "Polepione Dzwieki" -o ./Teksty
  Pliki "Wykonawca - Tytul.lyricsfile.yaml" - AeroPlayer dopasuje je po metadanych.

Opcje:
    --force     pobierz ponownie, nawet jesli tekst juz jest
    --dry-run   tylko pokaz, co by bylo pobrane
    --delay S   przerwa miedzy zapytaniami (domyslnie 0.3 s)

Tagi czyta biblioteka mutagen (pip install mutagen); bez niej uzywa nazw plikow
("Wykonawca - Tytul.mp3", album = nazwa folderu).
"""
import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

API = "https://lrclib.net/api"
UA = "AeroPlayer-lyrics-fetch/1.0 (https://github.com/Kejmil404/AeroPlayer)"
AUDIO = (".mp3", ".m4a", ".aac", ".mp4", ".m4b", ".wav", ".amr", ".3gp", ".wma", ".ogg", ".flac")
LYRIC_EXT = (".lyricsfile.yaml", ".lrc", ".txt")

try:
    import mutagen
except ImportError:
    mutagen = None


# ------------------------------------------------------------------ API
def api(path, params, delay):
    url = API + path + "?" + urllib.parse.urlencode({k: v for k, v in params.items() if v not in (None, "")})
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=20) as r:
                data = json.loads(r.read().decode("utf-8"))
            time.sleep(delay)
            return data
        except urllib.error.HTTPError as e:
            if e.code == 404:
                time.sleep(delay)
                return None
            if e.code == 429:
                time.sleep(5 * (attempt + 1))
                continue
            raise
        except urllib.error.URLError:
            time.sleep(2 * (attempt + 1))
    return None


def find(artist, title, album, duration, delay):
    """Najpierw dokladne /get (z dlugoscia), potem /search z wyborem najblizszej dlugosci."""
    r = api("/get", {"artist_name": artist, "track_name": title, "album_name": album,
                     "duration": int(round(duration)) if duration else None}, delay)
    if r:
        return r
    res = api("/search", {"artist_name": artist, "track_name": title}, delay) or []
    if not res:
        res = api("/search", {"q": f"{artist} {title}"}, delay) or []
    if not res:
        return None

    def score(x):
        s = 0.0
        if duration and x.get("duration"):
            s += abs(x["duration"] - duration)
            if abs(x["duration"] - duration) > 10:
                s += 1000          # zupelnie inna dlugosc - raczej inna wersja
        if not (x.get("syncedLyrics") or x.get("lyricsfile")):
            s += 50                # wolimy zsynchronizowane
        if album and (x.get("albumName") or "").lower() == album.lower():
            s -= 5
        return s

    best = min(res, key=score)
    if duration and best.get("duration") and abs(best["duration"] - duration) > 10:
        return None
    return best


# ------------------------------------------------------------------ zapis
def yaml_str(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'


def save(rec, base, artist, title, album):
    """Zapisuje najlepszy dostepny format. Zwraca (sciezka, rodzaj)."""
    lf = rec.get("lyricsfile")
    if lf:
        path = base + ".lyricsfile.yaml"
        kind = "słowa" if rec.get("hasWordSync") else ("zsynchr." if "start_ms" in lf else "tekst")
        open(path, "w", encoding="utf-8").write(lf if lf.endswith("\n") else lf + "\n")
        return path, kind
    if rec.get("syncedLyrics"):
        path = base + ".lrc"
        head = f"[ar:{artist}]\n[ti:{title}]\n" + (f"[al:{album}]\n" if album else "")
        open(path, "w", encoding="utf-8").write(head + rec["syncedLyrics"].rstrip() + "\n")
        return path, "zsynchr."
    if rec.get("plainLyrics"):
        path = base + ".lyricsfile.yaml"
        body = "\n".join("  " + l if l else "" for l in rec["plainLyrics"].rstrip().split("\n"))
        open(path, "w", encoding="utf-8").write(
            "version: '1.0'\n\nmetadata:\n  title: %s\n  artist: %s\n\nplain: |\n%s\n"
            % (yaml_str(title), yaml_str(artist), body))
        return path, "tekst"
    if rec.get("instrumental"):
        path = base + ".lyricsfile.yaml"
        open(path, "w", encoding="utf-8").write(
            "version: '1.0'\n\nmetadata:\n  title: %s\n  artist: %s\n  instrumental: true\n"
            % (yaml_str(title), yaml_str(artist)))
        return path, "instrum."
    return None, None


def safe(s):
    return "".join(c if c not in '\\/:*?"<>|' else "_" for c in s).strip()


# ------------------------------------------------------------------ tagi
def tags(path):
    artist = title = album = ""
    duration = None
    if mutagen:
        try:
            f = mutagen.File(path, easy=True)
            if f is not None:
                g = lambda k: (f.get(k) or [""])[0].strip()
                artist, title, album = g("artist"), g("title"), g("album")
                if f.info and getattr(f.info, "length", None):
                    duration = float(f.info.length)
        except Exception:
            pass
        if not title and path.lower().endswith(".mp3"):
            # uszkodzony/nietypowy plik - sprobuj samych tagow ID3
            try:
                from mutagen.easyid3 import EasyID3
                t = EasyID3(path)
                g = lambda k: (t.get(k) or [""])[0].strip()
                artist, title, album = g("artist"), g("title"), g("album")
            except Exception:
                pass
    name = os.path.splitext(os.path.basename(path))[0]
    if not title or not artist:
        n = name.replace("_", " ").strip()
        # "01 - Tytul", "01. Tytul"
        i = 0
        while i < len(n) and i < 3 and n[i].isdigit():
            i += 1
        if i and i < len(n) and n[i] in " .-":
            n = n[i:].lstrip(" .-")
        if " - " in n:
            a, t = n.split(" - ", 1)
            artist = artist or a.strip()
            title = title or t.strip()
        else:
            title = title or n
    if not album:
        album = os.path.basename(os.path.dirname(os.path.abspath(path)))
    if not artist:
        artist = os.path.basename(os.path.dirname(os.path.dirname(os.path.abspath(path))))
    return artist, title, album, duration


def has_lyrics(base):
    return any(os.path.exists(base + e) for e in LYRIC_EXT)


# ------------------------------------------------------------------ tryby
def run_folders(folders, a):
    stats = {"ok": 0, "brak": 0, "pominięte": 0}
    missing = []
    for root in folders:
        for dp, dn, fn in os.walk(root):
            dn.sort()
            for f in sorted(fn):
                if not f.lower().endswith(AUDIO):
                    continue
                path = os.path.join(dp, f)
                base = os.path.splitext(path)[0]
                if has_lyrics(base) and not a.force:
                    stats["pominięte"] += 1
                    continue
                artist, title, album, dur = tags(path)
                label = f"{artist} – {title}"
                if a.dry_run:
                    print(f"  ? {label}  ({album}, {int(dur or 0)} s)")
                    continue
                rec = find(artist, title, album, dur, a.delay)
                out, kind = save(rec, base, artist, title, album) if rec else (None, None)
                if out:
                    stats["ok"] += 1
                    print(f"  ✓ [{kind:8}] {label}")
                else:
                    stats["brak"] += 1
                    missing.append(label)
                    print(f"  ✗ [brak    ] {label}")
    return stats, missing


def run_album(artist, album, outdir, a):
    os.makedirs(outdir, exist_ok=True)
    res = api("/search", {"artist_name": artist, "album_name": album}, a.delay) or []
    # jedna wersja na tytul: najpierw z synchronizacja
    best = {}
    for r in res:
        if album.lower() not in (r.get("albumName") or "").lower():
            continue
        k = (r.get("trackName") or "").lower()
        cur = best.get(k)
        rank = 2 if r.get("lyricsfile") else (1 if r.get("syncedLyrics") else 0)
        if cur is None or rank > cur[0]:
            best[k] = (rank, r)
    stats = {"ok": 0, "brak": 0, "pominięte": 0}
    if not best:
        print("  Nic nie znaleziono – sprawdź pisownię wykonawcy i albumu.")
    for _, r in sorted(best.values(), key=lambda x: (x[1].get("trackName") or "")):
        ar, ti = r.get("artistName") or artist, r.get("trackName") or ""
        base = os.path.join(outdir, safe(f"{ar} - {ti}"))
        if has_lyrics(base) and not a.force:
            stats["pominięte"] += 1
            continue
        if a.dry_run:
            print(f"  ? {ar} – {ti}")
            continue
        out, kind = save(r, base, ar, ti, r.get("albumName") or album)
        stats["ok" if out else "brak"] += 1
        print(f"  {'✓' if out else '✗'} [{kind or 'brak':8}] {ar} – {ti}")
    return stats, []


def main():
    p = argparse.ArgumentParser(description="Teksty z LRCLIB dla AeroPlayer")
    p.add_argument("folders", nargs="*", help="foldery z muzyką (przeszukiwane rekurencyjnie)")
    p.add_argument("--album", nargs=2, metavar=("WYKONAWCA", "ALBUM"), action="append",
                   help="pobierz cały album po nazwie (można podać kilka razy)")
    p.add_argument("-o", "--out", default="Teksty", help="folder wynikowy dla --album (domyślnie ./Teksty)")
    p.add_argument("--force", action="store_true")
    p.add_argument("--dry-run", action="store_true")
    p.add_argument("--delay", type=float, default=0.3)
    a = p.parse_args()
    if not a.folders and not a.album:
        p.print_help()
        return 1
    if a.folders and mutagen is None:
        print("Uwaga: brak biblioteki mutagen (pip install mutagen) – dopasowanie tylko po nazwach plików.\n")
    total = {"ok": 0, "brak": 0, "pominięte": 0}
    missing = []
    if a.folders:
        s, m = run_folders(a.folders, a)
        missing += m
        for k in total:
            total[k] += s[k]
    for artist, album in a.album or []:
        print(f"\n{artist} – {album}:")
        s, _ = run_album(artist, album, a.out, a)
        for k in total:
            total[k] += s[k]
    print(f"\nPobrano: {total['ok']}, brak w bazie: {total['brak']}, już były: {total['pominięte']}")
    if missing:
        print("Brakujące możesz dodać na lrclib.net / lrc.red albo poprawić tagi i spróbować ponownie.")
    print("Na telefonie: AeroPlayer → Ustawienia → Skanuj bibliotekę.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
