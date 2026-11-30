package dev.anilbeesetti.nextplayer.feature.player

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class InAppPlaybackRequest(
    val uri: Uri,
    val playlist: List<Uri>? = null,
    val resumeExistingSession: Boolean = false,
    val requestId: Long = System.nanoTime(),
)

object InAppPlaybackManager {
    var activeRequest by mutableStateOf<InAppPlaybackRequest?>(null)
        private set

    fun play(
        uri: Uri,
        playlist: List<Uri>? = null,
        resumeExistingSession: Boolean = false,
    ) {
        activeRequest = InAppPlaybackRequest(
            uri = uri,
            playlist = playlist,
            resumeExistingSession = resumeExistingSession,
        )
    }

    fun close() {
        activeRequest = null
    }
}
