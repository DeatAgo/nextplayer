package dev.anilbeesetti.nextplayer.core.media.services

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.common.extensions.VIDEO_COLLECTION_URI
import dev.anilbeesetti.nextplayer.core.common.extensions.prettyName
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import java.io.File
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

/**
 * Shared whitelist store allowing users to explicitly select which folders appear in Next Player
 * (instead of excluding folders one by one) and whether audio files are scanned.
 */
object MediaFolderWhitelistStore {
    private const val PREFS_NAME = "nextplayer_media_whitelist_prefs"
    private const val KEY_WHITELIST_ENABLED = "whitelist_enabled"
    private const val KEY_ALLOWED_FOLDERS = "allowed_folders"
    private const val KEY_INCLUDE_AUDIO = "include_audio"

    private val updates = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val changes: Flow<Unit> = updates

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isWhitelistEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WHITELIST_ENABLED, false)

    fun setWhitelistEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_WHITELIST_ENABLED, enabled) }
        updates.tryEmit(Unit)
    }

    fun getAllowedFolders(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_ALLOWED_FOLDERS, emptySet())?.toSet().orEmpty()

    fun setAllowedFolders(context: Context, folders: Set<String>) {
        prefs(context).edit {
            putStringSet(KEY_ALLOWED_FOLDERS, folders)
            putBoolean(KEY_WHITELIST_ENABLED, folders.isNotEmpty())
        }
        updates.tryEmit(Unit)
    }

    fun isIncludeAudioEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_INCLUDE_AUDIO, true)

    fun setIncludeAudioEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_INCLUDE_AUDIO, enabled) }
        updates.tryEmit(Unit)
    }
}

/**
 * [MediaService] implementation that queries the Android MediaStore for video and audio files,
 * with optional folder whitelisting.
 */
@Single
class MediaStoreMediaService(
    private val context: Context,
    @Named(DiQualifiers.APPLICATION_SCOPE) private val applicationScope: CoroutineScope,
) : MediaService {

    private data class MetadataKey(val uri: Uri, val size: Long, val modified: Long)
    private data class VideoMetadata(val duration: Long, val width: Int, val height: Int)
    private val missingMetadata = LruCache<MetadataKey, VideoMetadata>(256)

    companion object {
        private const val OBSERVER_DEBOUNCE_MS = 250L

        private val AUDIO_COLLECTION_URI: Uri =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

        private val VIDEO_PROJECTION = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DATE_ADDED,
        )

        private val AUDIO_PROJECTION = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DATE_ADDED,
        )
    }

    @OptIn(FlowPreview::class)
    private val mediaChanges: Flow<Unit> = merge(
        callbackFlow {
            val observer = object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    trySend(element = Unit)
                }
            }
            context.contentResolver.registerContentObserver(
                VIDEO_COLLECTION_URI,
                true,
                observer,
            )
            runCatching {
                context.contentResolver.registerContentObserver(
                    AUDIO_COLLECTION_URI,
                    true,
                    observer,
                )
            }
            trySend(element = Unit)
            awaitClose { context.contentResolver.unregisterContentObserver(observer) }
        },
        MediaFolderWhitelistStore.changes,
    )
        .debounce(OBSERVER_DEBOUNCE_MS.milliseconds)
        .shareIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            replay = 1,
        )

    override fun observeFolders(folderPath: String?): Flow<List<MediaFolder>> = observeMedia {
        fetchFolders(folderPath = folderPath)
    }

    override fun observeVideos(folderPath: String?): Flow<List<MediaVideo>> = observeMedia {
        fetchVideos(folderPath = folderPath)
    }

    override fun observeTrashVideos(): Flow<List<MediaVideo>> = observeMedia {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) queryTrashVideos() else emptyList()
    }

    private fun <T> observeMedia(query: suspend () -> List<T>): Flow<List<T>> = mediaChanges
        .map {
            try {
                query()
            } catch (e: IllegalArgumentException) {
                if (e.message?.startsWith(prefix = "Volume ") == true &&
                    e.message?.endsWith(suffix = " not found") == true
                ) {
                    emptyList()
                } else {
                    throw e
                }
            }
        }
        .flowOn(Dispatchers.IO)
        .distinctUntilChanged()

    override suspend fun fetchFolders(folderPath: String?): List<MediaFolder> =
        withContext(Dispatchers.IO) {
            val items = fetchVideos(folderPath = folderPath)
            val itemsByFolder = items.groupBy { File(it.path).parentFile }

            return@withContext itemsByFolder.mapNotNull { (folder, folderItems) ->
                folder?.let {
                    MediaFolder(
                        path = it.path,
                        name = it.prettyName,
                        dateModified =
                            folderItems.maxOfOrNull { item -> item.dateModified } ?: 0L,
                        totalSize = folderItems.sumOf { item -> item.size },
                        totalDuration = folderItems.sumOf { item -> item.duration },
                        videosCount = folderItems.size,
                        foldersCount = 0,
                    )
                }
            }
        }

    /**
     * Unfiltered folder discovery used by the "Select Folders" whitelist picker dialog so the
     * user can see all folders containing video or audio files and check the ones they want.
     */
    suspend fun fetchAllUnfilteredFolders(): List<MediaFolder> = withContext(Dispatchers.IO) {
        val allItems = queryAllMedia(folderPath = null, applyWhitelist = false)
        val itemsByFolder = allItems.groupBy { File(it.path).parentFile }
        itemsByFolder.mapNotNull { (folder, folderItems) ->
            folder?.let {
                MediaFolder(
                    path = it.path,
                    name = it.prettyName,
                    dateModified = folderItems.maxOfOrNull { item -> item.dateModified } ?: 0L,
                    totalSize = folderItems.sumOf { item -> item.size },
                    totalDuration = folderItems.sumOf { item -> item.duration },
                    videosCount = folderItems.size,
                    foldersCount = 0,
                )
            }
        }.sortedBy { it.name.lowercase() }
    }

    override suspend fun fetchVideos(folderPath: String?): List<MediaVideo> =
        withContext(Dispatchers.IO) {
            queryAllMedia(folderPath = folderPath, applyWhitelist = true)
        }

    override suspend fun findVideo(uri: Uri): MediaVideo? = withContext(Dispatchers.IO) {
        val isAudioUri = uri.toString().contains("/audio/")
        return@withContext try {
            context.contentResolver.query(
                uri,
                if (isAudioUri) AUDIO_PROJECTION else VIDEO_PROJECTION,
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@withContext null
                if (isAudioUri) cursor.toMediaAudio() else cursor.toMediaVideo()
            }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun findFolder(path: String): MediaFolder? = withContext(Dispatchers.IO) {
        val folderFile = File(path)
        if (!folderFile.exists()) return@withContext null

        val allVideos = fetchVideos(folderPath = path)
        if (allVideos.isEmpty()) return@withContext null

        val directVideos = allVideos.filter { File(it.path).parent == path }
        val directSubfolders = allVideos
            .mapNotNull { video ->
                File(video.path).parentFile?.walkUp()?.firstOrNull { it.parent == path }
            }
            .distinctBy { it.path }

        return@withContext MediaFolder(
            path = folderFile.path,
            name = folderFile.prettyName,
            dateModified = allVideos.maxOfOrNull { it.dateModified } ?: folderFile.lastModified(),
            totalSize = allVideos.sumOf { it.size },
            totalDuration = allVideos.sumOf { it.duration },
            videosCount = directVideos.size,
            foldersCount = directSubfolders.size,
        )
    }

    private fun File.walkUp() = generateSequence(seed = parentFile) { it.parentFile }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun queryTrashVideos(): List<MediaVideo> {
        val queryArgs = Bundle().apply {
            putInt(
                MediaStore.QUERY_ARG_MATCH_TRASHED,
                MediaStore.MATCH_ONLY,
            )
            putStringArray(
                android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS,
                arrayOf(MediaStore.Video.Media.DATE_MODIFIED),
            )
            putInt(
                android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION,
                android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING,
            )
        }
        return queryVideoCursor {
            context.contentResolver.query(
                VIDEO_COLLECTION_URI,
                VIDEO_PROJECTION,
                queryArgs,
                null,
            )
        }
    }

    private fun queryAllMedia(folderPath: String?, applyWhitelist: Boolean): List<MediaVideo> {
        val videos = queryVideos(folderPath = folderPath)
        val audios = if (MediaFolderWhitelistStore.isIncludeAudioEnabled(context)) {
            runCatching { queryAudios(folderPath = folderPath) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val combined = (videos + audios).distinctBy { it.path }
        if (!applyWhitelist || !MediaFolderWhitelistStore.isWhitelistEnabled(context)) {
            return combined.sortedBy { it.displayName.lowercase() }
        }

        val allowedFolders = MediaFolderWhitelistStore.getAllowedFolders(context)
        if (allowedFolders.isEmpty()) return emptyList()

        return combined.filter { item ->
            val parent = item.parentPath
            allowedFolders.any { allowed ->
                parent == allowed || parent.startsWith("$allowed/")
            }
        }.sortedBy { it.displayName.lowercase() }
    }

    private fun queryVideos(folderPath: String?): List<MediaVideo> {
        val selection = if (folderPath == null) {
            null
        } else {
            "${MediaStore.Video.Media.DATA} LIKE ? ESCAPE '\\'"
        }
        val selectionArgs = if (folderPath == null) {
            null
        } else {
            arrayOf("${folderPath.escapeLike()}/%")
        }
        val sortOrder = "${MediaStore.Video.Media.DISPLAY_NAME} ASC"
        return queryVideoCursor {
            context.contentResolver.query(
                VIDEO_COLLECTION_URI,
                VIDEO_PROJECTION,
                selection,
                selectionArgs,
                sortOrder,
            )
        }
    }

    private fun queryAudios(folderPath: String?): List<MediaVideo> {
        val selectionParts = mutableListOf<String>()
        val selectionArgs = mutableListOf<String>()

        // Exclude system notifications/ringtones unless they are valid audio tracks
        selectionParts.add(
            "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= 5000)",
        )
        if (folderPath != null) {
            selectionParts.add("${MediaStore.Audio.Media.DATA} LIKE ? ESCAPE '\\'")
            selectionArgs.add("${folderPath.escapeLike()}/%")
        }

        val cursor = context.contentResolver.query(
            AUDIO_COLLECTION_URI,
            AUDIO_PROJECTION,
            selectionParts.joinToString(" AND "),
            selectionArgs.toTypedArray(),
            "${MediaStore.Audio.Media.DISPLAY_NAME} ASC",
        ) ?: return emptyList()

        val mediaAudios = mutableListOf<MediaVideo>()
        cursor.use {
            while (cursor.moveToNext()) {
                val audio = cursor.toMediaAudio() ?: continue
                mediaAudios.add(audio)
            }
        }
        return mediaAudios
    }

    private fun queryVideoCursor(query: () -> Cursor?): List<MediaVideo> {
        val mediaVideos = mutableListOf<MediaVideo>()
        val cursor = checkNotNull(value = query()) {
            "MediaStore returned no cursor for the video query"
        }
        cursor.use {
            while (cursor.moveToNext()) {
                val video = cursor.toMediaVideo() ?: continue
                mediaVideos.add(element = video)
            }
        }
        return mediaVideos
    }

    private fun String.escapeLike(): String = replace(
        oldValue = "\\",
        newValue = "\\\\",
    ).replace(
        oldValue = "%",
        newValue = "\\%",
    ).replace(
        oldValue = "_",
        newValue = "\\_",
    )

    private fun Cursor.toMediaVideo(): MediaVideo? {
        val dataIndex =
            getColumnIndex(MediaStore.Video.Media.DATA).takeIf { it >= 0 } ?: return null
        val idIndex = getColumnIndex(MediaStore.Video.Media._ID).takeIf { it >= 0 } ?: return null
        val displayNameIndex =
            getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME).takeIf { it >= 0 } ?: return null
        val durationIndex =
            getColumnIndex(MediaStore.Video.Media.DURATION).takeIf { it >= 0 } ?: return null
        val widthIndex =
            getColumnIndex(MediaStore.Video.Media.WIDTH).takeIf { it >= 0 } ?: return null
        val heightIndex =
            getColumnIndex(MediaStore.Video.Media.HEIGHT).takeIf { it >= 0 } ?: return null
        val sizeIndex =
            getColumnIndex(MediaStore.Video.Media.SIZE).takeIf { it >= 0 } ?: return null
        val dateModifiedIndex =
            getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED).takeIf { it >= 0 } ?: return null
        val dateAddedIndex =
            getColumnIndex(MediaStore.Video.Media.DATE_ADDED).takeIf { it >= 0 } ?: return null

        val path = getString(dataIndex) ?: return null
        val file = File(path)
        if (!file.exists()) return null
        val id = getLong(idIndex)
        return MediaVideo(
            id = id,
            path = path,
            title = file.name,
            parentPath = file.parent ?: "/",
            uri = ContentUris.withAppendedId(
                VIDEO_COLLECTION_URI,
                id,
            ),
            displayName = getString(displayNameIndex) ?: file.name,
            duration = getLong(durationIndex),
            width = getInt(widthIndex),
            height = getInt(heightIndex),
            size = getLong(sizeIndex),
            dateModified = getLong(dateModifiedIndex),
            dateAdded = getLong(dateAddedIndex),
        ).withMissingMetadata()
    }

    private fun Cursor.toMediaAudio(): MediaVideo? {
        val dataIndex =
            getColumnIndex(MediaStore.Audio.Media.DATA).takeIf { it >= 0 } ?: return null
        val idIndex = getColumnIndex(MediaStore.Audio.Media._ID).takeIf { it >= 0 } ?: return null
        val displayNameIndex =
            getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME).takeIf { it >= 0 } ?: return null
        val durationIndex =
            getColumnIndex(MediaStore.Audio.Media.DURATION).takeIf { it >= 0 } ?: return null
        val sizeIndex =
            getColumnIndex(MediaStore.Audio.Media.SIZE).takeIf { it >= 0 } ?: return null
        val dateModifiedIndex =
            getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED).takeIf { it >= 0 } ?: return null
        val dateAddedIndex =
            getColumnIndex(MediaStore.Audio.Media.DATE_ADDED).takeIf { it >= 0 } ?: return null

        val path = getString(dataIndex) ?: return null
        val file = File(path)
        if (!file.exists()) return null
        val id = getLong(idIndex)
        val rawDuration = getLong(durationIndex)
        val resolvedDuration = if (rawDuration > 0L) {
            rawDuration
        } else {
            probeAudioDuration(
                ContentUris.withAppendedId(AUDIO_COLLECTION_URI, id),
                getLong(sizeIndex),
                getLong(dateModifiedIndex),
            )
        }
        return MediaVideo(
            id = -id, // Negative ID prevents collisions with video row IDs
            path = path,
            title = file.name,
            parentPath = file.parent ?: "/",
            uri = ContentUris.withAppendedId(
                AUDIO_COLLECTION_URI,
                id,
            ),
            displayName = getString(displayNameIndex) ?: file.name,
            duration = resolvedDuration,
            width = 0,
            height = 0,
            size = getLong(sizeIndex),
            dateModified = getLong(dateModifiedIndex),
            dateAdded = getLong(dateAddedIndex),
        )
    }

    private fun probeAudioDuration(uri: Uri, size: Long, modified: Long): Long {
        val key = MetadataKey(uri, size, modified)
        val cached = synchronized(missingMetadata) { missingMetadata.get(key) }
        if (cached != null) return cached.duration
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                val info = MediaInfoBuilder().from(descriptor).build() ?: return@use 0L
                try {
                    val dur = info.duration.coerceAtLeast(0L)
                    if (dur > 0L) {
                        synchronized(missingMetadata) {
                            missingMetadata.put(key, VideoMetadata(dur, 0, 0))
                        }
                    }
                    dur
                } finally {
                    info.release()
                }
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun MediaVideo.withMissingMetadata(): MediaVideo {
        if (duration > 0 && width > 0 && height > 0) return this
        val key = MetadataKey(
            uri,
            size,
            dateModified,
        )
        val metadata = synchronized(missingMetadata) {
            missingMetadata.get(key) ?: try {
                context.contentResolver.openFileDescriptor(
                    uri,
                    "r",
                )?.use { descriptor ->
                    val info = MediaInfoBuilder().from(descriptor).build() ?: return@use null
                    try {
                        VideoMetadata(
                            duration = info.duration.coerceAtLeast(0),
                            width = info.videoStream?.frameWidth ?: 0,
                            height = info.videoStream?.frameHeight ?: 0,
                        ).also {
                            if (it.duration > 0 && it.width > 0 && it.height > 0) {
                                missingMetadata.put(
                                    key,
                                    it,
                                )
                            }
                        }
                    } finally {
                        info.release()
                    }
                }
            } catch (_: Exception) {
                null
            }
        } ?: return this
        return copy(
            duration = duration.takeIf { it > 0 } ?: metadata.duration,
            width = width.takeIf { it > 0 } ?: metadata.width,
            height = height.takeIf { it > 0 } ?: metadata.height,
        )
    }
}
