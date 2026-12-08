SONIC MUSIC — UI + PLAYER UPGRADE PATCH

Included:
- Replaces MainActivity.kt with a red/black Sonic visual identity.
- Adds the exact supplied Sonic logo as drawable-nodpi/sonic_logo.png.
- Adds persistent Light/Dark theme switching.
- Adds Tracks, Playlists (Favourites), Albums, Artists and Folders tabs.
- Adds search, shuffle, sorting, per-track overflow menu and album artwork.
- Adds mini-player and expanded Now Playing screen.
- Creates a Media3 MediaSession so standard Bluetooth media play/pause/next/previous commands can reach the player.

Apply in Termux from the existing repository:
unzip -o /sdcard/Download/SonicMusic-UI-Upgrade.zip -d ~/SonicMusic
cd ~/SonicMusic
git add app/src/main/java/com/sonic/music/MainActivity.kt app/src/main/res/drawable-nodpi/sonic_logo.png
git commit -m "Upgrade Sonic Music UI and media controls"
git push

Then check GitHub Actions for the APK build.

Notes:
- app/build.gradle already includes androidx.media3:media3-session:1.8.0, so no dependency edit is required.
- Earbud gesture remapping (for example, single vs double vs long press) is controlled by each earbud's firmware/companion app and is not universally configurable by a music app. Sonic handles standard Android media-session commands.
- This patch has not been built on an Android SDK in this environment. Run the GitHub Actions build and share any failure log before installing.
