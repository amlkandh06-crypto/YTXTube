# Android improvement pass — what changed

Branch `improve`, based on `d8c30b4`.

Build status: CI builds this branch on every push (`.github/workflows/build.yml`). The first fully
green run was `cc74646` (run 52445773895): 35 unit tests, hard lint, `assembleDebug`, and the
unsigned release build through R8 all passed, with the debug APK attached. Lint only got there after
the app's own 95 error-level issues were fixed in source; no check is disabled and there is no lint
baseline file.
The Android build could not run in the agent sandbox (no emulator, 2-minute command limit), so CI is
the compiler of record. Nothing here was run on a device: no screenshot, no D-pad or PiP check.

## Done in this pass

| # | Item | Files |
|---|------|-------|
| 1 | Signing key removed from the repository; release signing comes from env/secrets and fails loudly when absent | `app/release.keystore` (deleted), `app/build.gradle.kts`, `.gitignore`, `.github/workflows/release.yml` |
| 3 | Update APK verified against the `sha256` digest GitHub publishes before the installer is opened | `Updates.kt` |
| 7 | Unit tests and lint now run in CI before the release build | `.github/workflows/release.yml` |
| 9 | Six unreferenced composables deleted | `MainActivity.kt`, `Screens.kt`, `SignIn.kt`, `SpeedPanel.kt` |
| 11 | Blocking `Thread.sleep` retry removed from the OkHttp interceptor | `Net.kt` |
| 12 | Request body hl/gl set through `JSONObject` instead of text replacement | `Net.kt` |
| 15 | `localeConfig` declared; stream cache capped at 40 entries | `AndroidManifest.xml`, `res/xml/locales_config.xml`, `YouTube.kt` |
| 16 | `WRITE_EXTERNAL_STORAGE` declared for API <= 28 only | `AndroidManifest.xml` |
| 17 | `onTimeout` on the dataSync service pauses the queue instead of dying silently | `DownloadService.kt` |
| 5 | `PlayerState` now lives in a `PlayerViewModel`, so rotation no longer rebuilds it under a live MediaController | `PlayerState.kt`, `app/build.gradle.kts` |
| 8 | 10 new unit tests for quality tiers, thumbnail URLs, version comparison and Shorts detection | `app/src/test/.../QualityAndUrlTest.kt` |
| 10 | One mux entry point (`muxInto`); the duplicated fallback path removed. The two muxers stay because they do different jobs (Media3 faststart for MP4, platform muxer for WebM) | `Downloads.kt` |
| 13 | Session config refreshes hourly (was 6-hourly) and a 200 response with no YouTube payload now counts as a rotted session and triggers the same refresh-and-retry | `Account.kt` |
| 6 | 73 hardcoded English strings now go through `I18n.t(key, english)` (69 keys, English fallback), and the language picker only lists languages that really have a dictionary | `Comments.kt`, `DownloadsUi.kt`, `LiveChat.kt`, `MainActivity.kt`, `MusicScreen.kt`, `PlayerSheets.kt`, `PlayerUi.kt`, `Screens.kt`, `SettingsScreen.kt`, `Sheets.kt`, `ShortsScreen.kt`, `SignIn.kt`, `SpeedPanel.kt`, `UiKit.kt`, `Updates.kt`, `VideoView.kt`, `LanguageSettings.kt` |
| 14 | Audited all 20 `contentDescription = null` icons: every one is either decorative or sits beside text that already labels the control, so they stay null on purpose. No control is left unlabelled | (audit only) |

## Not done yet

| # | Item | Why it is still open |
|---|------|----------------------|
| 4 | Split `RawaTubeApp` (855 lines) | **Not done yet.** Tracked as item 21 of the second-pass list; it is extracted one section per commit with a build after each. |

## Second pass (24 items)

Applied on top of the pass above, in order. Every item is in except the split of
`RawaTubeApp`, which is one section per commit (1 of 6 sections extracted).

| # | Item | Where |
|---|------|-------|
| 1 | Download notification updates with progress instead of sitting at 0% | `DownloadService.kt`, `Downloads.kt` |
| 2 | Downloads reach the public Downloads folder on Android 7 to 9 | `Downloads.kt`, `AndroidManifest.xml` |
| 3 | Every UI key has an Arabic entry; a coverage test fails the build if one goes missing | `I18n.kt`, `TranslationCoverageTest.kt` |
| 4 | Arabic plural forms (zero/one/two/few/many/other) | `I18n.kt` |
| 5 | Live chat polls only while it is on screen, with backoff, and pauses in the background | `LiveChat.kt` |
| 6 | Display mode is chosen per playback instead of pinning the highest refresh rate | `MainActivity.kt` |
| 7 | The WebView for sign-in is created on first use, and the PoToken pre-warm waits until a video has actually played | `RawaTubeApplication.kt`, `SignIn.kt` |
| 8 | Cancelling an update download really cancels it | `Updates.kt` |
| 9 | A missing or mismatched update checksum is reported, never skipped | `Updates.kt` |
| 10 | The SponsorBlock cache is bounded | `SponsorBlock.kt` |
| 11 | One network request per account on launch, not one per account per screen | `Account.kt` |
| 12 | `Account` owns one `SupervisorJob` scope; the Keystore key is resolved once and cached; the account snapshot is encrypted and written off the main thread | `Account.kt`, `SecureStore.kt` |
| 13 | The player's 72dp blur is cheaper and respects the glass-quality setting | `PlayerUi.kt` |
| 14 | The notification permission is asked when playback first needs it, not at launch | `MainActivity.kt` |
| 15 | 26 icon-sized controls keep their drawn size but reserve a 48dp touch area | `Comments.kt`, `LiveChat.kt`, `PlayerUi.kt`, `PlayerSheets.kt`, `Screens.kt`, `SettingsScreen.kt`, `Sheets.kt`, `ShortsScreen.kt`, `SignIn.kt`, `UiKit.kt`, `Updates.kt` |
| 16 | The download notification has a pause action and a translated channel name | `DownloadService.kt` |
| 17 | The publish path is no longer truncated on API < 29 | `Downloads.kt` |
| 18 | A downloaded file's id is recorded when the download finishes, so restore reads the index and only falls back to the file name | `Downloads.kt` |
| 19 | The `!!` in the download sheet is gone | `DownloadsUi.kt` |
| 20 | HDR output is restored from the saved setting instead of forced | `MainActivity.kt` |
| 21 | **Split `RawaTubeApp`**: section 1 done (`AppBackHandlers` in `AppNavigation.kt`, one ordered back-rule set, which also removed a duplicated handler). Sections 2-6 (chrome, mini player, destinations host, overlays, effects) still to extract | `AppNavigation.kt`, `MainActivity.kt` |
| 22 | Lint is hard on branch builds. It currently fails on nine real API-level errors in the app's own code, which are being fixed one by one; warnings get a baseline so they cannot hide an error | `.github/workflows/build.yml` |
| 23 | CI builds an unsigned release through R8 on every push | `.github/workflows/build.yml` |
| 24 | 35 unit tests in 6 files (was 17 in 4): caption formats, SponsorBlock categories, translation coverage, and the existing parsers | `app/src/test/` |

## Build status

CI builds this branch on every push (`.github/workflows/build.yml`): unit tests, hard lint, then
`assembleDebug` and an unsigned release build through R8, with the debug APK uploaded as the
`RawaTube-debug` artifact.

What hard lint needed, all fixed in source rather than suppressed:

- 8 `NewApi` guards: picture-in-picture behind API 26, `RuntimeShader` behind API 33, `display`
  behind API 30 with `windowManager.defaultDisplay` below it, `parameterTypes.size` instead of the
  API 26 `parameterCount`, and the colour-mode reset behind API 26.
- `WrongConstant` at both muxer sample sites: `MediaExtractor` flags are now mapped to
  `MediaCodec.BUFFER_FLAG_KEY_FRAME` instead of being passed through.
- `ContextCastToActivity`: the host activity comes from `LocalActivity`, not a cast of the context.
- 88 `UnsafeOptInUsageError`: media3's `@UnstableApi` is opted into per file, on the five files that
  use the transformer and muxer directly.

`tools/newapi-check.sh <rev>` re-checks any commit's diff for API calls that lack a version guard,
so this class of breakage is caught before a push instead of by CI.

The Android build cannot run in the agent sandbox itself (no emulator, and every shell command is
capped at two minutes, shorter than one `:app:compileDebugKotlin`), so CI is the compiler of record.

A signed release needs the four secrets listed in `.github/workflows/release.yml`:

```
KEYSTORE_FILE=/path/to/release.keystore KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=... \
  ./gradlew :app:assembleRelease
```

## Name and icon

The app is **RawaTube** now: `app_name`, the 41 translated strings in `LanguageSettings.kt`, the
settings and update screens, and the download folder (`RawaTube Downloads`). The package id stays
`com.rawatube.app`, and `Downloads.migrateLegacyFolder()` moves a user's existing downloads
out of the old folder on first launch, so nothing is lost. The old folder name is the one
string kept on purpose.
`YTXTube Downloads` folder, so downloads made before the rename stay in the list. Log tags, the
GitHub repo URL, the `User-Agent` and the updater's asset name were deliberately left as they were.

The launcher icon is the R with the play triangle in its counter: PNG mipmaps from mdpi to xxxhdpi,
an adaptive icon with background `#1D3A3E`, a dedicated alpha-only monochrome layer for Android 13
themed icons, and `roundIcon` pointing at `ic_launcher_round`. The `play-store-512.png` is kept for
the store listing.
