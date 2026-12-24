# ROUTECORE Native Adapter

The Android/Kotlin client shares the ROUTECORE policy contract with iPMan while retaining the existing native ExoPlayer/libmpv playback engines.

- Package: com.nuvio.app.features.routecore
- Route candidates must be issued by the trusted control plane; the native selector is not a VPN client or media proxy.
- Route selection is mode-scoped (Cinema / Live TV), health-freshness bounded and fail-closed.
- The adapter returns ranked route metadata only. Player integration must preserve source identity, playback position, audio/subtitle selection and existing recovery behaviour.
- Android network capability estimates remain hints only. Real segment throughput and player telemetry determine adaptive quality.
- No production endpoint, relay credential, VPN configuration or third-party media proxy is included at this stage.

Integration gate: wire route decisions into the existing source-resolution/session layer only after the signed route-decision API and server-side registry exist. Do not switch sources on a route score change alone; require a validated source mapping and apply cooldown/hysteresis.
