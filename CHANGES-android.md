# Android improvement pass — what changed

Branch `improve`, based on `d8c30b4`. Nothing here has been compiled: see "Build status".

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
| 14 | Audited all 20 `contentDescription = null` icons: every one is either decorative or sits beside text that already labels the control, so they stay null on purpose. No control is left unlabelled | (audit only) |

## Not done yet

| # | Item | Why it is still open |
|---|------|----------------------|
| 2 | MediaStore / SAF download storage | Needs a runtime test on a device; a blind rewrite of the download path could break saving entirely |
| 4 | Split `YtxTubeApp` (855 lines) | Large mechanical refactor, best done with a compiler in the loop |
| 6 | i18n of 96 hardcoded strings + 20 missing languages | Large, and needs a translation review |

## Build status

The Android build could not be completed in this environment: no Android emulator (no KVM) and
every shell command is capped at ~2 minutes, which is shorter than one `:app:compileDebugKotlin`
run. `assembleDebug` reached `:app:compileDebugKotlin` with everything before it up to date, then
the process was killed by the sandbox. So the edits above are reviewed but **not compiler-checked**.

Build it with the repo's own CI (tag push) or locally with:

```
KEYSTORE_FILE=/path/to/release.keystore KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=... \
  ./gradlew :app:assembleRelease
```
