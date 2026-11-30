package dev.anilbeesetti.nextplayer.feature.player

import android.app.Activity
import android.content.ClipData
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toAndroidRectF
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.toRect
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.MdtaMetadataEntry
import androidx.media3.extractor.metadata.flac.PictureFrame
import androidx.media3.extractor.metadata.id3.ApicFrame
import androidx.media3.extractor.metadata.id3.CommentFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.common.extensions.isPipFeatureSupported
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.descriptionRes
import dev.anilbeesetti.nextplayer.feature.player.model.labelRes
import dev.anilbeesetti.nextplayer.feature.player.model.selectableDecoderModes
import dev.anilbeesetti.nextplayer.feature.player.state.PictureInPictureState
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EmbeddedAudioDetails(
    val artwork: Bitmap?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val composer: String?,
    val genre: String?,
    val year: String?,
    val mimeType: String?,
    val codecFormat: String?,
    val channels: String?,
    val bitrate: String?,
    val sampleRate: String?,
    val bitDepth: String?,
    val rawLyrics: String? = null,
)

private data class AudioTrackStreamInfo(
    val codecFormat: String?,
    val channels: String?,
    val bitDepth: String?,
    val sampleRate: String?,
    val bitrate: String?,
)

data class LyricLine(
    val timeMs: Long?,
    val text: String,
)

data class ParsedLyrics(
    val lines: List<LyricLine>,
    val isSynced: Boolean,
)

private val LRC_TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

private fun String?.takeIfEmbeddedTag(fallbackTitle: String): String? {
    val clean = this?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val rawName = fallbackTitle.substringBeforeLast('.')
    if (clean.equals(fallbackTitle, ignoreCase = true) || clean.equals(rawName, ignoreCase = true)) {
        return null
    }
    return clean
}

private fun parseEmbeddedLyrics(raw: String?): ParsedLyrics? {
    val cleaned = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val syncedEntries = mutableListOf<LyricLine>()
    val plainLines = mutableListOf<LyricLine>()

    for (rawLine in cleaned.lines()) {
        val matches = LRC_TIMESTAMP_REGEX.findAll(rawLine).toList()
        if (matches.isNotEmpty()) {
            val lyricText = LRC_TIMESTAMP_REGEX.replace(rawLine, "").trim()
            for (match in matches) {
                val mins = match.groupValues[1].toLongOrNull() ?: 0L
                val secs = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = mins * 60_000L + secs * 1_000L + millis
                syncedEntries.add(LyricLine(timeMs = totalMs, text = lyricText.ifEmpty { "♪" }))
            }
        } else {
            val trimmed = rawLine.trim()
            if (trimmed.isNotEmpty() && !(trimmed.startsWith("[") && trimmed.endsWith("]"))) {
                plainLines.add(LyricLine(timeMs = null, text = trimmed))
            }
        }
    }

    return if (syncedEntries.isNotEmpty()) {
        ParsedLyrics(
            lines = syncedEntries.sortedBy { it.timeMs ?: 0L },
            isSynced = true,
        )
    } else if (plainLines.isNotEmpty()) {
        ParsedLyrics(
            lines = plainLines,
            isSynced = false,
        )
    } else {
        null
    }
}

private fun isLyricsKey(key: String?): Boolean {
    val normalized = key?.trim()?.uppercase(Locale.US) ?: return false
    return normalized == "LYRICS" ||
            normalized == "UNSYNCEDLYRICS" ||
            normalized == "SYNCEDLYRICS" ||
            normalized == "USLT" ||
            normalized == "©LYR" ||
            normalized.endsWith(":LYRICS") ||
            normalized.endsWith(".LYRICS") ||
            normalized.contains("LYRIC")
}

@OptIn(UnstableApi::class)
private fun extractLyricsFromMetadata(metadata: Metadata): String? {
    for (i in 0 until metadata.length()) {
        when (val entry = metadata[i]) {
            is VorbisComment -> {
                if (isLyricsKey(entry.key)) {
                    entry.value.takeIf { it.isNotBlank() }?.let { return it }
                }
            }

            is TextInformationFrame -> {
                val matchesId = entry.id.equals("USLT", ignoreCase = true) ||
                        entry.id.equals("©lyr", ignoreCase = true) ||
                        entry.id.equals("LYRICS", ignoreCase = true)
                val matchesTxxx = entry.id.equals("TXXX", ignoreCase = true) &&
                        isLyricsKey(entry.description)
                if (matchesId || matchesTxxx) {
                    entry.values.firstOrNull { it.isNotBlank() }?.let { return it }
                }
            }

            is CommentFrame -> {
                if (isLyricsKey(entry.description)) {
                    entry.text.takeIf { it.isNotBlank() }?.let { return it }
                }
            }

            is MdtaMetadataEntry -> {
                if (isLyricsKey(entry.key)) {
                    runCatching {
                        String(entry.value, Charsets.UTF_8)
                            .trim('\u0000', ' ', '\n', '\r')
                            .takeIf { it.isNotBlank() }
                    }.getOrNull()?.let { return it }
                }
            }

            else -> {
                val rawStr = entry.toString()
                if (rawStr.startsWith("USLT:", ignoreCase = true) ||
                    rawStr.startsWith("©lyr:", ignoreCase = true)
                ) {
                    val idx = rawStr.indexOf("text=")
                    if (idx >= 0) {
                        rawStr.substring(idx + 5).trim().takeIf { it.isNotBlank() }?.let { return it }
                    }
                }
            }
        }
    }
    return null
}

@OptIn(UnstableApi::class)
private fun extractArtworkBytesFromMetadata(metadata: Metadata): ByteArray? {
    var fallbackBytes: ByteArray? = null
    for (i in 0 until metadata.length()) {
        when (val entry = metadata[i]) {
            is PictureFrame -> {
                if (entry.pictureData.isNotEmpty()) {
                    if (entry.pictureType == 3) return entry.pictureData
                    if (fallbackBytes == null) fallbackBytes = entry.pictureData
                }
            }

            is ApicFrame -> {
                if (entry.pictureData.isNotEmpty()) {
                    if (entry.pictureType == 3) return entry.pictureData
                    if (fallbackBytes == null) fallbackBytes = entry.pictureData
                }
            }
        }
    }
    return fallbackBytes
}

@OptIn(UnstableApi::class)
private fun extractLyricsFromTracks(tracks: Tracks): String? {
    for (group in tracks.groups) {
        for (trackIndex in 0 until group.length) {
            val formatMetadata = group.getTrackFormat(trackIndex).metadata ?: continue
            val extracted = extractLyricsFromMetadata(formatMetadata)
            if (extracted != null) return extracted
        }
    }
    return null
}

@OptIn(UnstableApi::class)
private fun extractArtworkBytesFromTracks(tracks: Tracks): ByteArray? {
    for (group in tracks.groups) {
        for (trackIndex in 0 until group.length) {
            val formatMetadata = group.getTrackFormat(trackIndex).metadata ?: continue
            val extracted = extractArtworkBytesFromMetadata(formatMetadata)
            if (extracted != null) return extracted
        }
    }
    return null
}

private fun formatAudioCodecName(mimeType: String?, codecs: String? = null): String? {
    val cleanMime = mimeType?.trim()?.lowercase(Locale.US)
    val cleanCodecs = codecs?.trim()?.lowercase(Locale.US)
    val mapped = when (cleanMime) {
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_ALAC -> "ALAC"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_MPEG_L1 -> "MP1"
        MimeTypes.AUDIO_MPEG_L2 -> "MP2"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"
        MimeTypes.AUDIO_AC3 -> "AC-3"
        MimeTypes.AUDIO_E_AC3 -> "E-AC-3"
        MimeTypes.AUDIO_E_AC3_JOC -> "E-AC-3 JOC"
        MimeTypes.AUDIO_AC4 -> "AC-4"
        MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
        MimeTypes.AUDIO_DTS -> "DTS"
        MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
        "audio/vnd.dts.uhd" -> "DTS:X"
        MimeTypes.AUDIO_RAW -> "PCM"
        MimeTypes.AUDIO_WAV -> "PCM (WAV)"
        MimeTypes.AUDIO_AMR_NB -> "AMR-NB"
        MimeTypes.AUDIO_AMR_WB -> "AMR-WB"
        else -> null
    }
    if (mapped != null) return mapped

    if (!cleanCodecs.isNullOrBlank()) {
        return when {
            cleanCodecs.startsWith("mp4a.40") -> "AAC"
            cleanCodecs.startsWith("mp4a.6b") || cleanCodecs == "mp3" -> "MP3"
            cleanCodecs == "flac" -> "FLAC"
            cleanCodecs == "alac" -> "ALAC"
            cleanCodecs == "opus" -> "Opus"
            cleanCodecs == "vorbis" -> "Vorbis"
            cleanCodecs == "ac-3" -> "AC-3"
            cleanCodecs == "ec-3" -> "E-AC-3"
            else -> cleanCodecs.uppercase(Locale.US)
        }
    }

    return cleanMime
        ?.substringAfter('/')
        ?.removePrefix("x-")
        ?.takeIf { it.isNotBlank() }
        ?.uppercase(Locale.US)
}

private fun formatChannels(channelCount: Int): String? = when {
    channelCount == 1 -> "1 channel"
    channelCount > 1 -> "$channelCount channels"
    else -> null
}

@OptIn(UnstableApi::class)
private fun formatBitDepthFromPcmEncoding(pcmEncoding: Int): String? = when (pcmEncoding) {
    C.ENCODING_PCM_8BIT -> "8-bit"
    C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> "16-bit"
    C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> "24-bit"
    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> "32-bit"
    C.ENCODING_PCM_FLOAT -> "32-bit float"
    else -> null
}

@OptIn(UnstableApi::class)
private fun extractAudioTrackStreamInfo(tracks: Tracks): AudioTrackStreamInfo? {
    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    if (audioGroups.isEmpty()) return null

    var selectedFormat: Format? = null
    for (group in audioGroups) {
        for (i in 0 until group.length) {
            if (group.isTrackSelected(i)) {
                selectedFormat = group.getTrackFormat(i)
                break
            }
        }
        if (selectedFormat != null) break
    }
    val format = selectedFormat
        ?: audioGroups.firstOrNull()?.takeIf { it.length > 0 }?.getTrackFormat(0)
        ?: return null

    val codecFormat = formatAudioCodecName(
        mimeType = format.sampleMimeType ?: format.containerMimeType,
        codecs = format.codecs,
    )
    val channels = formatChannels(format.channelCount)
    val bitDepth = formatBitDepthFromPcmEncoding(format.pcmEncoding)
    val sampleRate = format.sampleRate.takeIf { it != Format.NO_VALUE && it > 0 }
        ?.let { String.format(Locale.US, "%.1f kHz", it / 1000.0) }
    val bitrate = format.bitrate.takeIf { it != Format.NO_VALUE && it > 0 }
        ?.let { "${it / 1000} kbps" }

    return AudioTrackStreamInfo(
        codecFormat = codecFormat,
        channels = channels,
        bitDepth = bitDepth,
        sampleRate = sampleRate,
        bitrate = bitrate,
    )
}

private val audioDetailsCache = LruCache<String, EmbeddedAudioDetails>(8)

private fun decodeFullQualityBitmap(bytes: ByteArray, maxTextureDimension: Int = 2048): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxTextureDimension ||
        bounds.outHeight / sampleSize > maxTextureDimension
    ) {
        sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
    return if (decoded.width > maxTextureDimension || decoded.height > maxTextureDimension) {
        val scale = maxTextureDimension.toFloat() / maxOf(decoded.width, decoded.height)
        val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
        val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
        decoded.scale(targetW, targetH).also {
            if (it != decoded) decoded.recycle()
        }
    } else {
        decoded
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@OptIn(UnstableApi::class)
@Composable
fun AudioArtworkStage(
    player: Player?,
    mediaUri: Uri?,
    fallbackTitle: String,
    audioDecoderMode: DecoderMode,
    onSetAudioDecoderMode: (DecoderMode) -> Unit,
    onNavigateUp: () -> Unit,
    onPlayInBackground: () -> Unit,
    modifier: Modifier = Modifier,
    pictureInPictureState: PictureInPictureState? = null,
    isInPictureInPicture: Boolean = false,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val isInPip = isInPictureInPicture

    val appIconBitmap: ImageBitmap? = remember(context) {
        runCatching {
            val drawable = context.packageManager.getApplicationIcon(context.applicationInfo)
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                drawable.bitmap.asImageBitmap()
            } else {
                val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 192
                val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 192
                val bmp = createBitmap(width, height)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bmp.asImageBitmap()
            }
        }.getOrNull()
    }

    val cacheKey = mediaUri?.toString()
    val currentCacheKey by rememberUpdatedState(cacheKey)

    var details by remember(cacheKey) {
        mutableStateOf(
            cacheKey?.let { audioDetailsCache.get(it) }
                ?: EmbeddedAudioDetails(
                    artwork = null,
                    title = null,
                    artist = null,
                    album = null,
                    albumArtist = null,
                    composer = null,
                    genre = null,
                    year = null,
                    mimeType = null,
                    codecFormat = null,
                    channels = null,
                    bitrate = null,
                    sampleRate = null,
                    bitDepth = null,
                    rawLyrics = null,
                ),
        )
    }
    val latestDetails by rememberUpdatedState(details)

    var isMetadataResolved by remember(cacheKey) {
        mutableStateOf(
            cacheKey != null && !audioDetailsCache.get(cacheKey)?.title.isNullOrBlank(),
        )
    }
    var showLyrics by remember(cacheKey) { mutableStateOf(false) }

    var isPlaying by remember(player) { mutableStateOf(player?.isPlaying == true) }
    var positionMs by remember(player) {
        mutableLongStateOf(player?.currentPosition?.coerceAtLeast(0L) ?: 0L)
    }
    var durationMs by remember(player) {
        mutableLongStateOf(player?.duration?.coerceAtLeast(0L) ?: 0L)
    }
    var hasPrevious by remember(player) { mutableStateOf(player?.hasPreviousMediaItem() == true) }
    var hasNext by remember(player) { mutableStateOf(player?.hasNextMediaItem() == true) }
    var shuffleEnabled by remember(player) { mutableStateOf(player?.shuffleModeEnabled == true) }
    var repeatMode by remember(player) { mutableIntStateOf(player?.repeatMode ?: Player.REPEAT_MODE_OFF) }
    var playbackSpeed by remember(player) {
        mutableFloatStateOf(player?.playbackParameters?.speed ?: 1.0f)
    }
    var currentQueueIndex by remember(player) {
        mutableIntStateOf(player?.currentMediaItemIndex ?: 0)
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    var showInfoSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showDecoderSheet by remember { mutableStateOf(false) }

    fun updateDetailsForKey(targetKey: String?, transform: (EmbeddedAudioDetails) -> EmbeddedAudioDetails) {
        if (targetKey == null || targetKey != currentCacheKey) return
        val updated = transform(latestDetails)
        if (updated != latestDetails) {
            details = updated
            audioDetailsCache.put(targetKey, updated)
        }
    }

    DisposableEffect(player, cacheKey) {
        val p = player ?: return@DisposableEffect onDispose {}
        val targetKey = cacheKey ?: return@DisposableEffect onDispose {}

        fun isPlayerOnTargetKey(): Boolean =
            p.currentMediaItem?.localConfiguration?.uri?.toString() == targetKey

        fun applyMediaMetadata(mediaMetadata: MediaMetadata) {
            val bytes = mediaMetadata.artworkData
            val extraLyrics = mediaMetadata.extras?.getString("lyrics")
                ?: mediaMetadata.extras?.getString("LYRICS")
            val decoded = if (bytes != null && latestDetails.artwork == null) {
                decodeFullQualityBitmap(bytes)
            } else {
                null
            }

            val tagTitle = mediaMetadata.title?.toString().takeIfEmbeddedTag(fallbackTitle)
            updateDetailsForKey(targetKey) { current ->
                var next = current
                if (decoded != null && next.artwork == null) {
                    next = next.copy(
                        artwork = decoded,
                        title = next.title ?: tagTitle,
                        artist = next.artist ?: mediaMetadata.artist?.toString(),
                        album = next.album ?: mediaMetadata.albumTitle?.toString(),
                        composer = next.composer ?: mediaMetadata.composer?.toString(),
                    )
                } else {
                    if (next.title == null && tagTitle != null) {
                        next = next.copy(title = tagTitle)
                    }
                    if (next.artist == null && mediaMetadata.artist != null) {
                        next = next.copy(artist = mediaMetadata.artist?.toString())
                    }
                    if (next.album == null && mediaMetadata.albumTitle != null) {
                        next = next.copy(album = mediaMetadata.albumTitle?.toString())
                    }
                    if (next.composer == null && mediaMetadata.composer != null) {
                        next = next.copy(composer = mediaMetadata.composer?.toString())
                    }
                }
                if (!extraLyrics.isNullOrBlank() && next.rawLyrics == null) {
                    next = next.copy(rawLyrics = extraLyrics)
                }
                if (!next.title.isNullOrBlank()) {
                    isMetadataResolved = true
                }
                next
            }
        }

        fun applyTrackInfo(tracks: Tracks) {
            val extractedLyrics = extractLyricsFromTracks(tracks)
            val streamInfo = extractAudioTrackStreamInfo(tracks)
            val trackArtworkBytes = if (latestDetails.artwork == null) {
                extractArtworkBytesFromTracks(tracks)
            } else {
                null
            }
            val decodedTrackArt = trackArtworkBytes?.let { decodeFullQualityBitmap(it) }

            if (extractedLyrics != null || streamInfo != null || decodedTrackArt != null) {
                updateDetailsForKey(targetKey) { current ->
                    current.copy(
                        artwork = current.artwork ?: decodedTrackArt,
                        codecFormat = streamInfo?.codecFormat ?: current.codecFormat,
                        channels = streamInfo?.channels ?: current.channels,
                        bitDepth = streamInfo?.bitDepth ?: current.bitDepth,
                        sampleRate = streamInfo?.sampleRate ?: current.sampleRate,
                        bitrate = streamInfo?.bitrate ?: current.bitrate,
                        rawLyrics = current.rawLyrics ?: extractedLyrics,
                    )
                }
            }
        }

        if (isPlayerOnTargetKey()) {
            applyTrackInfo(p.currentTracks)
            applyMediaMetadata(p.mediaMetadata)
        }

        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (!isPlayerOnTargetKey()) return
                applyTrackInfo(p.currentTracks)
                applyMediaMetadata(p.mediaMetadata)
            }

            override fun onMetadata(metadata: Metadata) {
                if (!isPlayerOnTargetKey()) return
                val extractedLyrics = extractLyricsFromMetadata(metadata)
                val artBytes = if (latestDetails.artwork == null) {
                    extractArtworkBytesFromMetadata(metadata)
                } else {
                    null
                }
                val decodedArt = artBytes?.let { decodeFullQualityBitmap(it) }
                if (extractedLyrics != null || decodedArt != null) {
                    updateDetailsForKey(targetKey) { current ->
                        current.copy(
                            artwork = current.artwork ?: decodedArt,
                            rawLyrics = current.rawLyrics ?: extractedLyrics,
                        )
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (!isPlayerOnTargetKey()) return
                applyTrackInfo(tracks)
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                if (!isPlayerOnTargetKey()) return
                applyMediaMetadata(mediaMetadata)
            }
        }
        p.addListener(listener)
        onDispose { p.removeListener(listener) }
    }

    LaunchedEffect(player) {
        while (player != null) {
            isPlaying = player.isPlaying
            hasPrevious = player.hasPreviousMediaItem()
            hasNext = player.hasNextMediaItem()
            shuffleEnabled = player.shuffleModeEnabled
            repeatMode = player.repeatMode
            playbackSpeed = player.playbackParameters.speed
            currentQueueIndex = player.currentMediaItemIndex
            val dur = player.duration.coerceAtLeast(0L)
            durationMs = dur
            if (!isScrubbing) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
            }
            delay(200.milliseconds)
        }
    }

    LaunchedEffect(cacheKey, player) {
        if (mediaUri == null || cacheKey == null) {
            isMetadataResolved = true
            return@LaunchedEffect
        }
        audioDetailsCache.get(cacheKey)?.let { cached ->
            details = cached
            if (!cached.title.isNullOrBlank() && cached.artwork != null && cached.rawLyrics != null && cached.codecFormat != null) {
                isMetadataResolved = true
                return@LaunchedEffect
            }
        }

        val activePlayer = player?.takeIf {
            it.currentMediaItem?.localConfiguration?.uri?.toString() == cacheKey
        }
        val playerArtworkSnapshot = activePlayer?.mediaMetadata?.artworkData
            ?: activePlayer?.let { extractArtworkBytesFromTracks(it.currentTracks) }
        val playerTitleSnapshot = activePlayer?.mediaMetadata?.title?.toString()
            .takeIfEmbeddedTag(fallbackTitle)
        val playerArtistSnapshot = activePlayer?.mediaMetadata?.artist?.toString()
        val playerAlbumSnapshot = activePlayer?.mediaMetadata?.albumTitle?.toString()
        val playerComposerSnapshot = activePlayer?.mediaMetadata?.composer?.toString()
        val trackLyricsSnapshot = activePlayer?.let { extractLyricsFromTracks(it.currentTracks) }
        val trackStreamSnapshot = activePlayer?.let { extractAudioTrackStreamInfo(it.currentTracks) }

        val loaded = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                var dataSourceSet = false
                when (mediaUri.scheme?.lowercase()) {
                    null, "file" -> {
                        val path = mediaUri.path ?: mediaUri.toString()
                        if (File(path).exists()) {
                            retriever.setDataSource(path)
                            dataSourceSet = true
                        }
                    }
                }
                if (!dataSourceSet) {
                    val pfd = runCatching {
                        context.contentResolver.openFileDescriptor(mediaUri, "r")
                    }.getOrNull()
                    if (pfd != null) {
                        pfd.use { retriever.setDataSource(it.fileDescriptor) }
                        dataSourceSet = true
                    }
                }
                if (!dataSourceSet) {
                    retriever.setDataSource(context, mediaUri)
                }

                val bytes = retriever.embeddedPicture ?: playerArtworkSnapshot
                val bmp = bytes?.let { decodeFullQualityBitmap(it) }
                val rawBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull()
                    ?.let { "${it / 1000} kbps" }
                val rawSampleRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                        ?.toLongOrNull()
                        ?.let { String.format(Locale.US, "%.1f kHz", it / 1000.0) }
                } else {
                    null
                }
                val rawMimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                val retrieverCodec = formatAudioCodecName(mimeType = rawMimeType)

                EmbeddedAudioDetails(
                    artwork = bmp,
                    title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                        ?: playerTitleSnapshot,
                    artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?: playerArtistSnapshot,
                    album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        ?: playerAlbumSnapshot,
                    albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                    composer = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
                        ?: playerComposerSnapshot,
                    genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE),
                    year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR),
                    mimeType = rawMimeType,
                    codecFormat = trackStreamSnapshot?.codecFormat ?: retrieverCodec,
                    channels = trackStreamSnapshot?.channels,
                    bitrate = rawBitrate ?: trackStreamSnapshot?.bitrate,
                    sampleRate = rawSampleRate ?: trackStreamSnapshot?.sampleRate,
                    bitDepth = trackStreamSnapshot?.bitDepth,
                    rawLyrics = trackLyricsSnapshot,
                )
            } catch (_: Exception) {
                val fallbackBmp = playerArtworkSnapshot?.let { decodeFullQualityBitmap(it) }
                EmbeddedAudioDetails(
                    artwork = fallbackBmp,
                    title = playerTitleSnapshot,
                    artist = playerArtistSnapshot,
                    album = playerAlbumSnapshot,
                    albumArtist = null,
                    composer = playerComposerSnapshot,
                    genre = null,
                    year = null,
                    mimeType = null,
                    codecFormat = trackStreamSnapshot?.codecFormat,
                    channels = trackStreamSnapshot?.channels,
                    bitrate = trackStreamSnapshot?.bitrate,
                    sampleRate = trackStreamSnapshot?.sampleRate,
                    bitDepth = trackStreamSnapshot?.bitDepth,
                    rawLyrics = trackLyricsSnapshot,
                )
            } finally {
                runCatching { retriever.release() }
            }
        }

        if (cacheKey == currentCacheKey) {
            val merged = loaded.copy(
                artwork = latestDetails.artwork ?: loaded.artwork,
                title = loaded.title ?: latestDetails.title,
                artist = loaded.artist ?: latestDetails.artist,
                album = loaded.album ?: latestDetails.album,
                composer = loaded.composer ?: latestDetails.composer,
                mimeType = loaded.mimeType ?: latestDetails.mimeType,
                codecFormat = latestDetails.codecFormat ?: loaded.codecFormat,
                channels = latestDetails.channels ?: loaded.channels,
                bitrate = latestDetails.bitrate ?: loaded.bitrate,
                sampleRate = latestDetails.sampleRate ?: loaded.sampleRate,
                bitDepth = latestDetails.bitDepth ?: loaded.bitDepth,
                rawLyrics = latestDetails.rawLyrics ?: loaded.rawLyrics,
            )
            details = merged
            isMetadataResolved = true
            audioDetailsCache.put(cacheKey, merged)
        }
    }

    val imageBitmap = remember(details.artwork) {
        details.artwork?.also { it.prepareToDraw() }?.asImageBitmap()
    }
    val resolvedTitle = details.title?.takeIf { it.isNotBlank() }
        ?: if (isMetadataResolved) fallbackTitle else ""
    val parsedLyrics = remember(details.rawLyrics) { parseEmbeddedLyrics(details.rawLyrics) }
    val lyricsChipAlpha by animateFloatAsState(
        targetValue = if (parsedLyrics != null) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "lyrics_chip_alpha",
    )

    if (isInPip) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures { }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (appIconBitmap != null) {
                Image(
                    bitmap = appIconBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp)),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(64.dp),
                )
            }
        }
        return
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF101216))
            .pointerInput(Unit) {
                detectTapGestures { }
            },
    ) {
        // 1. Blurred ambient backdrop extracted from cover art
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(radius = 52.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.62f),
                                Color.Black.copy(alpha = 0.36f),
                                Color.Black.copy(alpha = 0.84f),
                            ),
                        ),
                    ),
            )
        }

        // 2. Top bar: Back | Info (i), Queue, Audio Decoder, PiP, Background Play
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout),
                )
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onNavigateUp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { showInfoSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Media info",
                        tint = Color.White,
                    )
                }
                IconButton(onClick = { showQueueSheet = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = "Queue",
                        tint = Color.White,
                    )
                }
                IconButton(onClick = { showDecoderSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = "Audio decoder",
                        tint = Color.White,
                    )
                }
                val pipSupported = pictureInPictureState?.isPipSupported
                    ?: activity?.isPipFeatureSupported
                    ?: false
                if (pipSupported) {
                    IconButton(
                        onClick = {
                            pictureInPictureState?.let {
                                if (!it.hasPipPermission) {
                                    Toast.makeText(
                                        context,
                                        R.string.enable_pip_from_settings,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    it.openPictureInPictureSettings()
                                } else {
                                    it.enterPictureInPictureMode()
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Picture in picture",
                            tint = Color.White,
                        )
                    }
                }
                FilledTonalIconButton(
                    onClick = onPlayInBackground,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = "Play in background",
                    )
                }
            }
        }

        // 3. Centerpiece sharp 1:1 album cover / synced lyrics card + track metadata
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 36.dp)
                .padding(bottom = 110.dp)
                .widthIn(max = 300.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .onGloballyPositioned { coordinates ->
                        val rect = coordinates.boundsInWindow().toAndroidRectF().toRect()
                        if (rect.width() > 0 && rect.height() > 0) {
                            pictureInPictureState?.setVideoViewRect(rect)
                        }
                    }
                    .then(
                        if (parsedLyrics != null) {
                            Modifier.clickable { showLyrics = !showLyrics }
                        } else {
                            Modifier
                        },
                    ),
                shape = RoundedCornerShape(22.dp),
                shadowElevation = if (imageBitmap != null || isMetadataResolved) 16.dp else 0.dp,
                color = if (showLyrics && parsedLyrics != null) {
                    Color.Black.copy(alpha = 0.56f)
                } else if (imageBitmap != null || isMetadataResolved) {
                    Color.White.copy(alpha = 0.08f)
                } else {
                    Color.Transparent
                },
            ) {
                Crossfade(
                    targetState = showLyrics && parsedLyrics != null,
                    animationSpec = tween(durationMillis = 220),
                    label = "artwork_lyrics_crossfade",
                ) { displayingLyrics ->
                    if (displayingLyrics && parsedLyrics != null) {
                        val activeIndex = remember(parsedLyrics, positionMs) {
                            if (!parsedLyrics.isSynced) {
                                -1
                            } else {
                                parsedLyrics.lines.indexOfLast { line ->
                                    (line.timeMs ?: Long.MAX_VALUE) <= positionMs
                                }
                            }
                        }
                        val listState = rememberLazyListState()

                        LaunchedEffect(activeIndex) {
                            if (parsedLyrics.isSynced && activeIndex >= 0) {
                                val target = (activeIndex - 2).coerceAtLeast(0)
                                listState.animateScrollToItem(target)
                            }
                        }

                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(parsedLyrics.lines.size) { index ->
                                val line = parsedLyrics.lines[index]
                                val isActive = parsedLyrics.isSynced && index == activeIndex
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        lineHeight = 22.sp,
                                    ),
                                    fontWeight = if (isActive || !parsedLyrics.isSynced) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    color = when {
                                        !parsedLyrics.isSynced -> Color.White.copy(alpha = 0.92f)
                                        isActive -> Color.White
                                        index < activeIndex -> Color.White.copy(alpha = 0.42f)
                                        else -> Color.White.copy(alpha = 0.58f)
                                    },
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (line.timeMs != null) {
                                                Modifier.clickable {
                                                    player?.seekTo(line.timeMs)
                                                    positionMs = line.timeMs
                                                }
                                            } else {
                                                Modifier
                                            },
                                        ),
                                )
                            }
                        }
                    } else if (imageBitmap != null) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(22.dp)),
                        )
                    } else {
                        AnimatedVisibility(
                            visible = isMetadataResolved,
                            enter = fadeIn(animationSpec = tween(durationMillis = 180)),
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Album,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.size(96.dp),
                                )
                            }
                        }
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = resolvedTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                val subtitle = listOfNotNull(
                    details.artist?.takeIf { it.isNotBlank() },
                    details.album?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (showLyrics) {
                        Color.White.copy(alpha = 0.28f)
                    } else {
                        Color.White.copy(alpha = 0.14f)
                    },
                    modifier = Modifier
                        .alpha(lyricsChipAlpha)
                        .clip(RoundedCornerShape(50))
                        .then(
                            if (parsedLyrics != null) {
                                Modifier.clickable { showLyrics = !showLyrics }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (showLyrics) "Cover Art" else "Lyrics",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }
        }

        // 4. Bottom progress slider, speed chip, and transport controls (Shuffle, Prev, Play/Pause, Next, Repeat)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = { showSpeedSheet = true },
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.14f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fx", playbackSpeed),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }

            val currentFraction = if (isScrubbing) {
                scrubFraction
            } else if (durationMs > 0L) {
                (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            Slider(
                value = currentFraction,
                onValueChange = { fraction ->
                    isScrubbing = true
                    scrubFraction = fraction
                },
                onValueChangeFinished = {
                    if (durationMs > 0L) {
                        val targetMs = (scrubFraction * durationMs).toLong()
                        player?.seekTo(targetMs)
                        positionMs = targetMs
                    }
                    isScrubbing = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val shownPosMs = if (isScrubbing && durationMs > 0L) {
                    (scrubFraction * durationMs).toLong()
                } else {
                    positionMs
                }
                Text(
                    text = Utils.formatDurationMillis(shownPosMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
                Text(
                    text = Utils.formatDurationMillis(durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Shuffle
                IconButton(
                    onClick = {
                        val p = player ?: return@IconButton
                        p.shuffleModeEnabled = !p.shuffleModeEnabled
                        shuffleEnabled = p.shuffleModeEnabled
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (shuffleEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.White.copy(alpha = 0.55f)
                        },
                        modifier = Modifier.size(24.dp),
                    )
                }

                // Previous
                IconButton(
                    onClick = { player?.seekToPrevious() },
                    enabled = hasPrevious,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        tint = if (hasPrevious) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(32.dp),
                    )
                }

                // Play / Pause
                FilledTonalIconButton(
                    onClick = {
                        val p = player ?: return@FilledTonalIconButton
                        if (p.isPlaying) p.pause() else p.play()
                    },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                    ),
                    modifier = Modifier.size(64.dp),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(34.dp),
                    )
                }

                // Next
                IconButton(
                    onClick = { player?.seekToNext() },
                    enabled = hasNext,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(32.dp),
                    )
                }

                // Repeat (Off -> All -> One)
                IconButton(
                    onClick = {
                        val p = player ?: return@IconButton
                        val nextRepeat = when (p.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                        p.repeatMode = nextRepeat
                        repeatMode = nextRepeat
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = if (repeatMode == Player.REPEAT_MODE_ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = "Repeat",
                        tint = if (repeatMode != Player.REPEAT_MODE_OFF) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.White.copy(alpha = 0.55f)
                        },
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }

    // --- Metadata Info Sheet (i) ---
    if (showInfoSheet) {
        val clipboard = LocalClipboard.current
        val coroutineScope = rememberCoroutineScope()
        ModalBottomSheet(onDismissRequest = { showInfoSheet = false }) {
            val generalRows = listOfNotNull(
                "Title" to resolvedTitle,
                details.artist?.takeIf { it.isNotBlank() }?.let { "Artist" to it },
                details.album?.takeIf { it.isNotBlank() }?.let { "Album" to it },
                details.albumArtist?.takeIf { it.isNotBlank() }?.let { "Album Artist" to it },
                details.composer?.takeIf { it.isNotBlank() }?.let { "Composer" to it },
                details.genre?.takeIf { it.isNotBlank() }?.let { "Genre" to it },
                details.year?.takeIf { it.isNotBlank() }?.let { "Year" to it },
                ("Duration" to Utils.formatDurationMillis(durationMs)).takeIf { durationMs > 0L },
            )
            val audioRows = listOfNotNull(
                details.mimeType?.takeIf { it.isNotBlank() }?.let { "Format" to it },
                details.codecFormat?.takeIf { it.isNotBlank() }?.let { "Codec" to it },
                details.channels?.takeIf { it.isNotBlank() }?.let { "Channel(s)" to it },
                details.bitrate?.takeIf { it.isNotBlank() }?.let { "Bitrate" to it },
                details.sampleRate?.takeIf { it.isNotBlank() }?.let { "Sample Rate" to it },
                details.bitDepth?.takeIf { it.isNotBlank() }?.let { "Bit Depth" to it },
            )
            val rawLyricsText = details.rawLyrics?.trim()?.takeIf { it.isNotEmpty() }

            SelectionContainer {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(
                            text = "Audio Metadata",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "General",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    items(generalRows.size) { idx ->
                        val (label, value) = generalRows[idx]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        clipboard.setClipEntry(
                                            ClipEntry(ClipData.newPlainText(label, value)),
                                        )
                                    }
                                    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy $label",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (idx < generalRows.lastIndex) {
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider()
                        }
                    }
                    if (audioRows.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Audio",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        items(audioRows.size) { idx ->
                            val (label, value) = audioRows[idx]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            clipboard.setClipEntry(
                                                ClipEntry(ClipData.newPlainText(label, value)),
                                            )
                                        }
                                        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy $label",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            if (idx < audioRows.lastIndex || rawLyricsText != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider()
                            }
                        }
                    } else if (rawLyricsText != null) {
                        item {
                            HorizontalDivider()
                        }
                    }
                    if (rawLyricsText != null) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Embedded Lyrics",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    TextButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                clipboard.setClipEntry(
                                                    ClipEntry(ClipData.newPlainText("Lyrics", rawLyricsText)),
                                                )
                                            }
                                            Toast.makeText(context, "Lyrics copied", Toast.LENGTH_SHORT).show()
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text(text = "Copy Lyrics")
                                    }
                                }
                                Text(
                                    text = rawLyricsText,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        lineHeight = 20.sp,
                                    ),
                                )
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }

    // --- Playback Speed Sheet ---
    if (showSpeedSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Playback Speed (${String.format(Locale.US, "%.2fx", playbackSpeed)})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Slider(
                    value = playbackSpeed,
                    onValueChange = { newSpeed ->
                        val snapped = (round(newSpeed * 20f) / 20f).coerceIn(0.25f, 8.0f)
                        player?.setPlaybackSpeed(snapped)
                        playbackSpeed = snapped
                    },
                    valueRange = 0.25f..8.0f,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    listOf(0.75f, 1.0f, 1.5f, 2.0f, 4.0f, 8.0f).forEach { preset ->
                        FilterChip(
                            selected = abs(playbackSpeed - preset) < 0.02f,
                            onClick = {
                                player?.setPlaybackSpeed(preset)
                                playbackSpeed = preset
                            },
                            label = {
                                Text(
                                    if (preset % 1.0f == 0f) {
                                        "${preset.toInt()}x"
                                    } else {
                                        "${preset}x"
                                    },
                                )
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // --- Queue Sheet ---
    if (showQueueSheet && player != null) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            val count = player.mediaItemCount
            LazyColumn(
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                item {
                    Text(
                        text = "Queue ($count)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                }
                items(count) { idx ->
                    val item = player.getMediaItemAt(idx)
                    val isCurrent = idx == currentQueueIndex
                    val title = item.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
                        ?: item.localConfiguration?.uri?.lastPathSegment?.substringAfterLast('/')
                        ?: "Track ${idx + 1}"
                    ListItem(
                        headlineContent = {
                            Text(
                                text = title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        },
                        leadingContent = {
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        },
                        modifier = Modifier.clickable {
                            player.seekToDefaultPosition(idx)
                            player.play()
                            showQueueSheet = false
                        },
                    )
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }

    // --- Audio Decoder Sheet ---
    if (showDecoderSheet) {
        val normalizedAudioMode = when (audioDecoderMode) {
            DecoderMode.HW_PLUS -> DecoderMode.HARDWARE
            DecoderMode.AUTO -> DecoderMode.FFMPEG
            else -> audioDecoderMode
        }
        val audioDecoderOptions = remember {
            selectableDecoderModes.filter { it != DecoderMode.HW_PLUS }
        }

        ModalBottomSheet(onDismissRequest = { showDecoderSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.select_decoders),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                audioDecoderOptions.forEach { mode ->
                    val isSelected = mode == normalizedAudioMode
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(mode.labelRes),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = stringResource(mode.descriptionRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        leadingContent = {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                        },
                        trailingContent = {
                            if (isSelected) {
                                Text(
                                    text = "Active",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        },
                        modifier = Modifier.clickable {
                            onSetAudioDecoderMode(mode)
                            showDecoderSheet = false
                        },
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
