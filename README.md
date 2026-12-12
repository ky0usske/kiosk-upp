# Kiosk — Android music player

A Spotify-inspired, offline-first Android music player starter project for TECNO phones running HiOS 15.

## Included
- Import audio files from device storage using Android's system file picker (no broad storage permission needed).
- Local playback through AndroidX Media3.
- Background playback through a `MediaSessionService` and media notification.
- Playlist/library list with embedded album-art metadata where available.
- Lyrics screen with `.lrc` sidecar-file support (basic timestamped lyric display).

## Build
1. Install Android Studio (Koala or newer) and Android SDK Platform 35.
2. Open this folder in Android Studio.
3. Allow Gradle sync.
4. Run on a TECNO/Android device, or choose **Build > Build APK(s)**.

Package: `com.kiosk.music`
Minimum Android: 8.0 (API 26)
Target Android: 15 (API 35)

## Notes
- This is a source project, not a precompiled APK. An Android SDK/Gradle build environment is required to produce the installable APK.
- HiOS battery management may stop background apps. For uninterrupted playback, allow Kiosk to run in the background / exclude it from battery optimization in HiOS settings.
- Lyrics: place a same-named `.lrc` file beside an imported audio file, or use the Lyrics screen's text field. The initial implementation shows plain/timestamped lyrics; automatic online lyric fetching is not included.
- Artwork is read from the audio file metadata when supported by the device decoder. If no embedded artwork exists, a default cover is shown.

## Similar music discovery (v2 source update)
- Uses the public Deezer catalog API to find the imported track's artist, then gathers top tracks by that artist and related artists.
- Artist metadata is read from the audio file when available.
- Recommendation rows can play the short preview URL supplied by Deezer (typically a 30-second preview); this is not full-track streaming.
- Internet access is required for discovery and previews. Local audio playback remains available offline.
