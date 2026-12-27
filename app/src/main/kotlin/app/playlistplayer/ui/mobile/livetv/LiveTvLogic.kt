package app.playlistplayer.ui.mobile.livetv

// Pure helpers for the phone Live TV / Home mockup-parity UI (no Compose, JVM-tested).

/** Gradient pairs (ARGB) lifted from the mockup's channel art; a channel keeps the pair its name picks. */
object ChannelArtPalette {
    val pairs: List<Pair<Long, Long>> = listOf(
        0xFF14327AL to 0xFF2F5DDBL,
        0xFF3D1A78L to 0xFF6D3BD9L,
        0xFF0F5A44L to 0xFF17805EL,
        0xFF8A1C2BL to 0xFFB8323FL,
        0xFF5B1E5EL to 0xFFA23B8FL,
        0xFF0F3B57L to 0xFF2B6C8FL,
        0xFF8A3B00L to 0xFFB85500L,
        0xFF7A2E8FL to 0xFFB04AB5L,
        0xFF1B2A6BL to 0xFF5B3FD1L,
        0xFF1B4D33L to 0xFF287A4EL,
        0xFF0B4F6CL to 0xFF12779AL,
        0xFF2A2F45L to 0xFF4B5478L,
    )

    /** Stable index into [pairs] for [name] (same name, same colours, on every screen). */
    fun indexOf(name: String): Int = (name.lowercase().hashCode().toLong() and 0x7fffffffL).toInt() % pairs.size

    /** Up to two initials of [name], for art without a logo. */
    fun initials(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { w -> w.any { it.isLetterOrDigit() } }
        return when {
            words.isEmpty() -> ""
            words.size == 1 -> words[0].filter { it.isLetterOrDigit() }.take(2).uppercase()
            else -> (words[0].first { it.isLetterOrDigit() }.toString() + words[1].first { it.isLetterOrDigit() }).uppercase()
        }
    }
}

/** How far through a programme [nowMillis] is, 0..1 (0 when the programme is empty or unknown). */
fun programmeFraction(nowMillis: Long, startMillis: Long?, stopMillis: Long?): Float {
    if (startMillis == null || stopMillis == null || stopMillis <= startMillis) return 0f
    return ((nowMillis - startMillis).toFloat() / (stopMillis - startMillis)).coerceIn(0f, 1f)
}

enum class ScheduleTag { NOW, NEXT, LATER }

/** A programme as the channel details schedule needs it. */
data class ScheduleSlot(val title: String?, val description: String?, val startMillis: Long, val stopMillis: Long)

data class ScheduleItem(val slot: ScheduleSlot, val tag: ScheduleTag)

/**
 * The channel details schedule: the programme airing at [nowMillis] (Now), the first one after it
 * (Next), then Later ones, at most [limit] in all. Programmes that already ended are dropped.
 */
fun buildSchedule(programmes: List<ScheduleSlot>, nowMillis: Long, limit: Int = 4): List<ScheduleItem> {
    val upcoming = programmes.filter { it.stopMillis > nowMillis }.sortedBy { it.startMillis }.distinctBy { it.startMillis }
    var nextGiven = false
    return upcoming.take(limit).map { slot ->
        val tag = when {
            slot.startMillis <= nowMillis -> ScheduleTag.NOW
            !nextGiven -> ScheduleTag.NEXT.also { nextGiven = true }
            else -> ScheduleTag.LATER
        }
        ScheduleItem(slot, tag)
    }
}

/** The next hero index when the carousel advances (wraps; 0 for zero or one item). */
fun heroNextIndex(current: Int, size: Int): Int = if (size <= 1) 0 else (current + 1) % size

/** Keeps a remembered hero index valid after the list shrank (a title was removed). */
fun heroClampIndex(current: Int, size: Int): Int = if (size <= 0) 0 else current.coerceIn(0, size - 1)

/** Auto-cycle period of the hero carousel. */
const val HERO_CYCLE_MILLIS = 6_000L
