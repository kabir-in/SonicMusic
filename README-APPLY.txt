SONIC MUSIC — MILESTONE 1 PATCH

This patch replaces the current static landing screen with:
- Runtime READ_MEDIA_AUDIO / legacy READ_EXTERNAL_STORAGE permission request.
- Local song scanning via Android MediaStore.
- Real song list with title, artist and duration.
- Search by title, artist and album.
- Media3 ExoPlayer queue with play/pause, previous/next and seek controls.
- Refresh action and empty/error states.

The existing repository already has Media3 ExoPlayer and Compose dependencies in app/build.gradle, and the manifest already declares audio read permissions.

APPLY:
Extract this ZIP into the root of the existing SonicMusic repository, preserving the folder structure and replacing MainActivity.kt.

Then run from repository root:
git add app/src/main/java/com/sonic/music/MainActivity.kt
git commit -m "Implement local music scanning and playback"
git push

This is milestone 1 only. Background playback after leaving the app, lock-screen/notification controls, playlists, favorites and persistence are not implemented yet. Verify the GitHub Actions build before installing the next APK.
