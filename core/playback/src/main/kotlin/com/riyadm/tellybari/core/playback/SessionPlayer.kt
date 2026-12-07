package com.riyadm.tellybari.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/** What the media session may ask the controller to do. Called on the main thread. */
internal interface SessionControls {
    /** +1 = next channel, -1 = previous channel. */
    fun onSkipRequested(direction: Int)

    /** Play / prepare from a media key or system UI. Restarts a failed channel. */
    fun onPlayRequested()

    fun onPauseRequested()
}

/**
 * The player handed to the Media3 [androidx.media3.session.MediaSession] (never to the UI).
 *
 * Live TV has no playlist, but remotes, Bluetooth headsets and Picture-in-Picture show next/previous buttons only
 * when the session player advertises them. This wrapper always advertises next/previous and turns them into
 * channel zaps; play/pause/prepare go through the controller so its state machine stays in charge (for example,
 * "play" after a failure restarts the channel instead of silently re-preparing a dead URL).
 */
@OptIn(UnstableApi::class)
internal class SessionPlayer(
    player: Player,
    private val controls: SessionControls,
) : ForwardingPlayer(player) {

    override fun getAvailableCommands(): Player.Commands = withSkipCommands(super.getAvailableCommands())

    override fun isCommandAvailable(command: Int): Boolean = command in SKIP_COMMANDS || super.isCommandAvailable(command)

    override fun hasNextMediaItem(): Boolean = true

    override fun hasPreviousMediaItem(): Boolean = true

    override fun seekToNext() = controls.onSkipRequested(+1)

    override fun seekToNextMediaItem() = controls.onSkipRequested(+1)

    override fun seekToPrevious() = controls.onSkipRequested(-1)

    override fun seekToPreviousMediaItem() = controls.onSkipRequested(-1)

    override fun play() = controls.onPlayRequested()

    override fun prepare() = controls.onPlayRequested()

    override fun pause() = controls.onPauseRequested()

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) controls.onPlayRequested() else controls.onPauseRequested()
    }

    override fun addListener(listener: Player.Listener) = super.addListener(CommandAugmentingListener(listener))

    override fun removeListener(listener: Player.Listener) = super.removeListener(CommandAugmentingListener(listener))

    /**
     * Forwards every event unchanged except [onAvailableCommandsChanged], which receives the augmented command
     * set so the session never "forgets" next/previous when the underlying player's commands change.
     * Equality is by the wrapped listener so [removeListener] finds it.
     */
    private class CommandAugmentingListener(private val delegate: Player.Listener) : Player.Listener by delegate {
        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) =
            delegate.onAvailableCommandsChanged(withSkipCommands(availableCommands))

        override fun equals(other: Any?): Boolean = other is CommandAugmentingListener && other.delegate == delegate

        override fun hashCode(): Int = delegate.hashCode()
    }

    companion object {
        private val SKIP_COMMANDS = intArrayOf(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        )

        fun withSkipCommands(commands: Player.Commands): Player.Commands =
            commands.buildUpon().addAll(*SKIP_COMMANDS).build()

        /**
         * What external controllers (system UI, Bluetooth, Assistant, other apps) may do. Deliberately excludes
         * setting media items / URIs, track selection and stop: playlists are untrusted and only the app decides
         * what is loaded.
         */
        val EXTERNAL_CONTROLLER_COMMANDS: Player.Commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_GET_AUDIO_ATTRIBUTES,
                Player.COMMAND_GET_VOLUME,
                Player.COMMAND_GET_DEVICE_VOLUME,
                Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
                Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
                Player.COMMAND_GET_TRACKS,
            )
            .build()
    }
}
