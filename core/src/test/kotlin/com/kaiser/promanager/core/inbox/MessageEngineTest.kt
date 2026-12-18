package com.kaiser.promanager.core.inbox

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.FinanceLedgerEntry
import com.kaiser.promanager.core.model.InboxMessage
import com.kaiser.promanager.core.model.InboxState
import com.kaiser.promanager.core.model.MessageDecision
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessageDecisionOption
import com.kaiser.promanager.core.model.MessageDecisionStatus
import com.kaiser.promanager.core.model.MessageEffect
import com.kaiser.promanager.core.model.MessageEffectKind
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.TransferRecord
import com.kaiser.promanager.core.season.SeasonEvent
import com.kaiser.promanager.core.season.SeasonEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MessageEngineTest {

    private val club = ClubId(12L)
    private val player = PlayerId(99L)
    private val competition = CompetitionId(3L)
    private val day = 20_700L

    private fun matchEvent(
        sourceKey: String = "match:2027:12:40",
        epochDay: Long = day,
    ): MessageEngine.InboxSourceEvent = MessageEngine.InboxSourceEvent(
        sourceKey = sourceKey,
        sourceKind = MessageSourceKind.MATCH,
        epochDay = epochDay,
        clubId = club,
        competitionId = competition,
        clubName = "Middlesbrough",
        competitionName = "Championship",
        opponentClubName = "Sunderland",
        goalsFor = 3,
        goalsAgainst = 1,
        position = 4,
    )

    private fun promiseDecision(expiresEpochDay: Long = day + 3L): MessageDecision =
        MessageDecision(
            kind = MessageDecisionKind.PLAYER_PROMISE,
            options = listOf(
                MessageDecisionOption(
                    id = "prometer",
                    label = "Prometer 60 minutos por jogo",
                    effects = listOf(
                        MessageEffect(
                            kind = MessageEffectKind.PROMISE_MINUTES,
                            playerId = player,
                            minutesPerMatch = 60,
                        ),
                        MessageEffect(
                            kind = MessageEffectKind.PLAYER_MORALE,
                            delta = 6,
                            playerId = player,
                        ),
                    ),
                ),
                MessageDecisionOption(
                    id = "recusar",
                    label = "Não prometer nada",
                    effects = listOf(
                        MessageEffect(
                            kind = MessageEffectKind.PLAYER_MORALE,
                            delta = -5,
                            playerId = player,
                        ),
                    ),
                ),
            ),
            expiresEpochDay = expiresEpochDay,
            ignoredEffects = listOf(
                MessageEffect(
                    kind = MessageEffectKind.PLAYER_MORALE,
                    delta = -8,
                    playerId = player,
                ),
                MessageEffect(
                    kind = MessageEffectKind.CLUB_MORALE,
                    delta = -2,
                    clubId = club,
                ),
            ),
        )

    private fun decisionEvent(
        sourceKey: String = "decision:promise:99:1",
        epochDay: Long = day,
        decision: MessageDecision = promiseDecision(),
    ): MessageEngine.InboxSourceEvent = MessageEngine.InboxSourceEvent(
        sourceKey = sourceKey,
        sourceKind = MessageSourceKind.DECISION,
        epochDay = epochDay,
        clubId = club,
        playerId = player,
        clubName = "Middlesbrough",
        playerName = "Craque",
        decision = decision,
    )

    // ------------------------------------------------------------- fonte

    @Test
    fun `mensagem sem fonte e recusada no construtor e no evento`() {
        try {
            InboxMessage(
                sourceKey = " ",
                sourceKind = MessageSourceKind.MATCH,
                title = "Notícia inventada",
                body = "Sem evento por trás.",
                createdEpochDay = day,
                expiresEpochDay = day + 10L,
            )
            fail("sourceKey vazia deveria ser recusada")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("sem fonte"))
        }
        try {
            MessageEngine.InboxSourceEvent(
                sourceKey = "",
                sourceKind = MessageSourceKind.MARKET,
                epochDay = day,
            )
            fail("evento sem sourceKey deveria ser recusado")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("sem fonte"))
        }
    }

    @Test
    fun `template usa somente os dados do evento fonte`() {
        val message = MessageEngine.toMessage(matchEvent())
        assertEquals("Middlesbrough 3 x 1 Sunderland", message.title)
        assertTrue(message.body.contains("Championship"))
        assertTrue(message.body.contains("3 x 1"))
        assertTrue(message.body.contains("4º lugar"))
        assertEquals(club, message.clubId)
        assertEquals(competition, message.competitionId)
        assertEquals(MessageSourceKind.MATCH, message.sourceKind)
        assertEquals(day + MessageEngine.DEFAULT_NEWS_LIFETIME_DAYS, message.expiresEpochDay)
    }

    @Test
    fun `geracao e idempotente por sourceKey inclusive dentro do lote`() {
        val first = MessageEngine.generate(
            InboxState(),
            listOf(matchEvent(), matchEvent()),
        )
        assertEquals(1, first.added.size)
        assertEquals(listOf("match:2027:12:40"), first.skippedSourceKeys)
        val second = MessageEngine.generate(first.inbox, listOf(matchEvent()))
        assertTrue(second.added.isEmpty())
        assertEquals(listOf("match:2027:12:40"), second.skippedSourceKeys)
        assertEquals(1, second.inbox.messages.size)
    }

    @Test
    fun `adaptadores de ledger e mercado carregam a fonte real`() {
        val seasonEvent = SeasonEvent(
            key = "prize:3:2027:12",
            date = GameDate(2027, 5, 10),
            type = SeasonEventType.PRIZE_PAID,
            competitionId = competition,
            clubId = club,
            amountEur = 12_500_000L,
            detail = "Prêmio por posição pago.",
        )
        val fromSeason = MessageEngine.fromSeasonEvent(
            seasonEvent,
            clubName = "Middlesbrough",
            competitionName = "Championship",
        )
        assertEquals(MessageSourceKind.FINANCE, fromSeason.sourceKind)
        assertEquals("prize:3:2027:12", fromSeason.sourceKey)
        val message = MessageEngine.toMessage(fromSeason)
        assertTrue(message.body.contains("€ 12.500.000"))
        assertTrue(message.body.contains("Prêmio por posição pago."))

        val transfer = MessageEngine.fromTransferRecord(
            TransferRecord(
                epochDay = day,
                kind = NegotiationKind.TRANSFER,
                playerId = player,
                fromClubId = ClubId(7L),
                toClubId = club,
                feeEur = 8_000_000L,
                weeklyWageEur = 40_000L,
            ),
            playerName = "Craque",
            fromClubName = "Clube Vendedor",
            toClubName = "Middlesbrough",
        )
        assertEquals(MessageSourceKind.MARKET, transfer.sourceKind)
        assertTrue(MessageEngine.toMessage(transfer).body.contains("Clube Vendedor"))

        val finance = MessageEngine.fromFinanceEntry(
            FinanceLedgerEntry(
                key = "wages:12:2027-01-04",
                epochDay = day,
                clubId = club,
                type = FinanceEntryType.WAGES_PAID,
                amountEur = -900_000L,
                balanceAfterEur = 5_000_000L,
            ),
            clubName = "Middlesbrough",
        )
        assertEquals("wages:12:2027-01-04", finance.sourceKey)
        assertTrue(MessageEngine.toMessage(finance).body.contains("-€ 900.000"))
    }

    // ------------------------------------------------- prioridade e leitura

    @Test
    fun `decisao sobe prioridade e ordenacao poe pendente primeiro`() {
        val news = matchEvent(sourceKey = "match:1")
        val decision = decisionEvent()
        val jobOffer = MessageEngine.InboxSourceEvent(
            sourceKey = "job-offer:offer:5:1:0",
            sourceKind = MessageSourceKind.EMPLOYMENT,
            epochDay = day,
            clubId = ClubId(5L),
            clubName = "Clube Grande",
            decision = MessageDecision(
                kind = MessageDecisionKind.JOB_OFFER,
                options = listOf(
                    MessageDecisionOption(
                        id = "aceitar",
                        label = "Aceitar",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.ACCEPT_JOB,
                                clubId = ClubId(5L),
                                offerId = "offer:5:1:0",
                            ),
                        ),
                    ),
                    MessageDecisionOption(
                        id = "recusar",
                        label = "Recusar",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.DECLINE_JOB,
                                clubId = ClubId(5L),
                                offerId = "offer:5:1:0",
                            ),
                        ),
                    ),
                ),
                expiresEpochDay = day + 7L,
            ),
            // Prioridade baixa explícita não rebaixa pedido de decisão.
            priority = MessagePriority.LOW,
        )
        val generated = MessageEngine.generate(InboxState(), listOf(news, decision, jobOffer))
        val byKey = generated.inbox.messages.associateBy { it.sourceKey }
        assertEquals(MessagePriority.HIGH, byKey.getValue(decision.sourceKey).priority)
        assertEquals(MessagePriority.URGENT, byKey.getValue(jobOffer.sourceKey).priority)
        val visible = MessageEngine.visibleMessages(generated.inbox)
        assertEquals(jobOffer.sourceKey, visible[0].sourceKey)
        assertEquals(decision.sourceKey, visible[1].sourceKey)
        assertEquals(3, generated.inbox.unreadCount)
        assertEquals(2, generated.inbox.pendingDecisionCount)

        val read = MessageEngine.markRead(generated.inbox, news.sourceKey)
        assertEquals(2, read.unreadCount)
        assertEquals(0, MessageEngine.markAllRead(read).unreadCount)
    }

    // -------------------------------------------------------------- decisão

    @Test
    fun `decidir devolve efeitos auditaveis e resolve a mensagem`() {
        val generated = MessageEngine.generate(InboxState(), listOf(decisionEvent()))
        val result = MessageEngine.decide(
            inbox = generated.inbox,
            sourceKey = "decision:promise:99:1",
            optionId = "prometer",
            currentEpochDay = day + 1L,
        )
        val success = result as MessageEngine.DecisionResult.Success
        assertEquals(2, success.effects.size)
        assertEquals(MessageEffectKind.PROMISE_MINUTES, success.effects[0].kind)
        assertEquals(60, success.effects[0].minutesPerMatch)
        assertEquals(player, success.effects[0].playerId)
        assertEquals(MessageDecisionStatus.RESOLVED, success.message.decision!!.status)
        assertTrue(success.message.read)
        assertEquals(0, success.inbox.pendingDecisionCount)

        // Decidir de novo é erro tipado, sem nova caixa.
        val again = MessageEngine.decide(
            success.inbox,
            "decision:promise:99:1",
            "recusar",
            day + 1L,
        )
        val failure = again as MessageEngine.DecisionResult.Failure
        assertTrue(failure.error is MessageEngine.DecisionError.DecisionNotPending)
    }

    @Test
    fun `decisao expirada nao aceita e ignorar tem consequencia uma vez`() {
        val generated = MessageEngine.generate(InboxState(), listOf(decisionEvent()))
        // No dia do vencimento ainda vale.
        val onDeadline = MessageEngine.decide(
            generated.inbox,
            "decision:promise:99:1",
            "recusar",
            day + 3L,
        )
        assertTrue(onDeadline is MessageEngine.DecisionResult.Success)

        val late = MessageEngine.decide(
            generated.inbox,
            "decision:promise:99:1",
            "prometer",
            day + 4L,
        )
        val failure = late as MessageEngine.DecisionResult.Failure
        val error = failure.error as MessageEngine.DecisionError.DecisionExpired
        assertEquals(day + 3L, error.expiresEpochDay)
        // Caixa original intacta: decisão continua pendente para expirar.
        assertEquals(1, generated.inbox.pendingDecisionCount)

        val expiration = MessageEngine.processExpirations(generated.inbox, day + 4L)
        assertEquals(1, expiration.expired.size)
        assertEquals(2, expiration.expired[0].effects.size)
        assertEquals(-8, expiration.expired[0].effects[0].delta)
        assertEquals(
            MessageDecisionStatus.EXPIRED,
            expiration.inbox.messages[0].decision!!.status,
        )
        // Repetir não cobra a consequência de novo.
        val repeated = MessageEngine.processExpirations(expiration.inbox, day + 5L)
        assertTrue(repeated.expired.isEmpty())
    }

    @Test
    fun `erros de decisao sao tipados e nao mutam a caixa`() {
        val generated = MessageEngine.generate(
            InboxState(),
            listOf(matchEvent(), decisionEvent()),
        )
        val notFound = MessageEngine.decide(generated.inbox, "nada", "x", day)
        assertTrue(
            (notFound as MessageEngine.DecisionResult.Failure).error
                is MessageEngine.DecisionError.MessageNotFound,
        )
        val noDecision = MessageEngine.decide(
            generated.inbox,
            "match:2027:12:40",
            "x",
            day,
        )
        assertTrue(
            (noDecision as MessageEngine.DecisionResult.Failure).error
                is MessageEngine.DecisionError.NoDecision,
        )
        val unknownOption = MessageEngine.decide(
            generated.inbox,
            "decision:promise:99:1",
            "talvez",
            day,
        )
        assertTrue(
            (unknownOption as MessageEngine.DecisionResult.Failure).error
                is MessageEngine.DecisionError.UnknownOption,
        )
        assertEquals(2, generated.inbox.messages.size)
        assertEquals(1, generated.inbox.pendingDecisionCount)
        assertEquals(2, generated.inbox.unreadCount)
    }

    @Test
    fun `opcao sem efeito e decisao de uma opcao so sao recusadas`() {
        try {
            MessageDecisionOption(id = "vazia", label = "Tanto faz", effects = emptyList())
            fail("opção sem consequência deveria ser recusada")
        } catch (expected: IllegalArgumentException) {
            assertNotNull(expected.message)
        }
        try {
            MessageDecision(
                kind = MessageDecisionKind.PRESS_RESPONSE,
                options = listOf(
                    MessageDecisionOption(
                        id = "unica",
                        label = "Única",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                delta = 1,
                                clubId = club,
                            ),
                        ),
                    ),
                ),
                expiresEpochDay = day + 1L,
            )
            fail("decisão com uma opção só deveria ser recusada")
        } catch (expected: IllegalArgumentException) {
            assertNotNull(expected.message)
        }
    }

    // ------------------------------------------------- expiração e retenção

    @Test
    fun `retencao poda expirada e excedente mas nunca decisao pendente`() {
        val events = mutableListOf<MessageEngine.InboxSourceEvent>()
        // 10 notícias comuns em dias crescentes.
        for (index in 0 until 10) {
            events.add(
                matchEvent(sourceKey = "match:$index", epochDay = day + index),
            )
        }
        // Decisão pendente antiga: não pode ser podada nem pelo limite.
        events.add(decisionEvent(epochDay = day - 100L, decision = promiseDecision(day + 30L)))
        val generated = MessageEngine.generate(InboxState(), events)
        assertEquals(11, generated.inbox.messages.size)

        val pruned = MessageEngine.prune(
            inbox = generated.inbox,
            currentEpochDay = day + 9L,
            maxRetained = 4,
        )
        assertEquals(4, pruned.messages.size)
        assertNotNull(pruned.message("decision:promise:99:1"))
        assertEquals(1, pruned.pendingDecisionCount)
        // Sobrevivem as notícias mais recentes.
        assertNotNull(pruned.message("match:9"))
        assertNull(pruned.message("match:0"))
        // Chaves processadas ficam: notícia podada não renasce.
        assertEquals(11, pruned.processedSourceKeys.size)
        val regenerated = MessageEngine.generate(
            pruned,
            listOf(matchEvent(sourceKey = "match:0", epochDay = day)),
        )
        assertTrue(regenerated.added.isEmpty())
        assertEquals(listOf("match:0"), regenerated.skippedSourceKeys)
    }

    @Test
    fun `noticia expirada sai na poda e decisao resolvida tambem pode sair`() {
        val generated = MessageEngine.generate(
            InboxState(),
            listOf(matchEvent(), decisionEvent()),
        )
        val decided = MessageEngine.decide(
            generated.inbox,
            "decision:promise:99:1",
            "prometer",
            day,
        ) as MessageEngine.DecisionResult.Success
        // Depois do vencimento das duas, a poda esvazia a caixa.
        val pruned = MessageEngine.prune(
            decided.inbox,
            currentEpochDay = day + MessageEngine.DEFAULT_NEWS_LIFETIME_DAYS + 1L,
        )
        assertTrue(pruned.messages.isEmpty())
        assertEquals(2, pruned.processedSourceKeys.size)
        assertFalse(pruned.messages.any { it.hasPendingDecision })
    }

    @Test
    fun `limite padrao de retencao e o documentado`() {
        assertEquals(300, InboxState.MAX_RETAINED_MESSAGES)
        val events = (0 until 320).map { index ->
            matchEvent(sourceKey = "match:bulk:$index", epochDay = day + index % 30)
        }
        val generated = MessageEngine.generate(InboxState(), events)
        assertEquals(InboxState.MAX_RETAINED_MESSAGES, generated.inbox.messages.size)
        assertEquals(320, generated.inbox.processedSourceKeys.size)
    }
}
