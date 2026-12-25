# ROUTECORE Cinema Adapter — Integration Contract

This document records the Cinema-side preservation boundary for iPMAN ROUTECORE. The canonical hybrid architecture, API model, security controls, deployment topology and release gates are maintained in the iPMAN repository at docs/routecore/ARCHITECTURE.md.

## Preserve the existing Cinema implementation

ROUTECORE must not replace or rewrite:
- Cinema catalogue, metadata, provider adapters and source discovery.
- Existing source fallback and provider-specific handling.
- ExoPlayer and libmpv playback engines and their lifecycle.
- Audio/subtitle selection, watch history, Continue Watching and playback-position persistence.
- Existing UI, navigation, remote-control behavior and design tokens.
- Upstream licence, copyright and attribution notices.

## Adapter boundary

The Cinema adapter accepts an opaque existing provider/source identifier plus a device capability profile and coarse network hints. It requests a short-lived route plan from ROUTECORE. The response may identify only already-authorised, compatible source candidates. The existing source/player layer remains responsible for opening and decoding the selected media.

The adapter must:
1. Be independently feature-flagged and remotely disableable.
2. Fall back to the existing direct source-selection path if ROUTECORE is unavailable, times out, returns an invalid/expired plan or rejects the request.
3. Never expose provider credentials, VPN configuration, private IPs or internal route secrets to the client.
4. Preserve playback position and selected audio/subtitle state where the new source is timeline-compatible.
5. Avoid switching sources during unsafe decoder or demuxer states; require a player-safe transition.
6. Emit privacy-minimised startup, rebuffer, fatal-error, recovery and route-change events.
7. Enforce bounded retries, one recovery controller per session and deterministic release of player resources.

## Device-aware delivery

Buffer policy must respect available device memory and measured media throughput. Android link-rate hints are not equivalent to end-to-end internet throughput. ExoPlayer/libmpv must retain bounded memory use, adaptive quality where supported, and the existing low-memory safeguards. A route change must not override codec/device compatibility.

## Security and rights

Only sources and delivery routes approved by provider/source policy may be selected. ROUTECORE must not bypass DRM, authentication, subscription, geographic licensing, anti-abuse controls or provider rate limits. Media relays and caching are disabled unless retransmission/caching permission is explicitly documented. Route registration and probing must defend against SSRF and untrusted playlist metadata.

## Cinema-specific validation gates

- Existing catalogue, source fallback and provider selection regression tests pass.
- ExoPlayer and libmpv open, pause, resume, seek and release correctly.
- Audio and subtitle selection survive compatible source changes.
- Playback position is preserved on recoverable failures.
- Low-memory Android TV tests show no unbounded buffer growth or OOM.
- Network fault injection covers constrained bandwidth, latency, jitter, packet loss, DNS failure and temporary disconnection.
- ROUTECORE disabled/unavailable path proves direct Cinema playback still works.
- D-pad, back navigation, aspect ratio and existing visual tokens are unchanged.
- Security, rights and release gates from the canonical iPMAN ROUTECORE architecture pass.

## Implementation rule

Do not introduce the Cinema adapter until the current player/source contracts are covered by tests and the canonical ROUTECORE API contract is versioned. Implement behind a feature flag, test in staging, and canary before production.
