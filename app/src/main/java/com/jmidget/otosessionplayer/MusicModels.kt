package com.jmidget.otosessionplayer

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val dateAdded: Long,
    val formatInfo: String,
    val contentUri: Uri,
    val albumArtUri: Uri,
    val folderPath: String,
    val folderName: String
)

data class PlaylistSession(
    val id: String,
    val name: String,
    val isLibrary: Boolean = false,
    val songIds: List<Long> = emptyList(),
    val currentIndex: Int = 0,
    val positionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isShuffle: Boolean = false,
    val repeatMode: Int = 0
)

object MusicRepository {
    fun loadAllSongs(context: Context): List<Song> {
        val songs = mutableListOf<Song>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATA
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DATA} LIKE '%.wma'"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        context.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

            val artBaseUri = Uri.parse("content://media/external/audio/albumart")

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val rawTitle = cursor.getString(titleCol) ?: "Unknown Track"
                val artist = cursor.getString(artistCol)?.takeIf { it != "<unknown>" } ?: "Unknown Artist"
                val album = cursor.getString(albumCol) ?: "Unknown Album"
                val albumId = cursor.getLong(albumIdCol)
                val duration = cursor.getLong(durCol)
                val dateAdded = cursor.getLong(dateCol)
                val fullPath = cursor.getString(dataCol) ?: ""

                val fileObj = File(fullPath)
                val ext = fileObj.extension.uppercase().ifEmpty { "AUDIO" }
                val parentFile = fileObj.parentFile
                val folderPath = parentFile?.absolutePath ?: "/storage"
                val folderName = parentFile?.name ?: "Music"

                val contentUri = ContentUris.withAppendedId(collection, id)
                val albumArtUri = ContentUris.withAppendedId(artBaseUri, albumId)

                songs.add(
                    Song(
                        id = id,
                        title = rawTitle,
                        artist = artist,
                        album = album,
                        albumId = albumId,
                        durationMs = duration,
                        dateAdded = dateAdded,
                        formatInfo = "$ext • 44.1 kHz",
                        contentUri = contentUri,
                        albumArtUri = albumArtUri,
                        folderPath = folderPath,
                        folderName = folderName
                    )
                )
            }
        }
        return songs.sortedBy { it.title.lowercase() }
    }
}

object SessionStore {
    private const val PREFS_NAME = "oto_session_prefs"
    private const val KEY_SESSIONS = "sessions_json"
    private const val KEY_ACTIVE_ID = "active_session_id"
    private const val KEY_ALLOWED_FOLDERS = "allowed_folders_set"

    fun saveAllowedFolders(context: Context, folders: Set<String>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_ALLOWED_FOLDERS, folders)
            .apply()
    }

    fun loadAllowedFolders(context: Context): Set<String> {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_ALLOWED_FOLDERS, emptySet()) ?: emptySet()
    }

    fun saveSessions(context: Context, sessions: List<PlaylistSession>, activeId: String) {
        val arr = JSONArray()
        sessions.forEach { s ->
            val obj = JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("isLibrary", s.isLibrary)
                put("currentIndex", s.currentIndex)
                put("positionMs", s.positionMs)
                put("playbackSpeed", s.playbackSpeed.toDouble())
                put("isShuffle", s.isShuffle)
                put("repeatMode", s.repeatMode)
                val idsArr = JSONArray()
                s.songIds.forEach { idsArr.put(it) }
                put("songIds", idsArr)
            }
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SESSIONS, arr.toString())
            .putString(KEY_ACTIVE_ID, activeId)
            .apply()
    }

    fun loadSessions(context: Context, allSongIds: List<Long>): Pair<List<PlaylistSession>, String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SESSIONS, null)
        val savedActive = prefs.getString(KEY_ACTIVE_ID, "pl-all") ?: "pl-all"

        if (raw.isNullOrBlank()) {
            val defaults = listOf(
                PlaylistSession(id = "pl-all", name = "All Songs", isLibrary = true, songIds = allSongIds),
                PlaylistSession(id = "pl-1", name = "Jazz"),
                PlaylistSession(id = "pl-2", name = "Workout")
            )
            return defaults to "pl-all"
        }

        val parsed = mutableListOf<PlaylistSession>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val isLib = obj.optBoolean("isLibrary", false) || obj.optString("id") == "pl-all"
                val ids = if (isLib) {
                    allSongIds
                } else {
                    val jIds = obj.optJSONArray("songIds") ?: JSONArray()
                    List(jIds.length()) { idx -> jIds.getLong(idx) }
                }
                parsed.add(
                    PlaylistSession(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        isLibrary = isLib,
                        songIds = ids,
                        currentIndex = obj.optInt("currentIndex", 0),
                        positionMs = obj.optLong("positionMs", 0L),
                        playbackSpeed = obj.optDouble("playbackSpeed", 1.0).toFloat(),
                        isShuffle = obj.optBoolean("isShuffle", false),
                        repeatMode = obj.optInt("repeatMode", 0)
                    )
                )
            }
        } catch (e: Exception) {}

        if (parsed.none { it.isLibrary }) {
            parsed.add(0, PlaylistSession(id = "pl-all", name = "All Songs", isLibrary = true, songIds = allSongIds))
        }
        val active = if (parsed.any { it.id == savedActive }) savedActive else parsed.first().id
        return parsed to active
    }
}
