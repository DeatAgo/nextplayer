package dev.anilbeesetti.nextplayer.feature.player

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.common.extensions.getFilenameFromUri
import dev.anilbeesetti.nextplayer.core.common.extensions.getPath
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.Locale

internal data class ScannedMediaMetadata(
    val completeName: String,
    val fileSize: String?,
    val containerFormat: String?,
    val overallBitRate: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val composer: String?,
    val genre: String?,
    val recordedDate: String?,
    val publisher: String?,
    val copyright: String?,
    val rating: String?,
    val description: String?,
    val comment: String?,
    val videoColorSpace: String?,
    val videoBitDepth: String?,
    val audioLanguage: String?,
    val retrieverBitsPerSample: Int?,
    val retrieverSampleRateHz: Int?,
    val retrieverMimeType: String?,
)

internal object MediaMetadataExtractor {

    fun scan(
        context: Context,
        uri: Uri,
        knownPath: String? = null,
        knownSizeBytes: Long = 0L,
        knownDurationMs: Long = 0L,
        knownContainerFormat: String? = null,
        knownVideoCodec: String? = null,
        knownVideoLanguage: String? = null,
        knownFirstAudioLanguage: String? = null,
    ): ScannedMediaMetadata {
        val resolvedPath = knownPath?.takeIf { it.isNotBlank() }
            ?: context.getPath(uri = uri)
            ?: uri.toString()
        val localFile = resolvedPath.takeIf { it.startsWith("/") }?.let(::File)
        val fileSizeBytes = knownSizeBytes.takeIf { it > 0L }
            ?: localFile?.takeIf { it.exists() }?.length()
            ?: queryContentLength(context, uri)
            ?: 0L
        val formattedSize = if (fileSizeBytes > 0L) Utils.formatFileSize(fileSizeBytes) else null

        var overallBitrateBps: Long? = null
        var durationMs = knownDurationMs
        var titleTag: String? = null
        var artistTag: String? = null
        var albumTag: String? = null
        var albumArtistTag: String? = null
        var composerTag: String? = null
        var genreTag: String? = null
        var recordedDateTag: String? = null
        var publisherTag: String? = null
        var copyrightTag: String? = null
        var ratingTag: String? = null
        var retrieverMimeType: String? = null
        var retrieverBitsPerSample: Int? = null
        var retrieverSampleRateHz: Int? = null
        var retrieverColorStandard: Int? = null
        var retrieverColorTransfer: Int? = null
        var retrieverColorRange: Int? = null

        val retriever = MediaMetadataRetriever()
        try {
            val initialized = (localFile != null && localFile.exists() && localFile.canRead() &&
                    runCatching { retriever.setDataSource(localFile.absolutePath) }.isSuccess) ||
                    runCatching { retriever.setDataSource(context, uri) }.isSuccess ||
                    runCatching {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use {
                            retriever.setDataSource(it.fileDescriptor)
                        }
                    }.isSuccess

            if (initialized) {
                if (durationMs <= 0L) {
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                        ?.coerceAtLeast(0L)
                        ?: 0L
                }
                overallBitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull()
                retrieverMimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    ?.trim()?.takeIf { it.isNotEmpty() }
                titleTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim()?.takeIf { it.isNotEmpty() }
                artistTag = (
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                            ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
                        )?.trim()?.takeIf { it.isNotEmpty() }
                albumTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.trim()?.takeIf { it.isNotEmpty() }
                albumArtistTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?.trim()?.takeIf { it.isNotEmpty() }
                composerTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
                    ?.trim()?.takeIf { it.isNotEmpty() }
                genreTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                    ?.trim()?.takeIf { it.isNotEmpty() }
                recordedDateTag = (
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                            ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                        )?.trim()?.takeIf { it.isNotEmpty() }
                publisherTag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_WRITER)
                    ?.trim()?.takeIf { it.isNotEmpty() }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    retrieverBitsPerSample = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 }
                    retrieverSampleRateHz = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    retrieverColorStandard = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_COLOR_STANDARD)
                        ?.toIntOrNull()
                    retrieverColorTransfer = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)
                        ?.toIntOrNull()
                    retrieverColorRange = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_COLOR_RANGE)
                        ?.toIntOrNull()
                }
            }
        } catch (_: Exception) {
            // Ignore retriever failures on unsupported URIs
        } finally {
            runCatching { retriever.release() }
        }

        if ((overallBitrateBps == null || overallBitrateBps <= 0L) &&
            fileSizeBytes > 0L &&
            durationMs > 0L
        ) {
            overallBitrateBps = (fileSizeBytes * 8_000L) / durationMs
        }

        val nativeFormat = knownContainerFormat?.takeIf { it.isNotBlank() }
            ?: runCatching {
                MediaInfoBuilder().from(context = context, uri = uri).build()?.let { info ->
                    try {
                        info.format?.takeIf { it.isNotBlank() }
                    } finally {
                        info.release()
                    }
                }
            }.getOrNull()

        val trackProps = extractTrackFormatProperties(
            context = context,
            uri = uri,
            localFile = localFile,
            knownVideoCodec = knownVideoCodec,
            retrieverColorStandard = retrieverColorStandard,
            retrieverColorTransfer = retrieverColorTransfer,
            retrieverColorRange = retrieverColorRange,
            retrieverBitsPerSample = retrieverBitsPerSample,
        )

        val containerTags = extractContainerTags(
            context = context,
            uri = uri,
            localFile = localFile,
        )

        val resolvedFormat = formatContainerDisplayName(
            nativeFormat = nativeFormat,
            mimeType = retrieverMimeType,
            fileName = localFile?.name ?: runCatching { context.getFilenameFromUri(uri) }.getOrNull(),
        )

        val resolvedAudioLang = knownFirstAudioLanguage?.takeIf { it.isNotBlank() }
            ?: trackProps.firstAudioLanguage
            ?: knownVideoLanguage?.takeIf { it.isNotBlank() }

        return ScannedMediaMetadata(
            completeName = resolvedPath,
            fileSize = formattedSize,
            containerFormat = resolvedFormat,
            overallBitRate = overallBitrateBps?.takeIf { it > 0L }?.let { Utils.formatBitrate(it) },
            title = containerTags.title ?: titleTag,
            artist = containerTags.artist ?: artistTag,
            album = containerTags.album ?: albumTag,
            albumArtist = containerTags.albumArtist ?: albumArtistTag,
            composer = containerTags.composer ?: composerTag,
            genre = containerTags.genre ?: genreTag,
            recordedDate = containerTags.recordedDate ?: recordedDateTag,
            publisher = containerTags.publisher ?: publisherTag,
            copyright = containerTags.copyright ?: copyrightTag,
            rating = containerTags.rating ?: ratingTag,
            description = containerTags.description,
            comment = containerTags.comment,
            videoColorSpace = trackProps.colorSpace,
            videoBitDepth = trackProps.videoBitDepth,
            audioLanguage = resolvedAudioLang?.let { Utils.formatLanguage(it) ?: it },
            retrieverBitsPerSample = retrieverBitsPerSample,
            retrieverSampleRateHz = retrieverSampleRateHz,
            retrieverMimeType = retrieverMimeType,
        )
    }

    private fun queryContentLength(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
            afd.length.takeIf { it > 0L }
        }
    }.getOrNull()

    private fun formatContainerDisplayName(
        nativeFormat: String?,
        mimeType: String?,
        fileName: String?,
    ): String? {
        val raw = nativeFormat?.trim()?.takeIf { it.isNotEmpty() }
        if (raw != null) {
            val lower = raw.lowercase(Locale.US)
            return when {
                lower.contains("matroska") && lower.contains("webm") -> "Matroska / WebM"
                lower.contains("matroska") -> "Matroska"
                lower.contains("webm") -> "WebM"
                lower.contains("mp4") || lower.contains("m4a") || lower.contains("mov") -> "MPEG-4"
                lower == "mp3" -> "MPEG Audio (MP3)"
                lower == "flac" -> "FLAC"
                lower == "ogg" -> "Ogg"
                lower == "wav" -> "Wave"
                lower == "avi" -> "AVI"
                lower == "mpegts" -> "MPEG-TS"
                else -> raw.uppercase(Locale.US)
            }
        }
        val cleanMime = mimeType?.trim()?.lowercase(Locale.US)
        if (!cleanMime.isNullOrEmpty()) {
            return when (cleanMime) {
                "video/mp4", "audio/mp4", "audio/m4a", "video/quicktime" -> "MPEG-4"
                "video/x-matroska", "audio/x-matroska" -> "Matroska"
                "video/webm", "audio/webm" -> "WebM"
                "audio/mpeg" -> "MPEG Audio (MP3)"
                "audio/flac", "audio/x-flac" -> "FLAC"
                "audio/ogg", "application/ogg" -> "Ogg"
                "audio/wav", "audio/x-wav" -> "Wave"
                "video/x-msvideo" -> "AVI"
                "video/mp2t" -> "MPEG-TS"
                else -> cleanMime.substringAfter('/').removePrefix("x-").uppercase(Locale.US)
            }
        }
        val ext = fileName?.substringAfterLast('.', "")?.trim()?.lowercase(Locale.US)
        return ext?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
    }

    private data class TrackFormatProperties(
        val colorSpace: String? = null,
        val videoBitDepth: String? = null,
        val firstAudioLanguage: String? = null,
    )

    private fun extractTrackFormatProperties(
        context: Context,
        uri: Uri,
        localFile: File?,
        knownVideoCodec: String?,
        retrieverColorStandard: Int?,
        retrieverColorTransfer: Int?,
        retrieverColorRange: Int?,
        retrieverBitsPerSample: Int?,
    ): TrackFormatProperties {
        var colorStandard = retrieverColorStandard
        var colorTransfer = retrieverColorTransfer
        var colorRange = retrieverColorRange
        var videoProfile: Int? = null
        var videoMime: String? = null
        var firstAudioLang: String? = null

        val extractor = MediaExtractor()
        try {
            val initialized = (localFile != null && localFile.exists() && localFile.canRead() &&
                    runCatching { extractor.setDataSource(localFile.absolutePath) }.isSuccess) ||
                    runCatching { extractor.setDataSource(context, uri, null) }.isSuccess

            if (initialized) {
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/") && videoMime == null) {
                        videoMime = mime
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            if (fmt.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
                                colorStandard = fmt.getInteger(MediaFormat.KEY_COLOR_STANDARD)
                            }
                            if (fmt.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                                colorTransfer = fmt.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                            }
                            if (fmt.containsKey(MediaFormat.KEY_COLOR_RANGE)) {
                                colorRange = fmt.getInteger(MediaFormat.KEY_COLOR_RANGE)
                            }
                        }
                        if (fmt.containsKey(MediaFormat.KEY_PROFILE)) {
                            videoProfile = fmt.getInteger(MediaFormat.KEY_PROFILE)
                        }
                    } else if (mime.startsWith("audio/") && firstAudioLang == null) {
                        if (fmt.containsKey(MediaFormat.KEY_LANGUAGE)) {
                            val lang = fmt.getString(MediaFormat.KEY_LANGUAGE)?.trim()
                            if (!lang.isNullOrEmpty() && !lang.equals("und", ignoreCase = true)) {
                                firstAudioLang = lang
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Ignore extractor errors
        } finally {
            runCatching { extractor.release() }
        }

        val colorSpace = formatColorSpace(
            standard = colorStandard,
            transfer = colorTransfer,
            range = colorRange,
            hasVideo = videoMime != null || !knownVideoCodec.isNullOrBlank(),
        )
        val bitDepth = inferVideoBitDepth(
            mime = videoMime,
            codecName = knownVideoCodec,
            profile = videoProfile,
            colorTransfer = colorTransfer,
            fallbackBits = retrieverBitsPerSample,
        )

        return TrackFormatProperties(
            colorSpace = colorSpace,
            videoBitDepth = bitDepth,
            firstAudioLanguage = firstAudioLang,
        )
    }

    private fun formatColorSpace(
        standard: Int?,
        transfer: Int?,
        range: Int?,
        hasVideo: Boolean,
    ): String? {
        if (!hasVideo) return null
        val standardName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            when (standard) {
                MediaFormat.COLOR_STANDARD_BT709 -> "BT.709"
                MediaFormat.COLOR_STANDARD_BT601_PAL -> "BT.601 PAL"
                MediaFormat.COLOR_STANDARD_BT601_NTSC -> "BT.601 NTSC"
                MediaFormat.COLOR_STANDARD_BT2020 -> "BT.2020"
                else -> null
            }
        } else {
            null
        }
        val transferName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            when (transfer) {
                MediaFormat.COLOR_TRANSFER_HLG -> "HLG"
                MediaFormat.COLOR_TRANSFER_ST2084 -> "PQ (HDR10)"
                MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "SDR"
                MediaFormat.COLOR_TRANSFER_LINEAR -> "Linear"
                else -> null
            }
        } else {
            null
        }
        val rangeName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            when (range) {
                MediaFormat.COLOR_RANGE_FULL -> "Full"
                MediaFormat.COLOR_RANGE_LIMITED -> "Limited"
                else -> null
            }
        } else {
            null
        }

        val details = listOfNotNull(standardName, transferName, rangeName)
        return if (details.isNotEmpty()) {
            "YUV (${details.joinToString(", ")})"
        } else {
            "YUV"
        }
    }

    @Suppress("DEPRECATION")
    private fun inferVideoBitDepth(
        mime: String?,
        codecName: String?,
        profile: Int?,
        colorTransfer: Int?,
        fallbackBits: Int?,
    ): String? {
        if (mime == null && codecName.isNullOrBlank()) return null

        val lowerMime = mime?.lowercase(Locale.US).orEmpty()
        val lowerCodec = codecName?.lowercase(Locale.US).orEmpty()

        val profileBits: Int? = when {
            lowerMime == MediaFormat.MIMETYPE_VIDEO_HEVC || lowerCodec.contains("hevc") || lowerCodec.contains("h265") -> {
                when (profile) {
                    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10,
                    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10,
                    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus,
                        -> 10
                    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain,
                    android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMainStill,
                        -> 8
                    else -> null
                }
            }

            lowerMime == MediaFormat.MIMETYPE_VIDEO_AVC || lowerCodec.contains("avc") || lowerCodec.contains("h264") -> {
                when (profile) {
                    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10 -> 10
                    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh422 -> 10
                    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh444 -> 10
                    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline,
                    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileMain,
                    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileExtended,
                    android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh,
                        -> 8
                    else -> null
                }
            }

            lowerMime == MediaFormat.MIMETYPE_VIDEO_VP9 || lowerCodec.contains("vp9") -> {
                when (profile) {
                    android.media.MediaCodecInfo.CodecProfileLevel.VP9Profile2,
                    android.media.MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR,
                    android.media.MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus,
                        -> 10
                    android.media.MediaCodecInfo.CodecProfileLevel.VP9Profile3,
                    android.media.MediaCodecInfo.CodecProfileLevel.VP9Profile3HDR,
                    android.media.MediaCodecInfo.CodecProfileLevel.VP9Profile3HDR10Plus,
                        -> 12
                    android.media.MediaCodecInfo.CodecProfileLevel.VP9Profile0,
                    android.media.MediaCodecInfo.CodecProfileLevel.VP9Profile1,
                        -> 8
                    else -> null
                }
            }

            lowerMime == MediaFormat.MIMETYPE_VIDEO_AV1 || lowerCodec.contains("av1") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    when (profile) {
                        android.media.MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10,
                        android.media.MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10,
                        android.media.MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus,
                            -> 10
                        android.media.MediaCodecInfo.CodecProfileLevel.AV1ProfileMain8 -> 8
                        else -> null
                    }
                } else {
                    null
                }
            }

            else -> null
        }

        val hdrBits = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            (colorTransfer == MediaFormat.COLOR_TRANSFER_ST2084 || colorTransfer == MediaFormat.COLOR_TRANSFER_HLG)
        ) {
            10
        } else {
            null
        }

        val resolvedBits = profileBits ?: hdrBits ?: fallbackBits ?: 8
        return "$resolvedBits bits"
    }

    private data class ContainerMetadataTags(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val albumArtist: String? = null,
        val composer: String? = null,
        val genre: String? = null,
        val recordedDate: String? = null,
        val publisher: String? = null,
        val copyright: String? = null,
        val rating: String? = null,
        val description: String? = null,
        val comment: String? = null,
    )

    private fun extractContainerTags(
        context: Context,
        uri: Uri,
        localFile: File?,
    ): ContainerMetadataTags {
        val chunks = mutableListOf<ByteArray>()
        val windowSize = 2 * 1024 * 1024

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
        var artist: String? = null
        var album: String? = null
        var albumArtist: String? = null
        var composer: String? = null
        var genre: String? = null
        var recordedDate: String? = null
        var publisher: String? = null
        var copyright: String? = null
        var rating: String? = null
        var description: String? = null
        var comment: String? = null

        for (bytes in chunks) {
            if (bytes.isEmpty()) continue

            // --- MP4 / M4A / M4V / MOV ilst atoms ---
            if (title == null) {
                title = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'n'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte()))
                    ?: findMp4AtomText(bytes, "titl".toByteArray(StandardCharsets.ISO_8859_1))
            }
            if (artist == null) {
                artist = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'A'.code.toByte(), 'R'.code.toByte(), 'T'.code.toByte()))
            }
            if (album == null) {
                album = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'a'.code.toByte(), 'l'.code.toByte(), 'b'.code.toByte()))
            }
            if (albumArtist == null) {
                albumArtist = findMp4AtomText(bytes, "aART".toByteArray(StandardCharsets.ISO_8859_1))
            }
            if (composer == null) {
                composer = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'w'.code.toByte(), 'r'.code.toByte(), 't'.code.toByte()))
            }
            if (genre == null) {
                genre = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'g'.code.toByte(), 'e'.code.toByte(), 'n'.code.toByte()))
            }
            if (recordedDate == null) {
                recordedDate = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'd'.code.toByte(), 'a'.code.toByte(), 'y'.code.toByte()))
            }
            if (publisher == null) {
                publisher = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'p'.code.toByte(), 'u'.code.toByte(), 'b'.code.toByte()))
                    ?: findMp4FreeformAtomText(bytes, "PUBLISHER")
                            ?: findMp4FreeformAtomText(bytes, "LABEL")
            }
            if (copyright == null) {
                copyright = findMp4AtomText(bytes, "cprt".toByteArray(StandardCharsets.ISO_8859_1))
            }
            if (rating == null) {
                rating = findMp4FreeformAtomText(bytes, "RATING")
                    ?: findMp4RatingAtom(bytes)
            }
            if (description == null) {
                description = findMp4AtomText(bytes, "ldes".toByteArray(StandardCharsets.ISO_8859_1))
                    ?: findMp4AtomText(bytes, "desc".toByteArray(StandardCharsets.ISO_8859_1))
            }
            if (comment == null) {
                comment = findMp4AtomText(bytes, byteArrayOf(0xA9.toByte(), 'c'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte()))
            }

            // --- Matroska / WebM EBML Segment Info Title & SimpleTags ---
            if (title == null) {
                title = findMkvSegmentInfoTitle(bytes) ?: findMkvSimpleTag(bytes, listOf("TITLE"))
            }
            if (artist == null) artist = findMkvSimpleTag(bytes, listOf("ARTIST", "PERFORMER"))
            if (album == null) album = findMkvSimpleTag(bytes, listOf("ALBUM"))
            if (albumArtist == null) albumArtist = findMkvSimpleTag(bytes, listOf("ALBUM_ARTIST", "ALBUMARTIST"))
            if (composer == null) composer = findMkvSimpleTag(bytes, listOf("COMPOSER"))
            if (genre == null) genre = findMkvSimpleTag(bytes, listOf("GENRE"))
            if (recordedDate == null) recordedDate = findMkvSimpleTag(bytes, listOf("DATE_RECORDED", "DATE_RELEASED", "DATE", "YEAR"))
            if (publisher == null) publisher = findMkvSimpleTag(bytes, listOf("PUBLISHER", "LABEL", "ORGANIZATION"))
            if (copyright == null) copyright = findMkvSimpleTag(bytes, listOf("COPYRIGHT"))
            if (rating == null) rating = findMkvSimpleTag(bytes, listOf("RATING", "CONTENT_RATING", "LAW_RATING"))
            if (description == null) description = findMkvSimpleTag(bytes, listOf("DESCRIPTION", "SYNOPSIS", "SUMMARY"))
            if (comment == null) comment = findMkvSimpleTag(bytes, listOf("COMMENT"))

            // --- Vorbis / FLAC / Opus Comments (KEY=VALUE) ---
            if (publisher == null) publisher = findVorbisCommentValue(bytes, listOf("PUBLISHER", "LABEL", "ORGANIZATION"))
            if (copyright == null) copyright = findVorbisCommentValue(bytes, listOf("COPYRIGHT"))
            if (rating == null) rating = findVorbisCommentValue(bytes, listOf("RATING", "CONTENT_RATING"))
            if (description == null) description = findVorbisCommentValue(bytes, listOf("DESCRIPTION", "SYNOPSIS"))
            if (comment == null) comment = findVorbisCommentValue(bytes, listOf("COMMENT"))
        }

        return ContainerMetadataTags(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            composer = composer,
            genre = genre,
            recordedDate = recordedDate,
            publisher = publisher,
            copyright = copyright,
            rating = rating,
            description = description,
            comment = comment,
        )
    }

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

    private fun findMp4FreeformAtomText(bytes: ByteArray, nameField: String): String? {
        val needle = nameField.toByteArray(StandardCharsets.ISO_8859_1)
        var searchFrom = 0
        while (searchFrom < bytes.size - 24) {
            val idx = indexOfBytes(bytes, needle, searchFrom, bytes.size)
            if (idx < 0) return null
            searchFrom = idx + needle.size

            val searchLimit = minOf(bytes.size, idx + needle.size + 1024)
            val dataTagIdx = indexOfBytes(
                bytes,
                "data".toByteArray(StandardCharsets.ISO_8859_1),
                idx + needle.size,
                searchLimit,
            )
            if (dataTagIdx >= 4 && dataTagIdx + 12 < bytes.size) {
                val dataAtomSize = readIntBE(bytes, dataTagIdx - 4)
                val typeIndicator = readIntBE(bytes, dataTagIdx + 4)
                val textStart = dataTagIdx + 12
                val textLen = dataAtomSize - 16
                if (textLen in 1..4096 && textStart + textLen <= bytes.size) {
                    val charset = if (typeIndicator == 2) StandardCharsets.UTF_16BE else StandardCharsets.UTF_8
                    val value = String(bytes, textStart, textLen, charset).trim('\u0000', ' ', '\n', '\r', '\t')
                    if (value.isNotEmpty()) return value
                }
            }
        }
        return null
    }

    private fun findMp4RatingAtom(bytes: ByteArray): String? {
        val rtng = "rtng".toByteArray(StandardCharsets.ISO_8859_1)
        val idx = indexOfBytes(bytes, rtng, 0, bytes.size)
        if (idx < 4) return null
        val dataTagIdx = indexOfBytes(
            bytes,
            "data".toByteArray(StandardCharsets.ISO_8859_1),
            idx + 4,
            minOf(bytes.size, idx + 128),
        )
        if (dataTagIdx >= 4 && dataTagIdx + 12 < bytes.size) {
            val dataAtomSize = readIntBE(bytes, dataTagIdx - 4)
            val payloadLen = dataAtomSize - 16
            if (payloadLen == 1 && dataTagIdx + 12 < bytes.size) {
                return when (bytes[dataTagIdx + 12].toInt() and 0xFF) {
                    1 -> "Explicit"
                    2 -> "Clean"
                    else -> null
                }
            }
        }
        return null
    }

    private fun findVorbisCommentValue(bytes: ByteArray, keys: List<String>): String? {
        val text = String(bytes, StandardCharsets.ISO_8859_1)
        for (key in keys) {
            val prefix = "$key="
            var searchFrom = 0
            while (searchFrom < text.length) {
                val idx = text.indexOf(prefix, searchFrom, ignoreCase = true)
                if (idx < 0) break
                searchFrom = idx + prefix.length
                val prevChar = if (idx > 0) text[idx - 1].code else 0
                if (idx > 0 && prevChar in 0x20..0x7E) continue
                val valStart = idx + prefix.length
                var valEnd = valStart
                while (valEnd < bytes.size && valEnd - valStart < 2048) {
                    val b = bytes[valEnd].toInt() and 0xFF
                    if (b < 0x20 && b != 0x0A && b != 0x0D && b != 0x09) break
                    valEnd++
                }
                if (valEnd > valStart) {
                    val value = String(bytes, valStart, valEnd - valStart, StandardCharsets.UTF_8)
                        .trim('\u0000', ' ', '\n', '\r', '\t')
                    if (value.isNotEmpty()) return value
                }
            }
        }
        return null
    }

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
                            if (b0 == 0x45.toByte() && b1 == 0xA3.toByte()) {
                                val v = readEbmlVintLength(bytes, cursor + 2) ?: break
                                val s = cursor + 2 + v.second
                                val e = minOf(bodyEnd, s + v.first)
                                if (e > s) {
                                    foundName = String(bytes, s, e - s, StandardCharsets.UTF_8)
                                        .trim('\u0000', ' ')
                                        .uppercase(Locale.ROOT)
                                }
                                cursor = e
                            } else if (b0 == 0x44.toByte() && b1 == 0x87.toByte()) {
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

    private fun indexOfBytes(
        haystack: ByteArray,
        needle: ByteArray,
        start: Int = 0,
        end: Int = haystack.size,
    ): Int {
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
}
