package app.playlistplayer.feature.vod

/**
 * Which episode a TV show's main Play / Resume button opens (phone series page). Pure so the rule
 * is unit tested: the most recently touched episode decides, as in Continue watching.
 */
object SeriesResume {

    /** Entries scanned for the show's history. */
    const val SCAN: Int = 5000

    /**
     * [key] is the episode to open; [resume] is true when it has a saved position to continue from.
     * [startOverUseful] is false when the target already is the first episode from the beginning.
     */
    data class Target(val key: EpisodeKey, val resume: Boolean, val startOverUseful: Boolean)

    /**
     * [order] is the show's episodes in play order; [entries] the saved progress of this show
     * (episode entries only, newest first). No history, or a stale one: the first episode.
     */
    fun pick(order: List<EpisodeKey>, entries: List<PlaybackProgress>): Target? {
        val first = order.firstOrNull() ?: return null
        val latest = entries.firstOrNull { p ->
            val season = p.key.season
            val episode = p.key.episode
            season != null && episode != null && EpisodeKey(season, episode) in order
        } ?: return Target(first, resume = false, startOverUseful = false)
        val key = EpisodeKey(latest.key.season!!, latest.key.episode!!)
        if (!latest.isWatched) {
            val resumable = PlaybackProgressRepository.isResumable(latest.positionMs, latest.durationMs)
            return Target(key, resume = resumable, startOverUseful = resumable || key != first)
        }
        // Finished that episode: the next one, or (the show is done) the beginning again.
        val next = order.getOrNull(order.indexOf(key) + 1) ?: first
        return Target(next, resume = false, startOverUseful = next != first)
    }
}
