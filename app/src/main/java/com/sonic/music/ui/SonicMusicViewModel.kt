package com.sonic.music.ui

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import android.content.IntentSender
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.SessionResult
import com.sonic.music.data.DeleteSongResult
import com.sonic.music.data.LibraryRepository
import com.sonic.music.data.MetadataWriteResult
import com.sonic.music.data.PreferencesRepository
import com.sonic.music.model.LibraryTab
import com.sonic.music.model.QueueEntry
import com.sonic.music.model.Song
import com.sonic.music.model.SongDetails
import com.sonic.music.model.SonicRepeatMode
import com.sonic.music.model.SortMode
import com.sonic.music.model.UserPlaylist
import com.sonic.music.playback.MediaItemMapper
import com.sonic.music.playback.PlayNextQueueHelper
import com.sonic.music.playback.ShuffleCycleHelper
import com.sonic.music.playback.SonicPlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

sealed class PendingPermissionRequest {
    data class WriteMetadata(
        val song: Song,
        val title: String,
        val artist: String,
        val album: String,
        val intentSender: IntentSender?
    ) : PendingPermissionRequest()

    data class DeleteSong(
        val song: Song,
        val intentSender: IntentSender?,
        val systemHandlesDelete: Boolean
    ) : PendingPermissionRequest()
}

data class SonicUiState(
    val darkTheme: Boolean = true,
    val permitted: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val statusMessage: String? = null,
    val songs: List<Song> = emptyList(),
    val searchQuery: String = "",
    val selectedTab: LibraryTab = LibraryTab.TRACKS,
    val sortMode: SortMode = SortMode.NAME,
    val selectedAlbum: String? = null,
    val selectedArtist: String? = null,
    val selectedFolder: String? = null,
    val selectedPlaylistId: String? = null,
    val folderTreeMode: Boolean = false,
    val folderTreePath: String = "",
    val favorites: Set<Long> = emptySet(),
    val playlists: List<UserPlaylist> = emptyList(),
    val currentSong: Song? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: SonicRepeatMode = SonicRepeatMode.OFF,
    val queue: List<QueueEntry> = emptyList(),
    val currentQueueIndex: Int = -1,
    val showNowPlaying: Boolean = false,
    val showQueue: Boolean = false,
    val songDetails: SongDetails? = null,
    val playlistPickerSong: Song? = null,
    val editingSong: Song? = null,
    val editSaving: Boolean = false,
    val editError: String? = null,
    val deleteConfirmSong: Song? = null,
    val deleteInProgress: Boolean = false,
    val pendingPermissionRequest: PendingPermissionRequest? = null
) {
    val hasSubSelection: Boolean
        get() = selectedAlbum != null ||
            selectedArtist != null ||
            selectedFolder != null ||
            selectedPlaylistId != null ||
            (selectedTab == LibraryTab.FOLDERS && folderTreeMode && folderTreePath.isNotEmpty())
}

class SonicMusicViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PreferencesRepository(application)

    private val _uiState = MutableStateFlow(
        SonicUiState(
            darkTheme = prefs.isDarkTheme(),
            sortMode = prefs.getSortMode(),
            favorites = prefs.getFavorites(),
            playlists = prefs.getPlaylists(),
            shuffleEnabled = prefs.isShuffleEnabled(),
            repeatMode = prefs.getRepeatMode(),
            folderTreeMode = prefs.isFolderTreeMode()
        )
    )
    val uiState: StateFlow<SonicUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var playNextPendingCount: Int = 0
    private var lastKnownPlayerIndex: Int = -1
    private val pendingPlayNextSongs = mutableListOf<Song>()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val controller = mediaController
            if (controller != null) {
                val newIndex = controller.currentMediaItemIndex
                if (lastKnownPlayerIndex >= 0 &&
                    newIndex == lastKnownPlayerIndex + 1 &&
                    playNextPendingCount > 0
                ) {
                    playNextPendingCount = (playNextPendingCount - 1).coerceAtLeast(0)
                } else if (newIndex != lastKnownPlayerIndex) {
                    playNextPendingCount = 0
                }
                lastKnownPlayerIndex = newIndex
            }
            syncPlayerState()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (timeline.windowCount == 0) {
                playNextPendingCount = 0
                lastKnownPlayerIndex = -1
            }
            syncPlayerState()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            prefs.setShuffleEnabled(shuffleModeEnabled)
            _uiState.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mapped = SonicRepeatMode.fromPlayerMode(repeatMode)
            prefs.setRepeatMode(mapped)
            _uiState.update { it.copy(repeatMode = mapped) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncPosition()
        }

        override fun onPlayerError(error: PlaybackException) {
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    statusMessage = "Unable to play track: ${error.localizedMessage ?: "Unsupported or missing file"}"
                )
            }
        }
    }

    fun connectController() {
        if (controllerFuture != null) return
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, SonicPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val controller = future.get()
                    mediaController = controller
                    lastKnownPlayerIndex = controller.currentMediaItemIndex
                    controller.addListener(playerListener)
                    syncPlayerState()
                    if (pendingPlayNextSongs.isNotEmpty()) {
                        val queued = pendingPlayNextSongs.toList()
                        pendingPlayNextSongs.clear()
                        queued.forEach { playNext(it) }
                    }
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(statusMessage = "Playback service unavailable: ${e.localizedMessage ?: "error"}")
                    }
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    fun disconnectController() {
        mediaController?.removeListener(playerListener)
        mediaController = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    override fun onCleared() {
        disconnectController()
        super.onCleared()
    }

    fun updatePermission(granted: Boolean, errorMessage: String? = null) {
        val wasPermitted = _uiState.value.permitted
        _uiState.update {
            it.copy(
                permitted = granted,
                error = if (granted) null else errorMessage ?: it.error
            )
        }
        if (granted && (!wasPermitted || _uiState.value.songs.isEmpty())) {
            refreshLibrary()
        }
    }

    fun refreshLibrary() {
        if (!_uiState.value.permitted) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            try {
                val resolver = getApplication<Application>().contentResolver
                val scanned = withContext(Dispatchers.IO) {
                    LibraryRepository.scanSongs(resolver)
                }
                _uiState.update { it.copy(songs = scanned, loading = false) }
                syncPlayerState()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        error = e.localizedMessage ?: "Could not scan music."
                    )
                }
            }
        }
    }

    fun toggleTheme() {
        val next = !_uiState.value.darkTheme
        prefs.setDarkTheme(next)
        _uiState.update { it.copy(darkTheme = next) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectTab(tab: LibraryTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                selectedAlbum = null,
                selectedArtist = null,
                selectedFolder = null,
                selectedPlaylistId = null,
                folderTreePath = ""
            )
        }
    }

    fun setSortMode(mode: SortMode) {
        prefs.setSortMode(mode)
        _uiState.update { it.copy(sortMode = mode) }
    }

    fun openAlbum(album: String) {
        _uiState.update { it.copy(selectedAlbum = album) }
    }

    fun openArtist(artist: String) {
        _uiState.update { it.copy(selectedArtist = artist) }
    }

    fun openFolder(folder: String) {
        _uiState.update { it.copy(selectedFolder = folder) }
    }

    fun openPlaylist(playlistId: String) {
        _uiState.update { it.copy(selectedPlaylistId = playlistId) }
    }

    fun clearSubSelection() {
        _uiState.update {
            it.copy(
                selectedAlbum = null,
                selectedArtist = null,
                selectedFolder = null,
                selectedPlaylistId = null
            )
        }
    }

    fun toggleFolderTreeMode() {
        val next = !_uiState.value.folderTreeMode
        prefs.setFolderTreeMode(next)
        _uiState.update {
            it.copy(
                folderTreeMode = next,
                folderTreePath = "",
                selectedFolder = null
            )
        }
    }

    fun navigateToFolderTree(path: String) {
        _uiState.update { it.copy(folderTreePath = path.trim('/')) }
    }

    fun navigateFolderTreeUp() {
        val current = _uiState.value.folderTreePath
        if (current.isEmpty()) return
        val parent = current.substringBeforeLast('/', "")
        _uiState.update { it.copy(folderTreePath = parent) }
    }

    fun handleSystemBack(): Boolean {
        val state = _uiState.value
        return when {
            state.showQueue -> {
                _uiState.update { it.copy(showQueue = false) }
                true
            }
            state.deleteConfirmSong != null -> {
                _uiState.update { it.copy(deleteConfirmSong = null) }
                true
            }
            state.editingSong != null -> {
                _uiState.update { it.copy(editingSong = null, editError = null, editSaving = false) }
                true
            }
            state.songDetails != null -> {
                _uiState.update { it.copy(songDetails = null) }
                true
            }
            state.playlistPickerSong != null -> {
                _uiState.update { it.copy(playlistPickerSong = null) }
                true
            }
            state.showNowPlaying -> {
                _uiState.update { it.copy(showNowPlaying = false) }
                true
            }
            state.selectedAlbum != null ||
                state.selectedArtist != null ||
                state.selectedFolder != null ||
                state.selectedPlaylistId != null -> {
                clearSubSelection()
                true
            }
            state.selectedTab == LibraryTab.FOLDERS &&
                state.folderTreeMode &&
                state.folderTreePath.isNotEmpty() -> {
                navigateFolderTreeUp()
                true
            }
            else -> false
        }
    }

    fun toggleFavorite(songId: Long) {
        val updated = prefs.toggleFavorite(songId)
        val isFav = updated.contains(songId)
        _uiState.update {
            it.copy(
                favorites = updated,
                statusMessage = if (isFav) "Added to favourites" else "Removed from favourites"
            )
        }
    }

    fun createPlaylist(name: String, initialSong: Song? = null): String? {
        val initialIds = initialSong?.let { listOf(it.id) } ?: emptyList()
        val result = prefs.createPlaylist(name, initialIds)
        return result.fold(
            onSuccess = { created ->
                _uiState.update {
                    it.copy(
                        playlists = prefs.getPlaylists(),
                        statusMessage = if (initialSong != null) {
                            "Created \"${created.name}\" and added track"
                        } else {
                            "Created playlist \"${created.name}\""
                        }
                    )
                }
                null
            },
            onFailure = { err -> err.message ?: "Could not create playlist." }
        )
    }

    fun renamePlaylist(playlistId: String, newName: String): String? {
        val result = prefs.renamePlaylist(playlistId, newName)
        return result.fold(
            onSuccess = { updated ->
                _uiState.update {
                    it.copy(
                        playlists = updated,
                        statusMessage = "Playlist renamed"
                    )
                }
                null
            },
            onFailure = { err -> err.message ?: "Could not rename playlist." }
        )
    }

    fun deletePlaylist(playlistId: String) {
        val updated = prefs.deletePlaylist(playlistId)
        _uiState.update {
            it.copy(
                playlists = updated,
                selectedPlaylistId = if (it.selectedPlaylistId == playlistId) null else it.selectedPlaylistId,
                statusMessage = "Playlist deleted"
            )
        }
    }

    fun openPlaylistPicker(song: Song) {
        _uiState.update { it.copy(playlistPickerSong = song) }
    }

    fun closePlaylistPicker() {
        _uiState.update { it.copy(playlistPickerSong = null) }
    }

    fun addSongToPlaylist(playlistId: String, song: Song) {
        val (updated, added) = prefs.addSongToPlaylist(playlistId, song.id)
        val playlistName = updated.firstOrNull { it.id == playlistId }?.name ?: "playlist"
        _uiState.update {
            it.copy(
                playlists = updated,
                playlistPickerSong = null,
                statusMessage = if (added) "Added to \"$playlistName\"" else "Already in \"$playlistName\""
            )
        }
    }

    fun removeSongFromPlaylist(playlistId: String, songId: Long) {
        if (playlistId == FAVOURITES_PLAYLIST_ID) {
            val updated = prefs.getFavorites() - songId
            prefs.saveFavorites(updated)
            _uiState.update {
                it.copy(
                    favorites = updated,
                    statusMessage = "Removed from favourites"
                )
            }
            return
        }
        val updated = prefs.removeSongFromPlaylist(playlistId, songId)
        _uiState.update {
            it.copy(
                playlists = updated,
                statusMessage = "Removed from playlist"
            )
        }
    }

    fun openSongDetails(song: Song) {
        _uiState.update {
            it.copy(
                songDetails = SongDetails(
                    song = song,
                    dateTimestampMs = LibraryRepository.resolveSongTimestampMs(song)
                )
            )
        }
        viewModelScope.launch {
            val enriched = withContext(Dispatchers.IO) {
                LibraryRepository.loadSongDetails(getApplication(), song)
            }
            _uiState.update { state ->
                if (state.songDetails?.song?.id == song.id) {
                    state.copy(songDetails = enriched)
                } else {
                    state
                }
            }
        }
    }

    fun closeSongDetails() {
        _uiState.update { it.copy(songDetails = null) }
    }

    fun startEditingSong(song: Song) {
        _uiState.update {
            it.copy(
                editingSong = song,
                editSaving = false,
                editError = null
            )
        }
    }

    fun cancelEditingSong() {
        _uiState.update {
            it.copy(
                editingSong = null,
                editSaving = false,
                editError = null
            )
        }
    }

    fun saveEditedSongDetails(
        song: Song,
        newTitle: String,
        newArtist: String,
        newAlbum: String,
        hasLegacyWritePermission: Boolean,
        writeApprovedViaSystemDialog: Boolean = false
    ) {
        val trimmedTitle = newTitle.trim()
        if (trimmedTitle.isEmpty()) {
            _uiState.update { it.copy(editError = "Song title cannot be empty.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(editSaving = true, editError = null) }
            val result = withContext(Dispatchers.IO) {
                LibraryRepository.updateSongMetadata(
                    context = getApplication(),
                    song = song,
                    newTitle = trimmedTitle,
                    newArtist = newArtist.trim(),
                    newAlbum = newAlbum.trim(),
                    hasLegacyWritePermission = hasLegacyWritePermission,
                    writeApprovedViaSystemDialog = writeApprovedViaSystemDialog
                )
            }

            when (result) {
                is MetadataWriteResult.Success -> applyUpdatedSong(result.updatedSong)
                is MetadataWriteResult.RequiresIntentPermission -> {
                    _uiState.update {
                        it.copy(
                            editSaving = false,
                            pendingPermissionRequest = PendingPermissionRequest.WriteMetadata(
                                song = song,
                                title = trimmedTitle,
                                artist = newArtist.trim(),
                                album = newAlbum.trim(),
                                intentSender = result.intentSender
                            )
                        )
                    }
                }
                MetadataWriteResult.RequiresLegacyWritePermission -> {
                    _uiState.update {
                        it.copy(
                            editSaving = false,
                            pendingPermissionRequest = PendingPermissionRequest.WriteMetadata(
                                song = song,
                                title = trimmedTitle,
                                artist = newArtist.trim(),
                                album = newAlbum.trim(),
                                intentSender = null
                            )
                        )
                    }
                }
                is MetadataWriteResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            editSaving = false,
                            editError = result.reason
                        )
                    }
                }
            }
        }
    }

    fun onWritePermissionResult(granted: Boolean, hasLegacyWritePermission: Boolean) {
        val pending = _uiState.value.pendingPermissionRequest as? PendingPermissionRequest.WriteMetadata
            ?: return
        _uiState.update { it.copy(pendingPermissionRequest = null) }
        if (!granted) {
            _uiState.update {
                it.copy(
                    editSaving = false,
                    editError = "Write permission was denied. Changes were not written to the audio file."
                )
            }
            return
        }
        saveEditedSongDetails(
            song = pending.song,
            newTitle = pending.title,
            newArtist = pending.artist,
            newAlbum = pending.album,
            hasLegacyWritePermission = hasLegacyWritePermission || pending.intentSender == null,
            writeApprovedViaSystemDialog = pending.intentSender != null
        )
    }

    private fun applyUpdatedSong(updatedSong: Song) {
        _uiState.update { state ->
            val updatedSongs = state.songs.map { if (it.id == updatedSong.id) updatedSong else it }
            val updatedDetails = if (state.songDetails?.song?.id == updatedSong.id) {
                state.songDetails.copy(song = updatedSong)
            } else {
                state.songDetails
            }
            val updatedCurrent = if (state.currentSong?.id == updatedSong.id) {
                updatedSong
            } else {
                state.currentSong
            }
            val updatedQueue = state.queue.map { entry ->
                if (entry.song?.id == updatedSong.id) {
                    entry.copy(
                        title = updatedSong.title,
                        artist = updatedSong.artist.ifBlank { "Unknown artist" },
                        song = updatedSong
                    )
                } else {
                    entry
                }
            }
            state.copy(
                songs = updatedSongs,
                songDetails = updatedDetails,
                currentSong = updatedCurrent,
                queue = updatedQueue,
                editingSong = null,
                editSaving = false,
                editError = null,
                statusMessage = "Song details saved"
            )
        }

        mediaController?.let { controller ->
            val currentIdx = controller.currentMediaItemIndex
            val newMediaItem = MediaItemMapper.toMediaItem(updatedSong)
            for (i in 0 until controller.mediaItemCount) {
                if (i != currentIdx &&
                    MediaItemMapper.extractSongId(controller.getMediaItemAt(i)) == updatedSong.id
                ) {
                    controller.replaceMediaItem(i, newMediaItem)
                }
            }
        }
        syncPlayerState()
        refreshLibrary()
    }

    fun requestDeleteConfirmation(song: Song) {
        _uiState.update { it.copy(deleteConfirmSong = song) }
    }

    fun cancelDeleteConfirmation() {
        _uiState.update { it.copy(deleteConfirmSong = null) }
    }

    fun confirmDeleteSong(song: Song, hasLegacyWritePermission: Boolean) {
        _uiState.update { it.copy(deleteConfirmSong = null, deleteInProgress = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                LibraryRepository.deleteSongFromDevice(
                    context = getApplication(),
                    song = song,
                    hasLegacyWritePermission = hasLegacyWritePermission
                )
            }
            handleDeleteResult(song, result)
        }
    }

    fun onDeletePermissionResult(granted: Boolean) {
        val pending = _uiState.value.pendingPermissionRequest as? PendingPermissionRequest.DeleteSong
            ?: return
        _uiState.update { it.copy(pendingPermissionRequest = null) }
        if (!granted) {
            _uiState.update {
                it.copy(
                    deleteInProgress = false,
                    statusMessage = "Deletion cancelled. Permission was not granted."
                )
            }
            return
        }
        if (pending.systemHandlesDelete) {
            finalizeSongDeletion(pending.song)
        } else {
            viewModelScope.launch {
                val result = withContext(Dispatchers.IO) {
                    if (pending.intentSender != null) {
                        LibraryRepository.performPostApprovalDeleteApi29(getApplication(), pending.song)
                    } else {
                        LibraryRepository.deleteSongFromDevice(
                            context = getApplication(),
                            song = pending.song,
                            hasLegacyWritePermission = true
                        )
                    }
                }
                handleDeleteResult(pending.song, result)
            }
        }
    }

    private fun handleDeleteResult(song: Song, result: DeleteSongResult) {
        when (result) {
            DeleteSongResult.Deleted -> finalizeSongDeletion(song)
            is DeleteSongResult.RequiresIntentPermission -> {
                _uiState.update {
                    it.copy(
                        deleteInProgress = false,
                        pendingPermissionRequest = PendingPermissionRequest.DeleteSong(
                            song = song,
                            intentSender = result.intentSender,
                            systemHandlesDelete = result.systemHandlesDelete
                        )
                    )
                }
            }
            DeleteSongResult.RequiresLegacyWritePermission -> {
                _uiState.update {
                    it.copy(
                        deleteInProgress = false,
                        pendingPermissionRequest = PendingPermissionRequest.DeleteSong(
                            song = song,
                            intentSender = null,
                            systemHandlesDelete = false
                        )
                    )
                }
            }
            is DeleteSongResult.Failure -> {
                _uiState.update {
                    it.copy(
                        deleteInProgress = false,
                        statusMessage = result.reason
                    )
                }
            }
        }
    }

    internal fun finalizeSongDeletion(song: Song) {
        val updatedFavorites = prefs.removeFromFavorites(song.id)
        val updatedPlaylists = prefs.removeSongFromAllPlaylists(song.id)

        mediaController?.let { controller ->
            val count = controller.mediaItemCount
            val matchingIndices = buildList {
                for (i in 0 until count) {
                    if (MediaItemMapper.extractSongId(controller.getMediaItemAt(i)) == song.id) {
                        add(i)
                    }
                }
            }
            if (matchingIndices.isNotEmpty()) {
                val curIdx = controller.currentMediaItemIndex
                if (matchingIndices.size >= count) {
                    playNextPendingCount = 0
                    lastKnownPlayerIndex = -1
                    controller.stop()
                    controller.clearMediaItems()
                } else {
                    for (idx in matchingIndices.asReversed()) {
                        if (curIdx >= 0) {
                            if (idx in (curIdx + 1)..(curIdx + playNextPendingCount)) {
                                playNextPendingCount = (playNextPendingCount - 1).coerceAtLeast(0)
                            } else if (idx < curIdx && lastKnownPlayerIndex > 0) {
                                lastKnownPlayerIndex -= 1
                            }
                        }
                        controller.removeMediaItem(idx)
                    }
                }
            }
        }

        _uiState.update { state ->
            val remainingSongs = state.songs.filterNot { it.id == song.id }
            val currentWasDeleted = state.currentSong?.id == song.id
            val nextSong = if (currentWasDeleted) {
                mediaController?.currentMediaItem?.let { item ->
                    val id = MediaItemMapper.extractSongId(item)
                    remainingSongs.firstOrNull { it.id == id }
                }
            } else {
                state.currentSong
            }

            val remainingQueue = state.queue
                .filterNot { it.song?.id == song.id }
                .mapIndexed { idx, entry -> entry.copy(index = idx) }
            val updatedQueueIndex = if (nextSong == null) {
                -1
            } else {
                remainingQueue.indexOfFirst { it.song?.id == nextSong.id }
            }

            state.copy(
                songs = remainingSongs,
                favorites = updatedFavorites,
                playlists = updatedPlaylists,
                queue = remainingQueue,
                currentQueueIndex = updatedQueueIndex,
                songDetails = if (state.songDetails?.song?.id == song.id) null else state.songDetails,
                editingSong = if (state.editingSong?.id == song.id) null else state.editingSong,
                deleteConfirmSong = null,
                deleteInProgress = false,
                currentSong = nextSong,
                isPlaying = if (nextSong == null) false else state.isPlaying,
                positionMs = if (nextSong == null) 0L else state.positionMs,
                durationMs = if (nextSong == null) 0L else nextSong.duration,
                showNowPlaying = if (nextSong == null) false else state.showNowPlaying,
                statusMessage = "Deleted \"${song.title}\""
            )
        }
        syncPlayerState()
        refreshLibrary()
    }

    fun playSong(song: Song, queueContext: List<Song>) {
        val controller = mediaController ?: run {
            _uiState.update { it.copy(statusMessage = "Player is still connecting…") }
            return
        }
        pendingPlayNextSongs.clear()
        playNextPendingCount = 0
        val queueList = queueContext.ifEmpty { listOf(song) }
        val startIndex = queueList.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        lastKnownPlayerIndex = startIndex
        val items = queueList.map { MediaItemMapper.toMediaItem(it) }
        controller.setMediaItems(items, startIndex, 0L)
        controller.prepare()
        controller.play()
        _uiState.update {
            it.copy(
                currentSong = song,
                positionMs = 0L,
                durationMs = song.duration
            )
        }
        syncPlayerState()
    }

    fun shufflePlay(queueContext: List<Song>) {
        val list = queueContext.ifEmpty { _uiState.value.songs }
        if (list.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "No songs to shuffle") }
            return
        }
        val controller = mediaController ?: run {
            _uiState.update { it.copy(statusMessage = "Player is still connecting…") }
            return
        }
        pendingPlayNextSongs.clear()
        playNextPendingCount = 0
        // Never open the new cycle with the song that is already playing (when there is another one).
        val playingId = _uiState.value.currentSong?.id
        val avoidIndex = list.indexOfFirst { it.id == playingId }.takeIf { it >= 0 }
        val randomStartIndex = ShuffleCycleHelper.pickFirst(list.size, avoidIndex)
        lastKnownPlayerIndex = randomStartIndex
        val items = list.map { MediaItemMapper.toMediaItem(it) }
        controller.shuffleModeEnabled = true
        prefs.setShuffleEnabled(true)
        controller.setMediaItems(items, randomStartIndex, 0L)
        controller.prepare()
        requestShuffleCycleOrder(list.size, randomStartIndex)
        controller.play()
        val startedSong = list[randomStartIndex]
        _uiState.update {
            it.copy(
                shuffleEnabled = true,
                currentSong = startedSong,
                positionMs = 0L,
                durationMs = startedSong.duration,
                statusMessage = "Shuffle play started"
            )
        }
        syncPlayerState()
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                controller.prepare()
            }
            controller.play()
        }
    }

    fun seekToNext() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        } else if (controller.mediaItemCount > 0) {
            // End of a shuffle cycle: a fresh order, never opening with the song that just played.
            val count = controller.mediaItemCount
            val order = if (controller.shuffleModeEnabled) {
                requestShuffleCycleOrder(count, ShuffleCycleHelper.pickFirst(count, controller.currentMediaItemIndex))
            } else null
            if (order != null) {
                controller.seekToDefaultPosition(order.first())
            } else {
                controller.seekToDefaultPosition(
                    ShuffleCycleHelper.restartIndex(
                        timeline = controller.currentTimeline,
                        shuffleEnabled = controller.shuffleModeEnabled
                    )
                )
            }
        }
    }

    fun seekToPrevious() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 3000L || !controller.hasPreviousMediaItem()) {
            controller.seekTo(0L)
        } else {
            controller.seekToPreviousMediaItem()
        }
    }

    fun seekToPosition(positionMs: Long) {
        val controller = mediaController ?: return
        controller.seekTo(positionMs.coerceAtLeast(0L))
        _uiState.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun toggleShuffleMode() {
        val controller = mediaController
        val next = !(controller?.shuffleModeEnabled ?: _uiState.value.shuffleEnabled)
        playNextPendingCount = 0
        controller?.shuffleModeEnabled = next
        if (next && controller != null && controller.mediaItemCount > 0) {
            val currentIndex = controller.currentMediaItemIndex.coerceIn(0, controller.mediaItemCount - 1)
            requestShuffleCycleOrder(controller.mediaItemCount, currentIndex)
        }
        prefs.setShuffleEnabled(next)
        _uiState.update {
            it.copy(
                shuffleEnabled = next,
                statusMessage = if (next) "Shuffle enabled" else "Shuffle disabled"
            )
        }
    }

    /** Sends a fresh complete shuffle cycle to the playback service for the active queue; returns its order. */
    private fun requestShuffleCycleOrder(count: Int, firstIndex: Int): IntArray? {
        val controller = mediaController ?: return null
        if (count <= 0) return null
        if (!controller.isSessionCommandAvailable(SonicPlaybackService.COMMAND_SET_SHUFFLE_ORDER)) return null
        val order = ShuffleCycleHelper.createOrder(
            count = count,
            first = firstIndex.coerceIn(0, count - 1)
        )
        controller.sendCustomCommand(
            SonicPlaybackService.COMMAND_SET_SHUFFLE_ORDER,
            ShuffleCycleHelper.orderBundle(order)
        )
        return order
    }

    fun cycleRepeatMode() {
        val next = _uiState.value.repeatMode.next()
        mediaController?.repeatMode = next.playerRepeatMode
        prefs.setRepeatMode(next)
        _uiState.update {
            it.copy(
                repeatMode = next,
                statusMessage = next.label
            )
        }
    }

    @OptIn(UnstableApi::class)
    fun playNext(song: Song) {
        val controller = mediaController
        if (controller == null) {
            pendingPlayNextSongs += song
            connectController()
            _uiState.update { it.copy(statusMessage = "Queued to play next: ${song.title}") }
            return
        }
        if (controller.mediaItemCount == 0) {
            playSong(song, listOf(song))
            return
        }

        val offset = playNextPendingCount
        playNextPendingCount += 1
        lastKnownPlayerIndex = controller.currentMediaItemIndex

        if (controller.isSessionCommandAvailable(SonicPlaybackService.COMMAND_PLAY_NEXT)) {
            val future = controller.sendCustomCommand(
                SonicPlaybackService.COMMAND_PLAY_NEXT,
                MediaItemMapper.toPlayNextBundle(song, offset)
            )
            future.addListener(
                {
                    val succeeded = runCatching {
                        future.get().resultCode == SessionResult.RESULT_SUCCESS
                    }.getOrDefault(false)
                    if (!succeeded) {
                        PlayNextQueueHelper.insertForPlayNext(
                            player = controller,
                            mediaItem = MediaItemMapper.toMediaItem(song),
                            pendingPlayNextCount = offset
                        )
                    }
                    syncPlayerState()
                },
                MoreExecutors.directExecutor()
            )
        } else {
            PlayNextQueueHelper.insertForPlayNext(
                player = controller,
                mediaItem = MediaItemMapper.toMediaItem(song),
                pendingPlayNextCount = offset
            )
            syncPlayerState()
        }
        _uiState.update { it.copy(statusMessage = "Playing next: ${song.title}") }
    }

    fun addToQueue(song: Song) {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) {
            playSong(song, listOf(song))
            return
        }
        controller.addMediaItem(MediaItemMapper.toMediaItem(song))
        syncPlayerState()
        _uiState.update { it.copy(statusMessage = "Added to queue: ${song.title}") }
    }

    fun skipToQueueIndex(index: Int) {
        val controller = mediaController ?: return
        if (index in 0 until controller.mediaItemCount) {
            playNextPendingCount = 0
            lastKnownPlayerIndex = index
            controller.seekToDefaultPosition(index)
            controller.play()
            syncPlayerState()
        }
    }

    fun removeFromQueue(index: Int) {
        val controller = mediaController ?: return
        if (index !in 0 until controller.mediaItemCount) return
        val curIdx = controller.currentMediaItemIndex
        if (curIdx >= 0) {
            if (index in (curIdx + 1)..(curIdx + playNextPendingCount)) {
                playNextPendingCount = (playNextPendingCount - 1).coerceAtLeast(0)
            } else if (index < curIdx && lastKnownPlayerIndex > 0) {
                lastKnownPlayerIndex -= 1
            }
        }
        controller.removeMediaItem(index)
        syncPlayerState()
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val controller = mediaController ?: return
        val count = controller.mediaItemCount
        if (fromIndex !in 0 until count || toIndex !in 0 until count || fromIndex == toIndex) return
        playNextPendingCount = 0
        controller.moveMediaItem(fromIndex, toIndex)
        syncPlayerState()
    }

    fun clearUpcomingQueue() {
        val controller = mediaController ?: return
        val count = controller.mediaItemCount
        if (count <= 1) return
        playNextPendingCount = 0
        val currentIdx = controller.currentMediaItemIndex
        if (currentIdx in 0 until count) {
            if (currentIdx + 1 < count) {
                controller.removeMediaItems(currentIdx + 1, count)
            }
            if (currentIdx > 0) {
                controller.removeMediaItems(0, currentIdx)
            }
        } else {
            controller.clearMediaItems()
        }
        syncPlayerState()
        _uiState.update { it.copy(statusMessage = "Cleared upcoming queue") }
    }

    fun setShowNowPlaying(show: Boolean) {
        _uiState.update { it.copy(showNowPlaying = show) }
    }

    fun setShowQueue(show: Boolean) {
        if (show) syncPlayerState()
        _uiState.update { it.copy(showQueue = show) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun syncPosition() {
        val controller = mediaController ?: return
        val pos = controller.currentPosition.coerceAtLeast(0L)
        val dur = controller.duration.takeIf { it > 0L }
            ?: _uiState.value.currentSong?.duration
            ?: 0L
        _uiState.update {
            it.copy(
                positionMs = pos,
                durationMs = dur,
                isPlaying = controller.isPlaying
            )
        }
    }

    private fun syncPlayerState() {
        val controller = mediaController ?: return
        val songsById = _uiState.value.songs.associateBy { it.id }
        val activeItem = controller.currentMediaItem
        val activeId = MediaItemMapper.extractSongId(activeItem)
        val resolvedCurrent = activeId?.let { songsById[it] } ?: _uiState.value.currentSong?.takeIf {
            activeId != null && it.id == activeId
        }

        val queueList = buildList {
            for (i in 0 until controller.mediaItemCount) {
                val item = controller.getMediaItemAt(i)
                val songId = MediaItemMapper.extractSongId(item)
                val matched = songId?.let { songsById[it] }
                val title = matched?.title
                    ?: item.mediaMetadata.title?.toString()
                    ?: "Unknown title"
                val artist = matched?.artist?.ifBlank { "Unknown artist" }
                    ?: item.mediaMetadata.artist?.toString()
                    ?: "Unknown artist"
                add(
                    QueueEntry(
                        index = i,
                        mediaId = item.mediaId,
                        title = title,
                        artist = artist,
                        song = matched
                    )
                )
            }
        }

        val duration = controller.duration.takeIf { it > 0L } ?: resolvedCurrent?.duration ?: 0L
        _uiState.update {
            it.copy(
                currentSong = resolvedCurrent,
                isPlaying = controller.isPlaying,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = duration,
                shuffleEnabled = controller.shuffleModeEnabled,
                repeatMode = SonicRepeatMode.fromPlayerMode(controller.repeatMode),
                queue = queueList,
                currentQueueIndex = controller.currentMediaItemIndex
            )
        }
    }

    companion object {
        const val FAVOURITES_PLAYLIST_ID = "__favourites__"

        fun sortSongs(songs: List<Song>, mode: SortMode): List<Song> {
            val locale = Locale.getDefault()
            return when (mode) {
                SortMode.NAME -> songs.sortedBy { it.title.lowercase(locale) }
                SortMode.ARTIST -> songs.sortedWith(
                    compareBy<Song> { it.artist.ifBlank { "zzz" }.lowercase(locale) }
                        .thenBy { it.title.lowercase(locale) }
                )
                SortMode.DURATION -> songs.sortedByDescending { it.duration }
                SortMode.RECENTLY_ADDED -> songs.sortedWith(
                    compareByDescending<Song> { it.dateAdded }
                        .thenByDescending { it.id }
                )
            }
        }

        fun filterSongs(songs: List<Song>, query: String): List<Song> {
            if (query.isBlank()) return songs
            return songs.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.artist.contains(query, ignoreCase = true) ||
                    it.album.contains(query, ignoreCase = true) ||
                    it.folderName.contains(query, ignoreCase = true) ||
                    it.relativePath.contains(query, ignoreCase = true)
            }
        }
    }
}
