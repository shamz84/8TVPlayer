package app.playlistplayer.feature.onboarding

import app.playlistplayer.core.model.XtreamAccount
import app.playlistplayer.core.parsing.m3u.AccountExtractor
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class XtreamLoginOnboardingTest {

    // ---- server parsing ----

    @Test
    fun `server accepts host, host and port, or a full address`() {
        assertThat(XtreamLoginRules.parseServer("example.com")).isEqualTo(XtreamServer("http", "example.com", null))
        assertThat(XtreamLoginRules.parseServer("example.com:8080")).isEqualTo(XtreamServer("http", "example.com", 8080))
        assertThat(XtreamLoginRules.parseServer(" https://example.com:8443/ ")).isEqualTo(XtreamServer("https", "example.com", 8443))
        assertThat(XtreamLoginRules.parseServer("http://example.com:80/get.php?x=1")).isEqualTo(XtreamServer("http", "example.com", null))
        assertThat(XtreamLoginRules.parseServer("https://example.com:443")).isEqualTo(XtreamServer("https", "example.com", null))
    }

    @Test
    fun `server rejects spaces, other schemes, bad ports and empty hosts`() {
        listOf("", "exa mple.com", "ftp://example.com", "example.com:", "example.com:99999", "http://", "-bad.com", "example.com:abc")
            .forEach { assertThat(XtreamLoginRules.parseServer(it)).isNull() }
    }

    @Test
    fun `validation names the first missing piece`() {
        assertThat(XtreamLoginRules.validate("", "", "")).isEqualTo(XtreamLoginValidation.Empty)
        assertThat(XtreamLoginRules.validate("", "u", "p")).isEqualTo(XtreamLoginValidation.MissingServer)
        assertThat(XtreamLoginRules.validate("bad host", "u", "p")).isEqualTo(XtreamLoginValidation.InvalidServer)
        assertThat(XtreamLoginRules.validate("h.test", " ", "p")).isEqualTo(XtreamLoginValidation.MissingUsername)
        assertThat(XtreamLoginRules.validate("h.test", "u", "")).isEqualTo(XtreamLoginValidation.MissingPassword)
        assertThat(XtreamLoginRules.validate("h.test", "u", "p")).isEqualTo(XtreamLoginValidation.Valid)
    }

    // ---- view model ----

    private class FakeOnboarder : PlaylistOnboarder {
        override val progress = MutableSharedFlow<OnboardingProgress>(extraBufferCapacity = 8)
        val calls = mutableListOf<Pair<SourceInput, Boolean>>()
        override suspend fun addPlaylist(name: String, source: SourceInput, xtreamEnabled: Boolean, epgOverrideUrl: String?): OnboardingResult {
            calls += source to xtreamEnabled
            return OnboardingResult.Failure(OnboardingError.Network)
        }
    }

    private val onboarder = FakeOnboarder()

    private fun TestScope.vm() = OnboardingViewModel(
        onboarder = onboarder,
        isXtreamShaped = { AccountExtractor.fromUrl(it) != null },
        externalScope = backgroundScope,
        parseXtreamLink = AccountExtractor::fromUrl,
    ).apply { onSourceTypeChanged(SourceType.Xtream) }

    @Test
    fun `Drive stays the default source`() = runTest {
        val vm = OnboardingViewModel(onboarder, { false }, backgroundScope)
        assertThat(vm.state.value.sourceType).isEqualTo(SourceType.DriveId)
    }

    @Test
    fun `a pasted get_php link fills server, username and password`() = runTest {
        val vm = vm()
        vm.onXtreamLinkChanged("https://prov.test:8443/get.php?username=alice&password=s3cret&type=m3u_plus")
        val s = vm.state.value
        assertThat(s.xtreamLinkResult).isEqualTo(XtreamLinkResult.Filled)
        assertThat(s.xtreamServer).isEqualTo("https://prov.test:8443")
        assertThat(s.xtreamUsername).isEqualTo("alice")
        assertThat(s.xtreamPassword).isEqualTo("s3cret")
        assertThat(s.canSubmit).isTrue()
    }

    @Test
    fun `player_api and stream links fill too, and manual edits win`() = runTest {
        val vm = vm()
        vm.onXtreamLinkChanged("http://prov.test/player_api.php?username=bob&password=pw")
        assertThat(vm.state.value.xtreamUsername).isEqualTo("bob")
        vm.onXtreamLinkChanged("http://prov.test:8080/live/carol/pw2/123.ts")
        assertThat(vm.state.value.xtreamServer).isEqualTo("http://prov.test:8080")
        assertThat(vm.state.value.xtreamUsername).isEqualTo("carol")
        vm.onXtreamUsernameChanged("dave")
        assertThat(vm.state.value.xtreamUsername).isEqualTo("dave")
        assertThat(vm.state.value.xtreamLinkResult).isEqualTo(XtreamLinkResult.Filled)
    }

    @Test
    fun `a link without login details fills nothing`() = runTest {
        val vm = vm()
        vm.onXtreamLinkChanged("https://lists.test/channels.m3u")
        assertThat(vm.state.value.xtreamLinkResult).isEqualTo(XtreamLinkResult.NotRecognised)
        assertThat(vm.state.value.xtreamServer).isEmpty()
        assertThat(vm.state.value.canSubmit).isFalse()
    }

    @Test
    fun `typed details submit an Xtream source with the on-demand choice`() = runTest {
        val vm = vm()
        vm.onXtreamServerChanged("prov.test:8080")
        vm.onXtreamUsernameChanged(" alice ")
        vm.onXtreamPasswordChanged("s3cret")
        assertThat(vm.state.value.xtreamToggleEnabled).isTrue()
        vm.onXtreamToggled(false)
        vm.submit()
        runCurrent()
        val (source, xtream) = onboarder.calls.single()
        assertThat(source).isEqualTo(SourceInput.Xtream(XtreamAccount("http", "prov.test", 8080, "alice", "s3cret")))
        assertThat(xtream).isFalse()
    }

    @Test
    fun `the on-demand toggle is always available for an Xtream login`() = runTest {
        val vm = vm()
        assertThat(vm.state.value.xtreamAvailability).isEqualTo(XtreamAvailability.Available)
        assertThat(vm.state.value.xtreamEnabled).isTrue()
    }

    @Test
    fun `secrets never appear in toString`() = runTest {
        val vm = vm()
        vm.onXtreamLinkChanged("http://prov.test/get.php?username=alice&password=s3cret")
        val text = vm.state.value.toString() + vm.state.value.sourceInput().toString() + XtreamServer("http", "prov.test", 1).toString()
        assertThat(text).doesNotContain("alice")
        assertThat(text).doesNotContain("s3cret")
        assertThat(text).doesNotContain("prov.test")
    }
}
