package dev.anilbeesetti.nextplayer.feature.videopicker.composables

import android.media.MediaMetadataRetriever
import android.widget.Toast
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.NextDialog
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MediaInfoDialog(mediaInfo: MediaInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val isTv = remember { context.isTelevision }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var embeddedLyrics by remember(mediaInfo.video.uriString) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaInfo.video.uriString) {
        embeddedLyrics = withContext(Dispatchers.IO) {
            extractVideoEmbeddedLyrics(
                context = context,
                path = mediaInfo.video.path,
                uriString = mediaInfo.video.uriString,
            )
        }
    }

    if (isTv) {
        LaunchedEffect(key1 = Unit) { runCatching { focusRequester.requestFocus() } }
    }

    NextDialog(
        onDismissRequest = onDismiss,
        title = {
            SelectionContainer {
                Text(
                    text = mediaInfo.video.displayName,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        content = {
            HorizontalDivider()
            Column(
                modifier = Modifier
                    .verticalScroll(state = scrollState)
                    .thenIf(condition = isTv) {
                        focusRequester(focusRequester = focusRequester)
                            .focusable()
                            .onKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                                val amount =
                                    (scrollState.viewportSize * 0.8f).takeIf { it > 0f } ?: 400f
                                when (event.key) {
                                    Key.DirectionDown -> if (scrollState.canScrollForward) {
                                        scope.launch { scrollState.animateScrollBy(value = amount) }
                                        true
                                    } else {
                                        false
                                    }

                                    Key.DirectionUp -> if (scrollState.canScrollBackward) {
                                        scope.launch {
                                            scrollState.animateScrollBy(value = -amount)
                                        }
                                        true
                                    } else {
                                        false
                                    }

                                    else -> false
                                }
                            }
                    },
            ) {
                val rowsContent: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        MediaInfoTitle(text = stringResource(R.string.file))
                        MediaInfoText(
                            title = stringResource(id = R.string.file),
                            subText = mediaInfo.video.nameWithExtension,
                            showCopyButton = !isTv,
                        )
                        MediaInfoText(
                            title = stringResource(id = R.string.location),
                            subText = mediaInfo.video.parentPath,
                            showCopyButton = !isTv,
                        )
                        MediaInfoText(
                            title = stringResource(id = R.string.size),
                            subText = mediaInfo.video.formattedFileSize,
                            showCopyButton = !isTv,
                        )
                        MediaInfoText(
                            title = stringResource(id = R.string.duration),
                            subText = mediaInfo.video.formattedDuration,
                            showCopyButton = !isTv,
                        )
                        mediaInfo.video.format?.let {
                            MediaInfoText(
                                title = stringResource(id = R.string.format),
                                subText = it,
                                showCopyButton = !isTv,
                            )
                        }
                        mediaInfo.videoStream?.let { videoStream ->
                            MediaInfoTitle(text = stringResource(id = R.string.video_track))
                            videoStream.title?.let {
                                MediaInfoText(
                                    title = stringResource(id = R.string.title),
                                    subText = it,
                                    showCopyButton = !isTv,
                                )
                            }
                            MediaInfoText(
                                title = stringResource(id = R.string.codec),
                                subText = videoStream.codecName,
                                showCopyButton = !isTv,
                            )
                            MediaInfoText(
                                title = stringResource(id = R.string.resolution),
                                subText = "${videoStream.frameWidth} x ${videoStream.frameHeight}",
                                showCopyButton = !isTv,
                            )
                            MediaInfoText(
                                title = stringResource(id = R.string.frame_rate),
                                subText = videoStream.frameRate.toInt().toString(),
                                showCopyButton = !isTv,
                            )
                            Utils.formatBitrate(videoStream.bitRate)?.let {
                                MediaInfoText(
                                    title = stringResource(id = R.string.bitrate),
                                    subText = it,
                                    showCopyButton = !isTv,
                                )
                            }
                        }
                        mediaInfo.audioStreams.forEachIndexed { index, audioStream ->
                            MediaInfoTitle(
                                text = "${stringResource(id = R.string.audio_track)} #${index + 1}",
                            )
                            audioStream.title?.let {
                                MediaInfoText(
                                    title = stringResource(id = R.string.title),
                                    subText = it,
                                    showCopyButton = !isTv,
                                )
                            }
                            MediaInfoText(
                                title = stringResource(id = R.string.codec),
                                subText = audioStream.codecName,
                                showCopyButton = !isTv,
                            )
                            MediaInfoText(
                                title = stringResource(id = R.string.sample_rate),
                                subText = "${audioStream.sampleRate} Hz",
                                showCopyButton = !isTv,
                            )
                            MediaInfoText(
                                title = stringResource(id = R.string.sample_format),
                                subText = audioStream.sampleFormat.toString(),
                                showCopyButton = !isTv,
                            )
                            Utils.formatBitrate(audioStream.bitRate)?.let {
                                MediaInfoText(
                                    title = stringResource(id = R.string.bitrate),
                                    subText = it,
                                    showCopyButton = !isTv,
                                )
                            }
                            MediaInfoText(
                                title = stringResource(id = R.string.channels),
                                subText = audioStream.channelLayout ?: audioStream.channels.toString(),
                                showCopyButton = !isTv,
                            )
                            Utils.formatLanguage(audioStream.language)?.let {
                                MediaInfoText(
                                    title = stringResource(id = R.string.language),
                                    subText = it,
                                    showCopyButton = !isTv,
                                )
                            }
                        }
                        mediaInfo.subtitleStreams.forEachIndexed { index, subtitleStream ->
                            MediaInfoTitle(
                                text = "${stringResource(id = R.string.subtitle_track)} #${index + 1}",
                            )
                            subtitleStream.title?.let {
                                MediaInfoText(
                                    title = stringResource(id = R.string.title),
                                    subText = it,
                                    showCopyButton = !isTv,
                                )
                            }
                            MediaInfoText(
                                title = stringResource(id = R.string.codec),
                                subText = subtitleStream.codecName,
                                showCopyButton = !isTv,
                            )
                            Utils.formatLanguage(subtitleStream.language)?.let {
                                MediaInfoText(
                                    title = stringResource(id = R.string.language),
                                    subText = it,
                                    showCopyButton = !isTv,
                                )
                            }
                        }

                        embeddedLyrics?.let { lyricsText ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 16.dp, bottom = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Embedded Lyrics",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (!isTv) {
                                    TextButton(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(lyricsText))
                                            Toast.makeText(
                                                context,
                                                "Lyrics copied",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text(text = "Copy")
                                    }
                                }
                            }
                            Text(
                                text = lyricsText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    lineHeight = 20.sp,
                                ),
                            )
                        }
                    }
                }

                if (isTv) {
                    rowsContent()
                } else {
                    SelectionContainer {
                        rowsContent()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(id = R.string.okay)) }
        },
    )
}

@Composable
private fun MediaInfoTitle(
    text: String,
    paddingValues: PaddingValues = PaddingValues(
        top = 16.dp,
        bottom = 2.dp,
    ),
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(paddingValues = paddingValues),
    )
}

@Composable
private fun MediaInfoText(
    title: String,
    subText: String,
    modifier: Modifier = Modifier,
    showCopyButton: Boolean = true,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(modifier = Modifier.weight(1f)) {
            Text(
                text = "$title: ",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(text = subText)
        }
        if (showCopyButton) {
            IconButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(subText))
                    Toast.makeText(context, "$title copied", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy $title",
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

private fun extractVideoEmbeddedLyrics(
    context: android.content.Context,
    path: String,
    uriString: String,
): String? {
    val file = path.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.canRead() }
    if (file != null) {
        extractLyricsFromContainerBytes(file)?.let { return it }
    }
    if (uriString.isNotBlank()) {
        val uri = uriString.toUri()
        val pfd = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")
        }.getOrNull()
        if (pfd != null) {
            pfd.use {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(it.fileDescriptor)
                } catch (_: Exception) {
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }
    }
    return null
}

private fun extractLyricsFromContainerBytes(file: File): String? {
    val maxWindow = 512 * 1024
    val length = file.length()
    if (length <= 0L) return null

    fun scanChunk(bytes: ByteArray): String? {
        val text = String(bytes, Charsets.ISO_8859_1)
        val lyrMarker = "\u00A9lyr"
        val lyrIdx = text.indexOf(lyrMarker)
        if (lyrIdx >= 4) {
            val atomSize = ((bytes[lyrIdx - 4].toInt() and 0xFF) shl 24) or
                    ((bytes[lyrIdx - 3].toInt() and 0xFF) shl 16) or
                    ((bytes[lyrIdx - 2].toInt() and 0xFF) shl 8) or
                    (bytes[lyrIdx - 1].toInt() and 0xFF)
            if (atomSize in 25..(bytes.size - (lyrIdx - 4))) {
                val payloadStart = lyrIdx + 4 + 16
                val payloadEnd = (lyrIdx - 4) + atomSize
                if (payloadStart < payloadEnd) {
                    val extracted = String(bytes, payloadStart, payloadEnd - payloadStart, Charsets.UTF_8)
                        .trim('\u0000', ' ', '\n', '\r')
                    if (extracted.isNotBlank()) return extracted
                }
            }
        }
        return null
    }

    return runCatching {
        file.inputStream().use { input ->
            val headSize = minOf(length, maxWindow.toLong()).toInt()
            val head = ByteArray(headSize)
            val readHead = input.read(head)
            if (readHead > 0) {
                scanChunk(if (readHead == head.size) head else head.copyOf(readHead))?.let { return@runCatching it }
            }
        }
        if (length > maxWindow) {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val tailSize = minOf(length, maxWindow.toLong()).toInt()
                raf.seek(length - tailSize)
                val tail = ByteArray(tailSize)
                raf.readFully(tail)
                scanChunk(tail)?.let { return@runCatching it }
            }
        }
        null
    }.getOrNull()
}
