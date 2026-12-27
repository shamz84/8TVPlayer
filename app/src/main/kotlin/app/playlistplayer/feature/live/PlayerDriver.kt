package app.playlistplayer.feature.live

import androidx.media3.common.C
import app.playlistplayer.core.player.ConfiguredPlayer
import app.playlistplayer.core.player.ExoPlaybackController
import app.playlistplayer.core.player.PlayableSource
import app.playlistplayer.core.player.PlaybackState
import app.playlistplayer.core.player.timeshift.TimeshiftState
import app.playlistplayer.ui.common.Media3Tracks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the live and catch-up ViewModels drive. Keeps the ViewModels free of Media3 so they run
 * as plain JVM tests; [ExoPlayerDriver] adapts the U6 controller. Call on the main thread.
 */
interface PlayerDriver {
    val state: StateFlow<PlaybackState>

    /** Position in the current media item (ms); 0 when unknown. */
    val positionMs: Long

    val isPlaying: Boolean

    /** Zap to [sources]: selected version first, then failover versions in comparator order. */
    fun play(sources: List<PlayableSource>, startPositionMs: Long? = null)

    /** Native seek within the current item. */
    fun seekTo(positionMs: Long)

    fun pause()
    fun resume()
    fun retry()
    fun stop()

    /** Applies an audio / subtitle choice (`TrackOption` ids; null subtitle = off). */
    fun applyTracks(audioId: String?, subtitleId: String?) {}

    /** Pause / rewind state of live TV (R44-R47); disabled for drivers without a pause buffer. */
    val timeshift: StateFlow<TimeshiftState> get() = NO_TIMESHIFT

    /** Pauses live TV while keeping the stream; false when it cannot be kept (the player keeps playing). */
    fun pauseLive(): Boolean = false

    /** Moves the picture by [deltaMs] (negative = back); false when there is nowhere to go. */
    fun skip(deltaMs: Long): Boolean = false

    /** Rejoins live after a pause or rewind. */
    fun goLive() {}

    private companion object {
        val NO_TIMESHIFT: StateFlow<TimeshiftState> = MutableStateFlow(TimeshiftState())
    }
}

/** [PlayerDriver] over the app's [ExoPlaybackController] and its [ConfiguredPlayer]. */
class ExoPlayerDriver(
    private val controller: ExoPlaybackController,
    private val player: ConfiguredPlayer,
) : PlayerDriver {
    override val state: StateFlow<PlaybackState> get() = controller.state

    override val positionMs: Long
        get() = player.exoPlayer.currentPosition.takeIf { it != C.TIME_UNSET && it >= 0 } ?: 0L

    override val isPlaying: Boolean get() = player.exoPlayer.isPlaying

    override fun play(sources: List<PlayableSource>, startPositionMs: Long?) = controller.play(sources, startPositionMs)

    override fun seekTo(positionMs: Long) = player.exoPlayer.seekTo(positionMs.coerceAtLeast(0))

    override fun pause() = controller.pause()

    override fun resume() = controller.resume()

    override fun retry() = controller.retry()

    override fun stop() = controller.stop()

    override fun applyTracks(audioId: String?, subtitleId: String?) = Media3Tracks.apply(player.exoPlayer, audioId, subtitleId)

    override val timeshift: StateFlow<TimeshiftState> get() = controller.timeshiftState

    override fun pauseLive(): Boolean = controller.pauseLive()

    override fun skip(deltaMs: Long): Boolean = controller.skip(deltaMs)

    override fun goLive() = controller.goLive()
}
