package com.kaiser.promanager.core.save

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.market.TestWorld
import com.kaiser.promanager.core.model.BoardConfidenceCause
import com.kaiser.promanager.core.model.BoardConfidenceEvent
import com.kaiser.promanager.core.model.BoardInterviewAnswer
import com.kaiser.promanager.core.model.BoardInterviewContext
import com.kaiser.promanager.core.model.BoardInterviewState
import com.kaiser.promanager.core.model.BoardInterviewStatus
import com.kaiser.promanager.core.model.BoardObjective
import com.kaiser.promanager.core.model.BoardObjectiveConsequence
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.BoardObjectiveMetric
import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.BoardPressureLevel
import com.kaiser.promanager.core.model.BoardPressureState
import com.kaiser.promanager.core.model.BoardState
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubEmploymentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ClubTenure
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.CpuManager
import com.kaiser.promanager.core.model.FinancialHealth
import com.kaiser.promanager.core.model.InboxMessage
import com.kaiser.promanager.core.model.InboxState
import com.kaiser.promanager.core.model.JobObjective
import com.kaiser.promanager.core.model.JobOffer
import com.kaiser.promanager.core.model.JobOfferStatus
import com.kaiser.promanager.core.model.ManagementState
import com.kaiser.promanager.core.model.ManagerAward
import com.kaiser.promanager.core.model.ManagerCareerHistory
import com.kaiser.promanager.core.model.ManagerIdentity
import com.kaiser.promanager.core.model.ManagerMarketState
import com.kaiser.promanager.core.model.ManagerRecordEntry
import com.kaiser.promanager.core.model.ManagerSeasonRecord
import com.kaiser.promanager.core.model.MessageDecision
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessageDecisionOption
import com.kaiser.promanager.core.model.MessageDecisionStatus
import com.kaiser.promanager.core.model.MessageEffect
import com.kaiser.promanager.core.model.MessageEffectKind
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.StaffClubMemory
import com.kaiser.promanager.core.model.StaffMember
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.StaffSpecialty
import com.kaiser.promanager.core.model.StaffState
import com.kaiser.promanager.core.model.TenureEndReason
import com.kaiser.promanager.core.rng.RngStateSnapshot
import com.kaiser.promanager.core.season.SeasonWorldState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Save atual (v10): estado de gestão inteiro (diretoria, comissão, caixa de
 * entrada, histórico e mercado do treinador) em round-trip de carreira
 * e de mundo, migração v4 sem fabricar gestão e erros tipados para
 * seção ausente/truncada, checksum e enum desconhecido.
 */
class ManagementSaveCodecTest {

    private fun richManagement(): ManagementState {
        val board10 = BoardState(
            clubId = ClubId(10L),
            confidence = 68,
            patience = 60,
            ambition = 72,
            fanSupport = 64,
            seasonYear = 2027,
            objectives = listOf(
                BoardObjective(
                    id = "board-obj:10:2027:league_position",
                    kind = BoardObjectiveKind.LEAGUE_POSITION,
                    metric = BoardObjectiveMetric.LEAGUE_POSITION,
                    competitionId = CompetitionId(101L),
                    title = "Terminar entre os 4 primeiros",
                    description = "Força do elenco e reputação apontam o G4",
                    targetValue = 4L,
                    stretchValue = 2L,
                    weight = 50,
                    seasonYear = 2027,
                    createdEpochDay = 20_500L,
                    deadlineEpochDay = 20_800L,
                    consequence = BoardObjectiveConsequence(
                        budgetDeltaEurOnMet = 5_000_000L,
                        budgetDeltaEurOnExceeded = 12_000_000L,
                        budgetDeltaEurOnFailed = -8_000_000L,
                        patienceDeltaOnMet = 4,
                        patienceDeltaOnExceeded = 8,
                        patienceDeltaOnFailed = -6,
                        reputationDeltaOnMet = 2,
                        reputationDeltaOnExceeded = 4,
                        reputationDeltaOnFailed = -3,
                    ),
                ),
                BoardObjective(
                    id = "board-obj:10:2027:state_championship",
                    kind = BoardObjectiveKind.STATE_CHAMPIONSHIP,
                    metric = BoardObjectiveMetric.STATE_POSITION,
                    competitionId = CompetitionId(201L),
                    title = "Chegar à semifinal do estadual",
                    targetValue = 4L,
                    stretchValue = 1L,
                    weight = 20,
                    seasonYear = 2027,
                    createdEpochDay = 20_400L,
                    deadlineEpochDay = 20_600L,
                    status = BoardObjectiveStatus.EXCEEDED,
                    consequence = BoardObjectiveConsequence(
                        budgetDeltaEurOnExceeded = 2_000_000L,
                        patienceDeltaOnExceeded = 5,
                        reputationDeltaOnExceeded = 2,
                    ),
                    finalValue = 1L,
                    resolvedEpochDay = 20_590L,
                ),
                BoardObjective(
                    id = "board-obj:10:2027:finance",
                    kind = BoardObjectiveKind.FINANCE,
                    metric = BoardObjectiveMetric.CASH_BALANCE_EUR,
                    title = "Fechar a temporada com caixa positivo",
                    description = "Caixa auditado no prazo do objetivo",
                    targetValue = 10_000_000L,
                    stretchValue = 25_000_000L,
                    weight = 15,
                    seasonYear = 2027,
                    createdEpochDay = 20_500L,
                    deadlineEpochDay = 20_800L,
                    status = BoardObjectiveStatus.FAILED,
                    consequence = BoardObjectiveConsequence(
                        budgetDeltaEurOnFailed = -4_000_000L,
                        patienceDeltaOnFailed = -5,
                        reputationDeltaOnFailed = -2,
                    ),
                    // Valor final negativo: a sentinela de null não pode
                    // confundir caixa no vermelho com "sem valor".
                    finalValue = -3_500_000L,
                    resolvedEpochDay = 20_700L,
                ),
                BoardObjective(
                    id = "board-obj:10:2027:youth_minutes",
                    kind = BoardObjectiveKind.YOUTH_DEVELOPMENT,
                    metric = BoardObjectiveMetric.YOUTH_MINUTES,
                    title = "Dar minutos à base",
                    targetValue = 1_500L,
                    stretchValue = 2_500L,
                    weight = 15,
                    seasonYear = 2027,
                    createdEpochDay = 20_500L,
                    deadlineEpochDay = 20_800L,
                ),
            ),
            confidenceHistory = listOf(
                BoardConfidenceEvent(
                    key = "board-event:10:interview",
                    sourceKey = "interview:10:2027",
                    epochDay = 20_501L,
                    cause = BoardConfidenceCause.INTERVIEW,
                    description = "Presidente gostou da ambição declarada",
                    confidenceBefore = 55,
                    confidenceAfter = 62,
                    patienceDelta = 3,
                    fanSupportDelta = 2,
                ),
                BoardConfidenceEvent(
                    key = "board-event:10:eval-20560",
                    sourceKey = "board-eval:10:20560",
                    epochDay = 20_560L,
                    cause = BoardConfidenceCause.MATCH_RESULTS,
                    description = "Sequência acima do esperado pela força",
                    confidenceBefore = 62,
                    confidenceAfter = 68,
                    patienceDelta = 1,
                    fanSupportDelta = 4,
                ),
            ),
            interview = BoardInterviewState(
                status = BoardInterviewStatus.COMPLETED,
                context = BoardInterviewContext.INITIAL,
                answers = listOf(
                    BoardInterviewAnswer("ambition", "title-or-bust"),
                    BoardInterviewAnswer("youth", "pathway-first"),
                    BoardInterviewAnswer("state", "win-state"),
                ),
                completedEpochDay = 20_501L,
                stateCompetitionId = CompetitionId(201L),
            ),
            pressure = BoardPressureState(
                level = BoardPressureLevel.RESTRICTED_AUTONOMY,
                sinceEpochDay = 20_650L,
                budgetRestrictionPercent = 15,
                reason = "Folha acima do teto combinado",
            ),
            processedEvaluationKeys = listOf(
                "board-eval:10:20530",
                "board-eval:10:20560",
            ),
            lastEvaluationEpochDay = 20_560L,
            lastFinancialHealth = FinancialHealth.WATCH,
        )
        val board20 = BoardState(
            clubId = ClubId(20L),
            confidence = 38,
            patience = 41,
            ambition = 66,
            fanSupport = 44,
            seasonYear = 2027,
            objectives = listOf(
                BoardObjective(
                    id = "board-obj:20:2027:playoff",
                    kind = BoardObjectiveKind.PLAYOFF,
                    metric = BoardObjectiveMetric.PLAYOFF_STAGE,
                    competitionId = CompetitionId(301L),
                    title = "Chegar à semifinal dos playoffs",
                    targetValue = 2L,
                    stretchValue = 4L,
                    weight = 60,
                    seasonYear = 2027,
                    createdEpochDay = 20_500L,
                    deadlineEpochDay = 20_820L,
                ),
            ),
            confidenceHistory = listOf(
                BoardConfidenceEvent(
                    key = "board-event:20:pressure",
                    sourceKey = "board-eval:20:20700",
                    epochDay = 20_700L,
                    cause = BoardConfidenceCause.PRESSURE_ESCALATION,
                    description = "Diretoria formalizou ultimato",
                    confidenceBefore = 41,
                    confidenceAfter = 38,
                    patienceDelta = -4,
                    fanSupportDelta = -6,
                ),
            ),
            interview = BoardInterviewState(
                status = BoardInterviewStatus.PENDING,
                context = BoardInterviewContext.HIRING,
            ),
            pressure = BoardPressureState(
                level = BoardPressureLevel.ULTIMATUM,
                sinceEpochDay = 20_700L,
                ultimatumDeadlineEpochDay = 20_850L,
                ultimatumMinConfidence = 45,
                reason = "Resultados abaixo do esperado",
            ),
        )

        val staff = StaffState(
            members = listOf(
                StaffMember(
                    id = "staff-1",
                    clubId = ClubId(10L),
                    role = StaffRole.ASSISTANT,
                    name = "Auxiliar Um",
                    quality = 78,
                    specialty = StaffSpecialty.TACTICAL,
                    weeklyWageEur = 25_000L,
                    contractStartSeasonYear = 2027,
                    contractUntilSeasonYear = 2029,
                    hiredEpochDay = 20_501L,
                ),
                StaffMember(
                    id = "staff-2",
                    clubId = ClubId(10L),
                    role = StaffRole.FITNESS_COACH,
                    name = "Preparadora Dois",
                    quality = 74,
                    specialty = StaffSpecialty.CONDITIONING,
                    weeklyWageEur = 18_000L,
                    contractStartSeasonYear = 2027,
                    contractUntilSeasonYear = 2028,
                    hiredEpochDay = 20_502L,
                ),
                StaffMember(
                    id = "staff-3",
                    clubId = ClubId(10L),
                    role = StaffRole.MEDICAL,
                    name = "Médico Três",
                    quality = 81,
                    specialty = StaffSpecialty.PHYSIOTHERAPY,
                    weeklyWageEur = 22_000L,
                    contractStartSeasonYear = 2026,
                    contractUntilSeasonYear = 2029,
                    hiredEpochDay = 20_100L,
                ),
                StaffMember(
                    id = "staff-4",
                    clubId = ClubId(10L),
                    role = StaffRole.GOALKEEPER_COACH,
                    name = "Treinador de Goleiros Quatro",
                    quality = 69,
                    specialty = StaffSpecialty.DISTRIBUTION,
                    weeklyWageEur = 12_000L,
                    contractStartSeasonYear = 2027,
                    contractUntilSeasonYear = 2027,
                    hiredEpochDay = -1L,
                ),
                StaffMember(
                    id = "staff-5",
                    clubId = ClubId(10L),
                    role = StaffRole.ACADEMY_DIRECTOR,
                    name = "Diretora de Base Cinco",
                    quality = 84,
                    specialty = StaffSpecialty.TALENT_IDENTIFICATION,
                    weeklyWageEur = 20_000L,
                    contractStartSeasonYear = 2027,
                    contractUntilSeasonYear = 2030,
                    hiredEpochDay = 20_503L,
                ),
                StaffMember(
                    id = "staff-6",
                    clubId = ClubId(10L),
                    role = StaffRole.SCOUT,
                    name = "Olheira Seis",
                    quality = 76,
                    specialty = StaffSpecialty.YOUTH,
                    weeklyWageEur = 18_000L,
                    contractStartSeasonYear = 2026,
                    contractUntilSeasonYear = 2028,
                    hiredEpochDay = 20_400L,
                    scoutLevel = 4,
                    regionCode = "BRA",
                ),
                StaffMember(
                    id = "staff-7",
                    clubId = ClubId(10L),
                    role = StaffRole.SCOUT,
                    name = "Olheiro Sete",
                    quality = 47,
                    specialty = StaffSpecialty.ATTACKERS,
                    weeklyWageEur = 9_000L,
                    contractStartSeasonYear = 2027,
                    contractUntilSeasonYear = 2028,
                    hiredEpochDay = 20_504L,
                    scoutLevel = 2,
                    regionCode = "EUR",
                ),
                StaffMember(
                    id = "staff-8",
                    clubId = ClubId(20L),
                    role = StaffRole.ASSISTANT,
                    name = "Auxiliar Oito",
                    quality = 63,
                    specialty = StaffSpecialty.MAN_MANAGEMENT,
                    weeklyWageEur = 15_000L,
                    contractStartSeasonYear = 2027,
                    contractUntilSeasonYear = 2028,
                    hiredEpochDay = 20_505L,
                ),
            ).associateBy { it.id },
            nextStaffSequence = 42L,
            nextEffectSequence = 17L,
            clubMemory = mapOf(
                ClubId(10L) to StaffClubMemory(
                    clubId = ClubId(10L),
                    lastCpuReviewEpochDay = 20_700L,
                    lastCpuChangeEpochDay = 20_680L,
                    cpuChangesSeasonYear = 2027,
                    cpuChangesInSeason = 2,
                    lastChangeEpochDayByRole = mapOf(
                        StaffRole.SCOUT to 20_680L,
                        StaffRole.ASSISTANT to 20_501L,
                    ),
                ),
                ClubId(20L) to StaffClubMemory(clubId = ClubId(20L)),
            ),
        )

        val inbox = InboxState(
            messages = listOf(
                InboxMessage(
                    sourceKey = "job-offer:offer-1",
                    sourceKind = MessageSourceKind.EMPLOYMENT,
                    title = "Proposta do Clube Trinta",
                    body = "O Clube Trinta quer você para subir de divisão.",
                    createdEpochDay = 20_710L,
                    expiresEpochDay = 20_724L,
                    priority = MessagePriority.URGENT,
                    read = false,
                    clubId = ClubId(30L),
                    decision = MessageDecision(
                        kind = MessageDecisionKind.JOB_OFFER,
                        options = listOf(
                            MessageDecisionOption(
                                id = "accept",
                                label = "Aceitar a proposta",
                                effects = listOf(
                                    MessageEffect(
                                        kind = MessageEffectKind.ACCEPT_JOB,
                                        clubId = ClubId(30L),
                                        offerId = "offer-1",
                                    ),
                                    MessageEffect(
                                        kind = MessageEffectKind.BOARD_CONFIDENCE,
                                        delta = 5,
                                        clubId = ClubId(30L),
                                    ),
                                ),
                            ),
                            MessageDecisionOption(
                                id = "decline",
                                label = "Recusar e ficar",
                                effects = listOf(
                                    MessageEffect(
                                        kind = MessageEffectKind.DECLINE_JOB,
                                        clubId = ClubId(30L),
                                        offerId = "offer-1",
                                    ),
                                ),
                            ),
                        ),
                        expiresEpochDay = 20_717L,
                        ignoredEffects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.DECLINE_JOB,
                                clubId = ClubId(30L),
                                offerId = "offer-1",
                            ),
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                delta = -2,
                                clubId = ClubId(10L),
                            ),
                        ),
                    ),
                ),
                InboxMessage(
                    sourceKey = "promise:7:20700",
                    sourceKind = MessageSourceKind.DECISION,
                    title = "Jogador 7 pede minutos",
                    body = "Ele quer garantia de tempo de jogo.",
                    createdEpochDay = 20_700L,
                    expiresEpochDay = 20_730L,
                    priority = MessagePriority.HIGH,
                    read = true,
                    clubId = ClubId(10L),
                    playerId = PlayerId(7L),
                    decision = MessageDecision(
                        kind = MessageDecisionKind.PLAYER_PROMISE,
                        options = listOf(
                            MessageDecisionOption(
                                id = "promise-60",
                                label = "Prometer 60 minutos por jogo",
                                effects = listOf(
                                    MessageEffect(
                                        kind = MessageEffectKind.PROMISE_MINUTES,
                                        playerId = PlayerId(7L),
                                        minutesPerMatch = 60,
                                    ),
                                    MessageEffect(
                                        kind = MessageEffectKind.PLAYER_MORALE,
                                        delta = 6,
                                        playerId = PlayerId(7L),
                                    ),
                                ),
                            ),
                            MessageDecisionOption(
                                id = "promise-30",
                                label = "Prometer 30 minutos por jogo",
                                effects = listOf(
                                    MessageEffect(
                                        kind = MessageEffectKind.PROMISE_MINUTES,
                                        playerId = PlayerId(7L),
                                        minutesPerMatch = 30,
                                    ),
                                    MessageEffect(
                                        kind = MessageEffectKind.PLAYER_MORALE,
                                        delta = -3,
                                        playerId = PlayerId(7L),
                                    ),
                                ),
                            ),
                        ),
                        expiresEpochDay = 20_707L,
                        ignoredEffects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.PLAYER_MORALE,
                                delta = -8,
                                playerId = PlayerId(7L),
                            ),
                        ),
                        status = MessageDecisionStatus.RESOLVED,
                        chosenOptionId = "promise-60",
                        resolvedEpochDay = 20_702L,
                    ),
                ),
                InboxMessage(
                    sourceKey = "press:20705",
                    sourceKind = MessageSourceKind.DECISION,
                    title = "Imprensa cobra o elenco",
                    body = "Pergunta sobre a sequência sem vencer.",
                    createdEpochDay = 20_705L,
                    expiresEpochDay = 20_720L,
                    priority = MessagePriority.NORMAL,
                    read = true,
                    clubId = ClubId(10L),
                    decision = MessageDecision(
                        kind = MessageDecisionKind.PRESS_RESPONSE,
                        options = listOf(
                            MessageDecisionOption(
                                id = "defend",
                                label = "Defender o grupo",
                                effects = listOf(
                                    MessageEffect(
                                        kind = MessageEffectKind.CLUB_MORALE,
                                        delta = 3,
                                        clubId = ClubId(10L),
                                    ),
                                ),
                            ),
                            MessageDecisionOption(
                                id = "criticize",
                                label = "Criticar publicamente",
                                effects = listOf(
                                    MessageEffect(
                                        kind = MessageEffectKind.BOARD_CONFIDENCE,
                                        delta = -4,
                                        clubId = ClubId(10L),
                                    ),
                                ),
                            ),
                        ),
                        expiresEpochDay = 20_708L,
                        ignoredEffects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.BOARD_CONFIDENCE,
                                delta = -2,
                                clubId = ClubId(10L),
                            ),
                        ),
                        status = MessageDecisionStatus.EXPIRED,
                        resolvedEpochDay = 20_709L,
                    ),
                ),
                InboxMessage(
                    sourceKey = "market:neg-9",
                    sourceKind = MessageSourceKind.MARKET,
                    title = "Contratação fechada",
                    body = "Jogador 8 assinou por cinco temporadas.",
                    createdEpochDay = 20_690L,
                    expiresEpochDay = 20_720L,
                    priority = MessagePriority.NORMAL,
                    read = true,
                    clubId = ClubId(10L),
                    playerId = PlayerId(8L),
                    amountEur = -45_000_000L,
                ),
                InboxMessage(
                    sourceKey = "match:101:20708",
                    sourceKind = MessageSourceKind.MATCH,
                    title = "Vitória no clássico",
                    body = "3 a 1 com dois gols no segundo tempo.",
                    createdEpochDay = 20_708L,
                    expiresEpochDay = 20_722L,
                    priority = MessagePriority.LOW,
                    read = false,
                    clubId = ClubId(10L),
                    competitionId = CompetitionId(101L),
                    amountEur = 2_500_000L,
                ),
            ),
            processedSourceKeys = setOf(
                "job-offer:offer-1",
                "promise:7:20700",
                "press:20705",
                "market:neg-9",
                "match:101:20708",
                // Fonte já podada da caixa: a chave fica para a notícia
                // nunca renascer.
                "market:old-pruned",
            ),
        )

        val managerHistory = ManagerCareerHistory(
            identity = ManagerIdentity(
                managerId = "manager-kaiser",
                name = "Kaiser Çãõ",
                nationalityCode = "BRA",
                birthEpochDay = 8_000L,
            ),
            reputation = 67,
            tenures = listOf(
                ClubTenure(
                    clubId = ClubId(40L),
                    clubName = "Clube Quarenta",
                    startedEpochDay = 18_500L,
                    endedEpochDay = 20_100L,
                    endReason = TenureEndReason.SACKED,
                ),
                ClubTenure(
                    clubId = ClubId(10L),
                    clubName = "Clube Dez",
                    startedEpochDay = 20_501L,
                ),
            ),
            seasons = listOf(
                ManagerSeasonRecord(
                    key = "season:2025:club:40:comp:101",
                    seasonYear = 2025,
                    clubId = ClubId(40L),
                    clubName = "Clube Quarenta",
                    competitionId = CompetitionId(101L),
                    competitionName = "Liga Teste",
                    finalPosition = 14,
                    clubCount = 20,
                    relegated = true,
                    matches = 38,
                    wins = 9,
                    draws = 10,
                    losses = 19,
                    goalsFor = 35,
                    goalsAgainst = 61,
                ),
                ManagerSeasonRecord(
                    key = "season:2026:club:40:comp:101",
                    seasonYear = 2026,
                    clubId = ClubId(40L),
                    clubName = "Clube Quarenta",
                    competitionId = CompetitionId(101L),
                    competitionName = "Liga Teste",
                    finalPosition = 3,
                    clubCount = 20,
                    champion = true,
                    playoffWinner = true,
                    promoted = true,
                    matches = 38,
                    wins = 24,
                    draws = 8,
                    losses = 6,
                    goalsFor = 70,
                    goalsAgainst = 30,
                ),
                ManagerSeasonRecord(
                    key = "season:2026:club:40:estadual",
                    seasonYear = 2026,
                    clubId = ClubId(40L),
                    clubName = "Clube Quarenta",
                ),
            ),
            awards = listOf(
                ManagerAward(
                    key = "award:2026:coach-of-year",
                    seasonYear = 2026,
                    title = "Treinador do ano",
                    epochDay = 20_150L,
                    clubId = ClubId(40L),
                ),
                ManagerAward(
                    key = "award:2026:fair-play",
                    seasonYear = 2026,
                    title = "Prêmio fair play",
                    epochDay = 20_151L,
                ),
            ),
            records = listOf(
                ManagerRecordEntry(
                    key = "record:biggest-win",
                    label = "Maior goleada",
                    value = 6L,
                    epochDay = 19_900L,
                    clubId = ClubId(40L),
                    detail = "6 a 0 fora de casa",
                ),
                ManagerRecordEntry(
                    key = "record:unbeaten-run",
                    label = "Maior invencibilidade",
                    value = 14L,
                    epochDay = 20_050L,
                ),
            ),
            processedMatchKeys = setOf(
                "match:101:20701",
                "match:101:20708",
                "match:201:20650",
            ),
            countedSeasonKeys = setOf(
                "season:2025:club:40:comp:101",
                "season:2026:club:40:comp:101",
            ),
            totalMatches = 80,
            totalWins = 35,
            totalDraws = 19,
            totalLosses = 26,
            totalGoalsFor = 112,
            totalGoalsAgainst = 95,
        )

        val managerMarket = ManagerMarketState(
            userManagerId = "manager-kaiser",
            clubs = listOf(
                ClubEmploymentState(
                    clubId = ClubId(10L),
                    clubName = "Clube Dez",
                    clubReputation = 72,
                    leagueTier = 1,
                    managerId = "manager-kaiser",
                    lastManagerChangeEpochDay = 20_501L,
                ),
                ClubEmploymentState(
                    clubId = ClubId(20L),
                    clubName = "Clube Vinte",
                    clubReputation = 65,
                    leagueTier = 1,
                    managerId = "cpu-1",
                    lastManagerChangeEpochDay = 20_000L,
                ),
                ClubEmploymentState(
                    clubId = ClubId(30L),
                    clubName = "Clube Trinta",
                    clubReputation = 58,
                    leagueTier = 2,
                    vacancySinceEpochDay = 20_700L,
                    lastManagerChangeEpochDay = 20_690L,
                ),
                ClubEmploymentState(
                    clubId = ClubId(40L),
                    clubName = "Clube Quarenta",
                    clubReputation = 50,
                    leagueTier = 2,
                    managerId = "cpu-2",
                ),
            ),
            cpuManagers = listOf(
                CpuManager(
                    managerId = "cpu-1",
                    name = "Treinador CPU Um",
                    reputation = 61,
                    currentClubId = ClubId(20L),
                ),
                CpuManager(
                    managerId = "cpu-2",
                    name = "Treinador CPU Dois",
                    reputation = 54,
                    currentClubId = ClubId(40L),
                ),
                CpuManager(
                    managerId = "cpu-3",
                    name = "Treinador CPU Três",
                    reputation = 47,
                    unemployedSinceEpochDay = 20_600L,
                ),
            ),
            userOffers = listOf(
                JobOffer(
                    id = "offer-1",
                    clubId = ClubId(30L),
                    clubName = "Clube Trinta",
                    offeredEpochDay = 20_710L,
                    expiresEpochDay = 20_717L,
                    weeklySalaryEur = 45_000L,
                    contractYears = 3,
                    objective = JobObjective.PROMOTION,
                    objectiveSummary = "Subir de divisão em duas temporadas",
                    clubReputation = 58,
                ),
                JobOffer(
                    id = "offer-0",
                    clubId = ClubId(40L),
                    clubName = "Clube Quarenta",
                    offeredEpochDay = 20_300L,
                    expiresEpochDay = 20_310L,
                    weeklySalaryEur = 30_000L,
                    contractYears = 2,
                    objective = JobObjective.MID_TABLE,
                    objectiveSummary = "Meio de tabela sem susto",
                    clubReputation = 50,
                    status = JobOfferStatus.DECLINED,
                    decidedEpochDay = 20_305L,
                ),
                JobOffer(
                    id = "offer-expired",
                    clubId = ClubId(20L),
                    clubName = "Clube Vinte",
                    offeredEpochDay = 20_400L,
                    expiresEpochDay = 20_410L,
                    weeklySalaryEur = 38_000L,
                    contractYears = 2,
                    objective = JobObjective.TOP_HALF,
                    objectiveSummary = "Primeira metade da tabela",
                    clubReputation = 65,
                    status = JobOfferStatus.EXPIRED,
                    decidedEpochDay = 20_420L,
                ),
            ),
            userClubId = ClubId(10L),
            lastProcessedEpochDay = 20_710L,
        )

        return ManagementState(
            boards = mapOf(ClubId(10L) to board10, ClubId(20L) to board20),
            staff = staff,
            inbox = inbox,
            managerHistory = managerHistory,
            managerMarket = managerMarket,
            dynamicReputation = mapOf(ClubId(10L) to 74, ClubId(30L) to 55),
            lastProcessedEpochDay = 20_710L,
            processedEffectKeys = setOf(
                "board-effect:10:20560",
                "staff-effect:3",
                "inbox-effect:promise:7",
            ),
        )
    }

    private fun careerWithManagement(): CareerState {
        val (club10, _) = TestWorld.club(10L, boardConfidence = 68)
        val (club20, _) = TestWorld.club(20L, boardConfidence = 38)
        val (club30, _) = TestWorld.club(30L)
        val (club40, _) = TestWorld.club(40L)
        return CareerState(
            careerId = "gestao",
            managerName = "Kaiser Çãõ",
            currentClubId = ClubId(10L),
            seasonYear = 2027,
            currentDayIndex = 210,
            players = mapOf(
                PlayerId(7L) to TestWorld.playerState(id = 7L, clubId = 10L),
                PlayerId(8L) to TestWorld.playerState(id = 8L, clubId = 10L),
            ),
            clubs = listOf(club10, club20, club30, club40)
                .associateBy { it.clubId },
            rng = RngStateSnapshot(seed = 99L),
            management = richManagement(),
        )
    }

    private fun decodeSuccess(text: String): SaveDecodeResult.Success =
        when (val result = SaveCodec.decode(text)) {
            is SaveDecodeResult.Success -> result
            is SaveDecodeResult.Failure ->
                throw AssertionError("decode deveria funcionar, erro: ${result.error}")
        }

    private fun decodeFailure(text: String): SaveError =
        when (val result = SaveCodec.decode(text)) {
            is SaveDecodeResult.Success ->
                throw AssertionError("decode deveria falhar, mas leu: ${result.state}")
            is SaveDecodeResult.Failure -> result.error
        }

    /**
     * Reescreve o payload lógico e recalcula o checksum: o save fica
     * "válido por fora" e só o conteúdo adulterado pode fazê-lo falhar.
     * Expande a camada compacta v10, adultera e recompacta.
     */
    private fun withPayload(
        original: String,
        transform: (List<String>) -> List<String>,
    ): String {
        val lines = original.lines()
        val logical = SaveCodec.expandCompactPayload(lines.drop(6))
        val payload = SaveCodec.compactLogicalPayload(transform(logical))
            .joinToString("\n")
        return (lines.take(5) + "checksum=${SaveCodec.checksumHex(payload)}")
            .joinToString("\n") + "\n" + payload
    }

    @Test
    fun `round trip atual preserva gestao populada em todos os campos`() {
        val state = careerWithManagement()
        val encoded = SaveCodec.encode(state)
        assertTrue(encoded.contains("schemaVersion=10"))
        assertTrue(encoded.contains("engineVersion=5"))

        val decoded = decodeSuccess(encoded)
        assertNull(decoded.migratedFromSchemaVersion)
        assertEquals(10, decoded.versions.schemaVersion)
        assertEquals(5, decoded.versions.engineVersion)
        assertEquals(state, decoded.state)
        assertEquals(state.management, decoded.state.management)

        // Amostras dos campos que não podem se perder nem trocar de sinal.
        val management = decoded.state.management
        assertEquals(
            -3_500_000L,
            management.boards.getValue(ClubId(10L))
                .objectives[2].finalValue,
        )
        assertEquals(
            BoardPressureLevel.ULTIMATUM,
            management.boards.getValue(ClubId(20L)).pressure.level,
        )
        assertEquals(4, management.staff.members.getValue("staff-6").scoutLevel)
        assertEquals(1, management.inbox.pendingDecisionCount)
        assertEquals(1, management.managerHistory?.titles)
        assertEquals(
            "offer-1",
            management.managerMarket?.pendingOffers?.single()?.id,
        )
        assertEquals(74, management.dynamicReputation[ClubId(10L)])
    }

    @Test
    fun `round trip v5 do mundo preserva gestao`() {
        val world = SeasonWorldState(
            career = careerWithManagement(),
            currentDate = GameDate(2026, 10, 15),
            competitions = emptyMap(),
            leagueMemberships = emptyMap(),
            processedEventKeys = setOf("season-completed:101:2026"),
            annualRolloverYears = setOf(2026),
        )
        val encoded = SaveCodec.encodeWorld(world)
        assertTrue(encoded.contains("schemaVersion=10"))
        assertTrue(encoded.contains("save.kind=world"))

        val decoded = decodeSuccess(encoded)
        assertNull(decoded.migratedFromSchemaVersion)
        assertEquals(world.career, decoded.state)
        assertEquals(world, decoded.world)
        assertEquals(
            world.career.management,
            decoded.world?.career?.management,
        )
    }

    @Test
    fun `round trip atual com gestao vazia nao fabrica estado`() {
        val state = careerWithManagement().copy(management = ManagementState())
        val decoded = decodeSuccess(SaveCodec.encode(state))
        assertNull(decoded.migratedFromSchemaVersion)
        assertEquals(state, decoded.state)
        assertEquals(ManagementState(), decoded.state.management)
        assertNull(decoded.state.management.managerHistory)
        assertNull(decoded.state.management.managerMarket)
    }

    @Test
    fun `encode atual e deterministico independente da ordem de mapas e conjuntos`() {
        val state = careerWithManagement()
        val encoded = SaveCodec.encode(state)
        assertEquals(encoded, SaveCodec.encode(state))

        // Mesma gestão, outra ordem de inserção em todo mapa/conjunto:
        // o texto tem de ser idêntico, byte a byte.
        val management = state.management
        val history = management.managerHistory!!
        val reordered = state.copy(
            management = management.copy(
                boards = management.boards.entries.reversed()
                    .associate { it.key to it.value },
                staff = management.staff.copy(
                    members = management.staff.members.entries.reversed()
                        .associate { it.key to it.value },
                    clubMemory = management.staff.clubMemory.entries.reversed()
                        .associate { it.key to it.value },
                ),
                inbox = management.inbox.copy(
                    processedSourceKeys = management.inbox.processedSourceKeys
                        .reversed().toSet(),
                ),
                managerHistory = history.copy(
                    processedMatchKeys = history.processedMatchKeys
                        .reversed().toSet(),
                    countedSeasonKeys = history.countedSeasonKeys
                        .reversed().toSet(),
                ),
                dynamicReputation = management.dynamicReputation.entries
                    .reversed().associate { it.key to it.value },
                processedEffectKeys = management.processedEffectKeys
                    .reversed().toSet(),
            ),
        )
        assertEquals(encoded, SaveCodec.encode(reordered))
    }

    @Test
    fun `save v4 migra sem fabricar gestao`() {
        // Rebaixamento controlado e documentado: o payload v4 é o payload
        // atual sem tudo que v5..v10 acrescentaram (gestão, avatar/tema,
        // táticas, aposentadoria e resíduo de moral), com header
        // schema/engine 4 e checksum recalculado. É exatamente o texto
        // que o codec v4 gravava.
        val state = careerWithManagement()
        val encoded = SaveCodec.encode(state)
        val payload = SaveCodec.expandCompactPayload(encoded.lines().drop(6))
            .filterNot { line ->
                line.startsWith("management.") ||
                    line.startsWith("tactics.") ||
                    line.startsWith("retirement.") ||
                    line.startsWith("career.managerAvatar=") ||
                    line.startsWith("career.managerThemeId=") ||
                    line.contains(".moraleProgressMilli=")
            }
            .joinToString("\n")
        val v4Text = listOf(
            "PM-SAVE",
            "schemaVersion=4",
            "contentVersion=1",
            "engineVersion=4",
            "rngVersion=1",
            "checksum=${SaveCodec.checksumHex(payload)}",
            payload,
        ).joinToString("\n")

        val decoded = decodeSuccess(v4Text)
        assertEquals(4, decoded.migratedFromSchemaVersion)
        // versions é o schema pós-migração (atual); a origem é o campo acima.
        assertEquals(10, decoded.versions.schemaVersion)
        assertEquals(ManagementState(), decoded.state.management)
        assertTrue(decoded.state.management.boards.isEmpty())
        assertTrue(decoded.state.management.staff.members.isEmpty())
        assertTrue(decoded.state.management.inbox.messages.isEmpty())
        assertNull(decoded.state.management.managerHistory)
        assertNull(decoded.state.management.managerMarket)
        // O resto da carreira sobrevive intacto à migração.
        assertEquals(
            state.copy(management = ManagementState()),
            decoded.state,
        )
    }

    @Test
    fun `save atual sem secao de gestao e erro nao gestao vazia`() {
        val encoded = SaveCodec.encode(careerWithManagement())
        val withoutManagement = withPayload(encoded) { lines ->
            lines.filterNot { it.startsWith("management.") }
        }
        val error = decodeFailure(withoutManagement)
        assertTrue(
            "esperava MissingField, veio $error",
            error is SaveError.MissingField,
        )
    }

    @Test
    fun `save atual com secao de gestao truncada e erro`() {
        val encoded = SaveCodec.encode(careerWithManagement())
        // Corta o payload no meio da gestão: histórico e mercado somem
        // do arquivo (e a aposentadoria, que vem depois, também).
        val truncated = withPayload(encoded) { lines ->
            lines.takeWhile { !it.startsWith("management.managerHistory.") }
        }
        val error = decodeFailure(truncated)
        assertTrue(
            "esperava MissingField, veio $error",
            error is SaveError.MissingField,
        )
    }

    @Test
    fun `checksum corrompido na gestao e rejeitado`() {
        val encoded = SaveCodec.encode(careerWithManagement())
        val corrupted = encoded.replace(
            "management.lastProcessedEpochDay=20710",
            "management.lastProcessedEpochDay=20711",
        )
        assertTrue(corrupted != encoded)
        val error = decodeFailure(corrupted)
        assertTrue(
            "esperava CorruptedChecksum, veio $error",
            error is SaveError.CorruptedChecksum,
        )
    }

    @Test
    fun `enum desconhecido na gestao e erro tipado`() {
        val encoded = SaveCodec.encode(careerWithManagement())
        val unknownEnum = withPayload(encoded) { lines ->
            lines.map { line ->
                if (line.startsWith("management.board.0.objective.0.kind=")) {
                    "management.board.0.objective.0.kind=OBJETIVO_INVENTADO"
                } else {
                    line
                }
            }
        }
        val error = decodeFailure(unknownEnum)
        assertTrue(
            "esperava Malformed, veio $error",
            error is SaveError.Malformed,
        )
    }

    @Test
    fun `chave desconhecida na gestao e erro tipado`() {
        val encoded = SaveCodec.encode(careerWithManagement())
        val unknownKey = withPayload(encoded) { lines ->
            lines + "management.campoNovo=1"
        }
        val error = decodeFailure(unknownKey)
        assertTrue(
            "esperava Malformed, veio $error",
            error is SaveError.Malformed,
        )
    }

    @Test
    fun `identidade divergente entre historico e mercado e erro`() {
        val state = careerWithManagement()
        val market = state.management.managerMarket!!
        val diverged = state.copy(
            management = state.management.copy(
                managerMarket = market.copy(
                    userManagerId = "manager-outro",
                    clubs = market.clubs.map { club ->
                        if (club.clubId == ClubId(10L)) {
                            club.copy(managerId = "manager-outro")
                        } else {
                            club
                        }
                    },
                ),
            ),
        )
        val error = decodeFailure(SaveCodec.encode(diverged))
        assertTrue(
            "esperava Malformed, veio $error",
            error is SaveError.Malformed,
        )
    }
}
