<div align="center">
  <img src="asset/openpulse-logo.png" width="320" alt="OpenPulse">
  <h1>OpenPulse</h1>
  <p><b>Musik und Videos in einer App – werbefrei, ohne Konto, ohne Tracking.</b><br>
  Für Android, Windows, macOS und Linux.</p>
</div>

OpenPulse verbindet zwei starke Open-Source-Projekte zu einer App:

- **Musik** auf Basis von [SimpMusic](https://github.com/maxrave-dev/SimpMusic): YouTube Music mit Hintergrundwiedergabe, synchronisierten Songtexten, Radio, Equalizer, Crossfade, Offline-Modus und mehr.
- **Videos** im Stil von [FreeTube](https://github.com/FreeTubeApp/FreeTube): YouTube-Videos suchen und ansehen, Kanäle **lokal abonnieren** (kein Google-Konto), ein eigener Abo-Feed und ein privater Verlauf.

Dazu kommt ein durchgehendes **Liquid-Glass-Design** – durchscheinende, lichtbrechende Glasflächen für Navigation, Mini-Player und Bedienelemente.

## Funktionen

### Videos (neu in OpenPulse)
- Eigener **Videos-Tab** mit Abo-Feed, Kanälen und Verlauf
- YouTube-Suche mit endlosem Scrollen
- Kanalseiten mit Banner, Abonnentenzahl und neuesten Videos
- Abos ohne Konto – gespeichert nur auf deinem Gerät
- **Import** von Abos aus FreeTube (`.db`), NewPipe (`.json`) und YouTube Takeout (`.csv`/`.json`)
- **Export** zurück ins FreeTube-Format
- Wiedergabe als Video – oder per Menü „Nur Audio hören“
- SponsorBlock, Hintergrundwiedergabe und Vollbild-Player aus dem Musik-Teil gelten auch für Videos

### Musik (aus SimpMusic)
- YouTube Music ohne Werbung, auch im Hintergrund
- Synchronisierte Songtexte (LRCLIB, YouTube und weitere), Übersetzung, Romanisierung
- Radio-Builder, Mixes, Charts, Stimmungen & Genres, Podcasts
- 10-Band-Equalizer, AutoEq, Crossfade, 8D-Audio
- Bibliothek mit Playlists, Alben, Künstlern; Sync zwischen Handy und PC
- Downloads und Offline-Wiedergabe (Android)

## Technik

| Bereich | Technologie |
|---|---|
| Sprache | **Kotlin** |
| Oberfläche | Compose Multiplatform (Android + Desktop aus einer Codebasis) |
| Wiedergabe | Media3/ExoPlayer (Android), mpv (Desktop) |
| YouTube-Zugriff | InnerTube-Client von SimpMusic + NewPipe-Extractor |
| Liquid Glass | [Kyant Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) (Android und Desktop) |
| Speicher | Room, DataStore |

Projektstruktur (Auszug):

```
androidApp/        Android-App
desktopApp/        Desktop-App (Windows, macOS, Linux)
composeApp/        gemeinsame Oberfläche und Logik
core/              Daten, Domain, Player und YouTube-Dienste
tools/icons/       Generator für alle App-Icons aus dem Logo
```

## Selbst bauen

Voraussetzungen: JDK 21, Android SDK (für Android).

```bash
# Desktop starten (einmalig mpv laden, dann starten)
./gradlew :composeApp:mpvSetupAll --no-configuration-cache
./gradlew :desktopApp:run --no-configuration-cache

# Android-APK (Debug)
./gradlew :androidApp:assembleDebug
```

Die fertigen Builds für alle Plattformen erzeugt GitHub Actions bei jedem Push (siehe Reiter *Actions*).

## Icons neu erzeugen

Das Logo liegt unter `asset/openpulse-logo-original.png`. Alle App-Icons (Android adaptiv und Themed-Icon, Windows `.ico`, macOS `.icns`, Linux `.png`) werden daraus erzeugt:

```powershell
powershell -ExecutionPolicy Bypass -File tools\icons\generate-icons.ps1
```

## Lizenz und Herkunft

OpenPulse ist freie Software unter der **GNU General Public License v3.0** (siehe [LICENSE](LICENSE)).

- Basiert auf **SimpMusic** von maxrave-dev – GPL-3.0.
- Der Video-Teil ist von **FreeTube** inspiriert (AGPL-3.0); es wurde kein FreeTube-Code übernommen, nur kompatible Import-/Exportformate.

OpenPulse ist nicht mit YouTube, Google, SimpMusic oder FreeTube verbunden.
