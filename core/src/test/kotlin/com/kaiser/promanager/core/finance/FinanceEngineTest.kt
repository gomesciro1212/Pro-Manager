package com.kaiser.promanager.core.finance

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.market.TestWorld
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.DevelopmentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.FinancialHealth
import com.kaiser.promanager.core.model.LoanState
import com.kaiser.promanager.core.model.MarketState
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.OfferRecord
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceEngineTest {

    private val date = GameDate(2026, 8, 3) // segunda-feira

    /** Dois clubes com elenco; clube 1 é o do treinador. */
    private fun twoClubCareer(): CareerState {
        val (club1, _) = TestWorld.club(1L)
        val (club2, _) = TestWorld.club(2L)
        val (squad1, _) = TestWorld.squad(1L, firstId = 100L, count = 22)
        val (squad2, _) = TestWorld.squad(2L, firstId = 200L, count = 22)
        return TestWorld.career(listOf(club1, club2), squad1 + squad2, currentClubId = 1L)
    }

    @Test
    fun `folha soma salarios e divide emprestimo sem perder euro`() {
        val (club1, _) = TestWorld.club(1L)
        val (club2, _) = TestWorld.club(2L)
        val own = TestWorld.playerState(1L, clubId = 1L, weeklyWageEur = 10_000L)
        // Emprestado do clube 2 para o 1: receptor paga 70% de 10.001.
        val loanedIn = TestWorld.playerState(
            2L, clubId = 1L, weeklyWageEur = 10_001L,
            loan = LoanState(parentClubId = ClubId(2L), untilSeasonYear = 2027, wageSharePercent = 70),
        )
        val career = TestWorld.career(
            listOf(club1, club2),
            mapOf(PlayerId(1L) to own, PlayerId(2L) to loanedIn),
        )
        val receiverBill = FinanceEngine.wageBillWeeklyEur(career, ClubId(1L))
        val parentBill = FinanceEngine.wageBillWeeklyEur(career, ClubId(2L))
        assertEquals(10_000L + 7_000L, receiverBill)
        assertEquals(3_001L, parentBill)
        // Os dois lados somam o salário integral, sem euro criado ou perdido.
        assertEquals(20_001L, receiverBill + parentBill)
    }

    @Test
    fun `reserva e a ultima proposta do comprador e reduz o orcamento disponivel`() {
        val career = twoClubCareer()
        val buyerTerms = NegotiationTerms(feeEur = 5_000_000L, upfrontEur = 5_000_000L)
        val sellerCounter = NegotiationTerms(feeEur = 8_000_000L, upfrontEur = 8_000_000L)
        val negotiation = NegotiationState(
            id = 1L,
            kind = NegotiationKind.TRANSFER,
            playerId = PlayerId(200L),
            buyerClubId = ClubId(1L),
            sellerClubId = ClubId(2L),
            status = NegotiationStatus.COUNTERED,
            terms = sellerCounter,
            openedEpochDay = date.epochDay,
            expiresEpochDay = date.plusDays(14).epochDay,
            lastOfferFromClubId = ClubId(2L),
            history = listOf(
                OfferRecord(date.epochDay, ClubId(1L), buyerTerms, "proposta aberta"),
                OfferRecord(date.epochDay, ClubId(2L), sellerCounter, "contraproposta"),
            ),
        )
        val withNegotiation = career.copy(
            market = MarketState(negotiations = listOf(negotiation), nextNegotiationId = 2L),
        )
        // Reserva = 5M da proposta do comprador, não 8M do pedido do vendedor.
        assertEquals(5_000_000L, FinanceEngine.reservedTransferEur(withNegotiation, ClubId(1L)))
        assertEquals(
            60_000_000L - 5_000_000L,
            FinanceEngine.availableTransferBudgetEur(withNegotiation, ClubId(1L)),
        )
        // Margem salarial: teto de 2M menos 22 x 15 mil.
        assertEquals(
            2_000_000L - 22L * 15_000L,
            FinanceEngine.wageMarginWeeklyEur(withNegotiation, ClubId(1L)),
        )
    }

    @Test
    fun `ledger e idempotente por chave e saldo fecha com a soma dos lancamentos`() {
        var career = twoClubCareer()
        val opening = career.clubs.getValue(ClubId(1L)).balanceEur
        career = FinanceEngine.post(
            career, "abertura:1", date, ClubId(1L),
            FinanceEntryType.OPENING_BALANCE, 0L,
        )
        career = FinanceEngine.post(
            career, "premio:1", date, ClubId(1L),
            FinanceEntryType.PRIZE_INCOME, 3_000_000L,
        )
        // Repetir a mesma chave não lança de novo.
        val repeated = FinanceEngine.post(
            career, "premio:1", date, ClubId(1L),
            FinanceEntryType.PRIZE_INCOME, 3_000_000L,
        )
        assertEquals(career, repeated)
        career = FinanceEngine.post(
            career, "taxa:1", date, ClubId(1L),
            FinanceEntryType.TRANSFER_FEE_PAID, -5_000_000L,
        )
        val entries = career.financeLedger.filter { it.clubId == ClubId(1L) }
        assertEquals(3, entries.size)
        assertEquals(
            opening + entries.sumOf { it.amountEur },
            career.clubs.getValue(ClubId(1L)).balanceEur,
        )
        assertEquals(
            career.clubs.getValue(ClubId(1L)).balanceEur,
            entries.last().balanceAfterEur,
        )
    }

    @Test
    fun `semana cobra folha patrocinio e operacao uma vez por semana`() {
        val (club1, _) = TestWorld.club(
            1L,
            balanceEur = 1_000_000L,
            sponsorWeeklyIncomeEur = 100_000L,
            operatingCostWeeklyEur = 50_000L,
        )
        val (squad1, _) = TestWorld.squad(1L, firstId = 100L, count = 20, weeklyWageEur = 10_000L)
        val career = TestWorld.career(listOf(club1), squad1)

        val afterWeek = FinanceEngine.processWeekly(career, date, TestWorld.SEASON_YEAR)
        // 1.000.000 - 200.000 (folha) + 100.000 (patrocínio) - 50.000 (operação)
        assertEquals(850_000L, afterWeek.clubs.getValue(ClubId(1L)).balanceEur)

        // Outro dia da mesma semana não cobra de novo.
        val sameWeek = FinanceEngine.processWeekly(
            afterWeek, date.plusDays(3), TestWorld.SEASON_YEAR,
        )
        assertEquals(afterWeek, sameWeek)

        // Semana seguinte cobra de novo; caixa negativo não é clampado.
        var drained = afterWeek
        repeat(6) { week ->
            drained = FinanceEngine.processWeekly(
                drained, date.plusDays(7 * (week + 1)), TestWorld.SEASON_YEAR,
            )
        }
        assertTrue(drained.clubs.getValue(ClubId(1L)).balanceEur < 0L)
    }

    @Test
    fun `bilheteria depende de capacidade preco e forma e e idempotente`() {
        val (club1, base1) = TestWorld.club(1L, balanceEur = 0L, ticketPriceEur = 40L)
        val (club2, base2) = TestWorld.club(2L)
        val (squad1, _) = TestWorld.squad(1L, firstId = 100L, count = 22)
        val (squad2, _) = TestWorld.squad(2L, firstId = 200L, count = 22)
        val career = TestWorld.career(listOf(club1, club2), squad1 + squad2)
        val match = ScheduledMatch(
            id = "1:2027:league:1:1:2",
            competitionId = CompetitionId(1L),
            seasonYear = TestWorld.SEASON_YEAR,
            stage = MatchStage.LEAGUE,
            round = 1,
            date = date,
            homeClubId = ClubId(1L),
            awayClubId = ClubId(2L),
        )
        val clubBases = mapOf(ClubId(1L) to base1, ClubId(2L) to base2)
        val afterMatch = FinanceEngine.matchdayTicketIncome(career, match, clubBases)
        val income = afterMatch.clubs.getValue(ClubId(1L)).balanceEur
        assertTrue("bilheteria positiva", income > 0L)
        // Público não passa da capacidade: receita máxima = 30.000 x 40.
        assertTrue(income <= 30_000L * 40L)
        // Mesmo jogo de novo não paga duas vezes.
        assertEquals(afterMatch, FinanceEngine.matchdayTicketIncome(afterMatch, match, clubBases))

        // Elenco em forma máxima lota mais que elenco em forma mínima.
        val hotSquad = squad1.mapValues { (_, player) -> player.copy(form = 100) }
        val coldSquad = squad1.mapValues { (_, player) -> player.copy(form = 0) }
        val hot = FinanceEngine.matchdayTicketIncome(
            TestWorld.career(listOf(club1, club2), hotSquad + squad2), match, clubBases,
        ).clubs.getValue(ClubId(1L)).balanceEur
        val cold = FinanceEngine.matchdayTicketIncome(
            TestWorld.career(listOf(club1, club2), coldSquad + squad2), match, clubBases,
        ).clubs.getValue(ClubId(1L)).balanceEur
        assertTrue(hot > cold)
    }

    @Test
    fun `saude financeira sobe a escada e restringe taxa e folha`() {
        fun careerWithBalance(balance: Long): CareerState {
            val (club, _) = TestWorld.club(
                1L,
                balanceEur = balance,
                sponsorWeeklyIncomeEur = 0L,
                operatingCostWeeklyEur = 0L,
            )
            val (squad, _) = TestWorld.squad(1L, firstId = 100L, count = 20, weeklyWageEur = 10_000L)
            return TestWorld.career(listOf(club), squad)
        }
        // Queima semanal 200 mil; referência = 8 semanas = 1,6M.
        assertEquals(
            FinancialHealth.HEALTHY,
            FinanceEngine.healthFor(careerWithBalance(2_000_000L), ClubId(1L)),
        )
        assertEquals(
            FinancialHealth.WATCH,
            FinanceEngine.healthFor(careerWithBalance(1_000_000L), ClubId(1L)),
        )
        val restricted = FinanceEngine.healthFor(careerWithBalance(100_000L), ClubId(1L))
        assertEquals(FinancialHealth.RESTRICTED, restricted)
        assertTrue(!restricted.canPayTransferFees)
        assertTrue(restricted.canIncreaseWageBill)

        val crisis = FinanceEngine.healthFor(careerWithBalance(-100_000L), ClubId(1L))
        assertEquals(FinancialHealth.CRISIS, crisis)
        assertTrue(!crisis.canPayTransferFees)
        assertTrue(!crisis.canIncreaseWageBill)

        assertEquals(
            FinancialHealth.ADMINISTRATION,
            FinanceEngine.healthFor(careerWithBalance(-5_000_000L), ClubId(1L)),
        )
    }

    @Test
    fun `queima da saude inclui academia e operacao cobradas toda semana`() {
        val (club, _) = TestWorld.club(
            1L,
            balanceEur = 2_000_000L,
            sponsorWeeklyIncomeEur = 0L,
            operatingCostWeeklyEur = 50_000L,
        )
        val (squad, _) = TestWorld.squad(1L, firstId = 100L, count = 20, weeklyWageEur = 10_000L)
        val base = TestWorld.career(listOf(club), squad)
        // Sem academia configurada: queima = 200 mil de folha + 50 mil
        // de operação; referência = 8 x 250 mil = 2,0M -> HEALTHY.
        assertEquals(FinancialHealth.HEALTHY, FinanceEngine.healthFor(base, ClubId(1L)))
        // Academia nível 3 com investimento de 12 mil: custo semanal de
        // 12.000 + 9 x 400 + diretor (60 x 15, sem gestão) = 16.500.
        // A referência sobe para 8 x 266.500 = 2.132.000 e o mesmo caixa
        // cai para WATCH — custo cobrado não pode ser invisível à saúde.
        val withAcademy = base.copy(
            development = DevelopmentState(
                clubs = mapOf(
                    ClubId(1L) to ClubDevelopmentState(
                        clubId = ClubId(1L),
                        academyLevel = 3,
                        youthCoachQuality = 60,
                        academyInvestmentWeeklyEur = 12_000L,
                    ),
                ),
            ),
        )
        assertEquals(
            FinancialHealth.WATCH,
            FinanceEngine.healthFor(withAcademy, ClubId(1L)),
        )
    }

    @Test
    fun `administracao recebe aporte uma vez por temporada e recupera com o caixa`() {
        val (club, _) = TestWorld.club(1L, balanceEur = -100_000L, boardConfidence = 60)
        val (squad, _) = TestWorld.squad(1L, firstId = 100L, count = 20, weeklyWageEur = 10_000L)
        val career = TestWorld.career(listOf(club), squad)

        // Caixa só negativo é CRISIS: dívida visível, confiança cai,
        // mas diretoria não aporta — resgate é só em administração.
        val crisis = FinanceEngine.applyHealthConsequences(career, date, TestWorld.SEASON_YEAR)
        val crisisClub = crisis.clubs.getValue(ClubId(1L))
        assertEquals(FinancialHealth.CRISIS, crisisClub.finance.health)
        assertEquals(-100_000L, crisisClub.balanceEur)
        assertTrue(crisisClub.boardConfidence < 60)
        assertEquals(
            0,
            crisis.financeLedger.count { it.type == FinanceEntryType.BOARD_INJECTION },
        )

        // Afundou além de metade dos compromissos (queima 200 mil/semana,
        // referência 1,6M): ADMINISTRATION recebe o aporte.
        val sunk = crisis.copy(
            clubs = crisis.clubs + (ClubId(1L) to crisisClub.copy(balanceEur = -900_000L)),
        )
        val rescued = FinanceEngine.applyHealthConsequences(sunk, date, TestWorld.SEASON_YEAR)
        val rescuedClub = rescued.clubs.getValue(ClubId(1L))
        // Aporte cobre o déficit e dá fôlego; confiança caiu pela crise.
        assertTrue(rescuedClub.balanceEur > 0L)
        assertTrue(rescuedClub.boardConfidence < 60)
        assertEquals(
            1,
            rescued.financeLedger.count { it.type == FinanceEntryType.BOARD_INJECTION },
        )
        assertTrue(rescuedClub.finance.health != FinancialHealth.CRISIS)

        // Recaída em administração na mesma temporada não gera segundo aporte.
        val relapsed = rescued.copy(
            clubs = rescued.clubs + (ClubId(1L) to rescuedClub.copy(balanceEur = -900_000L)),
        )
        val secondTry = FinanceEngine.applyHealthConsequences(
            relapsed, date.plusDays(7), TestWorld.SEASON_YEAR,
        )
        assertEquals(
            1,
            secondTry.financeLedger.count { it.type == FinanceEntryType.BOARD_INJECTION },
        )
        assertEquals(-900_000L, secondTry.clubs.getValue(ClubId(1L)).balanceEur)

        // Temporada seguinte, novo aporte é permitido.
        val nextSeason = FinanceEngine.applyHealthConsequences(
            secondTry, date.plusDays(365), TestWorld.SEASON_YEAR + 1,
        )
        assertEquals(
            2,
            nextSeason.financeLedger.count { it.type == FinanceEntryType.BOARD_INJECTION },
        )

        // Caixa volta de verdade: saúde melhora e confiança se recupera.
        val rich = secondTry.copy(
            clubs = secondTry.clubs + (
                ClubId(1L) to secondTry.clubs.getValue(ClubId(1L)).copy(balanceEur = 10_000_000L)
                ),
        )
        val recovered = FinanceEngine.applyHealthConsequences(rich, date.plusDays(14), TestWorld.SEASON_YEAR)
        val recoveredClub = recovered.clubs.getValue(ClubId(1L))
        assertEquals(FinancialHealth.HEALTHY, recoveredClub.finance.health)
        assertTrue(
            recoveredClub.boardConfidence >
                secondTry.clubs.getValue(ClubId(1L)).boardConfidence,
        )
    }

    @Test
    fun `orcamento disponivel tem teto de caixa acima de oito semanas de queima`() {
        // Queima de 200 mil/semana (20 x 10 mil, sem patrocínio/operação):
        // lastro = saldo - 1,6M. Pote de 60M sem caixa não é gastável.
        val (club, _) = TestWorld.club(
            1L, balanceEur = 10_000_000L, transferBudgetEur = 60_000_000L,
        )
        val (squad, _) = TestWorld.squad(
            1L, firstId = 100L, count = 20, weeklyWageEur = 10_000L,
        )
        val career = TestWorld.career(listOf(club), squad)
        assertEquals(
            8_400_000L,
            FinanceEngine.availableTransferBudgetEur(career, ClubId(1L)),
        )

        // Caixa abaixo das oito semanas de queima: nada gastável.
        val dry = career.copy(
            clubs = career.clubs + (ClubId(1L) to club.copy(balanceEur = 1_000_000L)),
        )
        assertEquals(
            0L,
            FinanceEngine.availableTransferBudgetEur(dry, ClubId(1L)),
        )

        // Caixa de sobra: vale o pote, como antes.
        val rich = career.copy(
            clubs = career.clubs + (ClubId(1L) to club.copy(balanceEur = 100_000_000L)),
        )
        assertEquals(
            60_000_000L,
            FinanceEngine.availableTransferBudgetEur(rich, ClubId(1L)),
        )

        // Já comprometido além do pote continua negativo (leitura honesta):
        // o teto de caixa limita o positivo, não esconde o estouro.
        val overspent = rich.copy(
            clubs = rich.clubs + (
                ClubId(1L) to club.copy(
                    balanceEur = 100_000_000L,
                    finance = club.finance.copy(
                        transferBudgetEur = 1_000_000L,
                        seasonTransferSpendEur = 2_000_000L,
                    ),
                )
                ),
        )
        assertEquals(
            -1_000_000L,
            FinanceEngine.availableTransferBudgetEur(overspent, ClubId(1L)),
        )
    }

    @Test
    fun `aporte cobre deficit mais doze semanas de queima com piso de 750 mil`() {
        // Queima de 200 mil/semana: colchão de 12 semanas = 2,4M.
        val (club, _) = TestWorld.club(1L, balanceEur = -900_000L)
        val (squad, _) = TestWorld.squad(
            1L, firstId = 100L, count = 20, weeklyWageEur = 10_000L,
        )
        val career = TestWorld.career(listOf(club), squad)
        val rescued = FinanceEngine.applyHealthConsequences(
            career, date, TestWorld.SEASON_YEAR,
        )
        val injection = rescued.financeLedger.single {
            it.type == FinanceEntryType.BOARD_INJECTION
        }
        assertEquals(900_000L + 2_400_000L, injection.amountEur)
        assertEquals(2_400_000L, rescued.clubs.getValue(ClubId(1L)).balanceEur)

        // Queima pequena (só operação de 10 mil/semana, sem elenco):
        // vale o piso de €750 mil de fôlego.
        val (small, _) = TestWorld.club(
            2L, balanceEur = -600_000L, operatingCostWeeklyEur = 10_000L,
        )
        val smallCareer = TestWorld.career(listOf(small), emptyMap())
        val smallRescued = FinanceEngine.applyHealthConsequences(
            smallCareer, date, TestWorld.SEASON_YEAR,
        )
        val smallInjection = smallRescued.financeLedger.single {
            it.type == FinanceEntryType.BOARD_INJECTION
        }
        assertEquals(600_000L + 750_000L, smallInjection.amountEur)
        assertEquals(750_000L, smallRescued.clubs.getValue(ClubId(2L)).balanceEur)
    }

    @Test
    fun `politicas de premio cobrem as 8 ligas e os estaduais na escala certa`() {
        val policies = PrizePolicies.defaults()
        assertEquals(16, policies.size)
        for (definition in CompetitionDefinitions.ALL) {
            assertTrue("sem política para ${definition.name}", policies.containsKey(definition.id))
        }
        val premier = policies.getValue(CompetitionDefinitions.PREMIER_LEAGUE.id)
        val premierChampion = premier.prizeFor(position = 1, clubCount = 20, isChampion = true)
        val premierLast = premier.prizeFor(position = 20, clubCount = 20, isChampion = false)
        assertTrue(premierChampion > premierLast)

        // Premier League no topo de todas as ligas.
        for (league in CompetitionDefinitions.LEAGUES) {
            if (league.id == CompetitionDefinitions.PREMIER_LEAGUE.id) continue
            val policy = policies.getValue(league.id)
            val championPrize = policy.prizeFor(
                position = 1,
                clubCount = league.expectedClubCount,
                isChampion = true,
            )
            assertTrue("${league.name} acima da Premier League", championPrize < premierChampion)
        }

        // Estadual modesto: campeão fatura menos que o último da Premier League.
        val estadual = policies.getValue(CompetitionDefinitions.ESTADUAIS.first().id)
        assertTrue(estadual.prizeFor(1, 6, isChampion = true) < premierLast)
    }

    @Test
    fun `premios recalibrados pela economia anual medida`() {
        // Valores da recalibração de 17 dez 2026 (tools/medir_economia_anual.py):
        // distribuição achatada, quartil inferior perto de zero e mediana
        // com folga modesta; mudar constante exige remediar e atualizar aqui.
        val policies = PrizePolicies.defaults()
        fun champion(league: com.kaiser.promanager.core.competition.CompetitionDefinition) =
            policies.getValue(league.id).prizeFor(1, league.expectedClubCount, true)
        fun last(league: com.kaiser.promanager.core.competition.CompetitionDefinition) =
            policies.getValue(league.id)
                .prizeFor(league.expectedClubCount, league.expectedClubCount, false)
        assertEquals(56_000_000L, champion(CompetitionDefinitions.PREMIER_LEAGUE))
        assertEquals(27_000_000L, last(CompetitionDefinitions.PREMIER_LEAGUE))
        assertEquals(43_700_000L, champion(CompetitionDefinitions.SERIE_A))
        assertEquals(34_000_000L, last(CompetitionDefinitions.SERIE_A))
        assertEquals(23_600_000L, champion(CompetitionDefinitions.BRASILEIRAO))
        assertEquals(5_950_000L, champion(CompetitionDefinitions.MLS))
        // Pote total das 8 ligas: €2.846 mi (antes €6.506 mi).
        var pool = 0L
        for (league in CompetitionDefinitions.LEAGUES) {
            val policy = policies.getValue(league.id)
            for (position in 1..league.expectedClubCount) {
                pool += policy.prizeFor(position, league.expectedClubCount, position == 1)
            }
        }
        assertEquals(2_846_150_000L, pool)
    }
}
