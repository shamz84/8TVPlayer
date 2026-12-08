package app.playlistplayer.feature.live

import app.playlistplayer.feature.vod.MainDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CatchupResumeTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val start = utc("2026-10-29T19:00:00Z")
    private val stop = utc("2026-10-29T20:05:00Z")
    private val now = utc("2026-10-29T21:54:00Z")
    private val bbcOne = LiveChannel(1, ordinal = 10, groupOrdinal = 2, name = "UK: BBC One HD", streamId = 1234, archiveDays = 3)
    private val request = CatchupRequest(bbcOne, emptyList(), start, stop, title = "The Celebrity Traitors")
    private val store = InMemoryCatchupResumeStore()
    private val key = CatchupResumeStore.keyOf(request)

    private fun vm(driver: FakePlayerDriver) = CatchupPlayerViewModel(
        request,
        CatchupPlaybackController(accounts, amsterdam, FakePreferences(), clock = { now }),
        driver,
        clock = { now },
        resume = store,
    )

    @Test
    fun `reopening a programme resumes where it was left`() = runTest {
        store.save(key, 20 * 60_000L)
        val driver = FakePlayerDriver()
        val vm = vm(driver)
        vm.start(); advanceUntilIdle()
        assertThat(driver.plays.single().second).isEqualTo(20 * 60_000L)
        assertThat(vm.state.value.positionMs).isEqualTo(20 * 60_000L)
    }

    @Test
    fun `no saved position starts from the beginning`() = runTest {
        val driver = FakePlayerDriver()
        vm(driver).start(); advanceUntilIdle()
        assertThat(driver.plays.single().second).isNull()
    }

    @Test
    fun `a position in the first 30 seconds or last minute is ignored`() = runTest {
        store.save(key, 10_000L)
        val d1 = FakePlayerDriver(); vm(d1).start(); advanceUntilIdle()
        assertThat(d1.plays.single().second).isNull()
        store.save(key, stop - start - 30_000L)
        val d2 = FakePlayerDriver(); vm(d2).start(); advanceUntilIdle()
        assertThat(d2.plays.single().second).isNull()
    }

    @Test
    fun `pausing and leaving save the position`() = runTest {
        val driver = FakePlayerDriver()
        val vm = vm(driver)
        vm.start(); advanceUntilIdle()
        driver.positionMs = 5 * 60_000L
        vm.tick()
        vm.playPause()
        assertThat(store.position(key)).isEqualTo(5 * 60_000L)
        driver.positionMs = 7 * 60_000L
        vm.stop()
        assertThat(store.position(key)).isEqualTo(7 * 60_000L)
    }

    @Test
    fun `leaving near the end clears the position`() = runTest {
        store.save(key, 20 * 60_000L)
        val driver = FakePlayerDriver()
        val vm = vm(driver)
        vm.start(); advanceUntilIdle()
        driver.positionMs = stop - start - 10_000L
        vm.stop()
        assertThat(store.position(key)).isNull()
    }
}
