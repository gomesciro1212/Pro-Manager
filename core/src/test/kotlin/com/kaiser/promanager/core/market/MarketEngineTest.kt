package com.kaiser.promanager.core.market

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubFinanceState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.RetirementState
import com.kaiser.promanager.core.model.SeasonStats
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.rng.DeterministicRng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketEngineTest {

    private val summer = GameDate(2026, 7, 15)
    private val seasonYear = TestWorld.SEASON_YEAR

    private class World(
        val career: CareerState,
        val playerBases: Map<PlayerId, PlayerBase>,
        val clubBases: Map<ClubId, ClubBase>,
    )

    /**
     * Clube 1 = treinador, clube 2 = vendedor, clube 3 = terceiro.
     * Alvo padrão: jogador 999 no clube 2, overall 80, salário 30 mil.
     */
    private fun world(
        buyerSquadCount: Int = 22,
        sellerSquadCount: Int = 22,
        targetClubId: Long = 2L,
        targetOverall: Int = 80,
        targetAge: Int = 25,
        targetWage: Long = 30_000L,
        targetRole: SquadRole = SquadRole.FIRST_TEAM,
        targetClause: Long? = null,
        targetSellOnPercent: Int = 0,
        targetSellOnClubId: Long? = null,
        targetLoanListed: Boolean = false,
        targetStats: SeasonStats = SeasonStats(),
        extraPlayers: List<Pair<PlayerCareerState, PlayerBase>> = emptyList(),
    ): World {
        val clubs = listOf(TestWorld.club(1L), TestWorld.club(2L), TestWorld.club(3L))
        val (squad1, bases1) = TestWorld.squad(1L, firstId = 100L, count = buyerSquadCount)
        val (squad2, bases2) = TestWorld.squad(2L, firstId = 200L, count = sellerSquadCount)
        val (squad3, bases3) = TestWorld.squad(3L, firstId = 300L, count = 22)
        val targetState = TestWorld.playerState(
            id = 999L,
            clubId = targetClubId,
            overall = targetOverall,
            weeklyWageEur = targetWage,
            role = targetRole,
            releaseClauseEur = targetClause,
            sellOnPercent = targetSellOnPercent,
            sellOnClubId = targetSellOnClubId,
            loanListed = targetLoanListed,
            stats = targetStats,
        )
        val targetBase = TestWorld.playerBase(
            id = 999L,
            clubId = targetClubId,
            overall = targetOverall,
            age = targetAge,
            weeklyWageEur = targetWage,
        )
        var players = squad1 + squad2 + squad3 + (PlayerId(999L) to targetState)
        var bases = bases1 + bases2 + bases3 + (PlayerId(999L) to targetBase)
        for ((state, base) in extraPlayers) {
            players = players + (state.playerId to state)
            bases = bases + (base.id to base)
        }
        return World(
            career = TestWorld.career(clubs.map { it.first }, players, currentClubId = 1L),
            playerBases = bases,
            clubBases = clubs.associate { it.second.id to it.second },
        )
    }

    private fun success(result: MarketEngine.MarketResult): MarketEngine.MarketResult.Success {
        assertTrue("esperava sucesso, veio $result", result is MarketEngine.MarketResult.Success)
        return result as MarketEngine.MarketResult.Success
    }

    private fun failureReason(result: MarketEngine.MarketResult): String {
        assertTrue("esperava falha, veio $result", result is MarketEngine.MarketResult.Failure)
        return (result as MarketEngine.MarketResult.Failure).reason
    }

    private fun negotiation(career: CareerState, id: Long): NegotiationState =
        career.market.negotiations.first { it.id == id }

    private fun withFinance(
        career: CareerState,
        clubId: Long,
        transform: (ClubFinanceState) -> ClubFinanceState,
    ): CareerState {
        val club = career.clubs.getValue(ClubId(clubId))
        return career.copy(
            clubs = career.clubs + (ClubId(clubId) to club.copy(finance = transform(club.finance))),
        )
    }

    private fun withBalance(career: CareerState, clubId: Long, balance: Long): CareerState {
        val club = career.clubs.getValue(ClubId(clubId))
        return career.copy(clubs = career.clubs + (ClubId(clubId) to club.copy(balanceEur = balance)))
    }

    private fun transferTerms(
        fee: Long,
        wage: Long = 40_000L,
        years: Int = 4,
        sellOnPercent: Int = 0,
    ): NegotiationTerms = NegotiationTerms(
        feeEur = fee,
        upfrontEur = fee,
        weeklyWageEur = wage,
        contractYears = years,
        sellOnPercent = sellOnPercent,
    )

    @Test
    fun `janelas universais de verao e janeiro`() {
        assertEquals("SUMMER", MarketEngine.windowAt(GameDate(2026, 7, 1)))
        assertEquals("SUMMER", MarketEngine.windowAt(GameDate(2026, 8, 31)))
        assertEquals("SUMMER", MarketEngine.windowAt(GameDate(2026, 9, 1)))
        assertEquals(null, MarketEngine.windowAt(GameDate(2026, 9, 2)))
        assertEquals("JANUARY", MarketEngine.windowAt(GameDate(2027, 1, 1)))
        assertEquals("JANUARY", MarketEngine.windowAt(GameDate(2027, 1, 31)))
        assertEquals(null, MarketEngine.windowAt(GameDate(2027, 2, 1)))
        assertEquals(null, MarketEngine.windowAt(GameDate(2026, 10, 15)))
    }

    @Test
    fun `valor derivado de idade contrato escassez e necessidade com explicacao`() {
        val prime = world(targetAge = 26)
        val veteran = world(targetAge = 35)
        val primeEstimate = PlayerValuation.estimate(
            prime.career, prime.playerBases, PlayerId(999L), ClubId(1L), summer, seasonYear,
        )
        val veteranEstimate = PlayerValuation.estimate(
            veteran.career, veteran.playerBases, PlayerId(999L), ClubId(1L), summer, seasonYear,
        )
        assertTrue(primeEstimate.valueEur > veteranEstimate.valueEur * 2L)
        assertTrue(primeEstimate.askingPriceEur > primeEstimate.valueEur)
        assertTrue(primeEstimate.explanation.size >= 5)

        // Necessidade do comprador eleva o valor contra avaliação sem comprador.
        val noBuyer = PlayerValuation.estimate(
            prime.career, prime.playerBases, PlayerId(999L), null, summer, seasonYear,
        )
        assertTrue(primeEstimate.valueEur > noBuyer.valueEur)

        // Contrato no último ano derruba o preço.
        val expiringCareer = prime.career.copy(
            players = prime.career.players + (PlayerId(999L) to prime.career.players
                .getValue(PlayerId(999L))
                .copy(
                    contract = prime.career.players.getValue(PlayerId(999L)).contract
                        ?.copy(untilSeasonYear = seasonYear),
                )),
        )
        val expiring = PlayerValuation.estimate(
            expiringCareer, prime.playerBases, PlayerId(999L), ClubId(1L), summer, seasonYear,
        )
        assertTrue(expiring.valueEur < primeEstimate.valueEur / 2L)

        // Agente livre: valor intrínseco existe, preço pedido é zero.
        val freeAgent = TestWorld.playerState(
            997L, clubId = null, overall = 75, withContract = false,
        )
        val freeBase = TestWorld.playerBase(997L, clubId = null, overall = 75)
        val withFree = world(extraPlayers = listOf(freeAgent to freeBase))
        val freeEstimate = PlayerValuation.estimate(
            withFree.career, withFree.playerBases, PlayerId(997L), ClubId(1L), summer, seasonYear,
        )
        assertTrue(freeEstimate.valueEur > 0L)
        assertEquals(0L, freeEstimate.askingPriceEur)
    }

    @Test
    fun `compressao de elite contem o topo sem tocar na mediana`() {
        // Abaixo do limiar nada muda; acima, só o excedente é comprimido.
        assertEquals(50_000_000.0, PlayerValuation.compressElite(50_000_000.0), 0.001)
        assertEquals(60_000_000.0, PlayerValuation.compressElite(60_000_000.0), 0.001)
        assertEquals(115_000_000.0, PlayerValuation.compressElite(160_000_000.0), 0.001)
        assertTrue(
            PlayerValuation.compressElite(300_000_000.0) <
                PlayerValuation.compressElite(160_000_000.0) * 2.0,
        )
    }

    @Test
    fun `proposta justa e aceita pelo vendedor cpu e executa na abertura`() {
        val w = world()
        val result = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L), transferTerms(fee = 30_000_000L, sellOnPercent = 10),
                w.playerBases, w.clubBases,
            ),
        )
        val career = result.career
        val player = career.players.getValue(PlayerId(999L))
        assertEquals(ClubId(1L), player.clubId)
        assertEquals(40_000L, player.contract?.weeklyWageEur)
        assertEquals(seasonYear + 3, player.contract?.untilSeasonYear)
        assertEquals(10, player.contract?.sellOnPercent)
        assertEquals(ClubId(2L), player.contract?.sellOnClubId)
        assertEquals(SquadRole.KEY_PLAYER, player.squadRole)
        assertEquals(70_000_000L, career.clubs.getValue(ClubId(1L)).balanceEur)
        assertEquals(130_000_000L, career.clubs.getValue(ClubId(2L)).balanceEur)
        assertEquals(
            30_000_000L,
            career.clubs.getValue(ClubId(1L)).finance.seasonTransferSpendEur,
        )
        assertEquals(
            30_000_000L,
            career.clubs.getValue(ClubId(2L)).finance.seasonTransferIncomeEur,
        )
        assertEquals(0L, FinanceEngine.reservedTransferEur(career, ClubId(1L)))
        assertEquals(
            NegotiationStatus.COMPLETED,
            negotiation(career, result.negotiationId!!).status,
        )
        assertTrue(career.market.history.any {
            it.playerId == PlayerId(999L) && it.feeEur == 30_000_000L
        })
        // Ledger fecha: saldo = abertura + soma dos lançamentos do clube.
        val buyerEntries = career.financeLedger.filter { it.clubId == ClubId(1L) }
        assertEquals(
            100_000_000L + buyerEntries.sumOf { it.amountEur },
            career.clubs.getValue(ClubId(1L)).balanceEur,
        )
    }

    @Test
    fun `proposta baixa gera contraproposta e reserva segue o comprador`() {
        val w = world()
        val opened = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L), transferTerms(fee = 18_000_000L),
                w.playerBases, w.clubBases,
            ),
        )
        val negotiationId = opened.negotiationId!!
        var career = opened.career
        val countered = negotiation(career, negotiationId)
        assertEquals(NegotiationStatus.COUNTERED, countered.status)
        assertEquals(ClubId(2L), countered.lastOfferFromClubId)
        assertTrue(countered.terms.feeEur > 18_000_000L)
        // Reserva é a oferta do comprador (18M), não o pedido do vendedor.
        assertEquals(18_000_000L, FinanceEngine.reservedTransferEur(career, ClubId(1L)))

        // Vendedor não contrapropõe de novo: quem fez a última oferta espera.
        val wrongSide = MarketEngine.counterOffer(
            career, summer, seasonYear, negotiationId, ClubId(2L),
            transferTerms(fee = 25_000_000L), w.playerBases, w.clubBases,
        )
        assertTrue(failureReason(wrongSide).isNotBlank())

        // Comprador contrapropõe 26M: reserva atualiza e vendedor responde.
        val counter = success(
            MarketEngine.counterOffer(
                career, summer, seasonYear, negotiationId, ClubId(1L),
                transferTerms(fee = 26_000_000L), w.playerBases, w.clubBases,
            ),
        )
        career = counter.career
        assertEquals(26_000_000L, FinanceEngine.reservedTransferEur(career, ClubId(1L)))
        assertEquals(NegotiationStatus.COUNTERED, negotiation(career, negotiationId).status)

        // Comprador aceita a contraproposta do vendedor e executa.
        val accepted = success(
            MarketEngine.accept(
                career, summer, seasonYear, negotiationId, ClubId(1L),
                w.playerBases, w.clubBases,
            ),
        )
        career = accepted.career
        assertEquals(ClubId(1L), career.players.getValue(PlayerId(999L)).clubId)
        assertEquals(
            NegotiationStatus.COMPLETED,
            negotiation(career, negotiationId).status,
        )
        assertEquals(0L, FinanceEngine.reservedTransferEur(career, ClubId(1L)))
    }

    @Test
    fun `proposta insultuosa e recusada e libera a reserva`() {
        val w = world()
        val result = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L), transferTerms(fee = 5_000_000L),
                w.playerBases, w.clubBases,
            ),
        )
        assertEquals(
            NegotiationStatus.REJECTED,
            negotiation(result.career, result.negotiationId!!).status,
        )
        assertEquals(0L, FinanceEngine.reservedTransferEur(result.career, ClubId(1L)))
        assertEquals(ClubId(2L), result.career.players.getValue(PlayerId(999L)).clubId)
        assertTrue(result.career.financeLedger.any {
            it.type == FinanceEntryType.NEGOTIATION_RESERVATION_RELEASED
        })
    }

    @Test
    fun `vendedor do usuario espera e aceite do usuario executa`() {
        val w = world(targetClubId = 1L)
        val opened = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(3L), transferTerms(fee = 30_000_000L),
                w.playerBases, w.clubBases,
            ),
        )
        assertEquals(
            NegotiationStatus.OPEN,
            negotiation(opened.career, opened.negotiationId!!).status,
        )
        val accepted = success(
            MarketEngine.accept(
                opened.career, summer, seasonYear, opened.negotiationId!!, ClubId(1L),
                w.playerBases, w.clubBases,
            ),
        )
        assertEquals(ClubId(3L), accepted.career.players.getValue(PlayerId(999L)).clubId)
    }

    @Test
    fun `reserva segura orcamento e recusa libera para outro negocio`() {
        val secondTarget = TestWorld.playerState(
            998L, clubId = 3L, overall = 80, weeklyWageEur = 30_000L,
            role = SquadRole.FIRST_TEAM,
        )
        val secondBase = TestWorld.playerBase(998L, clubId = 3L, overall = 80, weeklyWageEur = 30_000L)
        val w = world(extraPlayers = listOf(secondTarget to secondBase))
        val tightCareer = withFinance(w.career, 1L) {
            it.copy(transferBudgetEur = 35_000_000L)
        }
        val opened = success(
            MarketEngine.openNegotiation(
                tightCareer, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L), transferTerms(fee = 18_000_000L),
                w.playerBases, w.clubBases,
            ),
        )
        // 35M de orçamento - 18M reservados = 17M livres; 20M não cabe.
        val blocked = MarketEngine.openNegotiation(
            opened.career, summer, seasonYear, NegotiationKind.TRANSFER,
            PlayerId(998L), ClubId(1L), transferTerms(fee = 20_000_000L),
            w.playerBases, w.clubBases,
        )
        assertTrue(failureReason(blocked).contains("Orçamento"))

        // Recusar a contraproposta libera a reserva e o outro negócio abre.
        val rejected = success(
            MarketEngine.reject(
                opened.career, summer, opened.negotiationId!!, ClubId(1L),
            ),
        )
        assertEquals(0L, FinanceEngine.reservedTransferEur(rejected.career, ClubId(1L)))
        val second = MarketEngine.openNegotiation(
            rejected.career, summer, seasonYear, NegotiationKind.TRANSFER,
            PlayerId(998L), ClubId(1L), transferTerms(fee = 20_000_000L),
            w.playerBases, w.clubBases,
        )
        assertTrue(second is MarketEngine.MarketResult.Success)
    }

    @Test
    fun `expiracao libera a reserva`() {
        val w = world()
        val opened = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L), transferTerms(fee = 18_000_000L),
                w.playerBases, w.clubBases,
            ),
        )
        assertEquals(18_000_000L, FinanceEngine.reservedTransferEur(opened.career, ClubId(1L)))
        val afterExpiry = MarketEngine.processDay(
            opened.career, summer.plusDays(15), seasonYear,
            w.playerBases, w.clubBases,
            DeterministicRng(1L).stream("market"), aiEnabled = false,
        )
        assertEquals(
            NegotiationStatus.EXPIRED,
            negotiation(afterExpiry, opened.negotiationId!!).status,
        )
        assertEquals(0L, FinanceEngine.reservedTransferEur(afterExpiry, ClubId(1L)))
    }

    @Test
    fun `janela fechada bloqueia transferencia mas nao agente livre`() {
        val freeAgent = TestWorld.playerState(
            997L, clubId = null, overall = 75, withContract = false,
        )
        val freeBase = TestWorld.playerBase(
            997L, clubId = null, overall = 75, weeklyWageEur = 20_000L,
        )
        val w = world(extraPlayers = listOf(freeAgent to freeBase))
        val october = GameDate(2026, 10, 15)

        val blocked = MarketEngine.openNegotiation(
            w.career, october, seasonYear, NegotiationKind.TRANSFER,
            PlayerId(999L), ClubId(1L), transferTerms(fee = 30_000_000L),
            w.playerBases, w.clubBases,
        )
        assertTrue(failureReason(blocked).contains("Janela"))

        val signed = success(
            MarketEngine.openNegotiation(
                w.career, october, seasonYear, NegotiationKind.FREE_AGENT,
                PlayerId(997L), ClubId(1L),
                NegotiationTerms(
                    weeklyWageEur = 30_000L,
                    contractYears = 3,
                    signingBonusEur = 500_000L,
                ),
                w.playerBases, w.clubBases,
            ),
        )
        val player = signed.career.players.getValue(PlayerId(997L))
        assertEquals(ClubId(1L), player.clubId)
        assertEquals(seasonYear + 2, player.contract?.untilSeasonYear)
        // Bônus de assinatura cobrado do caixa e do orçamento.
        assertEquals(99_500_000L, signed.career.clubs.getValue(ClubId(1L)).balanceEur)
        assertEquals(
            500_000L,
            signed.career.clubs.getValue(ClubId(1L)).finance.seasonTransferSpendEur,
        )
    }

    @Test
    fun `agente livre que assina sai do registro de tempo sem clube`() {
        // Regressão: o registro de agente livre (aposentadoria) mantido
        // após a assinatura violava a invariante da carreira e derrubava
        // o avanço do mundo real na primeira contratação de agente livre.
        val freeAgent = TestWorld.playerState(
            997L, clubId = null, overall = 75, withContract = false,
        )
        val freeBase = TestWorld.playerBase(
            997L, clubId = null, overall = 75, weeklyWageEur = 20_000L,
        )
        val w = world(extraPlayers = listOf(freeAgent to freeBase))
        val career = w.career.copy(
            retirement = RetirementState(
                freeAgentSinceEpochDay = mapOf(
                    PlayerId(997L) to GameDate(2026, 7, 1).epochDay,
                ),
            ),
        )
        val signed = success(
            MarketEngine.openNegotiation(
                career, GameDate(2026, 10, 15), seasonYear,
                NegotiationKind.FREE_AGENT,
                PlayerId(997L), ClubId(1L),
                NegotiationTerms(
                    weeklyWageEur = 30_000L,
                    contractYears = 3,
                    signingBonusEur = 500_000L,
                ),
                w.playerBases, w.clubBases,
            ),
        )
        assertEquals(
            ClubId(1L),
            signed.career.players.getValue(PlayerId(997L)).clubId,
        )
        assertTrue(
            signed.career.retirement.freeAgentSinceEpochDay.isEmpty(),
        )
    }

    @Test
    fun `margem salarial nunca e furada em transferencia nem renovacao`() {
        val w = world()
        // Folha do clube 1 = 22 x 15 mil = 330 mil; teto deixa 10 mil de margem.
        val tightCareer = withFinance(w.career, 1L) {
            it.copy(wageBudgetWeeklyEur = 340_000L)
        }
        val blocked = MarketEngine.openNegotiation(
            tightCareer, summer, seasonYear, NegotiationKind.TRANSFER,
            PlayerId(999L), ClubId(1L), transferTerms(fee = 30_000_000L, wage = 40_000L),
            w.playerBases, w.clubBases,
        )
        assertTrue(failureReason(blocked).contains("Margem salarial"))

        // Renovação de 15 mil para 30 mil também não cabe na margem de 10 mil.
        val blockedRenewal = MarketEngine.renewContract(
            tightCareer, summer, seasonYear, PlayerId(100L),
            weeklyWageEur = 30_000L, years = 3, releaseClauseEur = null,
            playerBases = w.playerBases,
        )
        assertTrue(failureReason(blockedRenewal).contains("Margem salarial"))

        // Dentro da margem, renova.
        val renewed = success(
            MarketEngine.renewContract(
                tightCareer, summer, seasonYear, PlayerId(100L),
                weeklyWageEur = 24_000L, years = 3, releaseClauseEur = null,
                playerBases = w.playerBases,
            ),
        )
        assertEquals(
            24_000L,
            renewed.career.players.getValue(PlayerId(100L)).contract?.weeklyWageEur,
        )
    }

    @Test
    fun `elenco do comprador tem teto e do vendedor tem piso`() {
        val fullBuyer = world(buyerSquadCount = 28)
        val blockedByCap = MarketEngine.openNegotiation(
            fullBuyer.career, summer, seasonYear, NegotiationKind.TRANSFER,
            PlayerId(999L), ClubId(1L), transferTerms(fee = 30_000_000L),
            fullBuyer.playerBases, fullBuyer.clubBases,
        )
        assertTrue(failureReason(blockedByCap).contains("comprador"))

        // Vendedor com 17 + alvo = 18: vender cairia para 17.
        val thinSeller = world(sellerSquadCount = 17)
        val blockedByFloor = MarketEngine.openNegotiation(
            thinSeller.career, summer, seasonYear, NegotiationKind.TRANSFER,
            PlayerId(999L), ClubId(1L), transferTerms(fee = 30_000_000L),
            thinSeller.playerBases, thinSeller.clubBases,
        )
        assertTrue(failureReason(blockedByFloor).contains("vendedor"))
    }

    @Test
    fun `parcela futura e paga no vencimento mesmo com caixa negativo`() {
        val w = world()
        val terms = NegotiationTerms(
            feeEur = 30_000_000L,
            upfrontEur = 10_000_000L,
            installmentCount = 2,
            installmentEur = 10_000_000L,
            installmentIntervalMonths = 12,
            weeklyWageEur = 40_000L,
            contractYears = 4,
        )
        val signed = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L), terms, w.playerBases, w.clubBases,
            ),
        )
        var career = signed.career
        assertEquals(90_000_000L, career.clubs.getValue(ClubId(1L)).balanceEur)
        assertEquals(2, career.market.installments.size)
        assertTrue(career.market.installments.none { it.isPaid })

        // Antes do vencimento, nada é pago.
        career = MarketEngine.processDay(
            career, GameDate(2027, 7, 1), seasonYear + 1,
            w.playerBases, w.clubBases,
            DeterministicRng(2L).stream("market"), aiEnabled = false,
        )
        assertTrue(career.market.installments.none { it.isPaid })

        // Caixa negativo não impede o pagamento da parcela vencida.
        career = withBalance(career, 1L, -5_000_000L)
        val sellerBefore = career.clubs.getValue(ClubId(2L)).balanceEur
        career = MarketEngine.processDay(
            career, GameDate(2027, 7, 15), seasonYear + 1,
            w.playerBases, w.clubBases,
            DeterministicRng(2L).stream("market"), aiEnabled = false,
        )
        assertEquals(1, career.market.installments.count { it.isPaid })
        assertEquals(-15_000_000L, career.clubs.getValue(ClubId(1L)).balanceEur)
        assertEquals(
            sellerBefore + 10_000_000L,
            career.clubs.getValue(ClubId(2L)).balanceEur,
        )
        assertTrue(career.financeLedger.any { it.type == FinanceEntryType.INSTALLMENT_PAID })
    }

    private fun loanWorld(): World = world(
        targetOverall = 74,
        targetAge = 20,
        targetWage = 20_000L,
        targetRole = SquadRole.BACKUP,
        targetLoanListed = true,
    )

    private fun loanTerms(
        buyOption: Long? = 10_000_000L,
        obligationMinutes: Int? = null,
    ): NegotiationTerms = NegotiationTerms(
        feeEur = 1_000_000L,
        upfrontEur = 1_000_000L,
        loanWageSharePercent = 70,
        loanBuyOptionEur = buyOption,
        loanBuyObligationMinutes = obligationMinutes,
        loanRecallAllowed = true,
    )

    @Test
    fun `emprestimo divide folha e retorno reverte clube e folha`() {
        val w = loanWorld()
        val buyerBillBefore = FinanceEngine.wageBillWeeklyEur(w.career, ClubId(1L))
        val sellerBillBefore = FinanceEngine.wageBillWeeklyEur(w.career, ClubId(2L))
        val signed = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.LOAN,
                PlayerId(999L), ClubId(1L), loanTerms(), w.playerBases, w.clubBases,
            ),
        )
        var career = signed.career
        val loaned = career.players.getValue(PlayerId(999L))
        assertEquals(ClubId(1L), loaned.clubId)
        assertEquals(ClubId(2L), loaned.loan?.parentClubId)
        assertEquals(seasonYear, loaned.loan?.untilSeasonYear)
        // Receptor paga 70% de 20 mil; origem fica com 30%.
        assertEquals(
            buyerBillBefore + 14_000L,
            FinanceEngine.wageBillWeeklyEur(career, ClubId(1L)),
        )
        assertEquals(
            sellerBillBefore - 14_000L,
            FinanceEngine.wageBillWeeklyEur(career, ClubId(2L)),
        )

        // Fim da temporada do empréstimo: volta e a folha reverte inteira.
        career = MarketEngine.processDay(
            career, GameDate(2027, 7, 1), seasonYear + 1,
            w.playerBases, w.clubBases,
            DeterministicRng(3L).stream("market"), aiEnabled = false,
        )
        val returned = career.players.getValue(PlayerId(999L))
        assertEquals(ClubId(2L), returned.clubId)
        assertEquals(null, returned.loan)
        assertEquals(buyerBillBefore, FinanceEngine.wageBillWeeklyEur(career, ClubId(1L)))
        assertEquals(sellerBillBefore, FinanceEngine.wageBillWeeklyEur(career, ClubId(2L)))
    }

    @Test
    fun `opcao de compra e exercivel durante o emprestimo`() {
        val w = loanWorld()
        val loaned = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.LOAN,
                PlayerId(999L), ClubId(1L), loanTerms(), w.playerBases, w.clubBases,
            ),
        )
        val bought = success(
            MarketEngine.openNegotiation(
                loaned.career, summer.plusDays(7), seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L),
                transferTerms(fee = 10_000_000L, wage = 25_000L, years = 3),
                w.playerBases, w.clubBases,
            ),
        )
        val player = bought.career.players.getValue(PlayerId(999L))
        assertEquals(ClubId(1L), player.clubId)
        assertEquals(null, player.loan)
        assertEquals(25_000L, player.contract?.weeklyWageEur)
    }

    @Test
    fun `recall de janeiro devolve jogador quando a origem precisa`() {
        // Origem com 19 + alvo = 20; emprestar deixa 19 físicos (< 20).
        val w = world(
            sellerSquadCount = 19,
            targetOverall = 74,
            targetAge = 20,
            targetWage = 20_000L,
            targetRole = SquadRole.BACKUP,
            targetLoanListed = true,
        )
        val loaned = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.LOAN,
                PlayerId(999L), ClubId(1L), loanTerms(), w.playerBases, w.clubBases,
            ),
        )
        assertEquals(ClubId(1L), loaned.career.players.getValue(PlayerId(999L)).clubId)
        val january = MarketEngine.processDay(
            loaned.career, GameDate(2027, 1, 15), seasonYear,
            w.playerBases, w.clubBases,
            DeterministicRng(4L).stream("market"), aiEnabled = false,
        )
        val recalled = january.players.getValue(PlayerId(999L))
        assertEquals(ClubId(2L), recalled.clubId)
        assertEquals(null, recalled.loan)
    }

    @Test
    fun `obrigacao de compra executa no fim do emprestimo`() {
        val w = world(
            targetOverall = 74,
            targetAge = 20,
            targetWage = 20_000L,
            targetRole = SquadRole.BACKUP,
            targetLoanListed = true,
            targetStats = SeasonStats(appearances = 20, starts = 18, minutesPlayed = 1_500),
        )
        val loaned = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.LOAN,
                PlayerId(999L), ClubId(1L),
                loanTerms(buyOption = 8_000_000L, obligationMinutes = 1_000),
                w.playerBases, w.clubBases,
            ),
        )
        val afterSeason = MarketEngine.processDay(
            loaned.career, GameDate(2027, 7, 10), seasonYear + 1,
            w.playerBases, w.clubBases,
            DeterministicRng(5L).stream("market"), aiEnabled = false,
        )
        val player = afterSeason.players.getValue(PlayerId(999L))
        assertEquals(ClubId(1L), player.clubId)
        assertEquals(null, player.loan)
        assertTrue(afterSeason.market.history.any {
            it.kind == NegotiationKind.TRANSFER && it.feeEur == 8_000_000L
        })
    }

    @Test
    fun `sell-on e pago ao beneficiario na venda futura`() {
        val w = world(targetSellOnPercent = 20, targetSellOnClubId = 3L)
        val sold = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L), transferTerms(fee = 30_000_000L),
                w.playerBases, w.clubBases,
            ),
        )
        // Beneficiário recebe 20% de 30M; vendedor fica com 30M - 6M.
        assertEquals(106_000_000L, sold.career.clubs.getValue(ClubId(3L)).balanceEur)
        assertEquals(124_000_000L, sold.career.clubs.getValue(ClubId(2L)).balanceEur)
        assertTrue(sold.career.financeLedger.any { it.type == FinanceEntryType.SELL_ON_PAID })
        assertTrue(sold.career.financeLedger.any { it.type == FinanceEntryType.SELL_ON_RECEIVED })
    }

    @Test
    fun `clausula de rescisao forca aceite inclusive do vendedor usuario`() {
        val w = world(targetClubId = 1L, targetClause = 10_000_000L)
        val result = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(3L), transferTerms(fee = 10_000_000L),
                w.playerBases, w.clubBases,
            ),
        )
        assertEquals(ClubId(3L), result.career.players.getValue(PlayerId(999L)).clubId)
        assertEquals(
            NegotiationStatus.COMPLETED,
            negotiation(result.career, result.negotiationId!!).status,
        )
    }

    @Test
    fun `jogador recusa salario muito abaixo e negociacao encerra`() {
        val w = world()
        val result = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L),
                transferTerms(fee = 30_000_000L, wage = 20_000L),
                w.playerBases, w.clubBases,
            ),
        )
        val negotiation = negotiation(result.career, result.negotiationId!!)
        assertEquals(NegotiationStatus.REJECTED, negotiation.status)
        assertTrue(negotiation.history.any { it.response.contains("jogador") })
        assertEquals(ClubId(2L), result.career.players.getValue(PlayerId(999L)).clubId)
        assertEquals(0L, FinanceEngine.reservedTransferEur(result.career, ClubId(1L)))
    }

    @Test
    fun `renovacao valida anos salario e decisao do jogador`() {
        val w = world()
        // Anos fora de 1..5 e salário zero são recusados na validação.
        assertTrue(
            MarketEngine.renewContract(
                w.career, summer, seasonYear, PlayerId(100L),
                weeklyWageEur = 20_000L, years = 6, releaseClauseEur = null,
                playerBases = w.playerBases,
            ) is MarketEngine.MarketResult.Failure,
        )
        assertTrue(
            MarketEngine.renewContract(
                w.career, summer, seasonYear, PlayerId(100L),
                weeklyWageEur = 0L, years = 3, releaseClauseEur = null,
                playerBases = w.playerBases,
            ) is MarketEngine.MarketResult.Failure,
        )

        // Aumento aceito: salário novo e término estendido.
        val renewed = success(
            MarketEngine.renewContract(
                w.career, summer, seasonYear, PlayerId(100L),
                weeklyWageEur = 22_000L, years = 5, releaseClauseEur = 15_000_000L,
                playerBases = w.playerBases,
            ),
        )
        val contract = renewed.career.players.getValue(PlayerId(100L)).contract
        assertEquals(22_000L, contract?.weeklyWageEur)
        assertEquals(seasonYear + 4, contract?.untilSeasonYear)
        assertEquals(15_000_000L, contract?.releaseClauseEur)

        // Corte salarial recusado pelo jogador; contrato intacto.
        val refused = success(
            MarketEngine.renewContract(
                w.career, summer, seasonYear, PlayerId(100L),
                weeklyWageEur = 11_000L, years = 3, releaseClauseEur = null,
                playerBases = w.playerBases,
            ),
        )
        assertEquals(
            NegotiationStatus.REJECTED,
            negotiation(refused.career, refused.negotiationId!!).status,
        )
        assertEquals(
            15_000L,
            refused.career.players.getValue(PlayerId(100L)).contract?.weeklyWageEur,
        )
    }

    @Test
    fun `jovem de elite nao renova sem aumento e salario alto convence na contratacao`() {
        // Jovem de elite (20 anos, potential 88) no clube 1: renovar pelo
        // mesmo salário é recusado; +10% aceita. Réplica da base v1
        // (tools/replica_salarios_renovacao.py) mostrou 185/194 jovens de
        // elite renovando sem aumento antes da alavancagem.
        val young = TestWorld.playerState(
            998L, clubId = 1L, overall = 70, potential = 88, weeklyWageEur = 15_000L,
        ) to TestWorld.playerBase(
            998L, clubId = 1L, overall = 70, potential = 88, age = 20, weeklyWageEur = 15_000L,
        )
        val w = world(extraPlayers = listOf(young))
        val flat = success(
            MarketEngine.renewContract(
                w.career, summer, seasonYear, PlayerId(998L),
                weeklyWageEur = 15_000L, years = 3, releaseClauseEur = null,
                playerBases = w.playerBases,
            ),
        )
        assertEquals(
            NegotiationStatus.REJECTED,
            negotiation(flat.career, flat.negotiationId!!).status,
        )
        val raised = success(
            MarketEngine.renewContract(
                w.career, summer, seasonYear, PlayerId(998L),
                weeklyWageEur = 16_500L, years = 3, releaseClauseEur = null,
                playerBases = w.playerBases,
            ),
        )
        assertEquals(
            16_500L,
            raised.career.players.getValue(PlayerId(998L)).contract?.weeklyWageEur,
        )

        // Jogador-chave caindo de papel no comprador forte: +25% não
        // convence, 2,5x o salário convence (dinheiro não tem teto em 1,25).
        // Oferta de 3 anos, como na réplica de contratação: com o padrão
        // de 4 anos o bônus de duração (+1) virava o score 3 - 3 = 0
        // para aceite e a prova deixava de isolar salário x papel.
        val strong = (0 until 18).map { index ->
            val id = 500L + index
            TestWorld.playerState(id, clubId = 1L, overall = 90) to
                TestWorld.playerBase(id, clubId = 1L, overall = 90)
        }
        val w2 = world(
            buyerSquadCount = 9,
            targetRole = SquadRole.KEY_PLAYER,
            targetClause = 30_000_000L,
            extraPlayers = strong,
        )
        val modest = success(
            MarketEngine.openNegotiation(
                w2.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L),
                transferTerms(fee = 30_000_000L, wage = 37_500L, years = 3),
                w2.playerBases, w2.clubBases,
            ),
        )
        assertEquals(
            NegotiationStatus.REJECTED,
            negotiation(modest.career, modest.negotiationId!!).status,
        )
        val rich = success(
            MarketEngine.openNegotiation(
                w2.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L),
                transferTerms(fee = 30_000_000L, wage = 75_000L, years = 3),
                w2.playerBases, w2.clubBases,
            ),
        )
        assertEquals(ClubId(1L), rich.career.players.getValue(PlayerId(999L)).clubId)
    }

    @Test
    fun `aceite pendente nao fica preso e executa quando a validacao volta`() {
        val freeAgent = TestWorld.playerState(
            997L, clubId = null, overall = 75, withContract = false,
        )
        val freeBase = TestWorld.playerBase(
            997L, clubId = null, overall = 75,
            position = Position.CM, weeklyWageEur = 20_000L,
        )
        // Vendedor com 18 + alvo = 19 físicos.
        val w = world(
            sellerSquadCount = 18,
            extraPlayers = listOf(freeAgent to freeBase),
        )
        val opened = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L), transferTerms(fee = 18_000_000L),
                w.playerBases, w.clubBases,
            ),
        )
        var career = opened.career
        assertEquals(
            NegotiationStatus.COUNTERED,
            negotiation(career, opened.negotiationId!!).status,
        )

        // Clube 3 compra outro jogador do vendedor: elenco cai para 18.
        val otherSale = success(
            MarketEngine.openNegotiation(
                career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(200L), ClubId(3L),
                transferTerms(fee = 5_000_000L, wage = 20_000L, years = 3),
                w.playerBases, w.clubBases,
            ),
        )
        career = otherSale.career
        assertEquals(ClubId(3L), career.players.getValue(PlayerId(200L)).clubId)

        // Aceitar agora não executa (vendedor cairia para 17): fica pendente.
        val accepted = success(
            MarketEngine.accept(
                career, summer.plusDays(1), seasonYear, opened.negotiationId!!, ClubId(1L),
                w.playerBases, w.clubBases,
            ),
        )
        career = accepted.career
        val pending = negotiation(career, opened.negotiationId!!)
        assertEquals(NegotiationStatus.ACCEPTED, pending.status)
        assertTrue(pending.failureReason.contains("vendedor"))
        assertEquals(ClubId(2L), career.players.getValue(PlayerId(999L)).clubId)

        // Vendedor repõe o elenco com agente livre; o retry do dia executa.
        val replacement = success(
            MarketEngine.openNegotiation(
                career, summer.plusDays(1), seasonYear, NegotiationKind.FREE_AGENT,
                PlayerId(997L), ClubId(2L),
                NegotiationTerms(weeklyWageEur = 20_000L, contractYears = 2),
                w.playerBases, w.clubBases,
            ),
        )
        career = replacement.career
        career = MarketEngine.processDay(
            career, summer.plusDays(2), seasonYear,
            w.playerBases, w.clubBases,
            DeterministicRng(6L).stream("market"), aiEnabled = false,
        )
        assertEquals(
            NegotiationStatus.COMPLETED,
            negotiation(career, opened.negotiationId!!).status,
        )
        assertEquals(ClubId(1L), career.players.getValue(PlayerId(999L)).clubId)
    }

    @Test
    fun `saude financeira restringe taxa e aumento de folha`() {
        val freeAgent = TestWorld.playerState(
            997L, clubId = null, overall = 75, withContract = false,
        )
        val freeBase = TestWorld.playerBase(
            997L, clubId = null, overall = 75, weeklyWageEur = 20_000L,
        )
        val w = world(extraPlayers = listOf(freeAgent to freeBase))

        // Caixa de 100 mil contra folha de 330 mil/semana: RESTRICTED.
        // A taxa é bloqueada já pelo teto de caixa do orçamento (saldo
        // abaixo de oito semanas de queima = nada gastável), antes da
        // trava de saúde — pote sem lastro não compra.
        val restrictedCareer = withBalance(w.career, 1L, 100_000L)
        val blockedFee = MarketEngine.openNegotiation(
            restrictedCareer, summer, seasonYear, NegotiationKind.TRANSFER,
            PlayerId(999L), ClubId(1L), transferTerms(fee = 30_000_000L),
            w.playerBases, w.clubBases,
        )
        assertTrue(failureReason(blockedFee).contains("Orçamento"))

        // Sem taxa, agente livre ainda pode aumentar a folha em RESTRICTED.
        val freeSigning = MarketEngine.openNegotiation(
            restrictedCareer, summer, seasonYear, NegotiationKind.FREE_AGENT,
            PlayerId(997L), ClubId(1L),
            NegotiationTerms(weeklyWageEur = 25_000L, contractYears = 2),
            w.playerBases, w.clubBases,
        )
        assertTrue(freeSigning is MarketEngine.MarketResult.Success)

        // Em CRISIS, nem aumento de folha.
        val crisisCareer = withBalance(w.career, 1L, -100_000L)
        val blockedWage = MarketEngine.openNegotiation(
            crisisCareer, summer, seasonYear, NegotiationKind.FREE_AGENT,
            PlayerId(997L), ClubId(1L),
            NegotiationTerms(weeklyWageEur = 25_000L, contractYears = 2),
            w.playerBases, w.clubBases,
        )
        assertTrue(failureReason(blockedWage).contains("Saúde financeira"))
    }

    @Test
    fun `retirar proposta e recusar respeitam quem fez a ultima oferta`() {
        val w = world()
        val opened = success(
            MarketEngine.openNegotiation(
                w.career, summer, seasonYear, NegotiationKind.TRANSFER,
                PlayerId(999L), ClubId(1L), transferTerms(fee = 18_000_000L),
                w.playerBases, w.clubBases,
            ),
        )
        // Última oferta é do vendedor: comprador recusa, não retira.
        val wrongWithdraw = MarketEngine.withdraw(
            opened.career, summer, opened.negotiationId!!, ClubId(1L),
        )
        assertTrue(wrongWithdraw is MarketEngine.MarketResult.Failure)
        // Vendedor retira a própria contraproposta: encerra e libera reserva.
        val withdrawn = success(
            MarketEngine.withdraw(
                opened.career, summer, opened.negotiationId!!, ClubId(2L),
            ),
        )
        assertEquals(
            NegotiationStatus.WITHDRAWN,
            negotiation(withdrawn.career, opened.negotiationId!!).status,
        )
        assertEquals(0L, FinanceEngine.reservedTransferEur(withdrawn.career, ClubId(1L)))
    }

    // ------------------------------------------------------------------
    // IA do mundo
    // ------------------------------------------------------------------

    private fun aiWorld(clubCount: Int = 12): World {
        val clubs = (1L..clubCount.toLong()).map { TestWorld.club(it) }
        var players = emptyMap<PlayerId, PlayerCareerState>()
        var bases = emptyMap<PlayerId, PlayerBase>()
        for (clubId in 1L..clubCount.toLong()) {
            val overall = 68 + (clubId % 12L).toInt()
            val (squad, squadBases) = TestWorld.squad(
                clubId, firstId = clubId * 1000L, count = 22, overall = overall,
            )
            players = players + squad
            bases = bases + squadBases
        }
        return World(
            career = TestWorld.career(clubs.map { it.first }, players, currentClubId = 1L),
            playerBases = bases,
            clubBases = clubs.associate { it.second.id to it.second },
        )
    }

    private fun assertWorldInvariants(career: CareerState) {
        for (clubId in career.clubs.keys) {
            val size = MarketEngine.squadSize(career, clubId)
            assertTrue(
                "elenco profissional $size fora de 18..28",
                size in MarketEngine.MIN_SQUAD_SIZE..MarketEngine.MAX_SQUAD_SIZE,
            )
            assertTrue(
                "folha acima do teto no clube ${clubId.value}",
                FinanceEngine.wageBillWeeklyEur(career, clubId) <=
                    career.clubs.getValue(clubId).finance.wageBudgetWeeklyEur,
            )
        }
    }

    @Test
    fun `ia gira o mundo no verao com volume alvo e sem furar invariantes`() {
        val w = aiWorld()
        val afterDay = MarketEngine.processDay(
            w.career, summer, seasonYear, w.playerBases, w.clubBases,
            DeterministicRng(7L).stream("market"), aiEnabled = true,
        )
        val openedCount = afterDay.market.negotiations.size
        assertTrue("volume de verão fora de 3..5: $openedCount", openedCount in 3..5)
        assertTrue(afterDay.market.negotiations.none { it.buyerClubId == ClubId(1L) })
        assertWorldInvariants(afterDay)

        // Dez dias de janela: mundo continua girando sem furar margem/elenco.
        var career = afterDay
        val rng = DeterministicRng(7L).stream("market")
        for (day in 1..10) {
            career = MarketEngine.processDay(
                career, summer.plusDays(day), seasonYear, w.playerBases, w.clubBases,
                rng, aiEnabled = true,
            )
            assertWorldInvariants(career)
        }
        assertTrue(
            "mundo não girou em 10 dias",
            career.market.history.isNotEmpty(),
        )
    }

    @Test
    fun `ia em janeiro tem cerca de um terco do volume do verao`() {
        val w = aiWorld()
        val afterDay = MarketEngine.processDay(
            w.career, GameDate(2027, 1, 15), seasonYear, w.playerBases, w.clubBases,
            DeterministicRng(11L).stream("market"), aiEnabled = true,
        )
        val openedCount = afterDay.market.negotiations.size
        assertTrue("volume de janeiro fora de 1..2: $openedCount", openedCount in 1..2)
        assertWorldInvariants(afterDay)
    }

    @Test
    fun `ia nao remexe no mesmo jogador dentro da quarentena de 180 dias`() {
        // Réplica do ritmo (tools/replica_ritmo_mercado_ia.py): sem
        // quarentena, 120,6 movimentações repetidas do mesmo jogador
        // por temporada financiavam a próxima compra com a venda dele.
        val w = aiWorld()
        var career = w.career
        val rng = DeterministicRng(7L).stream("market")
        for (day in 0 until 45) {
            career = MarketEngine.processDay(
                career, summer.plusDays(day), seasonYear, w.playerBases,
                w.clubBases, rng, aiEnabled = true,
            )
        }
        assertTrue("mundo não girou em 45 dias", career.market.history.isNotEmpty())
        val movesByPlayer = career.market.history
            .filter { it.kind != NegotiationKind.RENEWAL }
            .groupBy { it.playerId }
        for ((playerId, records) in movesByPlayer) {
            val days = records.map { it.epochDay }.sorted()
            for (i in 1 until days.size) {
                assertTrue(
                    "jogador ${playerId.value} se moveu duas vezes em " +
                        "${days[i] - days[i - 1]} dias",
                    days[i] - days[i - 1] >= 180L,
                )
            }
        }
        assertWorldInvariants(career)
    }

    @Test
    fun `ia considera agente livre dentro da janela sem inundar o mercado`() {
        // Réplica do ritmo: sem bônus pela taxa evitada, a IA absorvia
        // agentes livres só fora da janela (74,5/temporada, nenhum
        // dentro). Com necessidade e margem, livre entra na janela
        // como minoria das movimentações, mesma validação do usuário.
        val w = aiWorld()
        var players = w.career.players
        var bases = w.playerBases
        val positions = listOf(
            Position.GK, Position.CB, Position.CM, Position.ST,
        )
        for (index in 0 until 24) {
            val id = 900_000L + index
            val position = positions[index % positions.size]
            players = players + (PlayerId(id) to TestWorld.playerState(
                id = id, clubId = null, overall = 76,
                weeklyWageEur = 20_000L, withContract = false,
            ))
            bases = bases + (PlayerId(id) to TestWorld.playerBase(
                id = id, clubId = null, overall = 76, age = 26,
                position = position, weeklyWageEur = 20_000L,
            ))
        }
        var career = w.career.copy(players = players)
        val rng = DeterministicRng(7L).stream("market")
        for (day in 0 until 30) {
            career = MarketEngine.processDay(
                career, summer.plusDays(day), seasonYear, bases,
                w.clubBases, rng, aiEnabled = true,
            )
            assertWorldInvariants(career)
        }
        val freeInWindow = career.market.history.count {
            it.kind == NegotiationKind.FREE_AGENT
        }
        assertTrue(
            "nenhum agente livre absorvido dentro da janela de verão",
            freeInWindow > 0,
        )
        assertTrue(
            "agentes livres inundaram a janela: $freeInWindow de " +
                "${career.market.history.size} movimentações",
            freeInWindow * 2 <= career.market.history.size,
        )
    }

    @Test
    fun `ia e deterministica pela seed do rng`() {
        val first = aiWorld()
        val second = aiWorld()
        val runA = MarketEngine.processDay(
            first.career, summer, seasonYear, first.playerBases, first.clubBases,
            DeterministicRng(99L).stream("market"), aiEnabled = true,
        )
        val runB = MarketEngine.processDay(
            second.career, summer, seasonYear, second.playerBases, second.clubBases,
            DeterministicRng(99L).stream("market"), aiEnabled = true,
        )
        assertEquals(
            runA.market.negotiations.map { Triple(it.buyerClubId, it.playerId, it.status) },
            runB.market.negotiations.map { Triple(it.buyerClubId, it.playerId, it.status) },
        )
        assertEquals(runA.market.history, runB.market.history)
        assertEquals(
            runA.players.mapValues { it.value.clubId },
            runB.players.mapValues { it.value.clubId },
        )
    }

    @Test
    fun `cpu renova contrato vencendo e nao toca no clube do usuario`() {
        val clubs = listOf(TestWorld.club(1L), TestWorld.club(2L))
        val (squad1, bases1) = TestWorld.squad(1L, firstId = 100L, count = 22)
        val (squad2raw, bases2) = TestWorld.squad(2L, firstId = 200L, count = 22)
        // Elenco da CPU com contrato vencendo na próxima temporada.
        val squad2 = squad2raw.mapValues { (_, player) ->
            player.copy(
                contract = player.contract?.copy(untilSeasonYear = seasonYear + 1),
            )
        }
        val squad1Expiring = squad1.mapValues { (_, player) ->
            player.copy(
                contract = player.contract?.copy(untilSeasonYear = seasonYear + 1),
            )
        }
        var career = TestWorld.career(
            clubs = clubs.map { it.first },
            players = squad1Expiring + squad2,
            currentClubId = 1L,
        )
        val playerBases = bases1 + bases2
        val clubBases = clubs.associate { it.second.id to it.second }
        // Uma semana de dias garante a revisão semanal do clube da CPU.
        for (offset in 0 until 7) {
            career = MarketEngine.processDay(
                career, GameDate(2026, 10, 5).plusDays(offset), seasonYear,
                playerBases, clubBases,
                DeterministicRng(7L).stream("market"), aiEnabled = true,
            )
        }
        val renewedCpu = career.players.values.count {
            it.clubId == ClubId(2L) &&
                (it.contract?.untilSeasonYear ?: 0) > seasonYear + 1
        }
        assertTrue("CPU não renovou ninguém: $renewedCpu", renewedCpu >= 1)
        assertTrue(
            career.market.negotiations.any { it.kind == NegotiationKind.RENEWAL },
        )
        // Clube do usuário: nenhum contrato mexido pela IA.
        assertTrue(
            career.players.values
                .filter { it.clubId == ClubId(1L) }
                .all { it.contract?.untilSeasonYear == seasonYear + 1 },
        )
    }
}
