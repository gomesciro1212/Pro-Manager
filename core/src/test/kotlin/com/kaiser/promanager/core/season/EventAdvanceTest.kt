package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.BoardObjective
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.BoardObjectiveMetric
import com.kaiser.promanager.core.model.BoardState
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubEmploymentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.InboxMessage
import com.kaiser.promanager.core.model.InboxState
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.JobObjective
import com.kaiser.promanager.core.model.JobOffer
import com.kaiser.promanager.core.model.ManagementState
import com.kaiser.promanager.core.model.ManagerMarketState
import com.kaiser.promanager.core.model.MarketState
import com.kaiser.promanager.core.model.MessageDecision
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessageDecisionOption
import com.kaiser.promanager.core.model.MessageEffect
import com.kaiser.promanager.core.model.MessageEffectKind
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.rng.RngStateSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Avanço por eventos (item 26): parada planejada por tipo de evento,
 * não-parada em dia vazio, parada emergente sem passar de decisão e
 * equivalência dia a dia × salto direto (determinismo/save intactos).
 *
 * Mundo mínimo sintético: clube do usuário 1, rival 2, sem sistemas
 * pesados ligados — o planejador lê estado, não motor.
 */
class EventAdvanceTest {

    private val userClub = ClubId(1L)
    private val rivalClub = ClubId(2L)
    private val competitionId = CompetitionId(10L)

    private fun world(
        date: GameDate,
        matches: List<ScheduledMatch> = emptyList(),
        career: CareerState = career(),
    ): SeasonWorldState = SeasonWorldState(
        career = career,
        currentDate = date,
        competitions = if (matches.isEmpty()) {
            emptyMap()
        } else {
            mapOf(
                competitionId to CompetitionSeasonState(
                    competitionId = competitionId,
                    seasonYear = 2027,
                    clubIds = listOf(userClub, rivalClub),
                    matches = matches,
                ),
            )
        },
        leagueMemberships = emptyMap(),
    )

    private fun career(
        players: Map<PlayerId, PlayerCareerState> = emptyMap(),
        market: MarketState = MarketState(),
        management: ManagementState = ManagementState(),
        currentClubId: ClubId? = userClub,
    ): CareerState = CareerState(
        careerId = "teste-eventos",
        managerName = "Kaiser",
        currentClubId = currentClubId,
        seasonYear = 2027,
        currentDayIndex = 0,
        players = players,
        clubs = mapOf(
            userClub to ClubCareerState(clubId = userClub, balanceEur = 1_000_000L),
            rivalClub to ClubCareerState(clubId = rivalClub, balanceEur = 1_000_000L),
        ),
        rng = RngStateSnapshot(seed = 20261219L),
        market = market,
        management = management,
    )

    private fun userMatch(date: GameDate): ScheduledMatch = ScheduledMatch(
        id = "teste:2027:LEAGUE:1:1-2:1",
        competitionId = competitionId,
        seasonYear = 2027,
        stage = MatchStage.LEAGUE,
        round = 1,
        date = date,
        homeClubId = userClub,
        awayClubId = rivalClub,
    )

    private val provider = MatchResultProvider { _, _ ->
        MatchOutcome(homeGoals = 1, awayGoals = 0)
    }

    // ------------------------------------------------------ planejadas

    @Test
    fun `para no dia do jogo do usuario antes da segunda de treino`() {
        // Quarta 2026-08-05; jogo sábado 08, segunda de treino dia 10.
        val stop = EventAdvancePlanner.plannedStop(
            world(GameDate(2026, 8, 5), matches = listOf(userMatch(GameDate(2026, 8, 8)))),
        )
        assertEquals(GameDate(2026, 8, 8), stop.date)
        assertEquals(listOf(AdvanceStopKind.USER_MATCH), stop.kinds)
        assertTrue(stop.opensUserMatch)
    }

    @Test
    fun `segunda de treino e a parada quando nao ha evento antes`() {
        // Quarta 2026-10-07, sem jogo: dias vazios 08-11 não param;
        // a parada é a segunda 12 (relatório + plano da semana).
        val stop = EventAdvancePlanner.plannedStop(world(GameDate(2026, 10, 7)))
        assertEquals(GameDate(2026, 10, 12), stop.date)
        assertEquals(listOf(AdvanceStopKind.TRAINING_WEEK), stop.kinds)
    }

    @Test
    fun `nao para em dia vazio nem na segunda corrente`() {
        // Segunda 2026-10-05: a próxima segunda é dia 12, não hoje.
        val stop = EventAdvancePlanner.plannedStop(world(GameDate(2026, 10, 5)))
        assertEquals(GameDate(2026, 10, 12), stop.date)
    }

    @Test
    fun `para na abertura da janela de verao e de janeiro`() {
        // Terça 2026-06-30 -> abertura 1º/jul (antes da segunda 06/jul).
        val summer = EventAdvancePlanner.plannedStop(world(GameDate(2026, 6, 30)))
        assertEquals(GameDate(2026, 7, 1), summer.date)
        assertEquals(listOf(AdvanceStopKind.TRANSFER_WINDOW_OPEN), summer.kinds)
        // Quarta 2026-12-30 -> abertura 1º/jan/2027 (segunda seria 04/jan).
        val january = EventAdvancePlanner.plannedStop(world(GameDate(2026, 12, 30)))
        assertEquals(GameDate(2027, 1, 1), january.date)
        assertEquals(listOf(AdvanceStopKind.TRANSFER_WINDOW_OPEN), january.kinds)
    }

    @Test
    fun `para no ultimo dia da janela`() {
        // Segunda 2026-08-31 é dia de treino corrente; último dia da
        // janela de verão é terça 1º/set, antes da segunda 07/set.
        val stop = EventAdvancePlanner.plannedStop(world(GameDate(2026, 8, 31)))
        assertEquals(GameDate(2026, 9, 1), stop.date)
        assertEquals(listOf(AdvanceStopKind.TRANSFER_WINDOW_CLOSE), stop.kinds)
    }

    @Test
    fun `para no prazo de decisao pendente`() {
        val today = GameDate(2026, 10, 7)
        val deadline = GameDate(2026, 10, 9)
        val message = InboxMessage(
            sourceKey = "decisao:teste",
            sourceKind = MessageSourceKind.DECISION,
            title = "Decisão",
            body = "Corpo",
            createdEpochDay = today.epochDay,
            expiresEpochDay = deadline.epochDay,
            decision = MessageDecision(
                kind = MessageDecisionKind.PRESS_RESPONSE,
                options = listOf(
                    MessageDecisionOption(
                        id = "a", label = "A",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                delta = 1, clubId = userClub,
                            ),
                        ),
                    ),
                    MessageDecisionOption(
                        id = "b", label = "B",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                delta = -1, clubId = userClub,
                            ),
                        ),
                    ),
                ),
                expiresEpochDay = deadline.epochDay,
            ),
        )
        val stop = EventAdvancePlanner.plannedStop(
            world(
                today,
                career = career(
                    management = ManagementState(
                        inbox = InboxState(messages = listOf(message)),
                    ),
                ),
            ),
        )
        assertEquals(deadline, stop.date)
        assertEquals(listOf(AdvanceStopKind.DECISION_DEADLINE), stop.kinds)
    }

    @Test
    fun `prazo vencendo hoje nao e parada planejada`() {
        val today = GameDate(2026, 10, 7)
        val message = InboxMessage(
            sourceKey = "decisao:hoje",
            sourceKind = MessageSourceKind.DECISION,
            title = "Decisão",
            body = "Corpo",
            createdEpochDay = today.epochDay - 2,
            expiresEpochDay = today.epochDay,
            decision = MessageDecision(
                kind = MessageDecisionKind.PRESS_RESPONSE,
                options = listOf(
                    MessageDecisionOption(
                        id = "a", label = "A",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                delta = 1, clubId = userClub,
                            ),
                        ),
                    ),
                    MessageDecisionOption(
                        id = "b", label = "B",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                delta = -1, clubId = userClub,
                            ),
                        ),
                    ),
                ),
                expiresEpochDay = today.epochDay,
            ),
        )
        val stop = EventAdvancePlanner.plannedStop(
            world(
                today,
                career = career(
                    management = ManagementState(
                        inbox = InboxState(messages = listOf(message)),
                    ),
                ),
            ),
        )
        // Segue para a segunda de treino: clicar Avançar no dia do
        // prazo é a escolha de deixar expirar.
        assertEquals(GameDate(2026, 10, 12), stop.date)
    }

    @Test
    fun `para no prazo de proposta de emprego`() {
        val today = GameDate(2026, 10, 7)
        val deadline = GameDate(2026, 10, 10)
        val market = ManagerMarketState(
            userManagerId = "kaiser",
            clubs = listOf(
                ClubEmploymentState(
                    clubId = userClub, clubName = "Clube do usuário",
                    clubReputation = 60, managerId = "kaiser",
                ),
                ClubEmploymentState(
                    clubId = rivalClub, clubName = "Rival",
                    clubReputation = 70, managerId = null,
                    vacancySinceEpochDay = today.epochDay,
                ),
            ),
            userOffers = listOf(
                JobOffer(
                    id = "oferta-1",
                    clubId = rivalClub,
                    clubName = "Rival",
                    offeredEpochDay = today.epochDay,
                    expiresEpochDay = deadline.epochDay,
                    weeklySalaryEur = 50_000L,
                    contractYears = 2,
                    objective = JobObjective.TOP_HALF,
                    objectiveSummary = "Terminar na metade de cima",
                    clubReputation = 70,
                ),
            ),
            userClubId = userClub,
        )
        val stop = EventAdvancePlanner.plannedStop(
            world(
                today,
                career = career(
                    management = ManagementState(managerMarket = market),
                ),
            ),
        )
        assertEquals(deadline, stop.date)
        assertEquals(listOf(AdvanceStopKind.JOB_OFFER_DEADLINE), stop.kinds)
    }

    @Test
    fun `para no prazo de negociacao aguardando o usuario e ignora a que aguarda o outro lado`() {
        val today = GameDate(2026, 10, 7)
        val deadline = GameDate(2026, 10, 9)
        fun negotiation(id: Long, lastOfferFrom: ClubId) = NegotiationState(
            id = id,
            kind = NegotiationKind.TRANSFER,
            playerId = PlayerId(99L),
            buyerClubId = rivalClub,
            sellerClubId = userClub,
            status = NegotiationStatus.OPEN,
            terms = NegotiationTerms(feeEur = 1_000_000L, upfrontEur = 1_000_000L),
            openedEpochDay = today.epochDay,
            expiresEpochDay = deadline.epochDay,
            lastOfferFromClubId = lastOfferFrom,
        )
        // Proposta do rival pelo jogador do usuário: aguarda o usuário.
        val awaiting = EventAdvancePlanner.plannedStop(
            world(
                today,
                career = career(
                    market = MarketState(
                        negotiations = listOf(negotiation(1L, rivalClub)),
                    ),
                ),
            ),
        )
        assertEquals(deadline, awaiting.date)
        assertEquals(listOf(AdvanceStopKind.NEGOTIATION_DEADLINE), awaiting.kinds)
        // Última proposta do usuário: aguarda o rival, não para.
        val waitingOther = EventAdvancePlanner.plannedStop(
            world(
                today,
                career = career(
                    market = MarketState(
                        negotiations = listOf(negotiation(1L, userClub)),
                    ),
                ),
            ),
        )
        assertEquals(GameDate(2026, 10, 12), waitingOther.date)
    }

    @Test
    fun `para no prazo de objetivo da diretoria em curso`() {
        val today = GameDate(2026, 10, 7)
        val deadline = GameDate(2026, 10, 11)
        val board = BoardState(
            clubId = userClub,
            seasonYear = 2027,
            objectives = listOf(
                BoardObjective(
                    id = "board-obj:1:2027:league_position",
                    kind = BoardObjectiveKind.LEAGUE_POSITION,
                    metric = BoardObjectiveMetric.LEAGUE_POSITION,
                    title = "Terminar entre os 4 primeiros",
                    targetValue = 4L,
                    stretchValue = 2L,
                    weight = 50,
                    seasonYear = 2027,
                    createdEpochDay = today.epochDay - 60,
                    deadlineEpochDay = deadline.epochDay,
                ),
            ),
        )
        val stop = EventAdvancePlanner.plannedStop(
            world(
                today,
                career = career(
                    management = ManagementState(boards = mapOf(userClub to board)),
                ),
            ),
        )
        assertEquals(deadline, stop.date)
        assertEquals(
            listOf(AdvanceStopKind.BOARD_OBJECTIVE_DEADLINE), stop.kinds,
        )
    }

    @Test
    fun `para no retorno previsto de lesao relevante e ignora lesao leve de reserva`() {
        val today = GameDate(2026, 10, 7)
        fun injured(role: SquadRole, days: Int) = PlayerCareerState(
            playerId = PlayerId(7L),
            clubId = userClub,
            currentOverall = 80,
            currentPotential = 82,
            injury = InjuryState(
                type = "lesão muscular",
                daysRemaining = days,
                occurredEpochDay = today.epochDay - 5,
            ),
            squadRole = role,
        )
        // Titular volta em 3 dias (sábado 10), antes da segunda 12.
        val relevant = EventAdvancePlanner.plannedStop(
            world(
                today,
                career = career(
                    players = mapOf(
                        PlayerId(7L) to injured(SquadRole.FIRST_TEAM, 3),
                    ),
                ),
            ),
        )
        assertEquals(GameDate(2026, 10, 10), relevant.date)
        assertEquals(listOf(AdvanceStopKind.INJURY_RETURN), relevant.kinds)
        // Reserva com 3 dias: não é parada.
        val light = EventAdvancePlanner.plannedStop(
            world(
                today,
                career = career(
                    players = mapOf(
                        PlayerId(7L) to injured(SquadRole.BACKUP, 3),
                    ),
                ),
            ),
        )
        assertEquals(GameDate(2026, 10, 12), light.date)
    }

    @Test
    fun `motivos do mesmo dia se acumulam em ordem deterministica`() {
        // Jogo na segunda de treino 2026-08-10: os dois motivos.
        val stop = EventAdvancePlanner.plannedStop(
            world(
                GameDate(2026, 8, 5),
                matches = listOf(userMatch(GameDate(2026, 8, 10))),
            ),
        )
        assertEquals(GameDate(2026, 8, 10), stop.date)
        assertEquals(
            listOf(AdvanceStopKind.USER_MATCH, AdvanceStopKind.TRAINING_WEEK),
            stop.kinds,
        )
    }

    @Test
    fun `jogo hoje e disputado no avanco de amanha`() {
        val stop = EventAdvancePlanner.plannedStop(
            world(
                GameDate(2026, 8, 8),
                matches = listOf(userMatch(GameDate(2026, 8, 8))),
            ),
        )
        assertEquals(GameDate(2026, 8, 9), stop.date)
        assertEquals(listOf(AdvanceStopKind.USER_MATCH), stop.kinds)
    }

    // --------------------------------------------------------- avanço

    @Test
    fun `avanca ate o jogo e o disputa sem passar dele`() {
        val start = world(
            GameDate(2026, 8, 5),
            matches = listOf(userMatch(GameDate(2026, 8, 8))),
        )
        val result = EventAdvancePlanner.advanceToNextEvent(start, provider)
        assertEquals(GameDate(2026, 8, 8), result.world.currentDate)
        assertEquals(3, result.daysAdvanced)
        assertEquals(listOf(AdvanceStopKind.USER_MATCH), result.stop.kinds)
        val played = result.world.competitions.getValue(competitionId)
            .matches.single()
        assertTrue(played.isPlayed)
    }

    @Test
    fun `avanca dias vazios ate a segunda de treino`() {
        val start = world(GameDate(2026, 10, 7))
        val result = EventAdvancePlanner.advanceToNextEvent(start, provider)
        assertEquals(GameDate(2026, 10, 12), result.world.currentDate)
        assertEquals(5, result.daysAdvanced)
        assertEquals(listOf(AdvanceStopKind.TRAINING_WEEK), result.stop.kinds)
    }

    @Test
    fun `dia a dia equivale ao salto direto para a mesma data`() {
        // Determinismo/save: fatiar o avanço não muda o mundo final.
        val start = world(
            GameDate(2026, 8, 5),
            matches = listOf(userMatch(GameDate(2026, 8, 8))),
        )
        val byEvent = EventAdvancePlanner.advanceToNextEvent(start, provider)
        val direct = SeasonProgression.advanceTo(
            world = start,
            targetDate = GameDate(2026, 8, 8),
            provider = provider,
        )
        assertEquals(direct.world, byEvent.world)
        assertEquals(direct.eventsAdded, byEvent.eventsAdded)
    }

    @Test
    fun `detecta evento emergente que exige decisao`() {
        val today = GameDate(2026, 10, 7)
        val before = world(today)
        // Nasce no caminho: negociação do rival aguardando o usuário
        // e lesão relevante nova no elenco.
        val after = world(
            today.plusDays(2),
            career = career(
                players = mapOf(
                    PlayerId(7L) to PlayerCareerState(
                        playerId = PlayerId(7L),
                        clubId = userClub,
                        currentOverall = 80,
                        currentPotential = 82,
                        injury = InjuryState(
                            type = "lesão muscular",
                            daysRemaining = 21,
                            occurredEpochDay = today.epochDay + 2,
                        ),
                        squadRole = SquadRole.FIRST_TEAM,
                    ),
                ),
                market = MarketState(
                    negotiations = listOf(
                        NegotiationState(
                            id = 1L,
                            kind = NegotiationKind.TRANSFER,
                            playerId = PlayerId(7L),
                            buyerClubId = rivalClub,
                            sellerClubId = userClub,
                            status = NegotiationStatus.OPEN,
                            terms = NegotiationTerms(
                                feeEur = 1_000_000L,
                                upfrontEur = 1_000_000L,
                            ),
                            openedEpochDay = today.epochDay + 2,
                            expiresEpochDay = today.epochDay + 9,
                            lastOfferFromClubId = rivalClub,
                        ),
                    ),
                ),
            ),
        )
        assertEquals(
            listOf(
                AdvanceStopKind.NEW_NEGOTIATION,
                AdvanceStopKind.NEW_INJURY,
            ),
            EventAdvancePlanner.emergentKindsBetween(before, after),
        )
        // Sem nascimento, sem parada emergente (dia vazio não para).
        assertEquals(
            emptyList<AdvanceStopKind>(),
            EventAdvancePlanner.emergentKindsBetween(before, before),
        )
    }

    @Test
    fun `deterministico - mesmo estado mesma parada e mesmo mundo`() {
        val start = world(
            GameDate(2026, 8, 5),
            matches = listOf(userMatch(GameDate(2026, 8, 8))),
        )
        val first = EventAdvancePlanner.advanceToNextEvent(start, provider)
        val second = EventAdvancePlanner.advanceToNextEvent(start, provider)
        assertEquals(first.stop, second.stop)
        assertEquals(first.world, second.world)
    }
}
