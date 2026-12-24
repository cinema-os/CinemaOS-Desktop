package com.nuvio.app.features.routecore

enum class RouteMode { CINEMA, LIVE_TV }
enum class RouteTransport { ORIGIN, EDGE, REGIONAL_RELAY, AUTHORISED_VPN_EGRESS }

data class RouteCandidate(
    val id: String,
    val endpointHost: String,
    val modes: Set<RouteMode>,
    val transport: RouteTransport,
    val enabled: Boolean,
    val authorised: Boolean,
    val healthy: Boolean,
    val latencyMs: Double,
    val throughputKbps: Double,
    val packetLossPct: Double,
    val availabilityPct: Double,
    val checkedAtEpochMs: Long,
)

data class RoutePolicy(
    val allowedHosts: Set<String>,
    val maxHealthAgeMs: Long = 90_000,
)

data class RankedRoute(val candidate: RouteCandidate, val score: Double)

/**
 * Native client-side mirror of the ROUTECORE route contract.
 * It ranks trusted server-issued candidates; it does not create VPN tunnels,
 * proxy media, or permit arbitrary destination URLs.
 */
object RouteCoreSelector {
    fun rank(
        candidates: List<RouteCandidate>,
        mode: RouteMode,
        nowEpochMs: Long,
        policy: RoutePolicy,
    ): List<RankedRoute> = candidates
        .asSequence()
        .filter { eligible(it, mode, nowEpochMs, policy) }
        .map { RankedRoute(it, score(it)) }
        .sortedWith(compareByDescending<RankedRoute> { it.score }.thenBy { it.candidate.latencyMs })
        .toList()

    fun select(
        candidates: List<RouteCandidate>,
        mode: RouteMode,
        nowEpochMs: Long,
        policy: RoutePolicy,
    ): RankedRoute? = rank(candidates, mode, nowEpochMs, policy).firstOrNull()

    fun score(route: RouteCandidate): Double {
        val latency = 35.0 * (1.0 - route.latencyMs.coerceIn(0.0, 2_000.0) / 2_000.0)
        val throughput = 30.0 * (
            kotlin.math.ln(1.0 + route.throughputKbps.coerceAtLeast(0.0)) /
                kotlin.math.ln(1.0 + 20_000.0)
            ).coerceIn(0.0, 1.0)
        val loss = 20.0 * (1.0 - route.packetLossPct.coerceIn(0.0, 20.0) / 20.0)
        val availability = 15.0 * (route.availabilityPct.coerceIn(0.0, 100.0) / 100.0)
        return (latency + throughput + loss + availability).let { (it * 100).toLong() / 100.0 }
    }

    private fun eligible(
        route: RouteCandidate,
        mode: RouteMode,
        nowEpochMs: Long,
        policy: RoutePolicy,
    ): Boolean {
        val host = route.endpointHost.lowercase().trimEnd('.')
        val hostAllowed = policy.allowedHosts.any { allowed ->
            val suffix = allowed.lowercase().trim('.')
            host == suffix || host.endsWith(".$suffix")
        }
        val age = nowEpochMs - route.checkedAtEpochMs
        return route.id.isNotBlank() &&
            host.isNotBlank() &&
            hostAllowed &&
            route.enabled &&
            route.authorised &&
            route.healthy &&
            mode in route.modes &&
            route.latencyMs.isFinite() && route.latencyMs >= 0.0 &&
            route.throughputKbps.isFinite() && route.throughputKbps > 0.0 &&
            route.packetLossPct.isFinite() && route.packetLossPct in 0.0..100.0 &&
            route.availabilityPct.isFinite() && route.availabilityPct in 0.0..100.0 &&
            age in 0..policy.maxHealthAgeMs
    }
}
