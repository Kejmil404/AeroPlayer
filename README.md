# AeroPlayer

Odtwarzacz muzyki J2ME (CLDC 1.1 / MIDP 2.0 + JSR-75 + JSR-135), pisany pod Sony Ericsson W595 (240x320, JP-8).

![Podgląd](docs/podglad.png)

## Budowanie

```
./build.sh
```

Wymaga JDK 8 (`/usr/lib/jvm/java-8-openjdk-amd64`) i WTK 2.5.2 (`~/wtk252`), obie ścieżki można nadpisać zmiennymi `JAVA_HOME` i `WTK`.
Wynik: `dist/AeroPlayer.jar` + `dist/AeroPlayer.jad`.

Po instalacji ustaw w telefonie uprawnienia aplikacji (Menedżer plików → Aplikacje → AeroPlayer → Uprawnienia):
**Odczyt danych użytkownika** i **Zapis danych użytkownika** na „Zawsze”, bo inaczej telefon będzie pytał przy każdym pliku.

## Aktualizacja

Instaluj nową wersję **na starą** (bez odinstalowywania). Telefon zapyta, czy zachować dane aplikacji – wybierz **Tak**.
Biblioteka, statystyki, kolejka i ustawienia są w RMS i zostaną. Cache okładek leży na karcie i zostaje zawsze.

## Edycja tagów

Lewy klawisz **Opcje** (na liście utworów, w albumie, na ekranie odtwarzania) → *Edytuj tagi utworu* albo *Edytuj cały album*.
Edycja używa zwykłego formularza telefonu, więc piszesz normalnie, z T9 i polskimi znakami.

- **MP3**: tagi są zapisywane do pliku (ID3v2.3/2.4; stare v2.2 są konwertowane do v2.3). Okładki i inne ramki zostają nietknięte.
  Plik jest przepisywany do pliku tymczasowego i dopiero potem podmieniany, więc przy błędzie oryginał zostaje.
  Jeśli edytujesz utwór, który właśnie gra, odtwarzanie wstrzyma się na chwilę i wróci w tym samym miejscu.
- **M4A/AAC i inne**: zmiany są zapisywane tylko w bibliotece aplikacji (znikną po skanowaniu z „Kodowaniem tagów”).
- *Edytuj cały album*: album, wykonawca albumu, wykonawca wszystkich utworów i rok naraz. Puste pole = bez zmian.

## Głośność i ekran

- **Ustawienia → Głośność → Tylko telefonu** (domyślnie): odtwarzacz gra na 100%, a o głośności decyduje
  wyłącznie telefon – jedna głośność zamiast dwóch. Aplikacja nie przechwytuje wtedy klawiszy głośności.
- **Własna w aplikacji**: poprzednie zachowanie (klawisze głośności i góra/dół na ekranie odtwarzania
  zmieniają głośność samej aplikacji).
- Gdy na ekranie odtwarzania jest tekst piosenki, aplikacja prosi telefon o stałe podświetlenie
  (jedno wywołanie przy włączeniu tekstu, wyłączenie przy powrocie do okładki).

## Korektor

Ustawienia → Korektor (albo Opcje na ekranie odtwarzania). Gotowe ustawienia (Bas, Rock, Pop, Jazz…) albo własne 5 pasm
(60 Hz – 14 kHz, ±12 dB). Lewo/prawo – wybór, góra/dół – zmiana, środek – włącz/wyłącz, `0` – płasko.

Dźwięk dekoduje sprzęt telefonu, więc korektor działa przez korektor telefonu (JSR-234 / AMMS `EqualizerControl`).
Telefony Sony Ericsson od JP-8 mają AMMS. Jeśli konkretny model nie udostępnia korektora aplikacjom Java,
ekran korektora to napisze, a w „O programie” widać, jakie kontrolki ma odtwarzacz.
Do zbudowania potrzebny jest `jsr234.jar` z WTK (`~/wtk252/lib`); bez niego `build.sh` zbuduje wersję bez korektora.

## Pauza po odłączeniu słuchawek

Ustawienia → Słuchawki (lewo/prawo włącza/wyłącza, środek otwiera **Test słuchawek**).
Java na telefonach nie ma standardowej informacji „słuchawki podłączone”, więc aplikacja reaguje na to,
co telefon zgłosi: zatrzymanie odtwarzacza przez system, zdarzenia odtwarzacza dotyczące wyjścia audio
oraz zmiany czujników JSR-256 (jeśli telefon wystawia tak akcesoria). Ekran testu pokazuje dziennik
tych zdarzeń – odłącz i podłącz słuchawki (przewodowe i Bluetooth) i sprawdź, co się pojawi.
Czujniki wymagają `jsr256.jar` z Sony Ericsson SDK (`JSR256_JAR=/sciezka/jsr256.jar ./build.sh`);
bez niego aplikacja zbuduje się bez tej części.

## Teksty piosenek

Obsługiwane formaty:
- **Lyricsfile** (`*.lyricsfile.yaml`) – to, co pobierasz z lrc.red (format LRCLIB). Teksty zsynchronizowane
  (`lines` z `start_ms`), także słowo po słowie (`words`, wtedy śpiewane słowa podświetlają się na kolor motywu),
  i niezsynchronizowane (tylko `plain`). `offset_ms` i `instrumental` też są brane pod uwagę.
- **LRC** (`*.lrc`) – `[mm:ss.xx]`, kilka znaczników w jednej linii, `[offset:]`, `[ar:]`/`[ti:]`.
- **TXT** – zwykły tekst, tylko gdy nazywa się tak samo jak plik z muzyką.

Gdzie wrzucać: gdziekolwiek w folderze z muzyką – obok utworu albo np. do jednego folderu `Teksty/`.
Po wgraniu nowych plików zrób **Skanuj bibliotekę** (jest szybkie, nie czyta ponownie niezmienionych utworów).
Dopasowanie do utworu, po kolei:
1. ta sama nazwa co plik audio (`01 Utwór.mp3` ↔ `01 Utwór.lrc` / `01 Utwór.lyricsfile.yaml`),
2. tytuł i wykonawca z `metadata` w pliku (albo `[ar:]`/`[ti:]` w LRC) = tagi utworu,
3. nazwa pliku z lrc.red (`Wykonawca_-_Tytuł`, gdzie polskie litery i spacje są zamienione na `_`).

**Pobieranie hurtem** (na komputerze, przy karcie podłączonej przez USB) – `tools/lyrics_fetch.py`
pobiera teksty z LRCLIB (z tej samej bazy korzysta lrc.red):
```
pip install mutagen
python3 tools/lyrics_fetch.py "/media/$USER/<karta>/Music"          # cała muzyka: tekst obok każdego utworu
python3 tools/lyrics_fetch.py --album "Fisz" "Polepione Dźwięki" -o Teksty   # album po nazwie
```
Już pobrane teksty są pomijane (`--force` pobiera ponownie, `--dry-run` tylko pokazuje).

Na ekranie odtwarzania `#` (albo Opcje → Pokaż tekst) przełącza okładkę na tekst.
W trybie tekstu góra/dół przewijają (głośność wtedy tylko klawiszami z boku), a po 5 s tekst wraca do bieżącej linii.

## Okładki w „playlistach”

Jeśli utwory jednego albumu mają różne osadzone okładki, każdy utwór pokazuje swoją
(na ekranie odtwarzania, w karuzeli, na listach i w kolejce). Siatka albumów pokazuje okładkę pierwszego utworu.

## Sterowanie

| Gdzie | Klawisz | Akcja |
|---|---|---|
| wszędzie | `*` | pauza / odtwarzanie |
| poza odtwarzaniem | `#` | ekran odtwarzania |
| wszędzie | klawisze głośności | głośność telefonu (albo własna aplikacji – Ustawienia → Głośność) |
| listy | `2`–`9` | skok do litery (jak T9, kolejne naciśnięcia = następna pozycja) |
| listy | lewo / prawo | strona w górę / w dół |
| odtwarzanie | środek / `5` | pauza |
| odtwarzanie | lewo / prawo | poprzedni / następny |
| odtwarzanie | przytrzymaj lewo / prawo | przewijanie |
| odtwarzanie | góra / dół | głośność |
| odtwarzanie | `1` / `3` | losowo / powtarzanie (brak → wszystkie → jeden) |
| odtwarzanie | `4` / `6` | −10 s / +10 s |
| odtwarzanie | `2` / `0` / `8` | kolejka / album / wykonawca |
| odtwarzanie | `#` | tekst piosenki ↔ okładka |
| listy, album, odtwarzanie | lewa miękka | Opcje (edycja tagów, przejście do albumu/wykonawcy) |
| podsumowanie | środek | odtwórz Twoje top 25 |
| podsumowanie | lewa miękka | ten rok ↔ cały czas |

## Jak to działa

- **Okładki**: własny dekoder JPEG skaluje obraz już w trakcie dekodowania (1/2, 1/4, 1/8), więc okładka 1500×1500 nie trafia do pamięci w pełnym rozmiarze.
  Progresywne JPEG-i są dekodowane z samych współczynników DC (1/8). PNG ma własny strumieniowy dekoder
  (z własnym DEFLATE, bo CLDC nie ma java.util.zip), też zmniejszający w trakcie czytania.
  Tylko nietypowe przypadki (np. PNG z przeplotem) idą przez dekoder telefonu.
  Obsługiwane źródła: ID3v2.2/2.3/2.4 (APIC/PIC, także z unsynchronisation), MP4/M4A (`covr`), oraz `cover.jpg` / `folder.jpg` / `AlbumArt*Large.jpg` w folderze.
- **Cache**: każda okładka jest dekodowana raz i zapisywana jako RGB565 w `AeroPlayer/cache/` na karcie (dwa rozmiary). Potem wczytanie to kilka ms.
- **Wydajność**: tło, szklane paski i kule renderowane są raz przy zmianie motywu. Ekran przerysowuje się tylko przy zmianie albo animacji.
  Dekodowanie, skanowanie i odtwarzacz działają w osobnych wątkach.
- **Statystyki**: zapisywane w RMS. Odtworzenie liczy się po 30 s albo połowie utworu. Statystyki roczne zerują się automatycznie w nowym roku.
- **Biblioteka**: zapisywana w RMS. Ponowne skanowanie pomija pliki o niezmienionym rozmiarze.

## Do sprawdzenia na telefonie

- kody klawiszy głośności (zakładam -36 / -37). Ostatni naciśnięty kod widać w Ustawienia → O programie,
- czy telefon woli adresy plików z `%20`, czy ze spacjami (aplikacja próbuje obu i zapamiętuje, który zadziałał).
