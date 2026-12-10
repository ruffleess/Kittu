# Kittu

A YouTube Music client for Android built with Kotlin, Jetpack Compose and Material You 3. It streams like the official app, downloads like a music archiver, and needs no Google Play Services.

Kittu is inspired by [umihi-music](https://github.com/ilianoKokoro/umihi-music). umihi is great at downloading songs; Kittu aims to be a full player as well: a real home feed, searching for albums and artists, artist pages, and playing anything, not only playlists.

## Features

### Listening
- Home feed, search with suggestions and filters for songs, videos, albums, artists and playlists
- Album, artist and playlist pages
- Background playback through Media3 with notification and lock screen controls
- Endless radio, shuffle and repeat
- Drag songs to reorder the queue. Songs you add go after your own songs and before the autoplay songs, which are shown below a separator and join your queue as they start playing
- Time synced lyrics from [LRCLIB](https://lrclib.net) that follow the song and let you tap a line to jump to it, with YouTube Music's own lyrics as a fallback
- Smooth song transitions: the silence at the end and start of songs is skipped so the next one starts right away, while quiet parts in the middle are left alone
- Listening statistics for the last week, month, year or all time: total time, plays, top songs and artists, streaks, a daily chart and the hours you listen most. Kept only on your device
- Song comments, likes and dislikes (a broken heart), and sharing as clean `youtu.be`, YouTube or YouTube Music links, or YouTube Music's tracked link if you prefer
- Player colors are picked from the album art. Dark mode always stays dark, and light mode only turns dark for very dark art
- Tap the album art to pause, swipe it to skip, long press it to turn it into a full height background
- Shows the actual stream for the first 40 seconds of every song, for example 48 kHz · OPUS · 160 kbps
- The playing song is always loaded first and in full, then a chosen number of upcoming songs is preloaded by a chosen amount
- Foldables and tablets show two screens side by side. Switching tabs replaces the half you last touched, and picking the tab shown in the other half swaps them. The player opens in one half with lyrics, the queue or comments in the other
- Optional audio offload: decoding is handed to the device's dedicated low-power audio hardware when it supports the format

### Your account, without Google Play Services
- Sign in to YouTube Music for your personal home feed, liked songs, playlists, albums, subscribed artists and history
- Likes, saved albums and playlists, subscriptions and "add to playlist" sync back to your account
- Sign-in happens in a private web view. The session is kept only in Kittu's own no-backup storage and is **never** added to Android's account settings
- Optional: send your listening activity to Google so your YouTube Music history, recommendations and year-end Recap include what you play in Kittu. Off by default

### Downloads
- Pick the exact stream, for example Opus 160 kbps · 48 kHz · stereo or AAC-LC 128 kbps · 44.1 kHz, or have Kittu ask for every song and show what is actually available
- Audio is never re-encoded. Opus is repackaged into a standard `.opus` (Ogg) file, bit-for-bit identical to what YouTube serves
- Opus files are tagged with title, artists, album, album artist, track number, year and embedded cover art
- Choose any download folder, including SD cards and synced folders
- Media server friendly folder layouts, with `cover.jpg` written next to each album:

```
Music/
└── Daft Punk/
    └── Discovery/
        ├── cover.jpg
        ├── 01 - One More Time.opus
        └── 02 - Aerodynamic.opus
```

This `Artist/Album/NN - Title` layout is what Jellyfin, Plex and Kodi expect, so the folder can be copied straight onto a server.

YouTube Music does not offer lossless audio, so there is no FLAC to download. Kittu saves the original stream rather than pretending otherwise with an upscaled file.

### Smart downloads
Kittu can keep the music you actually listen to available offline:
- Download a song after you have played it a chosen number of times
- Download songs when you like them
- Download saved albums and playlists and keep them in sync
- Wi-Fi only, a storage limit (the least recently played smart downloads make room first) and automatic removal of smart downloads you have not played for a while
- Songs you downloaded yourself are never removed automatically

### Privacy
- No Google Play Services, no proprietary libraries, no analytics or trackers
- Your library, play counts and history stay on the device unless you choose to sync them

## Building

Requirements: JDK 17 or newer and the Android SDK with platform 37.2.

```
./gradlew assembleDebug
```

### Signed release builds

Create `keystore.properties` in the project root:

```
storeFile=signing/release.jks
storePassword=...
keyAlias=kittu
keyPassword=...
```

Then run:

```
./gradlew assembleRelease
```

The signed APK is written to `app/build/outputs/apk/release/`. Without `keystore.properties` the release build is unsigned, which is what F-Droid expects.

## Credits

- Inspired by [umihi-music](https://github.com/ilianoKokoro/umihi-music)
- Audio stream extraction by [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor)

## License

Kittu is free software released under the [GNU General Public License v3.0 or later](LICENSE).

Kittu is not affiliated with, endorsed by or sponsored by YouTube or Google.
