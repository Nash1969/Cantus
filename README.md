<p align="center">
  <img src="docs/assets/cantus-banner.svg" alt="Cantus — your local music player" width="100%">
</p>

<p align="center">
  <a href="https://github.com/Nash1969/Cantus/releases/tag/v1.0.0-preview"><img src="https://img.shields.io/badge/Version-1.0.0%20Preview-8063c6?style=for-the-badge" alt="Version 1.0.0 Preview"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-237d70?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-6650a4?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose">
</p>

<p align="center">
  <a href="https://github.com/Nash1969/Cantus/releases/download/v1.0.0-preview/Cantus-v1.0.0-preview.apk"><img src="https://img.shields.io/badge/Download%20APK-Preview-7255b4?style=for-the-badge" alt="Download preview APK"></a>
  &nbsp; <a href="https://github.com/Nash1969/Cantus/releases">All releases</a>
</p>

## About

Cantus is a personal Android music player for songs stored on your device. Browse your library, play music in the background, and make your collection your own.

## Screenshots

<p align="center">
  <img src="docs/screenshots/home.webp" width="24%" alt="Home screen with songs and mini player">
  <img src="docs/screenshots/now-playing.webp" width="24%" alt="Now Playing screen with album artwork and playback controls">
  <img src="docs/screenshots/albums.webp" width="24%" alt="Discography album grid">
  <img src="docs/screenshots/library.webp" width="24%" alt="Library folders and storage overview">
</p>

<p align="center"><sub>Home · Now Playing · Discography · Library storage</sub></p>

Screenshots show the Android app using original demo tracks and artwork.

## What makes Cantus different?

- **Library cleanup you control.** Merge or separate artist names, move songs between albums, and undo your corrections from Your corrections.
- **Discography for your own collection.** Browse artists and albums from your files, with tools to correct album grouping and distinguish movie albums from compilations.
- **Artwork you can personalize.** Choose a picture for a song, album or artist, adjust its framing, and use pictures shared from other apps.
- **A closer look at your library.** See storage usage, inspect audio details, find duplicates, and export detailed library reports.
- **Optional online assistance.** Look up song information and lyrics, or search for artwork when you choose. Source health and Wi-Fi-only settings help you manage online requests.

## Features

| Library | Playback |
| --- | --- |
| Browse songs, albums, artists and folders | Background playback and media controls |
| Search, playlists and favorites | Shuffle, repeat, queue and sleep timer |
| Edit library grouping and choose artwork | Equalizer and Now Playing screen |
| View song details and lyrics | Home-screen player widgets |

### Privacy by design

Music and library settings stay on your device. Optional online lookups for song information, lyrics and artwork use the sources you enable or search. Wi-Fi-only mode can restrict those requests.

## Install

1. [Download the preview APK](https://github.com/Nash1969/Cantus/releases/download/v1.0.0-preview/Cantus-v1.0.0-preview.apk) on your Android device.
2. Open the file and allow installation from your browser or file manager if prompted.
3. Open Cantus and grant music access to scan your library.

**Requirements:** Android 8.0 or newer. The preview is debug-signed for testing. A future APK signed with a different key cannot update this installation in place.

## Build from source

Open the project in Android Studio, install Android SDK 35, and sync Gradle. From the project folder you can also run

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
```

The debug APK is generated in `app/build/outputs/apk/debug/`.

## Project structure

```text
app/src/main/kotlin/com/cantus/player/
├── data/       Library scanning, tags, artwork and local storage
├── playback/   Media3 service and player controller
├── ui/         Compose screens, navigation and themes
├── widget/     Home-screen player widgets
└── sharing/    Picture import from other apps
```

Built with Kotlin, Jetpack Compose, Media3, MediaStore, TagLib and Coil.

<p align="center">
  <a href="https://github.com/Nash1969/Cantus/issues">Report an issue</a> ·
  <a href="https://github.com/Nash1969/Cantus/releases">Browse releases</a>
</p>
