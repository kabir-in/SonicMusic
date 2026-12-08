package com.sonic.music.data

import android.content.Context
import android.content.SharedPreferences
import com.sonic.music.model.SonicRepeatMode
import com.sonic.music.model.SortMode
import com.sonic.music.model.UserPlaylist
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class PreferencesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isDarkTheme(): Boolean = prefs.getBoolean(KEY_DARK_THEME, true)

    fun setDarkTheme(dark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, dark).apply()
    }

    fun getFavorites(): Set<Long> {
        val raw = prefs.getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet()
        return raw.mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun saveFavorites(favorites: Set<Long>) {
        prefs.edit().putStringSet(KEY_FAVORITES, favorites.map { it.toString() }.toSet()).apply()
    }

    fun toggleFavorite(songId: Long): Set<Long> {
        val current = getFavorites()
        val updated = if (current.contains(songId)) current - songId else current + songId
        saveFavorites(updated)
        return updated
    }

    fun getPlaylists(): List<UserPlaylist> {
        val raw = prefs.getString(KEY_PLAYLISTS_JSON, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val createdAt = obj.optLong("createdAt", 0L)
                    val idsArray = obj.optJSONArray("songIds") ?: JSONArray()
                    val songIds = buildList {
                        for (j in 0 until idsArray.length()) {
                            val songId = idsArray.optLong(j, -1L)
                            if (songId >= 0L) add(songId)
                        }
                    }
                    add(UserPlaylist(id = id, name = name, songIds = songIds, createdAt = createdAt))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun savePlaylists(playlists: List<UserPlaylist>) {
        val array = JSONArray()
        playlists.forEach { playlist ->
            val obj = JSONObject().apply {
                put("id", playlist.id)
                put("name", playlist.name)
                put("createdAt", playlist.createdAt)
                put("songIds", JSONArray().apply {
                    playlist.songIds.forEach { put(it) }
                })
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_PLAYLISTS_JSON, array.toString()).apply()
    }

    fun createPlaylist(name: String, initialSongIds: List<Long> = emptyList()): Result<UserPlaylist> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Playlist name cannot be empty."))
        }
        val existing = getPlaylists()
        if (existing.any { it.name.equals(trimmed, ignoreCase = true) }) {
            return Result.failure(IllegalArgumentException("A playlist named \"$trimmed\" already exists."))
        }
        val created = UserPlaylist(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            songIds = initialSongIds.distinct(),
            createdAt = System.currentTimeMillis()
        )
        savePlaylists(existing + created)
        return Result.success(created)
    }

    fun renamePlaylist(playlistId: String, newName: String): Result<List<UserPlaylist>> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Playlist name cannot be empty."))
        }
        val existing = getPlaylists()
        if (existing.any { it.id != playlistId && it.name.equals(trimmed, ignoreCase = true) }) {
            return Result.failure(IllegalArgumentException("A playlist named \"$trimmed\" already exists."))
        }
        val updated = existing.map {
            if (it.id == playlistId) it.copy(name = trimmed) else it
        }
        savePlaylists(updated)
        return Result.success(updated)
    }

    fun deletePlaylist(playlistId: String): List<UserPlaylist> {
        val updated = getPlaylists().filterNot { it.id == playlistId }
        savePlaylists(updated)
        return updated
    }

    fun addSongToPlaylist(playlistId: String, songId: Long): Pair<List<UserPlaylist>, Boolean> {
        var added = false
        val updated = getPlaylists().map { playlist ->
            if (playlist.id == playlistId) {
                if (playlist.songIds.contains(songId)) {
                    playlist
                } else {
                    added = true
                    playlist.copy(songIds = playlist.songIds + songId)
                }
            } else {
                playlist
            }
        }
        if (added) savePlaylists(updated)
        return updated to added
    }

    fun removeSongFromPlaylist(playlistId: String, songId: Long): List<UserPlaylist> {
        val updated = getPlaylists().map { playlist ->
            if (playlist.id == playlistId) {
                playlist.copy(songIds = playlist.songIds.filterNot { it == songId })
            } else {
                playlist
            }
        }
        savePlaylists(updated)
        return updated
    }

    fun removeFromFavorites(songId: Long): Set<Long> {
        val current = getFavorites()
        if (!current.contains(songId)) return current
        val updated = current - songId
        saveFavorites(updated)
        return updated
    }

    fun removeSongFromAllPlaylists(songId: Long): List<UserPlaylist> {
        val current = getPlaylists()
        val updated = current.map { playlist ->
            if (playlist.songIds.contains(songId)) {
                playlist.copy(songIds = playlist.songIds.filterNot { it == songId })
            } else {
                playlist
            }
        }
        if (updated != current) savePlaylists(updated)
        return updated
    }

    fun getSortMode(): SortMode = SortMode.fromLabel(prefs.getString(KEY_SORT_MODE, SortMode.NAME.label))

    fun setSortMode(mode: SortMode) {
        prefs.edit().putString(KEY_SORT_MODE, mode.label).apply()
    }

    fun isShuffleEnabled(): Boolean = prefs.getBoolean(KEY_SHUFFLE_ENABLED, false)

    fun setShuffleEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHUFFLE_ENABLED, enabled).apply()
    }

    fun getRepeatMode(): SonicRepeatMode =
        SonicRepeatMode.fromName(prefs.getString(KEY_REPEAT_MODE, SonicRepeatMode.OFF.name))

    fun setRepeatMode(mode: SonicRepeatMode) {
        prefs.edit().putString(KEY_REPEAT_MODE, mode.name).apply()
    }

    fun isFolderTreeMode(): Boolean = prefs.getBoolean(KEY_FOLDER_TREE_MODE, false)

    fun setFolderTreeMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FOLDER_TREE_MODE, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "sonic_settings"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_PLAYLISTS_JSON = "user_playlists_json"
        private const val KEY_SORT_MODE = "sort_mode"
        private const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"
        private const val KEY_REPEAT_MODE = "repeat_mode"
        private const val KEY_FOLDER_TREE_MODE = "folder_tree_mode"
    }
}
