package com.kaiser.promanager.core.manager

import com.kaiser.promanager.core.model.ClubEmploymentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ClubTenure
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.CpuManager
import com.kaiser.promanager.core.model.JobObjective
import com.kaiser.promanager.core.model.JobOfferStatus
import com.kaiser.promanager.core.model.ManagerAward
import com.kaiser.promanager.core.model.ManagerCareerHistory
import com.kaiser.promanager.core.model.ManagerEffectKind
import com.kaiser.promanager.core.model.ManagerIdentity
import com.kaiser.promanager.core.model.ManagerMarketState
import com.kaiser.promanager.core.model.ManagerSeasonRecord
import com.kaiser.promanager.core.model.TenureEndReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ManagerCareerEngineTest {

    private val day = 20_700L
    private val middlesbrough = ClubId(12L)
    private val bigClub = ClubId(5L)
    private val smallClub = ClubId(30L)
    private val otherClub = ClubId(40L)

    private fun history(reputation: Int = 55): ManagerCareerHistory =
        ManagerCareerHistory(
            identity = ManagerIdentity(
                managerId = "user",
                name = "Kaiser",
                nationalityCode = "BRA",
            ),
            reputation = reputation,
            tenures = listOf(
                ClubTenure(
                    clubId = middlesbrough,
                    clubName = "Middlesbrough",
                    startedEpochDay = day - 300L,
                ),
            ),
        )

    private fun employedMarket(): ManagerMarketState = ManagerMarketState(
        userManagerId = "user",
        clubs = listOf(
            ClubEmploymentState(
                clubId = middlesbrough,
                clubName = "Middlesbrough",
                clubReputation = 62,
                leagueTier = 2,
                managerId = "user",
            ),
            ClubEmploymentState(
                clubId = bigClub,
                clubName = "Clube Grande",
                clubReputation = 84,
                leagueTier = 1,
                managerId = null,
                vacancySinceEpochDay = day - 2L,
            ),
            ClubEmploymentState(
                clubId = smallClub,
                clubName = "Clube Pequeno",
                clubReputation = 38,
                leagueTier = 2,
                managerId = null,
                vacancySinceEpochDay = day - 2L,
            ),
            ClubEmploymentState(
                clubId = otherClub,
                clubName = "Outro Clube",
                clubReputation = 58,
                leagueTier = 1,
                managerId = "cpu-1",
            ),
        ),
        cpuManagers = listOf(
            CpuManager(
                managerId = "cpu-1",
                name = "Treinador Um",
                reputation = 57,
                currentClubId = otherClub,
            ),
            CpuManager(
                managerId = "cpu-2",
                name = "Treinador Dois",
                reputation = 60,
                currentClubId = null,
                unemployedSinceEpochDay = day - 20L,
            ),
        ),
        userClubId = middlesbrough,
    )

    private fun seasonRecord(
        key: String = "season:2027:12:3",
        champion: Boolean = false,
        promoted: Boolean = false,
        relegated: Boolean = false,
        finalPosition: Int? = 4,
        wins: Int = 20,
        draws: Int = 10,
        losses: Int = 16,
    ): ManagerSeasonRecord = ManagerSeasonRecord(
        key = key,
        seasonYear = 2027,
        clubId = middlesbrough,
        clubName = "Middlesbrough",
        competitionId = CompetitionId(3L),
        competitionName = "Championship",
        finalPosition = finalPosition,
        clubCount = 24,
        champion = champion,
        promoted = promoted,
        relegated = relegated,
        matches = wins + draws + losses,
        wins = wins,
        draws = draws,
        losses = losses,
        goalsFor = 70,
        goalsAgainst = 50,
    )

    // ------------------------------------------------------------ histórico

    @Test
    fun `partida agrega estatisticas e recordes sem duplicar`() {
        val event = ManagerCareerEngine.ManagerMatchEvent(
            key = "match:1",
            epochDay = day,
            clubId = middlesbrough,
            clubName = "Middlesbrough",
            goalsFor = 5,
            goalsAgainst = 0,
            opponentClubName = "Sunderland",
        )
        val first = ManagerCareerEngine.recordMatch(history(), event)
        assertTrue(first.applied)
        assertEquals(1, first.history.totalMatches)
        assertEquals(1, first.history.totalWins)
        assertEquals(5, first.history.totalGoalsFor)
        assertEquals(1000, first.history.pointsPercentageMilli)
        assertEquals(
            5L,
            first.history.record(ManagerCareerEngine.RECORD_BIGGEST_WIN_MARGIN)!!.value,
        )
        assertTrue(
            first.history.record(ManagerCareerEngine.RECORD_BIGGEST_WIN_MARGIN)!!
                .detail.contains("5 x 0"),
        )

        val repeated = ManagerCareerEngine.recordMatch(first.history, event)
        assertFalse(repeated.applied)
        assertEquals(1, repeated.history.totalMatches)

        // Goleada menor não substitui o recorde; maior substitui.
        val smaller = ManagerCareerEngine.recordMatch(
            repeated.history,
            event.copy(key = "match:2", goalsFor = 2, goalsAgainst = 0),
        )
        assertEquals(
            5L,
            smaller.history.record(ManagerCareerEngine.RECORD_BIGGEST_WIN_MARGIN)!!.value,
        )
        val bigger = ManagerCareerEngine.recordMatch(
            smaller.history,
            event.copy(key = "match:3", goalsFor = 6, goalsAgainst = 1),
        )
        assertEquals(
            5L,
            bigger.history.record(ManagerCareerEngine.RECORD_BIGGEST_WIN_MARGIN)!!.value,
        )
        assertEquals(
            6L,
            bigger.history.record(ManagerCareerEngine.RECORD_MOST_GOALS_IN_MATCH)!!.value,
        )
        assertEquals(3, bigger.history.totalMatches)
        assertEquals(3, bigger.history.totalWins)
    }

    @Test
    fun `temporada com titulo e acesso sobe reputacao uma vez so`() {
        val outcome = ManagerCareerEngine.ManagerSeasonOutcome(
            record = seasonRecord(champion = true, promoted = true, finalPosition = 1),
            expectedPosition = 6,
            clubReputation = 62,
            countStatsInTotals = true,
        )
        val first = ManagerCareerEngine.recordSeason(history(reputation = 55), outcome)
        assertTrue(first.applied)
        assertTrue(first.reputationDelta > 0)
        assertTrue(first.history.reputation > 55)
        assertEquals(1, first.history.titles)
        assertEquals(1, first.history.promotions)
        assertEquals(46, first.history.totalMatches)
        assertEquals(20, first.history.totalWins)
        assertEquals(1, first.history.bestFinalPosition)

        val repeated = ManagerCareerEngine.recordSeason(first.history, outcome)
        assertFalse(repeated.applied)
        assertEquals(0, repeated.reputationDelta)
        assertEquals(first.history.reputation, repeated.history.reputation)
        assertEquals(1, repeated.history.titles)
        assertEquals(46, repeated.history.totalMatches)
    }

    @Test
    fun `rebaixamento e campanha fraca derrubam reputacao`() {
        val outcome = ManagerCareerEngine.ManagerSeasonOutcome(
            record = seasonRecord(
                relegated = true,
                finalPosition = 23,
                wins = 6,
                draws = 8,
                losses = 32,
            ),
            expectedPosition = 12,
            clubReputation = 62,
        )
        val result = ManagerCareerEngine.recordSeason(history(reputation = 55), outcome)
        assertTrue(result.reputationDelta < 0)
        assertTrue(result.history.reputation < 55)
        assertEquals(1, result.history.relegations)
        // Sem countStatsInTotals o resumo não soma no agregado (partidas
        // alimentadas à parte são a fonte), mas posição/título registram.
        assertEquals(0, result.history.totalMatches)
        assertEquals(1, result.history.seasons.size)
    }

    @Test
    fun `premio e idempotente e reputacao respeita limites`() {
        val award = ManagerAward(
            key = "award:2027:manager-of-year",
            seasonYear = 2027,
            title = "Treinador do ano",
            epochDay = day,
            clubId = middlesbrough,
        )
        val first = ManagerCareerEngine.recordAward(history(reputation = 99), award)
        assertTrue(first.applied)
        val repeated = ManagerCareerEngine.recordAward(first.history, award)
        assertFalse(repeated.applied)
        assertEquals(1, repeated.history.awards.size)

        val champion = ManagerCareerEngine.recordSeason(
            first.history,
            ManagerCareerEngine.ManagerSeasonOutcome(
                record = seasonRecord(champion = true, finalPosition = 1),
                expectedPosition = 10,
            ),
        )
        assertEquals(100, champion.history.reputation)
        assertEquals(1, champion.reputationDelta)
    }

    @Test
    fun `passagens nao se sobrepoem e emprego e unico`() {
        val started = ManagerCareerEngine.startTenure(
            history(),
            middlesbrough,
            "Middlesbrough",
            day,
        )
        val sameClub = started as ManagerCareerEngine.TenureResult.Success
        assertFalse(sameClub.applied)

        val elsewhere = ManagerCareerEngine.startTenure(
            history(),
            bigClub,
            "Clube Grande",
            day,
        )
        assertTrue(elsewhere is ManagerCareerEngine.TenureResult.Failure)

        val ended = ManagerCareerEngine.endTenure(
            history(),
            day,
            TenureEndReason.CONTRACT_ENDED,
        ) as ManagerCareerEngine.TenureResult.Success
        assertNull(ended.history.currentClubId)
        val restarted = ManagerCareerEngine.startTenure(
            ended.history,
            smallClub,
            "Clube Pequeno",
            day,
        ) as ManagerCareerEngine.TenureResult.Success
        assertEquals(smallClub, restarted.history.currentClubId)
        assertEquals(2, restarted.history.clubsManaged)
    }

    // ------------------------------------------------------------- propostas

    @Test
    fun `empregado so recebe proposta de clube maior e geracao e deterministica`() {
        val market = employedMarket()
        val first = ManagerCareerEngine.generateUserOffers(
            market = market,
            history = history(reputation = 62),
            currentEpochDay = day,
            seed = 42L,
        )
        assertEquals(1, first.offersAdded.size)
        val offer = first.offersAdded[0]
        assertEquals(bigClub, offer.clubId)
        assertTrue(offer.weeklySalaryEur > 0L)
        assertTrue(offer.contractYears in 1..5)
        assertEquals(JobObjective.TOP_HALF, offer.objective)
        assertTrue(offer.objectiveSummary.contains("Clube Grande"))
        assertEquals("job-offer:${offer.id}", offer.sourceKey)

        // Mesma seed, mesmo estado, mesmo dia: mesma proposta.
        val second = ManagerCareerEngine.generateUserOffers(
            market = market,
            history = history(reputation = 62),
            currentEpochDay = day,
            seed = 42L,
        )
        assertEquals(first.offersAdded, second.offersAdded)

        // Gerar de novo com proposta pendente não duplica.
        val third = ManagerCareerEngine.generateUserOffers(
            market = first.market,
            history = history(reputation = 62),
            currentEpochDay = day,
            seed = 42L,
        )
        assertTrue(third.offersAdded.isEmpty())
        assertEquals(1, third.market.pendingOffers.size)
    }

    @Test
    fun `aceitar proposta troca de clube fecha passagem e retira as outras`() {
        // Desempregado com duas propostas pendentes.
        val sacked = ManagerCareerEngine.sackUser(employedMarket(), history(62), day)
        assertTrue(sacked.applied)
        val generated = ManagerCareerEngine.generateUserOffers(
            market = sacked.market,
            history = sacked.history,
            currentEpochDay = day + 1L,
            seed = 7L,
        )
        assertTrue(generated.offersAdded.size >= 2)
        val chosen = generated.offersAdded.first { it.clubId == smallClub }
        val template = ManagerCareerEngine.defaultInterview(
            chosen.clubName,
            chosen.objective,
        )
        val answers = mapOf(
            "ambicao" to "alinhado",
            "base" to "formar",
            "estilo" to "identidade-clara",
            "orcamento" to "trabalhar-com-o-que-tem",
        )
        val result = ManagerCareerEngine.respondToOffer(
            market = generated.market,
            history = sacked.history,
            offerId = chosen.id,
            accept = true,
            currentEpochDay = day + 2L,
            interviewTemplate = template,
            interviewAnswers = answers,
        )
        val success = result as ManagerCareerEngine.OfferResult.Success
        assertEquals(smallClub, success.market.userClubId)
        assertNull(success.market.userUnemployedSinceEpochDay)
        assertEquals(smallClub, success.history.currentClubId)
        assertEquals(1, success.history.sackings)
        assertEquals(2, success.history.tenures.size)
        assertTrue(success.market.pendingOffers.isEmpty())
        assertTrue(
            success.market.userOffers
                .filter { it.id != chosen.id }
                .all { it.status == JobOfferStatus.WITHDRAWN },
        )
        // Efeitos: clube atual + confiança/orçamento da entrevista.
        assertTrue(
            success.effects.any {
                it.kind == ManagerEffectKind.CURRENT_CLUB_CHANGED &&
                    it.clubId == smallClub
            },
        )
        val confidence = success.effects.first {
            it.kind == ManagerEffectKind.BOARD_CONFIDENCE
        }
        assertEquals(6 + 4 + 4 + 5, confidence.delta)
        // Aceitar clube menor desempregado não pune reputação.
        assertEquals(sacked.history.reputation, success.history.reputation)
        // Clube antigo continua vago para a CPU preencher depois.
        assertTrue(success.market.club(middlesbrough)!!.isVacant)
    }

    @Test
    fun `recusar proposta mantem emprego e clube entra em cooldown`() {
        val generated = ManagerCareerEngine.generateUserOffers(
            employedMarket(),
            history(reputation = 62),
            day,
            seed = 42L,
        )
        val offer = generated.offersAdded[0]
        val declined = ManagerCareerEngine.respondToOffer(
            generated.market,
            history(reputation = 62),
            offer.id,
            accept = false,
            currentEpochDay = day + 1L,
        ) as ManagerCareerEngine.OfferResult.Success
        assertEquals(middlesbrough, declined.market.userClubId)
        assertEquals(JobOfferStatus.DECLINED, declined.offer.status)

        // No cooldown o mesmo clube não propõe de novo.
        val regenerated = ManagerCareerEngine.generateUserOffers(
            declined.market,
            history(reputation = 62),
            day + 5L,
            seed = 42L,
        )
        assertTrue(regenerated.offersAdded.none { it.clubId == bigClub })

        // Responder de novo é erro tipado.
        val again = ManagerCareerEngine.respondToOffer(
            declined.market,
            history(reputation = 62),
            offer.id,
            accept = true,
            currentEpochDay = day + 2L,
        )
        assertTrue(again is ManagerCareerEngine.OfferResult.Failure)
    }

    @Test
    fun `proposta expirada nao aceita e expiracao libera o clube`() {
        val generated = ManagerCareerEngine.generateUserOffers(
            employedMarket(),
            history(reputation = 62),
            day,
            seed = 42L,
        )
        val offer = generated.offersAdded[0]
        val late = ManagerCareerEngine.respondToOffer(
            generated.market,
            history(reputation = 62),
            offer.id,
            accept = true,
            currentEpochDay = offer.expiresEpochDay + 1L,
        )
        val failure = late as ManagerCareerEngine.OfferResult.Failure
        assertTrue(failure.error is ManagerCareerEngine.OfferError.OfferExpired)
        // Nada mutou: proposta continua pendente até o processamento.
        assertEquals(1, generated.market.pendingOffers.size)

        val expiration = ManagerCareerEngine.processOfferExpirations(
            generated.market,
            offer.expiresEpochDay + 1L,
        )
        assertEquals(1, expiration.expiredOffers.size)
        assertTrue(expiration.market.pendingOffers.isEmpty())
        val repeated = ManagerCareerEngine.processOfferExpirations(
            expiration.market,
            offer.expiresEpochDay + 2L,
        )
        assertTrue(repeated.expiredOffers.isEmpty())
    }

    // ------------------------------------------------------------ demissão

    @Test
    fun `demissao nao quebra o mundo e carreira continua em clube menor`() {
        val sacked = ManagerCareerEngine.sackUser(
            employedMarket(),
            history(reputation = 62),
            day,
        )
        assertTrue(sacked.applied)
        assertNull(sacked.market.userClubId)
        assertEquals(day, sacked.market.userUnemployedSinceEpochDay)
        assertNull(sacked.history.currentClubId)
        assertEquals(58, sacked.history.reputation)
        assertTrue(sacked.market.club(middlesbrough)!!.isVacant)
        assertTrue(
            sacked.effects.any { it.kind == ManagerEffectKind.CURRENT_CLUB_CHANGED },
        )

        // Demitir de novo é no-op: desempregado não é estado quebrado.
        val again = ManagerCareerEngine.sackUser(sacked.market, sacked.history, day + 1L)
        assertFalse(again.applied)
        assertEquals(sacked.history.reputation, again.history.reputation)

        // Propostas continuam chegando, inclusive de clube menor, e dá
        // para aceitar e seguir a carreira.
        val generated = ManagerCareerEngine.generateUserOffers(
            sacked.market,
            sacked.history,
            day + 2L,
            seed = 3L,
        )
        assertTrue(generated.offersAdded.any { it.clubId == smallClub })
        val smallOffer = generated.offersAdded.first { it.clubId == smallClub }
        val accepted = ManagerCareerEngine.respondToOffer(
            generated.market,
            sacked.history,
            smallOffer.id,
            accept = true,
            currentEpochDay = day + 3L,
        ) as ManagerCareerEngine.OfferResult.Success
        assertEquals(smallClub, accepted.market.userClubId)
        assertEquals(smallClub, accepted.history.currentClubId)
    }

    @Test
    fun `desempregado ha muito tempo recebe proposta mesmo fora da faixa`() {
        // Reputação alta, só clube pequeno vago: fora da faixa normal, mas
        // desemprego longo alarga e a porta abre.
        val market = ManagerMarketState(
            userManagerId = "user",
            clubs = listOf(
                ClubEmploymentState(
                    clubId = smallClub,
                    clubName = "Clube Pequeno",
                    clubReputation = 30,
                    leagueTier = 2,
                    managerId = null,
                    vacancySinceEpochDay = day - 5L,
                ),
            ),
            userClubId = null,
            userUnemployedSinceEpochDay = day - 120L,
        )
        val generated = ManagerCareerEngine.generateUserOffers(
            market,
            history(reputation = 90).copy(tenures = emptyList()),
            day,
            seed = 1L,
        )
        assertEquals(1, generated.offersAdded.size)
        assertEquals(smallClub, generated.offersAdded[0].clubId)
    }

    @Test
    fun `diretoria demite usuario e cpu pela mesma regua`() {
        val reviews = listOf(
            ManagerCareerEngine.ClubBoardReview(
                clubId = middlesbrough,
                boardConfidence = 8,
                matchesPlayed = 20,
                currentPosition = 22,
                expectedPosition = 8,
                epochDay = day,
            ),
            ManagerCareerEngine.ClubBoardReview(
                clubId = otherClub,
                boardConfidence = 20,
                matchesPlayed = 20,
                currentPosition = 18,
                expectedPosition = 10,
                epochDay = day,
            ),
        )
        val result = ManagerCareerEngine.processBoardReviews(
            employedMarket(),
            history(reputation = 62),
            reviews,
        )
        assertEquals(listOf(middlesbrough, otherClub), result.sackedClubIds)
        assertNull(result.market.userClubId)
        assertEquals(1, result.history.sackings)
        val cpu = result.market.cpuManagers.first { it.managerId == "cpu-1" }
        assertNull(cpu.currentClubId)
        assertEquals(54, cpu.reputation)
        assertTrue(result.market.club(otherClub)!!.isVacant)

        // Repetir a revisão não demite duas vezes.
        val repeated = ManagerCareerEngine.processBoardReviews(
            result.market,
            result.history,
            reviews,
        )
        assertTrue(repeated.sackedClubIds.isEmpty())
        assertEquals(result.history.reputation, repeated.history.reputation)

        // Começo de temporada não demite, confiança saudável também não.
        assertFalse(
            ManagerCareerEngine.boardWillSack(
                ManagerCareerEngine.ClubBoardReview(
                    clubId = middlesbrough,
                    boardConfidence = 0,
                    matchesPlayed = 3,
                    epochDay = day,
                ),
            ),
        )
        assertFalse(
            ManagerCareerEngine.boardWillSack(
                ManagerCareerEngine.ClubBoardReview(
                    clubId = middlesbrough,
                    boardConfidence = 60,
                    matchesPlayed = 30,
                    currentPosition = 20,
                    expectedPosition = 8,
                    epochDay = day,
                ),
            ),
        )
    }

    // ------------------------------------------------------------ vagas CPU

    @Test
    fun `vagas da cpu sao preenchidas sem duplicar treinador`() {
        // Vagas antigas o bastante; cpu-2 desempregado é o candidato.
        val market = employedMarket().copy(
            clubs = employedMarket().clubs.map { club ->
                if (club.isVacant) {
                    club.copy(vacancySinceEpochDay = day - 10L)
                } else {
                    club
                }
            },
        )
        val filled = ManagerCareerEngine.fillCpuVacancies(
            market = market,
            currentEpochDay = day,
            seed = 9L,
        )
        assertEquals(1, filled.filled.size)
        val managersInClubs = filled.market.clubs.mapNotNull { it.managerId }
        assertEquals(managersInClubs.size, managersInClubs.distinct().size)
        val cpu2 = filled.market.cpuManagers.first { it.managerId == "cpu-2" }
        assertNotNull(cpu2.currentClubId)
        assertEquals(
            cpu2.managerId,
            filled.market.club(cpu2.currentClubId!!)!!.managerId,
        )
        // Determinístico: mesma seed e estado, mesmo preenchimento.
        val again = ManagerCareerEngine.fillCpuVacancies(market, day, seed = 9L)
        assertEquals(filled.filled, again.filled)
    }

    @Test
    fun `clube com proposta pendente fica reservado e vaga velha ganha interino`() {
        val generated = ManagerCareerEngine.generateUserOffers(
            employedMarket(),
            history(reputation = 62),
            day,
            seed = 42L,
        )
        // Mesmo com vaga antiga, o clube da proposta pendente não é
        // preenchido por baixo do usuário.
        val aged = generated.market.copy(
            clubs = generated.market.clubs.map { club ->
                if (club.isVacant) {
                    club.copy(vacancySinceEpochDay = day - 60L)
                } else {
                    club
                }
            },
        )
        val filled = ManagerCareerEngine.fillCpuVacancies(aged, day, seed = 9L)
        assertTrue(filled.filled.none { it.clubId == bigClub })
        assertTrue(filled.market.club(bigClub)!!.isVacant)
        assertEquals(1, filled.market.pendingOffers.size)

        // Sem candidato no pool e vaga além da garantia: interino assume,
        // clube não fica vago para sempre.
        val emptyPool = ManagerMarketState(
            userManagerId = "user",
            clubs = listOf(
                ClubEmploymentState(
                    clubId = smallClub,
                    clubName = "Clube Pequeno",
                    clubReputation = 38,
                    leagueTier = 2,
                    managerId = null,
                    vacancySinceEpochDay = day - 40L,
                ),
            ),
            userClubId = null,
            userUnemployedSinceEpochDay = day - 40L,
        )
        val guaranteed = ManagerCareerEngine.fillCpuVacancies(
            emptyPool,
            day,
            seed = 9L,
        )
        assertEquals(1, guaranteed.filled.size)
        assertTrue(guaranteed.filled[0].caretaker)
        assertFalse(guaranteed.market.club(smallClub)!!.isVacant)
    }

    @Test
    fun `estado recusa dois treinadores no mesmo clube e treinador duplicado`() {
        try {
            ManagerMarketState(
                userManagerId = "user",
                clubs = listOf(
                    ClubEmploymentState(
                        clubId = middlesbrough,
                        clubName = "Middlesbrough",
                        clubReputation = 62,
                        managerId = "cpu-1",
                    ),
                    ClubEmploymentState(
                        clubId = otherClub,
                        clubName = "Outro Clube",
                        clubReputation = 58,
                        managerId = "cpu-1",
                    ),
                ),
                cpuManagers = listOf(
                    CpuManager(
                        managerId = "cpu-1",
                        name = "Treinador Um",
                        reputation = 57,
                        currentClubId = middlesbrough,
                    ),
                ),
                userClubId = null,
                userUnemployedSinceEpochDay = day,
            )
            fail("treinador em dois clubes deveria ser recusado")
        } catch (expected: IllegalArgumentException) {
            assertNotNull(expected.message)
        }
    }

    // ------------------------------------------------------------ entrevista

    @Test
    fun `entrevista pontua respostas e recusa resposta invalida`() {
        val template = ManagerCareerEngine.defaultInterview(
            "Middlesbrough",
            JobObjective.PROMOTION,
        )
        assertEquals(4, template.questions.size)
        val good = ManagerCareerEngine.evaluateInterview(
            template,
            mapOf(
                "ambicao" to "alinhado",
                "base" to "formar",
                "estilo" to "identidade-clara",
                "orcamento" to "trabalhar-com-o-que-tem",
            ),
            clubId = middlesbrough,
        ) as ManagerCareerEngine.InterviewResult.Success
        assertEquals(19, good.outcome.boardConfidenceDelta)
        assertEquals(5, good.outcome.transferBudgetDeltaPercent)
        assertEquals(5, good.outcome.wageBudgetDeltaPercent)
        assertEquals(3, good.outcome.effects.size)

        val bad = ManagerCareerEngine.evaluateInterview(
            template,
            mapOf(
                "ambicao" to "promessa-vazia",
                "base" to "so-contratacao",
                "estilo" to "impor-sistema",
                "orcamento" to "reformulacao-total",
            ),
        ) as ManagerCareerEngine.InterviewResult.Success
        assertTrue(bad.outcome.boardConfidenceDelta < 0)
        assertTrue(bad.outcome.transferBudgetDeltaPercent < 0)

        val missing = ManagerCareerEngine.evaluateInterview(
            template,
            mapOf("ambicao" to "alinhado"),
        )
        assertTrue(missing is ManagerCareerEngine.InterviewResult.Failure)
        val unknown = ManagerCareerEngine.evaluateInterview(
            template,
            mapOf(
                "ambicao" to "alinhado",
                "base" to "formar",
                "estilo" to "identidade-clara",
                "orcamento" to "trabalhar-com-o-que-tem",
                "extra" to "x",
            ),
        )
        assertTrue(unknown is ManagerCareerEngine.InterviewResult.Failure)
    }

    // ------------------------------------------------------------ dia a dia

    @Test
    fun `processamento diario expira propoe preenche e e idempotente`() {
        val sacked = ManagerCareerEngine.sackUser(employedMarket(), history(62), day)
        val firstDay = ManagerCareerEngine.processManagerMarketDay(
            market = sacked.market,
            history = sacked.history,
            currentEpochDay = day + 1L,
            seed = 11L,
        )
        assertTrue(firstDay.processed)
        assertTrue(firstDay.offersAdded.isNotEmpty())
        assertEquals(day + 1L, firstDay.market.lastProcessedEpochDay)

        val repeated = ManagerCareerEngine.processManagerMarketDay(
            market = firstDay.market,
            history = sacked.history,
            currentEpochDay = day + 1L,
            seed = 11L,
        )
        assertFalse(repeated.processed)
        assertEquals(firstDay.market, repeated.market)

        // Dias depois, propostas vencem e vagas não reservadas preenchem.
        val later = ManagerCareerEngine.processManagerMarketDay(
            market = firstDay.market,
            history = sacked.history,
            currentEpochDay = day + 30L,
            seed = 11L,
        )
        assertTrue(later.processed)
        assertTrue(later.expiredOffers.isNotEmpty())
        val managersInClubs = later.market.clubs.mapNotNull { it.managerId }
        assertEquals(managersInClubs.size, managersInClubs.distinct().size)
    }

    @Test
    fun `empregado tem intervalo minimo entre propostas de qualquer clube`() {
        val generated = ManagerCareerEngine.generateUserOffers(
            employedMarket(),
            history(reputation = 62),
            day,
            seed = 42L,
        )
        assertEquals(1, generated.offersAdded.size)
        val offer = generated.offersAdded[0]
        val declined = ManagerCareerEngine.respondToOffer(
            generated.market,
            history(reputation = 62),
            offer.id,
            accept = false,
            currentEpochDay = day + 1L,
        ) as ManagerCareerEngine.OfferResult.Success

        // Dentro do intervalo, nenhum clube propõe (não só o recusado).
        val tooSoon = ManagerCareerEngine.generateUserOffers(
            declined.market,
            history(reputation = 62),
            day + ManagerCareerEngine.EMPLOYED_OFFER_INTERVAL_DAYS - 1L,
            seed = 42L,
        )
        assertTrue(tooSoon.offersAdded.isEmpty())

        // Passado o intervalo e o cooldown do clube, proposta volta.
        val later = ManagerCareerEngine.generateUserOffers(
            declined.market,
            history(reputation = 62),
            day + ManagerCareerEngine.EMPLOYED_OFFER_INTERVAL_DAYS,
            seed = 42L,
        )
        assertEquals(1, later.offersAdded.size)
    }
}
