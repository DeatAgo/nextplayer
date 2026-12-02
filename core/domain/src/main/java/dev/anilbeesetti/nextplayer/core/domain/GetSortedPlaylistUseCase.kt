package dev.anilbeesetti.nextplayer.core.domain

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.common.extensions.AUDIO_COLLECTION_URI
import dev.anilbeesetti.nextplayer.core.common.extensions.getPath
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.MediaViewMode
import dev.anilbeesetti.nextplayer.core.model.Sort
import dev.anilbeesetti.nextplayer.core.model.Video
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Factory
import org.koin.core.annotation.Named

private val PLAYLIST_AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "flac", "opus", "ogg", "wav", "aac", "wma", "alac", "mka", "weba",
)

@Factory
class GetSortedPlaylistUseCase(
    private val getSortedVideosUseCase: GetSortedVideosUseCase,
    private val preferencesRepository: PreferencesRepository,
    private val context: Context,
    @Named(DiQualifiers.DEFAULT_DISPATCHER) private val defaultDispatcher: CoroutineDispatcher,
) {

    suspend operator fun invoke(uri: Uri): List<Video> = withContext(context = defaultDispatcher) {
        val path = context.getPath(uri = uri) ?: return@withContext emptyList()
        val parent = File(path).parent ?: return@withContext emptyList()
        val preferences = preferencesRepository.applicationPreferences.first()

        if (isAudioFile(uri = uri, path = path)) {
            val sort = Sort(
                by = preferences.sortBy,
                order = preferences.sortOrder,
            )
            val includeSubfolders = preferences.mediaViewMode == MediaViewMode.FOLDER_TREE
            val audioItems = queryFolderAudioItems(
                parentPath = parent,
                includeSubfolders = includeSubfolders,
                excludedFolders = preferences.excludeFolders,
            ).ifEmpty {
                scanFolderAudioFiles(
                    parentPath = parent,
                    includeSubfolders = includeSubfolders,
                    excludedFolders = preferences.excludeFolders,
                )
            }
            return@withContext audioItems.sortedWith(sort.videoComparator())
        }

        // The playlist must match the order of the list the video was launched from.
        when (preferences.mediaViewMode) {
            MediaViewMode.FOLDER_TREE -> {
                // Tree mode: the folder and its subfolders.
                getSortedVideosUseCase(parent).first()
            }

            MediaViewMode.FOLDERS -> {
                // Folders mode: only videos directly in the same folder.
                getSortedVideosUseCase(parent).first().filter { it.parentPath == parent }
            }

            MediaViewMode.VIDEOS -> {
                // Videos mode shows a single global list across all storage; play in that order.
                getSortedVideosUseCase().first()
            }
        }
    }

    private fun isAudioFile(uri: Uri, path: String): Boolean {
        if (uri.toString().lowercase(Locale.US).contains("/audio/")) return true
        val ext = path.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in PLAYLIST_AUDIO_EXTENSIONS
    }

    private fun queryFolderAudioItems(
        parentPath: String,
        includeSubfolders: Boolean,
        excludedFolders: List<String>,
    ): List<Video> {
        val results = mutableListOf<Video>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
        )
        val normalizedPrefix = if (parentPath.endsWith('/')) parentPath else "$parentPath/"
        runCatching {
            context.contentResolver.query(
                AUDIO_COLLECTION_URI,
                projection,
                "${MediaStore.Audio.Media.DATA} LIKE ?",
                arrayOf("$normalizedPrefix%"),
                null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)

                while (cursor.moveToNext()) {
                    val filePath = cursor.getString(dataCol) ?: continue
                    val itemParent = File(filePath).parent ?: continue
                    if (itemParent in excludedFolders) continue
                    if (!includeSubfolders && itemParent != parentPath) continue

                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(AUDIO_COLLECTION_URI, id)
                    val displayName = cursor.getString(nameCol)
                        ?.takeIf { it.isNotBlank() }
                        ?: File(filePath).name
                    val duration = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val size = cursor.getLong(sizeCol).coerceAtLeast(0L)

                    results.add(
                        Video(
                            id = id,
                            path = filePath,
                            uriString = contentUri.toString(),
                            nameWithExtension = displayName,
                            duration = duration,
                            width = 0,
                            height = 0,
                            size = size,
                            formattedDuration = Utils.formatDurationMillis(duration),
                            formattedFileSize = if (size > 0L) Utils.formatFileSize(size) else "",
                        ),
                    )
                }
            }
        }
        return results
    }

    private fun scanFolderAudioFiles(
        parentPath: String,
        includeSubfolders: Boolean,
        excludedFolders: List<String>,
    ): List<Video> {
        val rootDir = File(parentPath)
        if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()

        val files = if (includeSubfolders) {
            rootDir.walkTopDown().filter { it.isFile }.toList()
        } else {
            rootDir.listFiles()?.filter { it.isFile }.orEmpty()
        }

        return files.mapNotNull { file ->
            val itemParent = file.parent ?: return@mapNotNull null
            if (itemParent in excludedFolders) return@mapNotNull null
            val ext = file.extension.lowercase(Locale.US)
            if (ext !in PLAYLIST_AUDIO_EXTENSIONS) return@mapNotNull null
            val size = file.length().coerceAtLeast(0L)
            Video(
                id = file.absolutePath.hashCode().toLong(),
                path = file.absolutePath,
                uriString = Uri.fromFile(file).toString(),
                nameWithExtension = file.name,
                duration = 0L,
                width = 0,
                height = 0,
                size = size,
                formattedDuration = "",
                formattedFileSize = if (size > 0L) Utils.formatFileSize(size) else "",
            )
        }
    }
}
