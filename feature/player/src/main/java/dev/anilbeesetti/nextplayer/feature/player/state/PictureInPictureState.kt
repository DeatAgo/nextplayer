package dev.anilbeesetti.nextplayer.feature.player.state

import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Process
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.DisposableEffectResult
import androidx.compose.runtime.DisposableEffectScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.PictureInPictureParamsCompat
import androidx.core.content.ContextCompat
import androidx.core.content.ContextCompat.getSystemService
import androidx.core.net.toUri
import androidx.core.pip.PictureInPictureDelegate
import androidx.core.pip.VideoPlaybackPictureInPicture
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Player
import androidx.media3.common.listen
import dev.anilbeesetti.nextplayer.core.common.extensions.isPipFeatureSupported
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR

@Composable
fun rememberPictureInPictureState(
    player: Player?,
    autoEnter: Boolean = true,
): PictureInPictureState {
    val activity = LocalActivity.current
    val pictureInPictureState = remember(activity) {
        PictureInPictureState(
            initialPlayer = player,
            activity = activity as ComponentActivity,
            autoEnter = autoEnter,
        )
    }
    pictureInPictureState.player = player
    pictureInPictureState.autoEnter = autoEnter

    DisposableEffect(key1 = activity) {
        pictureInPictureState.handleListeners(disposableEffectScope = this)
    }
    LaunchedEffect(key1 = player, key2 = autoEnter) {
        pictureInPictureState.observe()
    }
    return pictureInPictureState
}

@Stable
class PictureInPictureState(
    initialPlayer: Player?,
    private val activity: ComponentActivity,
    autoEnter: Boolean = true,
) {
    var player: Player? by mutableStateOf(initialPlayer)
    var autoEnter: Boolean by mutableStateOf(autoEnter)

    companion object {
        private const val PIP_INTENT_ACTION = "pip_action"
        private const val PIP_INTENT_ACTION_CODE = "pip_action_code"
        private const val PIP_ACTION_PLAY = 1
        private const val PIP_ACTION_PAUSE = 2
        private const val PIP_ACTION_NEXT = 3
        private const val PIP_ACTION_PREVIOUS = 4
    }

    val isPipSupported: Boolean = activity.isPipFeatureSupported

    val hasPipPermission: Boolean
        get() = if (isPipSupported) {
            val appOps = getSystemService(
                activity,
                AppOpsManager::class.java,
            ) ?: return true
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                Process.myUid(),
                activity.packageName,
            ) == AppOpsManager.MODE_ALLOWED
        } else {
            true
        }

    var isInPictureInPictureMode: Boolean by mutableStateOf(value = false)
        private set

    var isEnteringPictureInPicture: Boolean by mutableStateOf(value = false)
        private set

    private val pictureInPicture: VideoPlaybackPictureInPicture? = if (isPipSupported) {
        VideoPlaybackPictureInPicture(
            provider = activity,
            ContextCompat.getMainExecutor(activity),
        )
    } else {
        null
    }

    private val aspectRatio: Rational = Rational(16, 9)
    private var sourceRectHint: Rect? = null
    private var actions: List<RemoteAction> = emptyList()
    private var isDisposed = false
    private var isForegroundResumed = true

    fun setVideoViewRect(rect: Rect) {
        if (pictureInPicture == null || isDisposed) return
        if (activity.isInPictureInPictureMode && !isInPictureInPictureMode) return
        if (rect.width() <= 0 || rect.height() <= 0) return

        val newSourceRectHint = Rect(rect)
        if (newSourceRectHint != sourceRectHint) {
            sourceRectHint = newSourceRectHint
            applyPictureInPictureParams()
        }
    }

    fun enterPictureInPictureMode(): Boolean {
        if (!isPipSupported || isDisposed || isInPictureInPictureMode) return false
        isEnteringPictureInPicture = true
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        updatePictureInPictureActions()
        val params = buildPictureInPictureParams(forceEnable = true)
        val result = runCatching {
            pictureInPicture?.setPictureInPictureParams(pictureInPictureParamsCompat = params)
            activity.enterPictureInPictureMode(params = params)
        }
        if (result.isFailure) {
            isEnteringPictureInPicture = false
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        return result.isSuccess
    }

    fun openPictureInPictureSettings() {
        val intent = Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS").apply {
            data = "package:${activity.packageName}".toUri()
        }
        activity.startActivity(intent)
    }

    fun handleListeners(disposableEffectScope: DisposableEffectScope): DisposableEffectResult =
        with(receiver = disposableEffectScope) {
            val pipBroadcastReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent == null || intent.action != PIP_INTENT_ACTION) return
                    val activePlayer = player ?: return
                    when (
                        intent.getIntExtra(
                            PIP_INTENT_ACTION_CODE,
                            0,
                        )
                    ) {
                        PIP_ACTION_PLAY -> activePlayer.play()
                        PIP_ACTION_PAUSE -> activePlayer.pause()
                        PIP_ACTION_NEXT -> activePlayer.seekToNext()
                        PIP_ACTION_PREVIOUS -> activePlayer.seekToPrevious()
                    }
                }
            }

            val eventListener = object : PictureInPictureDelegate.OnPictureInPictureEventListener {
                override fun onPictureInPictureEvent(
                    event: PictureInPictureDelegate.Event,
                    config: Configuration?,
                ) {
                    when (event) {
                        PictureInPictureDelegate.Event.ENTER_ANIMATION_START,
                        PictureInPictureDelegate.Event.ENTERED,
                            -> onEnterPictureInPictureMode(receiver = pipBroadcastReceiver)

                        PictureInPictureDelegate.Event.EXITED -> onExitPictureInPictureMode(
                            receiver = pipBroadcastReceiver,
                        )

                        else -> Unit
                    }
                }
            }

            val lifecycleObserver = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        isForegroundResumed = true
                        isEnteringPictureInPicture = false
                        if (!activity.isInPictureInPictureMode) {
                            if (isInPictureInPictureMode) {
                                onExitPictureInPictureMode(receiver = pipBroadcastReceiver)
                            }
                            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                        applyPictureInPictureParams()
                    }

                    Lifecycle.Event.ON_PAUSE -> {
                        isForegroundResumed = false
                        applyPictureInPictureParams()
                    }

                    else -> Unit
                }
            }

            activity.lifecycle.addObserver(lifecycleObserver)
            pictureInPicture?.addOnPictureInPictureEventListener(
                ContextCompat.getMainExecutor(activity),
                listener = eventListener,
            )

            return onDispose {
                isForegroundResumed = false
                isEnteringPictureInPicture = false
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                applyPictureInPictureParams()
                isDisposed = true
                activity.lifecycle.removeObserver(lifecycleObserver)
                pictureInPicture?.removeOnPictureInPictureEventListener(listener = eventListener)
                pictureInPicture?.close()
                runCatching { activity.unregisterReceiver(pipBroadcastReceiver) }
            }
        }

    suspend fun observe() {
        updatePictureInPictureActions()
        applyPictureInPictureParams()

        val activePlayer = player ?: return
        activePlayer.listen { events ->
            if (events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                )
            ) {
                updatePictureInPictureActions()
                applyPictureInPictureParams()
            }
        }
    }

    private fun onEnterPictureInPictureMode(receiver: BroadcastReceiver) {
        isEnteringPictureInPicture = false
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (isInPictureInPictureMode) return
        isInPictureInPictureMode = true
        ContextCompat.registerReceiver(
            activity,
            receiver,
            IntentFilter(PIP_INTENT_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun onExitPictureInPictureMode(receiver: BroadcastReceiver) {
        isEnteringPictureInPicture = false
        isInPictureInPictureMode = false
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        runCatching { activity.unregisterReceiver(receiver) }
        applyPictureInPictureParams()
    }

    private fun updatePictureInPictureActions() {
        if (pictureInPicture == null || isDisposed) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        actions = listOf(
            createPipAction(
                context = activity,
                title = "skip to previous",
                icon = coreUiR.drawable.ic_skip_prev,
                actionCode = PIP_ACTION_PREVIOUS,
            ),
            if (player?.isPlaying == true) {
                createPipAction(
                    context = activity,
                    title = "pause",
                    icon = coreUiR.drawable.ic_pause,
                    actionCode = PIP_ACTION_PAUSE,
                )
            } else {
                createPipAction(
                    context = activity,
                    title = "play",
                    icon = coreUiR.drawable.ic_play,
                    actionCode = PIP_ACTION_PLAY,
                )
            },
            createPipAction(
                context = activity,
                title = "skip to next",
                icon = coreUiR.drawable.ic_skip_next,
                actionCode = PIP_ACTION_NEXT,
            ),
        )
    }

    private fun buildPictureInPictureParams(forceEnable: Boolean = false): PictureInPictureParamsCompat =
        PictureInPictureParamsCompat.Builder().apply {
            setActions(actions = actions)
            setSeamlessResizeEnabled(seamlessResizeEnabled = true)
            setEnabled(
                enabled = !isDisposed &&
                        !activity.isFinishing &&
                        (forceEnable || (isForegroundResumed && autoEnter && player?.isPlaying == true)),
            )
            setAspectRatio(aspectRatio = aspectRatio)
            sourceRectHint?.let { setSourceRectHint(sourceRectHint = it) }
        }.build()

    private fun applyPictureInPictureParams() {
        val pictureInPicture = pictureInPicture ?: return
        if (isDisposed) return
        try {
            pictureInPicture.setPictureInPictureParams(
                pictureInPictureParamsCompat = buildPictureInPictureParams(),
            )
        } catch (e: IllegalStateException) {
            e.printStackTrace()
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun createPipAction(
        context: Context,
        title: String,
        @DrawableRes icon: Int,
        actionCode: Int,
    ): RemoteAction = RemoteAction(
        Icon.createWithResource(
            context,
            icon,
        ),
        title,
        title,
        PendingIntent.getBroadcast(
            context,
            actionCode,
            Intent(PIP_INTENT_ACTION).apply {
                putExtra(
                    PIP_INTENT_ACTION_CODE,
                    actionCode,
                )
                setPackage(context.packageName)
            },
            PendingIntent.FLAG_IMMUTABLE,
        ),
    )
}
