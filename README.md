# VinChord

**A transparent, tactile local music player for Android:** see exactly what happens to your audio, with word-synced multilingual lyrics, 64-bit DSP & headphone tuning, self-hosted server streaming, and an experimental direct USB DAC path for supported phones.

## Highlights
- **Signal-Path Transparency**: Live inspection of source format, decoder, sample rate, bit depth, DSP bypass state, and active output route.
- **Audiophile Audio Core**: Native C++17 ALAC and 2-stage 64-bit linear-phase DSD (DSD64/128/256) decoders, 64-bit Float DSP pipeline, 31-band parametric EQ + AutoEQ presets, ReplayGain, and BeatWeave AutoMix.
- **Word-Synced Multilingual Lyrics**: Time-synced and word-level karaoke lyrics with on-device ML Kit translation and romanization.
- **120 Hz Tactile Vinyl UI**: GPU-cached stage shadows, Draw-phase blur, Paging 3 + SQLite FTS4 library indexing, and minimal home-screen widgets.
- **Self-Hosted Cloud Streaming**: Navidrome, Subsonic, Jellyfin, and WebDAV support with offline caching.
- **Verified Public OTA Updates**: Stable and Beta channels distributed via signed APKs on `ggpandas-netizen/VinChordOTAUpdate` with byte-size, SHA-256, package ID, and release signing-certificate continuity verification.

## Experimental USB Exclusive Output & Tested Devices
VinChord defaults to **Android Hi-Res** output on USB DACs for maximum stability across all SoCs. **USB Exclusive (Experimental)** is an opt-in *bit-perfect attempt where your phone's USB host supports it*—never a blanket guarantee across all OEM kernels. It is guarded by a persistent `fsync` + `BOOT_COUNT` reboot circuit breaker.

| Phone | SoC | Android / Kernel | USB DAC | Android Hi-Res | USB Exclusive (Experimental) | Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| Realme 11 Pro 5G (`RMX3771`) | MediaTek Dimensity 7050 (`MT6877V`) | Android 14 / 15 | Audiocular D07 (`CX31993`) | Tested (Pass) | Caution (Fixed-Rate 96 kHz recommended) | MediaTek xHCI can restart on mid-session rate switches; PCM-only DAC (use Auto DSD → PCM). |
| *Snapdragon test device* | *Qualcomm Snapdragon* | *Pending* | *Pending* | *Untested* | *Untested* | Submit via **Settings → Audio Routes → Copy Compatibility Report**. |

## Known Issues
- **MediaTek USB Host Controllers**: Some MediaTek kernels can panic/restart during raw `usbdevfs` sample-rate switches. Keep **Android Hi-Res** selected for everyday listening, or enable **Fixed-Rate Lock (96 kHz)** + Developer Options → *Disable USB audio routing* when testing Experimental USB Exclusive.

## Building from Source
- Requires **Android Studio / JDK 17**, **Android SDK 37 (37.1)**, **NDK + CMake** (arm64-v8a), and **Gradle 9.9.4**.
- Run unit tests: `./gradlew testDebugUnitTest`
- Build signed Release APK: configure `VINCHORD_KEYSTORE_PATH`, `VINCHORD_KEYSTORE_PASSWORD`, `VINCHORD_KEY_ALIAS`, and `VINCHORD_KEY_PASSWORD`, then run `./gradlew assembleRelease`.

## License & Privacy
- Proprietary software — see [`LICENSE`](LICENSE).
- Local-first privacy policy — see [`PRIVACY.md`](PRIVACY.md).
- Third-party open-source attributions are available in-app under **Settings → About & Support → Legal, Privacy & Notices**.
