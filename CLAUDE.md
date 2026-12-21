# Cantus — notes for Claude Code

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
  `StorageStats` (Library → Storage figures, StatFs, app storage), `ShareImport` (Share → Cantus: link parsing, Pinterest oEmbed,
  safe copying into files/incoming, pending Pinterest search, import log), `Framing` (where a picture sits: x/y 0–1, zoom, fit —
  saved per song/album/artist in ArtRef.framing and per background in PageBg.frame; pictures are never cropped), `ResumeStore`
  (Home → Last Played: last song, position and queue in SharedPreferences "resume", saved by PlaybackService), `Perf` (debug-only
  timing log, `adb logcat -s CantusPerf`), `SongInfoEngine` (find / save song info; used by the worker and Find the right match),
  `MetadataWorker` (+ `MetadataWork`: queue, states, enqueue), `TheAudioDb` (in OtherSources)
- `playback/`: `PlaybackService` (background player, sleep timer, equalizer, crossfade,
  ReplayGain, play counts) and `PlayerController` (MediaController → `PlayerState` flow)
- `ui/`: `CantusApp` (tabs, routes, sheets), one file per tab (`HomeScreen`, `PlaylistsScreen`,
  `DiscographyScreen`, `LibraryScreen`, `MoreScreens`), `NowPlaying`, `SongDetails`,
  `SongSheets`, `Components`, `HealthNavScreens` (Source health, Navigation), `ArtworkPicker` (long-press
  artwork picker), `Backgrounds` (page backgrounds `PageBackdrop` + sheet, full-screen `ImageViewer`, "Use this picture for…" share sheet),
  `StorageScreen` (Library storage card + Storage page), `ImageEditor` (Adjust picture: free drag / pinch / zoom slider under a
  frame shaped like the destination, live Now Playing / page preview, Look tab; `FramedImage` in Components draws framings everywhere), `CorrectionSheets` (merge albums, move songs, same person, separate names, Your corrections
  with Undo — stored in cantus.json albumMoves / artistSame / artistApart / corrections), `LibraryBuilder` (albums: movie identity, compilation rejection, verified track lists;
  artists: alias merging — pure and unit tested), `MainViewModel`, `theme/`. Navigation is `AppNav` in `CantusApp` (per-tab page stacks; each page
  keeps its own saved state; pages opened from Now Playing return to it) — no Jetpack Navigation
- `sharing/`: `ShareReceiverActivity` (no screen; receives SEND text/plain + image/*, SEND_MULTIPLE image/*, copies, then opens
  `ui/ImportScreen` — Import picture + Choose where it goes). Pinterest's "Share Pin link" sends TEXT, which is why it needs text/plain.
- `widget/`: home-screen widgets (large 4 × 2, small 2 × 1). `PlaybackService` pushes the song to
  them; their buttons go to `WidgetActionReceiver` → the running service (or open the app).

## Commands
- Build debug APK: `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`)
- Install on the connected phone: `./gradlew installDebug`
- Lint: `./gradlew lint`
- Unit tests: `./gradlew testDebugUnitTest` (matching, artwork order, navigation)

## Rules
- Keep everything on-device: no accounts, no servers, no analytics. Online look-ups (all automatic since 14 Dec 2026 — the
  owner asked for it; no on/off switches, "Wi-Fi only" still blocks all of them on mobile data):
  - Song info: `MetadataWorker` (WorkManager, unique "song-info") looks up only songs without info, then stops. Order: Apple
    iTunes (India store; short-title and movie-soundtrack searches) → MusicBrainz (circuit breaker: 3 busy answers in 2 min →
    skipped 10 min). Sends cleaned title, artist, length, movie name. States per song in AppData.pending (QUEUED,
    WAITING_FOR_RETRY, NEEDS_REVIEW, FAILED, KEPT_FILE); a busy source is never recorded as "not found". Long queues run as a
    foreground job with a "Getting song info" notification. Your picks (manual) are never replaced.
  - Album track lists (iTunes / MusicBrainz releases) cached by the job; covers from Cover Art Archive / iTunes.
  - Lyrics: LRCLIB, automatically for songs without lyrics in the file; stored only in cantus.json. Cantus never writes into music files.
  - Artist photos / About: Wikidata + Wikipedia, then TheAudioDB (public free key "123", exact name or MusicBrainz id only).
  - Not used (see SourceHealth.UNAVAILABLE): Deezer (hides results in India), Last.fm and Fanart.tv (need private keys — never
    put keys in the APK), JioSaavn (unofficial APIs only).
  - Openverse only when you search in the picture search. Pinterest search is NOT integrated (no public search API): "Search on
    Pinterest" opens Pinterest and remembers the target (pendingImport); pictures come back via Share → Cantus (Pin links via
    Pinterest's public oEmbed; https picture links downloaded; web pages never read).
  - Source health sends one tiny test request per source when opened. Nothing else goes online.
- All playback goes through `PlaybackService`; the UI only talks to `PlayerController`.
- Design UI changes in Figma first, then code them. The Figma file is arranged in numbered sections on Page 1
  (01 Home … 11 User Flows, 99 Archive — Starter plan allows only 3 pages); frames are named "NN.MM Area / Screen".
- Playback position updates go through `PlayerController.position` (separate flow), not `state`, so screens don't redraw
  every 400 ms. Read it only where needed (seek bar, mini-player progress, lyrics, Last Played card).
- Explain changes simply. The owner is still learning Android development.
- After changing code, run `assembleDebug` and fix any errors before finishing.

- Names shown are tidied by `NameCleaner.tidyName` / `nameAndRole` ("'Aakko'" → Aakko, "2. 0" → 2.0, "(Rap) Joe" → Joe + role);
  years only if believable (`Song.validYear`). Files and their tags are never changed.
- Figma plugin helpers live in `tools/figma-plugin/helpers.js` (the scratchpad is cleaned): paste them before a one-off script.

## To do
- Dec 21 2026 fix round: read `docs/dev/2026-12-21-handoff.md` first (root causes found, open decisions), then the full
  request in `docs/dev/2026-12-21-fix-spec.md`.
- MusicBrainz contact for the User-Agent (`MusicBrainz.CONTACT`) — the owner will decide.
- "Up next in notification" (designed, not built yet).
