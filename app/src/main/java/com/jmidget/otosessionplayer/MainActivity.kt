package com.jmidget.otosessionplayer

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val isDark = androidx.compose.foundation.isSystemInDarkTheme()
            val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (isDark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            } else {
                if (isDark) darkColorScheme() else lightColorScheme()
            }
            MaterialTheme(colorScheme = colorScheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    OtoSessionApp()
                }
            }
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtoSessionApp() {
    val context = LocalContext.current
    val requiredPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, requiredPerm) == PackageManager.PERMISSION_GRANTED)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permLauncher.launch(requiredPerm)
    }

    var allSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var sessions by remember { mutableStateOf<List<PlaylistSession>>(emptyList()) }
    var activeSessionId by remember { mutableStateOf("pl-all") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showNewSessionDialog by remember { mutableStateOf(false) }
    var songToAddToSession by remember { mutableStateOf<Song?>(null) }
    var showNowPlayingSheet by remember { mutableStateOf(false) }

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var currentSongId by remember { mutableStateOf<Long?>(null) }

    DisposableEffect(Unit) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            val mc = future.get()
            controller = mc
            mc.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    currentSongId = mediaItem?.mediaId?.toLongOrNull()
                    durationMs = mc.duration.coerceAtLeast(0L)
                }
            })
        }, MoreExecutors.directExecutor())
        onDispose { controller?.release() }
    }
    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            val loaded = MusicRepository.loadAllSongs(context)
            allSongs = loaded
            val (savedSessions, savedActive) = SessionStore.loadSessions(context, loaded.map { it.id })
            sessions = savedSessions
            activeSessionId = savedActive
        }
    }

    LaunchedEffect(controller, isPlaying) {
        while (true) {
            controller?.let { mc ->
                currentPosMs = mc.currentPosition.coerceAtLeast(0L)
                if (mc.duration > 0) durationMs = mc.duration
            }
            delay(500)
        }
    }

    val songMap = remember(allSongs) { allSongs.associateBy { it.id } }
    val activeSession = remember(sessions, activeSessionId) {
        sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
    }
    val currentSong = remember(currentSongId, songMap) { currentSongId?.let { songMap[it] } }

    fun playQueueInSession(session: PlaylistSession, queueSongs: List<Song>, startIndex: Int, resumeMs: Long = 0L, autoPlay: Boolean = true) {
        val mc = controller ?: return
        if (queueSongs.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, queueSongs.lastIndex)

        val mediaItems = queueSongs.map { s ->
            MediaItem.Builder()
                .setMediaId(s.id.toString())
                .setUri(s.contentUri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(s.title)
                        .setArtist(s.artist)
                        .setAlbumTitle(s.album)
                        .setArtworkUri(s.albumArtUri)
                        .build()
                )
                .build()
        }

        mc.setMediaItems(mediaItems, safeIdx, resumeMs)
        mc.playbackParameters = PlaybackParameters(session.playbackSpeed, session.playbackSpeed)
        mc.shuffleModeEnabled = session.isShuffle
        mc.repeatMode = when (session.repeatMode) {
            1 -> Player.REPEAT_MODE_ALL
            2 -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        mc.prepare()
        if (autoPlay) mc.play()
        currentSongId = queueSongs[safeIdx].id
    }

    fun switchPlaylistSession(target: PlaylistSession) {
        val mc = controller
        val updated = sessions.map { s ->
            if (s.id == activeSessionId && mc != null) {
                s.copy(
                    currentIndex = mc.currentMediaItemIndex.coerceAtLeast(0),
                    positionMs = mc.currentPosition.coerceAtLeast(0L)
                )
            } else s
        }
        sessions = updated
        activeSessionId = target.id
        SessionStore.saveSessions(context, updated, target.id)

        val targetSongs = target.songIds.mapNotNull { songMap[it] }
        if (targetSongs.isNotEmpty()) {
            playQueueInSession(target, targetSongs, target.currentIndex, target.positionMs, autoPlay = isPlaying)
        } else {
            mc?.stop()
            mc?.clearMediaItems()
            currentSongId = null
        }
    }
    if (!hasPermission) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(24.dp)
        ) {
            Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("Storage permission is needed to scan your SD card music.", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { permLauncher.launch(requiredPerm) }) { Text("Grant Permission") }
        }
        return
    }

    Scaffold(
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                ) {
                    Text("Oto Session Player", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        val refreshed = MusicRepository.loadAllSongs(context)
                        allSongs = refreshed
                        sessions = sessions.map { if (it.isLibrary) it.copy(songIds = refreshed.map { s -> s.id }) else it }
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan SD Card")
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search ${allSongs.size} songs, artists, albums...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Rounded.Close, contentDescription = null) }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                )

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(sessions, key = { it.id }) { session ->
                        val isSelected = session.id == activeSessionId
                        FilterChip(
                            selected = isSelected,
                            onClick = { switchPlaylistSession(session) },
                            label = { Text("${session.name} (${session.songIds.size})") },
                            leadingIcon = if (session.songIds.isNotEmpty()) {
                                { Icon(Icons.Rounded.Album, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null
                        )
                    }
                    item {
                        FilledTonalIconButton(onClick = { showNewSessionDialog = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = "New Playlist Session", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        bottomBar = {
            Column {
                if (currentSong != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .clickable { showNowPlayingSheet = true }
                            .padding(10.dp)
                    ) {
                        AsyncImage(
                            model = currentSong.albumArtUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(currentSong.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(currentSong.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { controller?.seekToPrevious() }) { Icon(Icons.Rounded.SkipPrevious, contentDescription = null) }
                        FilledIconButton(onClick = { if (isPlaying) controller?.pause() else controller?.play() }) {
                            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                        }
                        IconButton(onClick = { controller?.seekToNext() }) { Icon(Icons.Rounded.SkipNext, contentDescription = null) }
                    }
                }

                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
                        label = { Text("Songs") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                        label = { Text("Folders") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                        label = { Text(activeSession?.name ?: "Session") }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            val filteredSongs = remember(allSongs, searchQuery) {
                if (searchQuery.isBlank()) allSongs
                else allSongs.filter {
                    it.title.contains(searchQuery, ignoreCase = true) ||
                        it.artist.contains(searchQuery, ignoreCase = true) ||
                        it.album.contains(searchQuery, ignoreCase = true)
                }
            }

            when (selectedTab) {
                0 -> SongsWithFastScroller(
                    songs = filteredSongs,
                    currentSongId = currentSongId,
                    onSongClick = { idx ->
                        val libSession = sessions.firstOrNull { it.isLibrary } ?: activeSession ?: return@SongsWithFastScroller
                        activeSessionId = libSession.id
                        playQueueInSession(libSession, filteredSongs, idx)
                    },
                    onAddToSessionClick = { song -> songToAddToSession = song }
                )
                1 -> FoldersBrowser(
                    allSongs = filteredSongs,
                    currentSongId = currentSongId,
                    onPlayFolderSongs = { folderSongs, idx ->
                        activeSession?.let { playQueueInSession(it, folderSongs, idx) }
                    },
                    onAddToSessionClick = { song -> songToAddToSession = song }
                )
                2 -> {
                    val sessionSongs = remember(activeSession, songMap) {
                        activeSession?.songIds?.mapNotNull { songMap[it] }.orEmpty()
                    }
                    if (sessionSongs.isEmpty()) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text("Tap + next to any song to add it to ${activeSession?.name}")
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(sessionSongs) { idx, song ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (song.id == currentSongId) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                                        .clickable { activeSession?.let { playQueueInSession(it, sessionSongs, idx) } }
                                        .padding(10.dp)
                                ) {
                                    Text("${idx + 1}.", modifier = Modifier.width(28.dp), fontWeight = FontWeight.Bold)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                        Text(song.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(
                                        enabled = idx > 0,
                                        onClick = {
                                            val cur = activeSession ?: return@IconButton
                                            val mutable = cur.songIds.toMutableList()
                                            val moved = mutable.removeAt(idx)
                                            mutable.add(idx - 1, moved)
                                            sessions = sessions.map { if (it.id == cur.id) it.copy(songIds = mutable) else it }
                                            SessionStore.saveSessions(context, sessions, activeSessionId)
                                        }
                                    ) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move Up") }
                                    IconButton(
                                        enabled = idx < sessionSongs.lastIndex,
                                        onClick = {
                                            val cur = activeSession ?: return@IconButton
                                            val mutable = cur.songIds.toMutableList()
                                            val moved = mutable.removeAt(idx)
                                            mutable.add(idx + 1, moved)
                                            sessions = sessions.map { if (it.id == cur.id) it.copy(songIds = mutable) else it }
                                            SessionStore.saveSessions(context, sessions, activeSessionId)
                                        }
                                    ) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move Down") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showNowPlayingSheet && currentSong != null) {
        ModalBottomSheet(onDismissRequest = { showNowPlayingSheet = false }) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text(activeSession?.name ?: "Now Playing", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                AsyncImage(
                    model = currentSong.albumArtUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(260.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                )
                Spacer(Modifier.height(20.dp))
                Text(currentSong.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${currentSong.artist} • ${currentSong.album}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(16.dp))

                Slider(
                    value = currentPosMs.toFloat(),
                    onValueChange = { controller?.seekTo(it.toLong()) },
                    valueRange = 0f..(durationMs.coerceAtLeast(1L).toFloat())
                )

                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) {
                    IconButton(onClick = { controller?.seekToPrevious() }) { Icon(Icons.Rounded.SkipPrevious, contentDescription = null, modifier = Modifier.size(36.dp)) }
                    FilledIconButton(
                        onClick = { if (isPlaying) controller?.pause() else controller?.play() },
                        modifier = Modifier.size(64.dp)
                    ) {
                        Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(36.dp))
                    }
                    IconButton(onClick = { controller?.seekToNext() }) { Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(36.dp)) }
                }

                val speed = activeSession?.playbackSpeed ?: 1.0f
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Speed: ${String.format("%.2fx", speed)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(84.dp))
                    Slider(
                        value = speed,
                        onValueChange = { newSpeed ->
                            controller?.playbackParameters = PlaybackParameters(newSpeed, newSpeed)
                            sessions = sessions.map { if (it.id == activeSessionId) it.copy(playbackSpeed = newSpeed) else it }
                        },
                        onValueChangeFinished = { SessionStore.saveSessions(context, sessions, activeSessionId) },
                        valueRange = 0.5f..2.0f,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        controller?.playbackParameters = PlaybackParameters(1.0f, 1.0f)
                        sessions = sessions.map { if (it.id == activeSessionId) it.copy(playbackSpeed = 1.0f) else it }
                        SessionStore.saveSessions(context, sessions, activeSessionId)
                    }) { Text("Reset") }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (showNewSessionDialog) {
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewSessionDialog = false },
            title = { Text("New Playlist Session") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, placeholder = { Text("e.g., Late Night Drive") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newName.trim().ifEmpty { "Playlist ${sessions.size}" }
                    val created = PlaylistSession(id = "pl-${System.currentTimeMillis()}", name = clean)
                    sessions = sessions + created
                    activeSessionId = created.id
                    SessionStore.saveSessions(context, sessions, activeSessionId)
                    showNewSessionDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewSessionDialog = false }) { Text("Cancel") } }
        )
    }

    songToAddToSession?.let { song ->
        val customPlaylists = sessions.filter { !it.isLibrary }
        AlertDialog(
            onDismissRequest = { songToAddToSession = null },
            title = { Text("Add \"${song.title}\" to...") },
            text = {
                Column {
                    customPlaylists.forEach { target ->
                        TextButton(
                            onClick = {
                                if (!target.songIds.contains(song.id)) {
                                    sessions = sessions.map { if (it.id == target.id) it.copy(songIds = it.songIds + song.id) else it }
                                    SessionStore.saveSessions(context, sessions, activeSessionId)
                                }
                                songToAddToSession = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(target.name, modifier = Modifier.fillMaxWidth()) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { songToAddToSession = null }) { Text("Close") } }
        )
    }
}
