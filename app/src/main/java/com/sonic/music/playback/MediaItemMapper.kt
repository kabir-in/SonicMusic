package com.sonic.music.playback

import android.content.ContentUris
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.sonic.music.model.Song

object MediaItemMapper {

    private const val EXTRA_SONG_ID = "sonic_song_id"

    fun toMediaItem(song: Song): MediaItem {
        val extras = Bundle().apply {
            putLong(EXTRA_SONG_ID, song.id)
        }
        val artworkUri = if (song.albumId > 0L) {
            ContentUris.withAppendedId(
                Uri.parse("content://media/external/audio/albumart"),
                song.albumId
            )
        } else null

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist.ifBlank { "Unknown artist" })
            .setAlbumTitle(song.album.ifBlank { "Unknown album" })
            .setExtras(extras)

        if (artworkUri != null) {
            metadataBuilder.setArtworkUri(artworkUri)
        }

        return MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(song.uri)
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    private const val ARG_SONG_ID = "song_id"
    private const val ARG_SONG_URI = "song_uri"
    private const val ARG_SONG_TITLE = "song_title"
    private const val ARG_SONG_ARTIST = "song_artist"
    private const val ARG_SONG_ALBUM = "song_album"
    private const val ARG_SONG_ALBUM_ID = "song_album_id"
    const val ARG_PENDING_PLAY_NEXT_COUNT = "pending_play_next_count"

    fun toPlayNextBundle(song: Song, pendingPlayNextCount: Int): Bundle = Bundle().apply {
        putLong(ARG_SONG_ID, song.id)
        putString(ARG_SONG_URI, song.uri.toString())
        putString(ARG_SONG_TITLE, song.title)
        putString(ARG_SONG_ARTIST, song.artist)
        putString(ARG_SONG_ALBUM, song.album)
        putLong(ARG_SONG_ALBUM_ID, song.albumId)
        putInt(ARG_PENDING_PLAY_NEXT_COUNT, pendingPlayNextCount)
    }

    fun fromPlayNextBundle(bundle: Bundle): MediaItem? {
        val uriString = bundle.getString(ARG_SONG_URI) ?: return null
        val songId = bundle.getLong(ARG_SONG_ID, -1L)
        if (songId < 0L) return null
        val title = bundle.getString(ARG_SONG_TITLE).orEmpty()
        val artist = bundle.getString(ARG_SONG_ARTIST).orEmpty()
        val album = bundle.getString(ARG_SONG_ALBUM).orEmpty()
        val albumId = bundle.getLong(ARG_SONG_ALBUM_ID, 0L)

        val extras = Bundle().apply {
            putLong(EXTRA_SONG_ID, songId)
        }
        val artworkUri = if (albumId > 0L) {
            ContentUris.withAppendedId(
                Uri.parse("content://media/external/audio/albumart"),
                albumId
            )
        } else null

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist.ifBlank { "Unknown artist" })
            .setAlbumTitle(album.ifBlank { "Unknown album" })
            .setExtras(extras)
        if (artworkUri != null) {
            metadataBuilder.setArtworkUri(artworkUri)
        }

        return MediaItem.Builder()
            .setMediaId(songId.toString())
            .setUri(Uri.parse(uriString))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    fun extractSongId(item: MediaItem?): Long? {
        if (item == null) return null
        return item.mediaId.toLongOrNull()
            ?: item.mediaMetadata.extras?.getLong(EXTRA_SONG_ID, -1L)?.takeIf { it >= 0L }
    }
}
