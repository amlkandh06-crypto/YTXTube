# Android improvement pass — what changed

Branch `improve`, based on `d8c30b4`.

Build status: CI builds this branch on every push (`.github/workflows/build.yml`). As of the last
run the unit tests (27), lint and `assembleDebug` all pass and the debug APK is attached to the run.
The Android build could not run in the agent sandbox (no emulator, 2-minute command limit), so the
first real compile happens in CI.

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

## Build status

CI builds this branch on every push (`.github/workflows/build.yml`): unit tests, lint, then
`assembleDebug`, with the APK uploaded as an artifact. The last run on this branch was green
(27 tests, lint clean, APK built).

The Android build cannot run in the agent sandbox itself (no emulator, and every shell command is
capped at two minutes, shorter than one `:app:compileDebugKotlin`), so CI is the compiler of record.

A signed release needs the four secrets listed in `.github/workflows/release.yml`:

```
KEYSTORE_FILE=/path/to/release.keystore KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=... \
  ./gradlew :app:assembleRelease
```
