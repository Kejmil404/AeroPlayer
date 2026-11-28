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
