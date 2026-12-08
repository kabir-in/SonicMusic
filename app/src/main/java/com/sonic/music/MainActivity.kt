package com.sonic.music

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private val SonicRed = Color(0xFFE51B23)
private data class Palette(val bg: Color, val panel: Color, val raised: Color, val text: Color, val muted: Color, val accent: Color, val line: Color)
private val DarkPalette = Palette(Color(0xFF111318), Color(0xFF1B1E25), Color(0xFF252A33), Color(0xFFF7F7F8), Color(0xFFAEB3BD), SonicRed, Color(0xFF343943))
private val LightPalette = Palette(Color(0xFFF5F6F8), Color(0xFFFFFFFF), Color(0xFFEBEDF1), Color(0xFF17191E), Color(0xFF6D737D), SonicRed, Color(0xFFDDE0E6))

private data class Song(val id: Long, val title: String, val artist: String, val album: String, val duration: Long, val uri: android.net.Uri, val folder: String)
private enum class LibraryTab(val label: String) { TRACKS("Tracks"), PLAYLISTS("Playlists"), ALBUMS("Albums"), ARTISTS("Artists"), FOLDERS("Folders") }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SonicMusicScreen(contentResolver) }
    }
}

@Composable
private fun SonicMusicScreen(resolver: ContentResolver) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sonic_settings", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark_theme", true)) }
    val p = if (dark) DarkPalette else LightPalette
    var permitted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED) }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(LibraryTab.TRACKS) }
    var current by remember { mutableStateOf<Song?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var loading by remember { mutableStateOf(false) }
    var scanKey by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf("Name") }
    var songMenu by remember { mutableStateOf<Song?>(null) }
    var selectedAlbum by remember { mutableStateOf<String?>(null) }
    var selectedArtist by remember { mutableStateOf<String?>(null) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }

    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(player) {
        val session = MediaSession.Builder(context, player).build()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                current = songs.firstOrNull { it.id.toString() == mediaItem?.mediaId }
                duration = player.duration.coerceAtLeast(0L)
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); session.release(); player.release() }
    }

    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permitted = it
        if (!it) error = "Music access is required to scan audio files on this phone."
    }

    LaunchedEffect(permitted, scanKey) {
        if (permitted) {
            loading = true; error = null
            try { songs = withContext(Dispatchers.IO) { scanSongs(resolver) } }
            catch (e: Exception) { error = e.localizedMessage ?: "Could not scan music." }
            finally { loading = false }
        }
    }
    LaunchedEffect(player) {
        while (true) { if (player.isPlaying) { position = player.currentPosition.coerceAtLeast(0L); duration = player.duration.coerceAtLeast(0L) }; delay(400) }
    }

    val sortedSongs = remember(songs, sortMode) {
        when (sortMode) { "Artist" -> songs.sortedBy { it.artist.lowercase() }; "Duration" -> songs.sortedByDescending { it.duration }; "Recently added" -> songs.sortedByDescending { it.id }; else -> songs.sortedBy { it.title.lowercase() } }
    }
    val shown = remember(sortedSongs, search, tab, favorites, selectedAlbum, selectedArtist, selectedFolder) {
        var list = when (tab) {
            LibraryTab.PLAYLISTS -> sortedSongs.filter { favorites.contains(it.id.toString()) }
            LibraryTab.ALBUMS -> sortedSongs.filter { selectedAlbum == null || it.album == selectedAlbum }
            LibraryTab.ARTISTS -> sortedSongs.filter { selectedArtist == null || it.artist == selectedArtist }
            LibraryTab.FOLDERS -> sortedSongs.filter { selectedFolder == null || it.folder == selectedFolder }
            else -> sortedSongs
        }
        if (search.isNotBlank()) list = list.filter { it.title.contains(search, true) || it.artist.contains(search, true) || it.album.contains(search, true) || it.folder.contains(search, true) }
        list
    }

    fun playSong(song: Song) {
        val index = songs.indexOfFirst { it.id == song.id }
        if (index < 0) return
        val queue = songs.map { s -> MediaItem.Builder().setMediaId(s.id.toString()).setUri(s.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album).build()).build() }
        player.setMediaItems(queue, index, 0L); player.prepare(); player.play(); current = song; position = 0L
    }
    fun saveFavorites(next: Set<String>) { favorites = next; prefs.edit().putStringSet("favorites", next).apply() }

    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = SonicRed, background = p.bg, surface = p.panel, onSurface = p.text) else lightColorScheme(primary = SonicRed, background = p.bg, surface = p.panel, onSurface = p.text)) {
        Column(Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.sonic_logo), contentDescription = "Sonic logo", modifier = Modifier.size(42.dp))
                    Spacer(Modifier.width(10.dp)); Text("SONIC", color = p.text, fontWeight = FontWeight.Black, letterSpacing = 4.sp, fontSize = 19.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { scanKey++ }) { Text("Refresh", color = p.accent) }
                    TextButton(onClick = { dark = !dark; prefs.edit().putBoolean("dark_theme", dark).apply() }) { Text(if (dark) "☼" else "☾", color = p.text, fontSize = 22.sp) }
                }
            }
            Text("Your music. Your way.", color = p.text, fontSize = 27.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                LibraryTab.values().forEach { item ->
                    Column(Modifier.clickable { tab = item; selectedAlbum = null; selectedArtist = null; selectedFolder = null }.padding(horizontal = 9.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(item.label, color = if (tab == item) p.text else p.muted, fontWeight = if (tab == item) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp)
                        Spacer(Modifier.height(7.dp)); Box(Modifier.width(38.dp).height(3.dp).clip(CircleShape).background(if (tab == item) p.accent else Color.Transparent))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = p.panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Row(Modifier.padding(horizontal = 13.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("⌕", color = p.muted, fontSize = 22.sp); Spacer(Modifier.width(8.dp))
                        BasicTextField(value = search, onValueChange = { search = it }, singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = p.text, fontSize = 14.sp), modifier = Modifier.weight(1f), decorationBox = { inner -> if (search.isEmpty()) Text("Search songs, artists, albums", color = p.muted, fontSize = 14.sp); inner() })
                    }
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { if (songs.isNotEmpty()) { val s = songs.shuffled().first(); playSong(s) } }) { Text("⤨", color = p.accent, fontSize = 22.sp) }
                Box {
                    TextButton(onClick = { sortMenu = true }) { Text("↕", color = p.text, fontSize = 22.sp) }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        listOf("Name", "Artist", "Duration", "Recently added").forEach { option -> DropdownMenuItem(text = { Text("Sort by $option") }, onClick = { sortMode = option; sortMenu = false }) }
                    }
                }
            }

            when {
                !permitted -> EmptyCard(p, "Find your music", "Allow audio access so Sonic can scan music stored on your phone.", Modifier.padding(18.dp)) { permissionRequest.launch(audioPermission()) }
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
                error != null -> EmptyCard(p, "Something went wrong", error!!, Modifier.padding(18.dp)) { scanKey++ }
                songs.isEmpty() -> EmptyCard(p, "Your music starts here", "No local audio files found. Add music to your phone and refresh.", Modifier.padding(18.dp)) { scanKey++ }
                tab == LibraryTab.ALBUMS && selectedAlbum == null -> {
                    val albums = sortedSongs.map { it.album.ifBlank { "Unknown album" } }.distinct()
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) { items(albums) { album -> CollectionRow(p, album, "${songs.count { it.album == album }} songs") { selectedAlbum = album } } }
                }
                tab == LibraryTab.ARTISTS && selectedArtist == null -> {
                    val artists = sortedSongs.map { it.artist.ifBlank { "Unknown artist" } }.distinct()
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) { items(artists) { artist -> CollectionRow(p, artist, "${songs.count { it.artist == artist }} songs") { selectedArtist = artist } } }
                }
                tab == LibraryTab.FOLDERS && selectedFolder == null -> {
                    val folders = sortedSongs.map { it.folder }.distinct().sorted()
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) { items(folders) { folder -> CollectionRow(p, folder.substringAfterLast('/'), folder) { selectedFolder = folder } } }
                }
                else -> {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (tab == LibraryTab.PLAYLISTS) "FAVOURITES" else "${shown.size} TRACKS", color = p.muted, fontSize = 11.sp, letterSpacing = 1.4.sp)
                        if (selectedAlbum != null || selectedArtist != null || selectedFolder != null) TextButton(onClick = { selectedAlbum = null; selectedArtist = null; selectedFolder = null }) { Text("Back", color = p.accent) }
                    }
                    if (shown.isEmpty()) EmptyCard(p, "Nothing here yet", if (tab == LibraryTab.PLAYLISTS) "Add songs to favourites from the three-dot menu." else "No matching songs found.", Modifier.padding(18.dp)) {}
                    else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        items(shown, key = { it.id }) { song ->
                            SongRow(p, context, song, current?.id == song.id, onClick = { playSong(song) }, onMenu = { songMenu = song })
                        }
                    }
                }
            }
            current?.let { song ->
                MiniPlayer(p, context, song, playing, position, duration, onOpen = { showNowPlaying = true }, onToggle = { if (player.isPlaying) player.pause() else player.play() }, onNext = { player.seekToNextMediaItem() })
            }
            Text("AD-FREE  •  OFFLINE  •  YOUR MUSIC", color = p.muted, fontSize = 10.sp, letterSpacing = 1.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp))
        }

        songMenu?.let { song ->
            var expanded by remember(song) { mutableStateOf(true) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false; songMenu = null }) {
                DropdownMenuItem(text = { Text(if (favorites.contains(song.id.toString())) "Remove from favourites" else "Add to favourites") }, onClick = { val id = song.id.toString(); saveFavorites(if (favorites.contains(id)) favorites - id else favorites + id); songMenu = null })
                DropdownMenuItem(text = { Text("Play now") }, onClick = { playSong(song); songMenu = null })
                DropdownMenuItem(text = { Text("Play next") }, onClick = { val item = MediaItem.fromUri(song.uri); val idx = (player.currentMediaItemIndex + 1).coerceAtLeast(0); if (player.mediaItemCount == 0) playSong(song) else player.addMediaItem(idx, item); songMenu = null })
                DropdownMenuItem(text = { Text("Song details") }, onClick = { songMenu = null })
            }
        }
        if (showNowPlaying && current != null) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { showNowPlaying = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
                NowPlaying(p, context, current!!, playing, position, duration, onClose = { showNowPlaying = false }, onToggle = { if (player.isPlaying) player.pause() else player.play() }, onPrev = { player.seekToPreviousMediaItem() }, onNext = { player.seekToNextMediaItem() }, onSeek = { player.seekTo(it) })
            }
        }
    }
}

@Composable
private fun SongRow(p: Palette, context: Context, song: Song, active: Boolean, onClick: () -> Unit, onMenu: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (active) p.raised else p.bg).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AlbumArt(context, song, Modifier.size(54.dp).clip(RoundedCornerShape(9.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, color = p.text, fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist.ifBlank { "Unknown artist" }, color = p.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(time(song.duration), color = p.muted, fontSize = 11.sp)
        Box {
            TextButton(onClick = onMenu, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("⋮", color = p.muted, fontSize = 22.sp) }
        }
    }
}

@Composable
private fun AlbumArt(context: Context, song: Song, modifier: Modifier = Modifier) {
    var bytes by remember(song.id) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(song.id) { bytes = withContext(Dispatchers.IO) { try { val r = MediaMetadataRetriever(); r.setDataSource(context, song.uri); val b = r.embeddedPicture; r.release(); b } catch (_: Exception) { null } } }
    val bitmap = remember(bytes) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
    if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = "${song.album} artwork", modifier = modifier)
    else Box(modifier.background(paleArtColor(song.id)), contentAlignment = Alignment.Center) { Text("♫", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold) }
}
private fun paleArtColor(id: Long) = listOf(Color(0xFFBD2630), Color(0xFF475D83), Color(0xFF79609A), Color(0xFFAD7040))[((id % 4L).toInt())]

@Composable
private fun MiniPlayer(p: Palette, context: Context, song: Song, playing: Boolean, position: Long, duration: Long, onOpen: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit) {
    Surface(color = p.raised, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).clickable(onClick = onOpen)) {
        Column {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                AlbumArt(context, song, Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)) { Text(song.title, color = p.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(song.artist, color = p.muted, fontSize = 11.sp) }
                TextButton(onClick = onToggle) { Text(if (playing) "Ⅱ" else "▶", color = p.accent, fontSize = 22.sp) }
                TextButton(onClick = onNext) { Text("▶|", color = p.text, fontSize = 17.sp) }
            }
            LinearProgressIndicator(progress = { if (duration > 0) position.toFloat() / duration else 0f }, modifier = Modifier.fillMaxWidth().height(3.dp), color = p.accent, trackColor = p.line)
        }
    }
}

@Composable
private fun NowPlaying(p: Palette, context: Context, song: Song, playing: Boolean, position: Long, duration: Long, onClose: () -> Unit, onToggle: () -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onSeek: (Long) -> Unit) {
    Column(Modifier.fillMaxSize().background(p.bg).padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("⌄", color = p.text, fontSize = 30.sp, modifier = Modifier.clickable(onClick = onClose)); Text("NOW PLAYING", color = p.muted, letterSpacing = 2.sp, fontSize = 11.sp); Text("⋮", color = p.text, fontSize = 25.sp) }
        AlbumArt(context, song, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(22.dp)))
        Column(Modifier.fillMaxWidth()) {
            Text(song.title, color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = p.muted, fontSize = 15.sp)
            Slider(value = if (duration > 0) position.coerceIn(0L, duration).toFloat() else 0f, onValueChange = { onSeek(it.toLong()) }, valueRange = 0f..duration.coerceAtLeast(1L).toFloat(), colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(time(position), color = p.muted, fontSize = 11.sp); Text(time(duration), color = p.muted, fontSize = 11.sp) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Text("|◀", color = p.text, fontSize = 25.sp, modifier = Modifier.clickable(onClick = onPrev))
                Surface(color = p.accent, shape = CircleShape, modifier = Modifier.size(70.dp).clickable(onClick = onToggle)) { Box(contentAlignment = Alignment.Center) { Text(if (playing) "Ⅱ" else "▶", color = Color.White, fontSize = 27.sp) } }
                Text("▶|", color = p.text, fontSize = 25.sp, modifier = Modifier.clickable(onClick = onNext))
            }
        }
    }
}

@Composable
private fun CollectionRow(p: Palette, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(p.panel).clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(9.dp)).background(p.raised), contentAlignment = Alignment.Center) { Text("♫", color = p.accent, fontSize = 23.sp) }
        Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(title, color = p.text, fontWeight = FontWeight.SemiBold); Text(subtitle, color = p.muted, fontSize = 12.sp) }; Text("›", color = p.muted, fontSize = 24.sp)
    }
}

@Composable
private fun EmptyCard(p: Palette, title: String, message: String, modifier: Modifier = Modifier, action: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(top = 10.dp), horizontalAlignment = Alignment.Start) {
        Surface(color = p.panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(22.dp)) { Text(title, color = p.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold); Spacer(Modifier.height(8.dp)); Text(message, color = p.muted, fontSize = 14.sp); Spacer(Modifier.height(12.dp)); TextButton(onClick = action) { Text("Refresh / Continue", color = p.accent) } } }
    }
}

private fun audioPermission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
private fun scanSongs(resolver: ContentResolver): List<Song> {
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA)
    val result = mutableListOf<Song>()
    resolver.query(collection, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { c ->
        val idCol=c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID); val titleCol=c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE); val artistCol=c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST); val albumCol=c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM); val durationCol=c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION); val dataCol=c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
        while (c.moveToNext()) { val id=c.getLong(idCol); val d=c.getLong(durationCol); if (d>0L) { val path=c.getString(dataCol) ?: ""; result += Song(id,c.getString(titleCol) ?: "Unknown title",c.getString(artistCol)?.takeUnless { it=="<unknown>" } ?: "",c.getString(albumCol)?.takeUnless { it=="<unknown>" } ?: "",d,ContentUris.withAppendedId(collection,id),path.substringBeforeLast('/', "Internal storage")) } }
    }
    return result
}
private fun time(ms: Long): String { val sec=(ms.coerceAtLeast(0L)/1000L).toInt(); return String.format(Locale.getDefault(), "%d:%02d", sec/60, sec%60) }
