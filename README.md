<div align="center">
  <img src="asset/readme/hero.webp" alt="OpenPulse – Musik und Videos in einer App">
  <h1>OpenPulse</h1>
  <p>Musik und Videos in einer App – werbefrei, ohne Konto, ohne Tracking.<br>
  Für Windows, macOS, Linux und Android, kostenlos und quelloffen.</p>
  <p>
    <a href="https://github.com/AlphaMiro9/OpenPulse/releases/latest"><img src="https://img.shields.io/github/v/release/AlphaMiro9/OpenPulse?label=Version&color=d4008f" alt="Aktuelle Version"></a>
    <a href="https://github.com/AlphaMiro9/OpenPulse/releases"><img src="https://img.shields.io/github/downloads/AlphaMiro9/OpenPulse/total?label=Downloads&color=6a10ff" alt="Downloads"></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/AlphaMiro9/OpenPulse?label=Lizenz&color=ff1230" alt="Lizenz"></a>
  </p>

  <h3>Herunterladen</h3>
  <a href="https://github.com/AlphaMiro9/OpenPulse/releases/latest"><img src="asset/readme/knopf-windows.png" height="58" alt="Für Windows herunterladen"></a>
  <a href="https://github.com/AlphaMiro9/OpenPulse/releases/latest"><img src="asset/readme/knopf-mac.png" height="58" alt="Für macOS herunterladen"></a>
  <a href="https://github.com/AlphaMiro9/OpenPulse/releases/latest"><img src="asset/readme/knopf-linux.png" height="58" alt="Für Linux herunterladen"></a>
  <a href="https://github.com/AlphaMiro9/OpenPulse/releases/latest"><img src="asset/readme/knopf-android.png" height="58" alt="Für Android herunterladen"></a><br>
  <a href="https://github.com/AlphaMiro9/OpenPulse/releases"><img src="asset/readme/knopf-github.png" height="58" alt="Alle Versionen auf GitHub"></a>

  <h3>Neuigkeiten</h3>
  <a href="https://www.youtube.com/@OpenPulseApp"><img src="asset/readme/knopf-youtube.png" height="58" alt="OpenPulse auf YouTube"></a>
</div>

### Welche Datei brauche ich?

| Gerät | Datei |
|---|---|
| Windows-PC | `OpenPulse-….msi` |
| Windows mit ARM-Prozessor | `OpenPulse-…-arm64.msi` |
| Mac (Intel und Apple-Chip) | `OpenPulse-….dmg` |
| Linux | `OpenPulse-…-x86_64.AppImage` |
| Linux mit ARM-Prozessor | `OpenPulse-…-aarch64.AppImage` |
| Android | `OpenPulse-…-android-universal.apk` (passt auf jedes Gerät) |

**Mac:** Die App ist nicht bei Apple registriert. Beim ersten Start musst du sie unter Systemeinstellungen → Datenschutz & Sicherheit mit „Dennoch öffnen“ erlauben.

**Linux:** Die Datei in den Eigenschaften als ausführbar markieren, dann doppelklicken.

**OpenPulse Dev** ist die Testversion mit den neuesten Änderungen. Sie installiert sich neben der normalen App und kann Fehler haben.

## Bilder

| Songtexte, die mitlaufen | Videos suchen |
|:---:|:---:|
| <img src="asset/readme/songtext.webp" alt="Songtext im Vollbild"> | <img src="asset/readme/videos.webp" alt="Video-Suche"> |
| **Ansehen und abonnieren** | **Equalizer mit zehn Reglern** |
| <img src="asset/readme/player.webp" alt="Video-Player"> | <img src="asset/readme/equalizer.webp" alt="Equalizer"> |

<div align="center">
  <img src="asset/readme/suche.webp" width="70%" alt="Suche mit Player">
</div>

## Funktionen ✨

### Musik
- YouTube Music ohne Werbung, auch im Hintergrund
- Songtexte, die mitlaufen, mit Übersetzung
- Radio, Mixe, Charts, Stimmungen und Podcasts
- 10-Band-Equalizer, AutoEq, Crossfade und 8D-Audio
- Bibliothek mit Playlists, Alben und Künstlern, Abgleich zwischen Handy und PC
- Downloads und Offline-Wiedergabe (Android)

### Videos
- Eigener Videos-Bereich mit Suche, Kanälen und Verlauf
- Kanäle abonnieren ohne Konto, gespeichert nur auf deinem Gerät
- „Nur Audio hören“ für jedes Video
- SponsorBlock, Hintergrundwiedergabe und Vollbild
- Abos aus FreeTube, NewPipe und YouTube übernehmen und wieder exportieren

### Design
- Durchgehendes Liquid-Glass-Design
- Songtexte mit bewegtem Cover im Hintergrund

## Technik

| Bereich | Technologie |
|---|---|
| Sprache | **Kotlin** |
| Oberfläche | Compose Multiplatform (Android + Desktop aus einer Codebasis) |
| Wiedergabe | Media3/ExoPlayer (Android), mpv (Desktop) |
| YouTube-Zugriff | InnerTube-Client von SimpMusic + NewPipe Extractor |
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

- Based on SimpMusic by maxrave-dev - https://github.com/maxrave-dev/SimpMusic (GPL-3.0)
- Der Video-Teil ist von **FreeTube** inspiriert (AGPL-3.0); es wurde kein FreeTube-Code übernommen, nur kompatible Import-/Exportformate.

OpenPulse ist nicht mit YouTube, Google, SimpMusic oder FreeTube verbunden.

Inhalte auf den Bildern: Filme von [Blender Studio](https://studio.blender.org) (CC BY), „Code Monkey“ von [Jonathan Coulton](https://www.jonathancoulton.com) (CC BY-NC).
