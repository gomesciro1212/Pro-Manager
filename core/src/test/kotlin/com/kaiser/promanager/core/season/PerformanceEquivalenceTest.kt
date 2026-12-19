package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.market.TestWorld
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.people.PeopleEngine
import com.kaiser.promanager.core.rng.RngStateSnapshot
import com.kaiser.promanager.core.training.TrainingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Equivalência das otimizações de desempenho: cada caminho rápido
 * produz exatamente o mesmo valor que a implementação direta anterior.
 */
class PerformanceEquivalenceTest {

    private fun career(
        players: Map<PlayerId, com.kaiser.promanager.core.model.PlayerCareerState>,
        generated: Map<PlayerId, PlayerBase> = emptyMap(),
    ): CareerState = CareerState(
        careerId = "perf",
        managerName = "Kaiser",
        currentClubId = ClubId(1L),
        seasonYear = 2027,
        currentDayIndex = 0,
        players = players,
        clubs = mapOf(
            ClubId(1L) to ClubCareerState(clubId = ClubId(1L), balanceEur = 0L),
            ClubId(2L) to ClubCareerState(clubId = ClubId(2L), balanceEur = 0L),
        ),
        rng = RngStateSnapshot(seed = 1L),
        generatedPlayers = generated,
    )

    @Test
    fun `bases efetivas iguais a fusao filtro e copia diretos`() {
        val unchanged = TestWorld.playerBase(1L, clubId = 1L, overall = 75)
        val changedBase = TestWorld.playerBase(2L, clubId = 1L, overall = 70)
        val deadBase = TestWorld.playerBase(3L, clubId = 1L)
        val generatedBase = TestWorld.playerBase(4L, clubId = 2L, overall = 60)
        val shadowedBase = TestWorld.playerBase(5L, clubId = 1L, overall = 80)
        val shadowGenerated = TestWorld.playerBase(5L, clubId = 2L, overall = 65)
        val deadShadowBase = TestWorld.playerBase(6L, clubId = 1L)
        // Sem base gerada órfã: generatedPlayers exige estado de
        // carreira (invariante de CareerState); quem saiu do mundo
        // continua coberto pela base morta do pacote (ids 3 e 6).
        val bases = listOf(
            unchanged, changedBase, deadBase, shadowedBase, deadShadowBase,
        ).associateBy { it.id }
        val generated = listOf(
            generatedBase, shadowGenerated,
        ).associateBy { it.id }
        val career = career(
            players = mapOf(
                PlayerId(1L) to TestWorld.playerState(1L, clubId = 1L, overall = 75),
                PlayerId(2L) to TestWorld.playerState(2L, clubId = 2L, overall = 72),
                PlayerId(4L) to TestWorld.playerState(4L, clubId = 2L, overall = 61),
                PlayerId(5L) to TestWorld.playerState(5L, clubId = 2L, overall = 65),
            ),
            generated = generated,
        )
        val ages = mapOf(PlayerId(2L) to 31)

        // Referência: implementação anterior, fusão + filtro + cópia.
        val expected = (bases + generated)
            .filterKeys { it in career.players }
            .mapValues { (playerId, base) ->
                val state = career.players[playerId]
                base.copy(
                    age = ages[playerId] ?: base.age,
                    clubId = if (state != null) state.clubId else base.clubId,
                    overall = state?.currentOverall ?: base.overall,
                    potential = state?.currentPotential ?: base.potential,
                    attributes = state?.currentAttributes ?: base.attributes,
                )
            }

        val actual = SeasonProgression.effectivePlayerBases(career, bases, ages)
        assertEquals(expected, actual)
        // Sem divergência corrente, a base é reutilizada, não copiada.
        assertSame(unchanged, actual[PlayerId(1L)])
    }

    @Test
    fun `tamanhos de elenco em passada unica iguais a contagem por clube`() {
        val career = career(
            players = mapOf(
                PlayerId(1L) to TestWorld.playerState(1L, clubId = 1L),
                PlayerId(2L) to TestWorld.playerState(
                    2L, clubId = 1L, role = SquadRole.YOUTH,
                ),
                PlayerId(3L) to TestWorld.playerState(3L, clubId = 2L),
                PlayerId(4L) to TestWorld.playerState(4L, clubId = null),
            ),
        )
        val sizes = MarketEngine.squadSizesByClub(career)
        for (clubId in listOf(ClubId(1L), ClubId(2L), ClubId(99L))) {
            assertEquals(
                MarketEngine.squadSize(career, clubId),
                sizes[clubId] ?: 0,
            )
        }
    }

    @Test
    fun `recuperacao diaria sem mudanca devolve a mesma carreira`() {
        val career = career(
            players = mapOf(
                PlayerId(1L) to TestWorld.playerState(1L, clubId = 1L),
            ),
        )
        val bases = mapOf(
            PlayerId(1L) to TestWorld.playerBase(1L, clubId = 1L),
        )
        assertSame(
            career,
            PeopleEngine.processDay(career, GameDate(2026, 8, 3), bases),
        )
        assertSame(
            career,
            TrainingEngine.processDay(career, GameDate(2026, 8, 3).epochDay, bases),
        )
    }

    @Test
    fun `recuperacao diaria com mudanca continua recuperando`() {
        val tired = TestWorld.playerState(1L, clubId = 1L)
            .copy(fitness = 60, accumulatedFatigue = 50)
        val career = career(players = mapOf(PlayerId(1L) to tired))
        val bases = mapOf(
            PlayerId(1L) to TestWorld.playerBase(1L, clubId = 1L),
        )
        val afterPeople = PeopleEngine.processDay(
            career, GameDate(2026, 8, 3), bases,
        )
        val recovered = afterPeople.players.getValue(PlayerId(1L))
        assertTrue(recovered.fitness > 60)
        assertTrue(recovered.accumulatedFatigue < 50)
        val afterTraining = TrainingEngine.processDay(
            career, GameDate(2026, 8, 3).epochDay, bases,
        )
        assertTrue(
            afterTraining.players.getValue(PlayerId(1L))
                .accumulatedFatigue < 50,
        )
    }
}
