package com.kaiser.promanager.core.scouting

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubFinanceState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.rng.RngStateSnapshot

/**
 * Mundo sintético dos testes de scout: 3 clubes (1 = treinador, 2 e 3 =
 * CPU), elencos montáveis e alvos com nacionalidade/posição/potencial
 * controlados. Segunda-feira de referência: 2026-08-03.
 */
object ScoutingTestWorld {

    val MONDAY: GameDate = GameDate(2026, 8, 3)
    const val SEASON_YEAR: Int = 2027

    fun attributes(position: Position, level: Int): PlayerAttributes = PlayerAttributes(
        technical = TechnicalAttributes(level, level, level, level, level, level, level),
        physical = PhysicalAttributes(level, level, level, level, level),
        mental = MentalAttributes(level, level, level, level, level, level),
        goalkeeper = if (position == Position.GK) {
            GoalkeeperAttributes(level, level, level, level, level)
        } else {
            null
        },
    )

    fun playerBase(
        id: Long,
        clubId: Long?,
        overall: Int = 75,
        potential: Int = overall + 5,
        age: Int = 24,
        position: Position = Position.ST,
        nationality: String = "BRA",
        attributeLevel: Int = overall,
        name: String = "Jogador $id",
    ): PlayerBase = PlayerBase(
        id = PlayerId(id),
        name = name,
        age = age,
        nationalityCode = nationality,
        clubId = clubId?.let { ClubId(it) },
        primaryPosition = position,
        overall = overall,
        potential = potential,
        marketValueEur = 10_000_000L,
        weeklyWageEur = 20_000L,
        attributes = attributes(position, attributeLevel),
    )

    fun playerState(
        id: Long,
        clubId: Long?,
        overall: Int = 75,
        potential: Int = overall + 5,
        weeklyWageEur: Long = 20_000L,
    ): PlayerCareerState = PlayerCareerState(
        playerId = PlayerId(id),
        clubId = clubId?.let { ClubId(it) },
        currentOverall = overall,
        currentPotential = potential,
        contract = if (clubId != null) {
            ContractState(untilSeasonYear = 2030, weeklyWageEur = weeklyWageEur)
        } else {
            null
        },
    )

    fun clubState(id: Long, balanceEur: Long = 100_000_000L): ClubCareerState =
        ClubCareerState(
            clubId = ClubId(id),
            balanceEur = balanceEur,
            finance = ClubFinanceState(
                transferBudgetEur = 80_000_000L,
                wageBudgetWeeklyEur = 3_000_000L,
            ),
        )

    fun clubBase(id: Long, reputation: Int = 70, leagueId: Long = 1L): ClubBase = ClubBase(
        id = ClubId(id),
        name = "Clube $id",
        shortName = "C$id",
        leagueId = LeagueId(leagueId),
        reputation = reputation,
        primaryColorArgb = 0,
        secondaryColorArgb = 0,
        stadiumName = "Estádio $id",
        stadiumCapacity = 30_000,
    )

    val leagueBases: Map<LeagueId, LeagueBase> = mapOf(
        LeagueId(1L) to LeagueBase(LeagueId(1L), "Liga BRA", "BRA", 1),
        LeagueId(2L) to LeagueBase(LeagueId(2L), "Liga ENG", "ENG", 1),
    )

    /** Elenco sintético de [count] jogadores a partir de [firstId]. */
    fun squad(
        clubId: Long,
        firstId: Long,
        count: Int = 20,
        overall: Int = 72,
        nationality: String = "BRA",
    ): Pair<Map<PlayerId, PlayerCareerState>, Map<PlayerId, PlayerBase>> {
        val rotation = listOf(
            Position.GK, Position.RB, Position.CB, Position.CB, Position.LB,
            Position.DM, Position.CM, Position.CM, Position.AM, Position.RW,
            Position.ST, Position.LW, Position.CF, Position.RM, Position.LM,
            Position.RWB, Position.LWB, Position.CB, Position.CM, Position.ST,
        )
        val states = mutableMapOf<PlayerId, PlayerCareerState>()
        val bases = mutableMapOf<PlayerId, PlayerBase>()
        for (index in 0 until count) {
            val id = firstId + index
            val position = rotation[index % rotation.size]
            states[PlayerId(id)] = playerState(id, clubId, overall = overall)
            bases[PlayerId(id)] = playerBase(
                id, clubId, overall = overall, position = position,
                nationality = nationality,
            )
        }
        return states to bases
    }

    fun career(
        clubs: List<ClubCareerState>,
        players: Map<PlayerId, PlayerCareerState>,
        currentClubId: Long? = 1L,
    ): CareerState = CareerState(
        careerId = "teste-scout",
        managerName = "Treinador Teste",
        currentClubId = currentClubId?.let { ClubId(it) },
        seasonYear = SEASON_YEAR,
        currentDayIndex = 0,
        players = players,
        clubs = clubs.associateBy { it.clubId },
        rng = RngStateSnapshot(seed = 42L),
    )

    /** Mundo padrão: clubes 1/2/3 com elencos de 20 e bases completas. */
    class World(
        val career: CareerState,
        val playerBases: Map<PlayerId, PlayerBase>,
        val clubBases: Map<ClubId, ClubBase>,
    )

    fun world(
        extraPlayers: List<Pair<PlayerCareerState, PlayerBase>> = emptyList(),
        reputations: Map<Long, Int> = emptyMap(),
    ): World {
        val players = mutableMapOf<PlayerId, PlayerCareerState>()
        val bases = mutableMapOf<PlayerId, PlayerBase>()
        for ((clubId, firstId) in listOf(1L to 100L, 2L to 200L, 3L to 300L)) {
            val (states, squadBases) = squad(clubId, firstId)
            players += states
            bases += squadBases
        }
        for ((state, base) in extraPlayers) {
            players[state.playerId] = state
            bases[base.id] = base
        }
        val clubBases = (1L..3L).associate { id ->
            ClubId(id) to clubBase(id, reputation = reputations[id] ?: 70)
        }
        return World(
            career = career((1L..3L).map { clubState(it) }, players),
            playerBases = bases,
            clubBases = clubBases,
        )
    }

    fun success(result: ScoutingResult): ScoutingResult.Success {
        check(result is ScoutingResult.Success) {
            "esperava sucesso, veio ${(result as ScoutingResult.Failure).error.message}"
        }
        return result
    }
}
