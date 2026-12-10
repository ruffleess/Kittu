# Lyre

A lightweight YouTube Music client for Android built with Kotlin, Jetpack Compose and Material You 3.

- No Google Play Services, no Google account, no proprietary dependencies
- No analytics or tracking
- Library and history stay on the device

## Features

- Home feed, search with suggestions and filters
- Album, artist and playlist pages
- Background playback through Media3 with notification controls
- Endless radio, queue editing, shuffle and repeat
- Lyrics
- Liked songs, saved albums, artists and playlists, listening history
- Material You dynamic color, light and dark themes, pure black mode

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
keyAlias=lyre
keyPassword=...
```

Then run:

```
./gradlew assembleRelease
```

The signed APK is written to `app/build/outputs/apk/release/`. Without `keystore.properties` the release build is produced unsigned, which is what F-Droid expects.

## Credits

Audio stream extraction is provided by [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor).

## License

Lyre is free software released under the [GNU General Public License v3.0 or later](LICENSE).

Lyre is not affiliated with, endorsed by or sponsored by YouTube or Google.
