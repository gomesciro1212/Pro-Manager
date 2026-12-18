package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.KnockoutLegs
import com.kaiser.promanager.core.match.AggregateScoreBeforeMatch
import com.kaiser.promanager.core.match.AssistedMatchSession
import com.kaiser.promanager.core.match.MatchContext
import com.kaiser.promanager.core.match.MatchEngine
import com.kaiser.promanager.core.match.MatchInput
import com.kaiser.promanager.core.match.MatchResultDetail
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.match.PlayerMatchInput
import com.kaiser.promanager.core.match.TeamMatchInput
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.rng.RngStream
import com.kaiser.promanager.core.tactics.MatchLineupResult
import com.kaiser.promanager.core.tactics.TacticsEngine
import kotlin.math.roundToInt

/**
 * Ponte entre a progressão de temporada e o motor de partida: todo jogo
 * do mundo, inclusive liga de fundo, nasce do mesmo modelo de chances na
 * resolução agregada. Substitui o provedor provisório do harness.
 *
 * Os times são montados uma vez a partir da base + estado de carreira
 * ([fromWorld]) ou recebidos prontos ([teamInputs], usado pelo harness
 * sintético). Preset vem do estado do clube; escalação é a melhor
 * disponível por função, sem lesionado/suspenso.
 */
class MatchEngineResultProvider(
    private val teamInputs: Map<ClubId, TeamMatchInput>,
) : MatchResultProvider {

    override fun result(match: ScheduledMatch, rng: RngStream): MatchOutcome =
        detailedResult(
            match, career = null, rng = rng,
            aggregateBefore = AggregateScoreBeforeMatch.NONE,
        ).outcome

    override fun detailedResult(
        match: ScheduledMatch,
        career: CareerState?,
        rng: RngStream,
        aggregateBefore: AggregateScoreBeforeMatch,
    ): ProvidedMatchResult {
        val home = requireNotNull(teamInputs[match.homeClubId]) {
            "MatchEngineResultProvider: sem time para o clube ${match.homeClubId.value}"
        }
        val away = requireNotNull(teamInputs[match.awayClubId]) {
            "MatchEngineResultProvider: sem time para o clube ${match.awayClubId.value}"
        }
        val detail = simulate(match, home, away, rng, aggregateBefore)
        return ProvidedMatchResult(outcome = outcomeOf(match, detail), detail = detail)
    }

    companion object {
        internal fun simulate(
            match: ScheduledMatch,
            home: TeamMatchInput,
            away: TeamMatchInput,
            rng: RngStream,
            aggregateBefore: AggregateScoreBeforeMatch =
                AggregateScoreBeforeMatch.NONE,
        ): MatchResultDetail = MatchEngine.simulateAggregate(
            input = MatchInput(
                home = home,
                away = away,
                context = contextOf(match, aggregateBefore),
            ),
            rng = rng,
        )

        internal fun outcomeOf(match: ScheduledMatch, detail: MatchResultDetail): MatchOutcome =
            MatchOutcome(
            homeGoals = detail.homeGoals,
            awayGoals = detail.awayGoals,
            homeYellowCards = detail.homeStats.yellowCards,
            homeRedCards = detail.homeStats.redCards,
            awayYellowCards = detail.awayStats.yellowCards,
            awayRedCards = detail.awayStats.redCards,
            penaltyWinnerClubId = when (detail.penaltyWinnerSide) {
                MatchSide.HOME -> match.homeClubId
                MatchSide.AWAY -> match.awayClubId
                null -> null
            },
            homeXgMilli = (detail.homeStats.xg * 1000.0).roundToInt(),
            awayXgMilli = (detail.awayStats.xg * 1000.0).roundToInt(),
            homeShots = detail.homeStats.shots,
            awayShots = detail.awayStats.shots,
            homeShotsOnTarget = detail.homeStats.shotsOnTarget,
            awayShotsOnTarget = detail.awayStats.shotsOnTarget,
                homePossessionTenths = (detail.homeStats.possessionPercent * 10.0)
                    .roundToInt().coerceIn(0, 1000),
            )

        /** Contexto do motor para a partida agendada. */
        internal fun contextOf(
            match: ScheduledMatch,
            aggregateBefore: AggregateScoreBeforeMatch =
                AggregateScoreBeforeMatch.NONE,
        ): MatchContext = MatchContext(
            requiresWinner = requiresWinner(match),
            extraTimeMinutes = extraTimeMinutes(match),
            importance = if (match.stage == MatchStage.PLAYOFF) 75 else 50,
            aggregateBefore = aggregateBefore,
        )

        /**
         * Pênaltis só onde o formato decide: jogo único de playoff ou jogo
         * de volta. Ida empatada é empate legítimo e não gera vencedor.
         * Na volta, quem decide é o agregado (ver [contextOf]): volta
         * decisiva que empata o agregado também vai aos pênaltis.
         */
        internal fun requiresWinner(match: ScheduledMatch): Boolean {
            val legs = knockoutLegs(match) ?: return false
            return when (legs) {
                KnockoutLegs.SINGLE_MATCH -> true
                KnockoutLegs.TWO_LEGS -> match.leg == 2
            }
        }

        /**
         * Prorrogação de 30 minutos no jogo único de mata-mata. No jogo
         * de volta de dois jogos, empate no agregado vai direto aos
         * pênaltis (preenchimento de lacuna decidido para a MLS até a
         * regra oficial sair; vale igual para os demais formatos).
         */
        internal fun extraTimeMinutes(match: ScheduledMatch): Int =
            if (knockoutLegs(match) == KnockoutLegs.SINGLE_MATCH) 30 else 0

        private fun knockoutLegs(match: ScheduledMatch): KnockoutLegs? {
            if (match.stage != MatchStage.PLAYOFF) return null
            val definition = CompetitionDefinitions.byId(match.competitionId)
                ?: return if (match.leg == 2) KnockoutLegs.TWO_LEGS else null
            val playoff = definition.playoffFormat ?: return null
            val round = playoff.rounds.getOrNull(match.round - 1) ?: return null
            return round.format.legs
        }

        /**
         * Abre a sessão assistida da partida do usuário com o mesmo
         * contexto e a mesma entrada que o caminho agregado usaria.
         * Ajustes em tempo real entram por [AssistedMatchSession.apply];
         * pausar/velocidade são apresentação e não tocam o motor.
         */
        fun assistedSession(
            match: ScheduledMatch,
            home: TeamMatchInput,
            away: TeamMatchInput,
            rng: RngStream,
            aggregateBefore: AggregateScoreBeforeMatch =
                AggregateScoreBeforeMatch.NONE,
        ): AssistedMatchSession = AssistedMatchSession.start(
            input = MatchInput(
                home = home,
                away = away,
                context = contextOf(match, aggregateBefore),
            ),
            rng = rng,
        )

        /**
         * Encerra a sessão assistida entregando o mesmo [MatchOutcome] e
         * o mesmo detalhe por jogador que a progressão já consome no
         * caminho agregado — consequência única, sem caminho paralelo.
         */
        fun finishAssisted(
            match: ScheduledMatch,
            session: AssistedMatchSession,
        ): ProvidedMatchResult {
            val detail = session.finish()
            return ProvidedMatchResult(
                outcome = outcomeOf(match, detail),
                detail = detail,
            )
        }

        /**
         * Monta os times do mundo a partir da base imutável e do estado
         * de carreira. Clube sem 11 jogadores disponíveis é erro de dado
         * e aparece aqui, nunca vira time inventado em silêncio.
         */
        fun fromWorld(
            world: SeasonWorldState,
            playerBases: Map<com.kaiser.promanager.core.model.PlayerId, PlayerBase>,
            presets: Map<String, TacticalPreset> = TacticalPresets.ALL
                .associateBy { it.id },
            cohesionByClub: Map<ClubId, Int> = emptyMap(),
        ): MatchEngineResultProvider {
            val inputs = LinkedHashMap<ClubId, TeamMatchInput>()
            for ((clubId, clubState) in world.career.clubs) {
                val squad = world.career.players.values
                    .filter { it.clubId == clubId }
                    .mapNotNull { state ->
                        val registeredBase = world.career.generatedPlayers[state.playerId]
                            ?: playerBases[state.playerId]
                            ?: return@mapNotNull null
                        val base = state.currentAttributes?.let { attributes ->
                            registeredBase.copy(attributes = attributes)
                        } ?: registeredBase
                        PlayerMatchInput(
                            base = base,
                            state = state,
                            assignedPosition = base.primaryPosition,
                        )
                    }
                    .filter { it.isAvailable }
                if (squad.size < 11) continue
                val preset = presets[clubState.tacticalPresetId]
                    ?: TacticalPresets.BALANCED
                inputs[clubId] = selectTeam(
                    clubId = clubId,
                    preset = preset,
                    squad = squad,
                    cohesion = cohesionByClub[clubId] ?: clubState.cohesion,
                )
            }
            return MatchEngineResultProvider(inputs)
        }

        /**
         * Escalação por função: preenche as vagas da formação com o
         * melhor encaixe disponível (posição primária > secundária >
         * mesma linha), banco com os próximos melhores incluindo goleiro.
         */
        fun selectTeam(
            clubId: ClubId,
            preset: TacticalPreset,
            squad: List<PlayerMatchInput>,
            cohesion: Int = 50,
        ): TeamMatchInput {
            val available = squad.filter { it.isAvailable }.toMutableList()
            require(available.size >= 11) {
                "selectTeam: clube ${clubId.value} com ${available.size} disponíveis"
            }
            val slots = formationSlots(preset.formation)
            val starters = mutableListOf<PlayerMatchInput>()
            for (slot in slots) {
                val chosen = available.maxWithOrNull(
                    compareBy<PlayerMatchInput>(
                        { fitScore(it, slot) },
                        { it.state.currentOverall },
                    ),
                ) ?: error("selectTeam: sem jogador para a vaga $slot")
                available.remove(chosen)
                starters += chosen.copy(assignedPosition = slot)
            }
            val bench = available
                .sortedWith(
                    compareByDescending<PlayerMatchInput> {
                        it.assignedPosition == Position.GK
                    }.thenByDescending { it.state.currentOverall },
                )
                .take(9)
            return TeamMatchInput(
                clubId = clubId,
                preset = preset,
                starters = starters,
                bench = bench,
                cohesion = cohesion,
            )
        }

        private fun fitScore(player: PlayerMatchInput, slot: Position): Int =
            when {
                player.base.primaryPosition == slot -> 100
                slot in player.base.secondaryPositions -> 80
                player.base.primaryPosition.line == slot.line -> 55
                slot.line == com.kaiser.promanager.core.model.PositionLine.GOALKEEPER ||
                    player.base.primaryPosition.line ==
                    com.kaiser.promanager.core.model.PositionLine.GOALKEEPER -> -100
                else -> 25
            }

        /** Vagas por formação conhecida; desconhecida cai no 4-3-3. */
        private fun formationSlots(formation: String): List<Position> =
            when (formation) {
                "4-4-2" -> listOf(
                    Position.GK,
                    Position.RB, Position.CB, Position.CB, Position.LB,
                    Position.RM, Position.CM, Position.CM, Position.LM,
                    Position.ST, Position.ST,
                )

                "4-2-3-1" -> listOf(
                    Position.GK,
                    Position.RB, Position.CB, Position.CB, Position.LB,
                    Position.DM, Position.DM,
                    Position.RW, Position.AM, Position.LW,
                    Position.ST,
                )

                "5-3-2" -> listOf(
                    Position.GK,
                    Position.RWB, Position.CB, Position.CB, Position.CB, Position.LWB,
                    Position.CM, Position.CM, Position.CM,
                    Position.ST, Position.ST,
                )

                else -> listOf(
                    Position.GK,
                    Position.RB, Position.CB, Position.CB, Position.LB,
                    Position.CM, Position.CM, Position.CM,
                    Position.RW, Position.ST, Position.LW,
                )
            }
    }
}

/**
 * Provedor do mundo vivo: monta os dois times a partir do estado de
 * carreira no momento do jogo — elenco atual (mercado já aplicado),
 * lesão e suspensão da competição bloqueando escalação, fadiga/forma/
 * moral correntes, preset e entrosamento do clube. É este provedor que
 * a entrega completa usa; o de times fixos serve ao harness sintético.
 */
class WorldMatchEngineResultProvider(
    private val playerBases: Map<com.kaiser.promanager.core.model.PlayerId, PlayerBase>,
    private val presets: Map<String, TacticalPreset> = TacticalPresets.ALL
        .associateBy { it.id },
) : MatchResultProvider {

    override fun result(match: ScheduledMatch, rng: RngStream): MatchOutcome =
        detailedResult(
            match, career = null, rng = rng,
            aggregateBefore = AggregateScoreBeforeMatch.NONE,
        ).outcome

    override fun detailedResult(
        match: ScheduledMatch,
        career: CareerState?,
        rng: RngStream,
        aggregateBefore: AggregateScoreBeforeMatch,
    ): ProvidedMatchResult {
        val currentCareer = requireNotNull(career) {
            "WorldMatchEngineResultProvider exige a carreira para montar os times"
        }
        val home = teamFromCareer(currentCareer, match, match.homeClubId)
        val away = teamFromCareer(currentCareer, match, match.awayClubId)
        val detail = MatchEngineResultProvider.simulate(
            match, home, away, rng, aggregateBefore,
        )
        return ProvidedMatchResult(
            outcome = MatchEngineResultProvider.outcomeOf(match, detail),
            detail = detail,
        )
    }

    private fun teamFromCareer(
        career: CareerState,
        match: ScheduledMatch,
        clubId: ClubId,
    ): TeamMatchInput {
        // Escalação escolhida (ou do auxiliar) alimenta o motor; lesão e
        // suspensão desta competição reparam de última hora sem inventar
        // jogador. Preset customizado fora dos de fábrica continua valendo
        // pelo mapa recebido.
        val preset = presets[
            career.clubs[clubId]?.tacticalPresetId
        ]
        val lineup = when (
            val result = TacticsEngine.ensureForMatch(
                career,
                playerBases,
                clubId,
                match.competitionId,
            )
        ) {
            is MatchLineupResult.Success -> result.lineup
            is MatchLineupResult.Failure -> error(
                "WorldMatchEngineResultProvider: ${result.error.message} " +
                    "para o jogo ${match.id} (erro de estado, nunca time inventado)",
            )
        }
        return if (preset == null || preset == lineup.team.preset) {
            lineup.team
        } else {
            lineup.team.copy(preset = preset)
        }
    }
}
