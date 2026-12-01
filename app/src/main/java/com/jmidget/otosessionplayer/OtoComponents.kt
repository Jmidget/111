package com.jmidget.otosessionplayer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun SongsWithFastScroller(
    songs: List<Song>,
    currentSongId: Long?,
    selectedSongIds: Set<Long> = emptySet(),
    onSongClick: (Int) -> Unit,
    onSongLongClick: (Song) -> Unit = {},
    onAddToSessionClick: (Song) -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val alphabet = remember { listOf("#") + ('A'..'Z').map { it.toString() } }
    var activeLetter by remember { mutableStateOf<String?>(null) }
    val isSelectionMode = selectedSongIds.isNotEmpty()

    val letterIndexMap = remember(songs) {
        val map = mutableMapOf<String, Int>()
        songs.forEachIndexed { idx, song ->
            val first = song.title.trim().firstOrNull()?.uppercaseChar()
            val key = if (first != null && first in 'A'..'Z') first.toString() else "#"
            if (!map.containsKey(key)) map[key] = idx
        }
        map
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 34.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
                SongRowItem(
                    song = song,
                    isPlaying = song.id == currentSongId,
                    isSelectionMode = isSelectionMode,
                    isSelected = selectedSongIds.contains(song.id),
                    onClick = { onSongClick(index) },
                    onLongClick = { onSongLongClick(song) },
                    onAddClick = { onAddToSessionClick(song) }
                )
            }
        }

        var railHeight by remember { mutableFloatStateOf(1f) }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp, top = 12.dp, bottom = 96.dp)
                .width(24.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f))
                .onSizeChanged { railHeight = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(songs) {
                    detectTapGestures { offset ->
                        val idx = ((offset.y / railHeight) * alphabet.size).toInt().coerceIn(0, alphabet.lastIndex)
                        val letter = alphabet[idx]
                        activeLetter = letter
                        letterIndexMap[letter]?.let { target -> scope.launch { listState.scrollToItem(target) } }
                    }
                }
                .pointerInput(songs) {
                    detectDragGestures(
                        onDragEnd = { activeLetter = null },
                        onDragCancel = { activeLetter = null }
                    ) { change, _ ->
                        change.consume()
                        val idx = ((change.position.y / railHeight) * alphabet.size).toInt().coerceIn(0, alphabet.lastIndex)
                        val letter = alphabet[idx]
                        activeLetter = letter
                        letterIndexMap[letter]?.let { target -> scope.launch { listState.scrollToItem(target) } }
                    }
                }
        ) {
            alphabet.forEach { letter ->
                Text(
                    text = letter,
                    fontSize = 9.sp,
                    fontWeight = if (activeLetter == letter) FontWeight.Bold else FontWeight.Medium,
                    color = if (activeLetter == letter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (activeLetter != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Text(
                    text = activeLetter!!,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRowItem(
    song: Song,
    isPlaying: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onAddClick: () -> Unit
) {
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.tertiaryContainer
        isPlaying -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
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
                model = song.albumArtUri,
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
        if (!isSelectionMode) {
            IconButton(onClick = onAddClick) {
                Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Add to Playlist Session")
            }
        }
    }
}
@Composable
fun FoldersBrowser(
    allSongs: List<Song>,
    currentSongId: Long?,
    onPlayFolderSongs: (List<Song>, Int) -> Unit,
    onAddToSessionClick: (Song) -> Unit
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
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { selectedFolderPath = path }
                        .padding(14.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${songsInFolder.size} tracks • $path", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                }
            }
        }
    } else {
        val folderSongs = folders.firstOrNull { it.first == selectedFolderPath }?.third.orEmpty()
        val folderTitle = folders.firstOrNull { it.first == selectedFolderPath }?.second ?: "Folder"
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                IconButton(onClick = { selectedFolderPath = null }) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back to Folders")
                }
                Text(folderTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { if (folderSongs.isNotEmpty()) onPlayFolderSongs(folderSongs, 0) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play All")
                }
            }
            SongsWithFastScroller(
                songs = folderSongs,
                currentSongId = currentSongId,
                onSongClick = { idx -> onPlayFolderSongs(folderSongs, idx) },
                onAddToSessionClick = onAddToSessionClick
            )
        }
    }
}
// --- PASTE THIS AT THE VERY BOTTOM OF OtoComponents.kt ---

@Composable
fun PlaylistsCollageGrid(
    sessions: List<PlaylistSession>,
    songMap: Map<Long, Song>,
    activeSessionId: String,
    onSelectSession: (PlaylistSession) -> Unit,
    onPlaySession: (PlaylistSession) -> Unit,
    onCreateNewPlaylist: () -> Unit
) {
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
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
            val coverUris = remember(sessionSongs) {
                sessionSongs.map { it.albumArtUri }.distinct().take(5).ifEmpty {
                    sessionSongs.take(5).map { it.albumArtUri }
                }
            }
            val isActive = session.id == activeSessionId

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectSession(session) }
            ) {
                // Rounded Square 5-Cover Diagonal Collage Card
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
                    if (coverUris.isEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp).align(Alignment.Center)
                        )
                    } else {
                        // Diagonal 5-tile collage layout matching Oto Music
                        val tilePositions = listOf(
                            Alignment.TopStart,
                            Alignment.TopEnd,
                            Alignment.Center,
                            Alignment.BottomStart,
                            Alignment.BottomEnd
                        )
                        coverUris.forEachIndexed { idx, uri ->
                            val align = tilePositions[idx % tilePositions.size]
                            val tileSize = if (idx == 2) 0.56f else 0.50f
                            AsyncImage(
                                model = uri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize(tileSize)
                                    .align(align)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                    }

                    // Circular Play Overlay Button in Bottom-Left Corner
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

        // "+ New Playlist" Card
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
    onPlayAlbumSongs: (List<Song>, Int) -> Unit,
    onAddToSessionClick: (Song) -> Unit
) {
    val albums = remember(allSongs) {
        allSongs.groupBy { it.album }
            .map { (albumName, list) -> Triple(albumName, list.firstOrNull()?.artist ?: "Unknown Artist", list) }
            .sortedBy { it.first.lowercase() }
    }
    var selectedAlbum by remember { mutableStateOf<String?>(null) }

    if (selectedAlbum == null) {
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(albums.size) { idx ->
                val (albumName, artistName, songsInAlbum) = albums[idx]
                val coverUri = songsInAlbum.firstOrNull()?.albumArtUri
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
                        AsyncImage(
                            model = coverUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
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
                onSongClick = { idx -> onPlayAlbumSongs(albumSongs, idx) },
                onAddToSessionClick = onAddToSessionClick
            )
        }
    }
}

@Composable
fun ArtistsBrowser(
    allSongs: List<Song>,
    currentSongId: Long?,
    onPlayArtistSongs: (List<Song>, Int) -> Unit,
    onAddToSessionClick: (Song) -> Unit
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
                onSongClick = { idx -> onPlayArtistSongs(artistSongs, idx) },
                onAddToSessionClick = onAddToSessionClick
            )
        }
    }
}
