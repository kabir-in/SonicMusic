# Sonic Music

Sonic Music is a clean, offline-first Android music player designed for browsing and playing audio files stored directly on your device.

## Purpose

Sonic Music focuses on fast local music discovery, organized library navigation, and smooth background audio playback without ads or unnecessary clutter.

## Features

- **Personal Music Library**: Automatically scans device audio via `MediaStore` and supports sorting by title, artist, duration, or recently added.
- **Playlists & Favourites**: Built-in Favourites collection plus persistent custom playlists (create, rename, delete, add, and remove tracks).
- **Albums, Artists & Folders**: Browse tracks by album, artist, flat folder list, or hierarchical folder tree with breadcrumbs.
- **Music Search**: Instant filtering across track titles, artists, albums, and folder paths.
- **Playback Queue & Shuffle**: View, reorder, jump to, or clear items in the active queue, plus Play Next, Add to Queue, Shuffle, and Repeat (Off / All / One) modes.
- **Now Playing & Background Playback**: Full-screen player with embedded artwork, minimal seekable progress bar, and persistent Media3 `MediaSessionService` background playback with system media notification controls.
- **Song Details, Editing & Deletion**: Inspect track metadata (title, artist, album, duration, folder, file path, size, format, bitrate, and sample rate), edit track metadata persistently, and permanently delete audio files with two-stage confirmation.
- **Light & Dark Themes**: Persistent light and dark color themes.

## Technology Stack

- **Language**: Kotlin
- **UI**: Jetpack Compose & Material 3
- **Media Playback**: AndroidX Media3 (`media3-exoplayer`, `media3-session`, `media3-ui`)
- **Architecture**: MVVM (`AndroidViewModel`, `StateFlow`, `SharedPreferences` persistence)
- **Testing**: JUnit 4 & Robolectric

## Build Requirements

- Android Gradle Plugin `8.13.2`
- Gradle `8.13`
- Kotlin `2.2.20`
- JDK `17` (or compatible)
- Android SDK Platform `36` (`minSdk 23`, `targetSdk 35`)

## Installation & Build Instructions

1. Clone the repository:
   ```bash
   git clone https://github.com/kabir-in/SonicMusic.git
   cd SonicMusic
   ```
2. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
3. Run unit tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
4. The generated debug APK is located at:
   ```
   app/build/outputs/apk/debug/app-debug.apk
   ```
