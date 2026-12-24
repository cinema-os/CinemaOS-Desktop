package com.nuvio.app.features.routecore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteCoreSelectorTest {
    private val now = 1_800_000_000_000L
    private val policy = RoutePolicy(setOf("edge.example.net"))

    private fun route(id: String, latency: Double = 80.0) = RouteCandidate(
        id = id,
        endpointHost = "$id.edge.example.net",
        modes = setOf(RouteMode.CINEMA, RouteMode.LIVE_TV),
        transport = RouteTransport.EDGE,
        enabled = true,
        authorised = true,
        healthy = true,
        latencyMs = latency,
        throughputKbps = 12_000.0,
        packetLossPct = 0.2,
        availabilityPct = 99.9,
        checkedAtEpochMs = now,
    )

    @Test
    fun selectsBestRouteDeterministically() {
        val selected = RouteCoreSelector.select(
            listOf(route("slow", 600.0), route("fast", 30.0)),
            RouteMode.LIVE_TV,
            now,
            policy,
        )
        assertEquals("fast", selected?.candidate?.id)
    }

    @Test
    fun rejectsStaleOrUnauthorisedRoutes() {
        val stale = route("stale").copy(checkedAtEpochMs = now - 90_001)
        val unauthorised = route("blocked").copy(authorised = false)
        assertTrue(
            RouteCoreSelector.rank(
                listOf(stale, unauthorised),
                RouteMode.CINEMA,
                now,
                policy,
            ).isEmpty(),
        )
    }

    @Test
    fun respectsModeScopeAndHostAllowlist() {
        val cinema = route("cinema").copy(modes = setOf(RouteMode.CINEMA))
        val foreign = route("foreign").copy(endpointHost = "foreign.example.org")
        assertEquals(
            "cinema",
            RouteCoreSelector.select(listOf(cinema), RouteMode.CINEMA, now, policy)?.candidate?.id,
        )
        assertNull(RouteCoreSelector.select(listOf(cinema, foreign), RouteMode.LIVE_TV, now, policy))
    }
}
