<div align="center">

<img src="assets/vinchord-showcase.png" alt="VinChord app showcase" width="100%" />

</div>

<div align="center">

# VinChord

### A music player built around the listening experience.

An offline-first Android music player combining a tactile vinyl-inspired interface with a deeply configurable audio playback system.

[Repository](https://github.com/ggpandas-netizen/VinChord) · [Build workflow](https://github.com/ggpandas-netizen/VinChord/actions/workflows/build-apk.yml)

</div>

---

## Overview

VinChord is an Android music player designed for listeners who care about both the experience of using a music player and the signal path behind the music. Its interface takes inspiration from physical records, sleeves and turntables, while its playback stack is organized around dedicated audio, DSP, output and library components.

The project is developed as an offline-first player: local music remains the primary library, with optional remote-library connections for people who keep their collections on a home server or cloud-compatible service.

## Features

### Playback and audio

- **Dedicated playback engine** with a playback controller, orchestration layer and output-policy handling.
- **High-resolution audio support**, with format and stream information surfaced through audio-quality metadata.
- **USB DAC integration** with device discovery, USB Audio Class descriptor parsing, output monitoring and controlled driver hand-off.
- **Bit-perfect verification tools** to inspect whether the active playback path meets the conditions required for bit-perfect output. Actual results depend on the Android device, DAC, source file and active processing.
- **PCM processing and resampling**, including a polyphase FIR resampler and output-format negotiation for differing source and device capabilities.
- **DSD and ALAC decoding/rendering components** in the audio stack.
- **Gapless playback** coordination for transitions between consecutive tracks.
- **ReplayGain support** and configurable DSP processing.
- **Equalizer Studio** with preset handling, an AutoEQ catalogue and preset import/export support.
- **Device compatibility policies** to adapt output behavior to different Android audio implementations and hardware.

### AutoMix and transitions

- **Dual-deck blend architecture** for overlapping tracks and DJ-style transitions.
- **AutoMix analysis components** for track-aware blend decisions and transition shaping.
- **Crossfade controls** with configurable transition behavior.
- **Blend processing and bass-swap components** designed to manage low-frequency energy during transitions.

AutoMix is an evolving part of the project. Transition quality and analysis behavior can vary by track and build; it should not be interpreted as a guarantee of professional DJ beatmatching.

### Music library

- Local music scanning and library organization.
- Artist, genre, album and track views.
- Embedded metadata and artwork reading, with metadata editing support.
- Audio identity and quality classification for library-level format information.
- CUE sheet parsing.
- Playlist management and portable playlist/backup codecs.
- Local listening analytics, including listening activity and playback statistics.

### Lyrics

- Synchronized LRC parsing and timed lyric presentation.
- Audio-fingerprint components for identifying tracks when metadata lookup is not enough.
- Lyrics motion and translation support components.

Lyrics availability depends on the configured provider, network access and provider-side coverage.

### Remote libraries

VinChord includes a remote-library layer for connecting to self-hosted music collections and compatible services.

- Subsonic-compatible servers, including services such as **Navidrome**.
- **Jellyfin** library integration.
- **WebDAV** connections.
- Cloud music management and an offline cache layer for supported remote content.

Remote playback requires a reachable server and valid connection details. Offline availability depends on what has been cached locally.

### Interface and Android integration

- Vinyl-inspired player with animated record artwork and a physical-turntable visual language.
- Library, search, playlist, lyrics, profile and settings surfaces.
- Mini-player and playback-service integration.
- Android media-session support for system playback controls.
- Notification, lock-screen and headset/Bluetooth playback controls through the Android playback service.
- Home-screen playback widgets.
- Listening profile and local playback statistics.
- Custom motion, transitions and reusable visual components.

---

## Technical architecture

The Android application is written in **Kotlin** and uses **Gradle Kotlin DSL** build files. The app source is organized by responsibility under `app/src/main/java/com/vinchord/player/`.

| Layer / package | Responsibility |
|---|---|
| `audio/` | Audio intelligence, device compatibility, decoders, output drivers, DSP, PCM processing, playback orchestration, USB audio and bit-perfect verification |
| `playback/` | Playback controller and service, native audio engine, output policy, dual-deck blending, equalizer, ReplayGain and media-library callbacks |
| `library/` | Local scanning, artwork, audio tags, metadata enrichment, CUE sheets, playlist portability and audio identity |
| `lyrics/` | Lyrics repository, LRC parsing, fingerprint recognition, translation and lyric animation |
| `cloud/` | Remote music models, server clients, cloud library management and offline cache |
| `data/` | Local persistence, entities, DAO and preferences repository |
| `analytics/` | Local listening analytics and playback statistics |
| `ui/` | App navigation and the home, player, library, lyrics, playlist, profile, settings and EQ interfaces |
| `widget/` | Android home-screen widget updates |

### Audio path

The playback system is separated into stages rather than treating audio output as a single player call:

1. **Source and metadata** — inspect the selected track and its audio characteristics.
2. **Decode** — produce audio data through the available decoder path.
3. **Processing** — apply enabled DSP, equalization and gain handling.
4. **Format and device negotiation** — resolve a compatible output format and route.
5. **Output** — send audio through the selected Android or USB output path.
6. **Verification and monitoring** — expose output state and bit-perfect verification information where supported.

The exact signal path depends on the selected output, device capabilities and enabled processing. DSP, resampling or gain changes can intentionally alter the original sample stream, so bit-perfect operation is conditional rather than universal.

### AutoMix path

AutoMix is implemented as a separate blending subsystem. Its code is grouped around audio intelligence, native DJ analysis, blend models, bass-swap filtering and a dual-deck playback bridge. This keeps transition analysis and mixing behavior distinct from the core single-track playback responsibilities.

### Persistence and remote access

Local data access is separated into entities, DAO and repository classes. Remote services are represented through dedicated clients and a cloud music manager, with an offline-cache component to support supported cached content.

---

## Build from source

The repository currently stores complete Android project snapshots as ZIP files under `incoming/`. The GitHub Actions workflow extracts the selected snapshot, locates the Gradle project and builds the APKs.

### Automated APK build

1. Upload a complete Android project ZIP into `incoming/`.
2. Commit the ZIP to the `main` branch. A push that adds or updates exactly one ZIP under `incoming/` triggers the build.
3. Or open **Actions → Build VinChord APK → Run workflow** and provide the ZIP path.
4. Download the APK artifacts from the completed workflow run.

The workflow currently:

- Runs on `ubuntu-latest`.
- Sets up **Temurin Java 17** and **Gradle 8.11.1**.
- Extracts the selected source archive and locates `settings.gradle.kts`.
- Reads `versionCode` and `versionName` from `app/build.gradle.kts`.
- Builds `assembleDebug` and `assembleRelease`.
- Uploads APK artifacts with a 30-day retention period.
- Uploads build diagnostics even when the build fails.

### Versioning

Every new Android build must use a strictly higher `versionCode`. Update `versionName` as well so that builds are easy to identify.

The workflow checks both the legacy `vinylisen-build-*` tags and the current `vinchord-build-*` tags. This preserves the previous build history and prevents an older or duplicate version code from being accepted after the rename. Successful VinChord builds receive a `vinchord-build-<versionCode>` tag.

Do not use ZIP filenames or upload timestamps as the version authority; the Android version fields inside the source project are authoritative.

### Build outputs and signing

- The debug APK is built with the project's debug configuration.
- The release APK generated by this workflow is **unsigned**.
- A production Play Store release requires a secure signing configuration. Keep keystores and passwords out of the repository and source ZIPs; use protected GitHub secrets when signing is configured.
- APK artifacts are temporary workflow outputs, not permanent release assets.

### Local Android build

After extracting a source ZIP, open the extracted project in Android Studio or use its Gradle wrapper:

```bash
./gradlew assembleDebug
./gradlew assembleRelease
```

The workflow uses Java 17 and Gradle 8.11.1. Use the Gradle wrapper and Android SDK configuration supplied by the source snapshot when building locally.

---

## Project status

VinChord is actively evolving. Some advanced audio, AutoMix, remote-library and device-specific capabilities depend on the current source snapshot, Android version, connected hardware and service configuration. Treat feature descriptions as implementation scope, not a promise that every feature works identically on every device.

## Screenshots

The interface gallery will be added once current screenshots of the main player, library, lyrics, EQ and settings screens are available.

## Developer

**PandaPlayz**

- GitHub: [@ggpandas-netizen](https://github.com/ggpandas-netizen)

---

<div align="center">

**VinChord** · Built for the love of listening.

</div>
