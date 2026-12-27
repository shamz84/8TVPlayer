---
title: "feat: Android IPTV player for Fire TV and mobile"
type: feat
date: 2026-10-29
---

# feat: Android IPTV player for Fire TV and mobile

**Current implementation:** repo `shamz84/8TVPlayer` (branch `main`), branded **8TV Player**; moved from `playlistCleaner/android` on `feat/android-player` on 2026-11-30. The original implementation units below retain their planning-era path conventions (`android/` prefixes now mean the repo root). The session addenda record later scope, current behavior and remaining verification; where they differ from original requirements (notably R5 and device support), they supersede them.

## Summary

This plan builds one native Kotlin APK that runs on Fire OS Fire TV devices and Android phones. The user enters only a Google Drive file ID. The app downloads the personalized playlist produced by this repo's pipeline and derives the Xtream account from it. Further playlists can be added from a Drive file ID or an M3U URL. It then provides:

- Live TV with an EPG and catch-up.
- Movies and series pulled from the Xtream API.
- Live channels shown exactly as each playlist lists them, with up to five other versions of the same channel one step away.
- Duplicate movies and series merged into one entry with a language and quality picker.
- Content from each playlist grouped under that playlist's name.
- A Media3 player tuned for low-buffer live and 4K playback.

---

## Problem Frame

Typical IPTV players make each user paste a playlist URL and separately configure an EPG source. That is awkward on a Fire TV remote and breaks whenever the provider changes the playlist. This repo already produces a curated, per-user playlist (`8k_<username>.m3u`) and can overwrite it on Google Drive in place. The file ID therefore stays stable across pipeline runs (`playlistCleaner:upload_to_gdrive.py`, `update_file` path used by `--backup` with `overwrite_existing`), so a Drive file ID is a durable handle a user can type once.

The playlist is live-only. All 15,433 entries are `/live/<user>/<pass>/<id>.ts` across 130 groups, with one host and one account per file. Movies and series must therefore come from the Xtream API using the credentials embedded in the playlist.

The catalog is full of duplicates:
- 984 `tvg-id`s are shared by more than one live channel (variants such as "4K", "(1080p50)", "(Backup)").
- Provider VOD lists typically repeat titles per language and quality.

287 channels carry `catchup-type="xc" catchup-days="3"`, which the user wants playable from the EPG.

Users may also hold more than one provider or playlist. They need to add them side by side and always see which playlist a channel or title comes from.

---

## Requirements

**Onboarding and data refresh**
- R1. The user onboards by entering only a Google Drive file ID; no Google sign-in.
- R2. The app downloads the playlist, derives Xtream host/username/password from its URLs, and stores the ID and credentials encrypted.
- R3. The app refreshes the playlist on a schedule and on launch when stale. It re-downloads only when the Drive file changed. It keeps the last good copy when a refresh fails.
- R4. Group order follows the playlist order; emoji and UTF-8 group names render correctly.

**EPG and catch-up**
- R5. A default EPG works with zero setup. Updated: new playlists default to the curated override, with an opt-out to provider `xmltv.php`; provider data fills unmatched channels where available. See the session addendum for existing playlists.
- R6. The user can override the EPG with their own XMLTV URL. The app reports the match rate and falls back to the provider EPG for unmatched channels.
- R7. For catch-up-enabled channels, past programmes within the channel's archive window are marked in the EPG and playable from the start.
- R8. During live playback of a catch-up channel, the user can restart the current programme.

**Live playback**
- R9. Live playback starts fast and recovers from stream drops without user action.
- R10. 4K content (HEVC, HDR, 50/60fps) plays smoothly on supported Fire TV 4K / 4K Max devices.
- R11. Live channels appear exactly as the playlist lists them, with no merging or hiding. While watching, the user can switch to up to five other versions of the same channel from the same playlist, from any group. They are ranked 4K > FHD > HD > SD, with backups last. On a fatal error the app switches to the top untried other version.

**Movies and series**
- R12. Movies and series are browsable by provider category, with artwork and details.
- R13. Duplicate titles across languages and qualities are merged into one title with a version picker.
- R14. The default version follows a user-configurable language preference list (English first by default) and then quality (4K > FHD > HD > SD).
- R15. Each title's detail screen has a language and quality filter over its versions.
- R16. Series navigate season, then episode, then next episode, keeping the chosen language and quality when auto-advancing.

**Library features**
- R17. Global search covers live channels, movies and series.
- R18. Favourites (channels and titles) and recently watched channels.
- R19. Continue watching with resume position for movies and episodes.
- R20. A parental PIN hides chosen groups and categories.

**Platform**
- R21. One APK serves Fire TV (D-pad, leanback launcher) and phones (touch), with layouts appropriate to each.
- R22. Account status (expiry date, active/max connections) is visible per playlist. Connection-limit failures produce a specific message instead of a generic error.

**Multiple playlists**
- R23. The user can add further playlists, each from a Drive file ID or an M3U URL, and give each a name.
- R24. When adding a playlist, the user chooses whether to process its Xtream account (Movies, Series, provider EPG, catch-up). If not, only its live channels load.
- R25. Live, Movies and Series group content under each playlist's name.
- R26. Content is never merged across playlists. Other versions of live channels and VOD consolidation stay within one playlist.
- R27. The user can rename, refresh, reconfigure or remove a playlist. Removing one deletes only that playlist's data.

**Post-test refinements (added 2026-10-31 after the first device test)**
- R28. The screensaver never starts while any player is playing, buffering or reconnecting; it may start when playback is paused, ended or closed.
- R29. Live and Guide are one "Live TV" destination: group rail on the left, guide grid for the selected group on the right. Selecting a channel name plays it live; selecting a programme keeps the guide behaviour (catch-up, restart, details).
- R30. The app opens on Live TV (TV and phone); first run without playlists still shows onboarding. Home remains in the menu.
- R31. "Series" is renamed "TV Shows" everywhere user-visible.
- R32. Movies and TV Shows show, in order: Trending (TMDB weekly trending, refreshed at most daily, only titles present in the user's catalog), Continue watching (movies: started but not completed; TV Shows: show with an episode in progress or a next unwatched episode), then all titles of that kind.
- R33. Xtream VOD categories are no longer shown. The full title list defaults to Recently added, with a per-section sort switch: Recently added, A–Z, Release year.

**Performance and UX redesign (added 2026-11-01 after the second device test: the U18 build made the whole Fire TV sluggish)**
- R34. The app must not degrade the Fire TV: UI stays at 60 fps while browsing, and background sync never makes the device feel slow. Targets are set from measurements on the user's Fire TV.
- R35. Movies and TV Shows browsing uses only work the device can afford: no whole-catalog grouping or sorting on the device at browse time; data is loaded lazily per page or category from the database or the Xtream API.
- R36. The Live TV guide follows the TiviMate layout (reference: tivimatenederland.com hidegroup screenshot): selected programme details and a live preview at the top, a dense channel guide below with logo, number and name, and groups in a side panel that can be hidden.
- R37. Text and spacing are smaller and denser, sized correctly on 4K screens (TiviMate density as the reference).
- R38. Changing channel shows the channel info overlay immediately instead of a loading spinner; buffering is indicated subtly.
- R39. While watching live, one key/button jumps back to the previously viewed channel (TiviMate-style "last channel" shortcut).
- R40. All on-demand playback (movies and episodes) offers audio-language and subtitle selection from the stream's tracks.
- R41. A playlist can also be added from Xtream login details (server, username, password), typed in or filled from a pasted provider link. The Google Drive file ID stays the default source.
- R42. An Xtream login playlist offers the same choice as R24: whether to load on-demand (Movies, TV Shows) with the guide and catch-up, or live channels only.
- R43. A playlist whose Xtream account is known shows its account details (status, expiry date, connections) in Settings even when on-demand processing is off (R24), for Drive, M3U URL and Xtream login sources.
- R44. *(proposed, U26)* While watching live, the user can pause and resume a channel on TV and phone. Resuming continues from the pause point, not the live edge. This works for any live channel, not only archive channels.
- R45. *(proposed, U26)* While behind live, the screen shows how far behind (for example "−2:15") and offers one action to jump back to live. Pausing never silently jumps to live; if the buffer cannot hold the pause, the user is told.
- R46. *(proposed, U26, later phase)* While behind live, the user can skip back and forward between the pause point and live (10 s / 30 s steps; Rewind and Fast-forward keys on TV). Rewind never goes earlier than where the user paused, because nothing is recorded before that. Without a pause, Rewind on live does nothing.
- R47. *(proposed, U26)* The pause buffer is temporary and bounded: it lives only for the current channel and session, has a size limit the user can choose or turn off, never fills the device's storage, and is deleted on channel change, leaving the player, or app stop.
- R48. *(proposed, U27)* Settings shows, for each playlist, when its source file was last updated and when the app last checked it, on TV and phone.
- R49. *(proposed, U27)* A refresh never relies on a cached copy: Drive requests ask for fresh data, and a refresh the user starts always downloads and re-reads the file instead of trusting the stored fingerprint.
- R50. *(proposed, U28)* Opening the guide always lists the group's channels straight away. Programme data fills in as it loads or as the guide import finishes, and a slow or failed guide load never hides the channels.

---

## Scope Boundaries

- No changes to the Python pipeline. Sharing the Drive file as "anyone with the link" is a one-time manual step, documented in this repo.
- No recording/PVR, multi-profile, casting, or picture-in-picture. (The U26 pause buffer is not PVR: it is temporary, per channel, and deleted when the user leaves the channel; nothing is kept or scheduled.) Multiple playlists are in scope; separate user profiles are not.
- No merging of live channels into one entry, and no merging of channels or titles across playlists.
- No Vega OS build. Vega devices cannot install APKs.
- No content is bundled or suggested by the app. It plays only what the user's playlist points to.

### Deferred to Follow-Up Work

- Amazon Appstore submission (sideload via Downloader is the v1 distribution route).
- Pipeline emitting machine-readable variant/quality metadata to replace app-side heuristics.
- Optional FFmpeg audio extension for codecs the device cannot decode or pass through (local build plus licence review).
- Remote config or crash reporting (must not leak stream URLs when added).
- Sharing favourites and watched status between devices. Options below were recorded on 2026-11-14. **Chosen 2026-11-30, now implemented:** a household-scoped list in the signed-in Google account's Drive, using in-app Google sign-in (an owner-hosted Apps Script relay was tried first and dropped as too technical). See the 2026-11-30 and 2026-12-03 addenda. Requirements: `docs/brainstorms/2026-11-30-household-watch-sync-requirements.md`.

#### Cross-device sync of favourites and watched status (options recorded 2026-11-14; superseded by watch sync)

Current state: personal data lives only in each device's Room tables (`favourite`, `playback_progress`, `title_pick`, `last_channel`, `recent_channel`, `title_override` in `core/database/src/main/kotlin/app/playlistplayer/core/database/entity/UserDataEntities.kt`). Rows are keyed by the local auto-increment `playlistId`, which differs per device. Channel keys `s:<streamId>` are stable across devices for Xtream; `o:<ordinal>` keys (plain M3U) are not stable if the playlist order changes. Merged `VodTitle.key` values match when both devices index the same playlist version.

| Option | How | Pros | Cons |
|---|---|---|---|
| 1. Export / import | Settings action shows a QR / 6-digit code; the other device pulls a one-off snapshot over the LAN. | Smallest build; no server or background work. | One-off copy; watched state drifts again. |
| 2. Peer-to-peer LAN sync | Each app advertises via Android NSD (mDNS, available on API 25) and runs a small embedded HTTP server; paired devices exchange changes since last sync on start, resume and after changes. | No extra hardware. | Both devices must be running; Fire TV kills background apps, so sync happens only while open. Embedded server, pairing and N-way merge make it the largest build. |
| 3. Home sync service | Small container next to the pipeline's existing Docker deployment; devices push and pull deltas on start, resume and after changes. | Always available; server is the authority, so merging is simplest; a sleeping stick catches up on next launch; fits the repo's Docker target. | Needs an always-on host (NAS, Pi or PC). |
| 4. Google Drive appDataFolder | Sync a small JSON file in Drive's hidden app folder (later found unusable: Google's TV sign-in rejects the scope). | Works off-LAN too. | Needs Google OAuth sign-in on Fire TV (awkward); not LAN-only. |

Foundations any option needs:
- Stable cross-device playlist key: a hash (for example SHA-256) of the SecureStore source reference (Drive file id / M3U URL). Never send the raw value; it is a secret.
- Tombstones: removing a favourite currently deletes the row, so other devices never learn of it. Keep a deleted flag plus timestamp.
- Last-write-wins per row: `playback_progress` and `title_pick` already have `updatedAt`; `favourite` only has `addedAt` and needs `updatedAt`. Fire Sticks use network time, so clock skew is acceptable.
- Scope: sync favourites, progress/watched and version picks. Keep last channel and recent channels per device. `title_override` is optional.
- Pairing before any exchange. Payloads carry only the keys above, never credentials or URLs.
- Profiles: deriving the key from each user's own Drive file means one person's devices sync together and stay separate from other household members. This fits `replace_credentials_multi.py` per-user playlists.

Recommendation at the time of writing (superseded 2026-11-30, see above): option 3 if an always-on host exists, otherwise option 2. Option 1 could ship first as a stepping stone, because options 2 and 3 need the same tombstones and stable playlist key.

Open questions for the user:
- Is there an always-on machine on the network that can run a container?
- Should favourites be shared only between one person's devices, or across different users' playlists?

---

## Context & Research

### Relevant Code and Patterns (this repo)

- `playlistCleaner:replace_credentials_multi.py` writes `8k_<username>.m3u`. Every URL embeds that user's credentials, so one Drive file per user is the security boundary.
- `playlistCleaner:upload_to_gdrive.py` (`_upload_file_internal`, `update_file`) updates an existing file by name, preserving the file ID. It sets no sharing permissions.
- `playlistCleaner:data/config/group_titles_with_flags.json` sets group order. The app reflects order from the file and never re-sorts groups.
- Playlist attributes observed: `CUID`, `tvg-id` (14,543/15,433 present), `tvg-name`, `tvg-logo`, `group-title`, `catchup-type`, `catchup-days`, `tvg-chno` (28). There is no `#EXTM3U url-tvg` header.

### External References

- Media3 release notes (1.11.x stable at plan time; 1.12 adds a Fire TV AC-3 freeze workaround): https://developer.android.com/jetpack/androidx/releases/media3
- Media3 live streaming (live offset/speed control applies to HLS/DASH, not progressive TS): https://developer.android.com/media/media3/exoplayer/live-streaming
- Media3 network stacks (OkHttp/Cronet Embedded where Play Services is absent): https://developer.android.com/media/media3/exoplayer/network-stacks
- Android TV memory guidance (buffer caps, low-RAM devices): https://developer.android.com/training/tv/playback/memory
- Compose for TV (tv-material stable; Tv lazy layouts removed in favour of foundation lazy layouts): https://developer.android.com/training/tv/playback/compose
- Room 3.0 (KSP-only, `@Fts5`): https://developer.android.com/jetpack/androidx/releases/room3
- Fire TV device specs and Fire OS versions: https://developer.amazon.com/docs/device-specs/device-specifications-fire-tv-streaming-media-player.html and https://developer.amazon.com/docs/fire-tv/fire-os-8.html
- Fire TV 4K tunnel mode and HDMI mode switching: https://developer.amazon.com/docs/fire-tv/4k-tunnel-mode-playback.html and https://developer.amazon.com/docs/fire-tv/4k-apis-for-hdmi-mode-switch.html
- Drive API resource keys and `files.get`: https://developers.google.com/drive/api/v3/resource-keys
- Xtream Codes / XUI.one player API (community docs; no official spec): https://drm-free.duckdns.org/thegame_1980/xui-one-api-docs/src/branch/main/xtream-codes-player-api-documentation.md
- Catch-up timeshift semantics (start time in server timezone): https://uniplayer.net/docs/specs/catchup/
- Vega OS devices cannot sideload APKs (news): https://www.aftvnews.com/these-are-the-fire-tvs-that-dont-support-sideloading-or-downloader-due-to-vega-os/

---

## Key Technical Decisions

- **Native Kotlin with Media3, not cross-platform:** playback quality on Fire TV is the top requirement. Media3 gives direct control of load control, extractors, tunneling and error handling, which Flutter/RN players hide.
- **Google Media3, not Amazon's ExoPlayer port:** the port is frozen at ExoPlayer 2.18.7, and Amazon's own Fire OS 14 guidance points to Media3. Pin the 1.11.x line and move to 1.12 once stable for the Fire TV AC-3 fix.
- **minSdk 25, Fire OS 6/7/8:** one APK also supports Android 7.1+ phones; the optimized release still requires device acceptance. Vega OS devices (Stick 4K Select, newer 2026 sticks) cannot run APKs and are out of scope.
- **One APK, two UI trees over shared ViewModels:** tv-material on TV and material3 on phone, selected at runtime by `UiModeManager`/leanback feature. Google advises against mobile Material on TV, and a shared presentation layer keeps behaviour identical.
- **Room 3 with `@Fts5` as the single source of truth:** 15k channels, large VOD lists and a multi-day EPG cannot live in heap on 1–2 GB devices. Everything streams into Room and UI pages from it. Greenfield means no Room 2 migration cost.
- **Drive download via Drive API v3 with a restricted API key, usercontent URL as fallback:** the metadata call returns `md5Checksum`/`version`, so refresh only downloads when the pipeline overwrote the file. The legacy `uc?export=download` endpoint is deprecated. The key is restricted to the Drive API and the app's package/signing SHA-1.
- **Credentials and file ID encrypted with an Android Keystore key, held in DataStore:** do not use the deprecated `androidx.security:security-crypto`. Stream URLs are never shown in UI or logs; a single redaction utility is used by all logging.
- **Provider `xmltv.php` is the default EPG, imported by a streaming pull-parser:** use gzip sniffing and filter by playlist channels and by a time window of now − max(catchup-days) to now + 2 days. Xtream `get_short_epg` backfills now/next on demand. This needs zero configuration and stays inside low-RAM budgets.
- **Consolidation is a pure-Kotlin module with table-driven tests:**
  - Live channels are never merged; the playlist decides what is listed. An other-versions lookup finds entries in the same playlist with the same `tvg-id` and normalized base name, in any group, and returns the top five by the comparator. Entries with an empty `tvg-id` match only on an identical normalized name. "+1" channels are never other versions.
  - Movies are keyed by `tmdb_id` when present, else normalized title + year. Titles are never merged across differing years, or across movies and series.
  - Users can split or merge VOD titles manually.
  - All matching is scoped to one playlist.
- **Version ranking is a single ordered comparator:** manual per-title pick, then the user's language list (default English first), then quality (4K > FHD > HD > SD), then non-backup over backup. The same comparator drives the VOD default pick and picker order, the order of other live versions, the failover target and next-episode continuity.
- **Playlist is the top-level scope for all data:** every channel, title, programme, favourite, progress record and override carries a playlist id. Sync, account status and connection limits are per playlist, so playlists stay independent and removing one is a scoped delete.
- **Playlist sources behind one interface:** a Drive source (Drive API md5 gate) and an M3U URL source (conditional GET with ETag/Last-Modified). An M3U URL may itself carry credentials (`get.php?username=&password=`), so it is stored encrypted like the Drive ID.
- **Xtream processing is opt-in per playlist:** it is chosen when the playlist is added and can be changed later. It is off when the playlist's URLs are not Xtream-shaped. Without it, the playlist is live-only. Its guide comes only from an EPG override URL, and it has no catch-up.
- **Keep-awake is tied to player state, not to screens:** one shared helper sets `keepScreenOn` while the player state is Preparing, Playing, Stalled, Retrying or Failover, and clears it otherwise. Fire TV's screensaver respects this flag.
- **TMDB for Trending only, matched to the catalog:** TMDB v3 `trending/{movie|tv}/week` with a build-time API key (`tmdb.apiKey` in `local.properties`, like the Drive key). Matching uses the provider's `tmdb` id, falling back to normalized title + year. TMDB never adds titles the provider lacks. Missing key or network failure hides the row. TMDB terms require a visible "Powered by TMDB" credit.
- **Fire OS 6 was revisited:** earlier API 25 support was reverted due to sluggish UI; the user later reported stable usage on a separate debug build and chose a unified API 25 release. See the 2026-11-14 addendum for release-test status.
- **Live as progressive `.ts` by default, HLS when the server allows and the user opts in:** `.ts` starts faster with no playlist round-trips. HLS adds live-window recovery on flaky networks. Format comes from `user_info.allowed_output_formats`.
- **Low-latency live buffer profile plus an app-level reconnect watchdog:**
  - Media3 live-speed control does not apply to progressive TS. Buffer-free behaviour comes from a tuned `DefaultLoadControl` (short start threshold, bounded max buffer scaled by device RAM) and a custom `LoadErrorHandlingPolicy` with long retry.
  - A watchdog re-prepares on stall.
  - Version failover happens only after retries are exhausted.
- **No live pre-buffering or parallel probing:** Xtream `max_connections` is often 1, and any preload or probe would consume it. Failover releases the current stream before opening the next.
- **SurfaceView output, display-mode switching via `preferredDisplayModeId`, tunneling as an opt-in setting:** SurfaceView gives correct HDR and frame timing. `Surface.setFrameRate` variants need API 30/31, which Fire OS 7 lacks. Tunneling is device-specific.
- **Catch-up URLs built by a strategy interface:** two variants, path-style `/timeshift/...` and `timeshift.php`. The start time is converted to `server_info.timezone`, with a user ±hours offset for misconfigured panels. Seeking inside an archive re-requests the URL with a new start when the server does not support range seeking.

---

## Open Questions

### Resolved During Planning

- Language handling: a global ranked language list (English first by default) plus a per-title language/quality filter and remembered manual pick (user answer).
- v1 includes search, favourites, continue watching and parental PIN (user answer).
- Minimum devices: Fire OS 6/7/8 devices and Android 7.1+ phones; phone and optimized Fire OS 6 release acceptance remain open (Vega exclusion from research).
- Drive access: link-shared file, no Google sign-in (user answer).
- Live channels: never merged. The playlist decides what is listed, and up to five other versions of the same channel are offered (user answer).
- Multiple playlists: added from a Drive file ID or an M3U URL, Xtream processing optional per playlist, content grouped under each playlist's name, and no merging across playlists (user answer).
- Fire OS 6: supported by the unified API 25 build after the later debug-device trial; release acceptance remains open.
- TMDB: build-time key; weekly trending list; full list default "Recently added" with A–Z / Release year switch (user answers).
- Home stays in the menu; Live TV becomes the start screen on TV and phone (agent default, user may revisit for phone).
- Drive file ID stability: preserved across pipeline uploads because `--backup` updates in place.

### Deferred to Implementation

- Provider facts to measure in the U1 spike:
  - whether `get_vod_streams` carries `tmdb`/`tmdb_id`
  - `allowed_output_formats`
  - `server_info.timezone` and whether timeshift honours it
  - `get_vod_streams` / `xmltv.php` sizes
  - whether archive URLs support Range seeking.
- Exact `DefaultLoadControl` numbers per device class, tuned against measured zap time and rebuffer counts on real hardware.
- Whether eager full-VOD sync or lazy per-category sync is used. This depends on the measured response size.
- Whether each older Fire TV model meets performance expectations on its current firmware; Fire OS 6 is now within minSdk.
- GCP project for the API key. The repo already has an OAuth client (`playlistCleaner:data/config/gdrive_credentials.json`), so a project exists. Confirm which project hosts the restricted key.

---

## Output Structure

```text
playlist-player-android/
  app/                        # single APK: DI, manifest (TV + phone), form-factor switch, navigation
  core/model/                 # domain types (Playlist, Channel, Title, Version, Programme)
  core/database/              # Room 3 schema, DAOs, FTS
  core/network/               # Drive client, Xtream client, OkHttp setup, redaction
  core/parsing/               # M3U streaming parser, XMLTV pull-parser
  core/consolidation/         # title/channel parsing, grouping, version comparator (pure Kotlin)
  core/player/                # Media3 player factory, load control, watchdog, failover, catch-up URLs
  core/sync/                  # WorkManager workers: playlist, Xtream catalog, EPG
  feature/onboarding/
  feature/playlists/
  feature/live/
  feature/epg/
  feature/vod/
  feature/search/
  feature/settings/
  ui/tv/                      # tv-material screens
  ui/mobile/                  # material3 screens
  baselineprofile/
docs/
  provider-spike.md
  distribution.md
```

---

## High-Level Technical Design

> The diagrams show the intended shape. Prose in Key Technical Decisions and the units is authoritative where they differ.

### Component topology

```mermaid
flowchart TB
  subgraph Pipeline[playlistCleaner pipeline]
    P[8k_user.m3u] -->|overwrite in place| D[(Google Drive file ID)]
  end
  subgraph App[Android APK]
    UI_TV[ui/tv] --> VM[feature ViewModels]
    UI_M[ui/mobile] --> VM
    VM --> DB[(Room 3 + FTS5)]
    VM --> PL[core/player]
    SYNC[core/sync workers] --> DB
    SYNC --> NET[core/network]
    SYNC --> PARSE[core/parsing]
    SYNC --> CONS[core/consolidation]
    PL --> CONS
    PL --> NET
  end
  D -->|Drive API v3 md5 gate| NET
  NET -->|player_api.php, xmltv.php| X[(Xtream provider)]
  PL -->|live / movie / series / timeshift URLs| X
```

### Sync pipeline (onboarding and refresh)

```mermaid
sequenceDiagram
  participant U as User
  participant S as PlaylistSyncWorker
  participant G as Drive API
  participant X as Xtream API
  participant R as Room
  U->>S: enter file ID (first run) / schedule / launch-if-stale
  S->>G: files.get metadata (md5Checksum, version)
  alt unchanged
    S-->>R: no-op
  else changed or first run
    S->>G: files.get alt=media (fallback: usercontent URL)
    S->>S: stream-parse M3U, derive host/user/pass
    S->>X: player_api.php (user_info, server_info)
    S->>X: get_live_streams (tv_archive, epg_channel_id)
    S->>R: upsert channels and groups (playlist order, scoped by playlist id)
    S->>X: VOD + series categories and streams
    S->>R: upsert titles and versions (consolidated)
    S->>S: enqueue EpgSyncWorker
  end
```

### Live playback, reconnect and failover

```mermaid
stateDiagram-v2
  [*] --> Preparing: selected playlist entry
  Preparing --> Playing: first frame
  Playing --> Stalled: no progress > watchdog threshold
  Playing --> Retrying: load error
  Stalled --> Retrying
  Retrying --> Playing: re-prepare succeeds
  Retrying --> ConnectionLimit: provider reports max connections
  Retrying --> Failover: retries exhausted
  Failover --> Preparing: release stream, top untried other version
  Failover --> Failed: no other versions left
  ConnectionLimit --> [*]: show "connections in use" (no failover)
  Failed --> [*]: show error with retry
```

### Catch-up URL construction

```text
programme (UTC start/stop from EPG)
  -> eligible if the entry (or one of its other versions) has archive and now - start <= archive days
  -> start_local = convert(start, server_info.timezone) + user offset hours
  -> duration_min = ceil((stop - start) / 60s)
  -> strategy.build(host, user, pass, stream_id, start_local, duration_min)
       PathStrategy:  /timeshift/{user}/{pass}/{duration}/{YYYY-MM-DD:HH-MM}/{id}.ts
       PhpStrategy:   /streaming/timeshift.php?username=&password=&stream=&start=&duration=
```

---

## Implementation Units

### Phase 1 — Foundations

### U1. Provider validation spike

**Goal:** Measure the provider facts that the design depends on before building against assumptions.

**Requirements:** R5, R7, R10, R13

**Dependencies:** None

**Files:**
- Create: `docs/provider-spike.md`
- Create: `core/network/src/test/resources/fixtures/` (redacted, trimmed sample responses: `user_info`, `get_live_streams`, `get_vod_streams`, `get_series_info`, `get_short_epg`, XMLTV excerpt)

**Approach:**
- Using a throwaway script or REPL against the real account, record:
  - `allowed_output_formats`, `max_connections`
  - `server_info.timezone`
  - presence and type of `tmdb`/`tmdb_id`
  - full `get_vod_streams` and `xmltv.php` sizes
  - Content-Length/Range support on a timeshift URL
  - whether path-style or `timeshift.php` catch-up works
- Play one catch-up programme and confirm which timezone interpretation lands on the right programme.
- Redact host, username and password from every fixture before committing.

**Test expectation:** none -- research spike; it produces the fixtures later units test against.

**Verification:** `docs/provider-spike.md` answers each deferred provider question. The fixtures contain no credentials or hostnames.

### U2. Project scaffold and platform configuration

**Goal:** A buildable multi-module app that installs and launches on Fire TV and phone and selects the right UI tree.

**Requirements:** R21

**Dependencies:** None

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`
- Create: `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/network_security_config.xml`, `app/src/main/res/drawable/banner.png`
- Create: `app/src/main/kotlin/.../FormFactor.kt`, `app/src/main/kotlin/.../MainActivity.kt`
- Test: `app/src/test/kotlin/.../FormFactorTest.kt`

**Approach:**
- minSdk 25; target SDK 36. APK signature v2 (AGP does not emit v1 at minSdk 25); uncompressed, aligned resources per Fire OS guidance.
- Manifest declares `LEANBACK_LAUNCHER` and `LAUNCHER`, `leanback` and `touchscreen` features `required=false`, and a 320×180 banner.
- The network security config permits cleartext, because provider hosts are `http://` and only known at runtime. Drive and other HTTPS calls stay HTTPS.
- DI (Hilt) and module skeletons per Output Structure.

**Test scenarios:**
- Happy path: a TV ui-mode configuration selects the TV tree; a normal phone configuration selects the mobile tree.
- Edge case: a phone with a connected keyboard or D-pad still selects mobile; TV detection relies on ui mode or the leanback feature, not on input type.

**Verification:** The debug APK installs via ADB on a Fire TV 4K Max and appears in the Fire TV apps row with its banner. The same APK launches on an Android phone.

### U3. Playlist acquisition, parsing and secure storage

**Goal:** Turn a Drive file ID into channels in Room, with change detection, credential derivation and failure tolerance.

**Requirements:** R1, R2, R3, R4

**Dependencies:** U2

**Files:**
- Create: `core/network/src/main/kotlin/.../drive/DriveClient.kt`, `core/network/src/main/kotlin/.../Redactor.kt`
- Create: `core/parsing/src/main/kotlin/.../m3u/M3uParser.kt`, `core/parsing/src/main/kotlin/.../m3u/AccountExtractor.kt`
- Create: `core/database/src/main/kotlin/.../` (entities: Playlist, Group, Channel, SyncState, all channel data keyed by playlist id; DAOs)
- Create: `core/sync/src/main/kotlin/.../PlaylistSyncWorker.kt`, `core/sync/src/main/kotlin/.../SecureStore.kt`
- Test: `core/network/src/test/kotlin/.../drive/DriveClientTest.kt`, `core/parsing/src/test/kotlin/.../m3u/M3uParserTest.kt`, `core/parsing/src/test/kotlin/.../m3u/AccountExtractorTest.kt`, `core/network/src/test/kotlin/.../RedactorTest.kt`, `core/sync/src/test/kotlin/.../PlaylistSyncWorkerTest.kt`

**Approach:**
- **Playlist scope:** every row written by this unit carries the playlist id. The first playlist is created at onboarding with a user-given name (default "My playlist").
- **DriveClient** does a metadata GET (`md5Checksum`, `version`, `size`), then `alt=media`. On API failure it falls back to `drive.usercontent.google.com/download?...&confirm=t`. It accepts an optional resource key. Errors are classified as NotFound, NotShared, QuotaExceeded, Network or Other.
- **M3uParser** streams line by line and preserves file order as the group/channel ordinal. It keeps UTF-8 names intact.
- **AccountExtractor** takes the majority host/user/pass across URLs. It flags (does not fail) when the playlist contains more than one account.
- **The worker** writes in batched transactions and swaps atomically, so the UI never sees a half-written playlist. On failure it keeps the previous data and records the failure for a "using cached copy from <date>" banner.
- Credential change on refresh invalidates the Xtream catalog sync state.

**Patterns to follow:** The pipeline's own playlist reading in `playlistCleaner:replace_credentials_multi.py` (attribute set and URL shape).

**Test scenarios:**
- Happy path: the fixture playlist parses to the expected channel count, group count and first-group order. Emoji group names round-trip unchanged.
- Happy path: the metadata md5 is unchanged from the stored value, so no media download happens.
- Edge case: an entry with a missing `tvg-id` or missing logo still parses; an `#EXTINF` with no following URL is skipped.
- Edge case: a playlist with a second host on a few lines uses the majority account and raises the mixed-account flag.
- Error path: a 404 maps to NotFound, a 403 `downloadQuotaExceeded` maps to QuotaExceeded, and an HTML response body maps to NotShared. Each leaves the previous playlist intact.
- Error path: the network drops mid-download, the transaction is not committed, and the previous channels remain queryable.
- Integration: a refresh with new credentials updates stored credentials and marks the VOD/EPG sync stale.
- Redaction: any URL containing `/live/u/p/` or `username=`/`password=` is masked by the Redactor.

**Verification:** Entering a real file ID on a device lists the groups in pipeline order. A forced refresh with an unchanged file makes no media request.

### U4. Xtream API client and catalog sync

**Goal:** For each playlist with Xtream processing enabled, fetch account status, live stream metadata (archive flags, EPG ids), and the VOD and series catalogs into Room.

**Requirements:** R7, R12, R22

**Dependencies:** U1, U3

**Files:**
- Create: `core/network/src/main/kotlin/.../xtream/XtreamClient.kt`, `core/network/src/main/kotlin/.../xtream/XtreamModels.kt`
- Create: `core/sync/src/main/kotlin/.../CatalogSyncWorker.kt`
- Create: `core/database/src/main/kotlin/.../` (entities: Title, TitleVersion, Series, Episode, Category, AccountStatus)
- Test: `core/network/src/test/kotlin/.../xtream/XtreamClientTest.kt`, `core/sync/src/test/kotlin/.../CatalogSyncWorkerTest.kt`

**Approach:**
- Use lenient decoding for numbers-as-strings, `""`/null, `tmdb` vs `tmdb_id`, and base64 EPG titles.
- Stream-decode large arrays straight into batched Room inserts. Never hold the full list in memory.
- `get_live_streams` is joined to playlist channels by stream id from the URL. It supplies `tv_archive`, `tv_archive_duration` and `epg_channel_id`. The playlist stays authoritative for which channels exist and their order.
- Series info (`get_series_info`) is fetched on demand when a series is opened and cached.
- Eager versus per-category sync follows the U1 size measurement.

**Test scenarios:**
- Happy path: the `user_info` fixture yields the expiry date, active/max connections and allowed formats; `server_info` yields the timezone.
- Edge case: `exp_date` null means "no expiry". `tmdb_id` as `""`, `0`, `"123"` or `123` normalizes to absent/absent/123/123.
- Edge case: `get_series_info` episodes keyed by season string ("1", "10") sort numerically.
- Error path: `auth: 0` or `status: Expired` surfaces an account-expired state and stops further catalog calls.
- Integration: a playlist channel whose stream id is missing from `get_live_streams` still plays live but has no archive flag.

**Verification:** After sync on a device, movie and series categories list with artwork, and channel archive flags match the playlist's `catchup-days` entries.

### U5. Consolidation engine

**Goal:** Find other versions of live channels, group VOD versions, and rank both with one comparator.

**Requirements:** R11, R13, R14, R15, R16

**Dependencies:** U1 (real sample names)

**Files:**
- Create: `core/consolidation/src/main/kotlin/.../TitleTokenizer.kt`, `core/consolidation/src/main/kotlin/.../AlternativeFinder.kt`, `core/consolidation/src/main/kotlin/.../TitleGrouper.kt`, `core/consolidation/src/main/kotlin/.../VersionComparator.kt`, `core/consolidation/src/main/kotlin/.../Overrides.kt`
- Test: `core/consolidation/src/test/kotlin/.../TitleTokenizerTest.kt`, `core/consolidation/src/test/kotlin/.../AlternativeFinderTest.kt`, `core/consolidation/src/test/kotlin/.../TitleGrouperTest.kt`, `core/consolidation/src/test/kotlin/.../VersionComparatorTest.kt`

**Approach:**
- **Tokenizer** extracts:
  - language prefixes and tags (`EN -`, `|FR|`, `[EN]`)
  - quality (`8K`, `4K`, `UHD`, `2160p`, `FHD`, `1080p`, `HD`, `720p`, `SD`, `RAW`)
  - codec (`HEVC`, `H265`)
  - frame rate (`50FPS`, `1080p50`)
  - flags (`MULTI-SUB`, `DUAL`, `Backup`)
  - year.

  It returns a normalized base name (NFKD, diacritics stripped, lowercase, alphanumerics only).
- **Quality ranking:** `8K` and `RAW` rank with or above 4K, and their treatment is confirmed against the U1 samples. "Backup" is a failover flag, not a quality.
- **AlternativeFinder:** never changes which channels a group lists. For a given entry, it returns up to five other entries from the same playlist, in any group. They must share the `tvg-id` and normalized base name; with an empty `tvg-id`, an identical normalized name only. They are ordered by the comparator. "+1" channels are never other versions.
- **TitleGrouper:** use `tmdb_id` when present, else base name + year. A missing year never merges with a known year. Movies and series are separate namespaces.
- **VersionComparator:** manual pick, then language list position, then quality, then non-backup, then provider order.
- **Overrides:** user split/merge records for VOD titles are applied after grouping and survive re-sync.

**Execution note:** Implement test-first from a table of real (redacted) names captured in U1.

**Test scenarios:**
- Happy path: "BBC One London", "BBC One (Backup)" and "BBC One 4K" sharing a `tvg-id` stay three listed entries. From "BBC One London", the other versions are [4K, Backup] in that order.
- Happy path: "Sky Sports Main Event 1080p50" in "Sky Sports" lists the UHD entry from "4K Channels" first among its other versions.
- Edge case: a channel with eight matching entries returns only the top five.
- Happy path: "EN - Dune (2021) 4K", "|FR| Dune (2021)" and "Dune (2021) FHD" with the same `tmdb_id` form one title. With languages [English, French] the default is the EN 4K version.
- Edge case: "Dune (1984)" and "Dune (2021)" stay separate titles.
- Edge case: "Channel 4 +1" is never an other version of "Channel 4".
- Edge case: two entries with empty `tvg-id` are other versions only when their normalized names are identical.
- Edge case: matching entries in a different playlist are never returned.
- Edge case: a title with only a non-preferred language stays visible and its default is the best quality in that language.
- Edge case: "TNT Sports 4 (1080p50)" parses as FHD with 50fps and the base name "tnt sports 4".
- Error path: an unparseable name falls back to its own single-version group, never dropped.
- Integration: a user "split" override on a merged VOD title persists after a catalog re-sync.

**Verification:** On the real playlist, live group membership and order are unchanged, and channels with duplicates show other versions. On the VOD fixtures, consolidation reduces the title count. A manual review of a 100-item random sample shows no merges across years or languages beyond what the rules allow.

### U15. Multiple playlists: registry, M3U URL source and per-playlist sync

**Goal:** Let the user hold several named playlists, each from a Drive file ID or an M3U URL, with optional Xtream processing, synced independently.

**Requirements:** R23, R24, R25, R26, R27

**Dependencies:** U3, U4

**Files:**
- Create: `core/network/src/main/kotlin/.../source/PlaylistSource.kt`, `core/network/src/main/kotlin/.../source/M3uUrlSource.kt`
- Create: `core/sync/src/main/kotlin/.../PlaylistOrchestrator.kt`
- Create: `feature/playlists/src/main/kotlin/.../PlaylistsViewModel.kt`, `feature/playlists/src/main/kotlin/.../PlaylistRepository.kt`
- Test: `core/network/src/test/kotlin/.../source/M3uUrlSourceTest.kt`, `core/sync/src/test/kotlin/.../PlaylistOrchestratorTest.kt`, `feature/playlists/src/test/kotlin/.../PlaylistRepositoryTest.kt`

**Approach:**
- `PlaylistSource` has two implementations: the U3 Drive client, and `M3uUrlSource` (conditional GET with ETag/Last-Modified, falling back to a content hash).
- Each playlist record holds a name, the source type, the encrypted source reference, an Xtream-enabled flag and its derived account.
- `PlaylistOrchestrator` schedules playlist, catalog and EPG sync per playlist and runs playlists one at a time, to stay within low-RAM budgets.
- Xtream processing defaults on when the URLs are Xtream-shaped (`/live/u/p/` or `get.php?username=&password=`). It is unavailable otherwise.
- Removal is one scoped delete across all playlist-keyed tables.
- The add/edit UI lives in U9 (onboarding flow reused for "Add playlist") and U12 (management).

**Test scenarios:**
- Happy path: adding a second playlist by M3U URL creates its own groups under its name, and the first playlist's data is unchanged.
- Happy path: an M3U URL answering 304 Not Modified skips parsing.
- Happy path: an M3U URL of the form `get.php?username=&password=` derives the Xtream account and defaults the toggle on.
- Edge case: a playlist whose URLs are not Xtream-shaped has the toggle disabled and loads live channels only.
- Edge case: two playlists on the same provider account are still separate; their content is not merged.
- Error path: one playlist's sync fails while another succeeds; only the failing playlist shows the cached-copy banner.
- Integration: removing a playlist cancels its scheduled work and deletes all its rows; search no longer returns its entries.

**Verification:** On a device with two playlists, Live, Movies and Series each show both playlist names as sections, and removing one leaves the other fully working.

### Phase 2 — Playback, EPG and catch-up

### U6. Player core: low-buffer live, 4K, reconnect and failover

**Goal:** One reusable Media3 player configured for fast live start, resilient reconnect, 4K output and failover to other versions.

**Requirements:** R9, R10, R11, R22

**Dependencies:** U2, U3, U4, U5

**Files:**
- Create: `core/player/src/main/kotlin/.../PlayerFactory.kt`, `core/player/src/main/kotlin/.../LiveLoadControl.kt`, `core/player/src/main/kotlin/.../LiveErrorPolicy.kt`, `core/player/src/main/kotlin/.../PlaybackWatchdog.kt`, `core/player/src/main/kotlin/.../FailoverController.kt`, `core/player/src/main/kotlin/.../DisplayModeSwitcher.kt`, `core/player/src/main/kotlin/.../StreamUrlBuilder.kt`
- Test: `core/player/src/test/kotlin/.../FailoverControllerTest.kt`, `core/player/src/test/kotlin/.../PlaybackWatchdogTest.kt`, `core/player/src/test/kotlin/.../StreamUrlBuilderTest.kt`, `core/player/src/test/kotlin/.../LiveErrorPolicyTest.kt`

**Approach:**
- **Instance and data source:** a single long-lived ExoPlayer per process, released when the app is backgrounded. OkHttp data source with connection pooling and a short connect timeout.
- **Buffering:**
  - Live profile: a low start threshold (about 1–1.5 s), a bounded max buffer, and a byte cap scaled by `ActivityManager.isLowRamDevice()`/memory class.
  - VOD profile: larger buffers.
  - Exact numbers are tuned on device.
- **Extractor:** TS extractor flags chosen from U1 stream inspection.
- **Error handling:** `LiveErrorPolicy` retries indefinitely with capped backoff for network errors on live. It surfaces HTTP 401/403/509-class responses immediately as an account or connection-limit error.
- **Watchdog:** re-prepares at the live edge after N seconds without progress.
- **Failover:**
  - `FailoverController` switches to the top untried other version from U5 only after retries are exhausted. It tries at most five.
  - It always releases before opening the next version.
  - It never fails over on a connection-limit error.
  - The preferred version is retried on the next zap.
- **Video output:** SurfaceView.
- **Tunneling:** off by default; a setting enables it.
- **Display mode:** `DisplayModeSwitcher` picks a `Display.Mode` matching content resolution and frame rate via `preferredDisplayModeId` when the user enables "match frame rate".
- **Audio:** passthrough relies on Media3 `AudioCapabilities`. No FFmpeg in v1.
- **Format:** `StreamUrlBuilder` builds live `.ts`/`.m3u8`, `/movie/` and `/series/` URLs from account, id and container extension.

**Test scenarios:**
- Happy path: selecting an FHD entry plays that entry, even when a 4K other version exists.
- Error path: after retries are exhausted on the selected entry, the controller releases it and prepares the top other version, then the next. When all fail, it reports Failed.
- Error path: a 403/connection-limit response stops immediately with a ConnectionLimit state and no failover.
- Edge case: a stall of more than the threshold triggers exactly one re-prepare at the live edge, not repeated overlapping re-prepares.
- Edge case: zapping during a pending retry cancels the retry and the old channel's watchdog.
- Happy path: the URL builder yields `.m3u8` when the format setting is HLS and `allowed_output_formats` includes it, and falls back to `.ts` otherwise.

**Verification (device):**
- On Fire TV 4K Max over wired or 5 GHz, a measured live zap time and a 30-minute rebuffer count are recorded as a baseline for the targets set in U14.
- A 4K HEVC 50fps channel plays without dropped-frame stutter (debug overlay).
- Unplugging the network for 10 s recovers without user action.

### U7. EPG import and mapping

**Goal:** Populate programmes for playlist channels from the provider EPG by default or a user override, within memory limits.

**Requirements:** R5, R6

**Dependencies:** U3, U4

**Files:**
- Create: `core/parsing/src/main/kotlin/.../xmltv/XmltvParser.kt`, `core/parsing/src/main/kotlin/.../xmltv/XmltvTime.kt`
- Create: `core/sync/src/main/kotlin/.../EpgSyncWorker.kt`, `core/sync/src/main/kotlin/.../EpgMatcher.kt`
- Create: `core/database/src/main/kotlin/.../` (Programme entity indexed on channel key + start; EpgSource state)
- Test: `core/parsing/src/test/kotlin/.../xmltv/XmltvParserTest.kt`, `core/parsing/src/test/kotlin/.../xmltv/XmltvTimeTest.kt`, `core/sync/src/test/kotlin/.../EpgMatcherTest.kt`, `core/sync/src/test/kotlin/.../EpgSyncWorkerTest.kt`

**Approach:**
- The source is the override URL if set, else `xmltv.php` for the account.
- Sniff gzip by magic bytes. Parse with `XmlPullParser` in one streaming pass.
- Pre-build the set of wanted channel keys and skip non-matching `<channel>`/`<programme>` elements and those outside the window.
- Batched inserts replace programmes per source atomically.
- **Matching order:** exact `tvg-id` (or `epg_channel_id`), then case-insensitive id, then normalized display name.
- **Fallback:** with an override active, unmatched channels fall back to provider programmes. The match rate is stored for Settings.
- Short-EPG lookups fill now/next for channels with no programmes.
- The worker runs after playlist sync and daily, constrained to unmetered/idle. It stays within the TV background memory budget.

**Test scenarios:**
- Happy path: the fixture XMLTV imports programmes only for channels in the playlist, within the window.
- Happy path: `20261029190000 +0100` parses to the correct UTC instant; `+0000` and a missing offset (treated as UTC) both parse.
- Edge case: a gzipped body without a gzip content-type is detected and decompressed.
- Edge case: two playlist entries sharing a `tvg-id` both resolve to the same programme rows.
- Error path: an override URL that returns 404 or non-XML keeps the previous EPG and records an error for Settings.
- Error path: malformed XML midway commits nothing for that run.
- Integration: switching from override back to default re-imports from `xmltv.php` and updates the match rate.

**Verification:** On a Fire TV 4K Max, importing the real provider EPG completes in the background without the app being killed. The EPG grid shows now/next for most UK guide channels.

### U8. Catch-up

**Goal:** Play past programmes on archive channels from the EPG, and restart the current programme.

**Requirements:** R7, R8

**Dependencies:** U4, U6, U7

**Files:**
- Create: `core/player/src/main/kotlin/.../catchup/CatchupUrlStrategy.kt`, `core/player/src/main/kotlin/.../catchup/CatchupEligibility.kt`, `core/player/src/main/kotlin/.../catchup/CatchupSession.kt`
- Test: `core/player/src/test/kotlin/.../catchup/CatchupUrlStrategyTest.kt`, `core/player/src/test/kotlin/.../catchup/CatchupEligibilityTest.kt`, `core/player/src/test/kotlin/.../catchup/CatchupSessionTest.kt`

**Approach:**
- **Eligibility:** a programme is eligible when the entry or one of its other versions has archive (`tv_archive`/`catchup-days`) and the programme started within the archive window and has ended. Restart is offered for the airing programme.
- **Version choice:** if the selected entry has no archive but one of its other versions does, catch-up uses that other version.
- **Time conversion:** convert the UTC programme start to `server_info.timezone` (java.time), plus the Settings offset. Duration is rounded up to whole minutes.
- **URL style:** the path strategy is the default; the php strategy is selected by the U1 result or a setting.
- **Seeking:** use native seeking when the server reports length/range support (from U1). Otherwise seeks rebuild the URL with an adjusted start.
- **Timeline:** `CatchupSession` exposes the programme's own timeline (0 to duration) to the UI either way.

**Test scenarios:**
- Happy path: a programme 20:00–21:00 UTC on 2026-10-29 with server timezone Europe/London (GMT after the Oct 25 DST change) builds start `2026-10-29:20-00`, duration 60.
- Edge case: the same programme on 2026-10-20 (BST) builds `2026-10-20:21-00`.
- Edge case: a programme spanning the DST transition computes duration from UTC instants, not wall clock.
- Edge case: a programme that ended 3 days + 1 minute ago on a 3-day channel is not eligible; one that has not ended is restart-only.
- Edge case: the user offset of −1 h shifts the start by one hour.
- Happy path: without range support, seeking to 35:00 rebuilds the URL with start + 35 min and the session reports position 35:00.
- Integration: a 4K entry without archive, whose HD other version has archive, plays catch-up via HD.

**Verification:** On a real account, three past programmes across two days and one restart-programme action start at the correct programme start (±1 minute).

### Phase 3 — User experience

### U9. Shared presentation layer and TV UI

**Goal:** D-pad-first TV screens for onboarding, live channels, player overlay and the EPG grid over shared ViewModels.

**Requirements:** R1, R4, R7, R8, R11, R21, R22

**Dependencies:** U3, U6, U7, U8

**Files:**
- Create: `feature/onboarding/src/main/kotlin/.../OnboardingViewModel.kt`, `feature/live/src/main/kotlin/.../LiveViewModel.kt`, `feature/epg/src/main/kotlin/.../EpgViewModel.kt`
- Create: `ui/tv/src/main/kotlin/.../onboarding/`, `ui/tv/src/main/kotlin/.../live/`, `ui/tv/src/main/kotlin/.../player/`, `ui/tv/src/main/kotlin/.../epg/`
- Test: `feature/onboarding/src/test/kotlin/.../OnboardingViewModelTest.kt`, `feature/live/src/test/kotlin/.../LiveViewModelTest.kt`, `feature/epg/src/test/kotlin/.../EpgViewModelTest.kt`, `ui/tv/src/androidTest/kotlin/.../FocusNavigationTest.kt`

**Approach:**
- **Onboarding:** a single field with an on-screen keyboard, a playlist name, and the "Process Xtream account (Movies, Series, guide, catch-up)" toggle, on by default when URLs are Xtream-shaped. It also accepts a pasted full Drive share link and extracts the ID. Progress is shown per stage (playlist, channels, catalog, guide), and channels are usable before the EPG finishes.
- **Live:**
  - Group rail sectioned by playlist name, then channel list, paged from Room.
  - The player overlay shows now/next, a quality badge, and an "Other versions" list of up to five entries (long-press OK or an overlay button).
  - Channel up/down and number entry; the last channel is remembered.
- **EPG grid:**
  - Paged in time and channel.
  - Past programmes on archive channels carry a catch-up icon; OK plays from the start.
  - The airing programme offers "watch live" or "restart".
- **Account and sync status:** expiry warnings and connection-limit messages surface in a status area. The cached-copy banner from U3 appears here.
- **Navigation:** foundation lazy layouts with tv-material components, plus explicit focus restoration on back navigation.

**Test scenarios:**
- Happy path: entering a full share URL extracts the file ID and starts sync.
- Error path: NotShared shows an instruction to set "anyone with the link". NotFound asks the user to re-check the ID. Both keep the user on the onboarding screen.
- Happy path: OK on a catch-up-eligible past programme starts a catch-up session for that programme.
- Edge case: OK on a past programme of a non-archive channel shows details only, with no play action.
- Edge case: returning from the player to the EPG restores focus to the previously focused programme.
- Integration: a ConnectionLimit state from the player shows "N of M connections in use" and does not navigate away.

**Verification:** A full first-run flow on Fire TV works by remote only: ID entry, live channel playing, EPG browse, and catch-up play.

### U10. VOD browse, detail and series navigation

**Goal:** Movies and series browsing with merged titles, per-title language/quality filter, version picker and episode continuity.

**Requirements:** R12, R13, R14, R15, R16, R19

**Dependencies:** U4, U5, U6

**Files:**
- Create: `feature/vod/src/main/kotlin/.../VodBrowseViewModel.kt`, `feature/vod/src/main/kotlin/.../TitleDetailViewModel.kt`, `feature/vod/src/main/kotlin/.../SeriesViewModel.kt`, `feature/vod/src/main/kotlin/.../PlaybackProgressRepository.kt`
- Create: `ui/tv/src/main/kotlin/.../vod/`
- Test: `feature/vod/src/test/kotlin/.../TitleDetailViewModelTest.kt`, `feature/vod/src/test/kotlin/.../SeriesViewModelTest.kt`, `feature/vod/src/test/kotlin/.../PlaybackProgressRepositoryTest.kt`

**Approach:**
- **Browse:** sections per playlist name, then category rails with posters, one card per merged title.
- **Detail:**
  - Plot, artwork and metadata from `get_vod_info` / `get_series_info`.
  - Language and quality filter chips over that title's versions.
  - The default version comes from the comparator.
  - A manual pick is remembered per title.
- **Series:**
  - Season list, then episodes.
  - Per-episode versions are merged across the title's sources. Only versions that contain the episode are offered.
  - Auto-advance keeps the chosen language and quality when available, else the comparator's next best.
- **Progress:** saved periodically and on stop. Resume is offered between 5% and 95%; an episode counts as watched at 90%.

**Test scenarios:**
- Happy path: a title with EN 4K, EN HD and FR FHD versions and the default language list defaults to EN 4K. Filtering to French shows only FR FHD.
- Happy path: a user's manual FR pick persists and is the default on the next visit.
- Edge case: episode 5 exists only in the HD source. Auto-advance from the 4K source plays HD episode 5, then returns to 4K for episode 6 when available.
- Edge case: progress at 3% does not offer resume; progress at 96% marks it watched and does not offer resume.
- Error path: `get_series_info` failure shows a retry state and leaves the browse list usable.

**Verification:** On device, a merged movie plays in the preferred language and quality. A series auto-advances three episodes with continuity.

### U11. Search, favourites, recent and continue watching

**Goal:** Fast discovery across 15k channels and the VOD catalog, plus personal rows.

**Requirements:** R17, R18, R19

**Dependencies:** U3, U4, U5, U10

**Files:**
- Create: `core/database/src/main/kotlin/.../search/` (FTS5 tables over channel and title names)
- Create: `feature/search/src/main/kotlin/.../SearchViewModel.kt`, `feature/live/src/main/kotlin/.../FavouritesRepository.kt`
- Create: `ui/tv/src/main/kotlin/.../search/`, `ui/tv/src/main/kotlin/.../home/`
- Test: `feature/search/src/test/kotlin/.../SearchViewModelTest.kt`, `core/database/src/test/kotlin/.../search/SearchDaoTest.kt`, `feature/live/src/test/kotlin/.../FavouritesRepositoryTest.kt`

**Approach:**
- FTS5 with the trigram tokenizer for substring matching over normalized names. Results are grouped and labelled by playlist name. VOD results are merged titles. Live results are the playlist entries.
- The FTS index is rebuilt after each sync rather than through per-row triggers.
- A home screen shows Continue watching, Favourite channels, Recent channels, then live groups.
- Favourites attach to stable keys (playlist id + stream id for channels, merged title key for VOD), so they survive re-sync.

**Test scenarios:**
- Happy path: "bbc one" returns the BBC One entries grouped under each playlist's name.
- Happy path: a partial "dun" returns Dune titles; case and diacritics are ignored.
- Edge case: after a re-sync removes a favourited channel, the favourite is hidden, not crashed on. It reappears if the channel returns.

**Verification:** On a Fire TV 4K Max, search results update while typing without visible lag.

### U12. Settings, preferences and parental PIN

**Goal:** One place for account, sync, EPG, playback and content preferences.

**Requirements:** R6, R14, R20, R22

**Dependencies:** U3, U6, U7, U8

**Files:**
- Create: `feature/settings/src/main/kotlin/.../SettingsViewModel.kt`, `feature/settings/src/main/kotlin/.../PreferencesRepository.kt`, `feature/settings/src/main/kotlin/.../ParentalControl.kt`
- Create: `ui/tv/src/main/kotlin/.../settings/`
- Test: `feature/settings/src/test/kotlin/.../SettingsViewModelTest.kt`, `feature/settings/src/test/kotlin/.../ParentalControlTest.kt`

**Approach:**
- **Playlists:** add, rename, edit source (Drive file ID or M3U URL), toggle Xtream processing, refresh, or remove (confirms, then deletes that playlist's data only). Each shows expiry and connections when Xtream is enabled. Refresh interval.
- **Guide:** EPG override URL with a "test" action and the match rate; catch-up time offset.
- **Playback:** live format (TS/HLS), match frame rate, tunneling.
- **Content:** a language preference list (default English first, reorderable) and quality preference. Group/category visibility. Parental PIN.
- **Parental PIN:**
  - The PIN is stored as a salted hash.
  - Locked groups are excluded from browse and search, and unlock lasts for the session.
  - A keyword list proposes adult groups for locking on first sync. The user confirms; nothing is auto-hidden silently.

**Test scenarios:**
- Happy path: reordering languages to [Hindi, English] changes the default version on a title with both.
- Happy path: "test" on a valid override URL reports the channel match rate before saving.
- Error path: the wrong PIN three times applies a short lockout; locked groups stay hidden.
- Integration: locked groups' channels and titles never appear in search results, home rows or the EPG until unlocked.
- Edge case: removing a playlist deletes its channels, titles, EPG, favourites, progress and overrides, and leaves other playlists untouched.
- Edge case: turning Xtream processing off removes that playlist's Movies, Series, provider EPG and catch-up, and keeps its live channels.

**Verification:** Every setting persists across app restart and changes behaviour without reinstall.

### U13. Mobile UI

**Goal:** Touch layouts for all features over the same ViewModels.

**Requirements:** R21

**Dependencies:** U9, U10, U11, U12

**Files:**
- Create: `ui/mobile/src/main/kotlin/.../` (onboarding, live, player, epg, vod, search, settings)
- Test: `ui/mobile/src/androidTest/kotlin/.../MobileNavigationTest.kt`

**Approach:**
- Use Material3 with bottom navigation (Home, Live, Guide, Movies, Series, Search).
- Player: a fullscreen landscape player with gesture controls. The "Other versions" list and the VOD version picker are bottom sheets.
- No feature logic in UI; any gap found is fixed in the shared ViewModel.

**Test scenarios:**
- Happy path: onboarding, a live channel playing and a catch-up programme work by touch on a phone emulator.
- Edge case: rotation during playback does not restart the stream.

**Verification:** Parity checklist: every TV feature from U9–U12 is reachable on phone.

### U14. Performance hardening and release

**Goal:** Meet the start-up and zap targets on target devices and ship a sideloadable signed APK.

**Requirements:** R9, R10, R21

**Dependencies:** U6, U9, U13

**Files:**
- Create: `baselineprofile/src/main/kotlin/.../BaselineProfileGenerator.kt`
- Create: `docs/distribution.md`
- Create: `shamz84/playlistCleaner: docs/ANDROID_PLAYER_SETUP.md` (how to share each `8k_<username>.m3u` as "anyone with the link" and hand out its file ID)
- Test: `baselineprofile/src/main/kotlin/.../StartupBenchmark.kt`

**Approach:**
- **Targets:** set numeric targets on Fire TV 4K Max:
  - cold start to first channel with a warm cache
  - first-run time to first channel
  - live zap time
  - rebuffers per hour.

  Tune `LiveLoadControl` and paging against them.
- **Baseline Profiles:** cover launch, zap and EPG scroll.
- **Device matrix:** Fire TV Stick 4K (2nd gen), 4K Max (1st and 2nd gen), Cube, and one Android 9 and one current phone.
- **Signing and distribution:** release signing with v1+v2. `docs/distribution.md` covers sideload via Downloader and the Vega OS limitation.
- **Setup doc in this repo:** covers Drive sharing and the security note that the file ID grants access to that account.

**Test scenarios:**
- Happy path: the startup benchmark meets the cold-start target on the reference device.
- Integration: a 2-hour soak on a 4K channel shows no memory growth beyond the defined budget and no stuck-player error.

**Verification:** A signed release APK installs via Downloader on each matrix device and passes the U9 first-run flow.

### Phase 4 — Post-test refinements

### U16. Keep the screen awake during playback

**Goal:** Stop the Fire TV screensaver interrupting playback.

**Requirements:** R28

**Dependencies:** U6, U9, U10, U13

**Files:**
- Create: `app/src/main/kotlin/app/playlistplayer/ui/common/KeepScreenOn.kt`
- Modify: TV and phone player screens (`ui/tv/player/*`, `ui/tv/vod/VodPlayerScreen.kt`, `ui/mobile/player/*`)
- Test: `app/src/test/kotlin/app/playlistplayer/ui/common/ScreenWakePolicyTest.kt`

**Approach:** Map the player state to an `active` flag; one composable toggles `View.keepScreenOn` and clears it on dispose.

**Test scenarios:**
- Playing, Preparing, Stalled, Retrying, Failover → awake; Paused, Ended, Failed, ConnectionLimit, AccountExpired, Idle → not awake.
- Leaving the player screen clears the flag.

**Verification:** On Fire TV, a live channel plays past the screensaver timeout without the screensaver appearing; pausing lets it start.

### U17. Merged Live TV start screen

**Goal:** One Live TV screen combining the group rail and the guide grid, used as the default landing screen.

**Requirements:** R29, R30

**Dependencies:** U9, U13, U16

**Files:**
- Create: `app/src/main/kotlin/app/playlistplayer/ui/common/live/LiveTvViewModel.kt`, `app/src/main/kotlin/app/playlistplayer/ui/tv/livetv/`, `app/src/main/kotlin/app/playlistplayer/ui/mobile/livetv/`
- Modify: `feature/shell/ShellViewModel.kt` (destinations), `ui/tv/TvRoot.kt`, `ui/tv/shell/TvShell.kt`, `ui/mobile/MobileRoot.kt`, `ui/mobile/navigation/MobileNavigation.kt`
- Test: `app/src/test/kotlin/app/playlistplayer/ui/common/live/LiveTvViewModelTest.kt`, `feature/shell/ShellViewModelTest.kt`, `ui/mobile/navigation/MobileNavigationTest.kt`, `wiring/AppWiringTest.kt`

**Approach:** Replace the Live and Guide destinations with `LiveTv`; menu order Live TV, Home, Movies, TV Shows, Search, Settings. Reuse `LiveBrowseSource` for the rail and `EpgGridViewModel` for the grid. Remember the last group and restore focus to the last channel after the player. Number entry still jumps within the group.

**Test scenarios:**
- Cold start with playlists lands on Live TV; without playlists shows onboarding.
- Selecting a group shows its grid; channels without guide data still listed.
- OK/tap on a channel name routes to live playback; programme routing unchanged (catch-up, restart, details).
- Returning from the player restores the group and focused channel.

**Verification:** On Fire TV, the app opens on Live TV and a channel can be played and a catch-up programme started from the same screen.

### U18. Movies and TV Shows: Trending, Continue watching, full list

**Goal:** Replace category rails with Trending, Continue watching and a sortable full list; rename Series to TV Shows.

**Requirements:** R31, R32, R33

**Dependencies:** U4, U5, U10, U11

**Files:**
- Create: `core/network/src/main/kotlin/app/playlistplayer/core/network/tmdb/` (client, models), Room cache table + migration in `:core:database`, `app/.../feature/vod/TrendingRepository.kt`
- Modify: `app/build.gradle.kts` (BuildConfig `TMDB_API_KEY`), `feature/vod/VodBrowseViewModel.kt`, `ui/tv/vod/VodBrowseScreen.kt`, `ui/mobile/vod/MobileVodBrowseScreen.kt`, string resources ("Series" → "TV Shows")
- Test: `core/network/src/test/.../tmdb/TmdbClientTest.kt`, `app/src/test/.../feature/vod/TrendingRepositoryTest.kt`, `VodBrowseViewModelTest.kt`

**Approach:** Fetch trending pages 1–3 per kind, cache with fetchedAt, refetch only when older than 24 h. Match to merged catalog titles by tmdb id, else normalized title + year; keep TMDB rank order; respect parental hiding. Continue watching uses `PlaybackProgressRepository`. Full list per playlist section, paged, default newest `added` first, with A–Z and Release year sorts persisted per section. Never log the key.

**Test scenarios:**
- Trending shows only catalog matches, in rank order; title+year fallback matches when tmdb id is missing; hidden categories excluded.
- Missing key or failed fetch → Trending row hidden, rest of the screen works.
- No refetch within 24 h of a successful fetch.
- Movies Continue watching excludes completed movies; TV Shows shows one card per show with the next episode.
- Sort orders: Recently added, A–Z, Release year with unknown years last; choice persists per section.
- The TMDB key never appears in logged errors.

**Verification:** On Fire TV, Movies and TV Shows open with Trending populated from the user's catalog, and switching sort reorders the full list.

### Phase 5 — Performance and UX redesign

Historical planning direction: start with U19 to inform U20. U20–U23 were subsequently implemented, but U19 device measurement remains outstanding; see the session addendum.

### U19. Measure on the Fire TV

**Goal:** Find what makes the device sluggish before redesigning.

**Requirements:** R34

**Dependencies:** none (needs the Fire TV on adb)

**Approach:** Profile the current build over adb: `top`/`dumpsys cpuinfo` during first sync and while browsing, `dumpsys gfxinfo` frame stats on Live TV, Movies and TV Shows, `dumpsys meminfo`, and a Perfetto trace of opening Movies. Suspects: whole-catalog `TitleGrouper` runs (browse, trending, search index) over ~45k movies and ~11k series, the 86 MB EPG import, catalog sync and search rebuild running at the same time, and Compose recomposition in large grids. Record numbers and set targets (frame time, cold start, zap time, background CPU).

**Test expectation:** none -- measurement unit; it produces targets and a ranked cause list.

**Verification:** A short report in `docs/performance.md` with measured numbers and the top causes.

### U20. Cheap VOD data path

**Goal:** Browse Movies and TV Shows without heavy on-device computation.

**Requirements:** R35

**Dependencies:** U19

**Approach (to confirm after U19):** Move title grouping out of the browse path: compute merged-title keys once per catalog sync in a background worker with low priority, store them in Room, and page from indexed queries. Use the Xtream API per category (`get_vod_streams&category_id=`, `get_series&category_id=`) where a full fetch is too heavy, and fetch details (`get_vod_info`, `get_series_info`) only on demand. Trending matches through an indexed tmdb column, not by grouping the catalog. Re-introduce a cleaned category list (empty, adult and duplicate categories hidden, A–Z) if a single list stays too heavy. Serialize background work so sync, EPG import and search indexing never run together.

**Test scenarios:** browse first page from a 45k-row catalog completes within the U19 target on the JVM; no grouping runs on the main path; background jobs never overlap.

**Verification:** Fire TV stays responsive during first sync and while scrolling Movies and TV Shows, against the U19 targets.

### U21. TiviMate-style guide and density

**Goal:** Rework Live TV into the TiviMate guide layout with smaller, 4K-correct typography.

**Requirements:** R36, R37

**Dependencies:** U17, U19

**Approach:** Top area: programme title, time, description on the left and a live preview of the current channel on the right (it is the stream already playing, so no extra provider connection). Below: dense guide rows (logo, number, name, programmes). Groups in a side panel that slides in and can be hidden. New type scale and spacing tokens tuned on the device at 1080p and 4K.

**Test scenarios:** layout state model (panel open/closed, focused programme drives the top area); preview reuses the single player.

**Verification:** Side-by-side comparison with the TiviMate reference on the user's TV.

### U22. Zapping experience and last-channel shortcut

**Goal:** Faster-feeling channel changes and a jump back to the previous channel.

**Requirements:** R38, R39

**Dependencies:** U6, U17

**Approach:** On zap, show the channel info overlay at once and keep the last frame until the new one renders; replace the centre spinner with a small buffering indicator. Store the previous channel; a remote key (e.g. Back-double-press or the "last" button on the overlay, matching TiviMate) and a phone button switch to it.

**Test scenarios:** previous-channel stack updates on zap; shortcut toggles between the two most recent channels; overlay shows before first frame.

**Verification:** On Fire TV, zapping shows channel info immediately and the shortcut returns to the previous channel.

### U23. Audio and subtitle selection for all on-demand playback

**Goal:** Make language audio and subtitle choice available on every movie and episode.

**Requirements:** R40

**Dependencies:** U10

**Approach:** Verify the existing track selector on TV and phone VOD players with real multi-audio streams; add it wherever missing; remember the chosen audio language and subtitle preference per user setting.

**Test scenarios:** track list mapping for multi-audio and multi-subtitle streams; preferred language auto-selected when present.

**Verification:** A multi-language movie lets the user switch audio and subtitles on Fire TV and phone.

### U24. Xtream login as a playlist source

**Goal:** Let users with Xtream login details (no Drive file, no M3U file) add their playlist, and choose whether on-demand is loaded.

**Requirements:** R41, R42 (extends R23, R24)

**Dependencies:** U15 (multiple playlists, M3U URL source), Xtream client (`XtreamClient`), U9 onboarding.

**Decisions:**
- **Third source type, Drive stays default.** The source selector becomes Drive file ID (default) / M3U URL / Xtream login, on TV and phone, for first run and "Add playlist".
- **Fill from a link or type manually.** An optional "Paste a link" field reads any Xtream-shaped URL (`get.php?username=&password=`, `player_api.php?username=&password=`, or a stream URL `/live/<user>/<pass>/<id>.ts`) with the existing `XtreamUrl` parser and fills Server (scheme, host, port), Username and Password. The fields stay editable; a link that is not Xtream-shaped shows a hint and fills nothing. Server accepts `host`, `host:port` or a full `http(s)://host:port` address (defaults `http`, port 80/443).
- **Channels come from the Xtream API, not `get.php`.** Many providers block or throttle `get.php` (this repo's own pipeline converts from `player_api.php` for that reason). A new `XtreamApiSource` (`PlaylistSource`) reads `get_live_categories` + `get_live_streams` and renders an M3U stream (group = category name in provider order, `tvg-id`, `tvg-name`, `tvg-logo`, catch-up attributes, stream URL `/live/<user>/<pass>/<stream_id>.ts`) into the existing parser, so `PlaylistSyncer`, generations, versions, favourites and search are reused unchanged. Its `SourceVersion` is a content hash, so unchanged lists skip the rewrite.
- **Check the login before syncing.** `accountInfo` runs first: auth 0 or `status != Active` → `AccountExpired`; 401/403 → a new "username or password not accepted" error; unreachable → `Network`.
- **On-demand choice (single switch, confirmed by the user 2026-12-11).** The existing toggle (R24) is shown and always available for Xtream login (the account is known, so no "unavailable" or auto-off state). Off loads live channels only; Catalog and Guide are skipped, as today.
- **Storage and secrets.** `SourceReference.Xtream(account)` / `PlaylistSourceType.XTREAM`, stored encrypted in `SecureStore` like the M3U URL; the account is also stored as the playlist's Xtream account. Phone password field masked with Show/Hide; TV shows it as typed for D-pad read-back; `toString` redacts; nothing logged.
- **No curation.** The Drive pipeline's group filtering and UK overrides do not apply; the user gets the provider's full group list and hides groups in the app.

**Files (expected):** `core/model/.../Playlist.kt` (source type), `core/network/.../source/XtreamApiSource.kt` (new) and `PlaylistSourceFactory.kt`, `core/parsing/.../XtreamUrl` (accept `player_api.php`), `core/sync/.../PlaylistSyncer.kt` (account from the reference), `app/.../feature/onboarding/` (`SourceInput.Xtream`, `XtreamLoginRules`, view model state, text), `app/.../ui/tv/onboarding/OnboardingScreen.kt`, `app/.../ui/mobile/onboarding/MobileOnboardingScreen.kt`, strings, Room/`SecureStore` mapping for the new type.

**Test scenarios:**
- Link parsing: `get.php`, `player_api.php` and `/live/u/p/1.ts` links fill server/user/password; `https` and explicit ports kept; a non-Xtream link fills nothing and shows the hint; manual edits after filling win.
- Field validation: blank server/user/password block Add; bad server text (spaces, no host) rejected.
- `XtreamApiSource`: categories + streams render the expected M3U (group order, attributes, URLs); unknown category → "Uncategorised"; same content → `Unchanged`; auth 0 → `AccountExpired`; HTTP 401/403 → login refused; network failure → `Network`.
- Onboarding: Xtream login with toggle off → Catalog/Guide `Skipped`; on → all stages run; Drive remains the initial source type.
- Secrets: `SourceInput.Xtream`, `SourceReference.Xtream` and UI state `toString` never show user, password or host.

**Verification:** On a Fire Stick, add a playlist by pasting a provider link and by typing the details; live channels play; with the toggle on, Movies, TV Shows, the guide and catch-up load; with it off, only live channels appear.

### U25. Account expiry shown when on-demand is off

**Goal:** A user who loads a Drive (or M3U URL / Xtream login) playlist with on-demand off still sees when the provider account expires.

**Requirements:** R43

**Dependencies:** U15 (playlist sync, Settings playlist summary), U24 for the Xtream login source.

**Current behaviour (checked in code):** the playlist sync stores the Xtream account derived from the channel URLs whether or not Xtream processing is on (`PlaylistSyncer.storeAccount`). Account details (`player_api.php` without an action: status, `exp_date`, max/active connections) are fetched only by `CatalogSyncer`, which is skipped when Xtream is off, and `PlaylistRepository.build` drops them when `xtreamEnabled` is false. So Settings shows no account lines for these playlists.

**Decisions:**
- **Account check without the catalog.** When Xtream is off but an account is stored, run only the account-info call (one small request) in the pipeline's catalog step (after each playlist refresh, including the periodic one) and after onboarding. Store the result in the existing account table; no Movies/TV Shows, guide or catch-up data is fetched.
- **Show regardless of the toggle.** `PlaylistRepository` keeps account details whenever they exist; `SettingsText.account` shows status, "Expires <date>" (or "No expiry") and connections. The "empty when Xtream is off" rule goes.
- **No account, no lines.** A playlist whose URLs are not Xtream-shaped has no account, so nothing is shown (as today).
- **Failures are quiet.** A failed check keeps the last known details with their date; auth 0 or an expired status shows "Account expired", as for Xtream-on playlists.
- **Not in scope:** expiry reminders or banners before the date (possible follow-up).

**Files (expected):** `core/sync/.../catalog/CatalogSyncer.kt` (extract the account-info step) or a small `AccountInfoRefresher`, the sync scheduling that runs after a playlist sync, `app/.../feature/playlists/PlaylistRepository.kt`, `app/.../feature/settings/SettingsText.kt`.

**Test scenarios:**
- Xtream off, account stored: after a playlist sync the account info is fetched once and the catalog is not; Settings lists status, expiry and connections.
- Xtream off, no account (non-Xtream playlist): no request, no account lines.
- Xtream off: the pipeline catalog step makes the account request and skips the catalog; onboarding with the switch off makes one account request.
- Check fails: last known details stay; auth 0 → "Account expired".
- Xtream on: unchanged (details still come from the catalog sync).

**Verification:** On a Fire Stick with a Drive playlist and on-demand off, Settings → the playlist shows the account's expiry date.

### U26. Pause and resume live TV (brainstorm 2026-12-20; implemented 2026-12-21, awaiting device verification)

**Goal:** The user presses Play/Pause while watching live, comes back minutes later, and playback continues from where it stopped, on any channel.

**Requirements:** R44, R45, R46, R47

**Dependencies:** U6 (player core, watchdog, failover), U8 (catch-up, for the fallback), U22 (live overlay and keys). Needs spike S1 before any build.

**Status:** options and a recommendation only. Decisions marked *(open)* need the owner's answer before U26 is broken into build steps.

**What the code and spike docs say today (checked 2026-12-20):**
- **Live is a progressive MPEG-TS stream with no length.** `.ts` live is a `302` to a tokenised host, then `200 video/mp2t`, `Connection: close`, no Content-Length, remuxed by ffmpeg (`provider-spike.md` §8). Media3 treats it as unseekable, so there is no built-in pause window or rewind.
- **The player only reads about 15 s ahead.** `LoadControlProfile.LIVE` stops loading at `maxBufferMs` 15 s (about 9 s on low-RAM devices) with a 48 MB cap and no back buffer (`LiveLoadControl.kt`). A paused live stream therefore stops being read after a few seconds and the provider's connection sits unread.
- **Pausing exists at the controller but is not wired for live.** `ExoPlaybackController.pause()/resume()` set `playWhenReady`, and `PlaybackStateMachine.onPausedChanged` disarms the stall watchdog while paused. `LivePlayerScreen` (TV) handles channel, digit, Menu/Info and OK/Left/Right keys only; it has no Play/Pause, Rewind or Fast-forward handling. The phone live screen was not checked.
- **A drop during a pause is silent.** If the provider closes the unread connection, ExoPlayer reaches end of stream on resume, the state machine treats that as `STREAM_ENDED` on a live source and reconnects at the live edge. The user loses their place without a message. Whether and when the provider closes an idle `.ts` connection is untested.
- **Memory rules out buffering in the heap.** 4K playback has hit `OutOfMemoryError` at the ~192 MiB heap limit (HANDOFF 2026-11-12). Minutes of video at about 1 MB/s (HD) to about 3 MB/s (4K, estimate to be measured) do not fit.
- **Provider catch-up helps only some channels.** 287 of 15,433 playlist entries carry `catchup-days="3"`. Timeshift is range-seekable but starts on a whole minute in the server timezone, and the archive can hold less than it advertises (2026-12-06: ITV London and BBC Two went back only to the previous evening). An experimental strategy that rebuilds the timeshift URL near a minute and seeks the residual already exists for restarting an airing programme (HANDOFF), with buffering and dropped frames still reported.
- **HLS is available but short.** `allowed_output_formats` includes `m3u8`: 6 segments of 8–12 s, so a window of about 60 s, and the default live offset puts playback about 36 s behind live (spike §8).

**Options considered:**

| # | Option | How it works | Pros | Cons |
|---|---|---|---|---|
| A | **In-app time-shift buffer** | A pump thread inside a live-only `DataSource` keeps reading the provider stream into a bounded temporary file while the player is paused or behind live. The player reads from the file at its own position. | Works for every channel; no dependence on the provider's archive; keeps the one connection open so the provider never sees an idle client. | Biggest build: custom `DataSource`, buffer file, time-to-byte index. Disk writes. Rewind needs a re-prepare at a byte offset (about zap-time cost), not a seamless seek. |
| B | **Provider archive on resume** | Pause: remember the wall-clock time and release the live connection. Resume: open timeshift from that time (reuse U8 URL strategies and the residual seek). | No buffer, no disk, frees the connection while paused. Small build on U8 code. | Only archive channels (about 2% of entries, plus other versions with archive). Minute-granular start plus residual seek is not proven reliable; archive may be missing or lag the live edge; "go live" is a second connection hop. |
| C | **HLS live window** | Use `.m3u8` live (opt-in already) and let Media3 pause/seek inside the provider's window. | Almost no new code. | Max about 60 s pause minus the 36 s offset; changes live latency for everyone who turns it on; falls off the window and re-prepares at live if paused longer. |
| D | **Raise the ExoPlayer buffer while paused** | Temporarily lift `maxBufferMs` and the byte cap. | One-line idea. | Rejected: heap limit and OOM history; still only seconds of pause. |
| E | **A with B as fallback** | A is the default. If A's buffer is full or its connection cannot be recovered and the channel has archive, resume through B from the pause time; otherwise tell the user and go live. | Best coverage; graceful failure. | Most states to test. |

**Recommendation:** build **A**, in two steps, and keep **B** as the planned fallback (option E) once A is proven.
1. **A-lite (R44, R45, R47):** pause, resume, "behind live" badge, "Go live", no rewind. Buffering starts when the user pauses, not before, so normal live viewing writes nothing to flash and there is no pre-roll to manage. This is the smallest slice that answers "pause and continue live TV".
2. **A-rewind (R46):** skip back/forward between the pause point and live, using the time-to-byte index and a re-prepare at that offset. The earliest point is the pause itself (the user's expectation, confirmed 2026-12-20). Rewinding before the pause would need always-on recording, which is rejected for flash wear and storage.
Option C is worth a half-day spike only if A proves too heavy: it is cheap but its 60 s ceiling will disappoint. Option B alone is rejected as the main path because most channels have no archive.

**Design sketch for A (to be confirmed by the spike):**
- **Where it lives:** `core/player/.../timeshift/`. `TimeshiftDataSource` wraps the existing OkHttp factory for live sources only (VOD and catch-up are untouched). `TimeshiftBuffer` is a circular file in `cacheDir` with a byte cap. `TimeshiftIndex` records (elapsed time, byte offset) about once a second so "behind live" and rewind can be computed.
- **Pause:** `playWhenReady = false` plus `startRecording()`. The pump keeps draining the provider connection into the file. The stall watchdog stays disarmed (already true) and the screen may sleep (already true for paused playback).
- **Resume:** `playWhenReady = true`; the player continues from its cursor in the file, which is behind the write head by the pause length. Behind-live time is the index distance from cursor to head.
- **Buffer full:** when the write head would overwrite the player's cursor, the cursor moves to the oldest kept data and the user sees "Paused too long, skipped ahead to the oldest saved moment" (no corrupt or half-overwritten bytes are ever served). Fallback to B belongs here in option E.
- **Go live:** discard the buffer and re-prepare the live URL through the existing watchdog/re-prepare path, releasing before opening so only one connection exists.
- **Upstream drops:** the pump reconnects with the existing `LiveErrorPolicy` backoff and marks the gap; a connection-limit response stops with the existing `ConnectionLimit` state and never fails over.
- **Lifecycle:** buffer and file are dropped on channel change, leaving the player, and `MainActivity` stop (the player already pauses and frees the stream there). Never kept across app launches (R47).
- **Connection count:** unchanged. A paused session holds the one provider connection, exactly like watching live. With `max_connections = 1`, a TV left paused blocks other devices on the account. Document this; consider auto-go-live after a long pause *(open)*.
- **Storage:** default cap about 512 MB *(open)*: roughly 8 min of HD or 3 min of 4K at the estimated bitrates. Refuse to start when free space is below the cap plus a margin (`StatFs`). Settings → Playback: Pause live TV (Off / Small / Medium).
- **UI (TV):** handle `KEYCODE_MEDIA_PLAY_PAUSE`, `PLAY` and `PAUSE` in `LivePlayerScreen`; add Pause and Go live buttons plus the badge to the channel overlay. Whether the Fire TV remote sends these keys for this app needs a device check. Rewind/Fast-forward map to R46 in step 2.
- **UI (phone):** overlay button and the existing centre double-tap (`PlayerGestures.onDoubleTap` already has an `isLive` flag; its live behaviour needs checking).

**Spike S1 (do first, about a day, no UI):**
1. Open a live `.ts` with a raw OkHttp read, stop reading for 30 s, 2 min, 5 min and 10 min, then read again. Record whether and when the provider closes the connection, and whether bytes continue where they left off or jump to live. This decides whether the pump is mandatory.
2. Measure the bytes per second of an HD UK channel and a 4K channel for a few minutes (sizes the cap).
3. On a Fire Stick (`.226`, `.96`, `.90`) measure free internal storage and sustained write speed to `cacheDir` at 3 MB/s while decoding 4K.
4. Prepare the player at an arbitrary byte offset in a saved TS capture and confirm clean start (PAT/PMT then keyframe), for rewind. `Media3IntegrationTest` is the place for a fixture.
5. For B: how soon after broadcast does a minute appear in timeshift (availability lag), measured on one archive channel.

**Test scenarios:**
- Happy path: while the consumer is paused, the pump drains the provider stream into the buffer; on resume the consumer receives the same bytes in order from its cursor, with nothing skipped or repeated.
- Happy path: behind-live time from the index is within ±1 s of the real pause length.
- Edge case: the buffer fills while paused; the cursor moves to the oldest kept data, the "skipped ahead" flag is set, and no overwritten bytes are served.
- Edge case: the provider drops the connection during a pause; the pump reconnects, the gap is marked, and resume plays to the gap and carries on.
- Edge case: a connection-limit response while the pump reconnects shows `ConnectionLimit`, not failover.
- Edge case: channel change, leaving the player and app stop delete the file; low free space disables pause with a visible reason; a second pause after Go live starts a fresh buffer.
- Edge case: pause is not offered for movies, episodes and catch-up (they have their own controls).
- Integration: Go live opens exactly one provider connection (release before open).
- Step 2: skipping back 30 s re-prepares at the indexed byte offset and shows the new behind-live time.
- Step 2: skipping back further than the pause point stops at the pause point; Rewind with no pause active does nothing.

**Verification (device):**
- On Fire TV, pause an HD live channel for 2 min; resume continues at the pause point; the badge reads about −2:00; Go live returns to the live picture.
- Pause a 4K channel for 1 min with the diagnostics overlay on: no `OutOfMemoryError`, Java heap stays flat.
- Turn Wi-Fi off for 10 s during a pause: the pause position survives and playback resumes.
- Pause longer than the cap: the user sees the "skipped ahead" notice rather than a jump to live.

**Files (expected):** `core/player/.../timeshift/{TimeshiftDataSource,TimeshiftBuffer,TimeshiftIndex,TimeshiftController}.kt` with tests, `PlayerFactory.kt` (live source factory), `PlaybackPolicy.kt` (pause limits), `app/.../feature/live/{LivePlaybackCoordinator,PlayerDriver}.kt` and the live view model, `app/.../ui/tv/player/LivePlayerScreen.kt`, the phone live player screen, channel overlay, Settings → Playback strings.

**Open decisions (owner):**
- Is "pause and resume from where I stopped" enough for the first release, with rewind later (A-lite then A-rewind)?
- Default cap and whether a small cap on 1 GB sticks is acceptable (short pauses on 4K).
- Auto-go-live after a long pause (for example 30 min) to free the connection, or leave it paused indefinitely?
- Should the phone and TV both ship in the first step?

### U27. Show when the playlist was last updated, and never use a cached copy (2026-12-20; implemented 2026-12-21)

**Goal:** The user can see how fresh each playlist is, and a refresh is guaranteed to fetch the current Drive file.

**Requirements:** R48, R49

**Dependencies:** U3 (Drive source), U12 (Settings), U15 (per-playlist sync).

**What the code does today (checked 2026-12-20):**
- **Dates already stored, not shown.** `sync_state` keeps `sourceModifiedTime` (the Drive file's `modifiedTime`), `lastSuccessAt` (last successful check, even when nothing changed) and `contentUpdatedAt` (when the app last wrote a new copy). `SettingsText.health` shows only "OK", or "using cached copy from <date>" after a failure, so a healthy playlist shows no date.
- **The app keeps no HTTP cache.** `AppContainer.okHttpClient` has no OkHttp `Cache`, and the Drive requests set no `Cache-Control`. So the app does not serve stale responses itself.
- **An unchanged fingerprint skips the download.** `DriveClient.fetch` first calls `files.get` for `md5Checksum,version,size,modifiedTime`; if the md5 equals the stored one it returns `Unchanged` and downloads nothing. If that metadata response were ever stale, the app would keep the old playlist.
- **A manual refresh cannot force a download.** `PlaylistRepository.refresh` calls `scheduler.refreshNow`, and `PlaylistSyncer` always passes the stored fingerprint (`previous`) to the source.
- **Without a Drive API key there is no metadata step.** The key is an optional build setting; with it blank the app always uses the undocumented `drive.usercontent.google.com` download.
- **A shrunken refresh is rejected silently.** If the new file has less than half the channels, the old copy is kept and only `lastWarning` is stored. `PlaylistRepository` exposes it as `warning`; whether Settings displays it was not checked.
- **Not verified:** whether Google's servers or any proxy return stale Drive metadata or file content for a link-shared file after the pipeline updates it. The code can't show that either way.

**Decisions:**
- **Two dates per playlist in Settings (TV and phone).** "Playlist file updated <date time>" from `sourceModifiedTime` (for an M3U URL: its `Last-Modified`, else "Downloaded <contentUpdatedAt>") and "Last checked <date time>" from `lastSuccessAt`. Show the stored warning too. This also gives a direct test for caching: the "file updated" time must match the pipeline's upload time (`Updating existing file ... (preserved)` in its log). An older time means a cache, or an upload that went to a different file than the one the app reads (see `docs/ANDROID_PLAYER_SETUP.md`, duplicates by name).
- **Ask for fresh data on every Drive request.** Add `Cache-Control: no-cache` and `Pragma: no-cache` to the metadata, `alt=media` and fallback requests. They cost nothing with no local cache and ask any CDN or proxy to revalidate. No cache-busting query parameter: Google APIs may reject unknown parameters (unverified), so it is not worth the risk.
- **A refresh the user starts always downloads.** "Refresh" in Settings passes no stored fingerprint, so the unchanged gate is skipped and the file is downloaded and parsed. Periodic background refreshes keep the gate to save bandwidth.
- **Unchanged is not "cached".** Keep the fingerprint gate for background refresh; the fix above makes the metadata it relies on fresh.

**Files (expected):** `core/network/.../drive/DriveClient.kt` (headers), `core/sync/.../PlaylistSyncer.kt` and the scheduler's refresh request (force flag), `app/.../feature/playlists/PlaylistRepository.kt` (`PlaylistSummary` gets `sourceModifiedTime`), `app/.../feature/settings/SettingsText.kt`, TV and phone settings screens, string resources.

**Test scenarios:**
- Each Drive request (metadata, media, fallback) carries `Cache-Control: no-cache`.
- A forced refresh downloads and re-parses even when the md5 equals the stored one; a background refresh with the same md5 still returns `Unchanged`.
- Settings text: shows both dates for a Drive playlist; for an M3U URL without validators shows "Downloaded <date>"; shows the warning when one is stored.
- Edge case: never synced shows no dates; a failed refresh still shows the last known dates and the failure.

**Verification (device):** Upload a changed `8k_<user>.m3u` from the pipeline, press Refresh on the TV: "Playlist file updated" matches the upload time within a minute and the channel count changes. Press Refresh again with no change: "Last checked" moves, "file updated" does not.

### U28. Guide always shows the channel list first (2026-12-20; implemented 2026-12-21)

**Goal:** Opening the TV guide never leaves an empty or spinner-only screen when the channels are known; programmes appear when they have loaded.

**Requirements:** R50

**Dependencies:** U7 (EPG import), U21 (guide), `EpgGridViewModel`.

**What the code does today (checked 2026-12-20):**
- **Rows appear only after the first programme query.** `EpgGridViewModel.open()` resolves the group's channels (`playable`), then `load()` fetches the first block of programmes (`resolveVersions` plus `gridForChannels`) and only then calls `publish`, which creates the rows. Until then `state.rows` is empty and `EpgGridScreen` shows `TvLoadingState` (the screen shows the grid only when `rows` is not empty).
- **A failed load hides the channels.** Any exception in `open()` or `load()` sets `loadFailed`, and the screen swaps the whole guide for an error panel, although `playable` is already known.
- **Rows already support a loading state.** `EpgRow.loaded = false` renders a "loading" placeholder row, and rows beyond the first block are filled lazily by `onVisibleRows`. Only the first block gates the screen.
- **Refresh after import exists.** `observeChanges` follows `lastImportAt` (after the first value) and calls `refresh()`, which reloads the window. So programmes do appear after an import, but only if the first load already produced rows.
- **Probable cause, not reproduced.** The guide import can hold the database (HANDOFF: an earlier writer stall and timeout), so the first query can wait a long time or fail, which looks like an empty guide. I could not confirm which of the three looks (spinner, error panel, truly blank) the user sees.

**Decisions:**
- **Publish rows first.** In `open()`, as soon as `playable` is known, call `publish` with every row `loaded = false` (placeholder programme cells), then run the first fetch and publish again. The channel column is usable, focusable and playable immediately.
- **Keep the rows on failure.** If a fetch fails and rows exist, keep them and show a one-line, non-blocking "Guide data couldn't load, Retry" message instead of the error panel. The error panel stays only when the channels themselves failed to load.
- **Say why programmes are missing.** Placeholder text is "Loading guide" while a fetch or import is running, and "No guide data" once loaded and empty. If the EPG state exposes an import-in-progress flag, use it; otherwise treat "no import has finished yet" (`lastImportAt` null) as loading.
- **Fill in place.** When the import finishes, `refresh()` reloads the window without moving focus or resetting the time position.
- **Same on phone.** Check the phone guide for the same gating and apply the same change.

**Files (expected):** `app/.../feature/epg/EpgGridViewModel.kt`, `app/.../ui/tv/epg/EpgGridScreen.kt` (the `rows.isNotEmpty()` and `loadFailed` conditions), the phone guide screen and its view model, string resources, `EpgGridViewModel` tests.

**Test scenarios:**
- With the first fetch suspended, the state already holds all rows as placeholders and the screen shows them, not the loading panel.
- A fetch that throws keeps the rows and sets a retry message; a failure while loading channels still shows the error panel.
- When the import finishes (`lastImportAt` changes), programme cells replace placeholders and focus stays on the same channel.
- Playing a channel from the list works while programmes are still loading.

**Verification (device):** Start a guide import and open the guide at once: the channel list is visible immediately, programme cells fill in when the import ends, and nothing blocks playing a channel.

---

## Session addendum — 8TV Player refinements (2026-11-11)

This addendum records work requested after the original units. **Implemented** means code exists, not that every device acceptance test is complete. For exact wiring, limitations and the current worktree see `docs/HANDOFF.md` and `docs/agent-build-brief.md`.

### Implemented and user-reported working

- **Playlist loading and cache:** TV/phone onboarding shows loading feedback; Room retains the last playlist, catalog and guide, with scheduled refresh rather than an unconditional download on every app launch. Playlist schedule choices are 2, 4, 6 or 12 hours; existing out-of-list values remain until changed. EPG refresh has a separate schedule.
- **Picture and subtitles:** six persisted formats — Normal, Full, 4:3, 16:9, 2.35:1, Zoom — use shared TV/phone video surfaces. The VOD TV track panel selects a format and the phone button cycles formats. The user reported picture formats working, and TV subtitles displaying with language/track labels. The saved format also affects shared live surfaces, but live playback has no format-selection control of its own.
- **Live start and guide layout:** TV launch resumes the last live channel full-screen, reported working. The compact TV guide uses a 52 dp icon rail, 128 dp category tree and 36 dp rows, with channel logo and stacked number/name. Layout was reported to look right and debug tints are disabled; Sony overscan and D-pad edge cases remain to be checked.
- **Curated guide:** adding a playlist defaults the per-playlist override to `https://github.com/ferteque/Curated-M3U-Repository/raw/refs/heads/main/epg6.xml.gz`, with a switch to use the provider instead. The override takes priority and provider data can fill unmatched channels. Existing playlists are not migrated automatically: Settings → Guide can apply the curated URL to playlists without an existing override, leaving custom overrides intact. User reported the curated guide and apply-to-all working.

### Implemented, awaiting further user/device verification

- **Skip intro, recap and credits:** VOD obtains available markers from TheIntroDB using TMDB ID and, for episodes, season/episode, with a 4-second timeout and in-memory cache; playback is not blocked. With no markers, position-based intro/credits guesses are used; when markers have no credits, a guessed credits prompt may still appear. Recap requires real data. The user reported intro seems to work; test actual recap and credits markers and verify guessed boundaries. Provider TMDB IDs can be wrong and are not validated against title/year. TVDB was researched but no suitable skip-marker API was identified; IntroDB and AniSkip are research candidates, not integrations.
- **Guide controls:** Guide cards on TV/phone have Refresh guide. The Fire Stick Test action was changed to retain focus while a test runs instead of triggering the URL keyboard; repeated presses are ignored while running. Verify both on a Fire Stick.
- **Playlist ordering:** phone Settings playlist cards have Move up / Move down; TV Live TV Menu exposes playlist order when applicable. Phone ordering was previously reported not working; successful retest after the new controls is outstanding.
- **Faster first tune:** the selected live stream opens before the whole playlist is indexed; the index warms in the background. Until it is ready, that first tune has no alternative versions/failover. Measure selection-to-picture on the same device/stream against TiviMate; the reported quality difference remains undiagnosed.
- **Recent channels and playback overlays:** the last five distinct channels, including current, are held in memory for the session; player banners show selectable recent logos except the current one. History clears when visibility or playlist/catalog generations change. TV Menu also has a recent-channel dialog. Optional clock is small (24 sp) translucent white text without a background; optional live video info shows decoded resolution/frame rate when available. Both options default off. Verify focus, cross-playlist tuning and readability on TV and phone.
- **Appearance and navigation:** Settings → App → Colour theme persists Midnight Blue (default), Cinema Ember or Graphite on TV and phone. Rounded Modern outline navigation icons are shared between the TV rail and mobile navigation. Category counts are hidden in live group rows and home cards but remain in accessibility descriptions. Check Graphite contrast, focus visibility, icon rendering and long category names on real devices.
- **Branding and signed release:** app label is **8TV Player**; selected launcher icon is Midnight Wordmark (concept 2), with matching TV banner. See the 2026-11-14 addendum for the current release and device installs. The signing key and non-portable Windows DPAPI password file are outside the repo; back up the keystore and a separately recoverable password as described in `docs/distribution.md`. Regular debug and release share an application ID but have different signatures: replacing debug requires uninstalling it, which removes its app data.

### Remaining decisions and acceptance

1. Perform the release smoke test and device matrix: first-run onboarding, retained cached data/refresh, live and VOD playback, guide, navigation, picture, subtitles, skip prompts and phone layout. Confirm update signing and Drive API key SHA-1 restrictions if the Drive API key is used.
2. Measure U19/U14 performance, first-tune delay and quality on target hardware; define targets and evaluate Baseline Profiles. The index warm-up change is not proof of an instant start.
3. Consider, rather than assume as committed scope: skip-prompt setting, visible TheIntroDB attribution, persistent marker cache, alternate marker provider after terms/rate-limit review, and live picture-format controls.
4. Preserve data safety and scope: no secrets in logs or source control; retain existing playlists/custom EPG overrides and avoid staging unrelated local data. Session work was committed on 2026-11-14.

---

## Session addendum — playback stability and unified release (2026-11-14)

- **4K stability and memory:** the affected episode played smoothly on 0.1.3 after the `ProfileLoadControl` fix enforced the shared allocator's actual byte threshold. Before the fix the user observed approximately 160 MiB player buffer against a 192 MiB heap; afterwards approximately 49 MiB player buffer and 94 MiB used heap were reported. Serialized playlist-index builds and eviction of distant guide blocks also reduce memory pressure; Back and guide navigation were reported working after the earlier update. Longer playback, seeking, rebuffer recovery and guide stress tests remain.
- **TV series and film details:** the user chose the seasons-first prototype: season tabs and episodes appear before the separate Versions & filters dialog. Film details use the same dialog and show the selected version near Play/Resume. Existing saved choices and per-episode fallback remain; episode labels reflect the actual source. Focused UI, view-model and D-pad tests passed; remote navigation and Back behaviour still need device checks.
- **Detail text contrast:** 0.1.7 renders TV film and series title, metadata and description in white over a darker backdrop. A contrast test verifies at least 4.5:1 against white artwork at each scrim stop; the actual appearance on a TV remains to be confirmed.
- **Older devices and unified release:** after the user reported stable usage of the separate Fire OS 6 debug app, the regular release was expanded to minSdk 25 with Java core-library desugaring, an API 25 signing-certificate path and a pre-26 launcher icon. Optimized 0.1.7 / code 8 is one release for API 25+ and is signed with the existing release key. Its APK signature, alignment and focused tests passed. The separate `-PfireOs6Test=true` debug package keeps its own data and cannot transfer it automatically.
- **Installed, not yet accepted:** 0.1.7 was installed on three Fire Sticks (API 25, 28 and 30). On the API 28 and 30 devices it updated 0.1.5 in place; on API 25, the differently signed old regular app was removed with user approval, deleting its data, then 0.1.7 was installed. Its separate debug test app remained at the time and was later removed from `.226` with approval. On 2026-11-14 the user reported the released app working on Fire OS 6 and 7; full acceptance (Fire OS 8, phones, readability, every playback path) remains open.
- **Open validation:** perform the optimized-release smoke test on older and newer sticks, including readability with bright/dark posters, D-pad focus, version selection, multi-season navigation, playback, guide and retained data; test Android 7.1 phone compatibility separately. Resolve release lint's seven reported errors (one playlist-order `RememberInComposition`, six Media3 subtitle `UnsafeOptInUsageError` findings); 0.1.7 lint was not rerun. No current full-suite pass is claimed.

---

## Session addendum — guide and playback refinements (2026-11-16)

- **TV Live TV guide:** selected balanced layout A; categories are hidden initially to give the guide more space. Back from full-screen returns to the guide with the existing stream in the preview; Back again opens the animated category tree, pushing the guide right. Selecting a category, Back or Right closes the tree. Menu retains recent-channel and playlist-order access.
- **Picture format:** Settings → Playback offers independently persisted Live TV/catch-up and on-demand settings on TV and phone. Normal, Full, 4:3, 16:9, 2.35:1 and Zoom remain available. Existing installs inherit the earlier shared setting for both until changed. On-demand player controls continue to change the on-demand setting.
- **TV on-demand controls:** Up/Menu opens Picture, Audio and Subtitles categories; each opens its own choices, with Back returning to the categories. The playback information bar and options panel hide after 30 seconds without input, including while paused; key input resets the timer. Resume, next-episode and error prompts remain available.
- **EPG return, as implemented at the time:** reopening the TV or mobile guide, switching back to a previously browsed group, or selecting Now returned the timeline to the current time and selected the current programme on the retained channel. The later return and group-switch behavior below supersedes this.
- **Release and install:** signed optimized release 0.1.8 / code 9, minSdk 25, targetSdk 36, assembled with release vital lint; v2 signature matches 0.1.7 and alignment was verified. The APK was installed in place on four Fire Sticks and each installed version was checked. Installation is not feature acceptance.
- **Verification remaining:** focused settings, guide, TV/mobile navigation, VOD menu and timing tests passed. Test the updated remote focus, category animation, shared preview continuity, current-time guide, picture settings and VOD timeout on devices, including older hardware and phones. Full release lint was not rerun; the earlier lint findings and the broader acceptance/performance work remain open. No full-suite pass is claimed.

---

## Session addendum — guide refresh, playback and navigation (2026-11-23)

- **Guide refresh and recovery:** daily work is scheduled per playlist but requires an idle device and unmetered network; it is not guaranteed at a fixed time. Import cancellation and diagnostics were improved, the archive-overlap query was optimized, and open guides reload after a successful import. On `.90`, an earlier worker timeout and database writer wait were observed; the optimized query was not proved to be the blocked operation. A later import and visible programme listings were confirmed; `.226` logged a successful manual import but was not visually checked.
- **Playback:** privacy-safe `PlaybackDiag` events help investigate buffering, progress and retries. The watchdog now starts a fresh six-second progress window after rebuffering and retry keeps the selected seek position. Seeking an ongoing restarted programme experimentally rebuilds the timeshift URL near the selected minute and seeks the residual; completed catch-up retains native seeking. The user confirmed one restart seek worked; provider differences, buffering and dropped frames remain to be tested.
- **Guide navigation and exit:** the category panel focuses the selected category. Selecting an airing programme plays live immediately if restart is unavailable, including after checking eligible alternative versions; otherwise it offers live or from the beginning. On return from live the guide goes to now; after guide-selected catch-up it preserves the selected time. A group change alone does not reset a browsed timeline. Long Back opens the exit confirmation, including from TV dialog windows. These changes were included in the later signed build installed on `.96`, `.90` and `.226` on 2026-11-22.
- **Newer guide and settings changes:** the TV guide loads the restored/playing channel's programme block first and resolves remaining alternative metadata in the background; archive-day choices can expand as it arrives. The full channel identity list is still loaded initially and no real-device speed improvement has been measured. Normal Left scrolls backwards, including into the past; two quick separate presses jump to now, while holding Left repeats normal movement. This supersedes the earlier hold-only past-navigation design. TV Settings shows a non-clickable App Version under App, from `BuildConfig.VERSION_NAME`.
- **Deployment and verification:** the 2026-11-22 installs were in-place and each installed APK was hash-verified against that release; this is not visual or functional acceptance. Progressive loading, double-Left and the settings label were added afterwards. A signed release containing them was built and installed in place on `.226`, `.90` and `.96` on 2026-11-23, and each installed APK hash matched; device behavior remains unverified. All these builds still use version 0.1.8 / code 9, so the version label alone cannot identify the installed changes. Focused import, playback, guide, navigation and settings tests passed in separate runs; no current full-suite or full release-lint pass is claimed.
- **Device investigations (2026-11-23):** `.226` showed ADB as offline while reachable on the network because its ADB service closed the handshake; toggling ADB debugging restored it, so a stuck service is suspected but not proven. On `.96`, many channels (including ITV 1) lacked listings and the last recorded import was 01:34 that day despite a morning refresh request; the relevant logs had been overwritten, so that failure is unexplained. A monitored refresh at 21:50 completed at 21:52 (9,474/10,429 matched, 166,739 programmes published), and the user confirmed ITV 1 and most affected channels then showed listings. The 955 unmatched entries remain uninvestigated.
- **Outstanding:** investigate why the morning refresh on `.96` recorded no import (capture logs during a failure; consider persistent redacted import diagnostics or a visible last-attempt/error line); test the newer build on older and newer Fire TV devices; measure guide-open and scroll performance, check selected-channel/category focus, left navigation, long Back in players/dialogs, live and catch-up return, the version label, and seeking/rebuffer recovery across providers. `.226` showed a generic release launcher tile; cause unconfirmed, user chose to leave it. A screensaver appeared during catch-up but later seemed okay to the user; no fix or confirmed cause. Broader phone and device acceptance remains open.

---

## Session addendum — guide refresh interval and 0.1.9 (2026-11-25)

- **Guide refresh interval:** Settings → App → "Refresh TV guide every" on TV and phone offers 6, 12, 24 and 48 h; the default is 24 h (`SyncPreferences.guideRefreshHours`, range 1–168). Changing it re-schedules each playlist's periodic guide work with `ExistingPeriodicWorkPolicy.UPDATE`; every new schedule (onboarding, override change, catalog chain, pipeline guide step, startup) uses the chosen interval.
- **In-app freshness check:** because the periodic work needs an idle device and an unmetered network, `GuideFreshness` runs while the app is in the foreground — on open, every 15 minutes and when the interval changes. It queues a network-only import for any playlist whose guide was never imported or is older than the interval, skips playlists whose import is already queued or running (one-time `epg-sync-<id>` work, the periodic work while running, or a pipeline GUIDE step), and waits an hour after a failed attempt. The check itself is a few database and WorkManager reads; the cost is the import it triggers, at most once per interval per playlist. Deferring imports during playback was considered and not adopted for now.
- **Tests:** `GuideFreshnessTest` (stale/never-imported selection, interval from Settings, active import skipped, retry wait, `isImportActive` semantics, KEEP vs UPDATE), plus updated `PreferencesTest` and `SettingsViewModelTest`.
- **Release and install:** signed release 0.1.9 / code 10 with the 8TV release key (v2 signature, same certificate as earlier releases), installed in place on `.96`, `.90` and `.226` on 2026-11-25; each reports 0.1.9. Device acceptance is not yet recorded, and full release lint was not run. As of 2026-11-30, no subsequent report confirms on-device behavior of the configurable refresh interval or foreground freshness check; the 2026-11-23 guide recovery was on the prior 0.1.8 build.
- **Still open from the 2026-11-25 EPG investigation (not fixed):** the pipeline skips the GUIDE step when the catalog step fails; the override source wins even with zero programmes; channels declared after the first `<programme>` are not matched; name fallback ignores `tvg-name` and region prefixes. Guide load time is dominated by building the alternatives index before the first query; the planned fix order is placeholders plus SQL first, then WAL and shorter import transactions, precomputed alternatives, a snapshot cache and query tuning.

---

## Session addendum — EPG feedback and household watch sync (2026-11-30)

- **EPG feedback:** the user reports the guide fixes are working on 0.1.9 and that a 12-hour guide refresh interval works better than the 24-hour default.
- **Household watch sync:** brainstormed and scoped in `docs/brainstorms/2026-11-30-household-watch-sync-requirements.md` (R1–R15). It shares watched status, resume position, favourite films/shows and version picks between TVs on the same playlist, and keeps channels per TV. Drive cannot be written without sign-in, so an owner-hosted Apps Script relay with a per-household key provides writes. Implemented the same day: first with an owner-hosted Apps Script relay and per-household playlist keys (commit a7ba8ae), then replaced by **in-app Google sign-in** after user feedback that the setup was too technical:
  - **Sign-in:** Settings → App → Watch sync → Set up watch sync. Google's TV and limited-input device flow shows a code on the TV, approved on a phone (`GoogleDeviceAuth` in `:core:network`, `GoogleSession` in `:core:sync`; refresh token in SecureStore). Scopes: `drive.file` (non-sensitive) plus `openid email` to show the account. `drive.appdata` was used first but Google's TV sign-in rejects it with `invalid_scope` (fixed 2026-12-02).
  - **Storage:** one file per playlist in an app-created "8TV Player" Drive folder (`DriveAppDataClient`), named `watch-<sha256 of the playlist source, 32 hex>.json`. `HouseholdSyncer` reads it, merges the full local state (newest change per item wins, removals kept 180 days, cap 20,000), writes when changed, and applies the result. It syncs on open, every 5 min while on screen and once on leaving; Settings → Playlists shows per-playlist status.
  - **Owner setup:** a Google Cloud OAuth client (TVs and Limited Input devices) with the consent screen In production; client id/secret come from `local.properties` (`google.oauthClientId` / `google.oauthClientSecret`). See `docs/watch-sync-setup.md`. Without them the build shows watch sync as unavailable.
  - **Removed:** the relay script, the setup helper and the pipeline/playlist-header changes.
  - **Kept:** Room v7 (`sync_tombstone`, `household_sync_state`) and the `UserDataStore` removal records and merge.
  - **Tests:** `GoogleDeviceAuthTest`, `DriveAppDataClientTest`, `GoogleSessionTest`, `HouseholdSyncerTest`, `HouseholdSyncStoreTest` and the 6→7 migration test.
- **Guide refresh default:** changed from 24 h to 12 h after user feedback. Startup now re-schedules periodic guide work with `UPDATE`, so existing installs move to the new interval.
- **Dependency security update:** a library audit found vulnerable Python transitive versions on the host (certifi, urllib3, oauthlib). They were upgraded, and `requirements.txt` now sets minimum versions. Android release dependencies had no applicable advisories (guava via Media3 is not reachable: no Java deserialisation).

## Session addendum — watch sync sign-in fix and repo move (2026-12-03)

- **Release 0.2.0 / code 11:** the in-app sign-in build, installed on `.96`, `.90` and `.226` on 2026-12-02. Every TV showed "Couldn't sign in".
- **Cause and fix:** Google's device-code endpoint answers `invalid_scope` for `drive.appdata`, although its documentation lists the scope for TV sign-in. Watch sync now uses `drive.file`: the app creates a visible "8TV Player" folder and can only see files it created there. The consent screen, the privacy page and the docs were updated, and `DriveAppDataClientTest` covers folder creation.
- **Release 0.2.1 / code 12:** the fix, committed as `2ec32fb`. Installed on `.226` and `.96`; `.90` is still on 0.2.0.
- **Google Cloud:** project `8TV Player`, consent screen External and **In production** (sign-ins don't expire after 7 days). The home page and privacy policy are served by GitHub Pages from the repo's `gh-pages` branch: `https://shamz84.github.io/8TVPlayer/`.
- **Repo move:** the app now lives in `shamz84/8TVPlayer` with its full history, committed as Shamir Parmar. playlistCleaner keeps the pipeline, the operator guide `docs/ANDROID_PLAYER_SETUP.md` (now linking here) and the Python dependency floors. Its `android/` folder and local branches were removed.
- **Remaining:** install 0.2.1 on `.90`; sign in on two TVs with the same Google account and confirm that watched status, progress, favourites, picks and removals cross over (R1–R15 acceptance).

## Session addendum — watched marking, Continue watching reset and guide paging (2026-12-04)

- **Release 0.2.2 / code 13:** committed as `eedc547`, installed on `.226`, `.96`, `.90` (AFTKA) and `.169` (AFTMM); each reports versionCode 13 / 0.2.2.
- **Watched:** 90%, reaching the credits marker, or marked by hand (TV: Menu on an episode). Unwatching or Reset progress clears the saved position. Stored in the existing `watched` column; syncs.
- **Continue watching:** Menu on a card removes a title started by mistake by clearing its unfinished progress; watched episodes are kept. "Up next" cards have no Menu action.
- **Guide:** paging the time window no longer jumps the focused row to the top and back (verified on `.226`); a row loading under focus keeps it.
- **Remaining:** mobile equivalents of the Menu actions; device checks of the Menu actions and credits marking; watch sync acceptance (R1–R15) still outstanding.

## Session addendum — catch-up seeking, archive failover and synced Up next (2026-12-06)

- **Release 0.2.3 / code 14:** installed on `.226`, `.96` and `.90`; `.169` still on 0.2.2.
- **Catch-up seeks:** native seeking stays (the provider's timeshift honours `bytes=N-`), but on-demand seeks and mid-file prepares get a 30 s watchdog (`PlaybackPolicy.seekTimeoutMs`) instead of the 6 s stall / 8 s start limits, and `RangeRedirectCache` skips the provider's 302 hop for mid-file ranged reads. URL-rebuild seeking for completed programmes was rejected: a sub-minute residual still needs a native seek, and rounding to the minute breaks short skips.
- **Archive failover:** catch-up queues every same-playlist version whose advertised archive covers the programme, as live does; seeks follow the version that plays. Advertised archive length is not trusted as proof the recording exists.
- **Up next across TVs:** browse may now fetch series info, bounded to the shows in Continue watching that lack a cached copy (at most 5 per load, once per screen). This revises U18/U20's "browse never calls get_series_info" for this one case. Sharing the next episode through watch sync was considered and rejected (format change on every TV, stale when the provider adds episodes).

## Session addendum — guide Back to now and catch-up resume (2026-12-08)

- **Release 0.2.4 / code 15:** installed on `.226`, `.96` and `.90`; `.169` still on 0.2.2. The APK is now named `8player-release.apk` (`base.archivesName`).
- **Guide:** double-Left to return to now is removed (unreliable on the remote). Back returns the guide to the current time when browsing away from it; at now, Back opens the groups panel.
- **Catch-up resume:** reopening a catch-up programme continues from where it was left (saved every 10 s, on pause and on exit; kept 8 days, per TV). Not shared through watch sync: catch-up is only available for a few days, so a per-device position is enough.

## Session addendum — Xtream login source planned (2026-12-11)

- **Requested:** users with Xtream login details can add their playlist (U24, R41–R42). They can paste a provider link to fill the server, username and password, or type them; they still choose whether on-demand is loaded. Google Drive file ID stays the default source.
- **Also requested:** a Drive playlist with on-demand off should still show the account expiry (U25, R43). Today expiry comes only from the catalog sync, which is skipped when on-demand is off.
- **Status:** implemented; released in 0.2.5 (code 16), installed on `.226`, `.96` and `.90`, not yet device-tested. Deviations from the plan: the TV password field shows the text as typed (D-pad read-back, as for the M3U URL field), the phone masks it with Show/Hide; the account check for on-demand-off playlists runs after each playlist refresh and after onboarding, not on opening Settings (the periodic refresh keeps it current).

## Session addendum — pause and resume live TV brainstorm (2026-12-20)

- **Requested:** pause and continue live TV. Added R44–R47 and U26 (brainstorm only; no code changed).
- **Finding:** live is an unseekable progressive `.ts` that the player reads only about 15 s ahead, so a pause leaves the provider connection unread, and a provider drop would silently resume at live. Buffering in the heap is not viable (OOM history). Provider catch-up covers only about 2% of entries.
- **Recommended direction:** an in-app, disk-backed, bounded pause buffer started on pause (U26 option A), then rewind, with provider archive as the later fallback (option E). Spike S1 (idle-connection behaviour, bitrates, Fire Stick storage speed, byte-offset starts) comes first.

---

## Session addendum — U26, U27, U28 implemented (2026-12-21)

- **U27:** every Drive request (metadata, `alt=media`, and the `drive.usercontent.google.com` fallback) now sends `Cache-Control: no-cache` and `Pragma: no-cache`. A manual refresh (`PlaylistRepository.refresh/refreshAll`) forces the playlist step to skip the md5 "unchanged" shortcut, so the file is downloaded and re-imported. Settings shows "Playlist file updated" (Drive `modifiedTime`, else the download time) and "Last checked". Whether Google or an intermediary was serving stale copies is **unverified**; the new dates on a device will show it.
- **U28:** the guide opens with the channel rows as placeholders and fills programmes in as the query returns. A failed programme query keeps the rows, shows a small "retrying" notice on TV, and retries about once a minute. The cause of the empty screen the user saw (spinner, error panel or blank) was not reproduced and the question to the user is unanswered.
- **U26 (all of R44–R47):** `core/player/.../timeshift/` holds `TimeshiftBuffer` (memory window plus a ring file, byte positions, 1 s time index), `TimeshiftSession` (one pump thread owns the provider connection; reconnects only while recording; HTTP status errors are never retried), `TimeshiftController` (arming, behind-live and skip planning, storage checks) and `TimeshiftDataSource` (live `.ts` items only; HLS, VOD and everything else pass straight to OkHttp). Without a pause the buffer holds about 2 MB in memory and the pump is held back by the player, so the provider connection is read at the player's pace as before and nothing is written to disk. Pause starts recording; resume continues from the paused picture; Back 10 s / Forward 30 s re-open the kept stream at a byte cursor; Go live (or a forward skip to within 3 s of live) restarts the channel. Leaving the player for the Live TV preview rejoins live. The kept stream and its file are deleted on channel change, stop, a failed or ended state, or turning the setting off.
- **Setting:** Settings → Playback → "Pause live TV": Off (default), Small 256 MB, Medium 512 MB, Large 1 GB. TV: Play/Pause, Play, Pause, Rewind and Fast-forward keys plus overlay buttons; phone: controls above the channel buttons.
- **Deviations / limits found while building:** (1) the earliest rewind point is where recording began, which is the player's read position at the moment of pause, so up to about the player's read-ahead (several seconds) of the picture before the pause cannot be rewound to. (2) While behind live the stream keeps being written to the ring, so a long session behind live keeps writing flash until Go live or leaving the channel; the ring size caps storage, not writes. (3) If the user stays paused longer than the ring holds, playback jumps forward to the oldest safe data and a notice is shown. (4) The time to position mapping assumes 1x playback and about one second resolution.
- **Device test (Fire TV Stick AFTMM, Fire OS 6, release build, Medium 512 MB, BBC One London on the Xtream source):** pause, resume (stable ~0:45 behind live after a 36 s pause), rewind key (+~13 s incl. re-open), fast-forward key (−~28 s), and fast-forward within 30 s of live (rejoined live, "behind live" label gone) all work; no crash in logcat. Bugs found and fixed on device: `File.toPath()` needs API 26 (now `RandomAccessFile` channel); the pump slept through a pause because `startRecording()` did not signal it; a reader parked mid-packet at the recording start was reported as overrun (jump-forward notice) because the oldest position was aligned up. Each has a unit test.
- **Programme blurb on the player banner (2026-12-21):** the guide description of the airing programme is shown under the progress bar on the live banner (TV: up to 3 lines; phone: 2) and under the channel/time line on the catch-up banner (TV and phone), including "Restart programme" and catch-up opened from the guide. Source is the existing `GuideProgramme.description` (Room, or Xtream short EPG); `CatchupRequest.description` carries it into catch-up. Hidden when empty or when it only repeats the title (`programmeBlurb`). Verified on the Fire TV Stick for live BBC One and Restart programme.
- **Not verified on device:** the overlay buttons themselves (update: Go live and Restart programme buttons were later confirmed to work; earlier misses were the overlay auto-hiding between slow scripted key presses) (focus resets to Pause whenever the overlay re-appears, so scripted key presses missed them; the same code paths were exercised through the media keys), a pause longer than the ring, phone UI, and that the ring file is deleted on exit (internal cache dir is not readable from adb on a release build; unit tests cover it). Spike S1 (provider idle-connection limits, bitrates, storage speed) was not run as a separate spike. The provider catch-up archive fallback (option E) is not built. The `timeshift consumer=…` diagnostic line (every ~5 s while recording) is still in the code.

---

## Session addendum — Pause default, category panel, Favourites and search, release 0.2.6 (2026-12-21)

- **Pause live TV now defaults to Medium (512 MB)** (`PlaybackPrefs.pauseBuffer` default, `AppContainer` fallback). The user found Pause "not working": the setting was Off (the 0.2.5 default), which hides the Pause buttons. Settings → Playback → "Pause live TV" still cycles Off → Small 256 MB → Medium 512 MB → Large 1 GB. A device that already saved a value keeps it (the whole preferences map is stored once any setting changes), so an old install may still need the setting changed by hand.
- **Live TV groups panel (TV and phone):** the groups panel is wider (`TvDensity.GroupsPanelWidth` 128 dp → 200 dp) and group names wrap to two lines instead of being cut off (`GroupRow`, group section header, `MobileLiveScreen`).
- **Movies and TV Shows (TV and phone):** row order is now Trending, Continue watching, **Favourites**, All movies / All shows. Favourites lists the favourited titles of that kind and playlist, A–Z, skipping hidden categories (`VodBrowseViewModel.launchFavourites`, from `FavouritesStore.observe()`).
- **Name search in All movies / All shows:** a "Search movies" / "Search TV shows" button next to the sort chips (TV) or a text field (phone). On TV the button reveals the field and opens the keypad; a field that merely took focus made the Fire keyboard open on its own and wiped the query, so the field is only shown on demand. Matching: the typed words, in order, as substrings of the normalised title (lowercase, accents folded, punctuation ignored); the active sort order is kept; hidden categories are skipped; results page like the normal grid, 250 ms debounce (`VodTitleDao.searchPage/searchCount`, `VodTitleStore.search`, `VodTitleIndex.search`, `VodCatalogRepository.search`). "Clear search" and a "no matches" line appear while searching. "Avengers" also finds "Scavengers" by design.
- **TV side rail** is slimmer (`TvShell` `RAIL_WIDTH` 52 → 46 dp, icons 44 → 40 dp) and the Movies/TV Shows side padding 48 → 28 dp.
- **Version:** 0.2.6, versionCode 17.
- **Verified on the Fire TV (.96, AFTKRT):** Favourites row, searching "dune", the search button and keypad, the wider groups panel, the slimmer rail. Not verified: the TV Shows page, the phone layouts, a group name long enough to wrap to two lines, and the pause default on a fresh install.

---

## Session addendum — Design-mock parity and TV guide focus, 0.2.6 / code 19 (2026-12-27)

- **Design-mock parity (TV and phone).** The 8player mock was implemented in both apps: Live TV (logo rail, rounded guide card, status-chip banner, LIVE preview, groups card, key-hint footer), guide ruler with date, midnight label and divider, red Now pill and dimmed past programmes (`ui/common/GuideRuler.kt`, 4 unit tests), Home (hero follows the focused card), Movies/TV Shows and title page, Search, Settings, and the phone screens. New shared files: `GuideRuler`, `ProgrammeText`, `TimeshiftText`, `RecentSearches`, `SearchExtras`, `SeriesResume`, `VodUserState`, `HomeCards`, `HomeDialogs`, `VodCardMenu`, `PlayerTopBar`, mobile `LiveTvComponents`/`LiveTvLogic`/`MobileVodCards`/`MobileVodMeta`/`MobileSearchResults`. Strings were split into per-area files (`strings_t1_live.xml` … `strings_p4_settings.xml`, `strings_*_style.xml`). Seven tests were changed on purpose where the design changed (phone categories show counts, Live TV opens on Channels, TV episodes are tiles, details banner joins number and name).
- **Not built from the mock:** mini pop-out player (phone has a PiP button only), "All channels" group, attempt counter in playback errors, "Didn't load" versions state, phone inline Add-playlist form and cached-copy card (the phone "Add another" button and banner source are not wired), programme results in Search (the index has no programmes), the mock's on-screen keyboard and prototype-only rows, and the Inter/Space Grotesk fonts (bundling needs font downloads).
- **TV live player top bar (`PlayerTopBar`).** The bottom Options button and the top-right hint are gone. The bar shows the LIVE chip, channel name and "Now: …" with icon buttons (Channels, Other versions, Picture, Audio/Subtitles; icons `ic_player_*`). Up from the bottom controls focuses the bar and Down returns. Consequence: with the overlay showing, Up does not zap channels (CH+/CH-, Page Up/Down do); Down still zaps. The bar hides while a panel is open; buffering sits below the clock. The phone player already had a top options bar.
- **Guide skipped a channel on Down (TV).** Cause: Compose's default 2D focus search ranks candidates by `13·major² + minor²` (minor is the distance between centres), so a cell whose centre is far from a long programme's centre loses to a cell two rows down that sits under it. Fix: each channel row is `focusGroup()` (`EpgGridScreen.GuideRow`) so the adjacent row is chosen first.
- **Selected time across Up/Down.** The guide used to reset the selection time to the start of the landed cell, so a long programme dragged it to the window's left edge. `EpgGridViewModel.moveVertical(delta)` now works from the remembered `focus` (held keys outrun real focus), takes the adjacent row and picks the cell covering the remembered time (clamped to the window, else the nearest by distance); `verticalArrival` stops `onFocus` from overwriting the time for that arrival. `timeOfCell` gives now for the airing programme (when now is inside the window), else the later of the cell start and the window start, so Down never lands on a programme that ended. Up/Down are handled in `pagingKeys` and return false at the first/last row so focus can leave the grid; the channel column stays native. `Grid` scrolls the target row into view, waits a frame and requests focus.
- **Tests.** `EpgGridFocusTest`: long programme then next channel (failed before the fix), time kept through a long programme, Down from the airing programme lands on what is on now. Guide, Live TV and `feature.epg` tests pass. A full `:app:testDebugUnitTest` was not re-run after these changes.
- **Release.** versionCode 17 → 18 → 19, version name still 0.2.6. Build 19 installed on `.226`, `.90`, `.96` and `.169`. On `.226` (Sky Sports and EPL groups) Down/Up moved one channel per press over 40+ rows and kept the airing programme. Not checked: the exact "TV Guide (UK)" case, the phone app on hardware, TV Shows and series pages, onboarding screens.

---

## System-Wide Impact

- **Interaction graph:** the pipeline's Drive overwrite is now a production dependency of the app. Any change to `upload_to_gdrive.py` that creates a new file instead of updating breaks every installed app's file ID.
- **Playlist scope:** every table, worker and setting is per playlist. Connection limits apply per provider account, so two playlists on different providers can stream independently.
- **Error propagation:** account and connection-limit errors from the provider must reach the UI as specific states (U6 → U9). They must never be swallowed by failover.
- **State lifecycle risks:**
  - A playlist swap must be atomic, so the UI never sees half-written data.
  - Credential change invalidates the catalog, the EPG and the catch-up URLs.
  - Overrides, favourites and progress key on merged identities that must stay stable across re-sync.
- **API surface parity:** TV and mobile share ViewModels, so behaviour parity is structural. U13 verifies it.
- **Security:** the Drive file ID and derived credentials are bearer secrets. They get encrypted storage, redacted logging, no full URLs in UI, and no third-party crash reporting in v1.
- **Unchanged invariants:** the pipeline's outputs, group ordering config and Drive upload behaviour are not modified by this plan.

---

## Risks & Dependencies

| Risk | Mitigation |
|------|------------|
| Amazon install-time blocklist flags the app as an IPTV/piracy app | Neutral branding, no bundled or suggested content, own package name; document Android phone and Fire OS ADB sideload as fallback |
| Vega OS replaces Fire OS on new Fire TV sticks, shrinking the device base | Scope Android APK to Fire OS 6/7/8; note in `docs/distribution.md`; revisit Vega (React Native/Vega SDK) as separate future work |
| Timeshift timezone semantics differ by panel | U1 spike verifies against the real provider; user offset setting; strategy interface for URL style |
| VOD/EPG payload sizes exceed low-RAM budgets | Streaming parse into Room, time-window filtering, per-category lazy sync if U1 shows large payloads |
| Heuristic merging mis-merges or mis-splits titles/channels | Conservative keys (`tmdb_id`, year, never merge empty `tvg-id`), table-driven tests on real names, user split/merge overrides |
| Several large playlists multiply sync time and storage on 1–2 GB devices | Playlists sync one at a time; EPG imported only for Xtream-enabled playlists or overrides; storage per playlist shown in Settings |
| `max_connections = 1` makes failover or overlapping requests kick the user | Release-before-open in failover; no preloading; ConnectionLimit state stops failover |
| 4K HEVC/HDR and E-AC3 quirks on MT8696 sticks (black screen, audio freeze) | Real-device matrix in U14; tunneling and frame-rate switching as settings; adopt Media3 1.12 for the Fire TV AC-3 fix |
| `drive.usercontent.google.com` fallback is undocumented | Primary path is the documented Drive API v3; fallback only on API failure |
| Drive API key extracted from the APK | Key restricted to Drive API and the app's package/SHA-1; files are link-shared anyway, so the key grants no extra access |
| Provider closes an idle live `.ts` connection, or the pause buffer cannot keep up (U26) | Spike S1 measures it first; the pump keeps reading during a pause; a visible "skipped ahead" notice instead of a silent jump to live; archive fallback (option E) |
| Pause buffer writes wear flash or fill a small Fire Stick (U26) | Buffer starts only on pause, bounded by a user-chosen cap, checked against free space, deleted on channel change and app stop |
| A pipeline change stops overwriting in place and breaks file IDs | Called out in System-Wide Impact and in `shamz84/playlistCleaner: docs/ANDROID_PLAYER_SETUP.md` |

---

## Phased Delivery

- **Phase 1 (U1–U5, U15):** data foundations. Exit: a real file ID and a second M3U URL playlist each produce their channels, other versions and VOD catalog in Room on a device.
- **Phase 2 (U6–U8):** playback, guide, catch-up. Exit: live, 4K and catch-up play correctly on Fire TV 4K Max from a debug screen.
- **Phase 3 (U9–U14):** full TV UX, VOD, library features, settings, mobile, hardening. Exit: the signed APK passes the device matrix.
- **Phase 4 (U16–U18):** post-test refinements: keep-awake, merged Live TV start screen, Trending / Continue watching / sortable VOD lists.
- **Phase 5 (U19–U23):** measure on the Fire TV, then a cheap VOD data path, TiviMate-style guide and density, faster zapping with a last-channel shortcut, and audio/subtitle selection for all on-demand playback.
- **Phase 6 (U26, proposed):** pause and resume live TV. Spike S1 first, then pause/resume with a behind-live badge, then rewind between the pause point and live.
- **Small improvements (U27, U28, proposed):** playlist freshness dates with a forced, uncached refresh; guide shows the channel list before programme data. Both are small and independent of Phase 6.

---

## Documentation / Operational Notes

- `shamz84/playlistCleaner: docs/ANDROID_PLAYER_SETUP.md`: set link-sharing once per personalized file, keep `overwrite_existing` enabled, and treat file IDs as secrets.
- Add the new doc to `shamz84/playlistCleaner: docs/README.md` index (done; on playlistCleaner `main`).
- App repo `docs/provider-spike.md` records provider behaviour that later debugging depends on.
- App repo `docs/distribution.md` covers sideload steps, supported devices and the Vega limitation.
