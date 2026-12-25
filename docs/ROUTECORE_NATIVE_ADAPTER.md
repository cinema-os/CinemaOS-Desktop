# ROUTECORE — Native Cinema Integration Map

**Status:** existing-stack consolidation; no additional native route-selection engine.

Repository inspection confirms that seeNEMA already has dedicated source ranking, provider resolution, network transport and playback recovery. A second generic route selector would duplicate responsibilities without controlling any real network route. The isolated ROUTECORE selector and its test have therefore been removed.

## Existing native components to retain

- `features/streams/StreamAutoPlaySelector.kt`: evaluates eligible sources and applies existing auto-play policy.
- `features/streams/AutoPlayRanking.kt`: ranks providers and stream candidates using viewer preference, audio language, codec/device capability and source quality. This is source selection, not network-route scoring.
- `features/streams/NativeCinemaSources.kt`: built-in source provider contract.
- `features/streams/PlaybackAvailability.kt`: determines whether a title has a compatible source.
- `features/streams/StreamsRepository.kt`, addon/server repositories and resolver components: retain existing source discovery and resolution.
- `features/player/PlayerPlaybackNetworking.kt`: shared HTTP transport, DNS policy, request headers, timeouts, retry-on-connection-failure and diagnostics. TLS certificate and hostname validation must remain enabled.
- `features/player/NuvioExoPlayerPerformanceHelper.kt`: device-memory-constrained buffering and network-capability startup hints.
- `features/player/PlayerEngine.android.kt`: ExoPlayer/libmpv playback, source reopen/recovery, track selection and bounded mpv cache.

## ROUTECORE boundary

ROUTECORE coordinates these existing owners; it must not replace them. Provider ranking remains in AutoPlayRanking. Network transport remains in PlayerPlaybackNetworking. Buffer policy remains in NuvioExoPlayerPerformanceHelper. Playback remains in PlayerEngine.

Only introduce cross-region route selection when actual authorised origins, edge nodes or relays are provisioned and health-measured. A VPN is an optional egress route and must never be assumed faster. Never bypass DRM, provider authentication, geo-licensing or access controls. No third-party media proxy without relay rights.

## Integration gates

- Keep source identity, playback position, selected audio/subtitle tracks and user intent during recovery.
- Retry transient faults with bounded backoff; avoid repeated player teardown.
- Validate an alternate source before switching and use hysteresis/cooldowns to avoid oscillation.
- Adaptive bitrate requires provider manifests with alternate renditions.
- Add server-side route probing only with HTTPS allowlists, DNS/IP revalidation, private-address rejection, redirect restrictions, request limits and egress controls.
- Preserve provider credentials in the existing secure server-side configuration; never expose them in client route decisions.

## Current gap

The repositories do not currently expose a production route registry, global regional probe fleet, VPN gateway fleet or authorised media-relay service. The first step is to reuse and harden the existing player/source infrastructure, not to deploy a fictitious global network.
