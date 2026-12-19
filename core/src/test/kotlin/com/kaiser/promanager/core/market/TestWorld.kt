package com.kaiser.promanager.core.market

import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubFinanceState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.LoanState
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.SeasonStats
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.rng.RngStateSnapshot

/**
 * Mundo sintético dos testes de mercado/finanças: clubes e elencos com
 * números redondos e generosos por padrão, para cada teste apertar só a
 * variável que está provando.
 */
object TestWorld {

    const val SEASON_YEAR: Int = 2027

    private val rotation = listOf(
        Position.GK, Position.RB, Position.CB, Position.CB, Position.LB,
        Position.DM, Position.CM, Position.CM, Position.AM, Position.RW,
        Position.ST, Position.LW, Position.CF, Position.RM, Position.LM,
        Position.RWB, Position.LWB,
    )

    fun attributes(position: Position, level: Int = 70): PlayerAttributes = PlayerAttributes(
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
        potential: Int = overall + 3,
        age: Int = 25,
        position: Position = Position.ST,
        marketValueEur: Long = 0L,
        weeklyWageEur: Long = 20_000L,
    ): PlayerBase = PlayerBase(
        id = PlayerId(id),
        name = "Jogador $id",
        age = age,
        nationalityCode = "BRA",
        clubId = clubId?.let { ClubId(it) },
        primaryPosition = position,
        overall = overall,
        potential = potential,
        marketValueEur = marketValueEur,
        weeklyWageEur = weeklyWageEur,
        attributes = attributes(position, overall),
    )

    fun playerState(
        id: Long,
        clubId: Long?,
        overall: Int = 75,
        potential: Int = overall + 3,
        weeklyWageEur: Long = 20_000L,
        contractUntil: Int = 2030,
        role: SquadRole = SquadRole.ROTATION,
        morale: Int = 50,
        form: Int = 50,
        loan: LoanState? = null,
        releaseClauseEur: Long? = null,
        sellOnPercent: Int = 0,
        sellOnClubId: Long? = null,
        transferListed: Boolean = false,
        loanListed: Boolean = false,
        stats: SeasonStats = SeasonStats(),
        withContract: Boolean = true,
    ): PlayerCareerState = PlayerCareerState(
        playerId = PlayerId(id),
        clubId = clubId?.let { ClubId(it) },
        currentOverall = overall,
        currentPotential = potential,
        morale = morale,
        form = form,
        contract = if (withContract) {
            ContractState(
                untilSeasonYear = contractUntil,
                weeklyWageEur = weeklyWageEur,
                releaseClauseEur = releaseClauseEur,
                sellOnPercent = sellOnPercent,
                sellOnClubId = sellOnClubId?.let { ClubId(it) },
            )
        } else {
            null
        },
        stats = stats,
        squadRole = role,
        loan = loan,
        transferListed = transferListed,
        loanListed = loanListed,
    )

    /** Clube (estado + base) com finanças generosas por padrão. */
    fun club(
        id: Long,
        balanceEur: Long = 100_000_000L,
        transferBudgetEur: Long = 60_000_000L,
        wageBudgetWeeklyEur: Long = 2_000_000L,
        sponsorWeeklyIncomeEur: Long = 0L,
        ticketPriceEur: Long = 30L,
        operatingCostWeeklyEur: Long = 0L,
        reputation: Int = 70,
        stadiumCapacity: Int = 30_000,
        boardConfidence: Int = 50,
    ): Pair<ClubCareerState, ClubBase> {
        val state = ClubCareerState(
            clubId = ClubId(id),
            balanceEur = balanceEur,
            boardConfidence = boardConfidence,
            finance = ClubFinanceState(
                transferBudgetEur = transferBudgetEur,
                wageBudgetWeeklyEur = wageBudgetWeeklyEur,
                sponsorWeeklyIncomeEur = sponsorWeeklyIncomeEur,
                ticketPriceEur = ticketPriceEur,
                operatingCostWeeklyEur = operatingCostWeeklyEur,
            ),
        )
        val base = ClubBase(
            id = ClubId(id),
            name = "Clube $id",
            shortName = "C$id",
            leagueId = LeagueId(1L),
            reputation = reputation,
            primaryColorArgb = 0,
            secondaryColorArgb = 0,
            stadiumName = "Estádio $id",
            stadiumCapacity = stadiumCapacity,
        )
        return state to base
    }

    /** Elenco sintético: [count] jogadores a partir de [firstId]. */
    fun squad(
        clubId: Long,
        firstId: Long,
        count: Int = 22,
        overall: Int = 72,
        weeklyWageEur: Long = 15_000L,
        age: Int = 25,
    ): Pair<Map<PlayerId, PlayerCareerState>, Map<PlayerId, PlayerBase>> {
        val states = mutableMapOf<PlayerId, PlayerCareerState>()
        val bases = mutableMapOf<PlayerId, PlayerBase>()
        for (index in 0 until count) {
            val id = firstId + index
            val position = rotation[index % rotation.size]
            states[PlayerId(id)] = playerState(
                id = id,
                clubId = clubId,
                overall = overall,
                weeklyWageEur = weeklyWageEur,
            )
            bases[PlayerId(id)] = playerBase(
                id = id,
                clubId = clubId,
                overall = overall,
                age = age,
                position = position,
                weeklyWageEur = weeklyWageEur,
            )
        }
        return states to bases
    }

    fun career(
        clubs: List<ClubCareerState>,
        players: Map<PlayerId, PlayerCareerState>,
        currentClubId: Long? = null,
        seasonYear: Int = SEASON_YEAR,
    ): CareerState = CareerState(
        careerId = "teste",
        managerName = "Treinador Teste",
        currentClubId = currentClubId?.let { ClubId(it) },
        seasonYear = seasonYear,
        currentDayIndex = 0,
        players = players,
        clubs = clubs.associateBy { it.clubId },
        rng = RngStateSnapshot(seed = 42L),
    )
}
