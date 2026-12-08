package com.sonic.music

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sonic.music.data.LibraryRepository
import com.sonic.music.model.LibraryTab
import com.sonic.music.model.Song
import com.sonic.music.model.SortMode
import com.sonic.music.model.UserPlaylist
import com.sonic.music.ui.PendingPermissionRequest
import com.sonic.music.ui.SonicMusicViewModel
import com.sonic.music.ui.SonicUiState
import com.sonic.music.ui.components.AboutSonicDialog
import com.sonic.music.ui.components.CollectionRow
import com.sonic.music.ui.components.DeleteSongConfirmDialog
import com.sonic.music.ui.components.EditSongDetailsDialog
import com.sonic.music.ui.components.EmptyCard
import com.sonic.music.ui.components.MiniPlayer
import com.sonic.music.ui.components.NowPlayingDialog
import com.sonic.music.ui.components.PlaylistNameDialog
import com.sonic.music.ui.components.PlaylistPickerDialog
import com.sonic.music.ui.components.QueueDialog
import com.sonic.music.ui.components.SongDetailsDialog
import com.sonic.music.ui.components.SongRow
import com.sonic.music.ui.components.SonicIcons
import com.sonic.music.ui.theme.SonicMusicTheme
import com.sonic.music.ui.theme.SonicPalette
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val viewModel = ViewModelProvider(this)[SonicMusicViewModel::class.java]
        setContent {
            SonicMusicScreen(viewModel = viewModel)
        }
    }
}

@Composable
fun SonicMusicScreen(viewModel: SonicMusicViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var sortMenuExpanded by remember { mutableStateOf(false) }
    var songMenuTarget by remember { mutableStateOf<Song?>(null) }
    var playlistMenuTarget by remember { mutableStateOf<UserPlaylist?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var pendingSongForNewPlaylist by remember { mutableStateOf<Song?>(null) }
    var renamePlaylistTarget by remember { mutableStateOf<UserPlaylist?>(null) }
    var deletePlaylistTarget by remember { mutableStateOf<UserPlaylist?>(null) }
    var showAboutDialog by remember { mutableStateOf(false) }

    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
    }

    val audioPerm = audioPermission()
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioGranted = results[audioPerm] == true || hasAudioPermission(context)
        viewModel.updatePermission(
            granted = audioGranted,
            errorMessage = if (!audioGranted) {
                "Music access is required to scan audio files on this phone."
            } else null
        )
    }

    val intentSenderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val granted = result.resultCode == Activity.RESULT_OK
        when (uiState.pendingPermissionRequest) {
            is PendingPermissionRequest.WriteMetadata ->
                viewModel.onWritePermissionResult(granted, hasLegacyWritePermission(context))
            is PendingPermissionRequest.DeleteSong ->
                viewModel.onDeletePermissionResult(granted)
            null -> Unit
        }
    }

    val legacyWritePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        when (uiState.pendingPermissionRequest) {
            is PendingPermissionRequest.WriteMetadata ->
                viewModel.onWritePermissionResult(granted, granted)
            is PendingPermissionRequest.DeleteSong ->
                viewModel.onDeletePermissionResult(granted)
            null -> Unit
        }
    }

    LaunchedEffect(uiState.pendingPermissionRequest) {
        when (val req = uiState.pendingPermissionRequest) {
            is PendingPermissionRequest.WriteMetadata -> {
                val sender = req.intentSender
                if (sender != null) {
                    intentSenderLauncher.launch(IntentSenderRequest.Builder(sender).build())
                } else {
                    legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }
            is PendingPermissionRequest.DeleteSong -> {
                val sender = req.intentSender
                if (sender != null) {
                    intentSenderLauncher.launch(IntentSenderRequest.Builder(sender).build())
                } else {
                    legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }
            null -> Unit
        }
    }

    LaunchedEffect(Unit) {
        viewModel.updatePermission(hasAudioPermission(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.connectController()
                    if (hasAudioPermission(context)) {
                        viewModel.updatePermission(true)
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.disconnectController()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.isPlaying) {
        while (uiState.isPlaying) {
            viewModel.syncPosition()
            delay(400L)
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    BackHandler(
        enabled = uiState.showNowPlaying ||
            uiState.showQueue ||
            uiState.deleteConfirmSong != null ||
            uiState.editingSong != null ||
            uiState.songDetails != null ||
            uiState.playlistPickerSong != null ||
            uiState.hasSubSelection
    ) {
        viewModel.handleSystemBack()
    }

    val sortedSongs = remember(uiState.songs, uiState.sortMode) {
        SonicMusicViewModel.sortSongs(uiState.songs, uiState.sortMode)
    }

    val activeCollectionSongs = remember(
        sortedSongs,
        uiState.selectedTab,
        uiState.selectedAlbum,
        uiState.selectedArtist,
        uiState.selectedFolder,
        uiState.selectedPlaylistId,
        uiState.favorites,
        uiState.playlists
    ) {
        when (uiState.selectedTab) {
            LibraryTab.PLAYLISTS -> {
                when (val pid = uiState.selectedPlaylistId) {
                    null -> emptyList()
                    SonicMusicViewModel.FAVOURITES_PLAYLIST_ID ->
                        sortedSongs.filter { uiState.favorites.contains(it.id) }
                    else -> {
                        val playlist = uiState.playlists.firstOrNull { it.id == pid }
                        if (playlist == null) {
                            emptyList()
                        } else {
                            val byId = sortedSongs.associateBy { it.id }
                            playlist.songIds.mapNotNull { byId[it] }
                        }
                    }
                }
            }
            LibraryTab.ALBUMS -> sortedSongs.filter {
                uiState.selectedAlbum == null ||
                    it.album.ifBlank { "Unknown album" } == uiState.selectedAlbum
            }
            LibraryTab.ARTISTS -> sortedSongs.filter {
                uiState.selectedArtist == null ||
                    it.artist.ifBlank { "Unknown artist" } == uiState.selectedArtist
            }
            LibraryTab.FOLDERS -> sortedSongs.filter {
                uiState.selectedFolder == null || it.folder == uiState.selectedFolder
            }
            LibraryTab.TRACKS -> sortedSongs
        }
    }

    val visibleSongs = remember(activeCollectionSongs, uiState.searchQuery) {
        SonicMusicViewModel.filterSongs(activeCollectionSongs, uiState.searchQuery)
    }

    SonicMusicTheme(darkTheme = uiState.darkTheme) { p ->
        Scaffold(
            containerColor = p.bg,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(p.bg)
                    .padding(innerPadding)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.sonic_logo),
                            contentDescription = "About Sonic Music",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFEFEFE))
                                .clickable { showAboutDialog = true }
                                .testTag("header_logo_about_button")
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "SONIC MUSIC",
                            color = p.text,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (uiState.permitted) {
                                    viewModel.refreshLibrary()
                                } else {
                                    permissionLauncher.launch(requiredPermissions())
                                }
                            },
                            modifier = Modifier.testTag("refresh_library_button")
                        ) {
                            Icon(
                                imageVector = SonicIcons.Refresh,
                                contentDescription = "Refresh library",
                                tint = p.accent
                            )
                        }
                        IconButton(
                            onClick = { viewModel.toggleTheme() },
                            modifier = Modifier.testTag("toggle_theme_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.darkTheme) SonicIcons.Sun else SonicIcons.Moon,
                                contentDescription = if (uiState.darkTheme) "Switch to light theme" else "Switch to dark theme",
                                tint = p.text
                            )
                        }
                    }
                }

                // Library Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LibraryTab.entries.forEach { item ->
                        val selected = uiState.selectedTab == item
                        Column(
                            modifier = Modifier
                                .clickable { viewModel.selectTab(item) }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("tab_${item.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = item.label,
                                color = if (selected) p.text else p.muted,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.height(7.dp))
                            Box(
                                Modifier
                                    .width(38.dp)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) p.accent else Color.Transparent)
                            )
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))

                // Search, Shuffle Play, Sort Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = p.panel,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = SonicIcons.Search,
                                contentDescription = null,
                                tint = p.muted,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            val searchTextStyle = TextStyle(
                                color = p.text,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                            BasicTextField(
                                value = uiState.searchQuery,
                                onValueChange = { viewModel.setSearchQuery(it) },
                                singleLine = true,
                                cursorBrush = SolidColor(p.accent),
                                textStyle = searchTextStyle,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("search_input"),
                                decorationBox = { inner ->
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (uiState.searchQuery.isEmpty()) {
                                            Text(
                                                text = "Search songs, artists, albums, folders",
                                                style = searchTextStyle.copy(color = p.muted),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        inner()
                                    }
                                }
                            )
                            if (uiState.searchQuery.isNotEmpty()) {
                                Icon(
                                    imageVector = SonicIcons.Close,
                                    contentDescription = "Clear search",
                                    tint = p.muted,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { viewModel.setSearchQuery("") }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            val contextSongs = if (visibleSongs.isNotEmpty()) visibleSongs else sortedSongs
                            viewModel.shufflePlay(contextSongs)
                        },
                        modifier = Modifier.testTag("shuffle_all_button")
                    ) {
                        Icon(
                            imageVector = SonicIcons.Shuffle,
                            contentDescription = "Shuffle play",
                            tint = p.accent
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.testTag("sort_button")
                        ) {
                            Icon(
                                imageVector = SonicIcons.Sort,
                                contentDescription = "Sort tracks",
                                tint = p.text
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            SortMode.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (uiState.sortMode == option) "✓ Sort by ${option.label}" else "Sort by ${option.label}",
                                            fontWeight = if (uiState.sortMode == option) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        viewModel.setSortMode(option)
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Main Content Area
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        !uiState.permitted -> {
                            EmptyCard(
                                p = p,
                                title = "Find your music",
                                message = "Allow audio access so Sonic can scan music stored on your phone.",
                                modifier = Modifier.padding(18.dp),
                                actionLabel = "Grant audio access"
                            ) {
                                permissionLauncher.launch(requiredPermissions())
                            }
                        }
                        uiState.loading -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = p.accent)
                            }
                        }
                        uiState.error != null -> {
                            EmptyCard(
                                p = p,
                                title = "Something went wrong",
                                message = uiState.error!!,
                                modifier = Modifier.padding(18.dp),
                                actionLabel = "Try again"
                            ) {
                                viewModel.refreshLibrary()
                            }
                        }
                        uiState.songs.isEmpty() -> {
                            EmptyCard(
                                p = p,
                                title = "Your music starts here",
                                message = "No local audio files found. Add music to your phone and refresh.",
                                modifier = Modifier.padding(18.dp),
                                actionLabel = "Refresh library"
                            ) {
                                viewModel.refreshLibrary()
                            }
                        }
                        uiState.selectedTab == LibraryTab.PLAYLISTS && uiState.selectedPlaylistId == null -> {
                            PlaylistsOverview(
                                p = p,
                                uiState = uiState,
                                songs = sortedSongs,
                                expandedMenuPlaylistId = playlistMenuTarget?.id,
                                onOpenFavourites = {
                                    viewModel.openPlaylist(SonicMusicViewModel.FAVOURITES_PLAYLIST_ID)
                                },
                                onOpenPlaylist = { viewModel.openPlaylist(it.id) },
                                onCreatePlaylist = {
                                    pendingSongForNewPlaylist = null
                                    showCreatePlaylistDialog = true
                                },
                                onOpenPlaylistMenu = { playlistMenuTarget = it },
                                onDismissPlaylistMenu = { playlistMenuTarget = null },
                                onPlayPlaylist = { playlistSongs ->
                                    if (playlistSongs.isNotEmpty()) {
                                        viewModel.playSong(playlistSongs.first(), playlistSongs)
                                    }
                                    playlistMenuTarget = null
                                },
                                onShufflePlaylist = { playlistSongs ->
                                    if (playlistSongs.isNotEmpty()) {
                                        viewModel.shufflePlay(playlistSongs)
                                    }
                                    playlistMenuTarget = null
                                },
                                onRenamePlaylist = { playlist ->
                                    renamePlaylistTarget = playlist
                                    playlistMenuTarget = null
                                },
                                onDeletePlaylist = { playlist ->
                                    deletePlaylistTarget = playlist
                                    playlistMenuTarget = null
                                }
                            )
                        }
                        uiState.selectedTab == LibraryTab.ALBUMS && uiState.selectedAlbum == null -> {
                            val albums = remember(sortedSongs, uiState.searchQuery) {
                                sortedSongs
                                    .map { it.album.ifBlank { "Unknown album" } }
                                    .distinct()
                                    .filter {
                                        uiState.searchQuery.isBlank() ||
                                            it.contains(uiState.searchQuery, ignoreCase = true)
                                    }
                            }
                            if (albums.isEmpty()) {
                                EmptyCard(
                                    p = p,
                                    title = "No matching albums",
                                    message = "Try a different search term.",
                                    modifier = Modifier.padding(18.dp),
                                    showAction = false
                                ) {}
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    items(albums, key = { it }) { album ->
                                        val count = sortedSongs.count {
                                            it.album.ifBlank { "Unknown album" } == album
                                        }
                                        CollectionRow(
                                            p = p,
                                            title = album,
                                            subtitle = "$count ${if (count == 1) "song" else "songs"}",
                                            icon = SonicIcons.Album,
                                            onClick = { viewModel.openAlbum(album) }
                                        )
                                    }
                                }
                            }
                        }
                        uiState.selectedTab == LibraryTab.ARTISTS && uiState.selectedArtist == null -> {
                            val artists = remember(sortedSongs, uiState.searchQuery) {
                                sortedSongs
                                    .map { it.artist.ifBlank { "Unknown artist" } }
                                    .distinct()
                                    .filter {
                                        uiState.searchQuery.isBlank() ||
                                            it.contains(uiState.searchQuery, ignoreCase = true)
                                    }
                            }
                            if (artists.isEmpty()) {
                                EmptyCard(
                                    p = p,
                                    title = "No matching artists",
                                    message = "Try a different search term.",
                                    modifier = Modifier.padding(18.dp),
                                    showAction = false
                                ) {}
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    items(artists, key = { it }) { artist ->
                                        val count = sortedSongs.count {
                                            it.artist.ifBlank { "Unknown artist" } == artist
                                        }
                                        CollectionRow(
                                            p = p,
                                            title = artist,
                                            subtitle = "$count ${if (count == 1) "song" else "songs"}",
                                            icon = SonicIcons.Person,
                                            onClick = { viewModel.openArtist(artist) }
                                        )
                                    }
                                }
                            }
                        }
                        uiState.selectedTab == LibraryTab.FOLDERS && uiState.selectedFolder == null -> {
                            FoldersBrowser(
                                p = p,
                                context = context,
                                uiState = uiState,
                                sortedSongs = sortedSongs,
                                songMenuTargetId = songMenuTarget?.id,
                                onToggleTreeMode = { viewModel.toggleFolderTreeMode() },
                                onOpenFlatFolder = { viewModel.openFolder(it) },
                                onEnterTreeNode = { viewModel.navigateToFolderTree(it) },
                                onNavigateTreeUp = { viewModel.navigateFolderTreeUp() },
                                onPlaySong = { song, list -> viewModel.playSong(song, list) },
                                onShuffleSongs = { list -> viewModel.shufflePlay(list) },
                                onSongMenu = { songMenuTarget = it },
                                onDismissSongMenu = { songMenuTarget = null },
                                songMenuContent = { song ->
                                    SongOverflowMenuItems(
                                        song = song,
                                        uiState = uiState,
                                        queueContext = sortedSongs,
                                        viewModel = viewModel,
                                        onDismiss = { songMenuTarget = null }
                                    )
                                }
                            )
                        }
                        else -> {
                            TrackListSection(
                                p = p,
                                context = context,
                                uiState = uiState,
                                visibleSongs = visibleSongs,
                                songMenuTargetId = songMenuTarget?.id,
                                onBack = { viewModel.clearSubSelection() },
                                onPlaySong = { song -> viewModel.playSong(song, visibleSongs) },
                                onShuffleContext = { viewModel.shufflePlay(visibleSongs) },
                                onSongMenu = { songMenuTarget = it },
                                onDismissSongMenu = { songMenuTarget = null },
                                songMenuContent = { song ->
                                    SongOverflowMenuItems(
                                        song = song,
                                        uiState = uiState,
                                        queueContext = visibleSongs.ifEmpty { sortedSongs },
                                        viewModel = viewModel,
                                        onDismiss = { songMenuTarget = null }
                                    )
                                }
                            )
                        }
                    }
                }

                uiState.currentSong?.let { song ->
                    Spacer(Modifier.height(6.dp))
                    MiniPlayer(
                        p = p,
                        context = context,
                        song = song,
                        playing = uiState.isPlaying,
                        position = uiState.positionMs,
                        duration = uiState.durationMs,
                        onOpen = { viewModel.setShowNowPlaying(true) },
                        onToggle = { viewModel.togglePlayPause() },
                        onNext = { viewModel.seekToNext() },
                        onOpenQueue = { viewModel.setShowQueue(true) }
                    )
                }

                Text(
                    text = "AD-FREE  •  OFFLINE  •  YOUR MUSIC",
                    color = p.muted,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(vertical = 8.dp)
                )
            }
        }

        if (showAboutDialog) {
            AboutSonicDialog(
                p = p,
                versionName = appVersion,
                onDismiss = { showAboutDialog = false }
            )
        }

        if (uiState.showNowPlaying && uiState.currentSong != null) {
            val activeSong = uiState.currentSong!!
            NowPlayingDialog(
                p = p,
                context = context,
                song = activeSong,
                playing = uiState.isPlaying,
                position = uiState.positionMs,
                duration = uiState.durationMs,
                shuffleEnabled = uiState.shuffleEnabled,
                repeatMode = uiState.repeatMode,
                isFavorite = uiState.favorites.contains(activeSong.id),
                queueSize = uiState.queue.size,
                onClose = { viewModel.setShowNowPlaying(false) },
                onToggle = { viewModel.togglePlayPause() },
                onPrev = { viewModel.seekToPrevious() },
                onNext = { viewModel.seekToNext() },
                onSeek = { viewModel.seekToPosition(it) },
                onToggleShuffle = { viewModel.toggleShuffleMode() },
                onCycleRepeat = { viewModel.cycleRepeatMode() },
                onToggleFavorite = { viewModel.toggleFavorite(activeSong.id) },
                onOpenQueue = { viewModel.setShowQueue(true) },
                onOpenAddToPlaylist = { viewModel.openPlaylistPicker(activeSong) },
                onOpenDetails = { viewModel.openSongDetails(activeSong) }
            )
        }

        if (uiState.showQueue) {
            QueueDialog(
                p = p,
                queue = uiState.queue,
                currentIndex = uiState.currentQueueIndex,
                shuffleEnabled = uiState.shuffleEnabled,
                onDismiss = { viewModel.setShowQueue(false) },
                onSelectIndex = { viewModel.skipToQueueIndex(it) },
                onMoveItem = { from, to -> viewModel.moveQueueItem(from, to) },
                onRemoveItem = { viewModel.removeFromQueue(it) },
                onClearUpcoming = { viewModel.clearUpcomingQueue() }
            )
        }

        uiState.songDetails?.let { details ->
            SongDetailsDialog(
                p = p,
                details = details,
                isFavorite = uiState.favorites.contains(details.song.id),
                onDismiss = { viewModel.closeSongDetails() },
                onPlay = { viewModel.playSong(details.song, visibleSongs.ifEmpty { sortedSongs }) },
                onToggleFavorite = { viewModel.toggleFavorite(details.song.id) },
                onAddToPlaylist = { viewModel.openPlaylistPicker(details.song) },
                onEditDetails = { viewModel.startEditingSong(details.song) },
                onDeleteSong = { viewModel.requestDeleteConfirmation(details.song) }
            )
        }

        uiState.editingSong?.let { songToEdit ->
            EditSongDetailsDialog(
                p = p,
                song = songToEdit,
                isSaving = uiState.editSaving,
                errorMessage = uiState.editError,
                onSave = { title, artist, album ->
                    viewModel.saveEditedSongDetails(
                        song = songToEdit,
                        newTitle = title,
                        newArtist = artist,
                        newAlbum = album,
                        hasLegacyWritePermission = hasLegacyWritePermission(context)
                    )
                },
                onDismiss = { viewModel.cancelEditingSong() }
            )
        }

        uiState.deleteConfirmSong?.let { songToDelete ->
            DeleteSongConfirmDialog(
                p = p,
                song = songToDelete,
                onConfirmDelete = {
                    viewModel.confirmDeleteSong(
                        song = songToDelete,
                        hasLegacyWritePermission = hasLegacyWritePermission(context)
                    )
                },
                onDismiss = { viewModel.cancelDeleteConfirmation() }
            )
        }

        uiState.playlistPickerSong?.let { targetSong ->
            PlaylistPickerDialog(
                p = p,
                song = targetSong,
                playlists = uiState.playlists,
                isFavorite = uiState.favorites.contains(targetSong.id),
                onToggleFavorite = { viewModel.toggleFavorite(targetSong.id) },
                onSelectPlaylist = { playlistId ->
                    viewModel.addSongToPlaylist(playlistId, targetSong)
                },
                onCreateNew = {
                    viewModel.closePlaylistPicker()
                    pendingSongForNewPlaylist = targetSong
                    showCreatePlaylistDialog = true
                },
                onDismiss = { viewModel.closePlaylistPicker() }
            )
        }

        if (showCreatePlaylistDialog) {
            PlaylistNameDialog(
                p = p,
                title = "Create playlist",
                initialValue = "",
                confirmLabel = "Create",
                onConfirm = { name ->
                    val err = viewModel.createPlaylist(name, pendingSongForNewPlaylist)
                    if (err == null) pendingSongForNewPlaylist = null
                    err
                },
                onDismiss = {
                    pendingSongForNewPlaylist = null
                    showCreatePlaylistDialog = false
                }
            )
        }

        renamePlaylistTarget?.let { target ->
            PlaylistNameDialog(
                p = p,
                title = "Rename playlist",
                initialValue = target.name,
                confirmLabel = "Save",
                onConfirm = { newName -> viewModel.renamePlaylist(target.id, newName) },
                onDismiss = { renamePlaylistTarget = null }
            )
        }

        deletePlaylistTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { deletePlaylistTarget = null },
                containerColor = p.panel,
                titleContentColor = p.text,
                textContentColor = p.text,
                title = { Text("Delete playlist?", fontWeight = FontWeight.Bold) },
                text = { Text("Remove \"${target.name}\" from your playlists? Your audio files on the device will not be deleted.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.deletePlaylist(target.id)
                            deletePlaylistTarget = null
                        }
                    ) {
                        Text("Delete", color = p.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deletePlaylistTarget = null }) {
                        Text("Cancel", color = p.muted)
                    }
                }
            )
        }
    }
}

@Composable
private fun SongOverflowMenuItems(
    song: Song,
    uiState: SonicUiState,
    queueContext: List<Song>,
    viewModel: SonicMusicViewModel,
    onDismiss: () -> Unit
) {
    val inPlaylistDetail = uiState.selectedTab == LibraryTab.PLAYLISTS && uiState.selectedPlaylistId != null
    DropdownMenuItem(
        text = {
            Text(
                if (uiState.favorites.contains(song.id)) {
                    "Remove from favourites"
                } else {
                    "Add to favourites"
                }
            )
        },
        onClick = {
            viewModel.toggleFavorite(song.id)
            onDismiss()
        }
    )
    DropdownMenuItem(
        text = { Text("Add to playlist") },
        onClick = {
            onDismiss()
            viewModel.openPlaylistPicker(song)
        }
    )
    if (inPlaylistDetail && uiState.selectedPlaylistId != null) {
        DropdownMenuItem(
            text = { Text("Remove from this playlist") },
            onClick = {
                viewModel.removeSongFromPlaylist(uiState.selectedPlaylistId, song.id)
                onDismiss()
            }
        )
    }
    DropdownMenuItem(
        text = { Text("Play now") },
        onClick = {
            viewModel.playSong(song, queueContext)
            onDismiss()
        }
    )
    DropdownMenuItem(
        text = { Text("Play next") },
        onClick = {
            viewModel.playNext(song)
            onDismiss()
        }
    )
    DropdownMenuItem(
        text = { Text("Add to queue") },
        onClick = {
            viewModel.addToQueue(song)
            onDismiss()
        }
    )
    DropdownMenuItem(
        text = { Text("Song details") },
        onClick = {
            onDismiss()
            viewModel.openSongDetails(song)
        }
    )
}

@Composable
private fun PlaylistsOverview(
    p: SonicPalette,
    uiState: SonicUiState,
    songs: List<Song>,
    expandedMenuPlaylistId: String?,
    onOpenFavourites: () -> Unit,
    onOpenPlaylist: (UserPlaylist) -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylistMenu: (UserPlaylist) -> Unit,
    onDismissPlaylistMenu: () -> Unit,
    onPlayPlaylist: (List<Song>) -> Unit,
    onShufflePlaylist: (List<Song>) -> Unit,
    onRenamePlaylist: (UserPlaylist) -> Unit,
    onDeletePlaylist: (UserPlaylist) -> Unit
) {
    val songsById = remember(songs) { songs.associateBy { it.id } }
    val favCount = remember(uiState.favorites, songsById) {
        uiState.favorites.count { songsById.containsKey(it) }
    }
    val filteredPlaylists = remember(uiState.playlists, uiState.searchQuery) {
        if (uiState.searchQuery.isBlank()) uiState.playlists
        else uiState.playlists.filter { it.name.contains(uiState.searchQuery, ignoreCase = true) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${1 + filteredPlaylists.size} PLAYLISTS",
                    color = p.muted,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp
                )
                TextButton(
                    onClick = onCreatePlaylist,
                    modifier = Modifier.testTag("new_playlist_button")
                ) {
                    Icon(
                        imageVector = SonicIcons.Add,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("New playlist", color = p.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (uiState.searchQuery.isBlank() || "Favourites".contains(uiState.searchQuery, ignoreCase = true)) {
            item(key = SonicMusicViewModel.FAVOURITES_PLAYLIST_ID) {
                CollectionRow(
                    p = p,
                    title = "Favourites",
                    subtitle = "$favCount ${if (favCount == 1) "song" else "songs"}",
                    icon = SonicIcons.FavoriteFilled,
                    iconTint = p.accent,
                    onClick = onOpenFavourites
                )
            }
        }

        items(filteredPlaylists, key = { it.id }) { playlist ->
            val playlistSongs = remember(playlist, songsById) {
                playlist.songIds.mapNotNull { songsById[it] }
            }
            CollectionRow(
                p = p,
                title = playlist.name,
                subtitle = "${playlistSongs.size} ${if (playlistSongs.size == 1) "song" else "songs"}",
                icon = SonicIcons.QueueMusic,
                iconTint = p.text,
                onClick = { onOpenPlaylist(playlist) },
                trailingAction = {
                    Box {
                        IconButton(onClick = { onOpenPlaylistMenu(playlist) }) {
                            Icon(
                                imageVector = SonicIcons.MoreVert,
                                contentDescription = "Options for ${playlist.name}",
                                tint = p.muted
                            )
                        }
                        DropdownMenu(
                            expanded = expandedMenuPlaylistId == playlist.id,
                            onDismissRequest = onDismissPlaylistMenu
                        ) {
                            if (playlistSongs.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Play") },
                                    onClick = { onPlayPlaylist(playlistSongs) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Shuffle") },
                                    onClick = { onShufflePlaylist(playlistSongs) }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                onClick = { onRenamePlaylist(playlist) }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = p.accent) },
                                onClick = { onDeletePlaylist(playlist) }
                            )
                        }
                    }
                }
            )
        }

        if (uiState.playlists.isEmpty()) {
            item {
                EmptyCard(
                    p = p,
                    title = "Build your playlists",
                    message = "Create custom playlists to organise albums, moods, or workouts.",
                    actionLabel = "Create playlist",
                    action = onCreatePlaylist
                )
            }
        }
    }
}

@Composable
private fun FoldersBrowser(
    p: SonicPalette,
    context: Context,
    uiState: SonicUiState,
    sortedSongs: List<Song>,
    songMenuTargetId: Long?,
    onToggleTreeMode: () -> Unit,
    onOpenFlatFolder: (String) -> Unit,
    onEnterTreeNode: (String) -> Unit,
    onNavigateTreeUp: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onShuffleSongs: (List<Song>) -> Unit,
    onSongMenu: (Song) -> Unit,
    onDismissSongMenu: () -> Unit,
    songMenuContent: @Composable (Song) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !uiState.folderTreeMode,
                    onClick = { if (uiState.folderTreeMode) onToggleTreeMode() },
                    label = { Text("All folders") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = p.accent,
                        selectedLabelColor = Color.White,
                        labelColor = p.muted
                    ),
                    modifier = Modifier.testTag("folders_flat_chip")
                )
                FilterChip(
                    selected = uiState.folderTreeMode,
                    onClick = { if (!uiState.folderTreeMode) onToggleTreeMode() },
                    label = { Text("Browse tree") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = p.accent,
                        selectedLabelColor = Color.White,
                        labelColor = p.muted
                    ),
                    modifier = Modifier.testTag("folders_tree_chip")
                )
            }
            if (uiState.folderTreeMode && uiState.folderTreePath.isNotEmpty()) {
                TextButton(onClick = onNavigateTreeUp) {
                    Icon(
                        imageVector = SonicIcons.ArrowBack,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Up", color = p.accent)
                }
            }
        }

        if (!uiState.folderTreeMode) {
            val groupedFolders = remember(sortedSongs, uiState.searchQuery) {
                sortedSongs
                    .groupBy { it.folder }
                    .entries
                    .map { (folderPath, groupSongs) ->
                        val sample = groupSongs.first()
                        Triple(folderPath, sample.folderName, sample.relativePath to groupSongs.size)
                    }
                    .filter { (_, name, meta) ->
                        uiState.searchQuery.isBlank() ||
                            name.contains(uiState.searchQuery, ignoreCase = true) ||
                            meta.first.contains(uiState.searchQuery, ignoreCase = true)
                    }
                    .sortedBy { it.second.lowercase() }
            }

            if (groupedFolders.isEmpty()) {
                EmptyCard(
                    p = p,
                    title = "No matching folders",
                    message = "Try a different search term.",
                    modifier = Modifier.padding(18.dp),
                    showAction = false
                ) {}
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    items(groupedFolders, key = { it.first }) { (folderPath, name, meta) ->
                        val (relPath, count) = meta
                        CollectionRow(
                            p = p,
                            title = name,
                            subtitle = "$count ${if (count == 1) "song" else "songs"} • $relPath",
                            icon = SonicIcons.Folder,
                            onClick = { onOpenFlatFolder(folderPath) }
                        )
                    }
                }
            }
        } else {
            val breadcrumbLabel = if (uiState.folderTreePath.isEmpty()) {
                "Storage"
            } else {
                "Storage > " + uiState.folderTreePath.replace("/", " > ")
            }
            val (subdirs, directSongs) = remember(sortedSongs, uiState.folderTreePath, uiState.searchQuery) {
                val (dirs, tracks) = LibraryRepository.computeFolderTreeChildren(
                    songs = sortedSongs,
                    currentPathPrefix = uiState.folderTreePath
                )
                val filteredDirs = if (uiState.searchQuery.isBlank()) dirs else dirs.filter {
                    it.name.contains(uiState.searchQuery, ignoreCase = true) ||
                        it.path.contains(uiState.searchQuery, ignoreCase = true)
                }
                val filteredTracks = SonicMusicViewModel.filterSongs(tracks, uiState.searchQuery)
                filteredDirs to filteredTracks
            }

            val branchSongs = remember(sortedSongs, uiState.folderTreePath) {
                val prefix = uiState.folderTreePath.trim('/')
                if (prefix.isEmpty()) sortedSongs
                else sortedSongs.filter {
                    val rel = it.relativePath.trim('/')
                    rel == prefix || rel.startsWith("$prefix/")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = breadcrumbLabel,
                    color = p.muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (branchSongs.isNotEmpty()) {
                    TextButton(onClick = { onShuffleSongs(branchSongs) }) {
                        Text("Shuffle folder", color = p.accent, fontSize = 12.sp)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(subdirs, key = { "dir_${it.path}" }) { subdir ->
                    CollectionRow(
                        p = p,
                        title = subdir.name,
                        subtitle = "${subdir.songCount} ${if (subdir.songCount == 1) "song" else "songs"}",
                        icon = SonicIcons.Folder,
                        onClick = { onEnterTreeNode(subdir.path) }
                    )
                }
                items(directSongs, key = { "song_${it.id}" }) { song ->
                    SongRow(
                        p = p,
                        context = context,
                        song = song,
                        active = uiState.currentSong?.id == song.id,
                        isFavorite = uiState.favorites.contains(song.id),
                        onClick = { onPlaySong(song, directSongs) },
                        onMenu = { onSongMenu(song) },
                        menuExpanded = songMenuTargetId == song.id,
                        onDismissMenu = onDismissSongMenu,
                        menuContent = { songMenuContent(song) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackListSection(
    p: SonicPalette,
    context: Context,
    uiState: SonicUiState,
    visibleSongs: List<Song>,
    songMenuTargetId: Long?,
    onBack: () -> Unit,
    onPlaySong: (Song) -> Unit,
    onShuffleContext: () -> Unit,
    onSongMenu: (Song) -> Unit,
    onDismissSongMenu: () -> Unit,
    songMenuContent: @Composable (Song) -> Unit
) {
    val sectionTitle = when {
        uiState.selectedTab == LibraryTab.PLAYLISTS && uiState.selectedPlaylistId == SonicMusicViewModel.FAVOURITES_PLAYLIST_ID ->
            "FAVOURITES"
        uiState.selectedTab == LibraryTab.PLAYLISTS && uiState.selectedPlaylistId != null ->
            uiState.playlists.firstOrNull { it.id == uiState.selectedPlaylistId }?.name?.uppercase() ?: "PLAYLIST"
        uiState.selectedAlbum != null -> uiState.selectedAlbum.uppercase()
        uiState.selectedArtist != null -> uiState.selectedArtist.uppercase()
        uiState.selectedFolder != null ->
            LibraryRepository.formatRelativePath(uiState.selectedFolder).uppercase()
        else -> "${visibleSongs.size} TRACKS"
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (uiState.hasSubSelection) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("collection_back_button")
                    ) {
                        Icon(
                            imageVector = SonicIcons.ArrowBack,
                            contentDescription = "Back",
                            tint = p.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Column {
                    Text(
                        text = sectionTitle,
                        color = p.muted,
                        fontSize = 11.sp,
                        letterSpacing = 1.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (uiState.hasSubSelection) {
                        Text(
                            text = "${visibleSongs.size} ${if (visibleSongs.size == 1) "track" else "tracks"}",
                            color = p.muted,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            if (visibleSongs.isNotEmpty() && uiState.hasSubSelection) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onPlaySong(visibleSongs.first()) }) {
                        Text("Play all", color = p.text, fontSize = 12.sp)
                    }
                    TextButton(onClick = onShuffleContext) {
                        Text("Shuffle", color = p.accent, fontSize = 12.sp)
                    }
                }
            }
        }

        if (visibleSongs.isEmpty()) {
            val emptyMessage = when {
                uiState.selectedTab == LibraryTab.PLAYLISTS &&
                    uiState.selectedPlaylistId == SonicMusicViewModel.FAVOURITES_PLAYLIST_ID ->
                    "Add songs to favourites from the three-dot menu or Now Playing."
                uiState.selectedTab == LibraryTab.PLAYLISTS ->
                    "Add songs to this playlist from any track's three-dot menu."
                else -> "No matching songs found."
            }
            EmptyCard(
                p = p,
                title = "Nothing here yet",
                message = emptyMessage,
                modifier = Modifier.padding(18.dp),
                showAction = false
            ) {}
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(visibleSongs, key = { it.id }) { song ->
                    SongRow(
                        p = p,
                        context = context,
                        song = song,
                        active = uiState.currentSong?.id == song.id,
                        isFavorite = uiState.favorites.contains(song.id),
                        onClick = { onPlaySong(song) },
                        onMenu = { onSongMenu(song) },
                        menuExpanded = songMenuTargetId == song.id,
                        onDismissMenu = onDismissSongMenu,
                        menuContent = { songMenuContent(song) }
                    )
                }
            }
        }
    }
}

private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun requiredPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

private fun hasAudioPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED

private fun hasLegacyWritePermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        true
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
