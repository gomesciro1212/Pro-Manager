package com.kaiser.promanager.core.model

import com.kaiser.promanager.core.rng.RngStateSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ModelInvariantTest {

    private fun attributes(goalkeeper: Boolean = false): PlayerAttributes = PlayerAttributes(
        technical = TechnicalAttributes(70, 72, 68, 60, 65, 66, 71),
        physical = PhysicalAttributes(80, 75, 70, 78, 66),
        mental = MentalAttributes(74, 73, 70, 82, 60, 72),
        goalkeeper = if (goalkeeper) GoalkeeperAttributes(80, 78, 75, 79, 70) else null,
    )

    private fun player(
        overall: Int = 75,
        potential: Int = 82,
        age: Int = 24,
        position: Position = Position.ST,
        secondary: Set<Position> = setOf(Position.CF),
        marketValueEur: Long = 10_000_000L,
        goalkeeperAttributes: Boolean = false,
    ): PlayerBase = PlayerBase(
        id = PlayerId(1L),
        name = "Jogador Teste",
        age = age,
        nationalityCode = "BRA",
        clubId = ClubId(10L),
        primaryPosition = position,
        secondaryPositions = secondary,
        overall = overall,
        potential = potential,
        marketValueEur = marketValueEur,
        weeklyWageEur = 50_000L,
        attributes = attributes(goalkeeper = goalkeeperAttributes),
    )

    private fun assertRejected(block: () -> Unit) {
        try {
            block()
            fail("deveria ter rejeitado")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }

    @Test
    fun `jogador valido constroi`() {
        val p = player()
        assertEquals(75, p.overall)
        assertFalse(p.isGoalkeeper)
    }

    @Test
    fun `overall fora da faixa e rejeitado`() {
        assertRejected { player(overall = 0) }
        assertRejected { player(overall = 100) }
        assertRejected { player(overall = -5) }
    }

    @Test
    fun `potencial fora da faixa e rejeitado`() {
        assertRejected { player(potential = 0) }
        assertRejected { player(potential = 100) }
    }

    @Test
    fun `idade e valor fora da faixa sao rejeitados`() {
        assertRejected { player(age = 10) }
        assertRejected { player(age = 70) }
        assertRejected { player(marketValueEur = -1L) }
    }

    @Test
    fun `atributo fora da faixa e rejeitado`() {
        assertRejected { TechnicalAttributes(0, 50, 50, 50, 50, 50, 50) }
        assertRejected { PhysicalAttributes(50, 50, 101, 50, 50) }
        assertRejected { MentalAttributes(50, 50, 50, 50, 50, -1) }
        assertRejected { GoalkeeperAttributes(50, 50, 50, 50, 100) }
    }

    @Test
    fun `goleiro exige atributos de goleiro e linha nao pode ter`() {
        val gk = player(
            position = Position.GK,
            secondary = emptySet(),
            goalkeeperAttributes = true,
        )
        assertTrue(gk.isGoalkeeper)
        assertRejected {
            player(position = Position.GK, secondary = emptySet(), goalkeeperAttributes = false)
        }
        assertRejected { player(position = Position.ST, goalkeeperAttributes = true) }
    }

    @Test
    fun `posicao secundaria nao pode repetir a primaria`() {
        assertRejected { player(secondary = setOf(Position.ST)) }
    }

    @Test
    fun `ids nao positivos sao rejeitados`() {
        assertRejected { PlayerId(0L) }
        assertRejected { ClubId(-1L) }
        assertRejected { LeagueId(0L) }
        assertRejected { CompetitionId(0L) }
    }

    @Test
    fun `clube e liga validam faixas`() {
        assertRejected {
            ClubBase(
                id = ClubId(1L), name = "Clube", shortName = "CLU",
                leagueId = LeagueId(1L), reputation = 101,
                primaryColorArgb = 0, secondaryColorArgb = 0,
            )
        }
        assertRejected {
            ClubBase(
                id = ClubId(1L), name = "Clube", shortName = "MUITOLONGO",
                leagueId = LeagueId(1L), reputation = 50,
                primaryColorArgb = 0, secondaryColorArgb = 0,
            )
        }
        assertRejected {
            LeagueBase(
                id = LeagueId(1L), name = "Liga", countryCode = "BRA", tier = 1,
                clubIds = listOf(ClubId(1L), ClubId(1L)),
            )
        }
    }

    @Test
    fun `parametros taticos fora de 0 a 100 sao rejeitados`() {
        assertRejected { TacticalParameters(tempo = 101) }
        assertRejected { TacticalParameters(pressingIntensity = -1) }
        // Neutro e extremos são válidos.
        TacticalParameters()
        TacticalParameters(tempo = 0, pressingIntensity = 100)
    }

    @Test
    fun `presets padrao tem ids unicos e sao buscaveis`() {
        val ids = TacticalPresets.ALL.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        assertEquals(TacticalPresets.HIGH_PRESS, TacticalPresets.byId("pressao_alta"))
        assertEquals(null, TacticalPresets.byId("nao_existe"))
        // Pressão alta pressiona mais que bloco baixo: o dado carrega o estilo.
        assertTrue(
            TacticalPresets.HIGH_PRESS.parameters.pressingIntensity >
                TacticalPresets.LOW_BLOCK.parameters.pressingIntensity,
        )
    }

    @Test
    fun `estado de carreira valida faixas`() {
        assertRejected {
            PlayerCareerState(
                playerId = PlayerId(1L), clubId = null,
                currentOverall = 100, currentPotential = 80,
            )
        }
        assertRejected {
            PlayerCareerState(
                playerId = PlayerId(1L), clubId = null,
                currentOverall = 70, currentPotential = 80, fitness = 101,
            )
        }
        assertRejected {
            ClubCareerState(clubId = ClubId(1L), balanceEur = 0L, boardConfidence = -1)
        }
        assertRejected { InjuryState(type = "muscular", weeksRemaining = -1) }
        assertRejected { SeasonStats(goals = -1) }
    }

    @Test
    fun `career state exige chave igual ao id do valor`() {
        val playerState = PlayerCareerState(
            playerId = PlayerId(2L), clubId = null,
            currentOverall = 70, currentPotential = 80,
        )
        assertRejected {
            CareerState(
                careerId = "slot1",
                managerName = "Kaiser",
                currentClubId = null,
                seasonYear = 2027,
                currentDayIndex = 0,
                players = mapOf(PlayerId(1L) to playerState),
                clubs = emptyMap(),
                rng = RngStateSnapshot(seed = 1L),
            )
        }
    }
}
