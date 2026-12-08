package com.sonic.music.model

import android.net.Uri
import androidx.media3.common.Player

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long = 0L,
    val duration: Long,
    val uri: Uri,
    val folder: String,
    val folderName: String = folder.substringAfterLast('/').ifBlank { "Internal storage" },
    val relativePath: String = folder,
    val filePath: String = "",
    val sizeBytes: Long = 0L,
    val mimeType: String = "",
    val dateAdded: Long = 0L,
    val dateModified: Long = 0L
)

data class SongDetails(
    val song: Song,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val dateTimestampMs: Long? = null,
    val year: String? = null,
    val trackNumber: String? = null
)

data class UserPlaylist(
    val id: String,
    val name: String,
    val songIds: List<Long>,
    val createdAt: Long = System.currentTimeMillis()
)

data class QueueEntry(
    val index: Int,
    val mediaId: String,
    val title: String,
    val artist: String,
    val song: Song?
)

enum class LibraryTab(val label: String) {
    TRACKS("Tracks"),
    PLAYLISTS("Playlists"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders")
}

enum class SortMode(val label: String) {
    NAME("Name"),
    ARTIST("Artist"),
    DURATION("Duration"),
    RECENTLY_ADDED("Recently added");

    companion object {
        fun fromLabel(label: String?): SortMode =
            entries.firstOrNull { it.label == label || it.name == label } ?: NAME
    }
}

enum class SonicRepeatMode(val playerRepeatMode: Int, val label: String) {
    OFF(Player.REPEAT_MODE_OFF, "Repeat off"),
    ALL(Player.REPEAT_MODE_ALL, "Repeat all"),
    ONE(Player.REPEAT_MODE_ONE, "Repeat one");

    fun next(): SonicRepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    companion object {
        fun fromPlayerMode(mode: Int): SonicRepeatMode = when (mode) {
            Player.REPEAT_MODE_ALL -> ALL
            Player.REPEAT_MODE_ONE -> ONE
            else -> OFF
        }

        fun fromName(name: String?): SonicRepeatMode =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}

data class FolderSubdirectory(
    val path: String,
    val name: String,
    val songCount: Int
)
