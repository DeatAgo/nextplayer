package dev.anilbeesetti.nextplayer.feature.player

import android.content.ComponentName
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.feature.player.service.PlayerService
import dev.anilbeesetti.nextplayer.feature.player.service.stopPlayerSession
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

@Composable
fun BackgroundMiniPlayerHost(
    applyNavigationBarPadding: Boolean,
    startPadding: Dp = 0.dp,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var currentMediaItem by remember { mutableStateOf<MediaItem?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var hasPrevious by remember { mutableStateOf(false) }
    var hasNext by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(context) {
        val appContext = context.applicationContext
        val token = SessionToken(
            appContext,
            ComponentName(appContext, PlayerService::class.java),
        )
        val future = MediaController.Builder(appContext, token).buildAsync()
        var activeController: MediaController? = null
        var disposed = false

        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val mc = activeController ?: return
                currentMediaItem = mediaItem
                hasPrevious = mc.hasPreviousMediaItem()
                hasNext = mc.hasNextMediaItem()
                durationMs = mc.duration.coerceAtLeast(0L)
                positionMs = mc.currentPosition.coerceAtLeast(0L)
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                val mc = activeController ?: return
                playbackState = state
                durationMs = mc.duration.coerceAtLeast(0L)
                positionMs = mc.currentPosition.coerceAtLeast(0L)
                hasPrevious = mc.hasPreviousMediaItem()
                hasNext = mc.hasNextMediaItem()
            }

            override fun onEvents(player: Player, events: Player.Events) {
                currentMediaItem = player.currentMediaItem
                isPlaying = player.isPlaying
                playbackState = player.playbackState
                hasPrevious = player.hasPreviousMediaItem()
                hasNext = player.hasNextMediaItem()
                durationMs = player.duration.coerceAtLeast(0L)
            }
        }

        val job = scope.launch {
            runCatching { future.await() }.onSuccess { mc ->
                if (disposed) {
                    mc.release()
                    return@onSuccess
                }
                activeController = mc
                controller = mc
                currentMediaItem = mc.currentMediaItem
                isPlaying = mc.isPlaying
                playbackState = mc.playbackState
                hasPrevious = mc.hasPreviousMediaItem()
                hasNext = mc.hasNextMediaItem()
                positionMs = mc.currentPosition.coerceAtLeast(0L)
                durationMs = mc.duration.coerceAtLeast(0L)
                mc.addListener(listener)
            }
        }

        onDispose {
            disposed = true
            job.cancel()
            activeController?.removeListener(listener)
            activeController = null
            controller = null
            MediaController.releaseFuture(future)
        }
    }

    val hasActivePlayback = currentMediaItem != null &&
            playbackState != Player.STATE_IDLE &&
            playbackState != Player.STATE_ENDED

    LaunchedEffect(controller, isPlaying, hasActivePlayback) {
        val mc = controller ?: return@LaunchedEffect
        while (hasActivePlayback) {
            positionMs = mc.currentPosition.coerceAtLeast(0L)
            durationMs = mc.duration.coerceAtLeast(0L)
            delay(200L)
        }
    }

    AnimatedVisibility(
        visible = hasActivePlayback,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
    ) {
        val activeUri = currentMediaItem?.localConfiguration?.uri
        val title = currentMediaItem?.mediaMetadata?.title?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: activeUri?.lastPathSegment?.substringAfterLast('/')
            ?: "Playing media"

        BackgroundMiniPlayerBar(
            title = title,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            hasPrevious = hasPrevious,
            hasNext = hasNext,
            applyNavigationBarPadding = applyNavigationBarPadding,
            startPadding = startPadding,
            onSeekTo = { targetMs ->
                controller?.seekTo(targetMs)
                positionMs = targetMs
            },
            onBarClick = {
                val uri = activeUri ?: return@BackgroundMiniPlayerBar
                InAppPlaybackManager.play(
                    uri = uri,
                    resumeExistingSession = true,
                )
            },
            onPreviousClick = { controller?.seekToPrevious() },
            onPlayPauseClick = {
                val mc = controller ?: return@BackgroundMiniPlayerBar
                if (mc.isPlaying) mc.pause() else mc.play()
            },
            onNextClick = { controller?.seekToNext() },
            onCloseClick = {
                controller?.run {
                    pause()
                    clearMediaItems()
                    stop()
                    stopPlayerSession()
                }
            },
        )
    }
}

@Composable
private fun BackgroundMiniPlayerBar(
    title: String,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    hasPrevious: Boolean,
    hasNext: Boolean,
    applyNavigationBarPadding: Boolean,
    startPadding: Dp,
    onSeekTo: (Long) -> Unit,
    onBarClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onCloseClick: () -> Unit,
) {
    val density = LocalDensity.current
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val displayedFraction = if (isScrubbing) {
        scrubFraction
    } else if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val displayedPositionMs = if (isScrubbing && durationMs > 0L) {
        (scrubFraction * durationMs).toLong()
    } else {
        positionMs
    }

    val barHeight by animateDpAsState(
        targetValue = if (isScrubbing) 6.dp else 4.dp,
        label = "mini_player_progress_height",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
                .thenIf(applyNavigationBarPadding) { navigationBarsPadding() },
        ) {
            // Dedicated top seek row (supports both tap-to-seek and drag-to-scrub)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(20.dp)
                    .onSizeChanged { trackWidthPx = it.width }
                    .thenIf(durationMs > 0L) {
                        pointerInput(durationMs) {
                            detectTapGestures { offset ->
                                if (trackWidthPx > 0) {
                                    val fraction = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                                    onSeekTo((fraction * durationMs).toLong())
                                }
                            }
                        }.pointerInput(durationMs) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    if (trackWidthPx > 0) {
                                        isScrubbing = true
                                        scrubFraction = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                                    }
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    if (trackWidthPx > 0) {
                                        scrubFraction =
                                            (change.position.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                                    }
                                },
                                onDragEnd = {
                                    if (isScrubbing && durationMs > 0L) {
                                        onSeekTo((scrubFraction * durationMs).toLong())
                                    }
                                    isScrubbing = false
                                },
                                onDragCancel = {
                                    isScrubbing = false
                                },
                            )
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                // Background track
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barHeight)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                // Active filled track
                Box(
                    modifier = Modifier
                        .fillMaxWidth(displayedFraction)
                        .height(barHeight)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
                // Thumb indicator (subtle dot at rest, larger pill while dragging)
                if (durationMs > 0L && trackWidthPx > 0) {
                    val thumbSize = if (isScrubbing) 14.dp else 8.dp
                    val thumbRadiusPx = with(density) { (thumbSize / 2).toPx() }
                    val thumbX = (displayedFraction * trackWidthPx - thumbRadiusPx)
                        .roundToInt()
                        .coerceIn(0, (trackWidthPx - thumbRadiusPx * 2).roundToInt().coerceAtLeast(0))
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x = thumbX, y = 0) }
                            .size(thumbSize)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }

            // Taller bottom row dedicated to playback controls & expanding to full screen
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onBarClick)
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (durationMs > 0L) {
                        Text(
                            text = "${Utils.formatDurationMillis(displayedPositionMs)} / ${Utils.formatDurationMillis(durationMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                IconButton(
                    onClick = onPreviousClick,
                    enabled = hasPrevious,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
                FilledTonalIconButton(
                    onClick = onPlayPauseClick,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else NextIcons.Play,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(
                    onClick = onNextClick,
                    enabled = hasNext,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onCloseClick,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = NextIcons.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
