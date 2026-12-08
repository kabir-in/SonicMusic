package com.sonic.music

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.sonic.music.data.LibraryRepository
import com.sonic.music.data.PreferencesRepository
import com.sonic.music.model.LibraryTab
import com.sonic.music.model.Song
import com.sonic.music.model.SonicRepeatMode
import com.sonic.music.model.SortMode
import com.sonic.music.playback.MediaItemMapper
import com.sonic.music.playback.SonicPlaybackService
import com.sonic.music.ui.SonicMusicViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SonicMusicRobolectricTest {

    private lateinit var app: Application
    private lateinit var prefs: PreferencesRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("sonic_settings", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = PreferencesRepository(app)
    }

    @Test
    fun `app name and playback service manifest configuration are valid`() {
        assertEquals("Sonic Music", app.getString(R.string.app_name))

        val serviceInfo = app.packageManager.getServiceInfo(
            ComponentName(app, SonicPlaybackService::class.java),
            PackageManager.GET_META_DATA
        )
        assertNotNull(serviceInfo)
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            serviceInfo.foregroundServiceType
        )
    }

    @Test
    fun `preferences persist theme favorites playlists sort shuffle and repeat`() {
        assertTrue(prefs.isDarkTheme())
        prefs.setDarkTheme(false)
        assertFalse(prefs.isDarkTheme())

        val favAfterAdd = prefs.toggleFavorite(42L)
        assertTrue(favAfterAdd.contains(42L))
        assertTrue(prefs.getFavorites().contains(42L))

        val created = prefs.createPlaylist("Workout", listOf(10L, 20L)).getOrThrow()
        assertEquals("Workout", created.name)
        assertEquals(listOf(10L, 20L), created.songIds)

        val duplicate = prefs.createPlaylist("workout")
        assertTrue(duplicate.isFailure)

        val (_, addedNew) = prefs.addSongToPlaylist(created.id, 30L)
        assertTrue(addedNew)
        val (_, addedDup) = prefs.addSongToPlaylist(created.id, 30L)
        assertFalse(addedDup)

        prefs.renamePlaylist(created.id, "Gym Mix").getOrThrow()
        assertEquals("Gym Mix", prefs.getPlaylists().first().name)

        prefs.removeSongFromPlaylist(created.id, 20L)
        assertEquals(listOf(10L, 30L), prefs.getPlaylists().first().songIds)

        prefs.setSortMode(SortMode.DURATION)
        prefs.setShuffleEnabled(true)
        prefs.setRepeatMode(SonicRepeatMode.ONE)
        prefs.setFolderTreeMode(true)

        val freshPrefs = PreferencesRepository(app)
        assertEquals(SortMode.DURATION, freshPrefs.getSortMode())
        assertTrue(freshPrefs.isShuffleEnabled())
        assertEquals(SonicRepeatMode.ONE, freshPrefs.getRepeatMode())
        assertTrue(freshPrefs.isFolderTreeMode())

        freshPrefs.deletePlaylist(created.id)
        assertTrue(freshPrefs.getPlaylists().isEmpty())
    }

    @Test
    fun `library repository formats paths and computes folder tree accurately`() {
        assertEquals("Music/Rock", LibraryRepository.formatRelativePath("/storage/emulated/0/Music/Rock"))
        assertEquals("Internal storage", LibraryRepository.formatRelativePath("/storage/emulated/0"))
        assertEquals("0:05", LibraryRepository.formatDuration(5000L))
        assertEquals("1:01:05", LibraryRepository.formatDuration(3665000L))
        assertEquals("2.00 MB", LibraryRepository.formatFileSize(2L * 1024L * 1024L))

        val songs = listOf(
            sampleSong(1L, "Track A", "Artist 1", "Album 1", 180_000L, "/storage/emulated/0/Music/Rock"),
            sampleSong(2L, "Track B", "Artist 2", "Album 2", 210_000L, "/storage/emulated/0/Music/Pop"),
            sampleSong(3L, "Track C", "Artist 1", "Album 1", 150_000L, "/storage/emulated/0/Music")
        )

        val (rootDirs, rootSongs) = LibraryRepository.computeFolderTreeChildren(songs, "")
        assertEquals(1, rootDirs.size)
        assertEquals("Music", rootDirs.first().name)
        assertEquals(3, rootDirs.first().songCount)
        assertTrue(rootSongs.isEmpty())

        val (musicDirs, musicDirectSongs) = LibraryRepository.computeFolderTreeChildren(songs, "Music")
        assertEquals(listOf("Pop", "Rock"), musicDirs.map { it.name })
        assertEquals(listOf(3L), musicDirectSongs.map { it.id })
    }

    @Test
    fun `media item mapper preserves song id and metadata`() {
        val song = sampleSong(99L, "Midnight Run", "Sonic Band", "Velocity", 240_000L, "/storage/emulated/0/Music")
        val item = MediaItemMapper.toMediaItem(song)
        assertEquals("99", item.mediaId)
        assertEquals("Midnight Run", item.mediaMetadata.title.toString())
        assertEquals("Sonic Band", item.mediaMetadata.artist.toString())
        assertEquals("Velocity", item.mediaMetadata.albumTitle.toString())
        assertEquals(99L, MediaItemMapper.extractSongId(item))
    }

    @Test
    fun `viewmodel handles sorting search playlists repeat cycling and back navigation`() {
        val vm = SonicMusicViewModel(app)
        val songs = listOf(
            sampleSong(1L, "Zebra", "Beta", "A", 120_000L, "/storage/emulated/0/Music/A"),
            sampleSong(2L, "Alpha", "Alpha", "B", 300_000L, "/storage/emulated/0/Music/B")
        )

        val byName = SonicMusicViewModel.sortSongs(songs, SortMode.NAME)
        assertEquals(listOf(2L, 1L), byName.map { it.id })

        val byDuration = SonicMusicViewModel.sortSongs(songs, SortMode.DURATION)
        assertEquals(listOf(2L, 1L), byDuration.map { it.id })

        val filtered = SonicMusicViewModel.filterSongs(songs, "Zebra")
        assertEquals(listOf(1L), filtered.map { it.id })

        assertNull(vm.createPlaylist("Chill", songs.first()))
        assertEquals(1, vm.uiState.value.playlists.size)
        val pid = vm.uiState.value.playlists.first().id

        vm.selectTab(LibraryTab.PLAYLISTS)
        vm.openPlaylist(pid)
        assertTrue(vm.uiState.value.hasSubSelection)
        assertTrue(vm.handleSystemBack())
        assertFalse(vm.uiState.value.hasSubSelection)

        vm.selectTab(LibraryTab.FOLDERS)
        vm.toggleFolderTreeMode()
        vm.navigateToFolderTree("Music/Rock")
        assertTrue(vm.handleSystemBack())
        assertEquals("Music", vm.uiState.value.folderTreePath)
        assertTrue(vm.handleSystemBack())
        assertEquals("", vm.uiState.value.folderTreePath)
        assertFalse(vm.handleSystemBack())

        assertEquals(SonicRepeatMode.OFF, vm.uiState.value.repeatMode)
        vm.cycleRepeatMode()
        assertEquals(Player.REPEAT_MODE_ALL, vm.uiState.value.repeatMode.playerRepeatMode)
        vm.cycleRepeatMode()
        assertEquals(Player.REPEAT_MODE_ONE, vm.uiState.value.repeatMode.playerRepeatMode)
        vm.cycleRepeatMode()
        assertEquals(Player.REPEAT_MODE_OFF, vm.uiState.value.repeatMode.playerRepeatMode)
    }

    @Test
    fun `main activity launches without crashing`() {
        org.robolectric.Shadows.shadowOf(app).declareActionUnbindable(
            androidx.media3.session.MediaSessionService.SERVICE_INTERFACE
        )
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertNotNull(activity.getDrawable(R.mipmap.ic_launcher))
        assertNotNull(activity.getDrawable(R.drawable.sonic_logo))
        controller.pause().stop().destroy()
    }

    @Test
    fun `playback service creates and releases media session cleanly`() {
        val serviceController = Robolectric.buildService(SonicPlaybackService::class.java).create()
        val service = serviceController.get()
        assertNotNull(service)
        serviceController.destroy()
    }

    @Test
    fun `song details unavailable fields date formatting and mp3 id3v2 tag writing are accurate and safe`() {
        assertEquals("Not available", LibraryRepository.formatFileSize(0L))
        assertEquals("Not available", LibraryRepository.formatFileSize(-10L))
        assertEquals("Not available", LibraryRepository.formatDateTime(null))
        assertEquals("Not available", LibraryRepository.formatDateTime(0L))

        val utc = java.util.TimeZone.getTimeZone("UTC")
        val cal = java.util.Calendar.getInstance(utc).apply {
            clear()
            set(2026, java.util.Calendar.FEBRUARY, 24, 11, 16, 0)
        }
        assertEquals(
            "24 February 2026 at 11:16 AM",
            LibraryRepository.formatDateTime(cal.timeInMillis, utc)
        )
        // Seconds-scale MediaStore timestamp also formats properly
        assertEquals(
            "24 February 2026 at 11:16 AM",
            LibraryRepository.formatDateTime(cal.timeInMillis / 1000L, utc)
        )

        val missingSong = sampleSong(999L, "", "", "", 0L, "").copy(
            uri = Uri.parse("file:///nonexistent/missing.mp3"),
            filePath = "",
            relativePath = "",
            mimeType = "",
            sizeBytes = 0L,
            dateAdded = 0L,
            dateModified = 0L
        )
        val missingDetails = LibraryRepository.loadSongDetails(app, missingSong)
        assertNull(missingDetails.bitrateKbps)
        assertNull(missingDetails.sampleRateHz)
        assertNull(missingDetails.dateTimestampMs)
        assertEquals("", missingDetails.song.artist)
        assertEquals("", missingDetails.song.album)

        // Prefers MediaStore dateModified (seconds -> ms), falling back to File.lastModified() then dateAdded
        val songWithModified = sampleSong(100L, "T", "A", "B", 1000L, "/Music").copy(
            dateAdded = 1_700_000_000L,
            dateModified = cal.timeInMillis / 1000L
        )
        assertEquals(cal.timeInMillis, LibraryRepository.resolveSongTimestampMs(songWithModified))

        // Create a temporary MP3 with an existing ID3v2.3 header containing TIT2 and APIC + audio bytes
        val apicPayload = byteArrayOf(0x00, 'i'.code.toByte(), 'm'.code.toByte(), 'g'.code.toByte(), 0x00, 0x03, 0x00, 1, 2, 3, 4)
        val apicFrame = ByteArray(10 + apicPayload.size).apply {
            System.arraycopy("APIC".toByteArray(Charsets.US_ASCII), 0, this, 0, 4)
            java.nio.ByteBuffer.wrap(this, 4, 4).putInt(apicPayload.size)
            System.arraycopy(apicPayload, 0, this, 10, apicPayload.size)
        }
        val initialTag = LibraryRepository.buildId3v23Tag(
            preservedFrames = listOf(apicFrame),
            title = "Old Title",
            artist = "Old Artist",
            album = "Old Album"
        )
        val audioPayload = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00, 0x11, 0x22, 0x33, 0x44)
        val tempMp3 = java.io.File.createTempFile("sonic_test_", ".mp3", app.cacheDir)
        try {
            tempMp3.writeBytes(initialTag + audioPayload)
            val written = LibraryRepository.writeMp3Id3v2Tags(
                context = app,
                uri = Uri.fromFile(tempMp3),
                title = "New Title",
                artist = "New Artist",
                album = "New Album"
            )
            assertTrue(written)

            val rewrittenBytes = tempMp3.readBytes()
            assertTrue(containsSubsequence(rewrittenBytes, "New Title".toByteArray(Charsets.UTF_16LE)))
            assertTrue(containsSubsequence(rewrittenBytes, "New Artist".toByteArray(Charsets.UTF_16LE)))
            assertTrue(containsSubsequence(rewrittenBytes, "New Album".toByteArray(Charsets.UTF_16LE)))
            assertTrue(containsSubsequence(rewrittenBytes, "APIC".toByteArray(Charsets.US_ASCII)))
            assertFalse(containsSubsequence(rewrittenBytes, "Old Title".toByteArray(Charsets.UTF_16LE)))
            // Verify original audio payload bytes remain intact at the end of the file
            val tail = rewrittenBytes.copyOfRange(rewrittenBytes.size - audioPayload.size, rewrittenBytes.size)
            assertTrue(audioPayload.contentEquals(tail))
        } finally {
            tempMp3.delete()
        }
    }

    private fun containsSubsequence(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty()) return true
        if (needle.size > haystack.size) return false
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }

    @Test
    fun `viewmodel handles edit details validation permission denial and failure cleanly`() {
        val vm = SonicMusicViewModel(app)
        val song = sampleSong(10L, "Original Track", "Original Artist", "Original Album", 180_000L, "/storage/emulated/0/Music")

        vm.startEditingSong(song)
        assertEquals(song, vm.uiState.value.editingSong)

        // Blank title is rejected without closing dialog or reporting success
        vm.saveEditedSongDetails(song, "   ", "Artist", "Album", hasLegacyWritePermission = true)
        assertEquals("Song title cannot be empty.", vm.uiState.value.editError)
        assertNotNull(vm.uiState.value.editingSong)

        // Unwritable non-existent MediaStore URI returns Failure cleanly instead of faking success
        val writeFailure = LibraryRepository.updateSongMetadata(
            context = app,
            song = song.copy(mimeType = "audio/flac", filePath = "/nonexistent/file.flac"),
            newTitle = "Edited",
            newArtist = "Edited Artist",
            newAlbum = "Edited Album",
            hasLegacyWritePermission = true,
            writeApprovedViaSystemDialog = true
        )
        assertTrue(writeFailure is com.sonic.music.data.MetadataWriteResult.Failure)

        // Permission denial preserves editing state and reports error
        vm.saveEditedSongDetails(song, "Edited", "Edited Artist", "Edited Album", hasLegacyWritePermission = true)
        if (vm.uiState.value.pendingPermissionRequest != null) {
            vm.onWritePermissionResult(granted = false, hasLegacyWritePermission = false)
            assertNotNull(vm.uiState.value.editError)
            assertNotNull(vm.uiState.value.editingSong)
        }

        vm.cancelEditingSong()
        assertNull(vm.uiState.value.editingSong)
        assertNull(vm.uiState.value.editError)
    }

    @Test
    fun `viewmodel delete song confirmation cancellation denial and cleanup work consistently`() {
        val vm = SonicMusicViewModel(app)
        val song1 = sampleSong(1L, "First Song", "Artist A", "Album A", 120_000L, "/storage/emulated/0/Music")
        val song2 = sampleSong(2L, "Second Song", "Artist B", "Album B", 150_000L, "/storage/emulated/0/Music")

        vm.toggleFavorite(song1.id)
        assertNull(vm.createPlaylist("Mix", song1))
        val playlistId = vm.uiState.value.playlists.first().id

        // Stage 1: Cancel does nothing
        vm.requestDeleteConfirmation(song1)
        assertEquals(song1, vm.uiState.value.deleteConfirmSong)
        vm.cancelDeleteConfirmation()
        assertNull(vm.uiState.value.deleteConfirmSong)
        assertTrue(vm.uiState.value.favorites.contains(song1.id))
        assertTrue(vm.uiState.value.playlists.first { it.id == playlistId }.songIds.contains(song1.id))

        // Stage 2: Permission denied keeps song untouched
        vm.confirmDeleteSong(song1, hasLegacyWritePermission = true)
        if (vm.uiState.value.pendingPermissionRequest != null) {
            vm.onDeletePermissionResult(granted = false)
            assertTrue(vm.uiState.value.favorites.contains(song1.id))
            assertTrue(vm.uiState.value.playlists.first { it.id == playlistId }.songIds.contains(song1.id))
            assertTrue(vm.uiState.value.statusMessage?.contains("cancelled", ignoreCase = true) == true)
        }

        // Approved deletion removes from favorites, playlists, details, and resets playback safely
        vm.openSongDetails(song1)
        vm.finalizeSongDeletion(song1)
        assertFalse(vm.uiState.value.favorites.contains(song1.id))
        assertFalse(vm.uiState.value.playlists.first { it.id == playlistId }.songIds.contains(song1.id))
        assertNull(vm.uiState.value.songDetails)
        assertNull(vm.uiState.value.deleteConfirmSong)
        assertFalse(vm.uiState.value.songs.any { it.id == song1.id })
        assertFalse(song2.id == song1.id)
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test
    fun `play next inserts songs in FIFO order without interrupting playback and works with shuffle and empty queues`() {
        val songA = sampleSong(1L, "Song A", "Artist", "Album", 180_000L, "/Music")
        val songB = sampleSong(2L, "Song B", "Artist", "Album", 180_000L, "/Music")
        val songC = sampleSong(3L, "Song C", "Artist", "Album", 180_000L, "/Music")
        val next1 = sampleSong(4L, "Play Next 1", "Artist", "Album", 180_000L, "/Music")
        val next2 = sampleSong(5L, "Play Next 2", "Artist", "Album", 180_000L, "/Music")

        // Verify Play Next bundle round-trip
        val bundle = MediaItemMapper.toPlayNextBundle(next1, pendingPlayNextCount = 2)
        val restored = MediaItemMapper.fromPlayNextBundle(bundle)
        assertNotNull(restored)
        assertEquals("4", restored!!.mediaId)
        assertEquals("Play Next 1", restored.mediaMetadata.title.toString())
        assertEquals(2, bundle.getInt(MediaItemMapper.ARG_PENDING_PLAY_NEXT_COUNT))

        val player = androidx.media3.exoplayer.ExoPlayer.Builder(app).build()
        try {
            // 1. Empty queue edge case starts playing immediately
            com.sonic.music.playback.PlayNextQueueHelper.insertForPlayNext(
                player = player,
                mediaItem = MediaItemMapper.toMediaItem(songA),
                pendingPlayNextCount = 0
            )
            assertEquals(1, player.mediaItemCount)
            assertEquals("1", player.currentMediaItem?.mediaId)
            assertTrue(player.playWhenReady)

            // 2. Paused playback + repeated Play Next maintains FIFO order without interrupting current item
            player.setMediaItems(
                listOf(songA, songB, songC).map { MediaItemMapper.toMediaItem(it) },
                0,
                12_000L
            )
            player.playWhenReady = false
            player.prepare()

            com.sonic.music.playback.PlayNextQueueHelper.insertForPlayNext(
                player = player,
                mediaItem = MediaItemMapper.toMediaItem(next1),
                pendingPlayNextCount = 0
            )
            com.sonic.music.playback.PlayNextQueueHelper.insertForPlayNext(
                player = player,
                mediaItem = MediaItemMapper.toMediaItem(next2),
                pendingPlayNextCount = 1
            )

            assertFalse(player.playWhenReady)
            assertEquals(0, player.currentMediaItemIndex)
            assertEquals(listOf("1", "4", "5", "2", "3"), (0 until player.mediaItemCount).map {
                player.getMediaItemAt(it).mediaId
            })
            assertEquals(1, player.nextMediaItemIndex)

            // 3. Shuffle enabled still plays Play Next items next in FIFO order
            player.shuffleModeEnabled = true
            player.setMediaItems(
                listOf(songA, songB, songC).map { MediaItemMapper.toMediaItem(it) },
                0,
                0L
            )
            player.prepare()

            com.sonic.music.playback.PlayNextQueueHelper.insertForPlayNext(
                player = player,
                mediaItem = MediaItemMapper.toMediaItem(next1),
                pendingPlayNextCount = 0
            )
            com.sonic.music.playback.PlayNextQueueHelper.insertForPlayNext(
                player = player,
                mediaItem = MediaItemMapper.toMediaItem(next2),
                pendingPlayNextCount = 1
            )

            assertEquals("1", player.currentMediaItem?.mediaId)
            val firstNextIdx = player.nextMediaItemIndex
            assertTrue(firstNextIdx >= 0)
            assertEquals("4", player.getMediaItemAt(firstNextIdx).mediaId)

            player.seekToNextMediaItem()
            assertEquals("4", player.currentMediaItem?.mediaId)

            val secondNextIdx = player.nextMediaItemIndex
            assertTrue(secondNextIdx >= 0)
            assertEquals("5", player.getMediaItemAt(secondNextIdx).mediaId)

            player.seekToNextMediaItem()
            assertEquals("5", player.currentMediaItem?.mediaId)
        } finally {
            player.release()
        }
    }

    private fun sampleSong(
        id: Long,
        title: String,
        artist: String,
        album: String,
        duration: Long,
        folder: String
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumId = id,
        duration = duration,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        folder = folder,
        folderName = folder.substringAfterLast('/'),
        relativePath = LibraryRepository.formatRelativePath(folder),
        filePath = "$folder/$title.mp3",
        sizeBytes = 4_000_000L,
        mimeType = "audio/mpeg",
        dateAdded = id * 100L
    )
}
