package dev.anilbeesetti.nextplayer.feature.player

import androidx.core.net.toUri
import dev.anilbeesetti.nextplayer.core.common.extensions.getPath
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import dev.anilbeesetti.nextplayer.core.common.extensions.getInitialDirectoryUri
import dev.anilbeesetti.nextplayer.core.common.extensions.getMediaContentUri
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.domain.GetSortedPlaylistUseCase
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.extensions.OpenDocumentAtInitialUri
import dev.anilbeesetti.nextplayer.feature.player.extensions.toActivityOrientation
import dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode
import dev.anilbeesetti.nextplayer.feature.player.service.addAudioTrack
import dev.anilbeesetti.nextplayer.feature.player.service.addSubtitleTrack
import dev.anilbeesetti.nextplayer.feature.player.service.decoderServiceState
import dev.anilbeesetti.nextplayer.feature.player.service.setAudioDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.service.setVideoDecoderMode
import dev.anilbeesetti.nextplayer.feature.player.service.stopPlayerSession
import dev.anilbeesetti.nextplayer.feature.player.service.tryDecoderFallback
import dev.anilbeesetti.nextplayer.feature.player.state.rememberMediaController
import dev.anilbeesetti.nextplayer.feature.player.state.rememberPictureInPictureState
import dev.anilbeesetti.nextplayer.feature.player.utils.PlayerApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

private fun isExplicitAudioUri(uri: Uri?): Boolean {
    val uriStr = uri?.toString().orEmpty()
    if (uriStr.contains("/audio/")) return true
    val ext = uriStr.substringAfterLast('.', "").lowercase()
    return ext in setOf("opus", "m4a", "mp3", "flac", "ogg", "wav", "aac", "wma", "alac")
}

@SuppressLint("UnsafeOptInUsageError")
@Composable
fun EmbeddedPlayerOverlay(
    request: InAppPlaybackRequest,
    onClose: () -> Unit,
    isInPictureInPicture: Boolean = false,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val preferencesRepository = remember {
        GlobalContext.get().get<PreferencesRepository>()
    }
    val powerManager = remember {
        context.getSystemService(PowerManager::class.java)
    }

    var activeMediaUri by remember(request.requestId) { mutableStateOf<Uri?>(request.uri) }
    var activeMediaTitle by remember(request.requestId) {
        mutableStateOf(request.uri.lastPathSegment?.substringAfterLast('/').orEmpty())
    }
    var isAudioOnly by remember(request.requestId) {
        mutableStateOf(isExplicitAudioUri(request.uri))
    }
    var handledRequestId by remember { mutableStateOf<Long?>(null) }
    var mediaController by remember { mutableStateOf<MediaController?>(null) }
    var isStoppingSession by remember { mutableStateOf(false) }
    var isMinimizingToBackground by remember { mutableStateOf(false) }

    val subtitleLauncher = rememberLauncherForActivityResult(
        contract = OpenDocumentAtInitialUri(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            scope.launch {
                mediaController?.addSubtitleTrack(uri = uri)
            }
        }
    }

    val audioLauncher = rememberLauncherForActivityResult(
        contract = OpenDocumentAtInitialUri(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                    if (mediaController?.addAudioTrack(uri = uri) != true) {
                        Toast.makeText(
                            context,
                            coreUiR.string.error_opening_audio,
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                } catch (_: SecurityException) {
                    Toast.makeText(
                        context,
                        coreUiR.string.error_opening_audio,
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    fun stopAndClose() {
        if (isStoppingSession) return
        isStoppingSession = true
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        mediaController?.run {
            pause()
            clearMediaItems()
            stop()
            stopPlayerSession()
        }
        onClose()
    }

    fun minimizeToBackground() {
        isMinimizingToBackground = true
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onClose()
    }

    fun handleNavigateUp() {
        if (preferencesRepository.playerPreferences.value.autoBackgroundPlay) {
            minimizeToBackground()
        } else {
            stopAndClose()
        }
    }

    val overlayViewModelStore = remember { ViewModelStore() }
    DisposableEffect(overlayViewModelStore) {
        onDispose { overlayViewModelStore.clear() }
    }

    val viewModel = remember(overlayViewModelStore) {
        val output = PlayerViewModel.Output(
            navigateUp = ::handleNavigateUp,
            selectSubtitle = {
                scope.launch {
                    val currentUri = mediaController?.currentMediaItem?.localConfiguration?.uri
                    val initialDir = currentUri?.let {
                        withContext(Dispatchers.IO) {
                            context.getInitialDirectoryUri(fileUri = it)
                        }
                    }
                    subtitleLauncher.launch(
                        OpenDocumentAtInitialUri.Input(
                            mimeTypes = arrayOf(
                                MimeTypes.APPLICATION_SUBRIP,
                                MimeTypes.APPLICATION_TTML,
                                MimeTypes.TEXT_VTT,
                                MimeTypes.TEXT_SSA,
                                MimeTypes.BASE_TYPE_APPLICATION + "/octet-stream",
                                MimeTypes.BASE_TYPE_TEXT + "/*",
                            ),
                            initialUri = initialDir,
                        ),
                    )
                }
            },
            selectAudio = {
                scope.launch {
                    val currentUri = mediaController?.currentMediaItem?.localConfiguration?.uri
                    val initialDir = currentUri?.let {
                        withContext(Dispatchers.IO) {
                            context.getInitialDirectoryUri(fileUri = it)
                        }
                    }
                    audioLauncher.launch(
                        OpenDocumentAtInitialUri.Input(
                            mimeTypes = arrayOf("audio/*", "application/ogg"),
                            initialUri = initialDir,
                        ),
                    )
                }
            },
            playInBackground = ::minimizeToBackground,
            setVideoDecoderMode = { mode ->
                scope.launch { mediaController?.setVideoDecoderMode(mode = mode) }
            },
            setAudioDecoderMode = { mode ->
                scope.launch { mediaController?.setAudioDecoderMode(mode = mode) }
            },
            tryDecoderFallback = {
                scope.launch { mediaController?.tryDecoderFallback() }
            },
        )
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val koin = GlobalContext.get()
                return PlayerViewModel(
                    context = context.applicationContext,
                    mediaRepository = koin.get<MediaRepository>(),
                    preferencesRepository = koin.get<PreferencesRepository>(),
                    getSortedPlaylistUseCase = koin.get<GetSortedPlaylistUseCase>(),
                    output = output,
                ) as T
            }
        }
        ViewModelProvider.create(
            store = overlayViewModelStore,
            factory = factory,
        )[PlayerViewModel::class.java]
    }

    BackHandler(onBack = ::handleNavigateUp)

    val player = rememberMediaController(
        onBeforeRelease = {
            val shouldKeepPlaying = isMinimizingToBackground ||
                    preferencesRepository.playerPreferences.value.autoBackgroundPlay
            if (!isStoppingSession && !shouldKeepPlaying) {
                mediaController?.pause()
            }
        },
        onExtrasChanged = { extras ->
            viewModel.onAction(
                PlayerAction.UpdateDecoderServiceState(extras.decoderServiceState()),
            )
        },
    )

    val preferences by preferencesRepository.applicationPreferences.collectAsStateWithLifecycle()
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val currentAutoBackgroundPlay by rememberUpdatedState(uiState.playerPreferences.autoBackgroundPlay)

    val pictureInPictureState = rememberPictureInPictureState(
        player = player,
        autoEnter = uiState.playerPreferences.autoPip,
    )
    val currentInPip by rememberUpdatedState(
        isInPictureInPicture ||
                (activity?.isInPictureInPictureMode == true) ||
                pictureInPictureState.isInPictureInPictureMode ||
                pictureInPictureState.isEnteringPictureInPicture,
    )

    // Pause playback the instant the display powers off (before ACTION_SCREEN_OFF broadcast delay)
    DisposableEffect(context, player) {
        val displayManager = context.getSystemService(DisplayManager::class.java)
        val mainHandler = Handler(Looper.getMainLooper())

        fun pauseIfBackgroundDisabled() {
            if (isStoppingSession || isMinimizingToBackground) return
            if (!currentAutoBackgroundPlay) {
                player?.pause()
            }
        }

        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId != Display.DEFAULT_DISPLAY) return
                val display = displayManager?.getDisplay(displayId) ?: return
                if (display.state != Display.STATE_ON) {
                    pauseIfBackgroundDisabled()
                }
            }
        }
        displayManager?.registerDisplayListener(displayListener, mainHandler)

        val screenOffReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    pauseIfBackgroundDisabled()
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        onDispose {
            displayManager?.unregisterDisplayListener(displayListener)
            runCatching { context.unregisterReceiver(screenOffReceiver) }
        }
    }

    // Pause playback when pressing Home or locking the screen if background play is disabled
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (isStoppingSession || isMinimizingToBackground) return@LifecycleEventObserver
                if (activity?.isChangingConfigurations == true) return@LifecycleEventObserver
                val isScreenOff = powerManager?.isInteractive == false
                if (currentInPip && !isScreenOff) return@LifecycleEventObserver
                if (!currentAutoBackgroundPlay) {
                    player?.pause()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(player) {
        val controller = player ?: return@DisposableEffect onDispose {}
        mediaController = controller
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                viewModel.onAction(
                    PlayerAction.UpdateDecoderServiceState(
                        controller.sessionExtras.decoderServiceState(),
                    ),
                )
                val uri = mediaItem?.localConfiguration?.uri
                activeMediaUri = uri
                activeMediaTitle = mediaItem?.mediaMetadata?.title?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: uri?.lastPathSegment?.substringAfterLast('/')
                            ?: ""
                isAudioOnly = isExplicitAudioUri(uri)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    isAudioOnly = false
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                viewModel.onAction(
                    PlayerAction.UpdateDecoderServiceState(
                        controller.sessionExtras.decoderServiceState(),
                    ),
                )
                if (tracks.groups.isEmpty()) return
                val hasVideoTrack = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                if (hasVideoTrack) {
                    isAudioOnly = false
                } else if (isExplicitAudioUri(activeMediaUri)) {
                    isAudioOnly = true
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    stopAndClose()
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                    controller.repeatMode == Player.REPEAT_MODE_OFF
                ) {
                    stopAndClose()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // Handled by PlayerErrorDialogs inside MediaPlayerContent
            }
        }
        controller.addListener(listener)
        onDispose {
            controller.removeListener(listener)
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.let { window ->
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
            mediaController = null
        }
    }

    val playerScreenOrientation = uiState.playerPreferences.playerScreenOrientation
    val currentAudioOnly by rememberUpdatedState(isAudioOnly)

    fun applyAudioSystemBars() {
        val window = activity?.window ?: return
        if (currentInPip || !currentAudioOnly) return
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.show(WindowInsetsCompat.Type.statusBars())
        insetsController.hide(WindowInsetsCompat.Type.navigationBars())
    }

    LaunchedEffect(isAudioOnly, currentInPip, playerScreenOrientation) {
        if (currentInPip) return@LaunchedEffect
        if (isAudioOnly) {
            activity?.requestedOrientation = playerScreenOrientation.toActivityOrientation(
                videoOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            )
            applyAudioSystemBars()
        }
    }

    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                applyAudioSystemBars()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(player, player?.isConnected, request.requestId) {
        val controller = player ?: return@LaunchedEffect
        if (!controller.isConnected) return@LaunchedEffect
        if (handledRequestId == request.requestId) return@LaunchedEffect

        viewModel.onAction(
            PlayerAction.UpdateDecoderServiceState(
                controller.sessionExtras.decoderServiceState(),
            ),
        )

        val currentItem = controller.currentMediaItem
        val currentUri = currentItem?.localConfiguration?.uri
        val requestedMediaContentUri = context.getMediaContentUri(request.uri)
        val isSameAsCurrentMedia = currentUri != null && (
                currentUri.toString() == request.uri.toString() ||
                        (requestedMediaContentUri != null && currentUri.toString() == requestedMediaContentUri.toString())
                )
        val hasActiveSession = controller.mediaItemCount > 0 &&
                controller.playbackState != Player.STATE_IDLE &&
                controller.playbackState != Player.STATE_ENDED

        if (request.resumeExistingSession && isSameAsCurrentMedia && hasActiveSession) {
            handledRequestId = request.requestId
            activeMediaUri = currentUri
            activeMediaTitle = currentItem.mediaMetadata.title?.toString()
                ?.takeIf { it.isNotBlank() }
                ?: currentUri.lastPathSegment?.substringAfterLast('/')
                        ?: ""
            val hasVideoTrack = controller.currentTracks.groups.any {
                it.type == C.TRACK_TYPE_VIDEO && it.length > 0
            }
            isAudioOnly = isExplicitAudioUri(currentUri) || (
                    controller.playbackState == Player.STATE_READY &&
                            controller.videoSize.width == 0 &&
                            controller.videoSize.height == 0 &&
                            !hasVideoTrack
                    )
            return@LaunchedEffect
        }

        handledRequestId = request.requestId
        val api = PlayerApi(Intent(Intent.ACTION_VIEW, request.uri))
        val mediaItemsAndIndex = withContext(Dispatchers.Default) {
            val explicitList = request.playlist?.map { it.toString() }.orEmpty()
            val anchorUri = requestedMediaContentUri ?: request.uri
            val playlist = explicitList.takeIf { it.isNotEmpty() }
                ?: viewModel.getPlaylistFromUri(uri = anchorUri)
                    .map { it.uriString }
                    .toMutableList()
                    .apply {
                        if (isEmpty()) {
                            add(anchorUri.toString())
                        } else if (!contains(anchorUri.toString())) {
                            val anchorPath = withContext<String?>(Dispatchers.IO) {
                                context.getPath(anchorUri)
                            }
                            val matchingIdx = if (anchorPath != null) {
                                indexOfFirst { itemUriStr ->
                                    context.getPath(itemUriStr.toUri()) == anchorPath
                                }
                            } else {
                                -1
                            }
                            if (matchingIdx >= 0) {
                                set(matchingIdx, anchorUri.toString())
                            } else {
                                add(index = 0, element = anchorUri.toString())
                            }
                        }
                    }

            val indexToPlay = playlist.indexOfFirst {
                it == anchorUri.toString()
            }.takeIf { it >= 0 } ?: 0

            val items = api.createMediaItems(
                playlist = playlist,
                selectedIndex = indexToPlay,
                subtitles = emptyList(),
            )
            items to indexToPlay
        }

        val (items, indexToPlay) = mediaItemsAndIndex
        controller.setMediaItems(items, indexToPlay, C.TIME_UNSET)
        controller.playWhenReady = true
        controller.prepare()
    }

    NextPlayerTheme(
        darkTheme = true,
        dynamicColor = preferences.useDynamicColors,
        customColor = preferences.customThemeColor,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            if (isAudioOnly) {
                AudioArtworkStage(
                    player = player,
                    mediaUri = activeMediaUri,
                    fallbackTitle = activeMediaTitle,
                    audioDecoderMode = uiState.decoderServiceState.audioMode ?: DecoderMode.AUTO,
                    pictureInPictureState = pictureInPictureState,
                    isInPictureInPicture = isInPictureInPicture,
                    onSetAudioDecoderMode = { mode ->
                        scope.launch { mediaController?.setAudioDecoderMode(mode = mode) }
                    },
                    onNavigateUp = ::handleNavigateUp,
                    onPlayInBackground = ::minimizeToBackground,
                )
            } else {
                MediaPlayerScreen(
                    viewModel = viewModel,
                    player = player,
                    api = null,
                    externalPictureInPictureState = pictureInPictureState,
                )
            }
        }
    }
}
