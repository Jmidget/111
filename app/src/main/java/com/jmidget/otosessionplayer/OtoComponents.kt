package com.jmidget.otosessionplayer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SongsWithFastScroller(
    songs: List<Song>,
    currentSongId: Long?,
    selectedSongIds: Set<Long> = emptySet(),
    onSongClick: (Int) -> Unit,
    onSongLongClick: (Song) -> Unit = {},
    onSwipeAddToQueue: ((Song) -> Unit)? = null,
    onSwipeRemoveFromPlaylist: ((Song) -> Unit)? = null,
    headerContent: (@Composable (androidx.compose.foundation.lazy.LazyListState) -> Unit)? = null
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val isSelectionMode = selectedSongIds.isNotEmpty()
    var isDraggingThumb by remember { mutableStateOf(false) }
    var showThumb by remember { mutableStateOf(false) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(listState.isScrollInProgress, isDraggingThumb) {
        if (listState.isScrollInProgress || isDraggingThumb) {
            showThumb = true
        } else {
            delay(1200)
            showThumb = false
        }
    }

    val totalItems = (songs.size + (if (headerContent != null) 1 else 0)).coerceAtLeast(1)
    val scrollFraction by remember {
        derivedStateOf {
            if (totalItems <= 1) 0f
            else (listState.firstVisibleItemIndex.toFloat() / (totalItems - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { trackHeightPx = (it.height - 140).toFloat().coerceAtLeast(1f) }
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (headerContent != null) {
                item(key = "collapsing_header") {
                    headerContent(listState)
                }
            }
            itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
                SongRowItem(
                    song = song,
                    isPlaying = song.id == currentSongId,
                    isSelectionMode = isSelectionMode,
                    isSelected = selectedSongIds.contains(song.id),
                    onClick = { onSongClick(index) },
                    onLongClick = { onSongLongClick(song) },
                    onSwipeAddToQueue = onSwipeAddToQueue?.let { { it(song) } },
                    onSwipeRemoveFromPlaylist = onSwipeRemoveFromPlaylist?.let { { it(song) } }
                )
            }
        }

        AnimatedVisibility(
            visible = showThumb && songs.size > 8,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 6.dp, top = 12.dp)
                .offset { IntOffset(0, (scrollFraction * trackHeightPx).roundToInt()) }
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .size(34.dp)
                    .pointerInput(songs.size, trackHeightPx) {
                        detectVerticalDragGestures(
                            onDragStart = { isDraggingThumb = true },
                            onDragEnd = { isDraggingThumb = false },
                            onDragCancel = { isDraggingThumb = false }
                        ) { change, dragAmount ->
                            change.consume()
                            val currentOffset = scrollFraction * trackHeightPx
                            val nextFrac = ((currentOffset + dragAmount) / trackHeightPx).coerceIn(0f, 1f)
                            val targetIdx = (nextFrac * (totalItems - 1)).roundToInt().coerceIn(0, totalItems - 1)
                            scope.launch { listState.scrollToItem(targetIdx) }
                        }
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = "Scroll",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SongRowItem(
    song: Song,
    isPlaying: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onSwipeAddToQueue: (() -> Unit)? = null,
    onSwipeRemoveFromPlaylist: (() -> Unit)? = null
) {
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.tertiaryContainer
        isPlaying -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    onSwipeAddToQueue?.invoke()
                    false // Snap row back cleanly after queuing
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    if (onSwipeRemoveFromPlaylist != null) {
                        onSwipeRemoveFromPlaylist.invoke()
                        true
                    } else false
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = onSwipeAddToQueue != null && !isSelectionMode,
        enableDismissFromEndToStart = onSwipeRemoveFromPlaylist != null && !isSelectionMode,
        backgroundContent = {
            val dir = dismissState.dismissDirection
            val pillColor = when (dir) {
                SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.secondaryContainer
                SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer
                else -> Color.Transparent
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(pillColor)
                    .padding(horizontal = 18.dp)
            ) {
                if (dir == SwipeToDismissBoxValue.StartToEnd) {
                    Icon(Icons.Rounded.QueuePlayNext, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Spacer(Modifier.width(8.dp))
                    Text("Play Next", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                Spacer(Modifier.weight(1f))
                if (dir == SwipeToDismissBoxValue.EndToStart && onSwipeRemoveFromPlaylist != null) {
                    Text("Remove", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Rounded.PlaylistRemove, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(bgColor)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(10.dp)
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                AsyncImage(
                    model = TrackArtRequest(song.contentUri, song.albumArtUri),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isPlaying || isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${song.artist} • ${formatDurationMs(song.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
@Composable
fun FoldersBrowser(
    allSongs: List<Song>,
    currentSongId: Long?,
    selectedSongIds: Set<Long> = emptySet(),
    onPlayFolderSongs: (List<Song>, Int) -> Unit,
    onSongLongClick: (Song) -> Unit = {}
) {
    val folders = remember(allSongs) {
        allSongs.groupBy { it.folderPath }
            .map { (path, list) -> Triple(path, list.firstOrNull()?.folderName ?: "Folder", list) }
            .sortedBy { it.second.lowercase() }
    }
    var selectedFolderPath by remember { mutableStateOf<String?>(null) }

    if (selectedFolderPath == null) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(folders) { _, (path, name, songsInFolder) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable { selectedFolderPath = path }
                        .padding(14.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${songsInFolder.size} tracks • $path", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                }
            }
        }
    } else {
        val folderSongs = folders.firstOrNull { it.first == selectedFolderPath }?.third.orEmpty()
        val folderName = folders.firstOrNull { it.first == selectedFolderPath }?.second ?: "Folder"
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                IconButton(onClick = { selectedFolderPath = null }) { Icon(Icons.Rounded.ArrowBack, contentDescription = "Back") }
                Text("$folderName (${folderSongs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { if (folderSongs.isNotEmpty()) onPlayFolderSongs(folderSongs, 0) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play All")
                }
            }
            SongsWithFastScroller(
                songs = folderSongs,
                currentSongId = currentSongId,
                selectedSongIds = selectedSongIds,
                onSongClick = { idx -> onPlayFolderSongs(folderSongs, idx) },
                onSongLongClick = onSongLongClick
            )
        }
    }
}
@Composable
fun CollapsingDiagonalPlaylistHeader(
    playlistName: String,
    songs: List<Song>,
    hasSavedSession: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onBack: () -> Unit,
    onPlayOrResume: () -> Unit,
    onShufflePlaylist: () -> Unit,
    onRenamePlaylist: (() -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)?
) {
    val totalMs = remember(songs) { songs.sumOf { it.durationMs } }
    // Group all distinct tracks in the playlist into 3-row columns
    val columnTriples = remember(playlistName, songs.size) {
        if (songs.isEmpty()) emptyList()
        else {
            val distinct = songs.distinctBy { "${it.albumId}_${it.title}" }
            val pool = if (distinct.size >= 4) distinct else songs
            val rem = pool.size % 3
            val padded = if (rem == 0) pool else pool + pool.take(3 - rem)
            padded.chunked(3)
        }
    }

    // Continuous 60fps one-direction conveyor scroll across ALL columns in the playlist
    val mosaicRowState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(playlistName, columnTriples.size) {
        if (columnTriples.isNotEmpty()) {
            var lastNanos = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                val scrolled = mosaicRowState.scrollBy(38f * dtSec)
                if (scrolled == 0f) {
                    mosaicRowState.scrollToItem(0)
                }
            }
        }
    }

    val scrollOffsetPx by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 500f
            else listState.firstVisibleItemScrollOffset.toFloat()
        }
    }
    val collapseAlpha = (1f - (scrollOffsetPx / 420f)).coerceIn(0.25f, 1f)

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Box(
            contentAlignment = Alignment.TopStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(215.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            if (columnTriples.isNotEmpty()) {
                // Infinite repeating LazyRow of 3-row tilted columns — zero flashing, fills top-left corner
                androidx.compose.foundation.lazy.LazyRow(
                    state = mosaicRowState,
                    userScrollEnabled = false,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .requiredWidth(650.dp)
                        .requiredHeight(360.dp)
                        .rotate(-16f)
                        .offset {
                            IntOffset(
                                x = (-44 - (scrollOffsetPx * 0.25f)).roundToInt(),
                                y = (-68 - (scrollOffsetPx * 0.14f)).roundToInt()
                            )
                        }
                ) {
                    items(Int.MAX_VALUE) { virtualCol ->
                        val triple = columnTriples[virtualCol % columnTriples.size]
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            triple.forEach { s ->
                                AsyncImage(
                                    model = TrackArtRequest(s.contentUri, s.albumArtUri),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alpha = collapseAlpha,
                                    modifier = Modifier
                                        .size(106.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.22f),
                                Color.Transparent,
                                MaterialTheme.colorScheme.background
                            )
                        )
                    )
            )

            FilledTonalIconButton(
                onClick = onBack,
                shape = CircleShape,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp).size(38.dp)
            ) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "Back to Playlists")
            }

            if (onRenamePlaylist != null || onDeletePlaylist != null) {
                var menuExpanded by remember { mutableStateOf(false) }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                ) {
                    if (onRenamePlaylist != null) {
                        Box {
                            FilledTonalIconButton(
                                onClick = { menuExpanded = true },
                                shape = CircleShape,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Playlist Options")
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Rename playlist") },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onRenamePlaylist()
                                    }
                                )
                            }
                        }
                    }
                    if (onDeletePlaylist != null) {
                        FilledTonalIconButton(
                            onClick = onDeletePlaylist,
                            shape = CircleShape,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Playlist", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = playlistName,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${songs.size} Songs • ${formatDurationMs(totalMs)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = onPlayOrResume,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (hasSavedSession) "Resume" else "Play all", fontWeight = FontWeight.Bold)
            }

            FilledTonalIconButton(
                onClick = onShufflePlaylist,
                shape = CircleShape,
                modifier = Modifier.size(46.dp)
            ) {
                Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle Playlist")
            }
        }
    }
}
@Composable
fun PlaylistsCollageGrid(
    sessions: List<PlaylistSession>,
    songMap: Map<Long, Song>,
    activeSessionId: String,
    onSelectSession: (PlaylistSession) -> Unit,
    onPlaySession: (PlaylistSession) -> Unit,
    onCreateNewPlaylist: () -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(sessions.size, key = { sessions[it].id }) { index ->
            val session = sessions[index]
            val sessionSongs = remember(session.songIds, songMap) {
                session.songIds.mapNotNull { songMap[it] }
            }
            val tileSongs = remember(sessionSongs) {
                sessionSongs.distinctBy { it.albumId }.take(5).ifEmpty { sessionSongs.take(5) }
            }
            val isActive = session.id == activeSessionId

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectSession(session) }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            if (isActive) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                ) {
                    if (tileSongs.isEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp).align(Alignment.Center)
                        )
                    } else {
                        val tilePositions = listOf(
                            Alignment.TopStart,
                            Alignment.TopEnd,
                            Alignment.Center,
                            Alignment.BottomStart,
                            Alignment.BottomEnd
                        )
                        tileSongs.forEachIndexed { idx, s ->
                            val align = tilePositions[idx % tilePositions.size]
                            val tileSize = if (idx == 2) 0.56f else 0.50f
                            AsyncImage(
                                model = TrackArtRequest(s.contentUri, s.albumArtUri),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize(tileSize)
                                    .align(align)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                    }

                    FilledIconButton(
                        onClick = { onPlaySession(session) },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .size(38.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play ${session.name}")
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = session.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${session.songIds.size} Songs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCreateNewPlaylist() }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "New Playlist",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("New Playlist", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text("Create session", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun AlbumsBrowser(
    allSongs: List<Song>,
    currentSongId: Long?,
    selectedSongIds: Set<Long> = emptySet(),
    onPlayAlbumSongs: (List<Song>, Int) -> Unit,
    onSongLongClick: (Song) -> Unit = {}
) {
    val albums = remember(allSongs) {
        allSongs.groupBy { it.album }
            .map { (albumName, list) -> Triple(albumName, list.firstOrNull()?.artist ?: "Unknown Artist", list) }
            .sortedBy { it.first.lowercase() }
    }
    var selectedAlbum by remember { mutableStateOf<String?>(null) }

    if (selectedAlbum == null) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(albums.size) { idx ->
                val (albumName, artistName, songsInAlbum) = albums[idx]
                val firstSong = songsInAlbum.firstOrNull()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedAlbum = albumName }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Icon(Icons.Rounded.Album, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        if (firstSong != null) {
                            AsyncImage(
                                model = TrackArtRequest(firstSong.contentUri, firstSong.albumArtUri),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(albumName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$artistName • ${songsInAlbum.size} tracks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    } else {
        val albumSongs = albums.firstOrNull { it.first == selectedAlbum }?.third.orEmpty()
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                IconButton(onClick = { selectedAlbum = null }) { Icon(Icons.Rounded.ArrowBack, contentDescription = "Back to Albums") }
                Text(selectedAlbum ?: "Album", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { if (albumSongs.isNotEmpty()) onPlayAlbumSongs(albumSongs, 0) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play All")
                }
            }
            SongsWithFastScroller(
                songs = albumSongs,
                currentSongId = currentSongId,
                selectedSongIds = selectedSongIds,
                onSongClick = { idx -> onPlayAlbumSongs(albumSongs, idx) },
                onSongLongClick = onSongLongClick
            )
        }
    }
}
@Composable
fun ArtistsBrowser(
    allSongs: List<Song>,
    currentSongId: Long?,
    selectedSongIds: Set<Long> = emptySet(),
    onPlayArtistSongs: (List<Song>, Int) -> Unit,
    onSongLongClick: (Song) -> Unit = {}
) {
    val artists = remember(allSongs) {
        allSongs.groupBy { it.artist }
            .map { (artistName, list) -> Pair(artistName, list) }
            .sortedBy { it.first.lowercase() }
    }
    var selectedArtist by remember { mutableStateOf<String?>(null) }

    if (selectedArtist == null) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(artists) { _, (artistName, songsByArtist) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable { selectedArtist = artistName }
                        .padding(12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(artistName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${songsByArtist.size} tracks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                }
            }
        }
    } else {
        val artistSongs = artists.firstOrNull { it.first == selectedArtist }?.second.orEmpty()
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                IconButton(onClick = { selectedArtist = null }) { Icon(Icons.Rounded.ArrowBack, contentDescription = "Back to Artists") }
                Text(selectedArtist ?: "Artist", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { if (artistSongs.isNotEmpty()) onPlayArtistSongs(artistSongs, 0) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play All")
                }
            }
            SongsWithFastScroller(
                songs = artistSongs,
                currentSongId = currentSongId,
                selectedSongIds = selectedSongIds,
                onSongClick = { idx -> onPlayArtistSongs(artistSongs, idx) },
                onSongLongClick = onSongLongClick
            )
        }
    }
}
