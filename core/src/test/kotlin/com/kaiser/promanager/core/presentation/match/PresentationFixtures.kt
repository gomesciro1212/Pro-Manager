package com.kaiser.promanager.core.presentation.match

import com.kaiser.promanager.core.match.ChanceOutcome
import com.kaiser.promanager.core.match.ChanceZone
import com.kaiser.promanager.core.match.MatchEvent
import com.kaiser.promanager.core.match.MatchInput
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.match.PlayerMatchInput
import com.kaiser.promanager.core.match.TeamMatchInput
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.model.TechnicalAttributes

/**
 * Fixture de apresentação com tipos reais do motor: dois times completos
 * (titulares e banco) e uma lista de eventos cobrindo todas as fases.
 */
object PresentationFixtures {

    const val HOME_CLUB_NAME: String = "Middlesbrough"
    const val AWAY_CLUB_NAME: String = "Sunderland"

    private fun player(
        id: Long,
        name: String,
        clubId: Long,
        position: Position,
    ): PlayerMatchInput {
        val level = 74
        return PlayerMatchInput(
            base = PlayerBase(
                id = PlayerId(id),
                name = name,
                age = 26,
                nationalityCode = "ENG",
                clubId = ClubId(clubId),
                primaryPosition = position,
                overall = level,
                potential = level,
                marketValueEur = 5_000_000L,
                weeklyWageEur = 20_000L,
                attributes = PlayerAttributes(
                    technical = TechnicalAttributes(
                        finishing = level, passing = level, dribbling = level,
                        tackling = level, heading = level, crossing = level,
                        technique = level,
                    ),
                    physical = PhysicalAttributes(
                        pace = level, stamina = level, strength = level,
                        agility = level, jumping = level,
                    ),
                    mental = MentalAttributes(
                        vision = level, positioning = level, composure = level,
                        workRate = level, leadership = level, decisionMaking = level,
                    ),
                    goalkeeper = if (position == Position.GK) {
                        GoalkeeperAttributes(
                            reflexes = level, handling = level, aerialReach = level,
                            oneOnOne = level, distribution = level,
                        )
                    } else {
                        null
                    },
                ),
            ),
            state = PlayerCareerState(
                playerId = PlayerId(id),
                clubId = ClubId(clubId),
                currentOverall = level,
                currentPotential = level,
                fitness = 95,
                morale = 60,
                form = 55,
            ),
            assignedPosition = position,
        )
    }

    private fun team(
        clubId: Long,
        idBase: Long,
        names: List<String>,
        starters: List<Position>,
        bench: List<Position>,
        preset: TacticalPreset,
    ): TeamMatchInput {
        val players = (starters + bench).mapIndexed { index, position ->
            player(idBase + index + 1L, names[index], clubId, position)
        }
        return TeamMatchInput(
            clubId = ClubId(clubId),
            preset = preset,
            starters = players.take(11),
            bench = players.drop(11),
            cohesion = 60,
        )
    }

    fun matchInput(
        homePreset: TacticalPreset = TacticalPresets.HIGH_PRESS,
        awayPreset: TacticalPreset = TacticalPresets.BALANCED,
    ): MatchInput {
        val homeNames = listOf(
            "Tomás Ribeiro", "Lucas Prado", "Marcos Vieira", "André Sales",
            "Rafael Costa", "Bruno Almeida", "Caio Ferreira", "Diego Martins",
            "Enzo Carvalho", "Gabriel Santos", "Heitor Lima",
            "Igor Barros", "João Pedro Nunes", "Kaique Moraes", "Leonardo Farias",
            "Matheus Rocha", "Nicolas Teixeira", "Otávio Mendes",
        )
        val awayNames = listOf(
            "Paulo Henrique Dias", "Renan Oliveira", "Samuel Cardoso",
            "Thiago Moreira", "Victor Hugo Ramos", "Wesley Pinto",
            "Yuri Azevedo", "Alan Peixoto", "Breno Cavalcante",
            "César Augusto Melo", "Danilo Freitas",
            "Eduardo Pires", "Felipe Aragão", "Gustavo Lemos",
            "Henrique Duarte", "Ivan Monteiro", "Jorge Batista",
            "Kleber Santana",
        )
        return MatchInput(
            home = team(
                clubId = 1L,
                idBase = 100L,
                names = homeNames,
                starters = listOf(
                    Position.GK,
                    Position.RB, Position.CB, Position.CB, Position.LB,
                    Position.CM, Position.CM, Position.AM,
                    Position.RW, Position.ST, Position.LW,
                ),
                bench = listOf(
                    Position.GK, Position.CB, Position.LB, Position.CM,
                    Position.AM, Position.ST, Position.RW,
                ),
                preset = homePreset,
            ),
            away = team(
                clubId = 2L,
                idBase = 200L,
                names = awayNames,
                starters = listOf(
                    Position.GK,
                    Position.RB, Position.CB, Position.CB, Position.LB,
                    Position.RM, Position.CM, Position.CM, Position.LM,
                    Position.ST, Position.ST,
                ),
                bench = listOf(
                    Position.GK, Position.CB, Position.RB, Position.CM,
                    Position.AM, Position.ST, Position.LW,
                ),
                preset = awayPreset,
            ),
        )
    }

    fun playerNames(input: MatchInput): Map<PlayerId, String> =
        (input.home.starters + input.home.bench + input.away.starters + input.away.bench)
            .associate { it.playerId to it.base.name }

    /** Eventos cobrindo abertura, chances, cartões, lesão, troca, preset e fim. */
    fun richEvents(): List<MatchEvent> = listOf(
        MatchEvent.KickOff(),
        MatchEvent.Chance(
            minute = 12, side = MatchSide.HOME,
            shooterId = PlayerId(110L), assistId = PlayerId(109L),
            zone = ChanceZone.CENTRAL, xg = 0.42,
            outcome = ChanceOutcome.GOAL, homeGoalsAfter = 1, awayGoalsAfter = 0,
        ),
        MatchEvent.Chance(
            minute = 23, side = MatchSide.AWAY,
            shooterId = PlayerId(210L), assistId = PlayerId(209L),
            zone = ChanceZone.COUNTER, xg = 0.31,
            outcome = ChanceOutcome.SAVED, homeGoalsAfter = 1, awayGoalsAfter = 0,
        ),
        MatchEvent.YellowCard(
            minute = 31, side = MatchSide.AWAY,
            playerId = PlayerId(207L), secondYellow = false,
        ),
        MatchEvent.Chance(
            minute = 38, side = MatchSide.HOME,
            shooterId = PlayerId(111L), assistId = PlayerId(108L),
            zone = ChanceZone.SET_PIECE, xg = 0.28,
            outcome = ChanceOutcome.OFF_TARGET, homeGoalsAfter = 1, awayGoalsAfter = 0,
        ),
        MatchEvent.HalfTime(homeGoals = 1, awayGoals = 0),
        MatchEvent.Chance(
            minute = 52, side = MatchSide.AWAY,
            shooterId = PlayerId(211L), assistId = PlayerId(210L),
            zone = ChanceZone.CENTRAL, xg = 0.50,
            outcome = ChanceOutcome.GOAL, homeGoalsAfter = 1, awayGoalsAfter = 1,
        ),
        MatchEvent.SubstitutionMade(
            minute = 60, side = MatchSide.HOME,
            playerOffId = PlayerId(106L), playerOnId = PlayerId(115L),
            forced = false,
        ),
        MatchEvent.PresetChanged(
            minute = 63, side = MatchSide.AWAY, newPresetId = "contra_ataque",
        ),
        MatchEvent.Injury(
            minute = 70, side = MatchSide.HOME,
            playerId = PlayerId(102L), injuryType = "lesão muscular",
            weeksOut = 3, cause = "carga acumulada e fadiga",
        ),
        MatchEvent.SubstitutionMade(
            minute = 70, side = MatchSide.HOME,
            playerOffId = PlayerId(102L), playerOnId = PlayerId(114L),
            forced = true,
        ),
        MatchEvent.YellowCard(
            minute = 76, side = MatchSide.HOME,
            playerId = PlayerId(103L), secondYellow = true,
        ),
        MatchEvent.RedCard(
            minute = 76, side = MatchSide.HOME,
            playerId = PlayerId(103L), straightRed = false,
        ),
        MatchEvent.Chance(
            minute = 84, side = MatchSide.HOME,
            shooterId = PlayerId(110L), assistId = null,
            zone = ChanceZone.HIGH_TURNOVER, xg = 0.61,
            outcome = ChanceOutcome.GOAL, homeGoalsAfter = 2, awayGoalsAfter = 1,
        ),
        MatchEvent.Chance(
            minute = 88, side = MatchSide.AWAY,
            shooterId = PlayerId(210L), assistId = null,
            zone = ChanceZone.CENTRAL, xg = 0.44,
            outcome = ChanceOutcome.WOODWORK, homeGoalsAfter = 2, awayGoalsAfter = 1,
        ),
        MatchEvent.FullTime(homeGoals = 2, awayGoals = 1),
    )

    /** Empate decidido nos pênaltis, na ordem que o motor emite. */
    fun shootoutEvents(): List<MatchEvent> = listOf(
        MatchEvent.KickOff(),
        MatchEvent.Chance(
            minute = 30, side = MatchSide.HOME,
            shooterId = PlayerId(110L), assistId = PlayerId(109L),
            zone = ChanceZone.CENTRAL, xg = 0.40,
            outcome = ChanceOutcome.GOAL, homeGoalsAfter = 1, awayGoalsAfter = 0,
        ),
        MatchEvent.HalfTime(homeGoals = 1, awayGoals = 0),
        MatchEvent.Chance(
            minute = 70, side = MatchSide.AWAY,
            shooterId = PlayerId(210L), assistId = null,
            zone = ChanceZone.CENTRAL, xg = 0.38,
            outcome = ChanceOutcome.GOAL, homeGoalsAfter = 1, awayGoalsAfter = 1,
        ),
        MatchEvent.PenaltyShootout(
            winnerSide = MatchSide.HOME, homeScored = 4, awayScored = 3,
        ),
        MatchEvent.FullTime(homeGoals = 1, awayGoals = 1),
    )
}
