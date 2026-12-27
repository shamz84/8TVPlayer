package app.playlistplayer.ui.common

/**
 * The guide's blurb for a programme, ready for a banner: collapsed whitespace, and null when it is
 * empty or only repeats the [title] (some providers put the title in the description field).
 */
fun programmeBlurb(description: String?, title: String?): String? {
    val text = description?.replace(WHITESPACE, " ")?.trim().orEmpty()
    if (text.isEmpty()) return null
    if (title != null && text.equals(title.trim(), ignoreCase = true)) return null
    return text
}

private val WHITESPACE = Regex("\\s+")
