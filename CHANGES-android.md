# Android improvement pass — what changed

Branch `improve`, based on `d8c30b4`.

Build status: CI builds this branch on every push (`.github/workflows/build.yml`). Unit tests pass
(35 tests, 6 files). Lint does **not** pass yet: the app has nine real `NewApi`/`WrongConstant`
errors in its own code, and `assembleDebug` is skipped while lint fails, so no APK is attached to
recent runs. The last run that produced an APK was 52437147810, which predates the second pass.
The Android build could not run in the agent sandbox (no emulator, 2-minute command limit), so CI is
the compiler of record.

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
| 4 | Split `YtxTubeApp` (855 lines) | **Not done yet.** Tracked as item 21 of the second-pass list; it is extracted one section per commit with a build after each. |

## Second pass (24 items)

Applied on top of the pass above, in order. Every item is in except the split of
`YtxTubeApp`, which is one section per commit (1 of 6 sections extracted).

| # | Item | Where |
|---|------|-------|
| 1 | Download notification updates with progress instead of sitting at 0% | `DownloadService.kt`, `Downloads.kt` |
| 2 | Downloads reach the public Downloads folder on Android 7 to 9 | `Downloads.kt`, `AndroidManifest.xml` |
| 3 | Every UI key has an Arabic entry; a coverage test fails the build if one goes missing | `I18n.kt`, `TranslationCoverageTest.kt` |
| 4 | Arabic plural forms (zero/one/two/few/many/other) | `I18n.kt` |
| 5 | Live chat polls only while it is on screen, with backoff, and pauses in the background | `LiveChat.kt` |
| 6 | Display mode is chosen per playback instead of pinning the highest refresh rate | `MainActivity.kt` |
| 7 | The WebView for sign-in is created on first use, and the PoToken pre-warm waits until a video has actually played | `YTXTubeApplication.kt`, `SignIn.kt` |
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
| 21 | **Split `YtxTubeApp`**: section 1 done (`AppBackHandlers` in `AppNavigation.kt`, one ordered back-rule set, which also removed a duplicated handler). Sections 2-6 (chrome, mini player, destinations host, overlays, effects) still to extract | `AppNavigation.kt`, `MainActivity.kt` |
| 22 | Lint is hard on branch builds. It currently fails on nine real API-level errors in the app's own code, which are being fixed one by one; warnings get a baseline so they cannot hide an error | `.github/workflows/build.yml` |
| 23 | CI builds an unsigned release through R8 on every push | `.github/workflows/build.yml` |
| 24 | 35 unit tests in 6 files (was 17 in 4): caption formats, SponsorBlock categories, translation coverage, and the existing parsers | `app/src/test/` |

## Build status

CI builds this branch on every push (`.github/workflows/build.yml`): unit tests, lint, then
`assembleDebug`, with the APK uploaded as an artifact. Recent runs stop at lint (see above), so the
debug APK has not been rebuilt since the second pass.

The Android build cannot run in the agent sandbox itself (no emulator, and every shell command is
capped at two minutes, shorter than one `:app:compileDebugKotlin`), so CI is the compiler of record.

A signed release needs the four secrets listed in `.github/workflows/release.yml`:

```
KEYSTORE_FILE=/path/to/release.keystore KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=... \
  ./gradlew :app:assembleRelease
```
