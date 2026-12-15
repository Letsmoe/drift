package dev.letsmoe.drift.auto

import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.library.LibraryState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

const val ACTION_LIKE = "dev.letsmoe.drift.auto.LIKE"
const val ACTION_SHUFFLE = "dev.letsmoe.drift.auto.SHUFFLE"

/** What the Auto player screen needs to draw its two buttons. */
private data class ActionState(val videoId: String?, val shuffle: Boolean, val liked: Boolean)

/**
 * The heart and shuffle buttons of the Auto player. The phone notification does not get them, so
 * it looks as it did before; Media3 sends the buttons to every other controller.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class AutoPlayerActions(
    private val core: DriftCore,
    private val libraryState: LibraryState,
    private val scope: CoroutineScope,
) {
    val sessionCommands: List<SessionCommand> = listOf(
        SessionCommand(ACTION_LIKE, Bundle.EMPTY),
        SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY),
    )

    /** Keeps the buttons in step with the current song, its heart and the shuffle mode. */
    fun start(session: MediaSession) {
        scope.launch {
            actionStates().collect { state -> publish(session, state) }
        }
    }

    private fun actionStates() = combine(core.queueState, libraryState.likedVideoIds) { queue, likedIds ->
        val videoId = queue.currentEntry?.track?.videoId
        ActionState(videoId, queue.shuffle, videoId != null && videoId in likedIds)
    }.distinctUntilChanged()

    private fun publish(session: MediaSession, state: ActionState) {
        val videoId = state.videoId
        if (videoId != null) {
            // Looked up ahead, so a tap on the heart knows whether it likes or unlikes.
            libraryState.ensureRatings(listOf(videoId))
        }
        session.setMediaButtonPreferences(buttons(state))
        withdrawFromNotification(session)
    }

    // The broadcast above reaches the notification's controller as well; the phone keeps its old buttons.
    private fun withdrawFromNotification(session: MediaSession) {
        val notificationController = session.mediaNotificationControllerInfo
        if (notificationController != null) {
            session.setMediaButtonPreferences(notificationController, emptyList())
        }
    }

    /** The buttons for a controller that connects now. */
    fun currentButtons(): List<CommandButton> {
        val queue = core.queueState.value
        val videoId = queue.currentEntry?.track?.videoId
        val liked = videoId != null && videoId in libraryState.likedVideoIds.value
        return buttons(ActionState(videoId, queue.shuffle, liked))
    }

    private fun buttons(state: ActionState): List<CommandButton> {
        return listOf(likeButton(state.liked), shuffleButton(state.shuffle))
    }

    private fun likeButton(liked: Boolean): CommandButton {
        if (liked) {
            return CommandButton.Builder(CommandButton.ICON_HEART_FILLED)
                .setDisplayName("Remove from liked songs")
                .setSessionCommand(sessionCommands[0])
                .build()
        }
        return CommandButton.Builder(CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName("Like")
            .setSessionCommand(sessionCommands[0])
            .build()
    }

    private fun shuffleButton(shuffle: Boolean): CommandButton {
        if (shuffle) {
            return CommandButton.Builder(CommandButton.ICON_SHUFFLE_ON)
                .setDisplayName("Shuffle off")
                .setSessionCommand(sessionCommands[1])
                .build()
        }
        return CommandButton.Builder(CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName("Shuffle on")
            .setSessionCommand(sessionCommands[1])
            .build()
    }

    /** Runs a button press; false when [customAction] is not one of ours. */
    fun perform(customAction: String): Boolean {
        when (customAction) {
            ACTION_LIKE -> toggleLikeOfCurrentSong()
            ACTION_SHUFFLE -> toggleShuffle()
            else -> return false
        }
        return true
    }

    private fun toggleLikeOfCurrentSong() {
        val entry = core.queueState.value.currentEntry
        if (entry == null) {
            return
        }
        libraryState.toggleLike(entry.track, entry.kind)
    }

    private fun toggleShuffle() {
        scope.launch {
            try {
                core.queueSetShuffle(!core.queueState.value.shuffle)
            } catch (error: Exception) {
                // The button keeps its old state, which is what the queue still has.
            }
        }
    }
}
