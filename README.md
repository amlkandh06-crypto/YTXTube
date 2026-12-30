<div align="center">

# RawaTube

<br/>

**A lightweight YouTube and YouTube Music client with a modern Liquid Glass UI, ad-free playback,
endless personalised Shorts, synced lyrics, and high-quality downloads.**

[![License: GPL-3.0](https://img.shields.io/badge/License-GPLv3-blue.svg?style=flat-square)](LICENSE)

</div>

## What it is

An Android client for YouTube and YouTube Music: a home feed, Shorts, music with lyrics, a player
with picture-in-picture, SponsorBlock skipping, live chat, comments, and downloads that keep working
offline.

## Building

```
./gradlew :app:assembleDebug
```

The build needs JDK 21 and the Android SDK. A signed release needs the four values listed in
`.github/workflows/release.yml` (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
`KEY_PASSWORD`); without them the release build stops instead of falling back to a debug key.

## Tests and checks

```
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./tools/newapi-check.sh            # API-level guard check on the current diff
```

CI runs the same three on every push, then builds a debug APK and an unsigned release through R8.

## Licence

GPL-3.0. See [LICENSE](LICENSE).

This is a modified version of YTXTube by Koustubh Gaikwad
(https://github.com/Koustubh12345/YTXTube). Neither the upstream source files nor these
carry per-file copyright headers, so the attribution is in [NOTICE](NOTICE): it names the
original project, its author, and the date these changes started. The full record of what
changed is the git history of this repository.
