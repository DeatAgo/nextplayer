package dev.anilbeesetti.nextplayer.navigation

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.core.net.toUri
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.PlaylistShortcut
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.player.InAppPlaybackManager
import dev.anilbeesetti.nextplayer.feature.playlist.navigation.PlaylistDetailRoute
import dev.anilbeesetti.nextplayer.feature.playlist.navigation.PlaylistListRoute
import dev.anilbeesetti.nextplayer.feature.playlist.navigation.navigateToPlaylistDetail
import dev.anilbeesetti.nextplayer.feature.playlist.navigation.playlistDetailEntry
import dev.anilbeesetti.nextplayer.feature.playlist.navigation.playlistListEntry
import dev.anilbeesetti.nextplayer.settings.navigation.navigateToSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

private val playlistPlaybackScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

fun EntryProviderScope<NavKey>.playlistNavGraph(
    context: Context,
    backStack: NavBackStack<NavKey>,
) {
    playlistListEntry(
        onPlaylistClick = backStack::navigateToPlaylistDetail,
        onSettingsClick = backStack::navigateToSettings,
        onAddToHomeScreen = if (PlaylistShortcut.isSupported(context = context)) {
            { playlist ->
                if (!PlaylistShortcut.requestPin(
                        context = context,
                        playlist = playlist,
                    )
                ) {
                    Toast.makeText(
                        context,
                        R.string.playlist_shortcut_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        } else {
            null
        },
    )

    playlistDetailEntry(
        onNavigateUp = { backStack.removeLastIfNotRoot() },
        onPlayPlaylist = { playlistId, startUri ->
            startPlaylistPlayback(
                playlistId = playlistId,
                startUri = startUri,
            )
        },
    )
}

internal fun TopLevelNavState.openPlaylist(playlistId: Long) {
    val playlistStack = backStacks.getValue(key = PlaylistListRoute)
    playlistStack.clear()
    playlistStack.add(element = PlaylistListRoute)
    playlistStack.add(element = PlaylistDetailRoute(playlistId = playlistId))
    switchTo(route = PlaylistListRoute)
}

internal fun startPlaylistPlayback(playlistId: Long, startUri: Uri) {
    playlistPlaybackScope.launch {
        val playlistRepository = GlobalContext.get().get<PlaylistRepository>()
        val uris = playlistRepository.observePlaylist(playlistId)
            .firstOrNull()
            ?.items
            ?.map { it.uri.toUri() }
            .orEmpty()

        InAppPlaybackManager.play(
            uri = startUri,
            playlist = uris.takeIf { it.isNotEmpty() },
        )
    }
}
