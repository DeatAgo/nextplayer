package dev.anilbeesetti.nextplayer

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.OrientationEventListener
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
import dev.anilbeesetti.nextplayer.core.common.service.system.SystemService
import dev.anilbeesetti.nextplayer.core.media.services.MediaOperationsService
import dev.anilbeesetti.nextplayer.core.model.ThemeConfig
import dev.anilbeesetti.nextplayer.core.ui.components.LocalMiniPlayerBottomPadding
import dev.anilbeesetti.nextplayer.core.ui.components.LocalNavigationBottomPadding
import dev.anilbeesetti.nextplayer.core.ui.components.LocalTopLevelBottomBarVisibleSetter
import dev.anilbeesetti.nextplayer.core.ui.components.LocalTopLevelFabSetter
import dev.anilbeesetti.nextplayer.core.ui.components.TopLevelFabState
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusRing
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.BackgroundMiniPlayerHost
import dev.anilbeesetti.nextplayer.feature.player.EmbeddedPlayerOverlay
import dev.anilbeesetti.nextplayer.feature.player.InAppPlaybackManager
import dev.anilbeesetti.nextplayer.navigation.NextNavigationBar
import dev.anilbeesetti.nextplayer.navigation.NextNavigationRail
import dev.anilbeesetti.nextplayer.navigation.TopLevelDestination
import dev.anilbeesetti.nextplayer.navigation.TopLevelNavState
import dev.anilbeesetti.nextplayer.navigation.mediaNavGraph
import dev.anilbeesetti.nextplayer.navigation.moreNavGraph
import dev.anilbeesetti.nextplayer.navigation.navigationTransition
import dev.anilbeesetti.nextplayer.navigation.navigationTransitionModifier
import dev.anilbeesetti.nextplayer.navigation.networkNavGraph
import dev.anilbeesetti.nextplayer.navigation.openPlaylist
import dev.anilbeesetti.nextplayer.navigation.playlistNavGraph
import dev.anilbeesetti.nextplayer.navigation.rememberTopLevelNavState
import dev.anilbeesetti.nextplayer.navigation.settingsNavGraph
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : FragmentActivity() {

    companion object {
        private const val KEY_LAST_PLAYER_LANDSCAPE = "last_player_landscape"
        private const val KEY_PRIMED_LANDSCAPE_FROM_SENSOR = "primed_landscape_from_sensor"
    }

    private val mediaOperationsService: MediaOperationsService by inject()

    private val systemService: SystemService by inject()

    private val viewModel: MainViewModel by viewModel()

    private var pendingPlaylistId by mutableStateOf<Long?>(value = null)
    private var darkSystemBars = false
    private var isInPictureInPicture by mutableStateOf(value = false)
    private var lastPlayerLandscape = false
    private var isPrimedLandscapeFromSensor = false
    private var orientationEventListener: OrientationEventListener? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingPlaylistId = PlaylistShortcut.playlistId(intent = intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LAST_PLAYER_LANDSCAPE, lastPlayerLandscape)
        outState.putBoolean(KEY_PRIMED_LANDSCAPE_FROM_SENSOR, isPrimedLandscapeFromSensor)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (InAppPlaybackManager.activeRequest != null &&
            !isInPictureInPictureMode &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            lastPlayerLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
    }

    override fun onStart() {
        super.onStart()
        if (InAppPlaybackManager.activeRequest != null &&
            !isInPictureInPictureMode &&
            lastPlayerLandscape &&
            requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR
        ) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            isPrimedLandscapeFromSensor = true
        }
    }

    override fun onResume() {
        super.onResume()
        if (isPrimedLandscapeFromSensor &&
            InAppPlaybackManager.activeRequest != null &&
            !isInPictureInPictureMode
        ) {
            orientationEventListener?.enable()
        }
    }

    override fun onPause() {
        orientationEventListener?.disable()
        if (InAppPlaybackManager.activeRequest != null &&
            !isInPictureInPictureMode &&
            !isChangingConfigurations
        ) {
            lastPlayerLandscape =
                resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (lastPlayerLandscape &&
                requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR
            ) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                isPrimedLandscapeFromSensor = true
            }
        }
        super.onPause()
    }

    override fun onDestroy() {
        orientationEventListener?.disable()
        orientationEventListener = null
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPictureInPicture = isInPictureInPictureMode
        if (!isInPictureInPictureMode) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            if (InAppPlaybackManager.activeRequest != null) {
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            }
            if (isPrimedLandscapeFromSensor && InAppPlaybackManager.activeRequest != null) {
                orientationEventListener?.enable()
            }
        } else {
            orientationEventListener?.disable()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition {
            viewModel.state.value is MainActivityUiState.Loading
        }
        splashScreen.setOnExitAnimationListener { splashView ->
            splashView.remove()
        }
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            pendingPlaylistId = PlaylistShortcut.playlistId(intent = intent)
        } else {
            lastPlayerLandscape = savedInstanceState.getBoolean(KEY_LAST_PLAYER_LANDSCAPE, false)
            isPrimedLandscapeFromSensor =
                savedInstanceState.getBoolean(KEY_PRIMED_LANDSCAPE_FROM_SENSOR, false)
        }
        isInPictureInPicture = isInPictureInPictureMode
        systemService.initialize(activity = this@MainActivity)
        mediaOperationsService.initialize(activity = this@MainActivity)

        orientationEventListener = object : OrientationEventListener(this) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                if (!isPrimedLandscapeFromSensor) return
                if (InAppPlaybackManager.activeRequest == null || isInPictureInPictureMode) {
                    isPrimedLandscapeFromSensor = false
                    disable()
                    return
                }
                val isUprightPortrait =
                    orientation <= 30 || orientation >= 330 || orientation in 150..210
                if (isUprightPortrait) {
                    isPrimedLandscapeFromSensor = false
                    disable()
                    if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
                    }
                }
            }
        }

        darkSystemBars = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT,
                detectDarkMode = { darkSystemBars },
            ),
            navigationBarStyle = SystemBarStyle.auto(
                lightScrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT,
                detectDarkMode = { darkSystemBars },
            ),
        )

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle(
                initialValue = MainActivityUiState.Loading,
            )
            val shouldUseDarkTheme = shouldUseDarkTheme(state = state)

            SideEffect {
                darkSystemBars = shouldUseDarkTheme
                WindowCompat.getInsetsController(
                    window,
                    window.decorView,
                ).apply {
                    isAppearanceLightStatusBars = !shouldUseDarkTheme
                    isAppearanceLightNavigationBars = !shouldUseDarkTheme
                }
            }

            NextPlayerTheme(
                darkTheme = shouldUseDarkTheme,
                highContrastDarkTheme = shouldUseHighContrastDarkTheme(state = state),
                dynamicColor = shouldUseDynamicTheming(state = state),
                customColor = shouldUseCustomColor(state = state),
            ) {
                val surfaceContainerColor = MaterialTheme.colorScheme.surfaceContainer
                SideEffect {
                    window.decorView.setBackgroundColor(surfaceContainerColor.toArgb())
                }

                val activePlaybackRequest = InAppPlaybackManager.activeRequest

                LaunchedEffect(activePlaybackRequest != null) {
                    if (activePlaybackRequest == null) {
                        lastPlayerLandscape = false
                        isPrimedLandscapeFromSensor = false
                        orientationEventListener?.disable()
                    }
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }

                val navState = rememberTopLevelNavState()

                LaunchedEffect(key1 = pendingPlaylistId) {
                    pendingPlaylistId?.let { playlistId ->
                        navState.openPlaylist(playlistId = playlistId)
                        pendingPlaylistId = null
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    val suppressBackgroundLayout =
                        isInPictureInPicture && activePlaybackRequest != null
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .thenIf(suppressBackgroundLayout) {
                                layout { _, constraints ->
                                    layout(constraints.maxWidth, constraints.maxHeight) {}
                                }
                            },
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        val mediaStack = navState.backStacks.getValue(TopLevelDestination.MEDIA.route)
                        val playlistStack = navState.backStacks.getValue(
                            TopLevelDestination.PLAYLISTS.route,
                        )
                        val networkStack = navState.backStacks.getValue(
                            TopLevelDestination.NETWORK.route,
                        )
                        val moreStack = navState.backStacks.getValue(TopLevelDestination.MORE.route)

                        val provider = entryProvider {
                            mediaNavGraph(
                                context = this@MainActivity,
                                backStack = mediaStack,
                            )
                            playlistNavGraph(
                                context = this@MainActivity,
                                backStack = playlistStack,
                            )
                            networkNavGraph(
                                context = this@MainActivity,
                                backStack = networkStack,
                            )
                            moreNavGraph(
                                context = this@MainActivity,
                                backStack = moreStack,
                            )
                            settingsNavGraph(backStack = navState.currentStack)
                        }

                        val topLevelFabStates =
                            remember { mutableStateMapOf<String, TopLevelFabState>() }
                        var showTopLevelBottomBar by remember { mutableStateOf(value = true) }
                        NavigationLayout(
                            state = navState,
                            fabStates = topLevelFabStates,
                            showBottomBar = showTopLevelBottomBar,
                            isInPictureInPicture = isInPictureInPicture,
                        ) { layoutPaddingValues, miniPlayerBottomPadding ->
                            val railPadding = layoutPaddingValues.calculateStartPadding(
                                LocalLayoutDirection.current,
                            )
                            val navigationInsetsDecorator = remember(
                                navState,
                                railPadding,
                            ) {
                                NavEntryDecorator { entry ->
                                    Box(
                                        navState.navigationTransitionModifier(entry).thenIf(
                                            navState.topLevelContentKeys.contains(entry.contentKey),
                                        ) {
                                            padding(start = railPadding)
                                                .consumeWindowInsets(
                                                    WindowInsets.displayCutout.only(
                                                        WindowInsetsSides.Start,
                                                    ),
                                                )
                                        },
                                    ) { entry.Content() }
                                }
                            }
                            CompositionLocalProvider(
                                LocalNavigationBottomPadding provides
                                        layoutPaddingValues.calculateBottomPadding(),
                                LocalMiniPlayerBottomPadding provides
                                        miniPlayerBottomPadding,
                                LocalTopLevelBottomBarVisibleSetter provides
                                        { showTopLevelBottomBar = it },
                                LocalTopLevelFabSetter provides { key, state ->
                                    if (state == null) {
                                        topLevelFabStates.remove(key = key)
                                    } else {
                                        topLevelFabStates[key] = state
                                    }
                                },
                            ) {
                                NavDisplay(
                                    entries = navState.rememberEntries(
                                        entryProvider = provider,
                                        entryDecorator = navigationInsetsDecorator,
                                    ),
                                    onBack = { navState.goBack() },
                                    transitionSpec = {
                                        navState.navigationTransition(
                                            initialState = initialState,
                                            targetState = targetState,
                                        )
                                    },
                                    popTransitionSpec = {
                                        navState.navigationTransition(
                                            initialState = initialState,
                                            targetState = targetState,
                                        )
                                    },
                                    predictivePopTransitionSpec = {
                                        navState.navigationTransition(
                                            initialState = initialState,
                                            targetState = targetState,
                                            isPredictive = true,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    activePlaybackRequest?.let { playbackRequest ->
                        EmbeddedPlayerOverlay(
                            request = playbackRequest,
                            isInPictureInPicture = isInPictureInPicture,
                            onClose = { InAppPlaybackManager.close() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun NavigationLayout(
    modifier: Modifier = Modifier,
    state: TopLevelNavState,
    fabStates: SnapshotStateMap<String, TopLevelFabState>,
    showBottomBar: Boolean,
    isInPictureInPicture: Boolean = false,
    content: @Composable (PaddingValues, Dp) -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isTv = context.isTelevision
    val density = LocalDensity.current
    var railWidth by remember(density) { mutableStateOf(0.dp) }
    var miniPlayerHeight by remember(density) { mutableStateOf(0.dp) }
    val contentFocusRequester = remember { FocusRequester() }
    val fabFocusRequester = remember { FocusRequester() }
    val isLandscapeWindow = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            configuration.screenWidthDp > configuration.screenHeightDp
    val showNavRail = isTv ||
            configuration.screenWidthDp >= 600 ||
            isLandscapeWindow
    val showNavigation =
        state.currentStack.lastOrNull()?.let { state.topLevelContentKeys.contains(element = it) } ==
                true
    LaunchedEffect(showNavRail, showNavigation) {
        if (!showNavRail || !showNavigation) {
            railWidth = 0.dp
        }
    }
    val effectiveRailWidth = if (showNavRail && showNavigation) railWidth else 0.dp
    val selectedFabState = state.destinations[state.selectedIndex].fabKey?.let(
        block = fabStates::get,
    )
    var displayedFabState by remember { mutableStateOf<TopLevelFabState?>(value = null) }
    LaunchedEffect(key1 = selectedFabState) { selectedFabState?.let { displayedFabState = it } }

    val detailFabState = fabStates.entries
        .lastOrNull { it.key.startsWith("detail_fab:") }
        ?.value
    val isNavBarVisible = showNavigation && !showNavRail && showBottomBar
    val isolatedFabState = when {
        !showBottomBar -> null
        !showNavigation -> detailFabState
        showNavRail -> selectedFabState
        else -> null
    }
    val showIsolatedFab = isolatedFabState != null

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = modifier,
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = isNavBarVisible,
                        enter = fadeIn() + slideInVertically { it },
                        exit = fadeOut() + slideOutVertically { it },
                    ) {
                        Box(
                            modifier = Modifier.thenIf(miniPlayerHeight > 0.dp) {
                                consumeWindowInsets(WindowInsets.navigationBars)
                            },
                        ) {
                            NextNavigationBar(
                                state = state,
                                fabState = displayedFabState,
                                contentFocusRequester = contentFocusRequester,
                                fabFocusRequester = fabFocusRequester,
                                showFabOnly = showNavRail,
                            )
                        }
                    }

                    if (InAppPlaybackManager.activeRequest == null && !isInPictureInPicture) {
                        Box(
                            modifier = Modifier.onSizeChanged {
                                miniPlayerHeight = with(density) { it.height.toDp() }
                            },
                        ) {
                            BackgroundMiniPlayerHost(
                                applyNavigationBarPadding = true,
                                startPadding = effectiveRailWidth,
                            )
                        }
                    } else {
                        LaunchedEffect(Unit) { miniPlayerHeight = 0.dp }
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentWindowInsets = WindowInsets(0.dp),
            content = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .thenIf(condition = isTv) {
                            focusRequester(focusRequester = contentFocusRequester)
                                .focusProperties {
                                    onExit = {
                                        if (requestedFocusDirection == FocusDirection.Down &&
                                            showBottomBar &&
                                            (displayedFabState != null || isolatedFabState != null)
                                        ) {
                                            fabFocusRequester.requestFocus()
                                        }
                                    }
                                }
                                .focusGroup()
                        },
                ) {
                    content(
                        PaddingValues(
                            start = effectiveRailWidth,
                            bottom = it.calculateBottomPadding(),
                        ),
                        miniPlayerHeight,
                    )
                }
            },
        )

        AnimatedVisibility(
            visible = showIsolatedFab,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.End),
                )
                .windowInsetsPadding(
                    WindowInsets.navigationBars.only(WindowInsetsSides.End),
                )
                .padding(
                    end = 16.dp,
                    bottom = if (miniPlayerHeight > 4.dp) miniPlayerHeight + 16.dp else 16.dp,
                )
                .thenIf(miniPlayerHeight <= 4.dp) {
                    navigationBarsPadding()
                },
            enter = fadeIn(animationSpec = tween(durationMillis = 120)) +
                    scaleIn(initialScale = 0.9f, animationSpec = tween(durationMillis = 120)),
            exit = fadeOut(animationSpec = tween(durationMillis = 90)) +
                    scaleOut(targetScale = 0.9f, animationSpec = tween(durationMillis = 90)),
        ) {
            isolatedFabState?.let { fab ->
                FloatingActionButton(
                    onClick = fab.onClick,
                    modifier = Modifier
                        .testTag(tag = "top_level_fab")
                        .focusRequester(fabFocusRequester)
                        .tvFocusRing(shape = MaterialTheme.shapes.large)
                        .focusProperties {
                            if (isTv) {
                                up = fab.upFocusRequester.takeUnless { it == FocusRequester.Default }
                                    ?: contentFocusRequester
                            }
                        },
                    shape = MaterialTheme.shapes.large,
                ) {
                    AnimatedContent(
                        targetState = fab,
                        transitionSpec = {
                            fadeIn(
                                animationSpec = tween(
                                    durationMillis = 200,
                                    easing = FastOutSlowInEasing,
                                ),
                            ) + scaleIn(
                                animationSpec = tween(
                                    durationMillis = 200,
                                    easing = FastOutSlowInEasing,
                                ),
                                initialScale = 0.25f,
                            ) togetherWith fadeOut(
                                animationSpec = tween(
                                    durationMillis = 200,
                                    easing = FastOutSlowInEasing,
                                ),
                            ) + scaleOut(
                                animationSpec = tween(
                                    durationMillis = 200,
                                    easing = FastOutSlowInEasing,
                                ),
                                targetScale = 0.25f,
                            )
                        },
                        label = "fab_icon_swap",
                    ) { currentFab ->
                        Icon(
                            imageVector = currentFab.icon,
                            contentDescription = null,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showNavRail && showNavigation,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start),
        ) {
            NextNavigationRail(
                state = state,
                modifier = Modifier.onSizeChanged {
                    railWidth =
                        with(receiver = density) { it.width.toDp() }
                },
            )
        }
    }
}

@Composable
fun shouldUseDarkTheme(state: MainActivityUiState): Boolean = when (state) {
    MainActivityUiState.Loading -> isSystemInDarkTheme()

    is MainActivityUiState.Success -> when (state.preferences.themeConfig) {
        ThemeConfig.SYSTEM -> isSystemInDarkTheme()
        ThemeConfig.OFF -> false
        ThemeConfig.ON -> true
    }
}

@Composable
fun shouldUseHighContrastDarkTheme(state: MainActivityUiState): Boolean = when (state) {
    MainActivityUiState.Loading -> false
    is MainActivityUiState.Success -> state.preferences.useHighContrastDarkTheme
}

@Composable
fun shouldUseDynamicTheming(state: MainActivityUiState): Boolean = when (state) {
    MainActivityUiState.Loading -> false
    is MainActivityUiState.Success -> state.preferences.useDynamicColors
}

@Composable
fun shouldUseCustomColor(state: MainActivityUiState): Int? = when (state) {
    MainActivityUiState.Loading -> null
    is MainActivityUiState.Success -> state.preferences.customThemeColor
}
