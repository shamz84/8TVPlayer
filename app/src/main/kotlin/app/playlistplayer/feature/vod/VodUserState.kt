package app.playlistplayer.feature.vod

import app.playlistplayer.core.consolidation.VodKind

/**
 * The user's own state of browse titles (watched, progress, favourite), laid over index cards by
 * [VodBrowseViewModel]. Pure so the rules are unit tested.
 */
internal class ProgressOverlay private constructor(private val byTitle: Map<String, Entry>) {

    class Entry(val watched: Boolean, val fraction: Float?, val durationMinutes: Int?)

    operator fun get(playlistId: Long, titleKey: String): Entry? = byTitle[slot(playlistId, titleKey)]

    companion object {
        val EMPTY = ProgressOverlay(emptyMap())

        private fun slot(playlistId: Long, titleKey: String) = "$playlistId:$titleKey"

        /**
         * Movies only: one entry per title from [entries] (newest first, as the store returns them).
         * A TV show is never "watched" as a whole here, so its cards carry no overlay.
         */
        fun from(entries: List<PlaybackProgress>, kind: VodKind): ProgressOverlay {
            if (kind != VodKind.MOVIE) return EMPTY
            val map = HashMap<String, Entry>()
            for (p in entries) {
                if (p.kind != VodKind.MOVIE || p.key.season != null || p.key.episode != null) continue
                val slot = slot(p.playlistId, p.key.titleKey)
                if (slot in map) continue
                val watched = p.isWatched
                val fraction = p.fraction.toFloat().coerceIn(0f, 1f)
                    .takeIf { !watched && PlaybackProgressRepository.isResumable(p.positionMs, p.durationMs) }
                map[slot] = Entry(watched, fraction, VodProgressMath.wholeMinutes(p.durationMs))
            }
            return ProgressOverlay(map)
        }
    }
}

/** Returns [this] with the user's state applied, or the same instance when nothing changes. */
internal fun VodCard.withUserState(entry: ProgressOverlay.Entry?, favourite: Boolean): VodCard {
    val watched = entry?.watched ?: false
    val fraction = entry?.fraction
    val minutes = entry?.durationMinutes ?: durationMinutes
    return if (watched == this.watched && favourite == this.favourite && fraction == progressFraction && minutes == durationMinutes) {
        this
    } else {
        copy(watched = watched, favourite = favourite, progressFraction = fraction, durationMinutes = minutes)
    }
}

object VodProgressMath {

    /** Whole minutes of [durationMs]; null when unknown or a stand-in length (marked-watched placeholder). */
    fun wholeMinutes(durationMs: Long): Int? =
        if (durationMs >= 60_000) (durationMs / 60_000).toInt() else null

    /** Minutes still to watch for a title of [durationMinutes] that is [fraction] (0..1) through; null when unknown. */
    fun minutesLeft(durationMinutes: Int?, fraction: Float?): Int? {
        if (durationMinutes == null || durationMinutes <= 0 || fraction == null) return null
        val left = Math.round(durationMinutes * (1f - fraction.coerceIn(0f, 1f)))
        return left.takeIf { it > 0 }
    }

    fun percent(fraction: Float?): Int = ((fraction ?: 0f).coerceIn(0f, 1f) * 100).toInt()
}
