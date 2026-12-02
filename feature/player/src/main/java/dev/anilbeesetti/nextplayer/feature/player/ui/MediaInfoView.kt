package dev.anilbeesetti.nextplayer.feature.player.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.player.MediaInfoUiState
import dev.anilbeesetti.nextplayer.feature.player.PlayerMediaDetails
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun BoxScope.MediaInfoView(
    show: Boolean,
    mediaInfoState: MediaInfoUiState,
    panelSize: Dp = 360.dp,
    onPanelSizeChange: (Dp) -> Unit = {},
) {
    val isPortrait = LocalConfiguration.current.isPortrait
    val density = LocalDensity.current
    val currentPanelSize by rememberUpdatedState(panelSize)
    val currentOnPanelSizeChange by rememberUpdatedState(onPanelSizeChange)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val minSize = if (isPortrait) 200.dp else 240.dp
        val maxSize = if (isPortrait) {
            (maxHeight * 0.78f).coerceAtLeast(minSize)
        } else {
            (maxWidth * 0.72f).coerceAtLeast(minSize)
        }
        val clampedSize = panelSize.coerceIn(minSize, maxSize)

        if (isPortrait) {
            AnimatedVisibility(
                visible = show,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(clampedSize),
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 3.dp,
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Top-edge horizontal pill drag handle for vertical resizing in portrait
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                                .pointerInput(minSize, maxSize) {
                                    detectVerticalDragGestures { change, dragAmountPx ->
                                        change.consume()
                                        val deltaDp = with(density) { dragAmountPx.toDp() }
                                        val updated = (currentPanelSize - deltaDp)
                                            .coerceIn(minSize, maxSize)
                                        currentOnPanelSizeChange(updated)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    ),
                            )
                        }

                        MediaInfoSheetBody(
                            mediaInfoState = mediaInfoState,
                            applyStatusBarsPadding = false,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
        } else {
            AnimatedVisibility(
                visible = show,
                enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(clampedSize),
                    shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 3.dp,
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        // Left-edge vertical pill drag handle for horizontal resizing in landscape
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(32.dp)
                                .pointerInput(minSize, maxSize) {
                                    detectHorizontalDragGestures { change, dragAmountPx ->
                                        change.consume()
                                        val deltaDp = with(density) { dragAmountPx.toDp() }
                                        val updated = (currentPanelSize - deltaDp)
                                            .coerceIn(minSize, maxSize)
                                        currentOnPanelSizeChange(updated)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(42.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    ),
                            )
                        }

                        MediaInfoSheetBody(
                            mediaInfoState = mediaInfoState,
                            applyStatusBarsPadding = true,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaInfoSheetBody(
    mediaInfoState: MediaInfoUiState,
    applyStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.then(
            if (applyStatusBarsPadding) Modifier.statusBarsPadding() else Modifier,
        ),
    ) {
        Text(
            text = stringResource(id = R.string.properties),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(
                start = 12.dp,
                end = 16.dp,
                top = if (applyStatusBarsPadding) 16.dp else 4.dp,
                bottom = 8.dp,
            ),
        )

        when (mediaInfoState) {
            MediaInfoUiState.Idle,
            MediaInfoUiState.Loading,
                -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            MediaInfoUiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(id = R.string.unknown_error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is MediaInfoUiState.Loaded -> {
                MediaInfoContentList(details = mediaInfoState.details)
            }
        }
    }
}

@Composable
private fun MediaInfoContentList(details: PlayerMediaDetails) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var embeddedLyrics by remember(details.completeName) { mutableStateOf<String?>(null) }

    LaunchedEffect(details.completeName) {
        embeddedLyrics = withContext(Dispatchers.IO) {
            extractEmbeddedLyricsFromFile(details.completeName)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
// 1. General section
        item(key = "general_section") {
            val generalRows = buildList {
                add("Filename" to details.completeName)
                details.fileSize?.let { add("File size" to it) }
                details.containerFormat?.let { add("Format" to it) }
                details.duration?.let { add("Duration" to it) }
                details.overallBitRate?.let { add("Overall bit rate" to it) }
                details.frameRate?.let { add("Frame rate" to it) }
                details.title?.let { add("Title" to it) }
                details.artist?.let { add("Artist" to it) }
                details.album?.let { add("Album" to it) }
                details.albumArtist?.let { add("Album artist" to it) }
                details.composer?.let { add("Composer" to it) }
                details.genre?.let { add("Genre" to it) }
                details.recordedDate?.let { add("Recorded date" to it) }
                details.publisher?.let { add("Publisher" to it) }
                details.copyright?.let { add("Copyright" to it) }
                details.rating?.let { add("Rating" to it) }
                details.description?.let { add("Description" to it) }
                details.comment?.let { add("Comment" to it) }
            }
            MediaInfoSectionCard(
                sectionTitle = "General",
                rows = generalRows,
            )
        }

        // 2. Video section
        val videoRows = buildList {
            details.videoFormat?.let { add("Format" to it) }
            details.videoWidth?.let { add("Width" to it) }
            details.videoHeight?.let { add("Height" to it) }
            details.displayAspectRatio?.let { add("Aspect ratio" to it) }
            details.videoColorSpace?.let { add("Color space" to it) }
            details.videoBitDepth?.let { add("Bit depth" to it) }
        }
        if (videoRows.isNotEmpty()) {
            item(key = "video_section") {
                MediaInfoSectionCard(
                    sectionTitle = "Video",
                    rows = videoRows,
                )
            }
        }

        // 3. Audio section(s)
        items(
            items = details.audioTracks,
            key = { track -> "audio_track_${track.index}" },
        ) { track ->
            val audioRows = buildList {
                add("Format" to track.format)
                track.codec?.takeIf { !it.equals(track.format, ignoreCase = true) }?.let {
                    add("Codec" to it)
                }
                track.samplingRate?.let { add("Sampling rate" to it) }
                track.bitDepth?.let { add("Bit depth" to it) }
                track.bitRate?.let { add("Audio bitrate" to it) }
                track.channels?.let { add("Channel(s)" to it) }
                track.language?.let { add("Language" to it) }
            }
            val header = if (details.audioTracks.size > 1) {
                "Audio #${track.index}"
            } else {
                "Audio"
            }
            MediaInfoSectionCard(
                sectionTitle = header,
                rows = audioRows,
            )
        }

        // 4. Embedded Lyrics section (if present in file metadata)
        embeddedLyrics?.let { lyricsText ->
            item(key = "lyrics_section") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    SelectionContainer {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Embedded Lyrics",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                TextButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(lyricsText))
                                        Toast.makeText(
                                            context,
                                            "Lyrics copied",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy Lyrics",
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(modifier = Modifier.size(4.dp))
                                    Text(
                                        text = "Copy",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            Text(
                                text = lyricsText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    lineHeight = 19.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaInfoSectionCard(
    sectionTitle: String,
    rows: List<Pair<String, String>>,
) {
    if (rows.isEmpty()) return
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        SelectionContainer {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = sectionTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                rows.forEachIndexed { index, (label, value) ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(0.36f),
                        )
                        Text(
                            text = value,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.64f),
                        )
                        IconButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(value))
                                Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(22.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy $label",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun extractEmbeddedLyricsFromFile(completeName: String): String? {
    val file = completeName.takeIf { it.isNotBlank() }?.let(::File)
        ?.takeIf { it.exists() && it.canRead() } ?: return null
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
                scanChunk(if (readHead == head.size) head else head.copyOf(readHead))?.let {
                    return@runCatching it
                }
            }
        }
        if (length > maxWindow) {
            RandomAccessFile(file, "r").use { raf ->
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
