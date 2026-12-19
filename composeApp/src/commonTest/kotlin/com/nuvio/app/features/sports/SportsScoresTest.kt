package com.nuvio.app.features.sports

import com.nuvio.app.features.home.MetaPreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SportsScoresTest {
    private val league = EspnLeague("football", "soccer/eng.1", "Premier League")

    private val scoreboard = """
        {"events":[
          {"id":"1","date":"2026-12-20T15:00Z","competitions":[{"status":{"type":{"state":"in","shortDetail":"62'"}},
            "competitors":[
              {"homeAway":"home","score":"2","team":{"displayName":"Arsenal","shortDisplayName":"Arsenal","abbreviation":"ARS","logo":"https://a.espncdn.com/ars.png"}},
              {"homeAway":"away","score":"1","team":{"displayName":"Manchester United","shortDisplayName":"Man United","abbreviation":"MUN"}}
            ]}]},
          {"id":"2","date":"2026-12-21T17:30Z","competitions":[{"status":{"type":{"state":"pre","shortDetail":"12/21 - 12:30 PM EST"}},
            "competitors":[
              {"homeAway":"home","score":"0","team":{"displayName":"Liverpool","shortDisplayName":"Liverpool","abbreviation":"LIV"}},
              {"homeAway":"away","score":"0","team":{"displayName":"Chelsea","shortDisplayName":"Chelsea","abbreviation":"CHE"}}
            ]}]},
          {"id":"3","competitions":[]}
        ]}
    """.trimIndent()

    @Test
    fun `parses live and upcoming games and skips broken ones`() {
        val events = parseEspnScoreboard(scoreboard, league)
        assertEquals(2, events.size)
        val live = events[0]
        assertEquals(SportsScoreState.Live, live.state)
        assertEquals("Arsenal", live.home.name)
        assertEquals("2", live.home.score)
        assertEquals("62'", live.detail)
        val upcoming = events[1]
        assertEquals(SportsScoreState.Upcoming, upcoming.state)
        assertNull(upcoming.home.score)
    }

    @Test
    fun `matches a game to the stream title that names both teams`() {
        val game = parseEspnScoreboard(scoreboard, league)[0]
        assertTrue(game.matchesTitle("🔴 LIVE: Arsenal vs Manchester United"))
        assertTrue(game.matchesTitle("Premier League: Man United @ Arsenal FC"))
        assertFalse(game.matchesTitle("Arsenal vs Chelsea"))
        val streams = listOf(
            MetaPreview(id = "nuvio_sport_a", type = "tv", name = "Arsenal vs Chelsea"),
            MetaPreview(id = "nuvio_sport_b", type = "tv", name = "Arsenal v Manchester United"),
        )
        assertEquals("nuvio_sport_b", game.findStream(streams)?.id)
    }

    @Test
    fun `parses ESPN times without seconds`() {
        assertEquals(1_797_778_800_000L, parseEspnTimeMs("2026-12-20T15:00Z"))
    }
}
