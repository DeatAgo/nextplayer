package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.NextSegmentedListItem
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.feature.player.state.rememberPlaylistState
import sh.calvin.reorderable.DragGestureDetector
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import androidx.core.net.toUri
import androidx.media3.common.MediaMetadata
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
@Composable
fun BoxScope.PlaylistView(modifier: Modifier = Modifier, show: Boolean, player: Player) {
    val hapticFeedback = LocalHapticFeedback.current
    val playlistState = rememberPlaylistState(player = player)
    val lazyListState = rememberLazyListState()
    val reorderableLazyListState =
        rememberReorderableLazyListState(lazyListState = lazyListState) { from, to ->
            playlistState.moveItem(
                from.index,
                to.index,
            )
            hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }

    // Auto-scroll to current item when playlist opens
    LaunchedEffect(key1 = show) {
        if (show && playlistState.timeline.windowCount != 0) {
            val currentIndex = playlistState.currentMediaItemIndex
            if (currentIndex < playlistState.mediaItemCount) {
                lazyListState.scrollToItem(index = currentIndex)
            }
        }
    }

    OverlayView(
        modifier = modifier,
        show = show,
        title = stringResource(R.string.now_playing),
    ) {
        if (playlistState.mediaItemCount == 0) {
            // Empty state
            EmptyPlaylistView()
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = lazyListState,
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                items(
                    count = playlistState.mediaItemCount,
                    key = { index -> playlistState.getMediaItemAt(index = index).mediaId },
                ) { index ->
                    val mediaItem = playlistState.getMediaItemAt(index = index)
                    ReorderableItem(
                        state = reorderableLazyListState,
                        key = mediaItem.mediaId,
                    ) {
                        val isCurrentItem = index == playlistState.currentMediaItemIndex
                        PlaylistItemView(
                            mediaItem = mediaItem,
                            isFirstItem = index == 0,
                            isLastItem = index == playlistState.mediaItemCount - 1,
                            isCurrentItem = isCurrentItem,
                            canDelete = playlistState.mediaItemCount > 1,
                            onClick = { playlistState.seekToItem(index = index) },
                            onDelete = { playlistState.removeItem(index = index) },
                        )
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReorderableCollectionItemScope.PlaylistItemView(
    mediaItem: MediaItem,
    isFirstItem: Boolean = false,
    isLastItem: Boolean = false,
    isCurrentItem: Boolean,
    canDelete: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    NextSegmentedListItem(
        modifier = Modifier
            .fillMaxWidth()
            .draggableHandle(
                onDragStarted = {
                    hapticFeedback.performHapticFeedback(
                        HapticFeedbackType.GestureThresholdActivate,
                    )
                },
                onDragStopped = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
                },
                interactionSource = interactionSource,
                dragGestureDetector = DragGestureDetector.LongPress,
            ),
        selected = isCurrentItem,
        contentPadding = PaddingValues(8.dp),
        interactionSource = interactionSource,
        colors = ListItemDefaults.segmentedColors(
            contentColor = if (isCurrentItem) {
                MaterialTheme.colorScheme.primary
            } else {
                ListItemDefaults.segmentedColors().contentColor
            },
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
        ),
        isFirstItem = isFirstItem,
        isLastItem = isLastItem,
        onClick = onClick,
        leadingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_drag_handle),
                    contentDescription = stringResource(R.string.reorder),
                    tint = if (isCurrentItem) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )

                ThumbnailView(
                    mediaItem = mediaItem,
                    modifier = Modifier
                        .width(
                            width = min(
                                100.dp,
                                b =
                                    LocalConfiguration.current.screenWidthDp.dp * 0.3f,
                            ),
                        ),
                )
            }
        },
        content = {
            Text(
                text = mediaItem.mediaMetadata.title?.toString() ?: stringResource(
                    R.string.unknown,
                ),
                maxLines = 2,
                style = MaterialTheme.typography.titleSmall.copy(lineBreak = LineBreak.Heading),
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.remove),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

private val AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "flac", "opus", "ogg", "wav", "aac", "wma", "alac", "mka", "weba",
)

private val queueArtworkCache = LruCache<String, Bitmap>(32)

@OptIn(UnstableApi::class)
private fun isAudioMediaItem(mediaItem: MediaItem): Boolean {
    if (mediaItem.localConfiguration?.mimeType?.startsWith("audio/") == true) return true
    if (mediaItem.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_MUSIC) return true
    val uriStr = (mediaItem.localConfiguration?.uri?.toString() ?: mediaItem.mediaId)
        .lowercase(Locale.US)
    if (uriStr.contains("/audio/")) return true
    val ext = uriStr.substringBefore('?').substringAfterLast('.', "")
    return ext in AUDIO_EXTENSIONS
}

private fun decodeQueueThumbnailBitmap(bytes: ByteArray, maxDimension: Int = 256): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxDimension ||
        bounds.outHeight / sampleSize > maxDimension
    ) {
        sampleSize *= 2
    }
    val decoded = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sampleSize },
    ) ?: return null

    return if (decoded.width > maxDimension || decoded.height > maxDimension) {
        val scale = maxDimension.toFloat() / maxOf(decoded.width, decoded.height)
        val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
        val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
        decoded.scale(targetW, targetH).also {
            if (it != decoded) decoded.recycle()
        }
    } else {
        decoded
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ThumbnailView(modifier: Modifier = Modifier, mediaItem: MediaItem) {
    val context = LocalContext.current
    val isAudio = remember(mediaItem.mediaId) { isAudioMediaItem(mediaItem) }
    val artworkBytes = mediaItem.mediaMetadata.artworkData

    val audioBitmap by produceState<Bitmap?>(
        initialValue = queueArtworkCache.get(mediaItem.mediaId),
        key1 = mediaItem.mediaId,
        key2 = artworkBytes,
        key3 = isAudio,
    ) {
        if (!isAudio && artworkBytes == null) {
            value = null
            return@produceState
        }
        queueArtworkCache.get(mediaItem.mediaId)?.let { cached ->
            value = cached
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            artworkBytes?.let { decodeQueueThumbnailBitmap(it) }?.also { bmp ->
                queueArtworkCache.put(mediaItem.mediaId, bmp)
                return@withContext bmp
            }

            val uri = mediaItem.localConfiguration?.uri ?: mediaItem.mediaId.toUri()
            val retriever = MediaMetadataRetriever()
            try {
                var initialized = false
                if (uri.scheme == null || uri.scheme.equals("file", ignoreCase = true)) {
                    val path = uri.path ?: mediaItem.mediaId
                    if (File(path).exists()) {
                        retriever.setDataSource(path)
                        initialized = true
                    }
                }
                if (!initialized) {
                    val pfd = runCatching {
                        context.contentResolver.openFileDescriptor(uri, "r")
                    }.getOrNull()
                    if (pfd != null) {
                        pfd.use { retriever.setDataSource(it.fileDescriptor) }
                        initialized = true
                    }
                }
                if (!initialized) {
                    retriever.setDataSource(context, uri)
                }
                retriever.embeddedPicture
                    ?.let { decodeQueueThumbnailBitmap(it) }
                    ?.also { bmp -> queueArtworkCache.put(mediaItem.mediaId, bmp) }
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp))
            .aspectRatio(ratio = 16f / 10f),
    ) {
        // Fallback icon
        Icon(
            imageVector = if (isAudio) Icons.Rounded.Album else NextIcons.Video,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surfaceColorAtElevation(100.dp),
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize(fraction = 0.5f),
        )

        if (audioBitmap != null) {
            Image(
                bitmap = audioBitmap!!.asImageBitmap(),
                contentDescription = null,
                alignment = Alignment.Center,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!isAudio) {
            AsyncImage(
                model = ImageRequest.Builder(context = context)
                    .data(mediaItem.mediaId)
                    .crossfade(enable = true)
                    .build(),
                contentDescription = null,
                alignment = Alignment.Center,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Duration overlay
        mediaItem.mediaMetadata.durationMs?.let { durationMs ->
            if (durationMs > 0) {
                Text(
                    text = Utils.formatDurationMillis(millis = durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Normal,
                    ),
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(
                            vertical = 1.dp,
                            horizontal = 3.dp,
                        ),
                )
            }
        }
    }
}

@Composable
private fun EmptyPlaylistView() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = NextIcons.Video,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxSize(fraction = 0.3f),
        )
        Text(
            text = stringResource(R.string.no_videos_in_queue),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
