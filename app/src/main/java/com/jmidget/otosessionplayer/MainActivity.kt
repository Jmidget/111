package com.jmidget.otosessionplayer

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import coil.Coil
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Coil.setImageLoader(buildOtoImageLoader(this))
        OtaUpdater.cleanupOldApks(this)
        setContent {
            OtoSessionApp()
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
    LaunchedEffect(Unit) { if (!hasPermission) permLauncher.launch(requiredPerm) }

    var rawAllSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var allowedFolders by remember { mutableStateOf(SessionStore.loadAllowedFolders(context)) }
    var sessions by remember { mutableStateOf<List<PlaylistSession>>(emptyList()) }
    var activeSessionId by remember { mutableStateOf("pl-all") }

    var selectedTab by remember { mutableIntStateOf(0) }
    var sortByDateAdded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isDarkMode by remember { mutableStateOf(false) }
    var dynamicThemeEnabled by remember { mutableStateOf(true) }
    var blurCoverThemeEnabled by remember { mutableStateOf(true) }
    var blurredCoverBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var playlistToDelete by remember { mutableStateOf<PlaylistSession?>(null) }
    var playlistToRename by remember { mutableStateOf<PlaylistSession?>(null) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    var seedColor by remember { mutableStateOf(Color(0xFF7D5260)) }

    var selectedSongIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var songsPendingPlaylistAdd by remember { mutableStateOf<List<Song>>(emptyList()) }
    var showNewSessionDialog by remember { mutableStateOf(false) }
    var showNowPlayingSheet by remember { mutableStateOf(false) }
    var showLiveQueueSheet by remember { mutableStateOf(false) }
    var sleepTimerMinutesLeft by remember { mutableIntStateOf(0) }
    var showSleepDialog by remember { mutableStateOf(false) }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var viewingPlaylistId by remember { mutableStateOf<String?>(null) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var currentLyricsText by remember { mutableStateOf<String?>(null) }

    var songsPendingDelete by remember { mutableStateOf<List<Song>>(emptyList()) }
    val deleteRequestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val deletedIds = songsPendingDelete.map { it.id }.toSet()
            rawAllSongs = rawAllSongs.filterNot { deletedIds.contains(it.id) }
            sessions = sessions.map { s ->
                s.copy(songIds = s.songIds.filterNot { deletedIds.contains(it) })
            }
            SessionStore.saveSessions(context, sessions, activeSessionId)
            selectedSongIds = emptySet()
        }
        songsPendingDelete = emptyList()
    }

    fun requestDeleteSongs(targets: List<Song>) {
        if (targets.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            songsPendingDelete = targets
            val pi = android.provider.MediaStore.createDeleteRequest(
                context.contentResolver,
                targets.map { it.contentUri }
            )
            deleteRequestLauncher.launch(
                androidx.activity.result.IntentSenderRequest.Builder(pi.intentSender).build()
            )
        } else {
            val deletedIds = mutableSetOf<Long>()
            targets.forEach { song ->
                try {
                    if (context.contentResolver.delete(song.contentUri, null, null) > 0) {
                        deletedIds.add(song.id)
                    }
                } catch (_: Exception) {}
            }
            rawAllSongs = rawAllSongs.filterNot { deletedIds.contains(it.id) }
            sessions = sessions.map { s -> s.copy(songIds = s.songIds.filterNot { deletedIds.contains(it) }) }
            SessionStore.saveSessions(context, sessions, activeSessionId)
            selectedSongIds = emptySet()
        }
    }
    
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var currentSongId by remember { mutableStateOf<Long?>(null) }
    var liveQueueIds by remember { mutableStateOf<List<Long>>(emptyList()) }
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

    val visibleLibrarySongs = remember(rawAllSongs, allowedFolders) {
        if (allowedFolders.isEmpty()) rawAllSongs
        else rawAllSongs.filter { allowedFolders.contains(it.folderPath) }
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            val loaded = MusicRepository.loadAllSongs(context)
            rawAllSongs = loaded
            val filteredIds = if (allowedFolders.isEmpty()) loaded.map { it.id } else loaded.filter { allowedFolders.contains(it.folderPath) }.map { it.id }
            val (savedSessions, savedActive) = SessionStore.loadSessions(context, filteredIds)
            sessions = savedSessions
            activeSessionId = savedActive
        }
    }

    val songMap = remember(rawAllSongs) { rawAllSongs.associateBy { it.id } }
    val activeSession = remember(sessions, activeSessionId) {
        sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
    }
    val currentSong = remember(currentSongId, songMap) { currentSongId?.let { songMap[it] } }

    LaunchedEffect(currentSong?.albumArtUri, dynamicThemeEnabled) {
        seedColor = if (dynamicThemeEnabled && currentSong != null) {
            extractSeedColorFromUri(context, currentSong.albumArtUri, Color(0xFF7D5260))
        } else {
            Color(0xFF7D5260)
        }
    }

    LaunchedEffect(controller, isPlaying) {
        var elapsedSleepMs = 0L
        while (true) {
            controller?.let { mc ->
                currentPosMs = mc.currentPosition.coerceAtLeast(0L)
                if (mc.duration > 0) durationMs = mc.duration
            }
            val stepMs = if (showNowPlayingSheet) 400L else 1000L
            delay(stepMs)
            if (sleepTimerMinutesLeft > 0 && isPlaying) {
                elapsedSleepMs += stepMs
                if (elapsedSleepMs >= 60_000L) {
                    elapsedSleepMs -= 60_000L
                    sleepTimerMinutesLeft--
                    if (sleepTimerMinutesLeft == 0) controller?.pause()
                }
            }
        }
    }

    val animatedSeed by animateColorAsState(targetValue = seedColor, label = "seed")
    val colorScheme = remember(animatedSeed, isDarkMode) { buildDynamicOtoScheme(animatedSeed, isDarkMode) }

    LaunchedEffect(currentSong?.id, blurCoverThemeEnabled) {
        blurredCoverBitmap = if (blurCoverThemeEnabled && currentSong != null) {
            loadSongBitmap(context, currentSong)
        } else null
    }

    val activity = context as? ComponentActivity
    LaunchedEffect(colorScheme, isDarkMode) {
        activity?.enableEdgeToEdge(
            statusBarStyle = if (isDarkMode) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            },
            navigationBarStyle = if (isDarkMode) {
                SystemBarStyle.dark(colorScheme.surfaceContainer.toArgb())
            } else {
                SystemBarStyle.light(colorScheme.surfaceContainer.toArgb(), colorScheme.surfaceContainer.toArgb())
            }
        )
    }
    
    fun playQueueInSession(session: PlaylistSession, queueSongs: List<Song>, startIndex: Int, resumeMs: Long = 0L, autoPlay: Boolean = true) {
        val mc = controller ?: return
        if (queueSongs.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, queueSongs.lastIndex)
        liveQueueIds = queueSongs.map { it.id }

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
        mc.shuffleModeEnabled = false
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
                    positionMs = mc.currentPosition.coerceAtLeast(0L),
                    queueOrderIds = if (liveQueueIds.isNotEmpty()) liveQueueIds else s.queueOrderIds
                )
            } else s
        }
        sessions = updated
        activeSessionId = target.id
        SessionStore.saveSessions(context, updated, target.id)

        // Use saved shuffled queue order if available, otherwise fall back to normal songIds
        val activeOrderIds = if (target.isShuffle && target.queueOrderIds.isNotEmpty()) {
            val validSet = target.songIds.toSet()
            val preserved = target.queueOrderIds.filter { validSet.contains(it) }
            val missing = target.songIds.filterNot { preserved.toSet().contains(it) }
            preserved + missing
        } else {
            target.songIds
        }

        val targetSongs = activeOrderIds.mapNotNull { songMap[it] }
        if (targetSongs.isNotEmpty()) {
            playQueueInSession(target, targetSongs, target.currentIndex, target.positionMs, autoPlay = isPlaying)
        } else {
            mc?.stop()
            mc?.clearMediaItems()
            liveQueueIds = emptyList()
            currentSongId = null
        }
    }

    fun buildMediaItemForSong(s: Song): MediaItem =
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

    fun toggleShuffle() {
        val cur = activeSession ?: return
        val mc = controller ?: return
        val nextShuffle = !cur.isShuffle

        if (liveQueueIds.size > 1 && mc.mediaItemCount > 1) {
            val curIdx = mc.currentMediaItemIndex.coerceIn(0, liveQueueIds.lastIndex)
            val activeId = liveQueueIds[curIdx]
            val others = liveQueueIds.filterIndexed { index, _ -> index != curIdx }
            val reorderedUpcoming = if (nextShuffle) {
                others.shuffled()
            } else {
                val baseOrder = cur.songIds.filter { it != activeId && liveQueueIds.contains(it) }
                baseOrder.ifEmpty { others }
            }

            if (curIdx + 1 < mc.mediaItemCount) {
                mc.removeMediaItems(curIdx + 1, mc.mediaItemCount)
            }
            if (curIdx > 0) {
                mc.removeMediaItems(0, curIdx)
            }
            val upcomingItems = reorderedUpcoming.mapNotNull { songMap[it] }.map { buildMediaItemForSong(it) }
            mc.addMediaItems(upcomingItems)
            val newOrder = listOf(activeId) + reorderedUpcoming
            liveQueueIds = newOrder
            sessions = sessions.map {
                if (it.id == cur.id) it.copy(
                    isShuffle = nextShuffle,
                    currentIndex = 0,
                    queueOrderIds = if (nextShuffle) newOrder else emptyList()
                ) else it
            }
        } else {
            sessions = sessions.map { if (it.id == cur.id) it.copy(isShuffle = nextShuffle) else it }
        }
        SessionStore.saveSessions(context, sessions, activeSessionId)
    }

    fun addSongsToLiveQueue(songsToAdd: List<Song>) {
        if (songsToAdd.isEmpty()) return
        val mc = controller
        val addedIds = songsToAdd.map { it.id }
        if (liveQueueIds.isEmpty() || mc == null) {
            activeSession?.let { playQueueInSession(it, songsToAdd, 0) }
            return
        }
        val curIdx = mc.currentMediaItemIndex.coerceIn(0, liveQueueIds.lastIndex)
        val insertIdx = curIdx + 1
        val mutable = liveQueueIds.toMutableList()
        mutable.addAll(insertIdx, addedIds)
        liveQueueIds = mutable
        mc.addMediaItems(insertIdx, songsToAdd.map { buildMediaItemForSong(it) })
        sessions = sessions.map {
            if (it.id == activeSessionId) it.copy(queueOrderIds = liveQueueIds) else it
        }
        SessionStore.saveSessions(context, sessions, activeSessionId)
    }

    fun cycleRepeat() {
        val cur = activeSession ?: return
        val nextRepeat = (cur.repeatMode + 1) % 3
        controller?.repeatMode = when (nextRepeat) {
            1 -> Player.REPEAT_MODE_ALL
            2 -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        sessions = sessions.map { if (it.id == cur.id) it.copy(repeatMode = nextRepeat) else it }
        SessionStore.saveSessions(context, sessions, activeSessionId)
    }

    fun toggleSongSelection(songId: Long) {
        selectedSongIds = if (selectedSongIds.contains(songId)) selectedSongIds - songId else selectedSongIds + songId
    }

    MaterialTheme(colorScheme = colorScheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (!hasPermission) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize().padding(24.dp)
                ) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(16.dp))
                    Text("Allow storage access to load your SD card music.", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { permLauncher.launch(requiredPerm) }) { Text("Grant Permission") }
                }
                return@Surface
            }

            // --- WRAP Scaffold IN ModalNavigationDrawer SO SETTINGS SLIDES IN FROM THE LEFT ---
            val allDetectedFolders = remember(rawAllSongs) {
                rawAllSongs.groupBy { it.folderPath }
                    .map { (path, list) -> Triple(path, list.firstOrNull()?.folderName ?: "Folder", list.size) }
                    .sortedBy { it.second.lowercase() }
            }
            var updateStatus by remember {
                val ver = try {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                } catch (_: Exception) { "1.0" }
                mutableStateOf("Installed: v$ver")
            }

            var otaProgress by remember { mutableStateOf(OtaProgressState()) }
            
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.width(320.dp)
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { drawerScope.launch { drawerState.close() } }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Close Settings")
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(14.dp)) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("App Updates (OTA)", fontWeight = FontWeight.Bold)
                                            Text(updateStatus, style = MaterialTheme.typography.bodySmall)
                                        }
                                        FilledTonalButton(onClick = {
                                            drawerScope.launch {
                                                drawerState.close()
                                                OtaUpdater.checkAndInstallUpdate(
                                                    context = context,
                                                    onProgress = { state -> otaProgress = state },
                                                    onStatusText = { msg -> updateStatus = msg }
                                                )
                                            }
                                        }) {
                                            Text("Check")
                                        }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text("Appearance & Theme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                    Text("Dynamic Cover Art Colors", modifier = Modifier.weight(1f))
                                    Switch(checked = dynamicThemeEnabled, onCheckedChange = { dynamicThemeEnabled = it })
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                    Text("Blurred Cover Backdrop", modifier = Modifier.weight(1f))
                                    Switch(checked = blurCoverThemeEnabled, onCheckedChange = { blurCoverThemeEnabled = it })
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                    Text("Dark Mode", modifier = Modifier.weight(1f))
                                    Switch(checked = isDarkMode, onCheckedChange = { isDarkMode = it })
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Music Library Folders", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(if (allowedFolders.isEmpty()) "All folders (${rawAllSongs.size} tracks)" else "${allowedFolders.size} selected folder(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (allowedFolders.isNotEmpty()) {
                                        TextButton(onClick = {
                                            allowedFolders = emptySet()
                                            SessionStore.saveAllowedFolders(context, emptySet())
                                            sessions = sessions.map { if (it.isLibrary) it.copy(songIds = rawAllSongs.map { s -> s.id }) else it }
                                        }) { Text("All") }
                                    }
                                }
                            }
                            items(allDetectedFolders) { (path, name, count) ->
                                val isChecked = allowedFolders.isEmpty() || allowedFolders.contains(path)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .clickable {
                                            val currentSet = if (allowedFolders.isEmpty()) allDetectedFolders.map { it.first }.toSet() else allowedFolders
                                            val nextSet = if (currentSet.contains(path)) currentSet - path else currentSet + path
                                            allowedFolders = nextSet
                                            SessionStore.saveAllowedFolders(context, nextSet)
                                            val filteredIds = if (nextSet.isEmpty()) rawAllSongs.map { it.id } else rawAllSongs.filter { nextSet.contains(it.folderPath) }.map { it.id }
                                            sessions = sessions.map { if (it.isLibrary) it.copy(songIds = filteredIds) else it }
                                        }
                                        .padding(12.dp)
                                ) {
                                    Checkbox(checked = isChecked, onCheckedChange = null)
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(name, fontWeight = FontWeight.SemiBold)
                                        Text("$count songs • $path", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            ) {

            Scaffold(
                topBar = {
                    Column(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp)) {
                        if (selectedSongIds.isNotEmpty()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(52.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp)
                                ) {
                                    IconButton(onClick = { selectedSongIds = emptySet() }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Cancel Selection")
                                    }
                                    Text(
                                        text = "${selectedSongIds.size}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(end = 4.dp)
                                    )
                                    Spacer(Modifier.weight(1f))
                                    TextButton(
                                        onClick = { selectedSongIds = visibleLibrarySongs.map { it.id }.toSet() },
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) { Text("All", maxLines = 1) }
                                    TextButton(
                                        onClick = {
                                            val chosen = selectedSongIds.mapNotNull { songMap[it] }
                                            addSongsToLiveQueue(chosen)
                                            selectedSongIds = emptySet()
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) { Text("+Queue", maxLines = 1) }
                                    IconButton(onClick = {
                                        songsPendingPlaylistAdd = selectedSongIds.mapNotNull { songMap[it] }
                                    }) {
                                        Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Add to Playlist")
                                    }
                                    IconButton(onClick = {
                                        val chosen = selectedSongIds.mapNotNull { songMap[it] }
                                        val openedPl = sessions.firstOrNull { it.id == viewingPlaylistId && !it.isLibrary }
                                        if (selectedTab == 2 && openedPl != null) {
                                            val removeSet = selectedSongIds
                                            sessions = sessions.map {
                                                if (it.id == openedPl.id) it.copy(songIds = it.songIds.filterNot { id -> removeSet.contains(id) })
                                                else it
                                            }
                                            SessionStore.saveSessions(context, sessions, activeSessionId)
                                            selectedSongIds = emptySet()
                                        } else {
                                            requestDeleteSongs(chosen)
                                        }
                                    }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete Selected", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(52.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp)
                                ) {
                                    IconButton(onClick = { drawerScope.launch { drawerState.open() } }) {
                                        Icon(Icons.Rounded.Menu, contentDescription = "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (searchQuery.isEmpty()) {
                                            Text("Search your music", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                                        }
                                        androidx.compose.foundation.text.BasicTextField(
                                            value = searchQuery,
                                            onValueChange = { searchQuery = it },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Rounded.Close, contentDescription = null) }
                                    }
                                    IconButton(onClick = { isDarkMode = !isDarkMode }) {
                                        Icon(if (isDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, contentDescription = "Toggle Dark Mode")
                                    }
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    Column(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
                        if (currentSong != null) {
                            val progress = if (durationMs > 0) (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showNowPlayingSheet = true }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                AsyncImage(
                                    model = currentSong.albumArtUri,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(currentSong.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(currentSong.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { if (isPlaying) controller?.pause() else controller?.play() }) {
                                    Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(30.dp))
                                }
                            }
                        }

                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                            modifier = Modifier.navigationBarsPadding().height(64.dp)
                        ) {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
                                label = { Text("Songs", maxLines = 1) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                label = { Text("Folders", maxLines = 1) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2; viewingPlaylistId = null },
                                icon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                                label = { Text("Playlists", maxLines = 1) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = { Icon(Icons.Rounded.Album, contentDescription = null) },
                                label = { Text("Albums", maxLines = 1) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 4,
                                onClick = { selectedTab = 4 },
                                icon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                label = { Text("Artists", maxLines = 1) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    val displayedSongs = remember(visibleLibrarySongs, searchQuery, sortByDateAdded) {
                        val searched = if (searchQuery.isBlank()) visibleLibrarySongs
                        else visibleLibrarySongs.filter {
                            it.title.contains(searchQuery, ignoreCase = true) ||
                                it.artist.contains(searchQuery, ignoreCase = true) ||
                                it.album.contains(searchQuery, ignoreCase = true)
                        }
                        if (sortByDateAdded) searched.sortedByDescending { it.dateAdded } else searched
                    }

                                        when (selectedTab) {
                        0 -> Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                FilterChip(
                                    selected = false,
                                    onClick = { sortByDateAdded = !sortByDateAdded },
                                    label = { Text(if (sortByDateAdded) "DATE ADDED ↓" else "TITLE ↑", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) },
                                    shape = CircleShape
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Long-press to select", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.weight(1f))
                                FilledTonalIconButton(
                                    onClick = {
                                        if (displayedSongs.isNotEmpty()) {
                                            val lib = sessions.firstOrNull { it.isLibrary } ?: activeSession ?: return@FilledTonalIconButton
                                            val shuffledList = displayedSongs.shuffled()
                                            playQueueInSession(lib, shuffledList, 0)
                                        }
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle All", modifier = Modifier.size(20.dp))
                                }
                            }
                            SongsWithFastScroller(
                                songs = displayedSongs,
                                currentSongId = currentSongId,
                                selectedSongIds = selectedSongIds,
                                onSongClick = { idx ->
                                 val clickedSong = displayedSongs[idx]
                                 if (selectedSongIds.isNotEmpty()) {
                                     toggleSongSelection(clickedSong.id)
                                 } else {
                                     val lib = sessions.firstOrNull { it.isLibrary } ?: activeSession ?: return@SongsWithFastScroller
                                     activeSessionId = lib.id
                                     playQueueInSession(lib, displayedSongs, idx)
                                 }
                             },
                             onSongLongClick = { song -> toggleSongSelection(song.id) },
                                onSwipeAddToQueue = { song -> addSongsToLiveQueue(listOf(song)) }
                            )
                        }

                        1 -> FoldersBrowser(
                            allSongs = displayedSongs,
                            currentSongId = currentSongId,
                            selectedSongIds = selectedSongIds,
                            onPlayFolderSongs = { folderSongs, idx ->
                                if (selectedSongIds.isNotEmpty()) {
                                    toggleSongSelection(folderSongs[idx].id)
                                } else {
                                    activeSession?.let { playQueueInSession(it, folderSongs, idx) }
                                }
                            },
                            onSongLongClick = { song -> toggleSongSelection(song.id) }
                        )
                        2 -> {
                            val openedPlaylist = sessions.firstOrNull { it.id == viewingPlaylistId }
                            if (openedPlaylist == null) {
                                PlaylistsCollageGrid(
                                    sessions = sessions,
                                    songMap = songMap,
                                    activeSessionId = activeSessionId,
                                    onSelectSession = { session -> viewingPlaylistId = session.id },
                                    onPlaySession = { session ->
                                        switchPlaylistSession(session)
                                        controller?.play()
                                    },
                                    onCreateNewPlaylist = { showNewSessionDialog = true }
                                )
                            } else {
                                val playlistSongs = remember(openedPlaylist.songIds, songMap) {
                                    openedPlaylist.songIds.mapNotNull { songMap[it] }
                                }
                                SongsWithFastScroller(
                                    songs = playlistSongs,
                                    currentSongId = currentSongId,
                                    selectedSongIds = selectedSongIds,
                                    headerContent = { listState ->
                                        CollapsingDiagonalPlaylistHeader(
                                            playlistName = openedPlaylist.name,
                                            songs = playlistSongs,
                                            hasSavedSession = openedPlaylist.positionMs > 0L,
                                            listState = listState,
                                            onBack = { viewingPlaylistId = null },
                                            onPlayOrResume = {
                                                if (playlistSongs.isNotEmpty()) {
                                                    switchPlaylistSession(openedPlaylist)
                                                    controller?.play()
                                                }
                                            },
                                            onShufflePlaylist = {
                                             if (playlistSongs.isNotEmpty()) {
                                                 val shuffledOrder = playlistSongs.shuffled()
                                                 val shuffledIds = shuffledOrder.map { it.id }
                                                 val updatedSession = openedPlaylist.copy(
                                                     isShuffle = true,
                                                     currentIndex = 0,
                                                     positionMs = 0L,
                                                     queueOrderIds = shuffledIds
                                                 )
                                                 sessions = sessions.map { if (it.id == openedPlaylist.id) updatedSession else it }
                                                 activeSessionId = updatedSession.id
                                                 SessionStore.saveSessions(context, sessions, activeSessionId)
                                                 playQueueInSession(updatedSession, shuffledOrder, 0, 0L, autoPlay = true)
                                             }
                                         },
                                         onRenamePlaylist = if (!openedPlaylist.isLibrary) {
                                             { playlistToRename = openedPlaylist }
                                         } else null,
                                         onDeletePlaylist = if (!openedPlaylist.isLibrary) {
                                             { playlistToDelete = openedPlaylist }
                                         } else null
                                     )
                                 },
                                 onSwipeAddToQueue = { song -> addSongsToLiveQueue(listOf(song)) },
                                 onSwipeRemoveFromPlaylist = if (!openedPlaylist.isLibrary) {
                                        { song ->
                                            sessions = sessions.map {
                                                if (it.id == openedPlaylist.id) {
                                                    it.copy(
                                                        songIds = it.songIds.filterNot { id -> id == song.id },
                                                        queueOrderIds = it.queueOrderIds.filterNot { id -> id == song.id }
                                                    )
                                                } else it
                                            }
                                            SessionStore.saveSessions(context, sessions, activeSessionId)
                                        }
                                    } else null,
                                    onSongClick = { idx ->
                                        if (selectedSongIds.isNotEmpty()) {
                                            toggleSongSelection(playlistSongs[idx].id)
                                        } else {
                                            val mc = controller
                                            val snapshotted = sessions.map { s ->
                                                if (s.id == activeSessionId && mc != null) {
                                                    s.copy(
                                                        currentIndex = mc.currentMediaItemIndex.coerceAtLeast(0),
                                                        positionMs = mc.currentPosition.coerceAtLeast(0L)
                                                    )
                                                } else s
                                            }
                                            sessions = snapshotted
                                            activeSessionId = openedPlaylist.id
                                            SessionStore.saveSessions(context, snapshotted, openedPlaylist.id)
                                            playQueueInSession(openedPlaylist, playlistSongs, idx)
                                        }
                                    },
                                    onSongLongClick = { song -> toggleSongSelection(song.id) }
                                )
                            }
                        }
                                        
                        3 -> AlbumsBrowser(
                            allSongs = displayedSongs,
                            currentSongId = currentSongId,
                            selectedSongIds = selectedSongIds,
                            onPlayAlbumSongs = { albumSongs, idx ->
                                if (selectedSongIds.isNotEmpty()) {
                                    toggleSongSelection(albumSongs[idx].id)
                                } else {
                                    activeSession?.let { playQueueInSession(it, albumSongs, idx) }
                                }
                            },
                            onSongLongClick = { song -> toggleSongSelection(song.id) }
                        )

                        4 -> ArtistsBrowser(
                            allSongs = displayedSongs,
                            currentSongId = currentSongId,
                            selectedSongIds = selectedSongIds,
                            onPlayArtistSongs = { artistSongs, idx ->
                                if (selectedSongIds.isNotEmpty()) {
                                    toggleSongSelection(artistSongs[idx].id)
                                } else {
                                    activeSession?.let { playQueueInSession(it, artistSongs, idx) }
                                }
                            },
                            onSongLongClick = { song -> toggleSongSelection(song.id) }
                        )
                    }
                }
            }
            }
                    
            if (showNowPlayingSheet && currentSong != null) {
                val fullSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showNowPlayingSheet = false },
                    sheetState = fullSheetState,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (blurCoverThemeEnabled && blurredCoverBitmap != null) {
                            androidx.compose.foundation.Image(
                                bitmap = blurredCoverBitmap!!.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                alpha = if (isDarkMode) 0.35f else 0.28f,
                                modifier = Modifier.fillMaxSize().blur(55.dp)
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                                        )
                                    )
                                )
                                .padding(horizontal = 24.dp, vertical = 2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                IconButton(onClick = { showNowPlayingSheet = false }) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Minimize", modifier = Modifier.size(30.dp))
                                }
                                Text(
                                    text = activeSession?.name ?: "Now Playing",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f).padding(end = 48.dp)
                                )
                            }

                            Spacer(Modifier.height(6.dp))
                            AsyncImage(
                                model = TrackArtRequest(currentSong.contentUri, currentSong.albumArtUri),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(235.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                            )
                            var dragDeltaX by remember { mutableFloatStateOf(0f) }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pointerInput(currentSong.id) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { dragDeltaX = 0f },
                                            onHorizontalDrag = { change, dragAmount ->
                                                change.consume()
                                                dragDeltaX += dragAmount
                                            },
                                            onDragEnd = {
                                                if (dragDeltaX < -90f) {
                                                    controller?.seekToNext()
                                                } else if (dragDeltaX > 90f) {
                                                    controller?.seekToPrevious()
                                                }
                                                dragDeltaX = 0f
                                            }
                                        )
                                    }
                            ) {
                                Spacer(Modifier.height(6.dp))
                                AsyncImage(
                                    model = TrackArtRequest(currentSong.contentUri, currentSong.albumArtUri),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(235.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                                )
                                Spacer(Modifier.height(14.dp))
                                Text(currentSong.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                Text(currentSong.artist, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(10.dp))

                            val curRepeat = activeSession?.repeatMode ?: 0
                            val curShuffle = activeSession?.isShuffle ?: false
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                IconButton(onClick = { cycleRepeat() }) {
                                    Icon(
                                        imageVector = if (curRepeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                        contentDescription = "Repeat",
                                        tint = if (curRepeat > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { controller?.seekToPrevious() }) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = null, modifier = Modifier.size(34.dp))
                                }
                                FilledIconButton(
                                    onClick = { if (isPlaying) controller?.pause() else controller?.play() },
                                    shape = CircleShape,
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(34.dp))
                                }
                                IconButton(onClick = { controller?.seekToNext() }) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(34.dp))
                                }
                                IconButton(onClick = { toggleShuffle() }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shuffle,
                                        contentDescription = "Shuffle",
                                        tint = if (curShuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        Slider(
                            value = currentPosMs.toFloat(),
                            onValueChange = { controller?.seekTo(it.toLong()) },
                            valueRange = 0f..(durationMs.coerceAtLeast(1L).toFloat())
                        )
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(formatDurationMs(currentPosMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            Text("-${formatDurationMs((durationMs - currentPosMs).coerceAtLeast(0L))}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        Spacer(Modifier.height(4.dp))
                        Text(currentSong.formatInfo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))

                        val speed = activeSession?.playbackSpeed ?: 1.0f
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(String.format("%.2fx", speed), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.width(48.dp))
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
                                }) { Text("1.0x") }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        ) {
                            IconButton(onClick = { showSleepDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Bedtime,
                                    contentDescription = "Sleep Timer",
                                    tint = if (sleepTimerMinutesLeft > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { showLiveQueueSheet = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.QueueMusic,
                                    contentDescription = "Live Queue",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                currentLyricsText = MusicRepository.extractEmbeddedLyrics(context, currentSong.contentUri)
                                showLyricsSheet = true
                            }) {
                                Icon(
                                    imageVector = Icons.Rounded.Lyrics,
                                    contentDescription = "Lyrics",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { songsPendingPlaylistAdd = listOf(currentSong) }) {
                                Icon(
                                    imageVector = Icons.Rounded.PlaylistAdd,
                                    contentDescription = "Add to Playlist",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                     }
                  }
               }
            }
            if (showLiveQueueSheet) {
                val queueSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                val activeQueueSongs = remember(liveQueueIds, songMap) { liveQueueIds.mapNotNull { songMap[it] } }
                val queueListState = androidx.compose.foundation.lazy.rememberLazyListState()
                val queueScope = rememberCoroutineScope()
                val currentPlayingIdx = remember(activeQueueSongs, currentSongId) {
                    activeQueueSongs.indexOfFirst { it.id == currentSongId }
                }

                // Detect when currently playing song scrolls out of view
                val showJumpPill by remember {
                    derivedStateOf {
                        if (currentPlayingIdx < 0 || activeQueueSongs.isEmpty()) false
                        else {
                            val visibleIndices = queueListState.layoutInfo.visibleItemsInfo.map { it.index }
                            visibleIndices.isNotEmpty() && !visibleIndices.contains(currentPlayingIdx)
                        }
                    }
                }

                ModalBottomSheet(
                    onDismissRequest = { showLiveQueueSheet = false },
                    sheetState = queueSheetState
                ) {
                    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                                Text("Playing Queue (${activeQueueSongs.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                IconButton(onClick = { showLiveQueueSheet = false }) { Icon(Icons.Rounded.Close, contentDescription = "Close Queue") }
                            }
                            LazyColumn(
                                state = queueListState,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 84.dp)
                            ) {
                                itemsIndexed(activeQueueSongs) { idx, song ->
                                    val isCurrent = song.id == currentSongId
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
                                            .clickable { controller?.seekTo(idx, 0L) }
                                            .padding(10.dp)
                                    ) {
                                        if (isCurrent) {
                                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
                                        } else {
                                            Text("${idx + 1}", modifier = Modifier.width(28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(song.title, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${song.artist} • ${formatDurationMs(song.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(enabled = idx > 0, onClick = {
                                            controller?.moveMediaItem(idx, idx - 1)
                                            val mutable = liveQueueIds.toMutableList()
                                            val moved = mutable.removeAt(idx)
                                            mutable.add(idx - 1, moved)
                                            liveQueueIds = mutable
                                        }) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move Up") }
                                        IconButton(enabled = idx < activeQueueSongs.lastIndex, onClick = {
                                            controller?.moveMediaItem(idx, idx + 1)
                                            val mutable = liveQueueIds.toMutableList()
                                            val moved = mutable.removeAt(idx)
                                            mutable.add(idx + 1, moved)
                                            liveQueueIds = mutable
                                        }) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move Down") }
                                    }
                                }
                            }
                        }

                        // Floating Pop-Up Pill to Jump Back to Currently Playing Song
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showJumpPill,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
                        ) {
                            ExtendedFloatingActionButton(
                                onClick = {
                                    if (currentPlayingIdx >= 0) {
                                        queueScope.launch {
                                            queueListState.animateScrollToItem(currentPlayingIdx)
                                        }
                                    }
                                },
                                shape = CircleShape,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                icon = {
                                    val isAbove = queueListState.firstVisibleItemIndex > currentPlayingIdx
                                    Icon(
                                        imageVector = if (isAbove) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                        contentDescription = null
                                    )
                                },
                                text = { Text("Jump to Current Song", fontWeight = FontWeight.Bold) }
                            )
                        }
                    }
                }
            }
            if (showSleepDialog) {
                AlertDialog(
                    onDismissRequest = { showSleepDialog = false },
                    title = { Text(if (sleepTimerMinutesLeft > 0) "Sleep Timer ($sleepTimerMinutesLeft min left)" else "Sleep Timer") },
                    text = {
                        Column {
                            listOf(15, 30, 45, 60).forEach { mins ->
                                TextButton(onClick = { sleepTimerMinutesLeft = mins; showSleepDialog = false }, modifier = Modifier.fillMaxWidth()) {
                                    Text("$mins minutes", modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    },
                    confirmButton = {
                        if (sleepTimerMinutesLeft > 0) {
                            TextButton(onClick = { sleepTimerMinutesLeft = 0; showSleepDialog = false }) { Text("Turn Off") }
                        }
                    },
                    dismissButton = { TextButton(onClick = { showSleepDialog = false }) { Text("Close") } }
                )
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

            if (songsPendingPlaylistAdd.isNotEmpty()) {
                val customPlaylists = sessions.filter { !it.isLibrary }
                AlertDialog(
                    onDismissRequest = { songsPendingPlaylistAdd = emptyList() },
                    title = {
                        Text(
                            if (songsPendingPlaylistAdd.size == 1) "Add \"${songsPendingPlaylistAdd.first().title}\" to..."
                            else "Add ${songsPendingPlaylistAdd.size} songs to..."
                        )
                    },
                    text = {
                        Column {
                            TextButton(
                                onClick = {
                                    addSongsToLiveQueue(songsPendingPlaylistAdd)
                                    songsPendingPlaylistAdd = emptyList()
                                    selectedSongIds = emptySet()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.QueuePlayNext, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Add to Live Queue", fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            
                            customPlaylists.forEach { target ->
                                TextButton(
                                    onClick = {
                                        val incomingIds = songsPendingPlaylistAdd.map { it.id }
                                        val mergedIds = (target.songIds + incomingIds).distinct()
                                        sessions = sessions.map { if (it.id == target.id) it.copy(songIds = mergedIds) else it }
                                        SessionStore.saveSessions(context, sessions, activeSessionId)
                                        songsPendingPlaylistAdd = emptyList()
                                        selectedSongIds = emptySet()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("${target.name} (${target.songIds.size})", modifier = Modifier.fillMaxWidth()) }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { songsPendingPlaylistAdd = emptyList() }) { Text("Close") } }
                )
            }

            playlistToDelete?.let { targetPl ->
                AlertDialog(
                    onDismissRequest = { playlistToDelete = null },
                    title = { Text("Delete Playlist?") },
                    text = { Text("Remove \"${targetPl.name}\"? Your audio files on the device will not be deleted.") },
                    confirmButton = {
                        TextButton(onClick = {
                            sessions = sessions.filterNot { it.id == targetPl.id }
                            if (activeSessionId == targetPl.id) {
                                activeSessionId = sessions.firstOrNull()?.id ?: "pl-all"
                            }
                            SessionStore.saveSessions(context, sessions, activeSessionId)
                            viewingPlaylistId = null
                            playlistToDelete = null
                        }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    },
                    dismissButton = {
                        TextButton(onClick = { playlistToDelete = null }) { Text("Cancel") }
                    }
                )
            }

            playlistToRename?.let { targetPl ->
                var editedName by remember(targetPl.id) { mutableStateOf(targetPl.name) }
                AlertDialog(
                    onDismissRequest = { playlistToRename = null },
                    title = { Text("Rename Playlist") },
                    text = {
                        OutlinedTextField(
                            value = editedName,
                            onValueChange = { editedName = it },
                            singleLine = true,
                            placeholder = { Text("Playlist name") }
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val clean = editedName.trim()
                            if (clean.isNotEmpty()) {
                                sessions = sessions.map { if (it.id == targetPl.id) it.copy(name = clean) else it }
                                SessionStore.saveSessions(context, sessions, activeSessionId)
                            }
                            playlistToRename = null
                        }) { Text("Save") }
                    },
                    dismissButton = {
                        TextButton(onClick = { playlistToRename = null }) { Text("Cancel") }
                    }
                )
            }

            if (otaProgress.isVisible) {
                AlertDialog(
                    onDismissRequest = {
                        if (otaProgress.isDoneOrError) otaProgress = OtaProgressState(isVisible = false)
                    },
                    title = { Text(otaProgress.title, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(otaProgress.message, style = MaterialTheme.typography.bodyMedium)
                            val prog = otaProgress.progress
                            if (prog != null) {
                                LinearProgressIndicator(
                                    progress = { prog },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                                )
                            }
                        }
                    },
                    confirmButton = {
                        if (otaProgress.isDoneOrError) {
                            TextButton(onClick = { otaProgress = OtaProgressState(isVisible = false) }) {
                                Text("Close")
                            }
                        }
                    }
                )
            }
            
            if (showLyricsSheet && currentSong != null) {
                val lyricsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showLyricsSheet = false },
                    sheetState = lyricsSheetState
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Lyrics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(currentSong.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { showLyricsSheet = false }) { Icon(Icons.Rounded.Close, contentDescription = "Close Lyrics") }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                        LazyColumn(contentPadding = PaddingValues(bottom = 36.dp)) {
                            item {
                                Text(
                                    text = currentLyricsText ?: "No embedded lyrics found in this audio file.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (currentLyricsText != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
