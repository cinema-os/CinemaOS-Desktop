# iPMAN Live TV → CinemaOS Native Integration

## Integration target

The native Kotlin Multiplatform CinemaOS application is the host runtime for the unified iPMAN Cinema + Live TV product. The original `remRADAR/iPMan` repository remains the source reference and recovery point for the Live TV behavior until the native port is complete.

This branch is not a WebView wrapper. Live TV is being ported into common Kotlin and Compose so the same native app, design system, focus model and player can host both modes.

## Source mapping

| iPMan source | Native destination | Status |
| --- | --- | --- |
| `src/types/iptv.ts` | `features/livetv/LiveTvChannel.kt` | Domain models ported |
| `src/lib/m3u-parser.ts` | `features/livetv/M3uPlaylistParser.kt` | Initial M3U/M3U8 parser ported |
| `src/context/iptv-context.tsx` | Native Live TV repository/state holder | Not yet ported |
| `src/components/main-dashboard.tsx` | Native Live TV Compose screen | Not yet ported |
| `src/components/video-player.tsx` | Existing CinemaOS player integration | Adapter not yet wired |
| `src/lib/db.ts` | Native playlist/channel persistence | Not yet ported |
| `scripts/sync-channels.mjs` and channel snapshot | Native-compatible channel catalogue sync | Pipeline not yet wired |

## Non-negotiable integration rules

- Cinema and Live TV remain separate product modes with isolated source configuration, favorites, history and playback state.
- Both modes use the existing CinemaOS Compose design system and native player pipeline.
- Live TV playback must not use a WebView, iframe, or browser player.
- Android TV focus and D-pad behavior must be first-class; mobile, desktop and tablet layouts must remain responsive.
- Preserve iPMan channel IDs, playlist metadata, M3U parsing semantics, search/filter behavior and playlist persistence during the port.
- Preserve both upstream licenses and all notices. The iPMan source is MIT; the CinemaOS host is GPL-3.0. Review combined distribution obligations before release.
- The original iPMan and seeNEMA repositories remain intact while this migration is reviewed.

## Validation

A dedicated `desktopTest` workflow has been added for the common Live TV domain tests. It must pass before this port is considered validated. The current parser tests cover channel metadata, country/language inference, quality cleanup and unsupported stream rejection.

## Remaining work before this is a unified product

1. Add native playlist import (URL and local M3U/M3U8), validation and persistence.
2. Port channel snapshot sync, channel health, categories, search, filters, favorites and history.
3. Build the Live TV Compose catalogue and detail/player entry points using CinemaOS tokens.
4. Connect channel playback to the existing native player with HLS/HTTP/RTMP support where supported by the platform and player.
5. Add a persistent Cinema / Live TV mode selector to the shared native navigation.
6. Add regression tests for independent mode state, playback handoff, focus navigation and persistence.
7. Build and verify Android TV, Android mobile and desktop artifacts before any release switch.

This file records the migration boundary and verified implementation state; it does not claim the remaining items are complete.
