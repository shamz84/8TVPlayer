---
date: 2026-11-30
topic: household-watch-sync
---

# Household watch sync (8TV Player)

## Summary

TVs in one household share a single film and TV-show list (watched status, resume position, favourites and version picks), stored in that household's own Google Drive. Each TV signs in once from Settings (code on the TV, approve on a phone, like YouTube). There is no PC-side setup, no script and no keys to manage, so it works the same for anyone who uses the app.

## Problem Frame

Watched status, resume positions and favourites live only on the TV where they happened. In a home with several Fire Sticks, a film half-watched in one room shows as unwatched in another, and series progress has to be found again by hand. The playlist owner already generates personalised playlists for other households, so the fix should work for them too, without asking anyone to sign in on a TV remote.

Google Drive cannot be written without a signed-in Google account, even for a file shared as "anyone with the link can edit". API keys only read public files. Signing in on the TV supplies that write access directly, using Google's TV and limited-input device sign-in.

## Requirements

**What is shared**

- R1. Watched status of films and episodes is shared across the household's TVs.
- R2. Resume position is shared, so playback can continue on another TV from where it stopped.
- R3. Favourite films and TV shows are shared.
- R4. The chosen version of a merged title (quality or language) is shared.
- R5. Favourite channels, last channel and recent channels stay on each TV and are not shared.

**Household and access**

- R6. A household is the set of TVs signed in to the same Google account. Within it, TVs on the same playlist share one list.
- R7. Setup happens entirely in the app: Settings → Set up watch sync shows a code to approve on a phone. Nothing is configured on a PC.
- R8. The app only accesses files it created in the account (no other Drive files), and the list is readable only by that account.
- R9. A TV can sign out, and revoking the app in the Google account signs out every TV on its next sync.

**Sync behaviour**

- R10. A TV picks up other TVs' changes when the app opens, when it returns to the foreground, and periodically while open. Near-real-time is not required.
- R11. A TV that is offline or cannot reach Google Drive keeps working locally and sends its changes when it reconnects. Playback and browsing never wait on sync.
- R12. When two TVs change the same item, the most recent change wins. Removing a favourite or clearing watched status also propagates and is not undone by an older copy.
- R13. Sync status is visible in Settings (last successful sync, or the latest error), and the user can trigger a sync manually.

**Privacy and future**

- R14. The shared list contains only title identifiers, positions, flags and timestamps. It never contains playlist URLs, provider credentials or Drive file IDs.
- R15. The list format is account-neutral, so another storage backend could be added later without changing what is shared.

## Key Decisions

- **In-app Google sign-in, no relay:** device-code sign-in (TV shows a code, the user approves on a phone) is simplest for non-technical users and needs nothing on a PC. An owner-hosted Apps Script relay with per-household keys was built first and replaced the same day, because its setup (deploying a script, generating keys, pasting hashes) was too technical.
- **App-created files (`drive.file`) in an "8TV Player" folder:** non-sensitive, and the app can't see the user's other files. The hidden app folder (`drive.appdata`) was the first choice, but Google's TV sign-in rejects it with `invalid_scope` despite the documentation listing it (found on device, 2026-12-02).
- **One list per playlist, named by a hash of the playlist source:** titles are identified per playlist, so only TVs on the same playlist can match items. The source itself never leaves the TV.
- **Full local state on every sync:** each sync reads the list, merges, and writes when changed. A write lost to a simultaneous write from another TV heals on the next sync.
- **Rejected options:** a built-in Google service-account key (anyone unpacking the APK gains write access); copying a script into other people's accounts (Google can't deploy and authorise it for them).

## Scope Boundaries

- Sharing between different Google accounts, or between different playlists, is out of scope.
- Live TV watch history, favourite channels and the last channel are out of scope (R5).
- Per-person profiles within a household ("who's watching") are out of scope.
- Letting one signed-in TV pass its sign-in to other TVs (so only one TV needs the phone step) is deferred.

## Dependencies / Assumptions

- The app owner creates a Google Cloud OAuth client of type "TVs and Limited Input devices" and publishes the consent screen to "In production", because Testing ends sign-ins after 7 days. Steps: `docs/watch-sync-setup.md`.
- Until Google's basic verification is done, the approval screen may show an "unverified app" warning.
- Title identifiers for films and series match across TVs that index the same playlist version.

## Outstanding Questions

### Resolved during implementation

- Multi-playlist TVs: each playlist syncs its own list.
- Sync timing: on open, every 5 minutes while on screen, and once on leaving the app.
- Clocks: Fire TV uses network time; most-recent-wins is assumed acceptable.
