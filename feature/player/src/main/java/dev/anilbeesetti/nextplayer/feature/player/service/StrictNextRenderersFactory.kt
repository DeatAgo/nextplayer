package dev.anilbeesetti.nextplayer.feature.player.service

import android.content.Context
import android.os.Build
import android.os.Handler
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.VideoRendererEventListener
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import java.util.Locale

@UnstableApi
internal class StrictNextRenderersFactory(context: Context) : NextRenderersFactory(context) {

    @Volatile
    private var strictHardwareVideo: Boolean = false

    @Volatile
    private var strictHardwareAudio: Boolean = false

    fun setStrictHardware(video: Boolean, audio: Boolean) {
        strictHardwareVideo = video
        strictHardwareAudio = audio
    }

    private fun wrapCodecSelector(
        base: MediaCodecSelector,
        isVideo: Boolean,
    ): MediaCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val codecs = base.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder,
        )
        val strict = if (isVideo) strictHardwareVideo else strictHardwareAudio
        if (!strict) {
            codecs
        } else {
            codecs.filter { info ->
                val name = info.name.lowercase(Locale.ROOT)
                val isSoftwareOnly = name.startsWith("c2.android.") ||
                        name.startsWith("omx.google.") ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !info.hardwareAccelerated)
                !isSoftwareOnly
            }
        }
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            wrapCodecSelector(mediaCodecSelector, isVideo = false),
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        super.buildVideoRenderers(
            context,
            extensionRendererMode,
            wrapCodecSelector(mediaCodecSelector, isVideo = true),
            enableDecoderFallback,
            eventHandler,
            eventListener,
            allowedVideoJoiningTimeMs,
            out,
        )
    }
}
