package dev.anilbeesetti.nextplayer.feature.player

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Stable
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.common.extensions.getFilenameFromUri
import dev.anilbeesetti.nextplayer.core.common.extensions.getPath
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.domain.GetSortedPlaylistUseCase
import dev.anilbeesetti.nextplayer.core.model.AudioStreamInfo
import dev.anilbeesetti.nextplayer.core.model.LoopMode
import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.model.SubtitleStreamInfo
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.core.model.VideoStreamInfo
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderServiceState
import dev.anilbeesetti.nextplayer.feature.player.state.SubtitleOptionsEvent
import dev.anilbeesetti.nextplayer.feature.player.state.VideoZoomEvent
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class PlayerViewModel(
    private val context: Context,
    private val mediaRepository: MediaRepository,
    private val preferencesRepository: PreferencesRepository,
    private val getSortedPlaylistUseCase: GetSortedPlaylistUseCase,
    @InjectedParam internal var output: Output,
) : MviViewModel<PlayerUiState, PlayerAction>() {

    data class Output(
        val navigateUp: () -> Unit,
        val selectSubtitle: () -> Unit,
        val selectAudio: () -> Unit,
        val playInBackground: () -> Unit,
        val setVideoDecoderMode: (DecoderMode) -> Unit,
        val setAudioDecoderMode: (DecoderMode) -> Unit,
        val tryDecoderFallback: () -> Unit,
    )

    private val stateInternal = MutableStateFlow(
        value = PlayerUiState(
            playerPreferences = preferencesRepository.playerPreferences.value,
        ),
    )
    override val state: StateFlow<PlayerUiState> = stateInternal.asStateFlow()

    private var mediaInfoJob: Job? = null

    init {
        viewModelScope.launch {
            preferencesRepository.playerPreferences.collect { prefs ->
                stateInternal.update { it.copy(playerPreferences = prefs) }
            }
        }
    }

    override fun onAction(action: PlayerAction) {
        when (action) {
            is PlayerAction.NavigateUp -> output.navigateUp()

            is PlayerAction.SelectSubtitle -> output.selectSubtitle()

            is PlayerAction.SelectAudio -> output.selectAudio()

            is PlayerAction.PlayInBackground -> output.playInBackground()

            is PlayerAction.SetVideoDecoderMode -> output.setVideoDecoderMode(action.mode)

            is PlayerAction.SetAudioDecoderMode -> output.setAudioDecoderMode(action.mode)

            is PlayerAction.TryDecoderFallback -> output.tryDecoderFallback()

            is PlayerAction.UpdateDecoderServiceState -> stateInternal.update {
                it.copy(decoderServiceState = action.state)
            }

            is PlayerAction.UpdatePlayWhenReady -> stateInternal.update {
                it.copy(playWhenReady = action.playWhenReady)
            }

            is PlayerAction.UpdatePlayerBrightness -> updatePlayerBrightness(action.value)

            is PlayerAction.UpdateSubtitleOffset -> updateSubtitleOffset(action.y)

            is PlayerAction.SetLoopMode -> setLoopMode(action.loopMode)

            is PlayerAction.ToggleTimeDisplay -> toggleTimeDisplay()

            is PlayerAction.OnVideoZoomEvent -> onVideoZoomEvent(action.event)

            is PlayerAction.OnSubtitleOptionEvent -> onSubtitleOptionEvent(action.event)

            is PlayerAction.LoadMediaInfo -> loadMediaInfo(action.uri)
        }
    }

    private fun loadMediaInfo(uriString: String) {
        if (uriString.isBlank()) return
        val current = stateInternal.value.mediaInfoState
        if (current is MediaInfoUiState.Loaded && current.details.mediaInfo.video.uriString == uriString) {
            return
        }
        mediaInfoJob?.cancel()
        stateInternal.update { it.copy(mediaInfoState = MediaInfoUiState.Loading) }
        mediaInfoJob = viewModelScope.launch {
            val baseInfo = mediaRepository.getMediaInfo(uri = uriString)
                ?: buildFallbackMediaInfo(uriString = uriString)
            if (baseInfo == null) {
                stateInternal.update { it.copy(mediaInfoState = MediaInfoUiState.Error) }
                return@launch
            }
            val details = extractDetailedMetadata(uriString = uriString, mediaInfo = baseInfo)
            stateInternal.update {
                it.copy(mediaInfoState = MediaInfoUiState.Loaded(details = details))
            }
        }
    }

    private suspend fun extractDetailedMetadata(
        uriString: String,
        mediaInfo: MediaInfo,
    ): PlayerMediaDetails = withContext(Dispatchers.IO) {
        val uri = uriString.toUri()
        val resolvedPath = mediaInfo.video.path.takeIf { it.isNotBlank() }
            ?: context.getPath(uri = uri)
            ?: uriString
        val localFile = resolvedPath.takeIf { it.startsWith("/") }?.let(::File)
        val fileSizeBytes = mediaInfo.video.size.takeIf { it > 0L }
            ?: localFile?.takeIf { it.exists() }?.length()
            ?: 0L
        val formattedSize = mediaInfo.video.formattedFileSize.takeIf { it.isNotBlank() }
            ?: if (fileSizeBytes > 0L) Utils.formatFileSize(fileSizeBytes) else ""

        var overallBitrateBps: Long? = null
        var titleTag: String? = null
        var performerTag: String? = null
        var genreTag: String? = null
        var recordedDateTag: String? = null
        var retrieverBitsPerSample: Int? = null

        val retriever = MediaMetadataRetriever()
        try {
            val initialized = when {
                localFile != null && localFile.exists() && localFile.canRead() ->
                    runCatching { retriever.setDataSource(localFile.absolutePath) }.isSuccess
                else -> false
            } || runCatching { retriever.setDataSource(context, uri) }.isSuccess ||
                    runCatching {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use {
                            retriever.setDataSource(it.fileDescriptor)
                        }
                    }.isSuccess

            if (initialized) {
                overallBitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull()
                titleTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim()?.takeIf { it.isNotEmpty() }
                performerTag = (
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                            ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                            ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
                        )?.trim()?.takeIf { it.isNotEmpty() }
                genreTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                    ?.trim()?.takeIf { it.isNotEmpty() }
                recordedDateTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                    ?.trim()?.takeIf { it.isNotEmpty() }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    retrieverBitsPerSample = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 }
                }
            }
        } catch (_: Exception) {
            // Ignore retriever failures on unsupported network/custom URIs
        } finally {
            runCatching { retriever.release() }
        }

        val durationMs = mediaInfo.video.duration
        if ((overallBitrateBps == null || overallBitrateBps <= 0L) &&
            fileSizeBytes > 0L &&
            durationMs > 0L
        ) {
            overallBitrateBps = (fileSizeBytes * 8_000L) / durationMs
        }

        val containerTags = extractContainerTags(uri = uri, localFile = localFile)

        val videoStream = mediaInfo.videoStream
        val aspectRatio = if (videoStream != null && videoStream.frameWidth > 0 && videoStream.frameHeight > 0) {
            formatDisplayAspectRatio(videoStream.frameWidth, videoStream.frameHeight)
        } else {
            null
        }

        val computedAudioBitrates = computeMissingAudioBitrates(
            uri = uri,
            localFile = localFile,
            durationMs = durationMs,
            existingBitRates = mediaInfo.audioStreams.map { it.bitRate },
        )

        val audioDetails = mediaInfo.audioStreams.mapIndexed { index, stream ->
            val bitDepth = inferBitDepth(
                sampleFormat = stream.sampleFormat,
                fallbackBits = if (index == 0) retrieverBitsPerSample else null,
            )
            val effectiveBitRate = stream.bitRate.takeIf { it > 0L }
                ?: computedAudioBitrates[index]
                ?: 0L
            AudioTrackDetails(
                index = index + 1,
                title = stream.title,
                format = stream.codecName.uppercase(Locale.ROOT),
                samplingRate = stream.sampleRate.takeIf { it > 0 }?.let { "$it Hz" },
                bitDepth = bitDepth,
                bitRate = Utils.formatBitrate(effectiveBitRate),
                channels = stream.channelLayout?.takeIf { it.isNotBlank() }
                    ?: stream.channels.takeIf { it > 0 }?.toString(),
                language = Utils.formatLanguage(stream.language),
            )
        }

        PlayerMediaDetails(
            mediaInfo = mediaInfo,
            completeName = resolvedPath,
            fileSize = formattedSize.takeIf { it.isNotBlank() },
            duration = mediaInfo.video.formattedDuration.takeIf { it.isNotBlank() },
            overallBitRate = overallBitrateBps?.let { Utils.formatBitrate(it) },
            frameRate = videoStream?.frameRate?.takeIf { it > 0.0 }?.let(::formatFrameRate),
            title = containerTags.title ?: titleTag ?: videoStream?.title?.takeIf { it.isNotBlank() },
            performer = containerTags.performer ?: performerTag,
            genre = containerTags.genre ?: genreTag,
            description = containerTags.description,
            comment = containerTags.comment,
            recordedDate = containerTags.recordedDate ?: recordedDateTag,
            videoFormat = videoStream?.codecName?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT),
            videoWidth = videoStream?.frameWidth?.takeIf { it > 0 }?.let { "$it pixels" },
            videoHeight = videoStream?.frameHeight?.takeIf { it > 0 }?.let { "$it pixels" },
            displayAspectRatio = aspectRatio,
            audioTracks = audioDetails,
        )
    }

    /**
     * Resolves per-audio-track average bitrates (in bps) when container headers omit `bit_rate`
     * (common in MKV/WebM files muxed with Opus/AAC):
     * 1. Checks `MediaFormat.KEY_BIT_RATE` via `MediaExtractor`.
     * 2. Falls back to summing demuxed audio packet sizes divided by duration (no decoding).
     */
    private fun computeMissingAudioBitrates(
        uri: Uri,
        localFile: File?,
        durationMs: Long,
        existingBitRates: List<Long>,
    ): Map<Int, Long> {
        if (existingBitRates.all { it > 0L } || durationMs <= 0L) return emptyMap()

        val extractor = MediaExtractor()
        return try {
            val initialized = when {
                localFile != null && localFile.exists() && localFile.canRead() ->
                    runCatching { extractor.setDataSource(localFile.absolutePath) }.isSuccess
                else -> false
            } || runCatching { extractor.setDataSource(context, uri, null) }.isSuccess

            if (!initialized) return emptyMap()

            val audioTrackIndices = mutableListOf<Int>()
            val resolved = mutableMapOf<Int, Long>()

            for (trackIndex in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(trackIndex)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    val audioOrdinal = audioTrackIndices.size
                    audioTrackIndices.add(trackIndex)

                    if (existingBitRates.getOrElse(audioOrdinal) { 0L } <= 0L) {
                        if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            val fmtBitrate = format.getInteger(MediaFormat.KEY_BIT_RATE).toLong()
                            if (fmtBitrate > 0L) {
                                resolved[audioOrdinal] = fmtBitrate
                            }
                        }
                    }
                }
            }

            // For any audio track still missing a bitrate, sum demuxed packet sizes (no decoding)
            val unresolvedOrdinals = audioTrackIndices.indices.filter { ordinal ->
                existingBitRates.getOrElse(ordinal) { 0L } <= 0L && !resolved.containsKey(ordinal)
            }
            if (unresolvedOrdinals.isNotEmpty()) {
                val trackToOrdinal = unresolvedOrdinals.associateBy { audioTrackIndices[it] }
                val byteTotals = LongArray(audioTrackIndices.size)
                for (trackIndex in trackToOrdinal.keys) {
                    extractor.selectTrack(trackIndex)
                }
                while (true) {
                    val sampleTrack = extractor.sampleTrackIndex
                    if (sampleTrack < 0) break
                    val sampleSize = extractor.sampleSize
                    if (sampleSize > 0) {
                        val ordinal = trackToOrdinal[sampleTrack]
                        if (ordinal != null) {
                            byteTotals[ordinal] += sampleSize.toLong()
                        }
                    }
                    if (!extractor.advance()) break
                }
                for (ordinal in unresolvedOrdinals) {
                    val totalBytes = byteTotals[ordinal]
                    if (totalBytes > 0L) {
                        resolved[ordinal] = (totalBytes * 8_000L) / durationMs
                    }
                }
            }

            resolved
        } catch (_: Exception) {
            emptyMap()
        } finally {
            runCatching { extractor.release() }
        }
    }

    private data class ContainerMetadataTags(
        val title: String? = null,
        val performer: String? = null,
        val genre: String? = null,
        val description: String? = null,
        val comment: String? = null,
        val recordedDate: String? = null,
    )

    /**
     * Scans MP4/MOV ilst atoms (seeking directly to `moov` on local files) and Matroska/WebM EBML
     * Segment Info Title (0x7B 0xA9) and SimpleTags in the header and trailer of local/SAF files.
     */
    private fun extractContainerTags(uri: Uri, localFile: File?): ContainerMetadataTags {
        val chunks = mutableListOf<ByteArray>()
        val windowSize = 2 * 1024 * 1024 // 2 MB head + 2 MB tail

        if (localFile != null && localFile.exists() && localFile.canRead()) {
            runCatching {
                val len = localFile.length()
                extractMp4MoovBox(localFile)?.let { chunks.add(it) }

                val headSize = minOf(len, windowSize.toLong()).toInt()
                val head = ByteArray(headSize)
                localFile.inputStream().use { readFully(it, head) }
                chunks.add(head)

                if (len > windowSize.toLong()) {
                    val tailSize = minOf(len - windowSize.toLong(), windowSize.toLong()).toInt()
                    val tail = ByteArray(tailSize)
                    localFile.inputStream().use { input ->
                        skipFully(input, len - tailSize.toLong())
                        readFully(input, tail)
                    }
                    chunks.add(tail)
                }
            }
        } else {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val head = ByteArray(windowSize)
                    val headRead = readFully(input, head)
                    if (headRead > 0) chunks.add(head.copyOf(headRead))

                    val tailRing = ByteArray(windowSize)
                    var totalExtra = 0L
                    var ringPos = 0
                    val scratch = ByteArray(65_536)
                    while (true) {
                        val n = input.read(scratch)
                        if (n <= 0) break
                        for (i in 0 until n) {
                            tailRing[ringPos] = scratch[i]
                            ringPos = (ringPos + 1) % windowSize
                        }
                        totalExtra += n
                    }
                    if (totalExtra > 0L) {
                        val tailSize = minOf(totalExtra, windowSize.toLong()).toInt()
                        val orderedTail = ByteArray(tailSize)
                        val startPos = if (totalExtra >= windowSize) ringPos else 0
                        for (i in 0 until tailSize) {
                            orderedTail[i] = tailRing[(startPos + i) % windowSize]
                        }
                        chunks.add(orderedTail)
                    }
                }
            }
        }

        if (chunks.isEmpty()) return ContainerMetadataTags()

        var title: String? = null
        var performer: String? = null
        var genre: String? = null
        var description: String? = null
        var comment: String? = null
        var recordedDate: String? = null

        for (bytes in chunks) {
            if (bytes.isEmpty()) continue

            // --- MP4 / M4V / MOV ilst / udta atoms ---
            if (title == null) {
                title = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'n'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte()))
                    ?: findMp4AtomText(bytes, "titl".toByteArray(StandardCharsets.ISO_8859_1))
            }
            if (performer == null) {
                performer = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'A'.code.toByte(), 'R'.code.toByte(), 'T'.code.toByte()))
                    ?: findMp4AtomText(bytes, "aART".toByteArray(StandardCharsets.ISO_8859_1))
            }
            if (genre == null) {
                genre = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'g'.code.toByte(), 'e'.code.toByte(), 'n'.code.toByte()))
            }
            if (description == null) {
                description = findMp4AtomText(bytes, "ldes".toByteArray(StandardCharsets.ISO_8859_1))
                    ?: findMp4AtomText(bytes, "desc".toByteArray(StandardCharsets.ISO_8859_1))
            }
            if (comment == null) {
                comment = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'c'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte()))
            }
            if (recordedDate == null) {
                recordedDate = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'd'.code.toByte(), 'a'.code.toByte(), 'y'.code.toByte()))
            }

            // --- Matroska / WebM EBML Segment Info Title (0x7B 0xA9) & SimpleTags ---
            if (title == null) {
                title = findMkvSegmentInfoTitle(bytes) ?: findMkvSimpleTag(bytes, listOf("TITLE"))
            }
            if (performer == null) performer = findMkvSimpleTag(bytes, listOf("ARTIST", "PERFORMER", "ALBUM_ARTIST"))
            if (genre == null) genre = findMkvSimpleTag(bytes, listOf("GENRE"))
            if (description == null) description = findMkvSimpleTag(bytes, listOf("DESCRIPTION", "SYNOPSIS", "SUMMARY"))
            if (comment == null) comment = findMkvSimpleTag(bytes, listOf("COMMENT"))
            if (recordedDate == null) recordedDate = findMkvSimpleTag(bytes, listOf("DATE_RECORDED", "DATE_RELEASED", "DATE"))
        }

        return ContainerMetadataTags(
            title = title,
            performer = performer,
            genre = genre,
            description = description,
            comment = comment,
            recordedDate = recordedDate,
        )
    }

    /**
     * Walks top-level MP4 boxes to locate and read the `moov` box (up to 8 MB) regardless of
     * where it sits in a large file.
     */
    private fun extractMp4MoovBox(file: File): ByteArray? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val fileLen = raf.length()
            var pos = 0L
            val header = ByteArray(16)
            while (pos + 8 <= fileLen) {
                raf.seek(pos)
                if (raf.read(header, 0, 8) < 8) break
                var boxSize = readIntBE(header, 0).toLong() and 0xFFFFFFFFL
                val boxType = String(header, 4, 4, StandardCharsets.ISO_8859_1)
                var headerLen = 8L
                if (boxSize == 1L) {
                    if (raf.read(header, 8, 8) < 8) break
                    boxSize = ((readIntBE(header, 8).toLong() and 0xFFFFFFFFL) shl 32) or
                            (readIntBE(header, 12).toLong() and 0xFFFFFFFFL)
                    headerLen = 16L
                } else if (boxSize == 0L) {
                    boxSize = fileLen - pos
                }
                if (boxSize < headerLen || pos + boxSize > fileLen) break
                if (boxType == "moov") {
                    val readLen = minOf(boxSize, 8L * 1024L * 1024L).toInt()
                    val moovBytes = ByteArray(readLen)
                    raf.seek(pos)
                    raf.readFully(moovBytes)
                    return@use moovBytes
                }
                pos += boxSize
            }
            null
        }
    }.getOrNull()

    private fun findMp4AtomText(bytes: ByteArray, atomFourCC: ByteArray): String? {
        var searchFrom = 0
        while (searchFrom < bytes.size - 24) {
            val idx = indexOfBytes(bytes, atomFourCC, searchFrom, bytes.size)
            if (idx < 4) return null
            searchFrom = idx + 4

            val outerSize = readIntBE(bytes, idx - 4)
            val searchLimit = if (outerSize >= 24 && idx - 4 + outerSize <= bytes.size) {
                idx - 4 + outerSize
            } else {
                minOf(bytes.size, idx + 4096)
            }

            val dataTagIdx = indexOfBytes(
                bytes,
                "data".toByteArray(StandardCharsets.ISO_8859_1),
                idx + 4,
                searchLimit,
            )
            if (dataTagIdx >= 4 && dataTagIdx + 12 < bytes.size) {
                val dataAtomSize = readIntBE(bytes, dataTagIdx - 4)
                val typeIndicator = readIntBE(bytes, dataTagIdx + 4)
                val textStart = dataTagIdx + 12
                val textLen = dataAtomSize - 16
                if (textLen in 1..16_384 && textStart + textLen <= bytes.size) {
                    val charset = if (typeIndicator == 2) StandardCharsets.UTF_16BE else StandardCharsets.UTF_8
                    val value = String(bytes, textStart, textLen, charset).trim('\u0000', ' ', '\n', '\r', '\t')
                    if (value.isNotEmpty()) return value
                }
            }
        }
        return null
    }

    /**
     * Reads Matroska `Segment -> Info -> Title` (EBML ID 0x7B 0xA9), where FFmpeg and yt-dlp
     * store the container-level `title` metadata instead of `Tags -> SimpleTag`.
     */
    private fun findMkvSegmentInfoTitle(bytes: ByteArray): String? {
        var pos = 0
        while (pos < bytes.size - 4) {
            if (bytes[pos] == 0x7B.toByte() && bytes[pos + 1] == 0xA9.toByte()) {
                val vint = readEbmlVintLength(bytes, pos + 2)
                if (vint != null) {
                    val (len, vintWidth) = vint
                    val start = pos + 2 + vintWidth
                    if (len in 1..4096 && start + len <= bytes.size) {
                        val candidate = String(bytes, start, len, StandardCharsets.UTF_8)
                            .trim('\u0000', ' ', '\n', '\r', '\t')
                        if (candidate.isNotEmpty() &&
                            candidate.none { it.code < 0x20 && it != '\n' && it != '\r' && it != '\t' }
                        ) {
                            return candidate
                        }
                    }
                }
            }
            pos++
        }
        return null
    }

    /**
     * Parses Matroska `SimpleTag` (0x67 0xC8) elements regardless of child order (`TagName`
     * before or after `TagString`) or 1..8 byte VINT width (including FFmpeg 8-byte VINTs).
     */
    private fun findMkvSimpleTag(bytes: ByteArray, tagNames: List<String>): String? {
        val wanted = tagNames.map { it.uppercase(Locale.ROOT) }.toSet()
        var pos = 0
        while (pos < bytes.size - 6) {
            if (bytes[pos] == 0x67.toByte() && bytes[pos + 1] == 0xC8.toByte()) {
                val simpleTagVint = readEbmlVintLength(bytes, pos + 2)
                if (simpleTagVint != null) {
                    val (rawBodyLen, vintWidth) = simpleTagVint
                    val bodyStart = pos + 2 + vintWidth
                    val bodyEnd = if (rawBodyLen <= 0 || rawBodyLen > 65_536) {
                        minOf(bytes.size, bodyStart + 4096)
                    } else {
                        minOf(bytes.size, bodyStart + rawBodyLen)
                    }
                    if (bodyEnd > bodyStart) {
                        var foundName: String? = null
                        var foundValue: String? = null
                        var cursor = bodyStart
                        while (cursor + 3 < bodyEnd) {
                            val b0 = bytes[cursor]
                            val b1 = bytes[cursor + 1]
                            if (b0 == 0x67.toByte() && b1 == 0xC8.toByte()) break
                            if (b0 == 0x45.toByte() && b1 == 0xA3.toByte()) { // TagName
                                val v = readEbmlVintLength(bytes, cursor + 2) ?: break
                                val s = cursor + 2 + v.second
                                val e = minOf(bodyEnd, s + v.first)
                                if (e > s) {
                                    foundName = String(bytes, s, e - s, StandardCharsets.UTF_8)
                                        .trim('\u0000', ' ')
                                        .uppercase(Locale.ROOT)
                                }
                                cursor = e
                            } else if (b0 == 0x44.toByte() && b1 == 0x87.toByte()) { // TagString
                                val v = readEbmlVintLength(bytes, cursor + 2) ?: break
                                val s = cursor + 2 + v.second
                                val e = minOf(bodyEnd, s + v.first)
                                if (e > s) {
                                    foundValue = String(bytes, s, e - s, StandardCharsets.UTF_8)
                                        .trim('\u0000', ' ', '\n', '\r', '\t')
                                }
                                cursor = e
                            } else {
                                val idLen = when {
                                    (b0.toInt() and 0x80) != 0 -> 1
                                    (b0.toInt() and 0x40) != 0 -> 2
                                    (b0.toInt() and 0x20) != 0 -> 3
                                    (b0.toInt() and 0x10) != 0 -> 4
                                    else -> break
                                }
                                val v = readEbmlVintLength(bytes, cursor + idLen) ?: break
                                if (v.first < 0) break
                                val next = cursor + idLen + v.second + v.first
                                if (next <= cursor) break
                                cursor = next
                            }
                        }
                        if (foundName in wanted && !foundValue.isNullOrEmpty()) {
                            return foundValue
                        }
                    }
                }
            }
            pos++
        }
        return null
    }

    private fun readEbmlVintLength(data: ByteArray, offset: Int): Pair<Int, Int>? {
        if (offset >= data.size) return null
        val first = data[offset].toInt() and 0xFF
        if (first == 0) return null
        var mask = 0x80
        var width = 1
        while (width <= 8 && (first and mask) == 0) {
            mask = mask shr 1
            width++
        }
        if (width > 8 || offset + width > data.size) return null
        var value = (first and (mask - 1)).toLong()
        var allOnes = value == (mask - 1).toLong()
        for (i in 1 until width) {
            val b = data[offset + i].toInt() and 0xFF
            if (b != 0xFF) allOnes = false
            value = (value shl 8) or b.toLong()
        }
        if (allOnes) return -1 to width
        if (value > Int.MAX_VALUE) return -1 to width
        return value.toInt() to width
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped <= 0L) {
                if (input.read() == -1) break
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, start: Int = 0, end: Int = haystack.size): Int {
        val limit = minOf(end, haystack.size) - needle.size
        if (limit < start) return -1
        outer@ for (i in start..limit) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun readIntBE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
                ((data[offset + 1].toInt() and 0xFF) shl 16) or
                ((data[offset + 2].toInt() and 0xFF) shl 8) or
                (data[offset + 3].toInt() and 0xFF)

    private fun inferBitDepth(sampleFormat: String?, fallbackBits: Int?): String? {
        val normalized = sampleFormat?.lowercase(Locale.ROOT)?.trim().orEmpty()
        val bits = when {
            normalized.startsWith("u8") -> 8
            normalized.startsWith("s16") -> 16
            normalized.startsWith("s24") -> 24
            normalized.startsWith("s32") || normalized.startsWith("flt") -> 32
            normalized.startsWith("s64") || normalized.startsWith("dbl") -> 64
            else -> fallbackBits
        }
        return bits?.let { "$it bits" }
    }

    private fun formatDisplayAspectRatio(width: Int, height: Int): String {
        val divisor = gcd(width, height)
        val wRatio = width / divisor
        val hRatio = height / divisor
        val decimal = width.toDouble() / height.toDouble()
        return when {
            wRatio <= 32 && hRatio <= 32 -> "$wRatio:$hRatio"
            abs(decimal - (16.0 / 9.0)) < 0.02 -> "16:9"
            abs(decimal - (4.0 / 3.0)) < 0.02 -> "4:3"
            abs(decimal - (21.0 / 9.0)) < 0.03 -> "21:9"
            else -> String.format(Locale.US, "%.2f:1", decimal)
        }
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = y
            y = x % y
            x = t
        }
        return x.coerceAtLeast(1)
    }

    private fun formatFrameRate(fps: Double): String {
        val roundedInt = fps.toInt()
        return if (abs(fps - roundedInt) < 0.01) {
            "$roundedInt.000 FPS"
        } else {
            String.format(Locale.US, "%.3f FPS", fps)
        }
    }

    private suspend fun buildFallbackMediaInfo(uriString: String): MediaInfo? =
        withContext(Dispatchers.IO) {
            val uri = uriString.toUri()
            val nativeInfo = runCatching {
                MediaInfoBuilder().from(
                    context = context,
                    uri = uri,
                ).build()
            }.getOrNull() ?: return@withContext null

            try {
                val path = context.getPath(uri = uri) ?: uriString
                val file = path.takeIf { it.startsWith("/") }?.let(::File)
                val size = file?.takeIf { it.exists() }?.length() ?: 0L
                val name = file?.name ?: context.getFilenameFromUri(uri = uri)
                val duration = nativeInfo.duration.coerceAtLeast(0L)
                val video = Video(
                    id = uriString.hashCode().toLong(),
                    path = path,
                    uriString = uriString,
                    nameWithExtension = name,
                    duration = duration,
                    width = nativeInfo.videoStream?.frameWidth ?: 0,
                    height = nativeInfo.videoStream?.frameHeight ?: 0,
                    size = size,
                    formattedDuration = Utils.formatDurationMillis(duration),
                    formattedFileSize = if (size > 0L) Utils.formatFileSize(size) else "",
                    format = nativeInfo.format,
                )
                MediaInfo(
                    video = video,
                    videoStream = nativeInfo.videoStream?.let { s ->
                        VideoStreamInfo(
                            index = s.index,
                            title = s.title,
                            codecName = s.codecName,
                            language = s.language,
                            disposition = s.disposition,
                            bitRate = s.bitRate,
                            frameRate = s.frameRate,
                            frameWidth = s.frameWidth,
                            frameHeight = s.frameHeight,
                        )
                    },
                    audioStreams = nativeInfo.audioStreams.map { s ->
                        AudioStreamInfo(
                            index = s.index,
                            title = s.title,
                            codecName = s.codecName,
                            language = s.language,
                            disposition = s.disposition,
                            bitRate = s.bitRate,
                            sampleFormat = s.sampleFormat,
                            sampleRate = s.sampleRate,
                            channels = s.channels,
                            channelLayout = s.channelLayout,
                        )
                    },
                    subtitleStreams = nativeInfo.subtitleStreams.map { s ->
                        SubtitleStreamInfo(
                            index = s.index,
                            title = s.title,
                            codecName = s.codecName,
                            language = s.language,
                            disposition = s.disposition,
                        )
                    },
                )
            } finally {
                nativeInfo.release()
            }
        }

    suspend fun getPlaylistFromUri(uri: Uri): List<Video> = getSortedPlaylistUseCase.invoke(uri)

    private fun updateVideoZoom(uri: String, zoom: Float) {
        viewModelScope.launch {
            mediaRepository.updateMediumZoom(
                uri = uri,
                zoom = zoom,
            )
        }
    }

    private fun updatePlayerBrightness(value: Float) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(playerBrightness = value) }
        }
    }

    private fun updateSubtitleOffset(y: Float) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(subtitleOffsetY = y) }
        }
    }

    private fun updateVideoContentScale(contentScale: VideoContentScale) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(playerVideoZoom = contentScale)
            }
        }
    }

    private fun setLoopMode(loopMode: LoopMode) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(loopMode = loopMode) }
        }
    }

    private fun toggleTimeDisplay() {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(showRemainingTime = !it.showRemainingTime)
            }
        }
    }

    private fun onVideoZoomEvent(event: VideoZoomEvent) {
        when (event) {
            is VideoZoomEvent.ContentScaleChanged -> {
                updateVideoContentScale(event.contentScale)
            }

            is VideoZoomEvent.ZoomChanged -> {
                updateVideoZoom(
                    event.mediaItem.mediaId,
                    event.zoom,
                )
            }
        }
    }

    private fun onSubtitleOptionEvent(event: SubtitleOptionsEvent) {
        when (event) {
            is SubtitleOptionsEvent.DelayChanged -> {
                updateSubtitleDelay(
                    event.mediaItem.mediaId,
                    event.delay,
                )
            }

            is SubtitleOptionsEvent.SpeedChanged -> {
                updateSubtitleSpeed(
                    event.mediaItem.mediaId,
                    event.speed,
                )
            }
        }
    }

    private fun updateSubtitleDelay(uri: String, delay: Long) {
        viewModelScope.launch {
            mediaRepository.updateSubtitleDelay(
                uri = uri,
                delay = delay,
            )
        }
    }

    private fun updateSubtitleSpeed(uri: String, speed: Float) {
        viewModelScope.launch {
            mediaRepository.updateSubtitleSpeed(
                uri = uri,
                speed = speed,
            )
        }
    }
}

data class AudioTrackDetails(
    val index: Int,
    val title: String?,
    val format: String,
    val samplingRate: String?,
    val bitDepth: String?,
    val bitRate: String?,
    val channels: String?,
    val language: String?,
)

data class PlayerMediaDetails(
    val mediaInfo: MediaInfo,
    val completeName: String,
    val fileSize: String?,
    val duration: String?,
    val overallBitRate: String?,
    val frameRate: String?,
    val title: String?,
    val performer: String?,
    val genre: String?,
    val description: String?,
    val comment: String?,
    val recordedDate: String?,
    val videoFormat: String?,
    val videoWidth: String?,
    val videoHeight: String?,
    val displayAspectRatio: String?,
    val audioTracks: List<AudioTrackDetails>,
)

sealed interface MediaInfoUiState {
    data object Idle : MediaInfoUiState
    data object Loading : MediaInfoUiState
    data class Loaded(val details: PlayerMediaDetails) : MediaInfoUiState
    data object Error : MediaInfoUiState
}

@Stable
data class PlayerUiState(
    val playerPreferences: PlayerPreferences = PlayerPreferences(),
    val playWhenReady: Boolean = true,
    val decoderServiceState: DecoderServiceState = DecoderServiceState(),
    val mediaInfoState: MediaInfoUiState = MediaInfoUiState.Idle,
)

sealed interface PlayerAction {
    data object NavigateUp : PlayerAction
    data object SelectSubtitle : PlayerAction
    data object SelectAudio : PlayerAction
    data object PlayInBackground : PlayerAction
    data class SetVideoDecoderMode(val mode: DecoderMode) : PlayerAction
    data class SetAudioDecoderMode(val mode: DecoderMode) : PlayerAction
    data object TryDecoderFallback : PlayerAction
    data class UpdateDecoderServiceState(val state: DecoderServiceState) : PlayerAction
    data class UpdatePlayWhenReady(val playWhenReady: Boolean) : PlayerAction
    data class UpdatePlayerBrightness(val value: Float) : PlayerAction
    data class UpdateSubtitleOffset(val y: Float) : PlayerAction
    data class SetLoopMode(val loopMode: LoopMode) : PlayerAction
    data object ToggleTimeDisplay : PlayerAction
    data class OnVideoZoomEvent(val event: VideoZoomEvent) : PlayerAction
    data class OnSubtitleOptionEvent(val event: SubtitleOptionsEvent) : PlayerAction
    data class LoadMediaInfo(val uri: String) : PlayerAction
}
