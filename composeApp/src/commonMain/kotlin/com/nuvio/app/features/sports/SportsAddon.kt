package com.nuvio.app.features.sports

import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.ManagedAddon

/**
 * The built-in Live Sports addon (Stremio protocol). It is always installed, cannot be removed or
 * disabled, is hidden from addon settings, is never synced to the account addon list, and its
 * catalogs only appear on the Sports tab (never Home, Search or Discover).
 */
object SportsAddon {
    private const val PUBLIC_MANIFEST_URL = "https://nuviosports.xyz/manifest.json"

    /** Supplied at build time: configured add-on URLs carry personal codes and stay out of the repo. */
    val MANIFEST_URL: String = SportsAddonConfig.ADDON_URL.ifBlank { PUBLIC_MANIFEST_URL }

    /** The second built-in add-on (IPTV channels and events); null when the build has no URL for it. */
    val BRIDGE_MANIFEST_URL: String? = SportsAddonConfig.BRIDGE_ADDON_URL.takeIf { it.isNotBlank() }
    const val BRIDGE_ID_PREFIX = "cnc:"
    const val ADDON_ID = "community.nuvio.live-sports"
    const val ID_PREFIX = "nuvio_sport_"

    /** Shown wherever the app would show the addon's own name (stream source label, addon chip). */
    const val DISPLAY_NAME = "CinemaOS Live"

    const val CATALOG_LIVE = "nuvio_sports_live"
    const val CATALOG_UPCOMING = "nuvio_sports_upcoming"
    const val CATALOG_NETWORKS = "nuvio_sports_networks"
    const val CATALOG_REPLAYS = "nuvio_sports_replays"
    const val SPORT_CATALOG_PREFIX = "nuvio_sports_"
    const val REPLAY_CATALOG_PREFIX = "nuvio_sports_replays_"
}

fun ManagedAddon.isSportsAddon(): Boolean =
    isSportsManifestUrl(manifestUrl) || manifest?.isSportsAddonManifest() == true

/** The add-on whose catalogs make up the Live TV rows; the bridge only adds to them. */
fun ManagedAddon.isPrimarySportsAddon(): Boolean =
    isSportsAddon() && !manifestUrl.equals(SportsAddon.BRIDGE_MANIFEST_URL, ignoreCase = true)

fun AddonManifest.isSportsAddonManifest(): Boolean =
    id == SportsAddon.ADDON_ID || isSportsManifestUrl(transportUrl)

private fun isSportsManifestUrl(url: String): Boolean =
    url.equals(SportsAddon.MANIFEST_URL, ignoreCase = true) ||
        url.equals(SportsAddon.BRIDGE_MANIFEST_URL, ignoreCase = true)

/** True for ids served by the built-in Live TV add-ons (matches, channels, replays). */
fun isSportsVideoId(videoId: String): Boolean {
    val id = videoId.trim()
    return id.startsWith(SportsAddon.ID_PREFIX, ignoreCase = true) ||
        (SportsAddon.BRIDGE_MANIFEST_URL != null && id.startsWith(SportsAddon.BRIDGE_ID_PREFIX, ignoreCase = true))
}

/** Bridge ids are base64 of "<Provider>Highlights::..." for recorded matches. */
private val BRIDGE_REPLAY_ID_PREFIXES = listOf("TGl2WG93SGlnaGxpZ2h0", "UGxheUZ5SGlnaGxpZ2h0", "U3BvcnR6WEhpZ2hsaWdo")
    .map { SportsAddon.BRIDGE_ID_PREFIX + it }

/** True for a recorded match, which plays as a normal video rather than a live stream. */
fun isSportsReplayId(id: String): Boolean =
    id.contains("replay", ignoreCase = true) || BRIDGE_REPLAY_ID_PREFIXES.any { id.startsWith(it) }

/** Removes the addon's own branding (name and logo) so it never shows on details, streams or the player. */
internal fun AddonManifest.withSportsBrandingRemoved(): AddonManifest {
    if (!isSportsAddonManifest()) return this
    val neutral = copy(name = SportsAddon.DISPLAY_NAME, description = "", logoUrl = null)
    if (!transportUrl.equals(SportsAddon.BRIDGE_MANIFEST_URL, ignoreCase = true)) return neutral
    // The bridge also offers itself for every movie and series; the app uses it for Live TV only.
    val prefixes = listOf(SportsAddon.BRIDGE_ID_PREFIX)
    return neutral.copy(
        resources = neutral.resources
            .filter { it.name != "subtitles" }
            .map { it.copy(types = listOf("tv"), idPrefixes = prefixes) },
        types = listOf("tv"),
        idPrefixes = prefixes,
    )
}
