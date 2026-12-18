package com.kaiser.promanager.core.competition

import com.kaiser.promanager.core.model.ClubId
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class StandingsTest {

    private fun result(
        home: Long,
        away: Long,
        homeGoals: Int,
        awayGoals: Int,
        homeYellow: Int = 0,
        awayYellow: Int = 0,
    ): MatchResult = MatchResult(
        homeClubId = ClubId(home),
        awayClubId = ClubId(away),
        homeGoals = homeGoals,
        awayGoals = awayGoals,
        homeYellowCards = homeYellow,
        awayYellowCards = awayYellow,
    )

    private fun order(rows: List<StandingRow>): List<Long> = rows.map { it.clubId.value }

    @Test
    fun `classificacao basica por pontos`() {
        val clubs = listOf(1L, 2L, 3L).map { ClubId(it) }
        val results = listOf(
            result(1, 2, 2, 0),
            result(1, 3, 1, 1),
            result(2, 3, 1, 0),
        )
        val rows = Standings.compute(
            clubs, results,
            LeagueFormat(schedule = SchedulePattern.SingleRoundRobin),
        )
        assertEquals(listOf(1L, 2L, 3L), order(rows))
        assertEquals(4, rows[0].points)
        assertEquals(2, rows[0].played)
        assertEquals(1, rows[0].won)
        assertEquals(1, rows[0].drawn)
        assertEquals(2, rows[0].goalDifference)
        assertEquals(listOf(1, 2, 3), rows.map { it.position })
    }

    @Test
    fun `saldo de gols desempata antes dos gols marcados`() {
        val clubs = listOf(1L, 2L, 3L).map { ClubId(it) }
        val results = listOf(
            result(1, 3, 3, 0), // clube 1: 3 pts, saldo +3, GP 3
            result(2, 3, 4, 2), // clube 2: 3 pts, saldo +2, GP 4
        )
        val rows = Standings.compute(
            clubs, results,
            LeagueFormat(schedule = SchedulePattern.SingleRoundRobin),
        )
        assertEquals(listOf(1L, 2L, 3L), order(rows))
    }

    @Test
    fun `vitorias desempata no formato brasileiro mas nao no padrao`() {
        val clubs = (1L..6L).map { ClubId(it) }
        val results = listOf(
            // Clube 1: 2 vitórias, 2 derrotas feias -> 6 pts, saldo -6.
            result(1, 5, 1, 0),
            result(1, 6, 1, 0),
            result(3, 1, 4, 0),
            result(4, 1, 4, 0),
            // Clube 2: 1 vitória, 3 empates -> 6 pts, saldo +3.
            result(2, 5, 3, 0),
            result(2, 3, 0, 0),
            result(2, 4, 0, 0),
            result(2, 6, 0, 0),
        )
        val brazilian = Standings.compute(
            clubs, results,
            LeagueFormat(
                schedule = SchedulePattern.SingleRoundRobin,
                tiebreakers = LeagueFormat.BRAZILIAN_TIEBREAKERS,
            ),
        )
        assertEquals(1L, brazilian[0].clubId.value)
        assertEquals(2L, brazilian[1].clubId.value)

        val standard = Standings.compute(
            clubs, results,
            LeagueFormat(schedule = SchedulePattern.SingleRoundRobin),
        )
        assertEquals(2L, standard[0].clubId.value)
        assertEquals(1L, standard[1].clubId.value)
    }

    @Test
    fun `confronto direto decide empate total`() {
        // Clubes 1 e 2 empatam em pontos, vitórias, saldo e gols marcados.
        // O clube 2 venceu o confronto direto, então fica na frente mesmo
        // tendo ID maior (não é o desempate determinístico por ID).
        val clubs = listOf(1L, 2L, 3L, 4L).map { ClubId(it) }
        val results = listOf(
            result(2, 1, 2, 1),
            result(3, 2, 1, 0),
            result(2, 4, 0, 0),
            result(1, 3, 1, 0),
            result(1, 4, 0, 0),
        )
        val rows = Standings.compute(
            clubs, results,
            LeagueFormat(schedule = SchedulePattern.SingleRoundRobin),
        )
        assertEquals(listOf(2L, 1L, 3L, 4L), order(rows))
        assertEquals(rows[0].points, rows[1].points)
        assertEquals(rows[0].goalDifference, rows[1].goalDifference)
        assertEquals(rows[0].goalsFor, rows[1].goalsFor)
    }

    @Test
    fun `fair play decide quando tudo empata`() {
        val clubs = listOf(1L, 2L, 3L).map { ClubId(it) }
        val results = listOf(
            result(1, 2, 0, 0, homeYellow = 2), // clube 1 leva 2 amarelos
            result(1, 3, 1, 0),
            result(2, 3, 1, 0),
        )
        val rows = Standings.compute(
            clubs, results,
            LeagueFormat(schedule = SchedulePattern.SingleRoundRobin),
        )
        assertEquals(listOf(2L, 1L, 3L), order(rows))
        assertEquals(2, rows[1].fairPlayPoints)
    }

    @Test
    fun `empate absoluto cai no id crescente deterministico`() {
        val clubs = listOf(3L, 1L, 2L).map { ClubId(it) }
        val rows = Standings.compute(
            clubs, emptyList(),
            LeagueFormat(schedule = SchedulePattern.SingleRoundRobin),
        )
        assertEquals(listOf(1L, 2L, 3L), order(rows))
    }

    @Test
    fun `resultado com clube fora da competicao e rejeitado`() {
        try {
            Standings.compute(
                listOf(ClubId(1L), ClubId(2L)),
                listOf(result(1, 99, 1, 0)),
                LeagueFormat(schedule = SchedulePattern.SingleRoundRobin),
            )
            fail("clube desconhecido deveria lançar")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }
}
