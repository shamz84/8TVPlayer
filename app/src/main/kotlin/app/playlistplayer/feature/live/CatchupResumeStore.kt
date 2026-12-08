package app.playlistplayer.feature.live

import android.content.Context

/**
 * Where a catch-up programme was left, so opening it again resumes there. Keys come from
 * [CatchupResumeStore.keyOf] (playlist, channel and programme start; no URLs or credentials).
 * Calls are synchronous and cheap so the player can save while it is being disposed.
 */
interface CatchupResumeStore {
    fun position(key: String): Long?
    fun save(key: String, positionMs: Long)
    fun clear(key: String)

    companion object {
        fun keyOf(request: CatchupRequest): String {
            val channel = request.channel
            return "${channel.playlistId}:${channel.streamId ?: "o${channel.ordinal}"}:${request.programmeStartMillis}"
        }
    }
}

class InMemoryCatchupResumeStore : CatchupResumeStore {
    private val entries = HashMap<String, Long>()
    override fun position(key: String): Long? = synchronized(entries) { entries[key] }
    override fun save(key: String, positionMs: Long) {
        synchronized(entries) { entries[key] = positionMs }
    }
    override fun clear(key: String) {
        synchronized(entries) { entries.remove(key) }
    }
}

/**
 * [CatchupResumeStore] in a private SharedPreferences file. Entries older than [maxAgeMs] (past
 * any archive window) are dropped and at most [maxEntries] are kept, newest first.
 */
class SharedPrefsCatchupResumeStore(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxAgeMs: Long = 8L * 24 * 60 * 60 * 1000,
    private val maxEntries: Int = 50,
) : CatchupResumeStore {
    private val prefs = context.applicationContext.getSharedPreferences("catchup_resume", Context.MODE_PRIVATE)

    override fun position(key: String): Long? {
        val (position, savedAt) = parse(prefs.getString(key, null)) ?: return null
        return position.takeIf { clock() - savedAt <= maxAgeMs }
    }

    override fun save(key: String, positionMs: Long) {
        val now = clock()
        val editor = prefs.edit().putString(key, "$positionMs|$now")
        val stale = prefs.all.mapNotNull { (k, v) -> parse(v as? String)?.let { k to it.second } }
            .filter { it.first != key }
            .sortedByDescending { it.second }
            .filterIndexed { i, (_, savedAt) -> now - savedAt > maxAgeMs || i >= maxEntries - 1 }
        stale.forEach { editor.remove(it.first) }
        editor.apply()
    }

    override fun clear(key: String) {
        prefs.edit().remove(key).apply()
    }

    private fun parse(value: String?): Pair<Long, Long>? {
        val parts = value?.split('|') ?: return null
        if (parts.size != 2) return null
        val position = parts[0].toLongOrNull() ?: return null
        val savedAt = parts[1].toLongOrNull() ?: return null
        return position to savedAt
    }
}
