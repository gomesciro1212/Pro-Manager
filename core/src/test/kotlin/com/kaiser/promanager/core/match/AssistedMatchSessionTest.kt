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
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.rng.RngStream
import com.kaiser.promanager.core.season.MatchEngineResultProvider
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistedMatchSessionTest {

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
        requiresWinner: Boolean = false,
        extraTimeMinutes: Int = 0,
    ): MatchInput = MatchInput(
        home = team(1L),
        away = team(2L),
        context = MatchContext(
            requiresWinner = requiresWinner,
            extraTimeMinutes = extraTimeMinutes,
        ),
    )

    private fun session(
        seed: Long,
        matchInput: MatchInput = input(),
    ): AssistedMatchSession = AssistedMatchSession.start(
        matchInput,
        DeterministicRng(seed).stream("match"),
    )

    @Test
    fun `comando preserva prefixo assistido e muda so o futuro`() {
        val session = session(seed = 424242L)
        val before = session.detail
        val result = session.apply(
            MatchCommand.ChangePreset(
                minute = 60,
                side = MatchSide.HOME,
                newPreset = TacticalPresets.HIGH_PRESS,
            ),
        )
        assertTrue(result is AssistedMatchCommandResult.Accepted)
        assertEquals(
            before.events.filter { it.minute < 60 },
            session.detail.events.filter { it.minute < 60 },
        )
        assertTrue(
            session.detail.events.any {
                it is MatchEvent.PresetChanged && it.minute == 60
            },
        )
        assertEquals(TacticalPresets.HIGH_PRESS.id, session.detail.homePresetId)

        // Segundo comando acumulado: prefixo até o minuto dele também
        // é idêntico ao da linha do tempo anterior.
        val beforeSecond = session.detail
        val starter = session.input.home.starters
            .first { it.assignedPosition == Position.ST }
        val bench = session.input.home.bench
            .first { it.assignedPosition == Position.ST }
        val second = session.apply(
            MatchCommand.Substitution(
                minute = 75,
                side = MatchSide.HOME,
                playerOffId = starter.playerId,
                playerOnId = bench.playerId,
            ),
        )
        // O titular pode ter saído por lesão/expulsão antes dos 75; nesse
        // caso a recusa dinâmica é o comportamento certo e o prefixo da
        // sessão continua o anterior.
        when (second) {
            is AssistedMatchCommandResult.Accepted -> assertEquals(
                beforeSecond.events.filter { it.minute < 75 },
                session.detail.events.filter { it.minute < 75 },
            )

            is AssistedMatchCommandResult.Rejected ->
                assertSame(beforeSecond, session.detail)
        }
    }

    @Test
    fun `mesma sessao re-simulada produz o mesmo resultado`() {
        val session = session(seed = 777L)
        session.apply(
            MatchCommand.ChangePreset(
                minute = 55,
                side = MatchSide.AWAY,
                newPreset = TacticalPresets.COUNTER_ATTACK,
            ),
        )
        assertEquals(session.detail, session.resimulate())

        // Sessão nova do mesmo snapshot + mesmos comandos = mesmo detalhe.
        val replay = AssistedMatchSession.start(
            session.input,
            session.streamName,
            session.rngSnapshot,
        )
        for (command in session.commands) {
            assertTrue(
                replay.apply(command) is AssistedMatchCommandResult.Accepted,
            )
        }
        assertEquals(session.detail, replay.detail)
        assertEquals(session.commands, replay.commands)
    }

    @Test
    fun `comando invalido nao muta a sessao`() {
        val session = session(seed = 99L)
        val detailBefore = session.detail
        val starter = session.input.home.starters
            .first { it.assignedPosition == Position.ST }
        val bench = session.input.home.bench
            .first { it.assignedPosition == Position.ST }

        // Quem entra é titular: inválido invariante.
        val rejected = session.apply(
            MatchCommand.Substitution(
                minute = 60,
                side = MatchSide.HOME,
                playerOffId = bench.playerId,
                playerOnId = starter.playerId,
            ),
        )
        assertTrue(rejected is AssistedMatchCommandResult.Rejected)
        assertSame(detailBefore, session.detail)
        assertTrue(session.commands.isEmpty())

        // Comando no passado depois de um aceito: também não muta.
        session.apply(
            MatchCommand.ChangePreset(
                minute = 60,
                side = MatchSide.HOME,
                newPreset = TacticalPresets.POSSESSION,
            ),
        )
        val afterAccepted = session.detail
        val past = session.apply(
            MatchCommand.ChangePreset(
                minute = 50,
                side = MatchSide.HOME,
                newPreset = TacticalPresets.LOW_BLOCK,
            ),
        )
        assertTrue(past is AssistedMatchCommandResult.Rejected)
        assertTrue(
            (past as AssistedMatchCommandResult.Rejected).errors
                .single() is MatchCommandError.InvalidMinute,
        )
        assertSame(afterAccepted, session.detail)
        assertEquals(1, session.commands.size)
    }

    @Test
    fun `sem comando o detalhe iguala o caminho agregado`() {
        val matchInput = input(requiresWinner = true)
        val session = session(seed = 20261217L, matchInput = matchInput)
        val aggregate = MatchEngine.simulateAggregate(
            matchInput,
            RngStream.restore(session.streamName, session.rngSnapshot),
        )
        assertEquals(aggregate, session.finish().copy(events = emptyList()))
    }

    @Test
    fun `prorrogacao e penaltis dentro da mesma sessao`() {
        val matchInput = input(requiresWinner = true, extraTimeMinutes = 30)
        var found: AssistedMatchSession? = null
        for (seed in 0L until 300L) {
            val candidate = session(seed = seed, matchInput = matchInput)
            if (candidate.detail.extraTimePlayed) {
                found = candidate
                break
            }
        }
        assertNotNull("nenhuma prorrogação em 300 seeds", found)
        val detail = found!!.detail
        assertEquals(120, detail.endMinute)
        assertTrue(
            detail.events.last().let {
                it is MatchEvent.FullTime && it.minute == 120
            },
        )
        if (detail.homeGoals == detail.awayGoals) {
            assertNotNull(detail.penaltyWinnerSide)
            assertTrue(detail.homePenaltyGoals != detail.awayPenaltyGoals)
        }
        val homeMinutes = detail.playerOutcomes
            .filter { it.side == MatchSide.HOME }
            .sumOf { it.minutesPlayed }
        assertTrue("minutos com prorrogação: $homeMinutes", homeMinutes > 990)

        // Ajuste durante a prorrogação preserva o prefixo até ele.
        val before = found.detail
        val result = found.apply(
            MatchCommand.ChangePreset(
                minute = 100,
                side = MatchSide.HOME,
                newPreset = TacticalPresets.HIGH_PRESS,
            ),
        )
        assertTrue(result is AssistedMatchCommandResult.Accepted)
        assertEquals(
            before.events.filter { it.minute < 100 },
            found.detail.events.filter { it.minute < 100 },
        )
    }

    @Test
    fun `comando de prorrogacao sem prorrogacao e recusado sem mutar`() {
        val matchInput = input(requiresWinner = true, extraTimeMinutes = 30)
        var found: AssistedMatchSession? = null
        for (seed in 0L until 300L) {
            val candidate = session(seed = seed, matchInput = matchInput)
            if (!candidate.detail.extraTimePlayed) {
                found = candidate
                break
            }
        }
        assertNotNull(found)
        val before = found!!.detail
        val result = found.apply(
            MatchCommand.ChangePreset(
                minute = 100,
                side = MatchSide.HOME,
                newPreset = TacticalPresets.HIGH_PRESS,
            ),
        )
        assertTrue(result is AssistedMatchCommandResult.Rejected)
        assertSame(before, found.detail)
        assertTrue(found.commands.isEmpty())
    }

    @Test
    fun `penaltis sem prorrogacao decidem no empate`() {
        val matchInput = input(requiresWinner = true)
        var found: MatchResultDetail? = null
        for (seed in 0L until 300L) {
            val detail = session(seed = seed, matchInput = matchInput).detail
            if (detail.homeGoals == detail.awayGoals) {
                found = detail
                break
            }
        }
        assertNotNull("nenhum empate em 300 seeds", found)
        assertEquals(90, found!!.endMinute)
        assertTrue(!found.extraTimePlayed)
        assertNotNull(found.penaltyWinnerSide)
        assertTrue(found.homePenaltyGoals != found.awayPenaltyGoals)
    }

    @Test
    fun `substituir quem ja saiu por lesao ou expulsao e recusado`() {
        var checked = false
        for (seed in 0L until 400L) {
            val session = session(seed = seed)
            val gone = session.detail.events.firstOrNull { event ->
                event.minute < 55 && when (event) {
                    is MatchEvent.Injury -> event.side == MatchSide.HOME
                    is MatchEvent.RedCard -> event.side == MatchSide.HOME
                    else -> false
                }
            } ?: continue
            val goneId = when (gone) {
                is MatchEvent.Injury -> gone.playerId
                is MatchEvent.RedCard -> gone.playerId
                else -> continue
            }
            val goneInput = session.input.home.player(goneId) ?: continue
            val enteredForced = session.detail.events
                .filterIsInstance<MatchEvent.SubstitutionMade>()
                .filter { it.minute < 60 }
                .map { it.playerOnId }
                .toSet()
            val bench = session.input.home.bench.firstOrNull { candidate ->
                candidate.playerId !in enteredForced &&
                    (candidate.assignedPosition == Position.GK) ==
                    (goneInput.assignedPosition == Position.GK)
            } ?: continue
            val before = session.detail
            val result = session.apply(
                MatchCommand.Substitution(
                    minute = 60,
                    side = MatchSide.HOME,
                    playerOffId = goneId,
                    playerOnId = bench.playerId,
                ),
            )
            assertTrue(result is AssistedMatchCommandResult.Rejected)
            assertTrue(
                (result as AssistedMatchCommandResult.Rejected).errors
                    .single() is MatchCommandError.PlayerNotOnPitch,
            )
            assertSame(before, session.detail)
            checked = true
            break
        }
        assertTrue("nenhum caso de lesão/expulsão encontrado", checked)
    }

    @Test
    fun `encerrar sessao entrega o mesmo outcome do caminho agregado`() {
        val matchInput = input()
        val match = ScheduledMatch(
            id = "teste:assistida",
            competitionId = CompetitionId(1L),
            seasonYear = 2026,
            stage = MatchStage.LEAGUE,
            round = 1,
            date = GameDate(2026, 8, 15),
            homeClubId = matchInput.home.clubId,
            awayClubId = matchInput.away.clubId,
        )
        val rng = DeterministicRng(31337L).stream("match")
        val session = MatchEngineResultProvider.assistedSession(
            match, matchInput.home, matchInput.away, rng,
        )
        val provided = MatchEngineResultProvider.finishAssisted(match, session)
        val aggregateOutcome = MatchEngineResultProvider(
            mapOf(
                matchInput.home.clubId to matchInput.home,
                matchInput.away.clubId to matchInput.away,
            ),
        ).result(
            match,
            RngStream.restore(session.streamName, session.rngSnapshot),
        )
        assertEquals(aggregateOutcome, provided.outcome)
        assertEquals(session.detail, provided.detail)
    }
}
