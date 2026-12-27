package app.playlistplayer.ui.mobile.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.playlistplayer.R
import app.playlistplayer.core.sync.epg.NowNext
import app.playlistplayer.feature.library.SavedChannel
import app.playlistplayer.feature.live.ChannelRef
import app.playlistplayer.feature.live.LiveChannel
import app.playlistplayer.feature.live.NowNextSource
import app.playlistplayer.feature.live.RecentChannel
import app.playlistplayer.ui.common.GuideRuler
import app.playlistplayer.ui.common.UiTokens
import app.playlistplayer.ui.common.live.ChannelRow
import app.playlistplayer.ui.common.rememberGuideDateFormatter
import app.playlistplayer.ui.common.rememberTimeFormatter
import app.playlistplayer.ui.mobile.MobileDimens
import app.playlistplayer.ui.mobile.epg.MobileGuideDependencies
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

// Building blocks of the phone Live TV (Channels tab, details sheet, now-playing card, cached-copy
// banner) and of the Home cards, after the mockup's ChannelRow / details sheet / preview.

/** Favourite channels as the phone Live TV needs them: the list and a toggle. */
class MobileLiveFavourites(
    val channels: List<SavedChannel>,
    val onToggle: (playlistId: Long, ordinal: Int) -> Unit,
) {
    private val keys: Set<Pair<Long, Int>> = channels.map { it.playlistId to it.ordinal }.toSet()

    fun isFavourite(playlistId: Long, ordinal: Int): Boolean = (playlistId to ordinal) in keys

    fun groupOrdinalOf(playlistId: Long, ordinal: Int): Int? =
        channels.firstOrNull { it.playlistId == playlistId && it.ordinal == ordinal }?.groupOrdinal
}

/**
 * The playlist was served from its cached copy because the last refresh failed.
 * [lastSuccessMillis] is when the copy was made (null when unknown); [onRetry] refreshes now.
 */
class CachedCopyNotice(val lastSuccessMillis: Long?, val onRetry: () -> Unit)

/** The channel the details sheet is about. [groupOrdinal] enables the full schedule (else now/next only). */
data class ChannelTarget(
    val playlistId: Long,
    val ordinal: Int,
    val groupOrdinal: Int?,
    val number: Int?,
    val name: String,
    val logoUrl: String?,
    val groupName: String? = null,
)

/** Now/next of a channel and the time it was read at (progress is drawn against it). */
data class NowNextSnapshot(val nowNext: NowNext, val atMillis: Long) {
    val progress: Float get() = programmeFraction(atMillis, nowNext.now?.startMillis, nowNext.now?.stopMillis)

    companion object {
        val EMPTY = NowNextSnapshot(NowNext.NONE, 0L)
    }
}

/**
 * Loads now/next for a channel and refreshes it when the programme ends (at least every 5 minutes,
 * at most every 5 seconds). [source] null (no guide wiring) yields [NowNextSnapshot.EMPTY].
 */
@Composable
internal fun rememberNowNext(
    source: NowNextSource?,
    playlistId: Long,
    ordinal: Int,
    clock: () -> Long = System::currentTimeMillis,
): State<NowNextSnapshot> = produceState(NowNextSnapshot.EMPTY, source, playlistId, ordinal) {
    if (source == null) return@produceState
    while (isActive) {
        val loaded = try {
            source.nowNext(playlistId, ordinal)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            NowNext.NONE
        }
        val now = clock()
        value = NowNextSnapshot(loaded, now)
        val stop = loaded.now?.stopMillis
        val wait = if (stop != null && stop > now) stop - now + 1_000L else 60_000L
        delay(wait.coerceIn(5_000L, 300_000L))
    }
}

/** Channel art: the logo over the channel's gradient (initials while there is no logo). */
@Composable
internal fun ChannelArt(
    name: String,
    logoUrl: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(9.dp),
    showInitials: Boolean = true,
) {
    val (c1, c2) = ChannelArtPalette.pairs[ChannelArtPalette.indexOf(name)]
    Box(
        modifier = modifier.clip(shape).background(Brush.linearGradient(listOf(Color(c1), Color(c2)))),
        contentAlignment = Alignment.Center,
    ) {
        if (!logoUrl.isNullOrBlank()) {
            AsyncImage(model = logoUrl, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
        } else if (showInitials) {
            Text(
                text = ChannelArtPalette.initials(name),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

/** A thin progress bar (0..1). */
@Composable
internal fun ThinProgress(fraction: Float, modifier: Modifier = Modifier, track: Color = UiTokens.SurfaceVariant, fill: Color = UiTokens.Accent) {
    Box(modifier = modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(track)) {
        Box(modifier = Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(fill))
    }
}

/** The mockup's rich channel row: number, art, name, Catch-up pill, now / Next lines, blurb, progress, heart and play. */
@Composable
internal fun MobileChannelRow(
    row: ChannelRow,
    snapshot: NowNextSnapshot,
    favourite: Boolean,
    onToggleFavourite: (() -> Unit)?,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = snapshot.nowNext.now
    val next = snapshot.nowNext.next
    val openDescription = stringResource(R.string.p1ph_channel_row_description, row.number ?: 0, row.name)
    val playDescription = stringResource(R.string.p1ph_play_channel, row.name)
    val favDescription = stringResource(if (favourite) R.string.p1ph_fav_remove else R.string.p1ph_fav_add, row.name)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(UiTokens.Surface)
            .testTag(MobileLiveTvTags.channelRow(row.playlistId, row.ordinal)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .sizeIn(minHeight = 72.dp)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
                .semantics(mergeDescendants = true) { contentDescription = openDescription },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = row.number?.toString().orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                color = UiTokens.OnSurfaceMuted,
                maxLines = 1,
                modifier = Modifier.width(32.dp),
            )
            ChannelArt(row.name, row.logoUrl, Modifier.size(width = 56.dp, height = 32.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = row.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (row.hasCatchup) CatchupPill()
                }
                Text(
                    text = now?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.player_no_guide),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (now?.title.isNullOrBlank()) UiTokens.OnSurfaceMuted else UiTokens.OnBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                next?.title?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = stringResource(R.string.p1ph_card_next, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = UiTokens.OnSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                now?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = UiTokens.OnSurfaceMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (now != null) ThinProgress(snapshot.progress, Modifier.padding(top = 4.dp))
            }
        }
        if (onToggleFavourite != null) {
            IconButton(
                onClick = onToggleFavourite,
                modifier = Modifier.size(MobileDimens.MinTouchTarget).semantics { contentDescription = favDescription },
            ) {
                Text(
                    text = if (favourite) "♥" else "♡",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (favourite) UiTokens.Accent else UiTokens.OnSurfaceMuted,
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
        Box(
            modifier = Modifier
                .size(MobileDimens.MinTouchTarget)
                .clickable(role = Role.Button, onClick = onPlay)
                .semantics { contentDescription = playDescription },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(UiTokens.Accent), contentAlignment = Alignment.Center) {
                Text("▶", color = UiTokens.OnAccent, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clearAndSetSemantics { })
            }
        }
        Box(Modifier.width(UiTokens.SpaceXs))
    }
}

@Composable
internal fun CatchupPill(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.live_catchup_badge),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = UiTokens.OnSurfaceMuted,
        maxLines = 1,
        modifier = modifier.background(UiTokens.SurfaceVariant, RoundedCornerShape(999.dp)).padding(horizontal = 7.dp, vertical = 1.dp),
    )
}

/** "Using cached copy from <date>. Retry / Dismiss". */
@Composable
internal fun CachedCopyBanner(notice: CachedCopyNotice, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val dateFormat = rememberGuideDateFormatter()
    val message = notice.lastSuccessMillis?.let { millis ->
        stringResource(R.string.p1ph_cached_message, dateFormat.format(GuideRuler.dateOf(millis)))
    } ?: stringResource(R.string.p1ph_cached_message_undated)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceXs)
            .clip(RoundedCornerShape(14.dp))
            .background(UiTokens.SurfaceVariant)
            .padding(start = 16.dp, top = 10.dp, end = 8.dp, bottom = 4.dp)
            .testTag(MobileLiveTvTags.CACHED_BANNER),
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = notice.onRetry, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.common_retry))
            }
            TextButton(onClick = onDismiss, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.p1ph_dismiss))
            }
        }
    }
}

/**
 * The now-playing card of the Channels tab: the channel's art, what is on and a progress bar, the
 * Full screen / Info / Last channel buttons and the Recent channels strip. It never opens a second
 * video connection: Full screen hands the channel to the full-screen player.
 */
@Composable
internal fun ChannelPreviewCard(
    label: String,
    channel: LiveChannel,
    snapshot: NowNextSnapshot,
    onFullScreen: () -> Unit,
    onInfo: () -> Unit,
    onLastChannel: (() -> Unit)?,
    recents: List<RecentChannel>,
    current: ChannelRef?,
    onRecent: (ChannelRef) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = snapshot.nowNext.now
    val next = snapshot.nowNext.next
    val sub = listOfNotNull(
        now?.title?.takeIf { it.isNotBlank() },
        next?.title?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.p1ph_card_next, it) },
    ).joinToString(" · ")
    val description = stringResource(R.string.p1ph_preview_description, label, channel.name)
    Column(modifier = modifier.fillMaxWidth().testTag(MobileLiveTvTags.PREVIEW), verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
        val (c1, c2) = ChannelArtPalette.pairs[ChannelArtPalette.indexOf(channel.name)]
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(Color(c1), Color(c2))))
                .clickable(role = Role.Button, onClick = onFullScreen)
                .semantics(mergeDescendants = true) { contentDescription = description },
        ) {
            Column(modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 144.dp).padding(16.dp), verticalArrangement = Arrangement.Bottom) {
                Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.9f))
                Text(channel.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (sub.isNotEmpty()) {
                    Text(sub, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                now?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
                if (now != null) {
                    ThinProgress(snapshot.progress, Modifier.padding(top = 10.dp), track = Color.White.copy(alpha = 0.28f), fill = Color.White)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS), modifier = Modifier.fillMaxWidth()) {
            val padding = PaddingValues(horizontal = 12.dp)
            Button(onClick = onFullScreen, contentPadding = padding, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.p1ph_full_screen), maxLines = 1)
            }
            OutlinedButton(onClick = onInfo, contentPadding = padding, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.p1ph_info), maxLines = 1)
            }
            if (onLastChannel != null) {
                OutlinedButton(onClick = onLastChannel, contentPadding = padding, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                    Text(stringResource(R.string.player_last_channel), maxLines = 1)
                }
            }
        }
        if (recents.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(UiTokens.Surface).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS),
            ) {
                Text(
                    stringResource(R.string.livetv_recent_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                    recents.forEach { recent ->
                        val recentDescription = stringResource(R.string.livetv_recent_channel, recent.name)
                        Column(
                            modifier = Modifier
                                .width(68.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) { onRecent(recent.ref) }
                                .padding(vertical = 2.dp)
                                .semantics(mergeDescendants = true) { contentDescription = recentDescription },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ChannelArt(
                                recent.name,
                                recent.logoUrl,
                                Modifier
                                    .size(width = 60.dp, height = 40.dp)
                                    .then(if (recent.ref == current) Modifier.background(UiTokens.Accent, RoundedCornerShape(10.dp)).padding(2.dp) else Modifier),
                                shape = RoundedCornerShape(10.dp),
                            )
                            Text(recent.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = UiTokens.OnSurfaceMuted)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Channel details: art banner with the number, name, what is on, Watch and the favourite toggle,
 * then the Now / Next / Later schedule (from the guide; now/next only when [ChannelTarget.groupOrdinal] is unknown).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChannelDetailsSheet(
    target: ChannelTarget,
    guide: MobileGuideDependencies,
    favourite: Boolean,
    onToggleFavourite: (() -> Unit)?,
    onWatch: () -> Unit,
    onDismiss: () -> Unit,
) {
    val time = rememberTimeFormatter()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val schedule by produceState<List<ScheduleItem>?>(null, target) { value = loadSchedule(guide, target, guide.clock()) }
    val now = schedule?.firstOrNull { it.tag == ScheduleTag.NOW }?.slot
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = MobileDimens.ScreenPadding, vertical = UiTokens.SpaceS)
                .testTag(MobileLiveTvTags.DETAILS_SHEET),
            verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceM),
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(120.dp)) {
                ChannelArt(target.name, target.logoUrl, Modifier.fillMaxSize(), shape = RoundedCornerShape(20.dp), showInitials = false)
                target.number?.let {
                    Text(
                        text = it.toString(),
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 12.dp).clearAndSetSemantics { },
                    )
                }
            }
            Column {
                val kicker = when {
                    target.number != null && target.groupName != null -> stringResource(R.string.p1ph_kicker_channel_group, target.number, target.groupName)
                    target.number != null -> stringResource(R.string.p1ph_kicker_channel, target.number)
                    else -> target.groupName
                }
                kicker?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = UiTokens.OnSurfaceMuted) }
                Text(
                    text = target.name,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                now?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = UiTokens.OnSurfaceMuted, modifier = Modifier.padding(top = 6.dp), maxLines = 6, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.SpaceS), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onWatch, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileLiveTvTags.DETAILS_WATCH)) {
                    Text(stringResource(R.string.p1ph_watch))
                }
                if (onToggleFavourite != null) {
                    OutlinedButton(onClick = onToggleFavourite, modifier = Modifier.sizeIn(minHeight = MobileDimens.MinTouchTarget).testTag(MobileLiveTvTags.DETAILS_FAVOURITE)) {
                        Text((if (favourite) "♥  " else "♡  ") + stringResource(if (favourite) R.string.p1ph_fav_in else R.string.p1ph_fav_add_button))
                    }
                }
            }
            Text(
                text = stringResource(R.string.p1ph_schedule).uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = UiTokens.OnSurfaceMuted,
                modifier = Modifier.semantics { heading() },
            )
            val items = schedule
            when {
                items == null -> Unit
                items.isEmpty() -> Text(stringResource(R.string.p1ph_schedule_empty), color = UiTokens.OnSurfaceMuted)
                else -> Column(verticalArrangement = Arrangement.spacedBy(UiTokens.SpaceS)) {
                    items.forEach { item ->
                        val tagText = stringResource(
                            when (item.tag) {
                                ScheduleTag.NOW -> R.string.p1ph_tag_now
                                ScheduleTag.NEXT -> R.string.p1ph_tag_next
                                ScheduleTag.LATER -> R.string.p1ph_tag_later
                            },
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (item.tag == ScheduleTag.NOW) UiTokens.SurfaceVariant else UiTokens.Surface)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                                Text(
                                    text = time(item.slot.startMillis),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = UiTokens.OnSurfaceMuted,
                                    modifier = Modifier.width(56.dp),
                                )
                                Text(
                                    text = item.slot.title ?: stringResource(R.string.epg_untitled),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = tagText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.tag == ScheduleTag.NOW) UiTokens.Accent else UiTokens.OnSurfaceMuted,
                                )
                            }
                            item.slot.description?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = UiTokens.OnSurfaceMuted, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 68.dp))
                            }
                        }
                    }
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().sizeIn(minHeight = MobileDimens.MinTouchTarget)) {
                Text(stringResource(R.string.epg_close))
            }
        }
    }
}

private const val SCHEDULE_HORIZON_MILLIS = 12L * 60 * 60 * 1000

private suspend fun loadSchedule(guide: MobileGuideDependencies, target: ChannelTarget, nowMillis: Long): List<ScheduleItem> {
    val slots = try {
        val fromGrid = target.groupOrdinal?.let { group ->
            guide.grid.gridForChannels(target.playlistId, group, target.ordinal, target.ordinal, nowMillis, nowMillis + SCHEDULE_HORIZON_MILLIS)
                .filter { it.channelOrdinal == target.ordinal }
                .map { ScheduleSlot(it.programme.title, it.programme.description, it.programme.startMillis, it.programme.stopMillis) }
        }.orEmpty()
        if (fromGrid.isNotEmpty()) {
            fromGrid
        } else {
            val nowNext = guide.nowNext.nowNext(target.playlistId, target.ordinal)
            listOfNotNull(nowNext.now, nowNext.next).map { ScheduleSlot(it.title, it.description, it.startMillis, it.stopMillis) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }
    return buildSchedule(slots, nowMillis)
}
