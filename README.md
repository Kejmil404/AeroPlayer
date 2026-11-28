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

## Okładki w „playlistach”

Jeśli utwory jednego albumu mają różne osadzone okładki, każdy utwór pokazuje swoją
(na ekranie odtwarzania, w karuzeli, na listach i w kolejce). Siatka albumów pokazuje okładkę pierwszego utworu.

## Sterowanie

| Gdzie | Klawisz | Akcja |
|---|---|---|
| wszędzie | `*` | pauza / odtwarzanie |
| wszędzie | `#` | ekran odtwarzania |
| wszędzie | klawisze głośności | głośność |
| listy | `2`–`9` | skok do litery (jak T9, kolejne naciśnięcia = następna pozycja) |
| listy | lewo / prawo | strona w górę / w dół |
| odtwarzanie | środek / `5` | pauza |
| odtwarzanie | lewo / prawo | poprzedni / następny |
| odtwarzanie | przytrzymaj lewo / prawo | przewijanie |
| odtwarzanie | góra / dół | głośność |
| odtwarzanie | `1` / `3` | losowo / powtarzanie (brak → wszystkie → jeden) |
| odtwarzanie | `4` / `6` | −10 s / +10 s |
| odtwarzanie | `2` / `0` / `8` | kolejka / album / wykonawca |
| listy, album, odtwarzanie | lewa miękka | Opcje (edycja tagów, przejście do albumu/wykonawcy) |
| podsumowanie | środek | odtwórz Twoje top 25 |
| podsumowanie | lewa miękka | ten rok ↔ cały czas |

## Jak to działa

- **Okładki**: własny dekoder JPEG skaluje obraz już w trakcie dekodowania (1/2, 1/4, 1/8), więc okładka 1500×1500 nie trafia do pamięci w pełnym rozmiarze.
  Progresywne JPEG-i są dekodowane z samych współczynników DC (1/8). PNG i nietypowe JPEG-i idą przez dekoder telefonu.
  Obsługiwane źródła: ID3v2.2/2.3/2.4 (APIC/PIC, także z unsynchronisation), MP4/M4A (`covr`), oraz `cover.jpg` / `folder.jpg` / `AlbumArt*Large.jpg` w folderze.
- **Cache**: każda okładka jest dekodowana raz i zapisywana jako RGB565 w `AeroPlayer/cache/` na karcie (dwa rozmiary). Potem wczytanie to kilka ms.
- **Wydajność**: tło, szklane paski i kule renderowane są raz przy zmianie motywu. Ekran przerysowuje się tylko przy zmianie albo animacji.
  Dekodowanie, skanowanie i odtwarzacz działają w osobnych wątkach.
- **Statystyki**: zapisywane w RMS. Odtworzenie liczy się po 30 s albo połowie utworu. Statystyki roczne zerują się automatycznie w nowym roku.
- **Biblioteka**: zapisywana w RMS. Ponowne skanowanie pomija pliki o niezmienionym rozmiarze.

## Do sprawdzenia na telefonie

- kody klawiszy głośności (zakładam -36 / -37). Ostatni naciśnięty kod widać w Ustawienia → O programie,
- czy telefon woli adresy plików z `%20`, czy ze spacjami (aplikacja próbuje obu i zapamiętuje, który zadziałał).
