# iPMan Native Integration Plan

## Target outcome

Consolidate the existing seeNEMA Cinema application and the existing iPMan Live TV product into one native Kotlin/Compose application branded iPMan. Cinema and Live TV remain separate product modes with separate source catalogues, source-selection logic, playback state, persistence and operational pipelines.

The current working branch is `feat/native-live-tv-integration`, based on seeNEMA's `cinemaos` branch. This document records the migration contract and audit scope; it does not claim that integration or validation is complete.

## Non-negotiable preservation rules

- Preserve all Cinema source integrations, provider/plugin/add-on code, stream resolution, ranking, source selection, fallback, credentials/configuration models, player integrations and related tests.
- Preserve all Live TV catalogue and M3U/M3U8 ingestion sources, playlist parsing, sync jobs, health-check logic, metadata normalization, channel IDs, favourites, history, custom playlists, categories, country/language/quality filters and playback behaviour.
- Port Live TV functionality to native Kotlin/Compose. Do not embed the Next.js application, WebView, iframe or browser shell.
- Keep Cinema and Live TV data models and playback/source state isolated. A mode switch must not silently replace or mutate the other mode's configuration.
- Retain original copyright notices, licences, third-party notices, source attribution and provenance. Do not claim rights to third-party channel streams or media assets merely because a URL is present.
- Do not delete either repository during integration. Keep seeNEMA available as the original source and recovery point; any later archive action must follow verified migration and backup.
- Do not replace production deployment configuration or release links until the unified build and both modes have passed verification.

## seeNEMA design system — canonical source

Live TV must use the actual seeNEMA design system rather than a visual approximation. Preserve and reuse these source files and their dependent resources:

- `composeApp/src/commonMain/kotlin/com/nuvio/app/core/ui/Tokens.kt` — spacing, radii, borders, elevation, opacity, motion, icon sizes, type scale, line heights, letter spacing, breakpoints, z-order, semantic color tokens, shapes, component tokens and aggregate theme tokens.
- `composeApp/src/commonMain/kotlin/com/nuvio/app/core/ui/Theme.kt` — Material color scheme, JetBrains Sans typography, theme locals and theme composition.
- `composeApp/src/commonMain/kotlin/com/nuvio/app/core/ui/ThemeColors.kt` — palette definitions and readable-content/contrast handling.
- `composeApp/src/commonMain/kotlin/com/nuvio/app/core/ui/AppTheme.kt` — theme identity and labels.
- `composeApp/src/commonMain/kotlin/com/nuvio/app/core/ui/CustomThemePalette.kt` and `CustomThemeColors.kt` — custom palette conversion.
- `composeApp/src/commonMain/composeResources/font/` — JetBrains Sans font assets.
- Existing native navigation, cards, rows, sheets, dialogs, player controls and responsive layout components in the seeNEMA common source set.

Do not change these token values as part of the Live TV port unless a separately reviewed design-system change is necessary. New Live TV components should consume the same `MaterialTheme.nuvio`, `MaterialTheme.themePalette`, typography and existing component primitives.

## Cinema migration inventory

The Cinema domain is rooted in seeNEMA's Compose Multiplatform project. Its migration scope includes, at minimum:

- `features/streams`: stream models/parsing, repository, provider filtering, ranking/auto-play, stream cache and launch/context state, source fallback and native Cinema sources.
- `features/plugins` and `features/addons`: plugin/add-on models, runtime, repositories, synchronisation, platform-specific implementations and code/configuration storage.
- `features/player`: player UI/runtime, stream selection, playback networking, track/subtitle handling and platform playback implementations.
- Provider-backed services and integrations under `features/providers`, `features/debrid`, `features/servers`, `features/usenet`, `features/tracking`, plus credential and account sync models.
- Navigation destinations, settings, resources, platform source sets, Gradle configuration, vendored/submodule dependencies, release workflows and all relevant tests.

The common-source declaration `NativeCinemaSources` documents built-in native sources and explicitly notes platform-specific implementation differences. These must be preserved and audited rather than assumed to work identically on every target.

## Live TV migration inventory

The iPMan repository's native-port scope includes:

- Domain types: `src/types/iptv.ts`.
- Catalogue seed and playlist definitions: `src/data/default-channels.ts`.
- M3U/M3U8 parsing and normalization: `src/lib/m3u-parser.ts`.
- Channel aggregation, snapshot generation and logo normalization: `scripts/sync-channels.mjs`, `scripts/logo-fixes.mjs`.
- Stream availability testing: `scripts/test-channels.mjs`.
- Current catalogue snapshot: `public/channels-snapshot.json` (catalogue totals and health counts are time-stamped observations, not guarantees that every stream is currently playable).
- Client state and persistence: `src/context/iptv-context.tsx`, `src/lib/db.ts`.
- Server channel access, search/navigation, UI flows and player behaviour under `src/lib` and `src/components`.
- Scheduled sync workflow: `.github/workflows/sync-channels.yml`; current GitHub Pages deployment workflow: `.github/workflows/deploy.yml`.

The existing React player is a behaviour reference only. Its Live TV functions must be implemented through native playback APIs and platform-specific Compose player adapters.

## Repository and licence handling

- seeNEMA carries a GPL-3.0 licence.
- iPMan carries an MIT licence with the original 2026 Usama Sarwar copyright and permission notice.
- Preserve both original licence texts and all upstream/third-party notices. Audit dependency, asset, channel-data and stream-source rights before redistribution. The final distribution's licence and notices must be reviewed against the complete combined source and applicable obligations.

## Delivery gates

1. Complete file-level source, dependency, configuration, workflow and test inventory for both repositories.
2. Agree the native module boundaries and platform playback strategy based on inspected implementations.
3. Port Live TV models, ingestion/sync pipeline and state/persistence without losing catalogue/source semantics.
4. Implement native Live TV screens using the canonical seeNEMA tokens and components.
5. Verify Cinema regression tests and Live TV parser/state/health tests independently.
6. Verify mode switching, persistence isolation, playback and responsive layouts on supported targets.
7. Build release artifacts and verify deployment health.
8. Only after successful verification, replace the repository release link and consider archiving the source repository. No repository deletion is part of this plan.
