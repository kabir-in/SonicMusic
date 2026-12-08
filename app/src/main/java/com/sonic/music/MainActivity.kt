package com.sonic.music

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private val Bg = Color(0xFF10131C)
private val Card = Color(0xFF202634)
private val Mint = Color(0xFF8BE9C5)

private data class Song(
    val id: Long, val title: String, val artist: String,
    val album: String, val duration: Long, val uri: android.net.Uri
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Bg, surface = Card, primary = Mint,
                onPrimary = Bg, onBackground = Color.White, onSurface = Color.White
            )) { SonicMusicScreen(contentResolver) }
        }
    }
}

@Composable
private fun SonicMusicScreen(resolver: ContentResolver) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var permitted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED)
    }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var current by remember { mutableStateOf<Song?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var loading by remember { mutableStateOf(false) }
    var scanKey by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                current = songs.firstOrNull { it.id.toString() == mediaItem?.mediaId }
                duration = player.duration.coerceAtLeast(0L)
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }

    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permitted = it
        if (!it) error = "Music permission is needed to read audio files on this phone."
    }

    LaunchedEffect(permitted, scanKey) {
        if (permitted) {
            loading = true
            error = null
            try { songs = withContext(Dispatchers.IO) { scanSongs(resolver) } }
            catch (e: Exception) { error = e.localizedMessage ?: "Could not scan music." }
            finally { loading = false }
        }
    }

    LaunchedEffect(player) {
        while (true) {
            if (player.isPlaying) {
                position = player.currentPosition.coerceAtLeast(0L)
                duration = player.duration.coerceAtLeast(0L)
            }
            delay(500)
        }
    }

    val shown = remember(songs, search) {
        if (search.isBlank()) songs else songs.filter {
            it.title.contains(search, true) || it.artist.contains(search, true) || it.album.contains(search, true)
        }
    }

    fun start(song: Song) {
        val index = songs.indexOfFirst { it.id == song.id }
        if (index < 0) return
        val queue = songs.map {
            MediaItem.Builder().setMediaId(it.id.toString()).setUri(it.uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(it.title).setArtist(it.artist).setAlbumTitle(it.album).build())
                .build()
        }
        player.setMediaItems(queue, index, 0L)
        player.prepare()
        player.play()
        current = song
        position = 0L
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("SONIC", color = Mint, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp)
        Spacer(Modifier.height(22.dp))
        Text("Your music.", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Your experience.", color = Color.LightGray, fontSize = 27.sp)
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("YOUR LIBRARY", color = Mint, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            TextButton(onClick = { if (permitted) scanKey++ else permissionRequest.launch(audioPermission()) }) {
                Text(if (permitted) "Refresh" else "Allow access")
            }
        }

        if (permitted) {
            OutlinedTextField(
                value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text("Search songs, artists, albums") },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Mint, unfocusedBorderColor = Color(0xFF3A4050),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Mint
                )
            )
            Spacer(Modifier.height(12.dp))
        }

        when {
            !permitted -> {
                EmptyCard("Let Sonic find your music", "Allow music access to list audio files stored on your phone.")
                Button(onClick = { permissionRequest.launch(audioPermission()) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Allow music access")
                }
            }
            loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Mint)
            }
            error != null -> {
                EmptyCard("Something went wrong", error!!)
                TextButton(onClick = { scanKey++ }) { Text("Try again") }
            }
            songs.isEmpty() -> EmptyCard("Your music starts here", "No local audio files found. Add music to your phone and tap Refresh.")
            shown.isEmpty() -> EmptyCard("No matching songs", "Try a different search.")
            else -> {
                Text("${shown.size} SONGS", color = Color.LightGray, fontSize = 11.sp, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(shown, key = { it.id }) { song ->
                        Surface(
                            color = if (current?.id == song.id) Color(0xFF293B3A) else Card,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().clickable { start(song) }
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(color = Color(0xFF303849), shape = RoundedCornerShape(10.dp)) {
                                    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                                        Text("♫", color = Mint, fontSize = 22.sp)
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(song.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(song.artist.ifBlank { "Unknown artist" }, color = Color.LightGray, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(time(song.duration), color = Color.LightGray, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        current?.let { song ->
            Spacer(Modifier.height(10.dp))
            Surface(color = Card, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(song.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist.ifBlank { "Unknown artist" }, color = Color.LightGray, fontSize = 12.sp)
                    Slider(
                        value = if (duration > 0) position.coerceIn(0L, duration).toFloat() / duration else 0f,
                        onValueChange = { if (duration > 0) position = (it * duration).toLong() },
                        onValueChangeFinished = { player.seekTo(position) },
                        colors = SliderDefaults.colors(thumbColor = Mint, activeTrackColor = Mint)
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(time(position), color = Color.LightGray, fontSize = 11.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { player.seekToPreviousMediaItem() }) { Text("|◀", color = Color.White) }
                            Button(onClick = { if (player.isPlaying) player.pause() else player.play() }, shape = CircleShape) {
                                Text(if (playing) "Ⅱ" else "▶", fontSize = 18.sp)
                            }
                            TextButton(onClick = { player.seekToNextMediaItem() }) { Text("▶|", color = Color.White) }
                        }
                        Text(time(duration), color = Color.LightGray, fontSize = 11.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("AD-FREE  •  OFFLINE  •  YOUR MUSIC", color = Mint, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp))
    }
}

@Composable
private fun EmptyCard(title: String, message: String) {
    Surface(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp), shape = RoundedCornerShape(20.dp), color = Card) {
        Column(Modifier.padding(22.dp)) {
            Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(message, color = Color.LightGray, fontSize = 14.sp)
        }
    }
}

private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

private fun scanSongs(resolver: ContentResolver): List<Song> {
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val columns = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.DURATION
    )
    val result = mutableListOf<Song>()
    resolver.query(collection, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
        "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val duration = cursor.getLong(durationCol)
            if (duration > 0L) {
                result += Song(
                    id, cursor.getString(titleCol) ?: "Unknown title",
                    cursor.getString(artistCol)?.takeUnless { it == "<unknown>" } ?: "",
                    cursor.getString(albumCol)?.takeUnless { it == "<unknown>" } ?: "",
                    duration, ContentUris.withAppendedId(collection, id)
                )
            }
        }
    }
    return result
}

private fun time(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return String.format(Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60)
}
