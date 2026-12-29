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

## Not done yet

| # | Item | Why it is still open |
|---|------|----------------------|
| 2 | MediaStore / SAF download storage | Needs a runtime test on a device; a blind rewrite of the download path could break saving entirely |
| 4 | Split `YtxTubeApp` (855 lines) | Large mechanical refactor, best done with a compiler in the loop |
| 5 | ViewModel for the player | Same |
| 6 | i18n of 96 hardcoded strings + 20 missing languages | Large, and needs a translation review |
| 8 | More unit tests | Should be written together with the refactors above |
| 10 | Collapse the three mux paths | Needs device testing of downloads |
| 13 | Adaptive session refresh | Touches every YouTube request; needs live testing |
| 14 | Accessibility descriptions | Partially reviewed; only icons that are a control's entire content need a label, the rest are correctly decorative |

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
