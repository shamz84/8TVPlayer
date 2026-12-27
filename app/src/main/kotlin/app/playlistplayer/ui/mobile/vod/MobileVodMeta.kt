package app.playlistplayer.ui.mobile.vod

import app.playlistplayer.feature.vod.SeasonTab
import app.playlistplayer.feature.vod.VodCard

/** Pure display rules of the phone library cards and detail headers (unit tested). */
internal object MobileVodMeta {

    const val SEPARATOR: String = " · "

    /** Joins the parts that are present (null or blank ones are left out). */
    fun join(parts: List<String?>, separator: String = SEPARATOR): String =
        parts.filter { !it.isNullOrBlank() }.joinToString(separator)

    /** Real seasons of a show: the Specials tab (season 0) is not counted. */
    fun seasonCount(seasons: List<SeasonTab>): Int = seasons.count { it.number > 0 }

    /** The "Trending" tag shows on trending-row cards that have not been watched. */
    fun showTrendingTag(inTrendingRow: Boolean, card: VodCard): Boolean = inTrendingRow && !card.watched

    /** A progress bar shows for an unfinished title with saved progress. */
    fun progressBar(card: VodCard): Float? = card.progressFraction?.takeIf { !card.watched && it > 0f }?.coerceIn(0f, 1f)

    /**
     * Card subtitle "year · genre · N min · N versions". Each part is optional: [minutes] and
     * [versions] arrive already formatted (null when unknown or a single version).
     */
    fun cardSubtitle(card: VodCard, minutes: String?, versions: String?): String? =
        join(listOf(card.year?.toString(), card.genre, minutes, versions)).takeIf { it.isNotEmpty() }
}
