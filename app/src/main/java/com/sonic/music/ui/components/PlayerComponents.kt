package com.sonic.music.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sonic.music.R
import com.sonic.music.data.LibraryRepository
import com.sonic.music.model.QueueEntry
import com.sonic.music.model.Song
import com.sonic.music.model.SongDetails
import com.sonic.music.model.SonicRepeatMode
import com.sonic.music.model.UserPlaylist
import com.sonic.music.ui.theme.SonicPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AlbumArt(
    context: Context,
    song: Song,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(song.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(song.id) {
        bitmap = withContext(Dispatchers.IO) {
            LibraryRepository.loadAlbumArtBytes(context, song)?.let {
                LibraryRepository.decodeSampledBitmap(it)
            }
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = "${song.album.ifBlank { song.title }} artwork",
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier.background(paleArtColor(song.id)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = SonicIcons.MusicNote,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

private fun paleArtColor(id: Long): Color =
    listOf(Color(0xFF0E2A47), Color(0xFF123C63), Color(0xFF0A6E8A), Color(0xFF1B4D7A))[
        ((id.coerceAtLeast(0L) % 4L).toInt())
    ]

@Composable
fun SongRow(
    p: SonicPalette,
    context: Context,
    song: Song,
    active: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    menuExpanded: Boolean = false,
    onDismissMenu: () -> Unit = {},
    menuContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) p.raised else p.bg)
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 2.dp, top = 7.dp, bottom = 7.dp)
            .testTag("song_row_${song.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArt(
            context = context,
            song = song,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(9.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = if (active) p.accent else p.text,
                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = song.artist.ifBlank { "Unknown artist" },
                color = p.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isFavorite) {
            Icon(
                imageVector = SonicIcons.FavoriteFilled,
                contentDescription = "Favourite",
                tint = p.accent,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(15.dp)
            )
        }
        Text(
            text = LibraryRepository.formatDuration(song.duration),
            color = p.muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Box {
            IconButton(
                onClick = onMenu,
                modifier = Modifier.testTag("song_menu_button_${song.id}")
            ) {
                Icon(
                    imageVector = SonicIcons.MoreVert,
                    contentDescription = "Options for ${song.title}",
                    tint = p.muted
                )
            }
            if (menuContent != null) {
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = onDismissMenu
                ) {
                    menuContent()
                }
            }
        }
    }
}

@Composable
fun CollectionRow(
    p: SonicPalette,
    title: String,
    subtitle: String,
    icon: ImageVector = SonicIcons.MusicNote,
    iconTint: Color = p.accent,
    onClick: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(p.panel)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(p.raised),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = p.text,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = p.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailingAction != null) {
            trailingAction()
        } else {
            Icon(
                imageVector = SonicIcons.ChevronRight,
                contentDescription = null,
                tint = p.muted,
                modifier = Modifier.padding(end = 8.dp)
            )
        }
    }
}

@Composable
fun MiniPlayer(
    p: SonicPalette,
    context: Context,
    song: Song,
    playing: Boolean,
    position: Long,
    duration: Long,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit
) {
    Surface(
        color = p.raised,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clickable(onClick = onOpen)
            .testTag("mini_player")
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumArt(
                    context = context,
                    song = song,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        color = p.text,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.artist.ifBlank { "Unknown artist" },
                        color = p.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onOpenQueue,
                    modifier = Modifier.testTag("mini_player_queue_button")
                ) {
                    Icon(
                        imageVector = SonicIcons.QueueMusic,
                        contentDescription = "Open playback queue",
                        tint = p.muted
                    )
                }
                IconButton(
                    onClick = onToggle,
                    modifier = Modifier.testTag("mini_player_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (playing) SonicIcons.Pause else SonicIcons.Play,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = p.accent
                    )
                }
                IconButton(
                    onClick = onNext,
                    modifier = Modifier.testTag("mini_player_next_button")
                ) {
                    Icon(
                        imageVector = SonicIcons.SkipNext,
                        contentDescription = "Next track",
                        tint = p.text
                    )
                }
            }
            LinearProgressIndicator(
                progress = { if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = p.accent,
                trackColor = p.line
            )
        }
    }
}

@Composable
fun NowPlayingDialog(
    p: SonicPalette,
    context: Context,
    song: Song,
    playing: Boolean,
    position: Long,
    duration: Long,
    shuffleEnabled: Boolean,
    repeatMode: SonicRepeatMode,
    isFavorite: Boolean,
    queueSize: Int,
    onClose: () -> Unit,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    onOpenDetails: () -> Unit
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onClose)

        var menuExpanded by remember { mutableStateOf(false) }
        var isDragging by remember { mutableStateOf(false) }
        var dragFraction by remember(song.id) { mutableFloatStateOf(0f) }

        val safeDuration = duration.coerceAtLeast(0L)
        val displayedPosition = if (isDragging) {
            (dragFraction.coerceIn(0f, 1f) * safeDuration).toLong()
        } else {
            position.coerceIn(0L, safeDuration)
        }
        val progressFraction = if (safeDuration > 0L) {
            if (isDragging) dragFraction.coerceIn(0f, 1f)
            else (position.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(p.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("now_playing_close_button")
                ) {
                    Icon(
                        imageVector = SonicIcons.ChevronDown,
                        contentDescription = "Collapse now playing",
                        tint = p.text,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Text(
                    text = "NOW PLAYING",
                    color = p.muted,
                    letterSpacing = 2.sp,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("now_playing_menu_button")
                    ) {
                        Icon(
                            imageVector = SonicIcons.MoreVert,
                            contentDescription = "Now playing options",
                            tint = p.text
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Song details") },
                            onClick = {
                                menuExpanded = false
                                onOpenDetails()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to playlist") },
                            onClick = {
                                menuExpanded = false
                                onOpenAddToPlaylist()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isFavorite) "Remove from favourites" else "Add to favourites") },
                            onClick = {
                                menuExpanded = false
                                onToggleFavorite()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("View queue ($queueSize)") },
                            onClick = {
                                menuExpanded = false
                                onOpenQueue()
                            }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = 360.dp)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                    contentAlignment = Alignment.Center
                ) {
                    // A soft cyan light behind the artwork: the brand's glow, kept gentle.
                    Box(
                        Modifier
                            .matchParentSize()
                            .scale(1.14f)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        p.accent.copy(alpha = 0.18f),
                                        p.accent.copy(alpha = 0.05f),
                                        Color.Transparent
                                    )
                                ),
                                CircleShape
                            )
                    )
                    AlbumArt(
                        context = context,
                        song = song,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(22.dp))
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            color = p.text,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = buildString {
                                append(song.artist.ifBlank { "Unknown artist" })
                                if (song.album.isNotBlank()) {
                                    append("  •  ")
                                    append(song.album)
                                }
                            },
                            color = p.muted,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("now_playing_favorite_button")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) SonicIcons.FavoriteFilled else SonicIcons.FavoriteOutline,
                            contentDescription = if (isFavorite) "Remove from favourites" else "Add to favourites",
                            tint = if (isFavorite) p.accent else p.muted
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                MinimalSeekBar(
                    progress = progressFraction,
                    isDragging = isDragging,
                    activeColor = p.accent,
                    trackColor = p.line,
                    enabled = safeDuration > 0L,
                    onTapSeek = { fraction ->
                        if (safeDuration > 0L) {
                            onSeek((fraction.coerceIn(0f, 1f) * safeDuration).toLong())
                        }
                    },
                    onDragStart = { fraction ->
                        isDragging = true
                        dragFraction = fraction.coerceIn(0f, 1f)
                    },
                    onDrag = { fraction ->
                        dragFraction = fraction.coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        if (safeDuration > 0L) {
                            onSeek((dragFraction.coerceIn(0f, 1f) * safeDuration).toLong())
                        }
                        isDragging = false
                    },
                    modifier = Modifier.testTag("now_playing_seek_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(LibraryRepository.formatDuration(displayedPosition), color = p.muted, fontSize = 11.sp)
                    Text(LibraryRepository.formatDuration(duration), color = p.muted, fontSize = 11.sp)
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier.testTag("now_playing_shuffle_button")
                    ) {
                        Icon(
                            imageVector = SonicIcons.Shuffle,
                            contentDescription = if (shuffleEnabled) "Shuffle on" else "Shuffle off",
                            tint = if (shuffleEnabled) p.accent else p.muted
                        )
                    }

                    IconButton(
                        onClick = onPrev,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("now_playing_prev_button")
                    ) {
                        Icon(
                            imageVector = SonicIcons.SkipPrevious,
                            contentDescription = "Previous track",
                            tint = p.text,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Surface(
                        color = p.accent,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggle)
                            .testTag("now_playing_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (playing) SonicIcons.Pause else SonicIcons.Play,
                                contentDescription = if (playing) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onNext,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("now_playing_next_button")
                    ) {
                        Icon(
                            imageVector = SonicIcons.SkipNext,
                            contentDescription = "Next track",
                            tint = p.text,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    IconButton(
                        onClick = onCycleRepeat,
                        modifier = Modifier.testTag("now_playing_repeat_button")
                    ) {
                        Icon(
                            imageVector = if (repeatMode == SonicRepeatMode.ONE) SonicIcons.RepeatOne else SonicIcons.Repeat,
                            contentDescription = repeatMode.label,
                            tint = if (repeatMode != SonicRepeatMode.OFF) p.accent else p.muted
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenQueue,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("now_playing_queue_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = SonicIcons.QueueMusic,
                            contentDescription = null,
                            tint = p.text,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Queue ($queueSize)", color = p.text, fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = onOpenAddToPlaylist,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("now_playing_add_playlist_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = SonicIcons.PlaylistAdd,
                            contentDescription = null,
                            tint = p.text,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Playlist", color = p.text, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun QueueDialog(
    p: SonicPalette,
    queue: List<QueueEntry>,
    currentIndex: Int,
    shuffleEnabled: Boolean,
    onDismiss: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClearUpcoming: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(p.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("queue_close_button")
                    ) {
                        Icon(
                            imageVector = SonicIcons.Close,
                            contentDescription = "Close queue",
                            tint = p.text
                        )
                    }
                    Column {
                        Text(
                            text = "Playback Queue",
                            color = p.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = buildString {
                                append("${queue.size} tracks")
                                if (shuffleEnabled) append("  •  Shuffle on")
                            },
                            color = p.muted,
                            fontSize = 12.sp
                        )
                    }
                }
                if (queue.size > 1) {
                    TextButton(
                        onClick = onClearUpcoming,
                        modifier = Modifier.testTag("queue_clear_button")
                    ) {
                        Text("Clear upcoming", color = p.accent, fontSize = 13.sp)
                    }
                }
            }

            HorizontalDivider(color = p.line, modifier = Modifier.padding(vertical = 8.dp))

            if (queue.isEmpty()) {
                EmptyCard(
                    p = p,
                    title = "Queue is empty",
                    message = "Play a song or tap Add to queue from any track menu.",
                    actionLabel = "Close",
                    action = onDismiss
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(queue, key = { "${it.index}_${it.mediaId}" }) { entry ->
                        val isCurrent = entry.index == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) p.raised else p.panel)
                                .clickable { onSelectIndex(entry.index) }
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                                .testTag("queue_item_${entry.index}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${entry.index + 1}",
                                color = if (isCurrent) p.accent else p.muted,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp,
                                modifier = Modifier.width(26.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = entry.title,
                                    color = if (isCurrent) p.accent else p.text,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.artist,
                                    color = p.muted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (entry.index > 0) {
                                IconButton(
                                    onClick = { onMoveItem(entry.index, entry.index - 1) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = SonicIcons.ArrowUp,
                                        contentDescription = "Move up",
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (entry.index < queue.lastIndex) {
                                IconButton(
                                    onClick = { onMoveItem(entry.index, entry.index + 1) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = SonicIcons.ArrowDown,
                                        contentDescription = "Move down",
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRemoveItem(entry.index) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = SonicIcons.Close,
                                    contentDescription = "Remove from queue",
                                    tint = p.muted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SongDetailsDialog(
    p: SonicPalette,
    details: SongDetails,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditDetails: () -> Unit,
    onDeleteSong: () -> Unit
) {
    val song = details.song
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        titleContentColor = p.text,
        textContentColor = p.text,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = SonicIcons.Info,
                    contentDescription = null,
                    tint = p.accent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Song details",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                DetailRow(p, "Title", song.title.takeIf { it.isNotBlank() } ?: "Not available")
                DetailRow(p, "Artist", song.artist.takeIf { it.isNotBlank() } ?: "Not available")
                DetailRow(p, "Album", song.album.takeIf { it.isNotBlank() } ?: "Not available")
                DetailRow(
                    p,
                    "Duration",
                    if (song.duration > 0L) LibraryRepository.formatDuration(song.duration) else "Not available"
                )
                DetailRow(
                    p,
                    "Date",
                    LibraryRepository.formatDateTime(
                        details.dateTimestampMs ?: LibraryRepository.resolveSongTimestampMs(song)
                    )
                )
                DetailRow(p, "File Path", song.filePath.takeIf { it.isNotBlank() } ?: "Not available")
                DetailRow(
                    p,
                    "File Size",
                    if (song.sizeBytes > 0L) LibraryRepository.formatFileSize(song.sizeBytes) else "Not available"
                )
                DetailRow(p, "Format", song.mimeType.takeIf { it.isNotBlank() } ?: "Not available")
                DetailRow(
                    p,
                    "Bitrate",
                    details.bitrateKbps?.takeIf { it > 0 }?.let { "$it kbps" } ?: "Not available"
                )
                DetailRow(
                    p,
                    "Sample Rate",
                    details.sampleRateHz?.takeIf { it > 0 }?.let { "$it Hz" } ?: "Not available"
                )

                HorizontalDivider(color = p.line, modifier = Modifier.padding(vertical = 4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onEditDetails,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, p.line),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("song_details_edit_button")
                    ) {
                        Icon(
                            imageVector = SonicIcons.Edit,
                            contentDescription = null,
                            tint = p.text,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Edit Details",
                            color = p.text,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onDeleteSong,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, p.accent),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("song_details_delete_button")
                    ) {
                        Icon(
                            imageVector = SonicIcons.Delete,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Delete Song",
                            color = p.accent,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onPlay()
                    onDismiss()
                }
            ) {
                Text("Play now", color = p.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onToggleFavorite) {
                    Text(if (isFavorite) "Unfavourite" else "Favourite", color = p.text)
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onAddToPlaylist()
                    }
                ) {
                    Text("Playlist", color = p.text)
                }
                TextButton(onClick = onDismiss) {
                    Text("Close", color = p.muted)
                }
            }
        }
    )
}

@Composable
fun EditSongDetailsDialog(
    p: SonicPalette,
    song: Song,
    isSaving: Boolean,
    errorMessage: String?,
    onSave: (title: String, artist: String, album: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(song.id) { mutableStateOf(song.title) }
    var artist by remember(song.id) { mutableStateOf(song.artist) }
    var album by remember(song.id) { mutableStateOf(song.album) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = p.panel,
        titleContentColor = p.text,
        textContentColor = p.text,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = SonicIcons.Edit,
                    contentDescription = null,
                    tint = p.accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Edit Details",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Song Title") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_song_title_input")
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("Artist") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_song_artist_input")
                )
                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    label = { Text("Album") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_song_album_input")
                )
                if (isSaving) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = p.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text("Saving metadata…", color = p.muted, fontSize = 12.sp)
                    }
                }
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = p.accent,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = { onSave(title, artist, album) },
                modifier = Modifier.testTag("edit_song_save_button")
            ) {
                Text("Save", color = p.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSaving,
                onClick = onDismiss,
                modifier = Modifier.testTag("edit_song_cancel_button")
            ) {
                Text("Cancel", color = p.muted)
            }
        }
    )
}

@Composable
fun DeleteSongConfirmDialog(
    p: SonicPalette,
    song: Song,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        titleContentColor = p.text,
        textContentColor = p.text,
        title = {
            Text(
                text = "Delete Song?",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = p.text
            )
        },
        text = {
            Text(
                text = "Are you sure you want to permanently delete \"${song.title}\" from your device? This action cannot be undone.",
                color = p.muted,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(containerColor = p.accent),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("delete_song_confirm_button")
            ) {
                Text("Delete", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("delete_song_cancel_button")
            ) {
                Text("Cancel", color = p.text)
            }
        }
    )
}

@Composable
private fun DetailRow(p: SonicPalette, label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(label.uppercase(), color = p.muted, fontSize = 10.sp, letterSpacing = 1.sp)
        Text(value, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun PlaylistPickerDialog(
    p: SonicPalette,
    song: Song,
    playlists: List<UserPlaylist>,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onSelectPlaylist: (String) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        titleContentColor = p.text,
        textContentColor = p.text,
        title = {
            Text(
                text = "Add to playlist",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = song.title,
                    color = p.muted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Surface(
                    color = p.raised,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onToggleFavorite()
                            onDismiss()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isFavorite) SonicIcons.FavoriteFilled else SonicIcons.FavoriteOutline,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Favourites", color = p.text, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (isFavorite) "Saved in Favourites (tap to remove)" else "Save to Favourites",
                                color = p.muted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                playlists.forEach { playlist ->
                    val alreadyAdded = playlist.songIds.contains(song.id)
                    Surface(
                        color = p.raised,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPlaylist(playlist.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = SonicIcons.QueueMusic,
                                contentDescription = null,
                                tint = p.text,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(playlist.name, color = p.text, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (alreadyAdded) "${playlist.songIds.size} songs • Already added" else "${playlist.songIds.size} songs",
                                    color = if (alreadyAdded) p.accent else p.muted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onCreateNew,
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = SonicIcons.Add,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Create new playlist", color = Color.White)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = p.muted)
            }
        }
    )
}

@Composable
fun PlaylistNameDialog(
    p: SonicPalette,
    title: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> String?,
    onDismiss: () -> Unit
) {
    var name by remember(initialValue) { mutableStateOf(initialValue) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        titleContentColor = p.text,
        textContentColor = p.text,
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorText = null
                    },
                    singleLine = true,
                    label = { Text("Playlist name") },
                    isError = errorText != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("playlist_name_input")
                )
                if (errorText != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(errorText!!, color = p.accent, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val err = onConfirm(name)
                    if (err == null) onDismiss() else errorText = err
                },
                modifier = Modifier.testTag("playlist_confirm_button")
            ) {
                Text(confirmLabel, color = p.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = p.muted)
            }
        }
    )
}

@Composable
fun MinimalSeekBar(
    progress: Float,
    isDragging: Boolean,
    activeColor: Color,
    trackColor: Color,
    enabled: Boolean,
    onTapSeek: (Float) -> Unit,
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableIntStateOf(1) }
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnTapSeek by rememberUpdatedState(onTapSeek)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    fun fractionForX(x: Float): Float =
        if (widthPx > 0) (x / widthPx.toFloat()).coerceIn(0f, 1f) else 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (currentEnabled) {
                        currentOnTapSeek(fractionForX(offset.x))
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (currentEnabled) {
                            currentOnDragStart(fractionForX(offset.x))
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        if (currentEnabled) {
                            change.consume()
                            currentOnDrag(fractionForX(change.position.x))
                        }
                    },
                    onDragEnd = {
                        if (currentEnabled) {
                            currentOnDragEnd()
                        }
                    },
                    onDragCancel = {
                        if (currentEnabled) {
                            currentOnDragEnd()
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
        ) {
            val strokeHeight = (if (isDragging) 5.dp else 3.5.dp).toPx()
            val y = size.height / 2f
            val clamped = progress.coerceIn(0f, 1f)

            drawLine(
                color = trackColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = strokeHeight,
                cap = StrokeCap.Round
            )
            if (clamped > 0f) {
                drawLine(
                    color = activeColor,
                    start = Offset(0f, y),
                    end = Offset(size.width * clamped, y),
                    strokeWidth = strokeHeight,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
fun AboutSonicDialog(
    p: SonicPalette,
    versionName: String?,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        titleContentColor = p.text,
        textContentColor = p.text,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.sonic_logo),
                    contentDescription = "Sonic Music logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(p.raised)
                )
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = "About Sonic Music",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = p.text
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Version ${versionName?.takeIf { it.isNotBlank() } ?: "1.0"}",
                        fontSize = 12.sp,
                        color = p.muted
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HorizontalDivider(color = p.line)
                Text(
                    text = "Music, without distractions.",
                    color = p.accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Sonic Music is built around one simple idea — your music should feel personal.",
                    color = p.text,
                    fontSize = 14.sp,
                    lineHeight = 21.sp
                )
                Text(
                    text = "A clean listening experience, thoughtful design and the freedom to enjoy your music your way.",
                    color = p.muted,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
                HorizontalDivider(color = p.line)
                Text(
                    text = "Made for the love of music.❤️",
                    color = p.muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("about_close_button")
            ) {
                Text("Close", color = p.accent, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun EmptyCard(
    p: SonicPalette,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String = "Refresh / Continue",
    showAction: Boolean = true,
    action: () -> Unit
) {
    Column(modifier.fillMaxWidth().padding(top = 10.dp), horizontalAlignment = Alignment.Start) {
        Surface(color = p.panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp)) {
                Text(title, color = p.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(message, color = p.muted, fontSize = 14.sp)
                if (showAction) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = action) {
                        Text(actionLabel, color = p.accent)
                    }
                }
            }
        }
    }
}
