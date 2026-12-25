# iPMAN Live TV → CinemaOS Native Integration

## Integration target

The native Kotlin Multiplatform CinemaOS application is the host runtime for the unified iPMAN Cinema + Live TV product. The original `remRADAR/iPMan` repository remains the source reference and recovery point for the Live TV behavior until the native port is complete.

This branch is not a WebView wrapper. Live TV is being ported into common Kotlin and Compose so the same native app, design system, focus model and player can host both modes.

## Source mapping

| iPMan source | Native destination | Status |
| --- | --- | --- |
| `src/types/iptv.ts` | `features/livetv/LiveTvChannel.kt` | Domain models ported |
| `src/lib/m3u-parser.ts` | `features/livetv/M3uPlaylistParser.kt` | Initial M3U/M3U8 parser ported |
| `src/context/iptv-context.tsx` | `features/livetv/LiveTvRepository.kt` | Profile-scoped channels, playlists, favorites and history implemented |
| `src/components/main-dashboard.tsx` | `features/livetv/LiveTvScreen.kt` | Native Compose catalogue, search, filters, favorites, recent channels and URL/paste playlist import implemented; responsive canvas capped at 1,440 dp |
| `src/components/video-player.tsx` | `LiveTvRoute` → `PlayerLaunch` → existing CinemaOS `PlayerRoute` | Native player handoff wired for live stream metadata and URL |
| `src/lib/db.ts` | Profile-scoped `CinemaPrefs` persistence | Channel lists, playlist metadata, favorites and watch history persisted locally |\n| `src/components/playlist-modal.tsx` | Native Live TV import panel | URL and paste import implemented; local file picker and curated preset source catalogue remain to be ported |
| `scripts/sync-channels.mjs` and `public/channels-snapshot.json` | `LiveTvRepository.syncChannelSnapshot()` | Native app reads the published snapshot and caches it per profile; the source-side sync/writeback pipeline remains upstream-owned |

## Non-negotiable integration rules

- Cinema and Live TV remain separate product modes with isolated source configuration, favorites, history and playback state.
- Both modes use the existing CinemaOS Compose design system and native player pipeline.
- Live TV playback must not use a WebView, iframe, or browser player.
- Android TV focus and D-pad behavior must be first-class; mobile, desktop and tablet layouts must remain responsive.
- Preserve iPMan channel IDs, playlist metadata, M3U parsing semantics, search/filter behavior and playlist persistence during the port.
- Preserve both upstream licenses and all notices. The iPMan source is MIT; the CinemaOS host is GPL-3.0. Review combined distribution obligations before release.
- The original iPMan and seeNEMA repositories remain intact while this migration is reviewed.

## Validation

Validation workflows now cover common Live TV domain tests, an Android full-debug build, an Android TV emulator install/Leanback launcher check, and a 12-channel iPMan source smoke probe. The source probe has reached 9/12 sampled streams through manifest, variant playlist and first media segment; Red Bull TV, ABC News Live and 2GB (1080p) returned HTTP 404 at the variant playlist during the latest run. This is a source-health check, not proof of decoder playback. Responsive viewport breakpoints and Live TV-to-player launch metadata have common tests.

## Remaining work before this is a unified product

1. Complete channel-health checks and parity for any additional source-refresh rules beyond the published snapshot; country/language/quality filters and snapshot refresh are implemented.
2. Add local-file M3U/M3U8 import and safe playlist URL validation/limits.
3. Verify the persistent Cinema / Live TV mode selector in the shared native navigation on touch and D-pad devices.
4. Verify live HLS playback on Android TV and Android mobile, including headers, redirects, codec compatibility, buffering and player back behavior.
5. Add regression tests for independent mode state, playback handoff, focus navigation and profile-scoped persistence.
6. Build and verify Android TV, Android mobile and desktop artifacts before any release switch.

The native screen, profile-aware repository, route, CinemaOS player handoff and persistent Cinema / Live TV mode switch are implemented in this branch; the remaining list is still required before calling the unified product complete.


## CinemaOS visual integration

CinemaOS is the single visual source of truth for the unified app. The Live TV destination now consumes the existing `MaterialTheme.nuvio` tokens for its palette, surfaces, shapes, spacing, typography, borders and status colours. Its page hierarchy uses the same restrained dark surfaces, high-contrast type and compact pill controls as CinemaOS; channel cards use the native CinemaOS surface and focusable Material controls. The top-level Cinema / Live TV selector is also styled from those shared tokens. Live TV keeps its own domain features and data, but does not introduce a parallel visual theme.
