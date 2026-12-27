package app.playlistplayer.feature.settings

import app.playlistplayer.R
import app.playlistplayer.core.model.PlaylistSourceType
import app.playlistplayer.feature.playlists.PlaylistSummary
import app.playlistplayer.feature.playlists.StorageCounts
import app.playlistplayer.feature.playlists.SyncHealth
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SettingsTextsTest {
    @Test
    fun steppersMoveBetweenPresetsAndStopAtTheEnds() {
        val presets = SettingsTexts.REFRESH_PRESETS_HOURS
        assertThat(SettingsTexts.step(presets, 6, +1)).isEqualTo(12)
        assertThat(presets).containsExactly(2, 4, 6, 12).inOrder()
        assertThat(SettingsTexts.step(presets, 6, -1)).isEqualTo(4)
        assertThat(SettingsTexts.step(presets, 5, +1)).isEqualTo(6) // off-preset value snaps to the next one
        assertThat(SettingsTexts.step(presets, 168, +1)).isEqualTo(12)
        assertThat(SettingsTexts.step(presets, 1, -1)).isEqualTo(2)
        assertThat(SettingsTexts.step(presets, 12, +1)).isEqualTo(12)
        assertThat(SettingsTexts.step(presets, 2, -1)).isEqualTo(2)
        assertThat(presets.all { it in SyncPreferences.REFRESH_RANGE }).isTrue()
        assertThat(SettingsTexts.STALE_PRESETS_DAYS.all { it in SyncPreferences.STALE_RANGE }).isTrue()
    }

    private fun summary(modified: Long?, downloaded: Long?, checked: Long?) = PlaylistSummary(
        id = 1, name = "P", sourceType = PlaylistSourceType.DRIVE, xtreamEnabled = false, xtreamAvailable = false,
        createdAt = 0, lastSuccessAt = checked, lastAttemptAt = checked, contentUpdatedAt = downloaded,
        sourceModifiedTime = modified, health = SyncHealth.Ok, failureKind = null, failureMessage = null, warning = null,
        catalogFailureKind = null, guideFailureKind = null, accountExpired = false, account = null, counts = StorageCounts(),
    )

    @Test
    fun freshnessShowsFileTimeAndLastCheck() {
        val lines = SettingsTexts.freshness(summary(modified = 1_000, downloaded = 2_000, checked = 3_000))

        assertThat(lines.map { it.res }).containsExactly(R.string.settings_file_updated, R.string.settings_last_checked).inOrder()
        assertThat(lines[0].args).containsExactly(SettingsTexts.dateTime(1_000))
        assertThat(lines[1].args).containsExactly(SettingsTexts.dateTime(3_000))
    }

    @Test
    fun freshnessFallsBackToDownloadTimeWhenTheSourceHasNoModifiedTime() {
        val lines = SettingsTexts.freshness(summary(modified = null, downloaded = 2_000, checked = 3_000))

        assertThat(lines.map { it.res }).containsExactly(R.string.settings_file_downloaded, R.string.settings_last_checked).inOrder()
    }

    @Test
    fun freshnessIsEmptyBeforeTheFirstSync() {
        assertThat(SettingsTexts.freshness(summary(modified = null, downloaded = null, checked = null))).isEmpty()
    }

    @Test
    fun overrideResultsMapToTheirMessages() {
        assertThat(SettingsTexts.testResult(OverrideTestResult.HttpError(404))).isEqualTo(SettingsText(R.string.settings_guide_test_http, 404))
        assertThat(SettingsTexts.testResult(OverrideTestResult.Reachable(10, 3, 4, partial = false)))
            .isEqualTo(SettingsText(R.string.settings_guide_test_ok, 10, 3, 4, 75))
        assertThat(SettingsTexts.message(SettingsMessage.OverrideNotSaved(1, OverrideTestResult.NotXmltv)))
            .isEqualTo(SettingsText(R.string.settings_msg_override_not_saved, SettingsText(R.string.settings_guide_test_not_xmltv)))
        assertThat(SettingsTexts.authorization(Authorization.Denied(2))).isEqualTo(SettingsText(R.string.settings_pin_wrong, 2))
        assertThat(SettingsTexts.authorization(Authorization.PinRequired)).isNull()
        assertThat(SettingsTexts.signedHours(2)).isEqualTo("+2")
        assertThat(SettingsTexts.signedHours(-3)).isEqualTo("-3")
    }
}
