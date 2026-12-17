# Cantus

## Download APK

[Download Cantus 1.0.0 Preview](https://github.com/Nash1969/Cantus/releases/download/v1.0.0-preview/Cantus-v1.0.0-preview.apk)

This preview is debug-signed for testing. Requires Android 8.0 or newer. Enable installation from your browser or file manager if Android asks.


A local music player for Android: Kotlin + Jetpack Compose + Media3.

## What works in v0.1
- Scans every song on the phone (skips ringtones and clips under 30 s)
- Library tabs: **Songs, Albums, Artists, Folders**, with album/artist/folder pages
- Search across titles, artists and albums
- Background playback with notification, lock-screen and Bluetooth/headphone controls
- Pauses for phone calls and when headphones are unplugged
- Mini player plus a full **Now Playing** screen: seek bar, shuffle, repeat (all / one)
- Material You colors from your wallpaper (Android 12+), dark mode

## Run it
1. Install the latest **Android Studio**.
2. Unzip this folder, then in Android Studio choose **File › Open** and select the `Cantus` folder.
3. Wait for Gradle sync to finish (the first sync downloads a lot). If Android Studio
   offers to upgrade the Android Gradle Plugin, you can accept.
4. On your phone, turn on **Developer options › USB debugging** and plug it in.
5. Press **Run ▶**. Allow the "Music and audio" and notification permissions when Cantus asks.

## Share with friends
1. **Build › Generate Signed App Bundle / APK › APK**, then create a new keystore.
   **Back up that `.jks` file and its passwords.** Every future update must use the same key.
2. Choose the `release` build. The APK ends up in `app/release/app-release.apk`.
3. Send it (GitHub Releases + Obtainium, WhatsApp or Drive). Friends need to allow
   "Install unknown apps" once.
4. For each new version, raise `versionCode` (and `versionName`) in `app/build.gradle.kts`.

## Project layout
```
app/src/main/java/com/cantus/player/
├── MainActivity.kt              entry point
├── data/
│   ├── Models.kt                Song / Album / Artist / Folder + helpers
│   └── MusicRepository.kt       MediaStore scanner
├── playback/
│   ├── PlaybackService.kt       ExoPlayer + MediaSession (runs in the background)
│   └── PlayerController.kt      UI's remote control, exposes PlayerUiState
└── ui/
    ├── CantusApp.kt             permissions, top bar, tabs, detail pages
    ├── PlayerViews.kt           mini player + Now Playing
    ├── Components.kt            artwork, song rows
    ├── MainViewModel.kt         library state + search
    └── theme/Theme.kt           colors
```

## Next on the roadmap
- Playlists and favorites (Room database)
- Queue screen (view, reorder, remove)
- Sleep timer, playback speed
- Equalizer, gapless/crossfade settings
- Synced lyrics (.lrc)
- Album-art colors on the Now Playing screen, home-screen widget
