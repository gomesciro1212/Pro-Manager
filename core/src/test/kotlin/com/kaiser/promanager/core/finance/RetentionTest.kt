package com.kaiser.promanager.core.finance

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.inbox.MessageEngine
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.market.TestWorld
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.InboxState
import com.kaiser.promanager.core.model.InstallmentState
import com.kaiser.promanager.core.model.MarketState
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Retenção de estado: poda segura sem perder soma nem auditoria rara. */
class RetentionTest {

    private val today = GameDate(2028, 8, 1)

    @Test
    fun `compactacao resume recorrente velho e preserva soma e premio`() {
        val (club1, _) = TestWorld.club(1L)
        var career = TestWorld.career(listOf(club1), emptyMap(), currentClubId = 1L)
        val old = GameDate(2026, 8, 3)
        repeat(10) { week ->
            career = FinanceEngine.post(
                career, "wages:1:${old.plusDays(week * 7)}",
                old.plusDays(week * 7), ClubId(1L),
                FinanceEntryType.WAGES_PAID, -100_000L,
            )
        }
        career = FinanceEngine.post(
            career, "premio:1", old, ClubId(1L),
            FinanceEntryType.PRIZE_INCOME, 3_000_000L,
        )
        career = FinanceEngine.post(
            career, "wages:1:recente", today, ClubId(1L),
            FinanceEntryType.WAGES_PAID, -100_000L,
        )
        val balanceBefore = career.clubs.getValue(ClubId(1L)).balanceEur
        val sumBefore = career.financeLedger.sumOf { it.amountEur }

        val compacted = FinanceEngine.compactLedger(career, today)

        // 10 folhas velhas viram 1 resumo; prêmio e folha recente ficam.
        assertEquals(3, compacted.financeLedger.size)
        assertEquals(sumBefore, compacted.financeLedger.sumOf { it.amountEur })
        assertEquals(
            balanceBefore,
            compacted.clubs.getValue(ClubId(1L)).balanceEur,
        )
        val summary = compacted.financeLedger.single {
            it.key.startsWith("compactado:")
        }
        assertEquals(-1_000_000L, summary.amountEur)
        assertTrue(summary.detail.contains("Resumo de 10 lançamentos"))
        // Compactar de novo não muda nada.
        assertEquals(compacted, FinanceEngine.compactLedger(compacted, today))
    }

    @Test
    fun `mercado poda encerrada velha e parcela paga mas nunca ativa`() {
        val (club1, _) = TestWorld.club(1L)
        val (club2, _) = TestWorld.club(2L)
        val career = TestWorld.career(
            listOf(club1, club2), emptyMap(), currentClubId = 1L,
        )
        fun negotiation(
            id: Long,
            status: NegotiationStatus,
            expires: GameDate,
        ) = NegotiationState(
            id = id,
            kind = NegotiationKind.TRANSFER,
            playerId = PlayerId(100L + id),
            buyerClubId = ClubId(2L),
            sellerClubId = ClubId(1L),
            status = status,
            terms = NegotiationTerms(feeEur = 1_000_000L, upfrontEur = 1_000_000L),
            openedEpochDay = expires.plusDays(-14).epochDay,
            expiresEpochDay = expires.epochDay,
            lastOfferFromClubId = ClubId(2L),
        )
        val old = GameDate(2026, 8, 1)
        val withMarket = career.copy(
            market = MarketState(
                negotiations = listOf(
                    negotiation(1L, NegotiationStatus.EXPIRED, old),
                    negotiation(2L, NegotiationStatus.OPEN, old),
                    negotiation(3L, NegotiationStatus.COMPLETED, today),
                ),
                installments = listOf(
                    InstallmentState(
                        id = 1L, negotiationId = 1L, playerId = PlayerId(101L),
                        payerClubId = ClubId(2L), receiverClubId = ClubId(1L),
                        amountEur = 500_000L, dueEpochDay = old.epochDay,
                        paidEpochDay = old.epochDay,
                    ),
                    InstallmentState(
                        id = 2L, negotiationId = 3L, playerId = PlayerId(103L),
                        payerClubId = ClubId(2L), receiverClubId = ClubId(1L),
                        amountEur = 500_000L,
                        dueEpochDay = today.plusDays(180).epochDay,
                    ),
                ),
                nextNegotiationId = 4L,
                nextInstallmentId = 3L,
            ),
        )
        val pruned = MarketEngine.pruneMarketHistory(withMarket, today)
        assertEquals(
            listOf(2L, 3L),
            pruned.market.negotiations.map { it.id },
        )
        assertEquals(listOf(2L), pruned.market.installments.map { it.id })
    }

    @Test
    fun `caixa limita chaves processadas sem perder as recentes`() {
        val keys = (1..6_000).map { "fonte:$it" }.toSet()
        val inbox = InboxState(messages = emptyList(), processedSourceKeys = keys)
        val pruned = MessageEngine.prune(inbox, today.epochDay)
        assertEquals(
            InboxState.MAX_PROCESSED_SOURCE_KEYS,
            pruned.processedSourceKeys.size,
        )
        assertTrue("fonte:6000" in pruned.processedSourceKeys)
        assertTrue("fonte:1" !in pruned.processedSourceKeys)
    }
}
