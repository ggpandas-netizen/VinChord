# VinChord Privacy Policy

**Last Updated:** December 2026

VinChord is designed as a **local-first** music player. Your music library, playback history, playlists, EQ presets, and app settings stay on your device. VinChord contains **no third-party advertising SDKs, no analytics trackers, and no telemetry**.

## 1. Data Stored Locally on Your Device
- Local media metadata, playlists, play counts, and search index (Room SQLite database).
- Equalizer presets, per-route audio profiles, and app preferences (Android DataStore).
- Encrypted credentials for optional self-hosted servers or scrobbling accounts (Android Keystore via `SecretStoreCrypto`).
- Offline crash diagnostics (`OfflineCrashRecorder`) stored strictly on-device unless you manually export or share them.

## 2. Optional Network Requests (What Leaves Your Device)
Network requests are made only for features you enable or trigger:

- **In-App Updates (OTA)**: Checks public release manifests (`stable.json` / `beta.json`) on `https://github.com/ggpandas-netizen/VinChordOTAUpdate` to detect newer signed APKs. No personal identifiers or GitHub tokens are sent.
- **Lyrics Lookups (Optional)**: Sends track title, artist, album, and duration to community lyrics providers (`LRCLIB`, `lrc.red`, `Better Lyrics`, `AMLL TTML DB`) when fetching synced lyrics.
- **Metadata & Cover Art Enrichment (Optional)**: Queries public metadata services (MusicBrainz, Cover Art Archive, Deezer, Apple Music public search) using track/album tags.
- **Audio Fingerprinting (Optional)**: When manually triggered, sends a compact audio fingerprint (not your raw audio file) to identify untagged tracks.
- **Lyrics Translation & Romanization (Optional)**: Uses either on-device Google ML Kit translation models (downloaded once over HTTPS) or an AI API endpoint and key that you explicitly configure.
- **Scrobbling (Optional)**: Sends played track title/artist/timestamp to Last.fm or ListenBrainz only if you sign in and enable scrobbling.
- **Self-Hosted Cloud Servers (Optional)**: Connects directly to your own Navidrome, Subsonic, Jellyfin, or WebDAV server over the URL you configure.

## 3. Permissions Used
- **Media Audio (`READ_MEDIA_AUDIO`)**: Read local audio files for playback.
- **Notifications (`POST_NOTIFICATIONS`)**: Media playback controls and optional update-available notifications.
- **Bluetooth (`BLUETOOTH_CONNECT`)**: Detect connected Bluetooth audio codecs and output routes.
- **Install Packages (`REQUEST_INSTALL_PACKAGES`, direct builds only)**: Hand off verified, user-approved OTA APKs to Android's package installer.

## 4. Contact
Questions or privacy requests: `Vinchord.official@gmail.com`
