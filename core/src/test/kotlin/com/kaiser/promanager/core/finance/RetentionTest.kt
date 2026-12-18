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
import com.kaiser.promanager.core.model.TransferRecord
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

    @Test
    fun `arquivo rolante funde anos antigos preservando soma e contagem`() {
        val (club1, _) = TestWorld.club(1L)
        val (club2, _) = TestWorld.club(2L)
        var career = TestWorld.career(
            listOf(club1, club2), emptyMap(), currentClubId = 1L,
        )
        // Folha da CPU em 2025 e 2026: anos anteriores ao ano civil
        // passado (2027) fundem num arquivo rolante só.
        val start2025 = GameDate(2025, 8, 4)
        repeat(10) { week ->
            career = FinanceEngine.post(
                career, "wages:2:${start2025.plusDays(week * 7)}",
                start2025.plusDays(week * 7), ClubId(2L),
                FinanceEntryType.WAGES_PAID, -50_000L,
            )
        }
        val start2026 = GameDate(2026, 8, 3)
        repeat(10) { week ->
            career = FinanceEngine.post(
                career, "wages:2:${start2026.plusDays(week * 7)}",
                start2026.plusDays(week * 7), ClubId(2L),
                FinanceEntryType.WAGES_PAID, -60_000L,
            )
        }
        // Raro da CPU com mais de 800 dias compacta; aporte nunca.
        val rareOld = GameDate(2025, 9, 1)
        career = FinanceEngine.post(
            career, "premio:2:a", rareOld, ClubId(2L),
            FinanceEntryType.PRIZE_INCOME, 2_000_000L,
        )
        career = FinanceEngine.post(
            career, "premio:2:b", rareOld.plusDays(30), ClubId(2L),
            FinanceEntryType.PRIZE_INCOME, 1_000_000L,
        )
        career = FinanceEngine.post(
            career, "aporte:2", rareOld, ClubId(2L),
            FinanceEntryType.BOARD_INJECTION, 5_000_000L,
        )
        // Raro do usuário nunca compacta, por mais velho que seja.
        career = FinanceEngine.post(
            career, "premio:1", rareOld, ClubId(1L),
            FinanceEntryType.PRIZE_INCOME, 3_000_000L,
        )
        // Recorrente de ~210 dias: CPU (180) resume, usuário (400) fica.
        val midAge = GameDate(2028, 1, 3)
        career = FinanceEngine.post(
            career, "wages:2:meio", midAge, ClubId(2L),
            FinanceEntryType.WAGES_PAID, -70_000L,
        )
        career = FinanceEngine.post(
            career, "wages:1:meio", midAge, ClubId(1L),
            FinanceEntryType.WAGES_PAID, -80_000L,
        )
        val sumBefore = career.financeLedger.sumOf { it.amountEur }
        val balance2Before = career.clubs.getValue(ClubId(2L)).balanceEur

        val compacted = FinanceEngine.compactLedger(career, today)

        assertEquals(sumBefore, compacted.financeLedger.sumOf { it.amountEur })
        assertEquals(
            balance2Before,
            compacted.clubs.getValue(ClubId(2L)).balanceEur,
        )
        val wageArchive = compacted.financeLedger.single {
            it.key == "compactado:wages_paid:2:arquivo"
        }
        assertEquals(-1_100_000L, wageArchive.amountEur)
        assertTrue(wageArchive.detail.contains("Resumo de 20 lançamentos"))
        val prizeArchive = compacted.financeLedger.single {
            it.key == "compactado:prize_income:2:arquivo"
        }
        assertEquals(3_000_000L, prizeArchive.amountEur)
        assertTrue(prizeArchive.detail.contains("Resumo de 2 lançamentos"))
        // Aporte e prêmio do usuário ficam em detalhe.
        assertTrue(compacted.financeLedger.any { it.key == "aporte:2" })
        assertTrue(compacted.financeLedger.any { it.key == "premio:1" })
        // Janela CPU 180 × usuário 400 no mesmo lançamento recorrente.
        assertTrue(
            compacted.financeLedger.any {
                it.key == "compactado:wages_paid:2:2028"
            },
        )
        assertTrue(compacted.financeLedger.any { it.key == "wages:1:meio" })
        // Arquivo rolante é idempotente: compactar de novo não muda.
        assertEquals(compacted, FinanceEngine.compactLedger(compacted, today))
        // Regressão: detalhe do mesmo ano que envelhece depois funde
        // no resumo anual existente, sem duplicar a chave.
        val withNewer = FinanceEngine.post(
            compacted, "wages:2:depois", GameDate(2028, 2, 7),
            ClubId(2L), FinanceEntryType.WAGES_PAID, -90_000L,
        )
        val recompacted = FinanceEngine.compactLedger(
            withNewer, GameDate(2028, 9, 1),
        )
        val annual2028 = recompacted.financeLedger.single {
            it.key == "compactado:wages_paid:2:2028"
        }
        assertEquals(-160_000L, annual2028.amountEur)
        assertTrue(annual2028.detail.contains("Resumo de 2 lançamentos"))
        // Nem anos depois, sem lançamento novo envelhecendo.
        val nextYear = GameDate(2030, 8, 1)
        val later = FinanceEngine.compactLedger(compacted, nextYear)
        assertEquals(
            sumBefore, later.financeLedger.sumOf { it.amountEur },
        )
        assertEquals(later, FinanceEngine.compactLedger(later, nextYear))
        // Em 2030 o resumo de 2028 (anterior ao ano passado, 2029)
        // já fundiu no arquivo: contagem 21, soma com o meio.
        val merged = later.financeLedger.single {
            it.key == "compactado:wages_paid:2:arquivo"
        }
        assertEquals(-1_170_000L, merged.amountEur)
        assertTrue(merged.detail.contains("Resumo de 21 lançamentos"))
    }

    @Test
    fun `historico poda renovacao velha sem tocar transferencia`() {
        val (club1, _) = TestWorld.club(1L)
        val (club2, _) = TestWorld.club(2L)
        val career = TestWorld.career(
            listOf(club1, club2), emptyMap(), currentClubId = 1L,
        )
        fun record(
            player: Long,
            kind: NegotiationKind,
            date: GameDate,
        ) = TransferRecord(
            epochDay = date.epochDay,
            kind = kind,
            playerId = PlayerId(player),
            fromClubId = ClubId(2L),
            toClubId = ClubId(2L),
            feeEur = 1_000_000L,
            weeklyWageEur = 10_000L,
        )
        val old = today.plusDays(-401)
        val boundary = today.plusDays(-400)
        val withHistory = career.copy(
            market = MarketState(
                history = listOf(
                    record(101L, NegotiationKind.RENEWAL, old),
                    record(102L, NegotiationKind.TRANSFER, old),
                    record(103L, NegotiationKind.LOAN, old),
                    record(104L, NegotiationKind.FREE_AGENT, old),
                    record(105L, NegotiationKind.RENEWAL, boundary),
                    record(106L, NegotiationKind.RENEWAL, today),
                ),
            ),
        )
        val pruned = MarketEngine.pruneMarketHistory(withHistory, today)
        assertEquals(
            listOf(102L, 103L, 104L, 105L, 106L),
            pruned.market.history.map { it.playerId.value },
        )
    }
}
