package com.kaiser.promanager.core.competition

import com.kaiser.promanager.core.model.ClubId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FixtureGeneratorTest {

    private fun clubs(count: Int): List<ClubId> = (1..count).map { ClubId(it.toLong()) }

    private fun pairKey(fixture: Fixture): Pair<Long, Long> {
        val a = fixture.homeClubId.value
        val b = fixture.awayClubId.value
        return if (a < b) a to b else b to a
    }

    @Test
    fun `turno unico todos contra todos uma vez par e impar`() {
        for (count in listOf(4, 5, 6, 7, 18, 19, 20, 24, 30)) {
            val fixtures = FixtureGenerator.singleRoundRobin(clubs(count))
            assertEquals(
                "N=$count: total de jogos",
                count * (count - 1) / 2,
                fixtures.size,
            )
            val pairs = fixtures.map { pairKey(it) }
            assertEquals("N=$count: pares únicos", pairs.size, pairs.distinct().size)

            // Ninguém joga duas vezes na mesma rodada.
            for ((round, roundFixtures) in fixtures.groupBy { it.round }) {
                val playing = roundFixtures.flatMap {
                    listOf(it.homeClubId, it.awayClubId)
                }
                assertEquals(
                    "N=$count rodada=$round: clube repetido",
                    playing.size,
                    playing.distinct().size,
                )
            }

            // Rodadas: N-1 (par) ou N (ímpar, com folga).
            val expectedRounds = if (count % 2 == 0) count - 1 else count
            assertEquals("N=$count: rodadas", expectedRounds, fixtures.maxOf { it.round })
        }
    }

    @Test
    fun `mando equilibrado no turno unico`() {
        for (count in listOf(4, 5, 6, 7, 18, 19, 20, 24, 30)) {
            val fixtures = FixtureGenerator.singleRoundRobin(clubs(count))
            val homeCounts = clubs(count).map { club ->
                fixtures.count { it.homeClubId == club }
            }
            val diff = homeCounts.max() - homeCounts.min()
            if (count % 2 == 0) {
                assertTrue("N=$count: diferença de mandos=$diff", diff <= 1)
            } else {
                assertEquals("N=$count: mandos iguais com N ímpar", 0, diff)
            }
        }
    }

    @Test
    fun `no maximo dois mandos ou visitas seguidos`() {
        for (count in listOf(6, 18, 19, 20, 24, 30)) {
            val fixtures = FixtureGenerator.singleRoundRobin(clubs(count))
            for (club in clubs(count)) {
                var streak = 0
                var previousHome: Boolean? = null
                for (fixture in fixtures.sortedBy { it.round }) {
                    val isHome = when (club) {
                        fixture.homeClubId -> true
                        fixture.awayClubId -> false
                        else -> null // folga não quebra nem conta
                    } ?: continue
                    streak = if (isHome == previousHome) streak + 1 else 1
                    previousHome = isHome
                    assertTrue(
                        "N=$count clube=${club.value}: sequência de $streak",
                        streak <= 2,
                    )
                }
            }
        }
    }

    @Test
    fun `ida e volta cada par uma vez em cada mando`() {
        for (count in listOf(6, 19, 20)) {
            val fixtures = FixtureGenerator.doubleRoundRobin(clubs(count))
            assertEquals(count * (count - 1), fixtures.size)
            val byPair = fixtures.groupBy { pairKey(it) }
            assertEquals(count * (count - 1) / 2, byPair.size)
            for ((pair, pairFixtures) in byPair) {
                assertEquals("par=$pair", 2, pairFixtures.size)
                assertEquals(
                    "par=$pair: mandos opostos",
                    setOf(pair.first, pair.second),
                    pairFixtures.map { it.homeClubId.value }.toSet(),
                )
            }
            // Cada clube: metade em casa, metade fora.
            for (club in clubs(count)) {
                assertEquals(
                    count - 1,
                    fixtures.count { it.homeClubId == club },
                )
            }
        }
    }

    @Test
    fun `segundo turno espelhado repete a ordem com mandos invertidos`() {
        val count = 20
        val fixtures = FixtureGenerator.doubleRoundRobin(clubs(count), mirroredSecondLeg = true)
        val roundsInLeg = count - 1
        val firstLeg = fixtures.filter { it.round <= roundsInLeg }
        val secondLeg = fixtures.filter { it.round > roundsInLeg }
        assertEquals(firstLeg.size, secondLeg.size)
        for (fixture in firstLeg) {
            val mirror = secondLeg.single {
                it.round == fixture.round + roundsInLeg &&
                    it.homeClubId == fixture.awayClubId &&
                    it.awayClubId == fixture.homeClubId
            }
            assertTrue(mirror.round > roundsInLeg)
        }
    }

    @Test
    fun `segundo turno nao espelhado nao repete confronto em rodadas seguidas`() {
        val fixtures = FixtureGenerator.doubleRoundRobin(clubs(20), mirroredSecondLeg = false)
        val pairsByRound = fixtures.groupBy { it.round }
            .mapValues { (_, roundFixtures) -> roundFixtures.map { pairKey(it) }.toSet() }
        val rounds = pairsByRound.keys.sorted()
        for (i in 1 until rounds.size) {
            val previous = pairsByRound.getValue(rounds[i - 1])
            val current = pairsByRound.getValue(rounds[i])
            assertTrue(
                "rodadas ${rounds[i - 1]} e ${rounds[i]} repetem confronto",
                previous.intersect(current).isEmpty(),
            )
        }
    }

    @Test
    fun `gerador rejeita entrada invalida`() {
        try {
            FixtureGenerator.singleRoundRobin(clubs(1))
            fail("1 clube deveria lançar")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
        try {
            FixtureGenerator.singleRoundRobin(listOf(ClubId(1L), ClubId(1L)))
            fail("clubes duplicados deveriam lançar")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }

    @Test
    fun `formato ponderado por divisao exige as divisoes`() {
        try {
            FixtureGenerator.forLeagueFormat(
                clubs(30),
                CompetitionDefinitions.MLS.leagueFormat,
            )
            fail("DivisionWeighted sem divisões deveria lançar")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("divisionWeighted"))
        }
    }
}
