package com.sonic.music.data

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import com.sonic.music.model.FolderSubdirectory
import com.sonic.music.model.Song
import com.sonic.music.model.SongDetails
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

sealed class MetadataWriteResult {
    data class Success(val updatedSong: Song) : MetadataWriteResult()
    data class RequiresIntentPermission(val intentSender: IntentSender) : MetadataWriteResult()
    data object RequiresLegacyWritePermission : MetadataWriteResult()
    data class Failure(val reason: String) : MetadataWriteResult()
}

sealed class DeleteSongResult {
    data object Deleted : DeleteSongResult()
    data class RequiresIntentPermission(val intentSender: IntentSender, val systemHandlesDelete: Boolean) : DeleteSongResult()
    data object RequiresLegacyWritePermission : DeleteSongResult()
    data class Failure(val reason: String) : DeleteSongResult()
}

object LibraryRepository {

    fun scanSongs(resolver: ContentResolver): List<Song> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val columns = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val result = mutableListOf<Song>()
        resolver.query(
            collection,
            columns,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val dateModifiedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val duration = cursor.getLong(durationCol)
                if (duration <= 0L) continue

                val dataPath = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                val displayName = if (displayNameCol >= 0) cursor.getString(displayNameCol).orEmpty() else ""

                val folderPath = resolveFolderPath(dataPath, relPath)
                val cleanRelative = formatRelativePath(folderPath)
                val folderDisplayName = cleanRelative.substringAfterLast('/')
                    .ifBlank { "Internal storage" }

                val rawTitle = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                val fallbackFileTitle = displayName.substringBeforeLast('.').takeIf { it.isNotBlank() }
                val title = rawTitle ?: fallbackFileTitle ?: "Untitled track"
                val artist = cursor.getString(artistCol)
                    ?.takeUnless { it.isBlank() || it == "<unknown>" } ?: ""
                val album = cursor.getString(albumCol)
                    ?.takeUnless { it.isBlank() || it == "<unknown>" } ?: ""

                result += Song(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0L,
                    duration = duration,
                    uri = ContentUris.withAppendedId(collection, id),
                    folder = folderPath,
                    folderName = folderDisplayName,
                    relativePath = cleanRelative,
                    filePath = dataPath,
                    sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                    mimeType = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else "",
                    dateAdded = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L,
                    dateModified = if (dateModifiedCol >= 0) cursor.getLong(dateModifiedCol) else 0L
                )
            }
        }
        return result
    }

    fun querySongById(resolver: ContentResolver, songId: Long): Song? {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val columns = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        resolver.query(
            collection,
            columns,
            "${MediaStore.Audio.Media._ID} = ?",
            arrayOf(songId.toString()),
            null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
            val duration = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION))
            val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
            val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val dateModifiedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)

            val dataPath = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
            val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
            val displayName = if (displayNameCol >= 0) cursor.getString(displayNameCol).orEmpty() else ""
            val folderPath = resolveFolderPath(dataPath, relPath)
            val cleanRelative = formatRelativePath(folderPath)
            val folderDisplayName = cleanRelative.substringAfterLast('/').ifBlank { "Internal storage" }

            val rawTitle = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE))
                ?.takeIf { it.isNotBlank() }
            val fallbackFileTitle = displayName.substringBeforeLast('.').takeIf { it.isNotBlank() }

            return Song(
                id = id,
                title = rawTitle ?: fallbackFileTitle ?: "Untitled track",
                artist = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST))
                    ?.takeUnless { it.isBlank() || it == "<unknown>" } ?: "",
                album = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM))
                    ?.takeUnless { it.isBlank() || it == "<unknown>" } ?: "",
                albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0L,
                duration = duration,
                uri = ContentUris.withAppendedId(collection, id),
                folder = folderPath,
                folderName = folderDisplayName,
                relativePath = cleanRelative,
                filePath = dataPath,
                sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                mimeType = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else "",
                dateAdded = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L,
                dateModified = if (dateModifiedCol >= 0) cursor.getLong(dateModifiedCol) else 0L
            )
        }
        return null
    }

    fun resolveFolderPath(dataPath: String, relativePath: String): String {
        val fromData = dataPath.trim().trimEnd('/')
            .substringBeforeLast('/', "")
            .trimEnd('/')
        if (fromData.isNotBlank()) return fromData

        val normalizedRel = relativePath.trim().trim('/')
        return if (normalizedRel.isNotBlank()) "/storage/emulated/0/$normalizedRel" else ""
    }

    fun formatRelativePath(folderPath: String): String {
        val trimmed = folderPath.trim().trimEnd('/')
        return when {
            trimmed.isBlank() -> ""
            trimmed == "Internal storage" -> "Internal storage"
            trimmed == "/storage/emulated/0" || trimmed == "/sdcard" -> "Internal storage"
            trimmed.startsWith("/storage/emulated/0/") ->
                trimmed.removePrefix("/storage/emulated/0/").ifBlank { "Internal storage" }
            trimmed.startsWith("/sdcard/") ->
                trimmed.removePrefix("/sdcard/").ifBlank { "Internal storage" }
            trimmed.startsWith("/storage/") -> {
                val rest = trimmed.removePrefix("/storage/")
                val volume = rest.substringBefore('/')
                val sub = rest.substringAfter('/', "")
                if (sub.isBlank()) "Storage ($volume)" else "$volume/$sub"
            }
            else -> trimmed.trimStart('/').ifBlank { "" }
        }
    }

    fun computeFolderTreeChildren(
        songs: List<Song>,
        currentPathPrefix: String
    ): Pair<List<FolderSubdirectory>, List<Song>> {
        val normalizedPrefix = currentPathPrefix.trim('/')
        val subdirsMap = linkedMapOf<String, MutableList<Song>>()
        val directSongs = mutableListOf<Song>()

        for (song in songs) {
            val rel = if (song.relativePath == "Internal storage" || song.relativePath.isBlank()) {
                ""
            } else {
                song.relativePath.trim('/')
            }
            if (normalizedPrefix.isEmpty()) {
                if (rel.isEmpty()) {
                    directSongs += song
                } else {
                    val topSegment = rel.substringBefore('/')
                    subdirsMap.getOrPut(topSegment) { mutableListOf() } += song
                }
            } else if (rel == normalizedPrefix) {
                directSongs += song
            } else if (rel.startsWith("$normalizedPrefix/")) {
                val remainder = rel.removePrefix("$normalizedPrefix/")
                val nextSegment = remainder.substringBefore('/')
                val childPath = "$normalizedPrefix/$nextSegment"
                subdirsMap.getOrPut(childPath) { mutableListOf() } += song
            }
        }

        val subdirs = subdirsMap.entries
            .map { (path, groupSongs) ->
                FolderSubdirectory(
                    path = path,
                    name = path.substringAfterLast('/'),
                    songCount = groupSongs.size
                )
            }
            .sortedBy { it.name.lowercase(Locale.getDefault()) }

        return subdirs to directSongs
    }

    fun loadSongDetails(context: Context, song: Song): SongDetails {
        val retriever = MediaMetadataRetriever()
        var bitrateKbps: Int? = null
        var sampleRateHz: Int? = null
        var mimeFromFile: String? = null
        var year: String? = null
        var track: String? = null

        try {
            retriever.setDataSource(context, song.uri)
            bitrateKbps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull()?.takeIf { it > 0 }?.let { it / 1000 }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                sampleRateHz = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull()?.takeIf { it > 0 }
            }
            mimeFromFile = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?.takeIf { it.isNotBlank() }
            year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?.takeIf { it.isNotBlank() }
            track = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        if (sampleRateHz == null || bitrateKbps == null) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, song.uri, null)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val trackMime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (trackMime.startsWith("audio/")) {
                        if (sampleRateHz == null && format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRateHz = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).takeIf { it > 0 }
                        }
                        if (bitrateKbps == null && format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            bitrateKbps = (format.getInteger(MediaFormat.KEY_BIT_RATE) / 1000).takeIf { it > 0 }
                        }
                        if (mimeFromFile == null && trackMime.isNotBlank()) {
                            mimeFromFile = trackMime
                        }
                        break
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    extractor.release()
                } catch (_: Exception) {
                }
            }
        }

        val resolvedSong = if (song.mimeType.isBlank() && !mimeFromFile.isNullOrBlank()) {
            song.copy(mimeType = mimeFromFile)
        } else {
            song
        }

        return SongDetails(
            song = resolvedSong,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            dateTimestampMs = resolveSongTimestampMs(resolvedSong),
            year = year,
            trackNumber = track
        )
    }

    fun resolveSongTimestampMs(song: Song): Long? {
        val rawModified = song.dateModified
        if (rawModified > 0L) {
            return toEpochMillis(rawModified)
        }
        if (song.filePath.isNotBlank()) {
            try {
                val file = File(song.filePath)
                if (file.exists()) {
                    val lastMod = file.lastModified()
                    if (lastMod > 0L) return lastMod
                }
            } catch (_: Exception) {
            }
        }
        val rawAdded = song.dateAdded
        if (rawAdded > 0L) {
            return toEpochMillis(rawAdded)
        }
        return null
    }

    private fun toEpochMillis(rawTimestamp: Long): Long =
        if (rawTimestamp < 10_000_000_000L) rawTimestamp * 1000L else rawTimestamp

    fun formatDateTime(
        timestampMs: Long?,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        if (timestampMs == null || timestampMs <= 0L) return "Not available"
        val formatter = SimpleDateFormat("d MMMM yyyy 'at' h:mm a", Locale.US).apply {
            this.timeZone = timeZone
        }
        return formatter.format(Date(toEpochMillis(timestampMs)))
    }

    fun requestWriteApprovalIfNeeded(context: Context, song: Song): MetadataWriteResult? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pi: PendingIntent = MediaStore.createWriteRequest(
                context.contentResolver,
                listOf(song.uri)
            )
            return MetadataWriteResult.RequiresIntentPermission(pi.intentSender)
        }
        return null
    }

    fun updateSongMetadata(
        context: Context,
        song: Song,
        newTitle: String,
        newArtist: String,
        newAlbum: String,
        hasLegacyWritePermission: Boolean,
        writeApprovedViaSystemDialog: Boolean
    ): MetadataWriteResult {
        val trimmedTitle = newTitle.trim()
        val trimmedArtist = newArtist.trim()
        val trimmedAlbum = newAlbum.trim()

        if (trimmedTitle.isEmpty()) {
            return MetadataWriteResult.Failure("Song title cannot be empty.")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !writeApprovedViaSystemDialog) {
            val pi = MediaStore.createWriteRequest(context.contentResolver, listOf(song.uri))
            return MetadataWriteResult.RequiresIntentPermission(pi.intentSender)
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !hasLegacyWritePermission) {
            return MetadataWriteResult.RequiresLegacyWritePermission
        }

        val resolver = context.contentResolver
        var fileTagWritten = false
        var fileWriteFailureReason: String? = null

        val isMp3 = song.mimeType.equals("audio/mpeg", ignoreCase = true) ||
            song.filePath.endsWith(".mp3", ignoreCase = true)

        if (isMp3) {
            try {
                fileTagWritten = writeMp3Id3v2Tags(
                    context = context,
                    uri = song.uri,
                    title = trimmedTitle,
                    artist = trimmedArtist,
                    album = trimmedAlbum
                )
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                    val rse = e as? RecoverableSecurityException
                    if (rse != null) {
                        return MetadataWriteResult.RequiresIntentPermission(
                            rse.userAction.actionIntent.intentSender
                        )
                    }
                }
                fileWriteFailureReason = e.localizedMessage ?: "Write permission denied."
            } catch (e: Exception) {
                fileWriteFailureReason = e.localizedMessage ?: "Unable to write tags to MP3 file."
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.TITLE, trimmedTitle)
            put(MediaStore.Audio.Media.ARTIST, trimmedArtist)
            put(MediaStore.Audio.Media.ALBUM, trimmedAlbum)
        }

        var mediaStoreRowsUpdated = 0
        var mediaStoreError: String? = null
        try {
            mediaStoreRowsUpdated = resolver.update(song.uri, values, null, null)
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                val rse = e as? RecoverableSecurityException
                if (rse != null) {
                    return MetadataWriteResult.RequiresIntentPermission(
                        rse.userAction.actionIntent.intentSender
                    )
                }
            }
            mediaStoreError = e.localizedMessage ?: "Permission denied while updating MediaStore."
        } catch (e: IllegalArgumentException) {
            // Android 11+ MediaStore rejects mutating Artist/Album directly on non-owned columns;
            // retry TITLE-only if MP3 tags were already written or if artist/album were unchanged.
            val artistAndAlbumUnchanged =
                trimmedArtist == song.artist.trim() && trimmedAlbum == song.album.trim()
            if (fileTagWritten || artistAndAlbumUnchanged) {
                try {
                    val titleOnly = ContentValues().apply {
                        put(MediaStore.Audio.Media.TITLE, trimmedTitle)
                    }
                    mediaStoreRowsUpdated = resolver.update(song.uri, titleOnly, null, null)
                } catch (inner: Exception) {
                    mediaStoreError = inner.localizedMessage
                        ?: "Android MediaStore rejected updating metadata for this file."
                }
            } else {
                mediaStoreError = e.localizedMessage
                    ?: "Android MediaStore does not allow editing Artist/Album for this file format."
            }
        } catch (e: Exception) {
            mediaStoreError = e.localizedMessage ?: "Failed to update MediaStore metadata."
        }

        if (fileTagWritten && song.filePath.isNotBlank()) {
            try {
                val scanLatch = CountDownLatch(1)
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(song.filePath),
                    null
                ) { _, _ -> scanLatch.countDown() }
                scanLatch.await(1500L, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }

        val requeried = try {
            querySongById(resolver, song.id)
        } catch (_: Exception) {
            null
        }

        val persistedInMediaStore = requeried != null &&
            requeried.title == trimmedTitle &&
            requeried.artist == trimmedArtist &&
            requeried.album == trimmedAlbum

        return when {
            fileTagWritten || persistedInMediaStore -> {
                val finalSong = (requeried ?: song).copy(
                    title = trimmedTitle,
                    artist = trimmedArtist,
                    album = trimmedAlbum
                )
                MetadataWriteResult.Success(finalSong)
            }
            else -> {
                val reason = fileWriteFailureReason
                    ?: mediaStoreError
                    ?: if (!isMp3) {
                        "Writing Artist/Album tags directly to ${song.mimeType.ifBlank { "this" }} audio files is not supported by Android MediaStore."
                    } else if (mediaStoreRowsUpdated == 0 || requeried == null) {
                        "Could not persist metadata changes to the audio file."
                    } else {
                        "Changes were not saved to the audio file."
                    }
                MetadataWriteResult.Failure(reason)
            }
        }
    }

    fun deleteSongFromDevice(
        context: Context,
        song: Song,
        hasLegacyWritePermission: Boolean
    ): DeleteSongResult {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return try {
                val pi = MediaStore.createDeleteRequest(resolver, listOf(song.uri))
                DeleteSongResult.RequiresIntentPermission(
                    intentSender = pi.intentSender,
                    systemHandlesDelete = true
                )
            } catch (e: Exception) {
                DeleteSongResult.Failure(e.localizedMessage ?: "Could not initiate system delete confirmation.")
            }
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !hasLegacyWritePermission) {
            return DeleteSongResult.RequiresLegacyWritePermission
        }

        return try {
            val rows = resolver.delete(song.uri, null, null)
            if (rows > 0) {
                if (song.filePath.isNotBlank()) {
                    try {
                        val file = File(song.filePath)
                        if (file.exists()) file.delete()
                    } catch (_: Exception) {
                    }
                }
                DeleteSongResult.Deleted
            } else {
                DeleteSongResult.Failure("Audio file could not be deleted from MediaStore.")
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                val rse = e as? RecoverableSecurityException
                if (rse != null) {
                    return DeleteSongResult.RequiresIntentPermission(
                        intentSender = rse.userAction.actionIntent.intentSender,
                        systemHandlesDelete = false
                    )
                }
            }
            DeleteSongResult.Failure(e.localizedMessage ?: "Permission denied to delete this audio file.")
        } catch (e: Exception) {
            DeleteSongResult.Failure(e.localizedMessage ?: "Failed to delete audio file.")
        }
    }

    fun performPostApprovalDeleteApi29(context: Context, song: Song): DeleteSongResult {
        return try {
            val rows = context.contentResolver.delete(song.uri, null, null)
            if (rows > 0) {
                if (song.filePath.isNotBlank()) {
                    try {
                        val file = File(song.filePath)
                        if (file.exists()) file.delete()
                    } catch (_: Exception) {
                    }
                }
                DeleteSongResult.Deleted
            } else {
                DeleteSongResult.Failure("Audio file could not be deleted after permission approval.")
            }
        } catch (e: Exception) {
            DeleteSongResult.Failure(e.localizedMessage ?: "Failed to delete audio file.")
        }
    }

    /**
     * Safely updates TIT2 (Title), TPE1 (Artist), and TALB (Album) in an MP3 file's ID3v2 tag
     * while preserving all other frames (including APIC album art) and all audio payload bytes.
     */
    internal fun writeMp3Id3v2Tags(
        context: Context,
        uri: Uri,
        title: String,
        artist: String,
        album: String
    ): Boolean {
        val tempAudioFile = File.createTempFile("sonic_audio_", ".tmp", context.cacheDir)
        return try {
            val originalPfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return false
            val newTagBytes: ByteArray
            originalPfd.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { input ->
                    val header = ByteArray(10)
                    val headerRead = readFully(input, header)
                    val hasId3 = headerRead == 10 &&
                        header[0] == 'I'.code.toByte() &&
                        header[1] == 'D'.code.toByte() &&
                        header[2] == '3'.code.toByte()

                    val preservedFrames = mutableListOf<ByteArray>()
                    if (hasId3) {
                        val majorVersion = header[3].toInt() and 0xFF
                        val flags = header[5].toInt() and 0xFF
                        // Only parse standard ID3v2.3 or ID3v2.4 without unsync/extended header/footer
                        if ((majorVersion != 3 && majorVersion != 4) || (flags and 0xD0) != 0) {
                            return false
                        }
                        val tagSize = decodeSynchsafeInt(header, 6)
                        if (tagSize < 0 || tagSize > 32 * 1024 * 1024) return false

                        val tagBody = ByteArray(tagSize)
                        val bodyRead = readFully(input, tagBody)
                        if (bodyRead < tagSize) return false

                        parsePreservedId3Frames(tagBody, majorVersion, preservedFrames)
                    } else if (headerRead > 0) {
                        // No ID3v2 header: prepend those read bytes to temp audio file
                        FileOutputStream(tempAudioFile).use { tempOut ->
                            tempOut.write(header, 0, headerRead)
                            input.copyTo(tempOut)
                        }
                        newTagBytes = buildId3v23Tag(
                            preservedFrames = emptyList(),
                            title = title,
                            artist = artist,
                            album = album
                        )
                        writeTagAndAudioBack(context, uri, newTagBytes, tempAudioFile)
                        return true
                    }

                    FileOutputStream(tempAudioFile).use { tempOut ->
                        input.copyTo(tempOut)
                    }
                    newTagBytes = buildId3v23Tag(
                        preservedFrames = preservedFrames,
                        title = title,
                        artist = artist,
                        album = album
                    )
                }
            }

            writeTagAndAudioBack(context, uri, newTagBytes, tempAudioFile)
            true
        } finally {
            tempAudioFile.delete()
        }
    }

    private fun writeTagAndAudioBack(
        context: Context,
        uri: Uri,
        tagBytes: ByteArray,
        audioPayloadFile: File
    ) {
        val writePfd = context.contentResolver.openFileDescriptor(uri, "rw")
            ?: throw IllegalStateException("Cannot open audio file for writing.")
        writePfd.use { pfd ->
            FileOutputStream(pfd.fileDescriptor).use { out ->
                out.channel.position(0L)
                out.write(tagBytes)
                FileInputStream(audioPayloadFile).use { audioIn ->
                    audioIn.copyTo(out)
                }
                out.flush()
                out.channel.truncate(tagBytes.size.toLong() + audioPayloadFile.length())
            }
        }
    }

    internal fun buildId3v23Tag(
        preservedFrames: List<ByteArray>,
        title: String,
        artist: String,
        album: String
    ): ByteArray {
        val body = ByteArrayOutputStream()
        for (frame in preservedFrames) {
            body.write(frame)
        }
        body.write(buildId3v23TextFrame("TIT2", title))
        if (artist.isNotEmpty()) {
            body.write(buildId3v23TextFrame("TPE1", artist))
        }
        if (album.isNotEmpty()) {
            body.write(buildId3v23TextFrame("TALB", album))
        }
        // 256 bytes padding for future tag edits
        val padding = ByteArray(256)
        body.write(padding)

        val bodyBytes = body.toByteArray()
        val header = ByteArray(10)
        header[0] = 'I'.code.toByte()
        header[1] = 'D'.code.toByte()
        header[2] = '3'.code.toByte()
        header[3] = 3
        header[4] = 0
        header[5] = 0
        encodeSynchsafeInt(bodyBytes.size, header, 6)
        return header + bodyBytes
    }

    private fun buildId3v23TextFrame(frameId: String, text: String): ByteArray {
        val textBytes = text.toByteArray(StandardCharsets.UTF_16LE)
        val payload = ByteArray(3 + textBytes.size)
        payload[0] = 0x01 // UTF-16 with BOM
        payload[1] = 0xFF.toByte()
        payload[2] = 0xFE.toByte()
        System.arraycopy(textBytes, 0, payload, 3, textBytes.size)

        val frameHeader = ByteArray(10)
        val idBytes = frameId.toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(idBytes, 0, frameHeader, 0, 4)
        ByteBuffer.wrap(frameHeader, 4, 4).putInt(payload.size)
        return frameHeader + payload
    }

    private fun parsePreservedId3Frames(
        tagBody: ByteArray,
        majorVersion: Int,
        outFrames: MutableList<ByteArray>
    ) {
        var pos = 0
        while (pos + 10 <= tagBody.size) {
            if (tagBody[pos] == 0.toByte()) break
            val frameId = String(tagBody, pos, 4, StandardCharsets.US_ASCII)
            if (!frameId.all { it in 'A'..'Z' || it in '0'..'9' }) break

            val frameSize = if (majorVersion == 4) {
                decodeSynchsafeInt(tagBody, pos + 4)
            } else {
                ByteBuffer.wrap(tagBody, pos + 4, 4).int
            }
            if (frameSize <= 0 || pos + 10 + frameSize > tagBody.size) break

            if (frameId != "TIT2" && frameId != "TPE1" && frameId != "TALB") {
                val frameBytes = tagBody.copyOfRange(pos, pos + 10 + frameSize)
                if (majorVersion == 4) {
                    // Rewrite size header as regular 32-bit int for ID3v2.3 compatibility
                    ByteBuffer.wrap(frameBytes, 4, 4).putInt(frameSize)
                }
                outFrames += frameBytes
            }
            pos += 10 + frameSize
        }
    }

    private fun decodeSynchsafeInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun encodeSynchsafeInt(value: Int, out: ByteArray, offset: Int) {
        out[offset] = ((value shr 21) and 0x7F).toByte()
        out[offset + 1] = ((value shr 14) and 0x7F).toByte()
        out[offset + 2] = ((value shr 7) and 0x7F).toByte()
        out[offset + 3] = (value and 0x7F).toByte()
    }

    private fun readFully(input: FileInputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        return total
    }

    fun loadAlbumArtBytes(context: Context, song: Song): ByteArray? {
        val retriever = MediaMetadataRetriever()
        val embedded = try {
            retriever.setDataSource(context, song.uri)
            retriever.embeddedPicture
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        if (embedded != null && embedded.isNotEmpty()) return embedded

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val bmp = context.contentResolver.loadThumbnail(song.uri, Size(512, 512), null)
                val stream = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, stream)
                return stream.toByteArray()
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun decodeSampledBitmap(bytes: ByteArray, reqSizePx: Int = 512): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var inSampleSize = 1
            while (bounds.outWidth / inSampleSize > reqSizePx * 2 ||
                bounds.outHeight / inSampleSize > reqSizePx * 2
            ) {
                inSampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        }
    }

    fun formatDuration(ms: Long): String {
        val sec = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val hours = sec / 3600
        val minutes = (sec % 3600) / 60
        val seconds = sec % 60
        return if (hours > 0) {
            String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Not available"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.getDefault(), "%.2f MB", mb)
            else -> String.format(Locale.getDefault(), "%.0f KB", kb)
        }
    }
}
