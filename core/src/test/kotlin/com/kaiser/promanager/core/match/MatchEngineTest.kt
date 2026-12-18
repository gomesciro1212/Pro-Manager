package com.kaiser.promanager.core.match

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
import com.kaiser.promanager.core.rng.DeterministicRng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchEngineTest {

    private fun team(
        clubId: Long,
        rating: Int = 75,
        preset: TacticalPreset = TacticalPresets.BALANCED,
        fitness: Int = 92,
        form: Int = 55,
        cohesion: Int = 55,
    ): TeamMatchInput {
        val slots = listOf(
            Position.GK,
            Position.RB, Position.CB, Position.CB, Position.LB,
            Position.CM, Position.CM, Position.CM,
            Position.RW, Position.ST, Position.LW,
            Position.GK, Position.CB, Position.LB,
            Position.CM, Position.AM, Position.ST, Position.RW,
        )
        val players = slots.mapIndexed { index, position ->
            val playerId = PlayerId(clubId * 100L + index + 1L)
            val level = (rating + (index % 5) - 2).coerceIn(40, 97)
            PlayerMatchInput(
                base = PlayerBase(
                    id = playerId,
                    name = "Jogador ${playerId.value}",
                    age = 23 + index % 10,
                    nationalityCode = "BRA",
                    clubId = ClubId(clubId),
                    primaryPosition = position,
                    overall = level,
                    potential = level,
                    marketValueEur = 1_000_000L,
                    weeklyWageEur = 10_000L,
                    attributes = PlayerAttributes(
                        technical = com.kaiser.promanager.core.model.TechnicalAttributes(
                            finishing = level, passing = level,
                            dribbling = level, tackling = level,
                            heading = level, crossing = level,
                            technique = level,
                        ),
                        physical = PhysicalAttributes(
                            pace = level, stamina = level,
                            strength = level, agility = level,
                            jumping = level,
                        ),
                        mental = MentalAttributes(
                            vision = level, positioning = level,
                            composure = level, workRate = level,
                            leadership = level, decisionMaking = level,
                        ),
                        goalkeeper = if (position == Position.GK) {
                            GoalkeeperAttributes(
                                reflexes = level, handling = level,
                                aerialReach = level, oneOnOne = level,
                                distribution = level,
                            )
                        } else {
                            null
                        },
                    ),
                ),
                state = PlayerCareerState(
                    playerId = playerId,
                    clubId = ClubId(clubId),
                    currentOverall = level,
                    currentPotential = level,
                    fitness = fitness,
                    morale = 55,
                    form = form,
                ),
                assignedPosition = position,
            )
        }
        return TeamMatchInput(
            clubId = ClubId(clubId),
            preset = preset,
            starters = players.take(11),
            bench = players.drop(11),
            cohesion = cohesion,
        )
    }

    private fun input(
        homePreset: TacticalPreset = TacticalPresets.BALANCED,
        awayPreset: TacticalPreset = TacticalPresets.BALANCED,
        homeRating: Int = 75,
        awayRating: Int = 75,
        requiresWinner: Boolean = false,
        aggregateBefore: AggregateScoreBeforeMatch =
            AggregateScoreBeforeMatch.NONE,
    ): MatchInput = MatchInput(
        home = team(1L, homeRating, homePreset),
        away = team(2L, awayRating, awayPreset),
        context = MatchContext(
            requiresWinner = requiresWinner,
            aggregateBefore = aggregateBefore,
        ),
    )

    private fun detailedSuccess(
        input: MatchInput,
        seed: Long,
        commands: List<MatchCommand> = emptyList(),
    ): MatchResultDetail =
        when (
            val result = MatchEngine.simulateDetailed(
                input,
                DeterministicRng(seed).stream("match"),
                commands,
            )
        ) {
            is MatchSimulationResult.Success -> result.result
            is MatchSimulationResult.Failure ->
                throw AssertionError("detalhado falhou: ${result.errors}")
        }

    @Test
    fun `deterministico evento a evento com a mesma seed`() {
        val matchInput = input(
            homePreset = TacticalPresets.HIGH_PRESS,
            awayPreset = TacticalPresets.COUNTER_ATTACK,
        )
        val first = detailedSuccess(matchInput, seed = 123456L)
        val second = detailedSuccess(matchInput, seed = 123456L)
        assertEquals(first, second)
        val other = detailedSuccess(matchInput, seed = 654321L)
        assertNotEquals(first.events, other.events)
    }

    @Test
    fun `forca por setor e explicavel e cobra encaixe e condicao`() {
        val strong = MatchEngine.strengthOf(team(1L, rating = 84))
        val weak = MatchEngine.strengthOf(team(2L, rating = 66))
        assertTrue(strong.attack > weak.attack + 10.0)
        assertTrue(strong.defence > weak.defence + 10.0)
        assertTrue(strong.goalkeeping > weak.goalkeeping + 10.0)
        assertTrue(strong.explanation.isNotEmpty())

        val tired = MatchEngine.strengthOf(team(1L, rating = 75, fitness = 45, form = 25))
        val fresh = MatchEngine.strengthOf(team(1L, rating = 75, fitness = 100, form = 80))
        assertTrue(fresh.overall > tired.overall + 1.5)

        // Atacante improvisado no gol derruba a força do setor.
        val base = team(1L)
        val improvised = base.copy(
            starters = base.starters.map { player ->
                if (player.assignedPosition == Position.GK) {
                    player.copy(
                        base = player.base.copy(
                            primaryPosition = Position.ST,
                            attributes = player.base.attributes.copy(goalkeeper = null),
                        ),
                    )
                } else {
                    player
                }
            },
        )
        assertTrue(
            MatchEngine.strengthOf(base).goalkeeping >
                MatchEngine.strengthOf(improvised).goalkeeping + 8.0,
        )
    }

    @Test
    fun `estatisticas derivam dos eventos e notas sao limitadas`() {
        val result = detailedSuccess(
            input(TacticalPresets.HIGH_PRESS, TacticalPresets.POSSESSION),
            seed = 98765L,
        )
        val chances = result.events.filterIsInstance<MatchEvent.Chance>()
        assertEquals(result.homeStats.shots + result.awayStats.shots, chances.size)
        assertEquals(
            result.homeGoals,
            chances.count {
                it.side == MatchSide.HOME && it.outcome == ChanceOutcome.GOAL
            },
        )
        assertEquals(
            result.awayGoals,
            chances.count {
                it.side == MatchSide.AWAY && it.outcome == ChanceOutcome.GOAL
            },
        )
        val xgFromEvents = chances.sumOf { it.xg }
        val xgFromStats = result.homeStats.xg + result.awayStats.xg
        assertTrue(kotlin.math.abs(xgFromEvents - xgFromStats) < 0.000001)
        assertTrue(result.events.first() is MatchEvent.KickOff)
        assertTrue(result.events.last() is MatchEvent.FullTime)
        assertTrue(result.playerOutcomes.all { it.rating in 4.0..10.0 })
        assertTrue(result.playerOutcomes.all { it.fitnessAfter in 5..100 })
        val homeMinutes = result.playerOutcomes
            .filter { it.side == MatchSide.HOME }
            .sumOf { it.minutesPlayed }
        // 990 = 11×90; titular lesionado/expulso no minuto 0 é
        // creditado pelo minuto em campo e o substituto joga os 90,
        // então a soma pode passar de 990 em poucos minutos
        // (neste seed, 991 após a recalibração do mando).
        assertTrue("homeMinutes=$homeMinutes", homeMinutes in 850..1001)
    }

    @Test
    fun `comandos validos entram e invalidos sao rejeitados sem sorteio`() {
        val matchInput = input()
        val starter = matchInput.home.starters.first { it.assignedPosition == Position.ST }
        val bench = matchInput.home.bench.first { it.assignedPosition == Position.ST }
        val result = detailedSuccess(
            matchInput,
            seed = 4242L,
            commands = listOf(
                MatchCommand.Substitution(
                    minute = 60,
                    side = MatchSide.HOME,
                    playerOffId = starter.playerId,
                    playerOnId = bench.playerId,
                ),
                MatchCommand.ChangePreset(
                    minute = 70,
                    side = MatchSide.HOME,
                    newPreset = TacticalPresets.HIGH_PRESS,
                ),
            ),
        )
        assertTrue(
            result.events.any {
                it is MatchEvent.SubstitutionMade && !it.forced && it.minute == 60
            },
        )
        assertTrue(result.events.any { it is MatchEvent.PresetChanged })
        assertEquals(TacticalPresets.HIGH_PRESS.id, result.homePresetId)
        val starterOutcome = result.playerOutcomes.first { it.playerId == starter.playerId }
        val benchOutcome = result.playerOutcomes.first { it.playerId == bench.playerId }
        assertTrue(starterOutcome.minutesPlayed <= 60)
        assertTrue(benchOutcome.minutesPlayed in 1..30)

        fun failure(commands: List<MatchCommand>): List<MatchCommandError> =
            when (
                val simulation = MatchEngine.simulateDetailed(
                    matchInput,
                    DeterministicRng(1L).stream("match"),
                    commands,
                )
            ) {
                is MatchSimulationResult.Success ->
                    throw AssertionError("comando inválido foi aceito: $commands")

                is MatchSimulationResult.Failure -> simulation.errors
            }

        assertTrue(
            failure(
                listOf(
                    MatchCommand.ChangePreset(
                        minute = 90,
                        side = MatchSide.HOME,
                        newPreset = TacticalPresets.LOW_BLOCK,
                    ),
                ),
            ).single() is MatchCommandError.InvalidMinute,
        )
        // Quem sai do banco e quem entra é titular: os dois lados estão
        // errados, mas só o de quem entra é invariante antes do sorteio
        // (quem sai pode ter entrado numa forçada); o erro é o do banco.
        assertTrue(
            failure(
                listOf(
                    MatchCommand.Substitution(
                        minute = 60,
                        side = MatchSide.HOME,
                        playerOffId = bench.playerId,
                        playerOnId = starter.playerId,
                    ),
                ),
            ).single() is MatchCommandError.PlayerNotOnBench,
        )
        // Quem sai fora do time não está em campo.
        assertTrue(
            failure(
                listOf(
                    MatchCommand.Substitution(
                        minute = 60,
                        side = MatchSide.HOME,
                        playerOffId = PlayerId(999_999L),
                        playerOnId = bench.playerId,
                    ),
                ),
            ).single() is MatchCommandError.PlayerNotOnPitch,
        )
        val goalkeeper = matchInput.home.starters.first {
            it.assignedPosition == Position.GK
        }
        assertTrue(
            failure(
                listOf(
                    MatchCommand.Substitution(
                        minute = 60,
                        side = MatchSide.HOME,
                        playerOffId = goalkeeper.playerId,
                        playerOnId = bench.playerId,
                    ),
                ),
            ).single() is MatchCommandError.GoalkeeperMustRemain,
        )
        // Seis substituições: a sexta estoura o limite.
        val outfieldStarters = matchInput.home.starters
            .filter { it.assignedPosition != Position.GK }
        val outfieldBench = matchInput.home.bench
            .filter { it.assignedPosition != Position.GK }
        val sixSubs = (0 until 6).map { index ->
            MatchCommand.Substitution(
                minute = 50 + index,
                side = MatchSide.HOME,
                playerOffId = outfieldStarters[index].playerId,
                playerOnId = outfieldBench[index % outfieldBench.size].playerId,
            )
        }
        assertTrue(
            failure(sixSubs).any {
                it is MatchCommandError.SubstitutionLimitReached
            },
        )
    }

    @Test
    fun `preset muda perfil de chances posse e fadiga`() {
        val press = MatchCalibration.simulate(
            input(homePreset = TacticalPresets.HIGH_PRESS),
            matches = 700,
            seed = 111L,
        )
        val lowBlock = MatchCalibration.simulate(
            input(homePreset = TacticalPresets.LOW_BLOCK),
            matches = 700,
            seed = 111L,
        )
        assertTrue(
            "pressão alta deve gerar mais jogo que bloco baixo: " +
                "${press.goalsPerMatch} x ${lowBlock.goalsPerMatch}",
            press.goalsPerMatch > lowBlock.goalsPerMatch + 0.15,
        )
        assertTrue(press.yellowCardsPerMatch > lowBlock.yellowCardsPerMatch)
        // Cautela do já amarelado: vermelhos em faixa sã nos dois times
        // (réplica de disponibilidade: ~0,14/jogo no equilibrado; sem
        // cautela era ~0,30, com 5,7 vermelhos/clube/temporada).
        val balanced = MatchCalibration.simulate(
            input(homePreset = TacticalPresets.BALANCED),
            matches = 700,
            seed = 111L,
        )
        assertTrue(
            "vermelhos/jogo fora da faixa: ${balanced.redCardsPerMatch}",
            balanced.redCardsPerMatch < 0.20,
        )
        assertTrue(press.redCardsPerMatch > balanced.redCardsPerMatch)

        // Fadiga: mesmo time, preset intenso cobra mais carga.
        fun averageFatigue(preset: TacticalPreset): Double {
            var total = 0.0
            var count = 0
            for (seed in 0L until 120L) {
                val result = MatchEngine.simulateAggregate(
                    input(homePreset = preset),
                    DeterministicRng(seed).stream("match"),
                )
                val starters = result.playerOutcomes
                    .filter { it.side == MatchSide.HOME && it.minutesPlayed > 60 }
                total += starters.sumOf { it.fatigueLoad }
                count += starters.size
            }
            return total / count
        }
        assertTrue(
            averageFatigue(TacticalPresets.HIGH_PRESS) >
                averageFatigue(TacticalPresets.LOW_BLOCK) + 4.0,
        )

        // Posse de bola controla a posse; contra-ataque entrega a bola.
        fun averagePossession(preset: TacticalPreset): Double {
            var total = 0.0
            for (seed in 0L until 160L) {
                val result = MatchEngine.simulateAggregate(
                    input(homePreset = preset),
                    DeterministicRng(seed).stream("match"),
                )
                total += result.homeStats.possessionPercent
            }
            return total / 160.0
        }
        assertTrue(
            averagePossession(TacticalPresets.POSSESSION) >
                averagePossession(TacticalPresets.COUNTER_ATTACK) + 4.0,
        )
    }

    @Test
    fun `nenhum preset domina a expectativa entre times iguais`() {
        // Réplica analítica (tools/replica_presets.py) mediu a versão
        // anterior com pressão alta dominando todo confronto e bloco
        // baixo inútil até como azarão; ENGINE_VERSION 4 recalibrou.
        // Aqui a expectativa pré-jogo cobra os limites dessa regra.
        val balanced = MatchEngine.expectation(input())
        for (preset in TacticalPresets.ALL) {
            val home = MatchEngine.expectation(input(homePreset = preset))
            val away = MatchEngine.expectation(input(awayPreset = preset))
            assertTrue(
                "${preset.id} mandante cria demais: ${home.home.expectedGoals}",
                home.home.expectedGoals < balanced.home.expectedGoals * 1.30,
            )
            assertTrue(
                "${preset.id} mandante cria de menos: ${home.home.expectedGoals}",
                home.home.expectedGoals > balanced.home.expectedGoals * 0.72,
            )
            assertTrue(
                "${preset.id} visitante cria demais: ${away.away.expectedGoals}",
                away.away.expectedGoals < balanced.away.expectedGoals * 1.35,
            )
            assertTrue(
                "${preset.id} visitante cria de menos: ${away.away.expectedGoals}",
                away.away.expectedGoals > balanced.away.expectedGoals * 0.70,
            )
        }
        // Bloco baixo protege: contra pressão alta concede menos que o
        // equilibrado concede, sem deixar de criar.
        val pressVsBalanced = MatchEngine.expectation(
            input(homePreset = TacticalPresets.HIGH_PRESS),
        )
        val pressVsLowBlock = MatchEngine.expectation(
            input(
                homePreset = TacticalPresets.HIGH_PRESS,
                awayPreset = TacticalPresets.LOW_BLOCK,
            ),
        )
        assertTrue(
            pressVsLowBlock.home.expectedGoals <
                pressVsBalanced.home.expectedGoals,
        )
        assertTrue(pressVsLowBlock.away.expectedGoals > 0.85)
        // Contra-ataque pune a linha alta da pressão mais que a posse.
        val counterVsPress = MatchEngine.expectation(
            input(
                homePreset = TacticalPresets.COUNTER_ATTACK,
                awayPreset = TacticalPresets.HIGH_PRESS,
            ),
        )
        val possessionVsPress = MatchEngine.expectation(
            input(
                homePreset = TacticalPresets.POSSESSION,
                awayPreset = TacticalPresets.HIGH_PRESS,
            ),
        )
        assertTrue(
            counterVsPress.home.expectedGoals >
                possessionVsPress.home.expectedGoals,
        )
    }

    @Test
    fun `calibracao agregada perto dos alvos e xg coerente`() {
        val report = MatchCalibration.simulate(
            input(),
            matches = 4000,
            seed = 20261217L,
        )
        assertTrue(
            "gols/jogo fora do alvo: ${report.goalsPerMatch}",
            report.goalsPerMatch in 2.35..2.95,
        )
        assertTrue(
            "mando fora do alvo: ${report.homeWinPercent}",
            report.homeWinPercent in 38.0..52.0,
        )
        assertTrue(
            "empate fora do alvo: ${report.drawPercent}",
            report.drawPercent in 18.0..32.0,
        )
        val xgTotal = report.homeXgPerMatch + report.awayXgPerMatch
        assertTrue(
            "xG ($xgTotal) longe dos gols (${report.goalsPerMatch})",
            kotlin.math.abs(xgTotal - report.goalsPerMatch) < 0.30,
        )
        assertTrue(report.renderText().contains("gols/jogo"))
    }

    @Test
    fun `detalhada e agregada tem distribuicoes compativeis`() {
        val aggregate = MatchCalibration.simulate(
            input(TacticalPresets.HIGH_PRESS, TacticalPresets.COUNTER_ATTACK),
            matches = 1500,
            seed = 777L,
            detailed = false,
        )
        val detailed = MatchCalibration.simulate(
            input(TacticalPresets.HIGH_PRESS, TacticalPresets.COUNTER_ATTACK),
            matches = 1500,
            seed = 777L,
            detailed = true,
        )
        assertTrue(
            kotlin.math.abs(aggregate.goalsPerMatch - detailed.goalsPerMatch) < 0.35,
        )
        assertTrue(
            kotlin.math.abs(aggregate.homeWinPercent - detailed.homeWinPercent) < 9.0,
        )
        assertTrue(
            kotlin.math.abs(aggregate.drawPercent - detailed.drawPercent) < 9.0,
        )
    }

    @Test
    fun `time mais forte cria mais e vence mais`() {
        val report = MatchCalibration.simulate(
            input(homeRating = 86, awayRating = 68),
            matches = 900,
            seed = 31337L,
        )
        assertTrue(report.homeXgPerMatch > report.awayXgPerMatch + 0.8)
        assertTrue(report.homeWinPercent > 55.0)
        assertTrue(report.awayWinPercent < 22.0)
    }

    @Test
    fun `mata mata empatado decide nos penaltis`() {
        var found: MatchResultDetail? = null
        for (seed in 0L until 200L) {
            val result = MatchEngine.simulateAggregate(
                input(requiresWinner = true),
                DeterministicRng(seed).stream("match"),
            )
            if (result.homeGoals == result.awayGoals) {
                found = result
                break
            }
        }
        assertNotNull("nenhum empate em 200 seeds", found)
        assertNotNull(found!!.penaltyWinnerSide)
        assertNotNull(found.winnerSide)
        assertTrue(found.homePenaltyGoals != found.awayPenaltyGoals)
    }

    @Test
    fun `volta decisiva que empata o agregado decide nos penaltis`() {
        // Ida 2x0 para o mandante da volta: visitante vencer a volta
        // por exatamente 2 empata o agregado com placar decisivo —
        // sem agregado no contexto, o confronto ficava sem vencedor.
        var found: MatchResultDetail? = null
        for (seed in 0L until 500L) {
            val result = MatchEngine.simulateAggregate(
                input(
                    requiresWinner = true,
                    aggregateBefore = AggregateScoreBeforeMatch(
                        homeGoals = 2,
                        awayGoals = 0,
                    ),
                ),
                DeterministicRng(seed).stream("match"),
            )
            if (result.awayGoals - result.homeGoals == 2) {
                found = result
                break
            }
            // Agregado não empatado nunca gera disputa.
            assertTrue(
                result.homeGoals + 2 == result.awayGoals ||
                    result.penaltyWinnerSide == null,
            )
        }
        assertNotNull("nenhuma volta 0x2/1x3 em 500 seeds", found)
        assertNotNull(found!!.penaltyWinnerSide)
        assertEquals(found.penaltyWinnerSide, found.winnerSide)
        assertEquals(2, found.aggregateBefore.homeGoals)
        assertEquals(0, found.aggregateBefore.awayGoals)
    }

    @Test
    fun `titular nunca sai com zero minutos`() {
        // Titular lesionado/expulso no primeiro tick jogou aquele
        // minuto: started=true com minutesPlayed=0 quebra o contrato
        // de consequências nas pessoas e perde lesão/suspensão.
        for (seed in 0L until 300L) {
            val result = detailedSuccess(input(), seed = seed)
            for (outcome in result.playerOutcomes) {
                assertTrue(
                    "seed $seed: titular com 0 minutos",
                    !outcome.started || outcome.minutesPlayed > 0,
                )
            }
        }
    }
}
