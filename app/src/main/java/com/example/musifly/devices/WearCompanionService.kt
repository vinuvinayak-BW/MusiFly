package com.example.musifly.devices

import android.content.ComponentName
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.musifly.MusicPlaybackService
import com.example.musifly.social.PrivacySettingsRepository
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Phone-side companion bridge for the Wear OS app.
 * Handles state requests and remote commands (play/pause, skip, seek, shuffle, private mode)
 * forwarded from a paired watch over the Wearable Data Layer.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class WearCompanionService : WearableListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val publisher by lazy { WearStatePublisher(applicationContext) }
    private val privacyRepository by lazy { PrivacySettingsRepository(applicationContext) }

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val pendingActions = mutableListOf<(MediaController) -> Unit>()
    private var privateSessionActive = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = publishState()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = publishState()
        override fun onPlaybackStateChanged(playbackState: Int) = publishState()
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) = publishState()

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = publishState()
        override fun onRepeatModeChanged(repeatMode: Int) = publishState()
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            WearProtocol.PATH_REQUEST_STATE -> ensureController { publishState() }
            WearProtocol.PATH_COMMAND -> {
                val payload = runCatching { String(messageEvent.data, Charsets.UTF_8) }.getOrNull() ?: return
                val command = WearProtocol.parseCommand(payload) ?: return
                if (command.action == WearProtocol.ACTION_TOGGLE_PRIVATE) {
                    scope.launch {
                        runCatching { privacyRepository.togglePrivateSession() }
                        refreshPrivateStateAndPublish()
                    }
                } else {
                    ensureController { mediaController ->
                        executeCommand(mediaController, command)
                        publishState()
                    }
                }
            }
        }
    }

    private fun ensureController(onReady: (MediaController) -> Unit) {
        controller?.let { onReady(it); return }
        pendingActions += onReady
        if (controllerFuture != null) return
        val token = SessionToken(this, ComponentName(this, MusicPlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching { future.get() }.onSuccess { mediaController ->
                controller = mediaController
                mediaController.addListener(playerListener)
                val actions = pendingActions.toList()
                pendingActions.clear()
                actions.forEach { action -> runCatching { action(mediaController) } }
                publishState()
            }.onFailure {
                pendingActions.clear()
                controllerFuture = null
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun executeCommand(controller: MediaController, command: WearCommand) {
        when (command.action) {
            WearProtocol.ACTION_PLAY_PAUSE -> if (controller.isPlaying) controller.pause() else controller.play()
            WearProtocol.ACTION_PLAY -> controller.play()
            WearProtocol.ACTION_PAUSE -> controller.pause()
            WearProtocol.ACTION_NEXT -> if (controller.hasNextMediaItem()) controller.seekToNextMediaItem()
            WearProtocol.ACTION_PREVIOUS -> if (controller.hasPreviousMediaItem()) controller.seekToPreviousMediaItem()
                else controller.seekTo(0L)
            WearProtocol.ACTION_TOGGLE_SHUFFLE -> controller.shuffleModeEnabled = !controller.shuffleModeEnabled
            WearProtocol.ACTION_SEEK_FORWARD -> {
                val duration = controller.duration.takeIf { it > 0 } ?: return
                controller.seekTo((controller.currentPosition + 15_000L).coerceAtMost(duration))
            }
            WearProtocol.ACTION_SEEK_BACKWARD -> {
                controller.seekTo((controller.currentPosition - 15_000L).coerceAtLeast(0L))
            }
            WearProtocol.ACTION_SEEK_TO -> command.positionMs?.let { controller.seekTo(it.coerceAtLeast(0L)) }
        }
    }

    private fun publishState() {
        val mediaController = controller
        scope.launch {
            privateSessionActive = runCatching { privacyRepository.current().isPrivateActive() }.getOrDefault(false)
            val item = mediaController?.currentMediaItem
            val metadata = item?.mediaMetadata
            val state = if (mediaController == null) {
                WearPlaybackState(connected = false, privateSession = privateSessionActive)
            } else {
                WearPlaybackState(
                    connected = true,
                    trackId = item?.mediaId.orEmpty(),
                    title = metadata?.title?.toString().orEmpty().ifBlank { "Musifly" },
                    artist = metadata?.artist?.toString().orEmpty(),
                    isPlaying = mediaController.isPlaying,
                    positionMs = mediaController.currentPosition.coerceAtLeast(0L),
                    durationMs = mediaController.duration.coerceAtLeast(0L),
                    shuffle = mediaController.shuffleModeEnabled,
                    privateSession = privateSessionActive
                )
            }
            publisher.publish(state)
        }
    }

    private fun refreshPrivateStateAndPublish() {
        scope.launch {
            privateSessionActive = runCatching { privacyRepository.current().isPrivateActive() }.getOrDefault(false)
            publishState()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onDestroy()
    }
}
