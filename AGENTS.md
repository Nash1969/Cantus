# Cantus — notes for Codex

Cantus is a local music player for Android, built for personal use and a few friends.
It is shared as a signed APK, not through the Play Store. Version 1.0 was rebuilt from scratch
(Dec 2026) to match the Figma design (file key M2rGz9uTPYmW7PkPLaXQXI).

## Stack
- Kotlin + Jetpack Compose (Material 3), single-activity
- Media3 (ExoPlayer + MediaSessionService) for playback
- MediaStore for scanning music; Coil for album art; Palette for Now Playing colours
- TagLib (`io.github.kyant0:taglib`) for reading tags, lyrics and audio quality
- Versions live in `gradle/libs.versions.toml`; minSdk 26, targetSdk/compileSdk 35

## Layout
Code lives in `app/src/main/kotlin/com/cantus/player/` (the build ignores the old `src/main/java`).
- `data/`: `Models` (Song, Folder, Playlist, Gem, SongInfo…), `MusicScanner` (MediaStore),
  `NameCleaner` (Layer 1 name clean-up), `Store` (everything saved, in `files/cantus.json`),
  `Duplicates`, `SongTags` (TagLib + lyrics, `SongTagWriter` saves lyrics into files), `MusicBrainz`
  (online song info), `LrcLib` (online lyrics), `LibraryCache` (song list in `files/library.json`
  so the app opens instantly), `OtherSources` (ITunes, Wikidata, Wikipedia), `ReleaseKind` (movie albums vs compilations), `Net` (Wi-Fi only),
  `SourceHealth` (source checks + on-phone log), `SongInfoReport` (Excel/PDF report to Downloads/Cantus),
  `Matching` (title/artist/length scoring, Tamil spellings), `ArtworkStore` (pictures saved for good in
  `files/artwork`, records in cantus.json), `ArtResolver` (which picture to show), `ArtworkSearch` (picker sources),
  `LibraryReport` (the 30+ sheet library report), `RepairLog` (repair history in files/repair-log.json),
  `StorageStats` (Library → Storage figures, StatFs, app storage)
- `playback/`: `PlaybackService` (background player, sleep timer, equalizer, crossfade,
  ReplayGain, play counts) and `PlayerController` (MediaController → `PlayerState` flow)
- `ui/`: `CantusApp` (tabs, routes, sheets), one file per tab (`HomeScreen`, `PlaylistsScreen`,
  `DiscographyScreen`, `LibraryScreen`, `MoreScreens`), `NowPlaying`, `SongDetails`,
  `SongSheets`, `Components`, `HealthNavScreens` (Source health, Navigation), `ArtworkPicker` (long-press
  artwork picker), `Backgrounds` (page backgrounds `PageBackdrop` + sheet, full-screen `ImageViewer`, "Use this picture for…" share sheet),
  `StorageScreen` (Library storage card + Storage page), `CorrectionSheets` (merge albums, move songs, same person, separate names, Your corrections
  with Undo — stored in cantus.json albumMoves / artistSame / artistApart / corrections), `LibraryBuilder` (albums: movie identity, compilation rejection, verified track lists;
  artists: alias merging — pure and unit tested), `MainViewModel`, `theme/`. Navigation is `AppNav` in `CantusApp` (per-tab page stacks; each page
  keeps its own saved state; pages opened from Now Playing return to it) — no Jetpack Navigation
- `widget/`: home-screen widgets (large 4 × 2, small 2 × 1). `PlaybackService` pushes the song to
  them; their buttons go to `WidgetActionReceiver` → the running service (or open the app).

## Commands
- Build debug APK: `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`)
- Install on the connected phone: `./gradlew installDebug`
- Lint: `./gradlew lint`
- Unit tests: `./gradlew testDebugUnitTest` (matching, artwork order, navigation)

## Rules
- Keep everything on-device: no accounts, no servers, no analytics.
  The one exception is Song info: when the user switches it on, cleaned titles, artists and
  lengths are looked up on MusicBrainz (and covers on Cover Art Archive). The second is Lyrics:
  when "Find lyrics online" is on (or the user taps Find lyrics), title, artist and length are
  searched on LRCLIB. Third, opt-in extras under More → Song info: Apple iTunes Search (tried when
  MusicBrainz finds nothing) and "Artist and movie info" (Wikidata + Wikipedia: artist photos and the
  About text on artist and album pages). Openverse (openly licensed pictures) is searched only when you search in the long-press picker.
  Pinterest is NOT integrated (no public search API): "Search on Pinterest" just opens Pinterest; pictures come back via Share → Cantus. Deezer was removed (it hides its results in India). Source health sends one tiny test request per switched-on
  source when opened. "Wi-Fi only" blocks all of it on mobile data. Nothing else goes online.
- All playback goes through `PlaybackService`; the UI only talks to `PlayerController`.
- Design UI changes in Figma first, then code them.
- Explain changes simply. The owner is still learning Android development.
- After changing code, run `assembleDebug` and fix any errors before finishing.

## To do
- MusicBrainz contact for the User-Agent (`MusicBrainz.CONTACT`) — the owner will decide.
- "Up next in notification" (designed, not built yet).
