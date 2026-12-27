# MusicZ: guide for coding agents

Offline Android music player. Kotlin, Jetpack Compose (Material 3), Media3, Room, WorkManager.
Goal: feels like YouTube Music, with its own name, logo and mint colours. Personal project: no ads.

## Commands (from the repo root)

| What | Command |
|---|---|
| All checks, short output | `./check.sh` |
| Same, then free the memory | `./check.sh stop` |
| Fast compile check | `cd App && ./gradlew :app:compileDebugKotlin -q` |
| One test class | `cd App && ./gradlew :app:testDebugUnitTest --tests '*HomeFeedTest' -q` |
| Install on a phone or emulator | `adb install -r App/app/build/outputs/apk/debug/app-debug.apk` |

Needs Java 17 or newer and Android SDK 34, with `sdk.dir=/path/to/Sdk` in `App/local.properties`.

## Map (`App/app/src/main/kotlin/com/cybai/musicplayer/`)

| Folder | Holds | Start with |
|---|---|---|
| `data/` | Tables, queries, migrations, file scan, artists and albums | `Entities.kt`, `LibraryScanner.kt`, `LibraryIndex.kt` |
| `playback/` | Player service (owns queue, shuffle, volume, sleep timer, history), its settings and the UI's controller | `PlaybackService.kt`, `MusicController.kt`, `PlaybackSettings.kt` |
| `recommend/` | Home sections and radio. Pure Kotlin | `Recommender.kt`, `HomeFeed.kt` |
| `mood/` | Moods from words and sound | `MoodAnalysis.kt`, `MoodLexicon.kt` |
| `worker/` | Adding a song from a link, tags and cover inside the file | `DownloadWorker.kt`, `Embedding.kt`, `Id3Names.kt` |
| `ui/` | App shell, tabs and pages, view model | `MainScaffold.kt`, `Navigation.kt`, `AppActions.kt` |
| `ui/screens/`, `ui/player/`, `ui/components/` | Screens, player, shared parts | `SongComponents.kt` |

Data flow: screen -> `MainViewModel` or `MusicController` -> database or `PlaybackService` -> flows back to the screen.

## Rules

1. **Never lose user data.** A table change needs a higher `version`, a `Migration`, and a case in `MigrationTest`.
   Never widen `fallbackToDestructiveMigration`. The scan hides songs whose file is missing; only the user deletes.
2. Queries that show songs filter `isAvailable = 1`. Use `getEverySong()` only when hidden songs matter.
   Delete songs and playlists only with `removeSong` and `removePlaylist` (`data/Removal.kt`).
3. Screens open pages, song menus and messages through `AppActions`. A larger screen gets its own view model.
4. Reuse `SongRow`, `SongArtwork`, `songSubtitle`, `formatDuration`. Covers come from `song.artwork`. Colours and text styles come from `MaterialTheme`.
5. Every button works, has a 48dp target, and icon-only buttons have a `contentDescription`.
6. Put logic in plain Kotlin classes and test it. Bug fix: write the failing test first.
7. Do not push, open pull requests or release without the owner's approval.
8. Change the download feature only when the owner asks. Nothing that gets around DRM, paywalls or ads.

## Common mistakes

- Reading `currentPosition` high in a screen redraws all of it twice a second. Read it in the smallest part.
- Queue items: the same song can be queued twice. Use `MediaItem.queueId` as list key, not `mediaId`.
- Changing the queue inside a `Player.Listener` callback breaks the session. Use `serviceScope.launch { }`.
- `return@Column` inside a composable crashes. Use if/else.
- Never set `player.volume` directly: Even volume and the sleep timer share it. Use `applyVolume()`.
- Covers on the phone are saved only through `CoverStore`; `removeSong` deletes them.
- File paths need `Uri.fromFile`; plain strings break on `#` and `%`.
- Home must not move while music plays: keep recomputing rules inside `HomeFeed`.
- Room tests use Robolectric with `application = Application::class`, or yt-dlp starts in the test.
- Machine limits: one emulator at a time, and stop it and Gradle when finished.

## Known gaps

- After a song's title or moods are edited, Home can reorder once: `HomeFeed` starts over while that song is analysed.
- `MoodLexicon` knows few Bisaya words, so those songs lean on sound analysis.
- On Android 12+ the service may stop after it skips a missing file in the background. Needs a real phone to confirm.
- A livestream link never finishes downloading, and there is no cancel button yet.
