package com.kaiser.promanager.core.competition

import com.kaiser.promanager.core.model.ClubId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MlsFixtureGeneratorTest {

    private fun divisions(): List<List<ClubId>> =
        (0 until 5).map { division ->
            (0 until 6).map { position -> ClubId((division * 6 + position + 1).toLong()) }
        }

    private fun divisionOf(clubId: ClubId): Int = ((clubId.value - 1) / 6).toInt()

    @Test
    fun `mls 34 jogos por clube 17 em casa 17 fora`() {
        val fixtures = FixtureGenerator.divisionWeighted(divisions(), seed = 42L, seasonYear = 2027)
        assertEquals(510, fixtures.size)
        assertEquals(34, fixtures.map { it.fixture.round }.distinct().size)
        for (round in 1..34) {
            val roundFixtures = fixtures.filter { it.fixture.round == round }
            assertEquals("rodada $round", 15, roundFixtures.size)
            val playing = roundFixtures.flatMap {
                listOf(it.fixture.homeClubId, it.fixture.awayClubId)
            }
            assertEquals("rodada $round sem clube repetido", 30, playing.distinct().size)
            assertEquals(
                "rodada $round com data única",
                1,
                roundFixtures.map { it.date }.distinct().size,
            )
        }
        for (club in divisions().flatten()) {
            val played = fixtures.filter {
                it.fixture.homeClubId == club || it.fixture.awayClubId == club
            }
            assertEquals("clube ${club.value} jogos", 34, played.size)
            assertEquals(
                "clube ${club.value} mandos",
                17,
                played.count { it.fixture.homeClubId == club },
            )
            assertEquals(
                "clube ${club.value} visitas",
                17,
                played.count { it.fixture.awayClubId == club },
            )
        }
    }

    @Test
    fun `rival de divisao duas vezes e nao divisional uma vez`() {
        val fixtures = FixtureGenerator.divisionWeighted(divisions(), seed = 7L, seasonYear = 2027)
        val pairCounts = fixtures.groupBy { dated ->
            val a = dated.fixture.homeClubId
            val b = dated.fixture.awayClubId
            if (a.value < b.value) a to b else b to a
        }
        // 5 divisões x 15 pares intradivisão + 360 pares interdivisão.
        assertEquals(75 + 360, pairCounts.size)
        for ((pair, pairFixtures) in pairCounts) {
            if (divisionOf(pair.first) == divisionOf(pair.second)) {
                assertEquals("par de divisão $pair", 2, pairFixtures.size)
                assertEquals(
                    "par de divisão $pair com mandos opostos",
                    setOf(pair.first, pair.second),
                    pairFixtures.map { it.fixture.homeClubId }.toSet(),
                )
            } else {
                assertEquals("par interdivisão $pair", 1, pairFixtures.size)
            }
        }
        // Por clube: 10 de divisão + 24 interdivisão, 12 mandos interdivisão.
        for (club in divisions().flatten()) {
            val mine = fixtures.filter {
                it.fixture.homeClubId == club || it.fixture.awayClubId == club
            }
            val intra = mine.filter {
                divisionOf(it.fixture.homeClubId) == divisionOf(it.fixture.awayClubId)
            }
            val inter = mine - intra.toSet()
            assertEquals("clube ${club.value} jogos de divisão", 10, intra.size)
            assertEquals("clube ${club.value} jogos interdivisão", 24, inter.size)
            assertEquals(
                "clube ${club.value} mandos interdivisão",
                12,
                inter.count { it.fixture.homeClubId == club },
            )
        }
    }

    @Test
    fun `nenhum jogo em janeiro e rodadas de divisao distribuidas`() {
        for (seasonYear in 2027..2034) {
            val fixtures = FixtureGenerator.divisionWeighted(
                divisions(),
                seed = 99L,
                seasonYear = seasonYear,
            )
            assertTrue(
                "temporada $seasonYear sem jogo em janeiro",
                fixtures.none { it.date.month == 1 },
            )
            assertTrue(
                "temporada $seasonYear jul-mai",
                fixtures.all { it.date.month != 6 },
            )
            val divisionRoundIndexes = CalendarPlanner.mlsDivisionRoundIndexes(seasonYear)
            assertEquals(10, divisionRoundIndexes.size)
            val dates = CalendarPlanner.mlsRoundDates(seasonYear)
            // Uma rodada de divisão por mês de julho a novembro.
            val firstFiveMonths = divisionRoundIndexes.sorted().take(5)
                .map { dates[it].month }
            assertEquals(listOf(7, 8, 9, 10, 11), firstFiveMonths)
            // As cinco últimas rodadas são de divisão.
            assertEquals(
                (29..33).toSet(),
                divisionRoundIndexes.sorted().takeLast(5).toSet(),
            )
            // Rodada de divisão só tem jogo intradivisão; as demais, nenhum.
            for (dated in fixtures) {
                val isDivisionRound = (dated.fixture.round - 1) in divisionRoundIndexes
                val isIntra = divisionOf(dated.fixture.homeClubId) ==
                    divisionOf(dated.fixture.awayClubId)
                assertEquals(
                    "temporada $seasonYear rodada ${dated.fixture.round}",
                    isDivisionRound,
                    isIntra,
                )
            }
        }
    }

    @Test
    fun `mandos interdivisao alternam na temporada seguinte`() {
        val first = FixtureGenerator.divisionWeighted(divisions(), seed = 123L, seasonYear = 2027)
        val second = FixtureGenerator.divisionWeighted(divisions(), seed = 123L, seasonYear = 2028)
        fun interHomeByPair(
            fixtures: List<DatedFixture>,
        ): Map<Pair<ClubId, ClubId>, ClubId> = fixtures
            .filter { divisionOf(it.fixture.homeClubId) != divisionOf(it.fixture.awayClubId) }
            .associate { dated ->
                val a = dated.fixture.homeClubId
                val b = dated.fixture.awayClubId
                val pair = if (a.value < b.value) a to b else b to a
                pair to a
            }
        val firstHomes = interHomeByPair(first)
        val secondHomes = interHomeByPair(second)
        assertEquals(firstHomes.keys, secondHomes.keys)
        for ((pair, home) in firstHomes) {
            assertNotEquals("par $pair deveria alternar o mando", home, secondHomes[pair])
        }
    }

    @Test
    fun `deterministico pela seed e sensivel a ela`() {
        val a = FixtureGenerator.divisionWeighted(divisions(), seed = 5L, seasonYear = 2027)
        val b = FixtureGenerator.divisionWeighted(divisions(), seed = 5L, seasonYear = 2027)
        val c = FixtureGenerator.divisionWeighted(divisions(), seed = 6L, seasonYear = 2027)
        assertEquals(a, b)
        assertNotEquals(a, c)
    }

    @Test
    fun `rejeita composicao invalida`() {
        val invalid = listOf(
            divisions().drop(1),
            divisions().mapIndexed { index, division ->
                if (index == 0) division.drop(1) else division
            },
            divisions().mapIndexed { index, division ->
                if (index == 0) {
                    listOf(divisions()[1][0]) + division.drop(1)
                } else {
                    division
                }
            },
        )
        for (divisions in invalid) {
            try {
                FixtureGenerator.divisionWeighted(divisions, seed = 1L, seasonYear = 2027)
                throw AssertionError("composição inválida deveria lançar")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message!!.contains("divisionWeighted"))
            }
        }
    }
}
