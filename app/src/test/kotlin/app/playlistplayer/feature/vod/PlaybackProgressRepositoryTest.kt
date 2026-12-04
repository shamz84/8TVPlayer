package app.playlistplayer.feature.vod

import app.playlistplayer.core.consolidation.VodKind
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PlaybackProgressRepositoryTest {

    private var now = 0L
    private val store = InMemoryPlaybackProgressStore()
    private val repo = PlaybackProgressRepository(store) { now }
    private val movie = ProgressKey("1|movie|tmdb:1|year:2021")

    private suspend fun save(key: ProgressKey, position: Long, duration: Long = 100_000) {
        repo.save(key, 1, VodKind.MOVIE, "Title", "movie:1", position, duration)
        now += 1
    }

    @Test
    fun `progress at 3 percent does not offer resume`() = runTest {
        save(movie, 3_000)
        assertThat(repo.resumePosition(movie)).isNull()
        assertThat(repo.isWatched(movie)).isFalse()
    }

    @Test
    fun `progress at 96 percent is watched and does not offer resume`() = runTest {
        save(movie, 96_000)
        assertThat(repo.resumePosition(movie)).isNull()
        assertThat(repo.isWatched(movie)).isTrue()
    }

    @Test
    fun `resume between 5 and 95 percent, watched from 90 percent`() = runTest {
        save(movie, 50_000)
        assertThat(repo.resumePosition(movie)).isEqualTo(50_000)
        assertThat(PlaybackProgressRepository.isResumable(5_000, 100_000)).isFalse()
        assertThat(PlaybackProgressRepository.isResumable(5_001, 100_000)).isTrue()
        assertThat(PlaybackProgressRepository.isResumable(95_000, 100_000)).isFalse()
        assertThat(PlaybackProgressRepository.isWatched(89_999, 100_000)).isFalse()
        assertThat(PlaybackProgressRepository.isWatched(90_000, 100_000)).isTrue()
        assertThat(PlaybackProgressRepository.isWatched(0, 0)).isFalse()
    }

    @Test
    fun `tracker saves every 10 seconds and on stop`() = runTest {
        val tracker = repo.tracker(movie, 1, VodKind.MOVIE, "Title", "movie:1")
        assertThat(tracker.onPosition(1_000, 100_000)).isFalse() // starts the interval
        now += 9_999
        assertThat(tracker.onPosition(10_000, 100_000)).isFalse()
        assertThat(store.get(movie)).isNull()
        now += 1
        assertThat(tracker.onPosition(11_000, 100_000)).isTrue()
        assertThat(store.get(movie)!!.positionMs).isEqualTo(11_000)
        now += 3_000
        assertThat(tracker.onPosition(14_000, 100_000)).isFalse()
        tracker.versionId = "movie:2"
        tracker.onStop(14_500, 100_000)
        assertThat(store.get(movie)!!.positionMs).isEqualTo(14_500)
        assertThat(store.get(movie)!!.versionId).isEqualTo("movie:2")
    }

    @Test
    fun `continue watching lists resumable unwatched items, newest first, one per title`() = runTest {
        val a = ProgressKey("a")
        val b = ProgressKey("b")
        val c = ProgressKey("c")
        val s1 = ProgressKey("series", 1, 1)
        val s2 = ProgressKey("series", 1, 2)
        save(a, 30_000)
        save(b, 2_000) // too early
        save(c, 97_000) // watched
        save(s1, 20_000)
        save(s2, 40_000)
        save(a, 35_000) // a updated last
        val list = repo.continueWatching()
        assertThat(list.map { it.key }).containsExactly(a, s2).inOrder()
    }

    @Test
    fun `invalid durations are not saved`() = runTest {
        save(movie, 1_000, duration = 0)
        assertThat(store.get(movie)).isNull()
    }

    @Test
    fun `marking watched keeps it watched with no resume, and clearing unmarks it`() = runTest {
        save(movie, 30_000)
        repo.markWatched(movie, 1, VodKind.MOVIE, "Title", "movie:1", durationMs = 0)
        assertThat(repo.isWatched(movie)).isTrue()
        assertThat(repo.resumePosition(movie)).isNull()
        // The known length is kept; the position moves to the end.
        assertThat(store.get(movie)!!.durationMs).isEqualTo(100_000)
        assertThat(store.get(movie)!!.positionMs).isEqualTo(100_000)
        assertThat(repo.continueWatching()).isEmpty()

        repo.clear(movie)
        assertThat(repo.isWatched(movie)).isFalse()
    }

    @Test
    fun `marking an unplayed item watched works without a length`() = runTest {
        repo.markWatched(movie, 1, VodKind.MOVIE, "Title", "movie:1", durationMs = 0)
        assertThat(repo.isWatched(movie)).isTrue()
    }

    @Test
    fun `playing into the credits marks watched before 90 percent and seeking back keeps it`() = runTest {
        val tracker = repo.tracker(movie, 1, VodKind.MOVIE, "Title", "movie:1")
        tracker.creditsStartMs = 80_000
        tracker.onStop(79_000, 100_000)
        assertThat(repo.isWatched(movie)).isFalse()
        tracker.onStop(81_000, 100_000)
        assertThat(repo.isWatched(movie)).isTrue()
        assertThat(repo.resumePosition(movie)).isNull()
        tracker.onStop(60_000, 100_000)
        assertThat(repo.isWatched(movie)).isTrue()
    }

    @Test
    fun `a credits marker in the first half is ignored`() = runTest {
        val tracker = repo.tracker(movie, 1, VodKind.MOVIE, "Title", "movie:1")
        tracker.creditsStartMs = 40_000
        tracker.onStop(45_000, 100_000)
        assertThat(repo.isWatched(movie)).isFalse()
    }

    @Test
    fun `without a credits marker 90 percent still marks watched`() = runTest {
        val tracker = repo.tracker(movie, 1, VodKind.MOVIE, "Title", "movie:1")
        tracker.onStop(90_000, 100_000)
        assertThat(repo.isWatched(movie)).isTrue()
    }

    @Test
    fun `reset removes a title's unfinished entries and keeps watched ones`() = runTest {
        val show = "1|series|tmdb:9"
        save(ProgressKey(show, 1, 1), 99_000)
        save(ProgressKey(show, 1, 2), 500)
        save(ProgressKey(show, 1, 3), 40_000)
        save(movie, 40_000)

        repo.resetUnfinished(show)

        assertThat(repo.isWatched(ProgressKey(show, 1, 1))).isTrue()
        assertThat(repo.get(ProgressKey(show, 1, 2))).isNull()
        assertThat(repo.get(ProgressKey(show, 1, 3))).isNull()
        // Other titles are untouched.
        assertThat(repo.resumePosition(movie)).isEqualTo(40_000)
    }
}
