package com.kaiser.promanager.core.management

import com.kaiser.promanager.core.board.BoardEngine
import com.kaiser.promanager.core.board.BoardError
import com.kaiser.promanager.core.board.BoardEvaluationInput
import com.kaiser.promanager.core.board.BoardEvaluationKind
import com.kaiser.promanager.core.board.BoardEvaluationResult
import com.kaiser.promanager.core.board.BoardInterviewResult
import com.kaiser.promanager.core.board.BoardInterviewSetup
import com.kaiser.promanager.core.board.BoardObjectiveContext
import com.kaiser.promanager.core.board.BoardResultsSnapshot
import com.kaiser.promanager.core.board.BoardStateChampionshipContext
import com.kaiser.promanager.core.board.BoardStateChampionshipInterview
import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.CompetitionKind
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.inbox.MessageEngine
import com.kaiser.promanager.core.manager.ManagerCareerEngine
import com.kaiser.promanager.core.model.BoardEffects
import com.kaiser.promanager.core.model.BoardInterviewContext
import com.kaiser.promanager.core.model.BoardInterviewQuestion
import com.kaiser.promanager.core.model.BoardInterviewStatus
import com.kaiser.promanager.core.model.BoardObjective
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.BoardObjectiveMetric
import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.BoardPressureLevel
import com.kaiser.promanager.core.model.BoardPressureState
import com.kaiser.promanager.core.model.BoardState
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubEmploymentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ClubTenure
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.CpuManager
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.JobOffer
import com.kaiser.promanager.core.model.ManagerAward
import com.kaiser.promanager.core.model.ManagerCareerHistory
import com.kaiser.promanager.core.model.ManagerIdentity
import com.kaiser.promanager.core.model.ManagerMarketState
import com.kaiser.promanager.core.model.ManagerSeasonRecord
import com.kaiser.promanager.core.model.MessageDecision
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessageDecisionOption
import com.kaiser.promanager.core.model.MessageEffect
import com.kaiser.promanager.core.model.MessageEffectKind
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.ScoutQualityBands
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.StaffMember
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.StaffSpecialty
import com.kaiser.promanager.core.model.StaffState
import com.kaiser.promanager.core.model.TenureEndReason
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.season.CompetitionSeasonState
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.staff.FireStaffCommand
import com.kaiser.promanager.core.staff.HireStaffCommand
import com.kaiser.promanager.core.staff.RenewStaffCommand
import com.kaiser.promanager.core.staff.StaffBudgetInput
import com.kaiser.promanager.core.staff.StaffCandidate
import com.kaiser.promanager.core.staff.StaffCommandResult
import com.kaiser.promanager.core.staff.StaffEngine
import com.kaiser.promanager.core.staff.StaffError
import com.kaiser.promanager.core.staff.StaffLedgerEffect
import com.kaiser.promanager.core.text.PtBrFormat
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Coordenador da gestão: diretoria/presidente, comissão técnica, caixa de
 * entrada, histórico do treinador e mercado de treinadores ligados ao
 * mundo vivo. Os motores puros decidem e declaram efeitos; este objeto
 * aplica cada efeito no dono certo, uma vez, com chave auditável.
 *
 * Espelhos mantidos aqui (fonte única à esquerda):
 * - BoardState.confidence -> ClubCareerState.boardConfidence
 * - StaffState -> ClubDevelopmentState (qualidades) e ScoutingState
 * - ManagerMarketState.userClubId -> CareerState.currentClubId
 *
 * Cobertura: diretoria e mercado de treinadores para os clubes das 8
 * ligas jogáveis; comissão técnica para todos os clubes da carreira
 * (inclui os 28 clubes só de Estadual). Mensagem só nasce de evento real
 * (partida, ledger, mercado, diretoria, base, lesão, proposta).
 */
data class ManagementContext(
    val date: GameDate,
    val competitions: Map<CompetitionId, CompetitionSeasonState> = emptyMap(),
    val leagueMemberships: Map<CompetitionId, List<ClubId>> = emptyMap(),
    val estadualMemberships: Map<CompetitionId, List<ClubId>> = emptyMap(),
    val clubBases: Map<ClubId, ClubBase> = emptyMap(),
    val playerBases: Map<PlayerId, PlayerBase> = emptyMap(),
    val playerAges: Map<PlayerId, Int> = emptyMap(),
    val aiStaffEnabled: Boolean = true,
)

sealed interface ManagementError {
    val message: String

    data class Board(val error: BoardError) : ManagementError {
        override val message: String get() = error.message
    }

    data class Staff(val error: StaffError) : ManagementError {
        override val message: String get() = error.message
    }

    data class Decision(val error: MessageEngine.DecisionError) : ManagementError {
        override val message: String get() = "Decisão inválida: $error"
    }

    data class Offer(val error: ManagerCareerEngine.OfferError) : ManagementError {
        override val message: String get() = "Proposta inválida: $error"
    }

    data class ClubNotFound(val clubId: ClubId) : ManagementError {
        override val message: String get() = "Clube desconhecido: ${clubId.value}"
    }

    data class Invalid(val detail: String) : ManagementError {
        override val message: String get() = detail
    }
}

sealed interface ManagementCommandResult {
    data class Success(
        val career: CareerState,
        val detail: String = "",
    ) : ManagementCommandResult

    data class Failure(val error: ManagementError) : ManagementCommandResult
}

object ManagementEngine {

    /** Intervalo das avaliações periódicas da diretoria, em dias. */
    const val BOARD_EVALUATION_INTERVAL_DAYS: Long = 28L

    /**
     * Teto das chaves de efeito já processadas. Medido em regime:
     * +0,21 MB por temporada no save com o teto antigo de 20.000;
     * 4.000 cobre com folga a janela de reprocessamento (efeitos
     * carregam data/temporada passada e a progressão é monotônica).
     */
    private const val MAX_PROCESSED_EFFECT_KEYS: Int = 4_000

    // ------------------------------------------------------------ leitura

    fun clubName(career: CareerState, context: ManagementContext, clubId: ClubId): String =
        context.clubBases[clubId]?.name
            ?: career.management.managerMarket?.club(clubId)?.clubName
            ?: "clube ${clubId.value}"

    fun reputationOf(career: CareerState, context: ManagementContext, clubId: ClubId): Int =
        career.management.dynamicReputation[clubId]
            ?: context.clubBases[clubId]?.reputation
            ?: career.management.managerMarket?.club(clubId)?.clubReputation
            ?: 50

    /** Força do elenco: média do melhor XI (overall corrente), 1..99. */
    fun clubStrength(career: CareerState, context: ManagementContext, clubId: ClubId): Int {
        val squad = career.players.values.filter { it.clubId == clubId }
        val senior = squad.filter { it.squadRole != SquadRole.YOUTH }
        val pool = if (senior.size >= 11) senior else squad
        if (pool.isEmpty()) return reputationOf(career, context, clubId).coerceIn(1, 99)
        val top = pool.map { it.currentOverall }.sortedDescending().take(11)
        return (top.sum().toDouble() / top.size).roundToInt().coerceIn(1, 99)
    }

    fun weeklyStaffCostEur(career: CareerState, clubId: ClubId): Long =
        StaffEngine.weeklyCostEur(career.management.staff, clubId)

    fun staffCandidates(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        role: StaffRole,
        count: Int = 8,
    ): List<StaffCandidate> = StaffEngine.candidateMarket(
        seed = career.rng.seed,
        clubId = clubId,
        role = role,
        seasonYear = financeSeasonYear(context.date),
        reputation = reputationOf(career, context, clubId),
        count = count,
    ).filter { candidate ->
        career.management.staff.members.values.none { it.id == candidate.candidateId }
    }

    fun interviewQuestions(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
    ): List<BoardInterviewQuestion> {
        val board = career.management.boards[clubId] ?: return emptyList()
        return BoardEngine.interviewQuestions(interviewSetup(career, context, clubId, board))
    }

    // ------------------------------------------------------- inicialização

    /**
     * Inicializa (ou completa) a gestão sem fabricar passado: save antigo
     * com ManagementState vazio ganha diretoria/staff/mercado a partir do
     * mundo corrente; estado já existente é preservado e só o que falta
     * é preenchido. Idempotente.
     */
    fun initialize(career: CareerState, context: ManagementContext): CareerState {
        var result = career
        val leagueClubs = leagueClubIds(result, context)

        // Reputação dinâmica nasce da base; depois evolui por resultado.
        val dynamic = result.management.dynamicReputation.toMutableMap()
        for (clubId in leagueClubs) {
            if (clubId !in dynamic) {
                dynamic[clubId] = context.clubBases[clubId]?.reputation ?: 50
            }
        }
        result = result.copy(
            management = result.management.copy(dynamicReputation = dynamic),
        )

        result = initializeStaff(result, context)
        result = initializeBoards(result, context, leagueClubs)
        result = initializeManager(result, context, leagueClubs)

        // Marca os treinadores atuais para a detecção de troca não
        // resetar diretoria de quem já estava no cargo na inicialização.
        val market = result.management.managerMarket
        if (market != null) {
            val keys = market.clubs.mapNotNull { club ->
                club.managerId?.let { managerId ->
                    boardManagerKey(club.clubId, managerId, club.lastManagerChangeEpochDay)
                }
            }
            result = addProcessedKeys(result, keys)
        }
        if (result.management.lastProcessedEpochDay < 0L) {
            result = result.copy(
                management = result.management.copy(
                    lastProcessedEpochDay = context.date.epochDay - 1L,
                ),
            )
        }
        return synchronize(result, context)
    }

    fun ensureInitialized(career: CareerState, context: ManagementContext): CareerState =
        initialize(career, context)

    private fun initializeStaff(career: CareerState, context: ManagementContext): CareerState {
        var result = career
        val existingScouts = result.development.scouting.scouts.values
            .groupBy { it.clubId }
        for (clubId in result.clubs.keys.sortedBy { it.value }) {
            val initKey = "mgmt:staff-initialized:${clubId.value}"
            if (initKey in result.management.processedEffectKeys) continue
            var staff = result.management.staff
            if (staff.membersOf(clubId).isEmpty()) {
                staff = StaffEngine.initializeClubStaff(
                    state = staff,
                    clubId = clubId,
                    reputation = reputationOf(result, context, clubId),
                    seasonYear = financeSeasonYear(context.date),
                    epochDay = context.date.epochDay,
                    seed = result.rng.seed,
                    development = result.development.clubs[clubId],
                ).state
            } else {
                staff = fillMissingStaffRoles(result, context, clubId, staff)
            }
            // Olheiros já existentes no scout são a verdade: substituem os
            // gerados na inicialização, preservando ID e missões.
            val legacy = existingScouts[clubId].orEmpty().sortedBy { it.scoutId }
            if (legacy.isNotEmpty()) {
                val legacyIds = legacy.map { it.scoutId }.toSet()
                var members = staff.members.filterValues { member ->
                    member.clubId != clubId || !member.role.isScout ||
                        member.id in legacyIds
                }
                for (scout in legacy.take(StaffRole.SCOUT.maxPerClub)) {
                    if (scout.scoutId !in members) {
                        val imported = StaffMember.fromScoutState(
                            scout = scout,
                            currentSeasonYear = financeSeasonYear(context.date),
                            contractStartSeasonYear = minOf(
                                financeSeasonYear(context.date),
                                scout.contractUntilSeasonYear,
                            ),
                        )
                        members = members + (imported.id to imported)
                    }
                }
                staff = staff.copy(members = members)
            }
            result = result.copy(management = result.management.copy(staff = staff))
            result = addProcessedKeys(result, listOf(initKey))
        }
        return result
    }

    private fun fillMissingStaffRoles(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        staff: StaffState,
    ): StaffState {
        var members = staff.members
        val reputation = reputationOf(career, context, clubId)
        val seasonYear = financeSeasonYear(context.date)
        for (role in StaffRole.values().filter { !it.isScout }) {
            if (members.values.any { it.clubId == clubId && it.role == role }) continue
            val quality = StaffEngine.targetQualityForReputation(reputation)
            val id = "staff-init-${clubId.value}-${role.name.lowercase()}"
            if (id in members) continue
            val member = StaffMember(
                id = id,
                clubId = clubId,
                role = role,
                name = generatedName(career.rng.seed, clubId.value * 17L + role.ordinal),
                quality = quality,
                specialty = StaffSpecialty.GENERAL,
                weeklyWageEur = StaffEngine.referenceWeeklyWageEur(role, quality),
                contractStartSeasonYear = seasonYear,
                contractUntilSeasonYear = seasonYear + 1,
                hiredEpochDay = context.date.epochDay,
            )
            members = members + (id to member)
        }
        val scoutCount = members.values.count { it.clubId == clubId && it.role.isScout }
        val targetScouts = StaffEngine.targetScoutCount(reputation)
        for (index in scoutCount until targetScouts) {
            val level = when {
                reputation >= 85 -> 4
                reputation >= 70 -> 3
                reputation >= 55 -> 2
                else -> 1
            }
            val quality = ScoutQualityBands.centerQuality(level)
            val id = "staff-init-${clubId.value}-scout-${index + 1}"
            if (id in members) continue
            val member = StaffMember(
                id = id,
                clubId = clubId,
                role = StaffRole.SCOUT,
                name = generatedName(career.rng.seed, clubId.value * 31L + index),
                quality = quality,
                specialty = StaffSpecialty.GENERAL,
                weeklyWageEur = StaffEngine.referenceWeeklyWageEur(
                    StaffRole.SCOUT, quality, StaffSpecialty.GENERAL, level, "WORLD",
                ),
                contractStartSeasonYear = seasonYear,
                contractUntilSeasonYear = seasonYear + 1,
                hiredEpochDay = context.date.epochDay,
                scoutLevel = level,
                regionCode = "WORLD",
            )
            members = members + (id to member)
        }
        return staff.copy(members = members)
    }

    private fun initializeBoards(
        career: CareerState,
        context: ManagementContext,
        leagueClubs: List<ClubId>,
    ): CareerState {
        var result = career
        for (clubId in leagueClubs) {
            val existing = result.management.boards[clubId]
            if (existing != null && existing.objectives.isNotEmpty()) continue
            val seasonYear = existing?.seasonYear
                ?: seasonYearForClub(result, context, clubId)
            val created = createBoardFor(result, context, clubId, seasonYear)
            val board = if (existing == null) {
                created
            } else {
                created.copy(
                    confidence = existing.confidence,
                    patience = existing.patience,
                    ambition = existing.ambition,
                    fanSupport = existing.fanSupport,
                    confidenceHistory = existing.confidenceHistory,
                    interview = if (existing.interview.status == BoardInterviewStatus.PENDING) {
                        existing.interview.copy(
                            stateCompetitionId = created.interview.stateCompetitionId,
                        )
                    } else {
                        existing.interview
                    },
                    pressure = existing.pressure,
                    processedEvaluationKeys = existing.processedEvaluationKeys,
                    lastEvaluationEpochDay = existing.lastEvaluationEpochDay,
                    lastFinancialHealth = existing.lastFinancialHealth,
                )
            }
            result = result.copy(
                management = result.management.copy(
                    boards = result.management.boards + (clubId to board),
                ),
            )
        }
        return result
    }

    private fun initializeManager(
        career: CareerState,
        context: ManagementContext,
        leagueClubs: List<ClubId>,
    ): CareerState {
        var result = career
        val epoch = context.date.epochDay
        val userManagerId = result.management.managerHistory?.identity?.managerId
            ?: result.management.managerMarket?.userManagerId
            ?: "manager:${result.careerId}"

        var history = result.management.managerHistory
        if (history == null) {
            history = ManagerCareerHistory(
                identity = ManagerIdentity(
                    managerId = userManagerId,
                    name = result.managerName,
                ),
                reputation = 50,
            )
        }
        val currentClubId = result.management.managerMarket?.userClubId
            ?: result.currentClubId
        val ongoing = history.tenures.firstOrNull { it.isOngoing }
        history = when {
            currentClubId != null && ongoing == null -> history.copy(
                tenures = history.tenures + ClubTenure(
                    clubId = currentClubId,
                    clubName = clubName(result, context, currentClubId),
                    startedEpochDay = epoch,
                ),
            )
            currentClubId != null && ongoing != null &&
                ongoing.clubId != currentClubId -> history.copy(
                tenures = history.tenures.map { tenure ->
                    if (tenure.isOngoing) {
                        tenure.copy(
                            endedEpochDay = maxOf(epoch, tenure.startedEpochDay),
                            endReason = TenureEndReason.RESIGNED,
                        )
                    } else {
                        tenure
                    }
                } + ClubTenure(
                    clubId = currentClubId,
                    clubName = clubName(result, context, currentClubId),
                    startedEpochDay = epoch,
                ),
            )
            currentClubId == null && ongoing != null -> history.copy(
                tenures = history.tenures.map { tenure ->
                    if (tenure.isOngoing) {
                        tenure.copy(
                            endedEpochDay = maxOf(epoch, tenure.startedEpochDay),
                            endReason = TenureEndReason.RESIGNED,
                        )
                    } else {
                        tenure
                    }
                },
            )
            else -> history
        }

        var market = result.management.managerMarket
        val marketClubIds = (leagueClubs + listOfNotNull(currentClubId)).distinct()
        if (market == null) {
            val cpuManagers = mutableListOf<CpuManager>()
            val clubs = marketClubIds.map { clubId ->
                val reputation = reputationOf(result, context, clubId)
                if (clubId == currentClubId) {
                    ClubEmploymentState(
                        clubId = clubId,
                        clubName = clubName(result, context, clubId),
                        clubReputation = reputation,
                        leagueTier = leagueTierOf(context, clubId),
                        managerId = userManagerId,
                        lastManagerChangeEpochDay = epoch,
                    )
                } else {
                    val cpu = cpuManagerFor(result, context, clubId, reputation, epoch)
                    cpuManagers += cpu
                    ClubEmploymentState(
                        clubId = clubId,
                        clubName = clubName(result, context, clubId),
                        clubReputation = reputation,
                        leagueTier = leagueTierOf(context, clubId),
                        managerId = cpu.managerId,
                        lastManagerChangeEpochDay = epoch,
                    )
                }
            }
            // Pool de desempregados: vaga futura tem candidato sem inventar
            // nome real; são treinadores fictícios do mundo, como o staff.
            for (index in 0 until 40) {
                val reputation = 35 + ((index * 37 + 11) % 46)
                cpuManagers += CpuManager(
                    managerId = "cpu-manager-pool-${index + 1}",
                    name = generatedName(result.rng.seed, 90_000L + index),
                    reputation = reputation,
                    currentClubId = null,
                    unemployedSinceEpochDay = epoch - 15L - index,
                )
            }
            market = ManagerMarketState(
                userManagerId = userManagerId,
                clubs = clubs,
                cpuManagers = cpuManagers,
                userClubId = currentClubId,
                userUnemployedSinceEpochDay = if (currentClubId == null) epoch else null,
                lastProcessedEpochDay = epoch - 1L,
            )
        } else {
            // Completa clubes que entraram no mundo depois (ex.: save antigo).
            val known = market.clubs.map { it.clubId }.toSet()
            val missing = marketClubIds.filter { it !in known }
            if (missing.isNotEmpty()) {
                var cpuManagers = market.cpuManagers
                var clubs = market.clubs
                for (clubId in missing) {
                    val reputation = reputationOf(result, context, clubId)
                    if (clubId == market.userClubId) {
                        clubs += ClubEmploymentState(
                            clubId = clubId,
                            clubName = clubName(result, context, clubId),
                            clubReputation = reputation,
                            leagueTier = leagueTierOf(context, clubId),
                            managerId = market.userManagerId,
                            lastManagerChangeEpochDay = epoch,
                        )
                    } else {
                        val cpu = cpuManagerFor(result, context, clubId, reputation, epoch)
                        if (cpuManagers.none { it.managerId == cpu.managerId }) {
                            cpuManagers += cpu
                        }
                        clubs += ClubEmploymentState(
                            clubId = clubId,
                            clubName = clubName(result, context, clubId),
                            clubReputation = reputation,
                            leagueTier = leagueTierOf(context, clubId),
                            managerId = cpu.managerId,
                            lastManagerChangeEpochDay = epoch,
                        )
                    }
                }
                market = market.copy(clubs = clubs, cpuManagers = cpuManagers)
            }
        }
        result = result.copy(
            management = result.management.copy(
                managerHistory = history,
                managerMarket = market,
            ),
        )
        return result
    }

    private fun cpuManagerFor(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        clubReputation: Int,
        epoch: Long,
    ): CpuManager {
        val jitter = ((clubId.value * 13L + career.rng.seed) % 17L).toInt() - 8
        return CpuManager(
            managerId = "cpu-manager-${clubId.value}",
            name = generatedName(career.rng.seed, clubId.value * 101L),
            reputation = (clubReputation + jitter).coerceIn(1, 100),
            currentClubId = clubId,
            unemployedSinceEpochDay = null,
        )
    }

    // ---------------------------------------------------------- espelhos

    fun synchronize(career: CareerState, context: ManagementContext): CareerState {
        val management = career.management
        if (management.managerHistory == null || management.managerMarket == null) {
            return career
        }
        var result = career
        // Confiança: board é a fonte, clube é espelho de leitura.
        if (management.boards.isNotEmpty()) {
            result = result.copy(
                clubs = result.clubs.mapValues { (clubId, club) ->
                    val board = management.boards[clubId]
                    if (board == null || club.boardConfidence == board.confidence) {
                        club
                    } else {
                        club.copy(boardConfidence = board.confidence)
                    }
                },
            )
        }
        // Qualidades de desenvolvimento espelham a comissão.
        if (result.development.clubs.isNotEmpty()) {
            val devClubs = result.development.clubs.mapValues { (clubId, dev) ->
                val qualities = StaffEngine.developmentQualities(
                    result.management.staff, clubId,
                )
                dev.copy(
                    assistantQuality = qualities.assistantQuality,
                    youthCoachQuality = qualities.youthCoachQuality,
                    fitnessCoachQuality = qualities.fitnessCoachQuality,
                )
            }
            result = result.copy(
                development = result.development.copy(clubs = devClubs),
            )
        }
        // Olheiros espelham o staff; missão de quem saiu é encerrada.
        val staffScouts = result.management.staff.members.values
            .filter { it.role.isScout }
            .mapNotNull { it.toScoutState() }
            .associateBy { it.scoutId }
        val scouting = result.development.scouting
        if (scouting.scouts != staffScouts ||
            scouting.missions.values.any { !it.completed && it.scoutId !in staffScouts }
        ) {
            result = result.copy(
                development = result.development.copy(
                    scouting = scouting.copy(
                        scouts = staffScouts,
                        missions = scouting.missions.mapValues { (_, mission) ->
                            if (!mission.completed && mission.scoutId !in staffScouts) {
                                mission.copy(completed = true)
                            } else {
                                mission
                            }
                        },
                    ),
                ),
            )
        }
        val userClubId = result.management.managerMarket?.userClubId
        if (result.currentClubId != userClubId) {
            result = result.copy(currentClubId = userClubId)
        }
        return result
    }

    // ------------------------------------------------------------- dia

    /**
     * Dia da gestão, antes dos jogos: decisões vencidas cobram o preço
     * declarado, mercado de treinadores gira (propostas, vagas), troca de
     * treinador reseta a diretoria do clube e eventos reais recentes
     * viram mensagem. Repetir o mesmo dia é no-op.
     */
    fun processDay(career: CareerState, context: ManagementContext): CareerState {
        var result = ensureInitialized(career, context)
        val epoch = context.date.epochDay
        if (result.management.lastProcessedEpochDay >= epoch) {
            return synchronize(result, context)
        }
        val previousProcessed = result.management.lastProcessedEpochDay

        // 1) Decisões ignoradas: consequência declarada, uma vez.
        val expirations = MessageEngine.processExpirations(
            result.management.inbox, epoch,
        )
        if (expirations.expired.isNotEmpty()) {
            result = result.copy(
                management = result.management.copy(inbox = expirations.inbox),
            )
            for (expired in expirations.expired) {
                result = applyMessageEffects(
                    result, context, expired.effects, expired.sourceKey,
                )
            }
        }

        // 2) Mercado de treinadores: vencem propostas, nascem propostas,
        // CPU preenche vagas (clube reservado por proposta não é tocado).
        val market = result.management.managerMarket
        val history = result.management.managerHistory
        if (market != null && history != null) {
            val day = ManagerCareerEngine.processManagerMarketDay(
                market = market,
                history = history,
                currentEpochDay = epoch,
                seed = result.rng.seed,
            )
            if (day.processed) {
                result = result.copy(
                    management = result.management.copy(managerMarket = day.market),
                )
                val events = mutableListOf<MessageEngine.InboxSourceEvent>()
                for (offer in day.offersAdded) {
                    events += jobOfferEvent(result, context, offer)
                }
                for (offer in day.expiredOffers) {
                    events += MessageEngine.InboxSourceEvent(
                        sourceKey = "job-offer-expired:${offer.id}",
                        sourceKind = MessageSourceKind.EMPLOYMENT,
                        epochDay = epoch,
                        clubId = offer.clubId,
                        clubName = offer.clubName,
                        sourceDetail = "A proposta do ${offer.clubName} venceu sem resposta.",
                        priority = MessagePriority.HIGH,
                    )
                }
                for (filled in day.filledVacancies) {
                    val wasUserClub = result.management.managerHistory?.tenures
                        ?.any { it.clubId == filled.clubId } == true
                    if (wasUserClub) {
                        events += MessageEngine.InboxSourceEvent(
                            sourceKey = "manager-appointed:${filled.clubId.value}:" +
                                "$epoch:${filled.managerId}",
                            sourceKind = MessageSourceKind.EMPLOYMENT,
                            epochDay = epoch,
                            clubId = filled.clubId,
                            clubName = clubName(result, context, filled.clubId),
                            sourceDetail = "O ${clubName(result, context, filled.clubId)} " +
                                "anunciou o novo treinador.",
                        )
                    }
                }
                result = generateMessages(result, events)
            }
        }

        // 3) Troca de treinador reseta a diretoria (confiança é no
        // treinador, não no clube) e conta como troca no harness.
        result = detectManagerChanges(result, context)

        // 4) Eventos reais recentes viram caixa de entrada.
        result = scanWorldEvents(result, context, previousProcessed)

        result = result.copy(
            management = result.management.copy(
                inbox = MessageEngine.prune(result.management.inbox, epoch),
                lastProcessedEpochDay = epoch,
            ),
        )
        return synchronize(result, context)
    }

    private fun detectManagerChanges(
        career: CareerState,
        context: ManagementContext,
    ): CareerState {
        var result = career
        val market = result.management.managerMarket ?: return result
        for (club in market.clubs) {
            val managerId = club.managerId ?: continue
            val key = boardManagerKey(
                club.clubId, managerId, club.lastManagerChangeEpochDay,
            )
            if (key in result.management.processedEffectKeys) continue
            val isUserClub = club.clubId == market.userClubId
            val seasonYear = result.management.boards[club.clubId]?.seasonYear
                ?: seasonYearForClub(result, context, club.clubId)
            val board = createBoardFor(
                result, context, club.clubId, seasonYear,
                interviewContext = if (isUserClub) {
                    BoardInterviewContext.HIRING
                } else {
                    BoardInterviewContext.INITIAL
                },
            )
            result = result.copy(
                management = result.management.copy(
                    boards = result.management.boards + (club.clubId to board),
                ),
            )
            result = addProcessedKeys(
                result,
                listOf(
                    key,
                    "mgmt:manager-change:${club.clubId.value}:" +
                        "${context.date.epochDay}:$managerId",
                ),
            )
        }
        return result
    }

    private fun scanWorldEvents(
        career: CareerState,
        context: ManagementContext,
        sinceEpochDay: Long,
    ): CareerState {
        val userClubId = career.management.managerMarket?.userClubId
            ?: career.currentClubId ?: return career
        val epoch = context.date.epochDay
        val events = mutableListOf<MessageEngine.InboxSourceEvent>()

        // Ledger financeiro do clube do usuário: aporte e prêmio.
        for (entry in career.financeLedger) {
            if (entry.clubId != userClubId || entry.epochDay < sinceEpochDay) continue
            if (entry.type != FinanceEntryType.BOARD_INJECTION &&
                entry.type != FinanceEntryType.PRIZE_INCOME
            ) {
                continue
            }
            events += MessageEngine.fromFinanceEntry(
                entry,
                clubName = clubName(career, context, userClubId),
            ).copy(
                sourceKind = if (entry.type == FinanceEntryType.BOARD_INJECTION) {
                    MessageSourceKind.BOARD
                } else {
                    MessageSourceKind.FINANCE
                },
                priority = MessagePriority.HIGH,
            )
        }

        // Mercado: movimentação concluída envolvendo o clube.
        for (record in career.market.history) {
            if (record.epochDay < sinceEpochDay) continue
            if (record.toClubId != userClubId && record.fromClubId != userClubId) {
                continue
            }
            events += MessageEngine.fromTransferRecord(
                record = record,
                playerName = playerName(career, context, record.playerId),
                fromClubName = record.fromClubId?.let {
                    clubName(career, context, it)
                } ?: "",
                toClubName = clubName(career, context, record.toClubId),
            )
        }

        // Lesões do elenco do usuário.
        for (player in career.players.values) {
            if (player.clubId != userClubId) continue
            val injury = player.injury ?: continue
            if (injury.occurredEpochDay < sinceEpochDay ||
                injury.occurredEpochDay < 0L || injury.daysRemaining <= 0
            ) {
                continue
            }
            events += MessageEngine.InboxSourceEvent(
                sourceKey = "injury:${player.playerId.value}:${injury.occurredEpochDay}",
                sourceKind = MessageSourceKind.INJURY,
                epochDay = injury.occurredEpochDay,
                clubId = userClubId,
                playerId = player.playerId,
                clubName = clubName(career, context, userClubId),
                playerName = playerName(career, context, player.playerId),
                sourceDetail = "${injury.type}" +
                    if (injury.cause.isNotBlank()) ": ${injury.cause}." else ".",
                daysUnavailable = injury.daysRemaining,
                priority = MessagePriority.HIGH,
            )
        }

        // Base: fornada e promoção ao profissional.
        for (intake in career.development.academy.intakes) {
            if (intake.clubId != userClubId) continue
            if (intake.seasonYear != financeSeasonYear(context.date) &&
                intake.seasonYear != context.date.year
            ) {
                continue
            }
            events += MessageEngine.InboxSourceEvent(
                sourceKey = "academy-intake:${userClubId.value}:${intake.seasonYear}",
                sourceKind = MessageSourceKind.ACADEMY,
                epochDay = epoch,
                clubId = userClubId,
                clubName = clubName(career, context, userClubId),
                sourceDetail = "Nova fornada da base: ${intake.playerIds.size} jovens " +
                    "registrados (${intake.generatedCount} gerados).",
                priority = MessagePriority.LOW,
            )
        }
        for (youth in career.development.academy.youth.values) {
            if (youth.academyClubId != userClubId) continue
            if (youth.promotedEpochDay < sinceEpochDay ||
                youth.promotedEpochDay < 0L
            ) {
                continue
            }
            if (youth.status != YouthStatus.PROMOTED &&
                youth.status != YouthStatus.LOANED
            ) {
                continue
            }
            events += MessageEngine.InboxSourceEvent(
                sourceKey = "academy-promotion:${youth.playerId.value}:" +
                    "${youth.promotedEpochDay}",
                sourceKind = MessageSourceKind.ACADEMY,
                epochDay = youth.promotedEpochDay,
                clubId = userClubId,
                playerId = youth.playerId,
                clubName = clubName(career, context, userClubId),
                playerName = playerName(career, context, youth.playerId),
                sourceDetail = "Jovem da base promovido ao elenco profissional.",
            )
        }

        // Promessa de minutos cobrada: dívida real vira decisão real.
        for (player in career.players.values) {
            if (player.clubId != userClubId) continue
            if (player.promiseDebtMinutes < 90 || player.morale > 50) continue
            val bucket = player.promiseDebtMinutes / 90
            val name = playerName(career, context, player.playerId)
            events += MessageEngine.InboxSourceEvent(
                sourceKey = "promise-debt:${player.playerId.value}:" +
                    "${career.seasonYear}:$bucket",
                sourceKind = MessageSourceKind.DECISION,
                epochDay = epoch,
                clubId = userClubId,
                playerId = player.playerId,
                clubName = clubName(career, context, userClubId),
                playerName = name,
                sourceDetail = "$name acumula ${player.promiseDebtMinutes} minutos " +
                    "de promessa não entregue e pede uma definição.",
                decision = MessageDecision(
                    kind = MessageDecisionKind.PLAYER_PROMISE,
                    expiresEpochDay = epoch + 7L,
                    options = listOf(
                        MessageDecisionOption(
                            id = "promise-60",
                            label = "Prometer 60 minutos por jogo",
                            effects = listOf(
                                MessageEffect(
                                    kind = MessageEffectKind.PROMISE_MINUTES,
                                    playerId = player.playerId,
                                    minutesPerMatch = 60,
                                ),
                                MessageEffect(
                                    kind = MessageEffectKind.PLAYER_MORALE,
                                    playerId = player.playerId,
                                    delta = 6,
                                ),
                            ),
                        ),
                        MessageDecisionOption(
                            id = "honest-rotation",
                            label = "Ser honesto: será rotação, sem promessa",
                            effects = listOf(
                                MessageEffect(
                                    kind = MessageEffectKind.PROMISE_MINUTES,
                                    playerId = player.playerId,
                                    minutesPerMatch = 0,
                                ),
                                MessageEffect(
                                    kind = MessageEffectKind.PLAYER_MORALE,
                                    playerId = player.playerId,
                                    delta = -4,
                                ),
                                MessageEffect(
                                    kind = MessageEffectKind.CLUB_MORALE,
                                    clubId = userClubId,
                                    delta = 2,
                                ),
                            ),
                        ),
                        MessageDecisionOption(
                            id = "loan-list",
                            label = "Colocar para empréstimo",
                            effects = listOf(
                                MessageEffect(
                                    kind = MessageEffectKind.PROMISE_MINUTES,
                                    playerId = player.playerId,
                                    minutesPerMatch = 0,
                                ),
                                MessageEffect(
                                    kind = MessageEffectKind.PLAYER_MORALE,
                                    playerId = player.playerId,
                                    delta = -8,
                                ),
                                MessageEffect(
                                    kind = MessageEffectKind.CLUB_MORALE,
                                    clubId = userClubId,
                                    delta = 1,
                                ),
                            ),
                        ),
                    ),
                    ignoredEffects = listOf(
                        MessageEffect(
                            kind = MessageEffectKind.PLAYER_MORALE,
                            playerId = player.playerId,
                            delta = -6,
                        ),
                    ),
                ),
            )
        }
        return generateMessages(career, events)
    }

    // ----------------------------------------------------------- segunda

    /**
     * Segunda-feira da gestão: folha da comissão no ledger único (uma
     * vez por clube/semana), CPU cuidando da própria comissão pelos
     * mesmos comandos e avaliações periódicas da diretoria.
     */
    fun processMonday(career: CareerState, context: ManagementContext): CareerState {
        var result = ensureInitialized(career, context)
        val epoch = context.date.epochDay

        for (clubId in result.clubs.keys.sortedBy { it.value }) {
            val effect = StaffEngine.weeklyWageLedgerEffect(
                result.management.staff, clubId, epoch,
            ) ?: continue
            result = postStaffEffect(result, context, effect)
        }

        if (context.aiStaffEnabled) {
            val userClubId = result.management.managerMarket?.userClubId
            for (clubId in result.clubs.keys.sortedBy { it.value }) {
                if (clubId == userClubId) continue
                val cpuContext = StaffEngine.CpuStaffContext(
                    clubId = clubId,
                    reputation = reputationOf(result, context, clubId),
                    seasonYear = financeSeasonYear(context.date),
                    epochDay = epoch,
                    seed = result.rng.seed,
                    budget = staffBudget(result, clubId),
                )
                val plan = StaffEngine.planCpuStaff(result.management.staff, cpuContext)
                when (
                    val applied = StaffEngine.applyCpuStaffPlan(
                        result.management.staff, plan, cpuContext,
                    )
                ) {
                    is StaffCommandResult.Success -> {
                        result = result.copy(
                            management = result.management.copy(staff = applied.state),
                        )
                        for (effect in applied.effects) {
                            result = postStaffEffect(result, context, effect)
                        }
                    }
                    is StaffCommandResult.Failure -> Unit
                }
            }
        }

        result = evaluateBoardsPeriodic(result, context)
        return synchronize(result, context)
    }

    private fun evaluateBoardsPeriodic(
        career: CareerState,
        context: ManagementContext,
    ): CareerState {
        var result = career
        val epoch = context.date.epochDay
        val market = result.management.managerMarket ?: return result
        for (club in market.clubs.sortedBy { it.clubId.value }) {
            if (club.managerId == null) continue
            val board = result.management.boards[club.clubId] ?: continue
            val ultimatumExpired = board.pressure.level ==
                BoardPressureLevel.ULTIMATUM &&
                (board.pressure.ultimatumDeadlineEpochDay ?: Long.MAX_VALUE) < epoch
            val due = board.lastEvaluationEpochDay < 0L ||
                epoch - board.lastEvaluationEpochDay >= BOARD_EVALUATION_INTERVAL_DAYS ||
                ultimatumExpired
            if (!due) continue
            val key = "board-eval:${club.clubId.value}:${board.seasonYear}:$epoch"
            result = evaluateBoard(
                career = result,
                context = context,
                clubId = club.clubId,
                evaluationKey = key,
                kind = BoardEvaluationKind.PERIODIC,
                objectiveValues = nonCompetitionObjectiveValues(
                    result, context, club.clubId, board,
                ),
            )
        }
        return result
    }

    /**
     * Avalia uma diretoria e aplica o relatório inteiro: orçamento,
     * moral, reputação do treinador, objetivos resolvidos, mensagem,
     * decisão de pressão e demissão quando a escada chega ao fim.
     */
    private fun evaluateBoard(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        evaluationKey: String,
        kind: BoardEvaluationKind,
        objectiveValues: Map<String, Long>,
    ): CareerState {
        val board = career.management.boards[clubId] ?: return career
        val epoch = context.date.epochDay
        val results = resultsSnapshot(career, context, clubId, board)
        val fanSignal = if (results != null && results.matchesPlayed >= 3) {
            val pointsMilli = results.points * 1000 / (results.matchesPlayed * 3)
            (25 + pointsMilli * 55 / 1000).coerceIn(0, 100)
        } else {
            board.fanSupport
        }
        val input = BoardEvaluationInput(
            evaluationKey = evaluationKey,
            epochDay = epoch,
            kind = kind,
            results = results,
            objectiveValues = objectiveValues,
            financialHealth = career.clubs[clubId]?.let {
                FinanceEngine.healthFor(career, clubId)
            },
            squadMorale = career.clubs[clubId]?.morale,
            fanSupportSignal = fanSignal,
            transferBudgetEur = maxOf(
                0L, FinanceEngine.availableTransferBudgetEur(career, clubId),
            ),
        )
        val evaluated = when (val outcome = BoardEngine.evaluate(board, input)) {
            is BoardEvaluationResult.Success -> outcome
            is BoardEvaluationResult.Failure -> return career
        }
        var result = career.copy(
            management = career.management.copy(
                boards = career.management.boards + (clubId to evaluated.state),
            ),
        )
        val report = evaluated.report
        if (report.alreadyProcessed) return synchronize(result, context)

        for (effect in report.effects) {
            result = applyBoardEffect(result, context, clubId, effect)
        }
        if (report.resolvedObjectives.isNotEmpty()) {
            result = addProcessedKeys(
                result,
                report.resolvedObjectives.map { objective ->
                    "mgmt:objective:${clubId.value}:${objective.id}:${objective.status.name}"
                },
            )
        }

        val isUserClub = clubId == result.management.managerMarket?.userClubId
        if (isUserClub) {
            val pressureChanged = report.pressureBefore != report.pressureAfter
            if (report.resolvedObjectives.isNotEmpty() || pressureChanged ||
                abs(report.confidenceAfter - report.confidenceBefore) >= 4
            ) {
                val detail = report.eventsAdded.joinToString(" ") { it.description }
                    .ifBlank { "Avaliação periódica da diretoria." }
                result = generateMessages(
                    result,
                    listOf(
                        MessageEngine.InboxSourceEvent(
                            sourceKey = evaluationKey,
                            sourceKind = MessageSourceKind.BOARD,
                            epochDay = epoch,
                            clubId = clubId,
                            clubName = clubName(result, context, clubId),
                            sourceDetail = detail,
                            priority = MessagePriority.HIGH,
                        ),
                    ),
                )
            }
            val escalated = report.pressureAfter.ordinal > report.pressureBefore.ordinal
            if (escalated && !report.dismissalRecommended) {
                result = generateMessages(
                    result,
                    listOf(boardPressureDecisionEvent(result, context, clubId, evaluationKey)),
                )
            }
        }

        if (report.dismissalRecommended) {
            result = sackManager(result, context, clubId)
        }
        return synchronize(result, context)
    }

    private fun boardPressureDecisionEvent(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        evaluationKey: String,
    ): MessageEngine.InboxSourceEvent {
        val epoch = context.date.epochDay
        val board = career.management.boards[clubId]
        return MessageEngine.InboxSourceEvent(
            sourceKey = "board-pressure:$evaluationKey",
            sourceKind = MessageSourceKind.DECISION,
            epochDay = epoch,
            clubId = clubId,
            clubName = clubName(career, context, clubId),
            sourceDetail = "A diretoria elevou a pressão para " +
                "${board?.pressure?.level}. ${board?.pressure?.reason ?: ""}".trim(),
            decision = MessageDecision(
                kind = MessageDecisionKind.BOARD_RESPONSE,
                expiresEpochDay = epoch + 7L,
                options = listOf(
                    MessageDecisionOption(
                        id = "accept-plan",
                        label = "Aceitar o plano e cobrar o elenco",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.BOARD_CONFIDENCE,
                                clubId = clubId,
                                delta = 2,
                            ),
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                clubId = clubId,
                                delta = -2,
                            ),
                        ),
                    ),
                    MessageDecisionOption(
                        id = "ask-patience",
                        label = "Pedir paciência e proteger o grupo",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.BOARD_CONFIDENCE,
                                clubId = clubId,
                                delta = -1,
                            ),
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                clubId = clubId,
                                delta = 2,
                            ),
                        ),
                    ),
                    MessageDecisionOption(
                        id = "public-pressure",
                        label = "Pressionar a diretoria publicamente",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.BOARD_CONFIDENCE,
                                clubId = clubId,
                                delta = -4,
                            ),
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                clubId = clubId,
                                delta = 3,
                            ),
                        ),
                    ),
                ),
                ignoredEffects = listOf(
                    MessageEffect(
                        kind = MessageEffectKind.BOARD_CONFIDENCE,
                        clubId = clubId,
                        delta = -3,
                    ),
                ),
            ),
        )
    }

    private fun applyBoardEffect(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        effect: BoardEffects,
    ): CareerState {
        if (effect.ledgerKey in career.management.processedEffectKeys) return career
        var result = career
        val club = result.clubs[clubId]
        if (club != null && (effect.budgetDeltaEur != 0L ||
                effect.wageBudgetDeltaWeeklyEur != 0L || effect.moraleDelta != 0)
        ) {
            // Orçamento é autorização, não caixa: ajusta o teto, nunca
            // lança como receita no ledger. O recibo é a chave processada
            // + evento da diretoria + mensagem.
            result = result.copy(
                clubs = result.clubs + (clubId to club.copy(
                    morale = (club.morale + effect.moraleDelta).coerceIn(0, 100),
                    finance = club.finance.copy(
                        transferBudgetEur = maxOf(
                            0L, club.finance.transferBudgetEur + effect.budgetDeltaEur,
                        ),
                        wageBudgetWeeklyEur = maxOf(
                            0L,
                            club.finance.wageBudgetWeeklyEur +
                                effect.wageBudgetDeltaWeeklyEur,
                        ),
                    ),
                )),
            )
        }
        if (effect.reputationDelta != 0) {
            result = applyManagerReputationDelta(
                result, clubId, effect.reputationDelta,
            )
        }
        result = addProcessedKeys(result, listOf(effect.ledgerKey))
        return result
    }

    private fun applyManagerReputationDelta(
        career: CareerState,
        clubId: ClubId,
        delta: Int,
    ): CareerState {
        val market = career.management.managerMarket ?: return career
        val managerId = market.club(clubId)?.managerId ?: return career
        return if (managerId == market.userManagerId) {
            val history = career.management.managerHistory ?: return career
            career.copy(
                management = career.management.copy(
                    managerHistory = history.copy(
                        reputation = (history.reputation + delta).coerceIn(1, 100),
                    ),
                ),
            )
        } else {
            career.copy(
                management = career.management.copy(
                    managerMarket = market.copy(
                        cpuManagers = market.cpuManagers.map { cpu ->
                            if (cpu.managerId == managerId) {
                                cpu.copy(
                                    reputation = (cpu.reputation + delta)
                                        .coerceIn(1, 100),
                                )
                            } else {
                                cpu
                            }
                        },
                    ),
                ),
            )
        }
    }

    /** Demite o treinador do clube (usuário ou CPU) pela escada da diretoria. */
    private fun sackManager(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
    ): CareerState {
        val market = career.management.managerMarket ?: return career
        val history = career.management.managerHistory ?: return career
        val club = market.club(clubId) ?: return career
        val managerId = club.managerId ?: return career
        val epoch = context.date.epochDay
        var result = career
        if (managerId == market.userManagerId) {
            val left = ManagerCareerEngine.sackUser(market, history, epoch)
            if (!left.applied) return career
            result = result.copy(
                management = result.management.copy(
                    managerMarket = left.market,
                    managerHistory = left.history,
                ),
            )
            result = generateMessages(
                result,
                listOf(
                    MessageEngine.InboxSourceEvent(
                        sourceKey = "mgmt:sacked:${clubId.value}:$epoch:$managerId",
                        sourceKind = MessageSourceKind.EMPLOYMENT,
                        epochDay = epoch,
                        clubId = clubId,
                        clubName = clubName(result, context, clubId),
                        sourceDetail = "Você foi demitido pelo " +
                            "${clubName(result, context, clubId)}. A carreira continua: " +
                            "propostas de clubes vagos seguem chegando.",
                        priority = MessagePriority.URGENT,
                    ),
                ),
            )
        } else {
            result = result.copy(
                management = result.management.copy(
                    managerMarket = market.copy(
                        clubs = market.clubs.map { existing ->
                            if (existing.clubId == clubId) {
                                existing.copy(
                                    managerId = null,
                                    vacancySinceEpochDay = epoch,
                                    lastManagerChangeEpochDay = epoch,
                                )
                            } else {
                                existing
                            }
                        },
                        cpuManagers = market.cpuManagers.map { cpu ->
                            if (cpu.managerId == managerId) {
                                cpu.copy(
                                    reputation = (cpu.reputation - 3).coerceIn(1, 100),
                                    currentClubId = null,
                                    unemployedSinceEpochDay = epoch,
                                )
                            } else {
                                cpu
                            }
                        },
                    ),
                ),
            )
        }
        result = addProcessedKeys(
            result,
            listOf(
                "mgmt:sacked:${clubId.value}:$epoch:$managerId",
                "mgmt:manager-change:${clubId.value}:$epoch:vacant",
            ),
        )
        return synchronize(result, context)
    }

    // ------------------------------------------------------------ partida

    /**
     * Partida do clube do usuário: entra no histórico agregado/recordes
     * e vira mensagem com placar real. Goleada (a favor ou contra) pede
     * posicionamento à imprensa, com consequência declarada.
     */
    fun recordMatch(
        career: CareerState,
        context: ManagementContext,
        match: ScheduledMatch,
    ): CareerState {
        var result = ensureInitialized(career, context)
        val outcome = match.outcome ?: return result
        val userClubId = result.management.managerMarket?.userClubId
            ?: return result
        if (match.homeClubId != userClubId && match.awayClubId != userClubId) {
            return result
        }
        val history = result.management.managerHistory ?: return result
        val isHome = match.homeClubId == userClubId
        val goalsFor = if (isHome) outcome.homeGoals else outcome.awayGoals
        val goalsAgainst = if (isHome) outcome.awayGoals else outcome.homeGoals
        val opponentId = if (isHome) match.awayClubId else match.homeClubId
        val recorded = ManagerCareerEngine.recordMatch(
            history,
            ManagerCareerEngine.ManagerMatchEvent(
                key = match.id,
                epochDay = match.date.epochDay,
                clubId = userClubId,
                clubName = clubName(result, context, userClubId),
                competitionId = match.competitionId,
                goalsFor = goalsFor,
                goalsAgainst = goalsAgainst,
                opponentClubName = clubName(result, context, opponentId),
            ),
        )
        if (recorded.applied) {
            result = result.copy(
                management = result.management.copy(managerHistory = recorded.history),
            )
        }
        val events = mutableListOf(
            MessageEngine.InboxSourceEvent(
                sourceKey = "match:${match.id}",
                sourceKind = MessageSourceKind.MATCH,
                epochDay = match.date.epochDay,
                clubId = userClubId,
                competitionId = match.competitionId,
                clubName = clubName(result, context, userClubId),
                competitionName = competitionName(match.competitionId),
                opponentClubName = clubName(result, context, opponentId),
                goalsFor = goalsFor,
                goalsAgainst = goalsAgainst,
            ),
        )
        if (abs(goalsFor - goalsAgainst) >= 3) {
            val epoch = match.date.epochDay
            events += MessageEngine.InboxSourceEvent(
                sourceKey = "press:${match.id}",
                sourceKind = MessageSourceKind.DECISION,
                epochDay = epoch,
                clubId = userClubId,
                competitionId = match.competitionId,
                clubName = clubName(result, context, userClubId),
                competitionName = competitionName(match.competitionId),
                opponentClubName = clubName(result, context, opponentId),
                goalsFor = goalsFor,
                goalsAgainst = goalsAgainst,
                sourceDetail = "A imprensa aguarda seu posicionamento após o " +
                    "$goalsFor x $goalsAgainst.",
                decision = MessageDecision(
                    kind = MessageDecisionKind.PRESS_RESPONSE,
                    expiresEpochDay = epoch + 5L,
                    options = listOf(
                        MessageDecisionOption(
                            id = "praise-team",
                            label = "Elogiar o grupo publicamente",
                            effects = listOf(
                                MessageEffect(
                                    kind = MessageEffectKind.CLUB_MORALE,
                                    clubId = userClubId,
                                    delta = 3,
                                ),
                                MessageEffect(
                                    kind = MessageEffectKind.BOARD_CONFIDENCE,
                                    clubId = userClubId,
                                    delta = 1,
                                ),
                            ),
                        ),
                        MessageDecisionOption(
                            id = "measured",
                            label = "Discurso medido, foco no próximo jogo",
                            effects = listOf(
                                MessageEffect(
                                    kind = MessageEffectKind.CLUB_MORALE,
                                    clubId = userClubId,
                                    delta = 1,
                                ),
                            ),
                        ),
                        MessageDecisionOption(
                            id = "demand-more",
                            label = "Cobrar mais do elenco",
                            effects = listOf(
                                MessageEffect(
                                    kind = MessageEffectKind.CLUB_MORALE,
                                    clubId = userClubId,
                                    delta = -2,
                                ),
                                MessageEffect(
                                    kind = MessageEffectKind.BOARD_CONFIDENCE,
                                    clubId = userClubId,
                                    delta = 2,
                                ),
                            ),
                        ),
                    ),
                    ignoredEffects = listOf(
                        MessageEffect(
                            kind = MessageEffectKind.CLUB_MORALE,
                            clubId = userClubId,
                            delta = -1,
                        ),
                    ),
                ),
            )
        }
        result = generateMessages(result, events)
        return synchronize(result, context)
    }

    // --------------------------------------------------- fim de competição

    /**
     * Fim de competição: objetivos-contrato são apurados com valor real
     * (posição, playoff/estadual, finanças, jovens, identidade), a
     * reputação dinâmica do clube se move e a temporada do treinador
     * entra no histórico. Chamado exatamente uma vez pela progressão,
     * antes do reset de estatísticas e depois dos prêmios.
     */
    fun completeCompetition(
        career: CareerState,
        context: ManagementContext,
        state: CompetitionSeasonState,
        standings: List<ClubId>,
        champion: ClubId?,
        playoffWinner: ClubId?,
    ): CareerState {
        var result = ensureInitialized(career, context)
        val definition = CompetitionDefinitions.byId(state.competitionId)
            ?: return result
        val isState = definition.kind == CompetitionKind.STATE_CHAMPIONSHIP
        val isPrimaryLeague = !isState

        for (clubId in state.clubIds) {
            val board = result.management.boards[clubId] ?: continue
            val values = objectiveValuesForCompletion(
                result, context, clubId, board, state, standings, champion, playoffWinner,
            )
            result = if (isState) {
                // Estadual resolve o objetivo estadual; o resto da
                // temporada (liga/finanças/jovens) segue em curso.
                val stateValues = values.filterKeys { objectiveId ->
                    board.objectives.any {
                        it.id == objectiveId &&
                            it.kind == BoardObjectiveKind.STATE_CHAMPIONSHIP
                    }
                }
                if (stateValues.isEmpty()) {
                    result
                } else {
                    evaluateBoard(
                        career = result,
                        context = context,
                        clubId = clubId,
                        evaluationKey = "board-state-end:${clubId.value}:" +
                            "${state.competitionId.value}:${state.seasonYear}",
                        kind = BoardEvaluationKind.PERIODIC,
                        objectiveValues = stateValues,
                    )
                }
            } else {
                evaluateBoard(
                    career = result,
                    context = context,
                    clubId = clubId,
                    evaluationKey = "board-season-end:${clubId.value}:" +
                        "${state.competitionId.value}:${state.seasonYear}",
                    kind = BoardEvaluationKind.SEASON_END,
                    objectiveValues = values,
                )
            }
            if (isPrimaryLeague) {
                result = updateDynamicReputation(
                    result, context, clubId, state, standings, champion, playoffWinner,
                )
            }
        }

        result = recordManagerSeason(
            result, context, state, standings, champion, playoffWinner, isPrimaryLeague,
        )

        val userClubId = result.management.managerMarket?.userClubId
        if (userClubId != null && userClubId in state.clubIds) {
            val position = standings.indexOf(userClubId) + 1
            val detail = when {
                champion == userClubId ->
                    "Campeão da ${definition.name} ${state.seasonYear}."
                isPrimaryLeague && isPromoted(state, standings, playoffWinner, userClubId) ->
                    "Acesso garantido na ${definition.name} ${state.seasonYear}."
                isPrimaryLeague && isRelegated(state, standings, userClubId) ->
                    "Rebaixamento na ${definition.name} ${state.seasonYear}."
                else ->
                    "${definition.name} ${state.seasonYear} encerrada na " +
                        "${position}ª posição."
            }
            result = generateMessages(
                result,
                listOf(
                    MessageEngine.InboxSourceEvent(
                        sourceKey = "season-completed:${state.competitionId.value}:" +
                            "${state.seasonYear}:${userClubId.value}",
                        sourceKind = MessageSourceKind.MATCH,
                        epochDay = context.date.epochDay,
                        clubId = userClubId,
                        competitionId = state.competitionId,
                        clubName = clubName(result, context, userClubId),
                        competitionName = definition.name,
                        sourceDetail = detail,
                        position = if (position >= 1) position else null,
                        priority = MessagePriority.HIGH,
                    ),
                ),
            )
        }
        return synchronize(result, context)
    }

    private fun recordManagerSeason(
        career: CareerState,
        context: ManagementContext,
        state: CompetitionSeasonState,
        standings: List<ClubId>,
        champion: ClubId?,
        playoffWinner: ClubId?,
        isPrimaryLeague: Boolean,
    ): CareerState {
        var result = career
        val history = result.management.managerHistory ?: return result
        val firstMatchEpoch = state.matches.minOfOrNull { it.date.epochDay }
            ?: context.date.epochDay
        val lastMatchEpoch = state.matches.maxOfOrNull { it.date.epochDay }
            ?: context.date.epochDay
        val tenure = history.tenures.lastOrNull { candidate ->
            candidate.clubId in state.clubIds &&
                candidate.startedEpochDay <= lastMatchEpoch &&
                (candidate.endedEpochDay == null ||
                    candidate.endedEpochDay >= firstMatchEpoch)
        } ?: return result
        val clubId = tenure.clubId
        val definition = CompetitionDefinitions.byId(state.competitionId)

        if (champion == clubId && tenure.isOngoing) {
            val award = ManagerAward(
                key = "award:${state.competitionId.value}:${state.seasonYear}:${clubId.value}",
                seasonYear = state.seasonYear,
                title = "Campeão da ${definition?.name ?: "competição"} ${state.seasonYear}",
                epochDay = context.date.epochDay,
                clubId = clubId,
            )
            val recorded = ManagerCareerEngine.recordAward(
                result.management.managerHistory ?: return result, award,
            )
            result = result.copy(
                management = result.management.copy(managerHistory = recorded.history),
            )
        }
        if (!isPrimaryLeague) return result

        val tenureEnd = tenure.endedEpochDay ?: Long.MAX_VALUE
        var matches = 0
        var wins = 0
        var draws = 0
        var losses = 0
        var goalsFor = 0
        var goalsAgainst = 0
        for (match in state.matches) {
            val outcome = match.outcome ?: continue
            if (match.homeClubId != clubId && match.awayClubId != clubId) continue
            if (match.date.epochDay < tenure.startedEpochDay ||
                match.date.epochDay > tenureEnd
            ) {
                continue
            }
            val isHome = match.homeClubId == clubId
            val gf = if (isHome) outcome.homeGoals else outcome.awayGoals
            val ga = if (isHome) outcome.awayGoals else outcome.homeGoals
            matches++
            goalsFor += gf
            goalsAgainst += ga
            when {
                gf > ga -> wins++
                gf == ga -> draws++
                else -> losses++
            }
        }
        val position = standings.indexOf(clubId) + 1
        val board = result.management.boards[clubId]
        val expected = board?.objectives
            ?.firstOrNull { it.kind == BoardObjectiveKind.LEAGUE_POSITION }
            ?.targetValue?.toInt()
        val record = ManagerSeasonRecord(
            key = "manager-season:${clubId.value}:${state.competitionId.value}:" +
                "${state.seasonYear}",
            seasonYear = state.seasonYear,
            clubId = clubId,
            clubName = clubName(result, context, clubId),
            competitionId = state.competitionId,
            competitionName = definition?.name ?: "",
            finalPosition = if (position >= 1) position else null,
            clubCount = standings.size.takeIf { it >= 2 },
            champion = champion == clubId,
            playoffWinner = playoffWinner == clubId,
            promoted = isPromoted(state, standings, playoffWinner, clubId),
            relegated = isRelegated(state, standings, clubId),
            matches = matches,
            wins = wins,
            draws = draws,
            losses = losses,
            goalsFor = goalsFor,
            goalsAgainst = goalsAgainst,
        )
        val recorded = ManagerCareerEngine.recordSeason(
            result.management.managerHistory ?: return result,
            ManagerCareerEngine.ManagerSeasonOutcome(
                record = record,
                expectedPosition = expected,
                clubReputation = reputationOf(result, context, clubId),
                // Partidas já entraram uma a uma via recordMatch; o
                // resumo não soma de novo no agregado.
                countStatsInTotals = false,
            ),
        )
        result = result.copy(
            management = result.management.copy(managerHistory = recorded.history),
        )
        return result
    }

    private fun isPromoted(
        state: CompetitionSeasonState,
        standings: List<ClubId>,
        playoffWinner: ClubId?,
        clubId: ClubId,
    ): Boolean {
        val definition = CompetitionDefinitions.byId(state.competitionId)
            ?: return false
        if (definition.directPromotionSlots == 0 &&
            definition.playoffPromotionSlots == 0
        ) {
            return false
        }
        return clubId in standings.take(definition.directPromotionSlots) ||
            (definition.playoffPromotionSlots > 0 && playoffWinner == clubId)
    }

    private fun isRelegated(
        state: CompetitionSeasonState,
        standings: List<ClubId>,
        clubId: ClubId,
    ): Boolean {
        val definition = CompetitionDefinitions.byId(state.competitionId)
            ?: return false
        if (definition.relegationSlots == 0) return false
        return clubId in standings.takeLast(definition.relegationSlots)
    }

    private fun updateDynamicReputation(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        state: CompetitionSeasonState,
        standings: List<ClubId>,
        champion: ClubId?,
        playoffWinner: ClubId?,
    ): CareerState {
        val key = "mgmt:dynamic-reputation:${clubId.value}:" +
            "${state.competitionId.value}:${state.seasonYear}"
        if (key in career.management.processedEffectKeys) return career
        val position = standings.indexOf(clubId) + 1
        if (position < 1) return career
        val board = career.management.boards[clubId]
        val expected = board?.objectives
            ?.firstOrNull { it.kind == BoardObjectiveKind.LEAGUE_POSITION }
            ?.targetValue?.toInt() ?: position
        var delta = ((expected - position) / 3).coerceIn(-3, 3)
        if (champion == clubId) delta += 2
        if (isPromoted(state, standings, playoffWinner, clubId)) delta += 2
        if (isRelegated(state, standings, clubId)) delta -= 2
        var result = career
        if (delta != 0) {
            val current = reputationOf(result, context, clubId)
            result = result.copy(
                management = result.management.copy(
                    dynamicReputation = result.management.dynamicReputation +
                        (clubId to (current + delta).coerceIn(1, 100)),
                ),
            )
        }
        return addProcessedKeys(result, listOf(key))
    }

    // ---------------------------------------------------------- rollovers

    /**
     * Rollover de 1º de julho: contratos de staff vencidos saem (com
     * mensagem para o clube do usuário) e as diretorias de Europa/MLS
     * abrem a nova temporada com objetivos novos, preservando confiança,
     * paciência, histórico e entrevista já respondida. O Brasil abre a
     * temporada dele em janeiro.
     */
    fun annualRollover(
        career: CareerState,
        context: ManagementContext,
        newSeasonYear: Int,
    ): CareerState {
        var result = ensureInitialized(career, context)
        val expiry = StaffEngine.expireContracts(
            result.management.staff, newSeasonYear, context.date.epochDay,
        )
        if (expiry.events.isNotEmpty()) {
            result = result.copy(
                management = result.management.copy(staff = expiry.state),
            )
            val userClubId = result.management.managerMarket?.userClubId
            val events = expiry.events
                .filter { it.clubId == userClubId }
                .map { event ->
                    MessageEngine.InboxSourceEvent(
                        sourceKey = "staff-expired:${event.staffId}:${event.expiredInSeasonYear}",
                        sourceKind = MessageSourceKind.BOARD,
                        epochDay = context.date.epochDay,
                        clubId = event.clubId,
                        clubName = clubName(result, context, event.clubId),
                        sourceDetail = "Contrato de ${event.name} (${event.role}) " +
                            "encerrou sem renovação.",
                        priority = MessagePriority.HIGH,
                    )
                }
            result = generateMessages(result, events)
        }
        val market = result.management.managerMarket
        if (market != null) {
            for (club in market.clubs) {
                val primary = primaryLeagueOf(result, context, club.clubId)
                if (primary == CompetitionDefinitions.BRASILEIRAO.id) continue
                val board = result.management.boards[club.clubId] ?: continue
                if (board.seasonYear >= newSeasonYear) continue
                result = startSeasonBoard(result, context, club.clubId, newSeasonYear)
            }
        }
        return synchronize(result, context)
    }

    /** 1º de janeiro: diretorias brasileiras abrem a temporada do ano. */
    fun startBrazilianSeason(
        career: CareerState,
        context: ManagementContext,
        seasonYear: Int,
    ): CareerState {
        var result = ensureInitialized(career, context)
        val market = result.management.managerMarket ?: return synchronize(result, context)
        for (club in market.clubs) {
            val primary = primaryLeagueOf(result, context, club.clubId)
            if (primary != CompetitionDefinitions.BRASILEIRAO.id) continue
            val board = result.management.boards[club.clubId] ?: continue
            if (board.seasonYear >= seasonYear) continue
            result = startSeasonBoard(result, context, club.clubId, seasonYear)
        }
        return synchronize(result, context)
    }

    private fun startSeasonBoard(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        seasonYear: Int,
    ): CareerState {
        val old = career.management.boards[clubId]
        val created = createBoardFor(career, context, clubId, seasonYear)
        val board = if (old == null) {
            created
        } else {
            created.copy(
                confidence = old.confidence,
                patience = old.patience,
                ambition = old.ambition,
                fanSupport = old.fanSupport,
                confidenceHistory = old.confidenceHistory,
                interview = if (old.interview.status == BoardInterviewStatus.PENDING) {
                    old.interview.copy(
                        stateCompetitionId = created.interview.stateCompetitionId,
                    )
                } else {
                    old.interview
                },
                pressure = if (old.confidence >= 40) {
                    BoardPressureState()
                } else {
                    BoardPressureState(
                        level = BoardPressureLevel.WARNING,
                        sinceEpochDay = context.date.epochDay,
                        reason = "Nova temporada com confiança baixa herdada.",
                    )
                },
                processedEvaluationKeys = old.processedEvaluationKeys,
            )
        }
        return career.copy(
            management = career.management.copy(
                boards = career.management.boards + (clubId to board),
            ),
        )
    }

    fun processPromotionRelegation(
        career: CareerState,
        context: ManagementContext,
        seasonYear: Int,
        promoted: List<ClubId>,
        relegated: List<ClubId>,
    ): CareerState {
        var result = ensureInitialized(career, context)
        for (clubId in promoted) {
            result = adjustDynamicReputationOnce(
                result, context, clubId, 3, "mgmt:movement:$seasonYear:${clubId.value}",
            )
        }
        for (clubId in relegated) {
            result = adjustDynamicReputationOnce(
                result, context, clubId, -3, "mgmt:movement:$seasonYear:${clubId.value}",
            )
        }
        val userClubId = result.management.managerMarket?.userClubId
        if (userClubId != null && (userClubId in promoted || userClubId in relegated)) {
            val detail = if (userClubId in promoted) {
                "Acesso confirmado para a próxima temporada."
            } else {
                "Rebaixamento confirmado para a próxima temporada."
            }
            result = generateMessages(
                result,
                listOf(
                    MessageEngine.InboxSourceEvent(
                        sourceKey = "movement:$seasonYear:${userClubId.value}",
                        sourceKind = MessageSourceKind.MATCH,
                        epochDay = context.date.epochDay,
                        clubId = userClubId,
                        clubName = clubName(result, context, userClubId),
                        sourceDetail = detail,
                        priority = MessagePriority.HIGH,
                    ),
                ),
            )
        }
        return synchronize(result, context)
    }

    private fun adjustDynamicReputationOnce(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        delta: Int,
        key: String,
    ): CareerState {
        if (key in career.management.processedEffectKeys) return career
        val current = reputationOf(career, context, clubId)
        val updated = career.copy(
            management = career.management.copy(
                dynamicReputation = career.management.dynamicReputation +
                    (clubId to (current + delta).coerceIn(1, 100)),
            ),
        )
        return addProcessedKeys(updated, listOf(key))
    }

    // ------------------------------------------------------------ comandos

    /** Entrevista com o presidente: mesmo modelo na chegada e na contratação. */
    fun answerInterview(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        answers: Map<String, String>,
    ): ManagementCommandResult {
        var result = ensureInitialized(career, context)
        val board = result.management.boards[clubId]
            ?: return ManagementCommandResult.Failure(
                ManagementError.ClubNotFound(clubId),
            )
        val setup = interviewSetup(result, context, clubId, board)
        return when (
            val outcome = BoardEngine.answerInterview(
                board, setup, answers, context.date.epochDay,
            )
        ) {
            is BoardInterviewResult.Failure ->
                ManagementCommandResult.Failure(ManagementError.Board(outcome.error))
            is BoardInterviewResult.Success -> {
                result = result.copy(
                    management = result.management.copy(
                        boards = result.management.boards + (clubId to outcome.state),
                    ),
                )
                result = applyBoardEffect(
                    result, context, clubId, outcome.summary.totalEffects,
                )
                if (clubId == result.management.managerMarket?.userClubId) {
                    result = generateMessages(
                        result,
                        listOf(
                            MessageEngine.InboxSourceEvent(
                                sourceKey = outcome.summary.totalEffects.ledgerKey +
                                    ":message",
                                sourceKind = MessageSourceKind.BOARD,
                                epochDay = context.date.epochDay,
                                clubId = clubId,
                                clubName = clubName(result, context, clubId),
                                sourceDetail = "Entrevista com o presidente concluída. " +
                                    "Confiança em ${outcome.summary.confidenceAfter}, " +
                                    "paciência em ${outcome.summary.patienceAfter}.",
                                priority = MessagePriority.HIGH,
                            ),
                        ),
                    )
                }
                ManagementCommandResult.Success(
                    synchronize(result, context),
                    detail = "Entrevista concluída no ${clubName(result, context, clubId)}.",
                )
            }
        }
    }

    fun hireStaff(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        candidate: StaffCandidate,
        contractSeasons: Int,
    ): ManagementCommandResult {
        val result = ensureInitialized(career, context)
        if (clubId !in result.clubs) {
            return ManagementCommandResult.Failure(ManagementError.ClubNotFound(clubId))
        }
        val command = HireStaffCommand(
            clubId = clubId,
            candidate = candidate,
            contractSeasons = contractSeasons,
            seasonYear = financeSeasonYear(context.date),
            epochDay = context.date.epochDay,
            budget = staffBudget(result, clubId),
        )
        return applyStaffCommand(
            result, context, clubId,
            StaffEngine.hire(result.management.staff, command),
            "Contratação de comissão técnica",
        )
    }

    fun fireStaff(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        staffId: String,
    ): ManagementCommandResult {
        val result = ensureInitialized(career, context)
        if (clubId !in result.clubs) {
            return ManagementCommandResult.Failure(ManagementError.ClubNotFound(clubId))
        }
        val command = FireStaffCommand(
            clubId = clubId,
            staffId = staffId,
            seasonYear = financeSeasonYear(context.date),
            epochDay = context.date.epochDay,
        )
        return applyStaffCommand(
            result, context, clubId,
            StaffEngine.fire(result.management.staff, command),
            "Demissão de comissão técnica",
        )
    }

    fun renewStaff(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        staffId: String,
        extraSeasons: Int,
        newWeeklyWageEur: Long,
    ): ManagementCommandResult {
        val result = ensureInitialized(career, context)
        if (clubId !in result.clubs) {
            return ManagementCommandResult.Failure(ManagementError.ClubNotFound(clubId))
        }
        val command = RenewStaffCommand(
            clubId = clubId,
            staffId = staffId,
            extraSeasons = extraSeasons,
            newWeeklyWageEur = newWeeklyWageEur,
            seasonYear = financeSeasonYear(context.date),
            epochDay = context.date.epochDay,
            budget = staffBudget(result, clubId),
        )
        return applyStaffCommand(
            result, context, clubId,
            StaffEngine.renew(result.management.staff, command),
            "Renovação de comissão técnica",
        )
    }

    private fun applyStaffCommand(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        outcome: StaffCommandResult,
        detail: String,
    ): ManagementCommandResult = when (outcome) {
        is StaffCommandResult.Failure ->
            ManagementCommandResult.Failure(ManagementError.Staff(outcome.error))
        is StaffCommandResult.Success -> {
            var result = career.copy(
                management = career.management.copy(staff = outcome.state),
            )
            for (effect in outcome.effects) {
                result = postStaffEffect(result, context, effect)
            }
            val member = outcome.member
            if (member != null &&
                clubId == result.management.managerMarket?.userClubId
            ) {
                val sourceKey = outcome.effects.firstOrNull()?.suggestedKey
                    ?: "staff-command:${clubId.value}:${member.id}:" +
                    "${context.date.epochDay}:${result.financeLedger.size}"
                result = generateMessages(
                    result,
                    listOf(
                        MessageEngine.InboxSourceEvent(
                            sourceKey = sourceKey,
                            sourceKind = MessageSourceKind.BOARD,
                            epochDay = context.date.epochDay,
                            clubId = clubId,
                            clubName = clubName(result, context, clubId),
                            sourceDetail = "$detail: ${member.name} (${member.role}), " +
                                "qualidade ${member.quality}, salário semanal " +
                                "${PtBrFormat.eur(member.weeklyWageEur)}.",
                        ),
                    ),
                )
            }
            ManagementCommandResult.Success(
                synchronize(result, context),
                detail = detail,
            )
        }
    }

    /**
     * Decisão da caixa de entrada com consequência nos donos certos.
     * Proposta de emprego é pré-validada: decisão não resolve se o
     * emprego não pode ser aceito/recusado de verdade.
     */
    fun decideInbox(
        career: CareerState,
        context: ManagementContext,
        sourceKey: String,
        optionId: String,
    ): ManagementCommandResult {
        var result = ensureInitialized(career, context)
        val message = result.management.inbox.message(sourceKey)
        val option = message?.decision?.option(optionId)
        if (option != null) {
            for (effect in option.effects) {
                if (effect.kind == MessageEffectKind.ACCEPT_JOB ||
                    effect.kind == MessageEffectKind.DECLINE_JOB
                ) {
                    val offerId = effect.offerId
                    val offer = offerId?.let {
                        result.management.managerMarket?.offer(it)
                    }
                    if (offer == null || !offer.isPending ||
                        context.date.epochDay > offer.expiresEpochDay
                    ) {
                        return ManagementCommandResult.Failure(
                            ManagementError.Invalid(
                                "Proposta de emprego não está mais pendente.",
                            ),
                        )
                    }
                    if (effect.kind == MessageEffectKind.ACCEPT_JOB) {
                        val club = result.management.managerMarket?.club(offer.clubId)
                        if (club == null || !club.isVacant) {
                            return ManagementCommandResult.Failure(
                                ManagementError.Invalid(
                                    "O clube da proposta não está mais vago.",
                                ),
                            )
                        }
                    }
                }
            }
        }
        return when (
            val outcome = MessageEngine.decide(
                result.management.inbox, sourceKey, optionId, context.date.epochDay,
            )
        ) {
            is MessageEngine.DecisionResult.Failure ->
                ManagementCommandResult.Failure(ManagementError.Decision(outcome.error))
            is MessageEngine.DecisionResult.Success -> {
                result = result.copy(
                    management = result.management.copy(inbox = outcome.inbox),
                )
                result = applyMessageEffects(
                    result, context, outcome.effects, sourceKey,
                )
                ManagementCommandResult.Success(
                    synchronize(result, context),
                    detail = "Decisão registrada: ${outcome.message.title}.",
                )
            }
        }
    }

    fun respondJobOffer(
        career: CareerState,
        context: ManagementContext,
        offerId: String,
        accept: Boolean,
    ): ManagementCommandResult {
        val result = ensureInitialized(career, context)
        val updated = respondJobOfferInternal(result, context, offerId, accept)
            ?: return ManagementCommandResult.Failure(
                ManagementError.Invalid("Proposta de emprego inválida ou vencida."),
            )
        return ManagementCommandResult.Success(
            synchronize(updated, context),
            detail = if (accept) "Proposta aceita." else "Proposta recusada.",
        )
    }

    private fun respondJobOfferInternal(
        career: CareerState,
        context: ManagementContext,
        offerId: String,
        accept: Boolean,
    ): CareerState? {
        val market = career.management.managerMarket ?: return null
        val history = career.management.managerHistory ?: return null
        val outcome = ManagerCareerEngine.respondToOffer(
            market = market,
            history = history,
            offerId = offerId,
            accept = accept,
            currentEpochDay = context.date.epochDay,
        )
        val success = when (outcome) {
            is ManagerCareerEngine.OfferResult.Success -> outcome
            is ManagerCareerEngine.OfferResult.Failure -> return null
        }
        var result = career.copy(
            management = career.management.copy(
                managerMarket = success.market,
                managerHistory = success.history,
            ),
        )
        if (accept) {
            val clubId = success.offer.clubId
            val seasonYear = result.management.boards[clubId]?.seasonYear
                ?: seasonYearForClub(result, context, clubId)
            val board = createBoardFor(
                result, context, clubId, seasonYear,
                interviewContext = BoardInterviewContext.HIRING,
            )
            result = result.copy(
                management = result.management.copy(
                    boards = result.management.boards + (clubId to board),
                ),
            )
            result = addProcessedKeys(
                result,
                listOf(
                    boardManagerKey(
                        clubId,
                        success.market.userManagerId,
                        context.date.epochDay,
                    ),
                    "mgmt:manager-change:${clubId.value}:" +
                        "${context.date.epochDay}:${success.market.userManagerId}",
                ),
            )
            result = generateMessages(
                result,
                listOf(
                    MessageEngine.InboxSourceEvent(
                        sourceKey = "job-accepted:${success.offer.id}",
                        sourceKind = MessageSourceKind.EMPLOYMENT,
                        epochDay = context.date.epochDay,
                        clubId = clubId,
                        clubName = success.offer.clubName,
                        sourceDetail = "Você assumiu o ${success.offer.clubName}. " +
                            "Objetivo apresentado: ${success.offer.objectiveSummary} " +
                            "A entrevista com o presidente está pendente.",
                        priority = MessagePriority.URGENT,
                    ),
                ),
            )
        }
        return synchronize(result, context)
    }

    fun resignUser(
        career: CareerState,
        context: ManagementContext,
    ): ManagementCommandResult {
        var result = ensureInitialized(career, context)
        val market = result.management.managerMarket
            ?: return ManagementCommandResult.Failure(
                ManagementError.Invalid("Gestão não inicializada."),
            )
        val history = result.management.managerHistory
            ?: return ManagementCommandResult.Failure(
                ManagementError.Invalid("Gestão não inicializada."),
            )
        val clubId = market.userClubId
            ?: return ManagementCommandResult.Failure(
                ManagementError.Invalid("Você já está sem clube."),
            )
        val left = ManagerCareerEngine.resignUser(
            market, history, context.date.epochDay,
        )
        if (!left.applied) {
            return ManagementCommandResult.Failure(
                ManagementError.Invalid("Você já está sem clube."),
            )
        }
        result = result.copy(
            management = result.management.copy(
                managerMarket = left.market,
                managerHistory = left.history,
            ),
        )
        result = addProcessedKeys(
            result,
            listOf(
                "mgmt:manager-change:${clubId.value}:" +
                    "${context.date.epochDay}:vacant",
            ),
        )
        result = generateMessages(
            result,
            listOf(
                MessageEngine.InboxSourceEvent(
                    sourceKey = "manager-resigned:${clubId.value}:${context.date.epochDay}",
                    sourceKind = MessageSourceKind.EMPLOYMENT,
                    epochDay = context.date.epochDay,
                    clubId = clubId,
                    clubName = clubName(result, context, clubId),
                    sourceDetail = "Você pediu demissão do " +
                        "${clubName(result, context, clubId)}. A carreira continua.",
                    priority = MessagePriority.HIGH,
                ),
            ),
        )
        return ManagementCommandResult.Success(
            synchronize(result, context),
            detail = "Pedido de demissão registrado.",
        )
    }

    fun markMessageRead(
        career: CareerState,
        sourceKey: String,
    ): CareerState = career.copy(
        management = career.management.copy(
            inbox = MessageEngine.markRead(career.management.inbox, sourceKey),
        ),
    )

    fun markAllMessagesRead(career: CareerState): CareerState = career.copy(
        management = career.management.copy(
            inbox = MessageEngine.markAllRead(career.management.inbox),
        ),
    )

    // ------------------------------------------------- efeitos de mensagem

    private fun applyMessageEffects(
        career: CareerState,
        context: ManagementContext,
        effects: List<MessageEffect>,
        sourceKey: String,
    ): CareerState {
        val effectKey = "mgmt:message-effect:$sourceKey"
        if (effectKey in career.management.processedEffectKeys) return career
        var result = addProcessedKeys(career, listOf(effectKey))
        val loanListDecision = sourceKey.startsWith("promise-debt:") &&
            effects.any {
                it.kind == MessageEffectKind.PLAYER_MORALE && it.delta <= -8
            }
        for (effect in effects) {
            result = when (effect.kind) {
                MessageEffectKind.PLAYER_MORALE -> {
                    val playerId = effect.playerId
                    val player = playerId?.let { result.players[it] }
                    if (playerId == null || player == null) {
                        result
                    } else {
                        result.copy(
                            players = result.players + (playerId to player.copy(
                                morale = (player.morale + effect.delta)
                                    .coerceIn(0, 100),
                            )),
                        )
                    }
                }
                MessageEffectKind.CLUB_MORALE -> {
                    val clubId = effect.clubId
                    val club = clubId?.let { result.clubs[it] }
                    if (clubId == null || club == null) {
                        result
                    } else {
                        result.copy(
                            clubs = result.clubs + (clubId to club.copy(
                                morale = (club.morale + effect.delta)
                                    .coerceIn(0, 100),
                            )),
                        )
                    }
                }
                MessageEffectKind.BOARD_CONFIDENCE -> {
                    val clubId = effect.clubId
                    val board = clubId?.let { result.management.boards[it] }
                    if (clubId == null || board == null) {
                        result
                    } else {
                        val updated = BoardEngine.applyConfidenceDelta(
                            state = board,
                            delta = effect.delta,
                            epochDay = context.date.epochDay,
                            sourceKey = "$sourceKey:board-confidence:${clubId.value}",
                            description = "Decisão registrada na caixa de entrada " +
                                "moveu a confiança da diretoria em ${effect.delta}.",
                        )
                        result.copy(
                            management = result.management.copy(
                                boards = result.management.boards +
                                    (clubId to updated),
                            ),
                        )
                    }
                }
                MessageEffectKind.PROMISE_MINUTES -> {
                    val playerId = effect.playerId
                    val player = playerId?.let { result.players[it] }
                    val minutes = effect.minutesPerMatch
                    if (playerId == null || player == null || minutes == null) {
                        result
                    } else {
                        result.copy(
                            players = result.players + (playerId to player.copy(
                                promisedMinutesPerMatch =
                                    if (minutes > 0) minutes else null,
                                promiseDebtMinutes = 0,
                                loanListed = player.loanListed || loanListDecision,
                            )),
                        )
                    }
                }
                MessageEffectKind.ACCEPT_JOB -> {
                    val offerId = effect.offerId
                    if (offerId == null) {
                        result
                    } else {
                        respondJobOfferInternal(result, context, offerId, true)
                            ?: result
                    }
                }
                MessageEffectKind.DECLINE_JOB -> {
                    val offerId = effect.offerId
                    if (offerId == null) {
                        result
                    } else {
                        respondJobOfferInternal(result, context, offerId, false)
                            ?: result
                    }
                }
            }
        }
        return synchronize(result, context)
    }

    private fun jobOfferEvent(
        career: CareerState,
        context: ManagementContext,
        offer: JobOffer,
    ): MessageEngine.InboxSourceEvent = MessageEngine.InboxSourceEvent(
        sourceKey = offer.sourceKey,
        sourceKind = MessageSourceKind.EMPLOYMENT,
        epochDay = offer.offeredEpochDay,
        clubId = offer.clubId,
        clubName = offer.clubName,
        sourceDetail = "Proposta do ${offer.clubName}: salário semanal " +
            "${PtBrFormat.eur(offer.weeklySalaryEur)}, contrato de " +
            "${PtBrFormat.plural(offer.contractYears, "temporada", "temporadas")}. Objetivo: ${offer.objectiveSummary}",
        amountEur = offer.weeklySalaryEur,
        priority = MessagePriority.URGENT,
        expiresEpochDay = offer.expiresEpochDay,
        decision = MessageDecision(
            kind = MessageDecisionKind.JOB_OFFER,
            expiresEpochDay = offer.expiresEpochDay,
            options = listOf(
                MessageDecisionOption(
                    id = "accept",
                    label = "Aceitar a proposta do ${offer.clubName}",
                    effects = listOf(
                        MessageEffect(
                            kind = MessageEffectKind.ACCEPT_JOB,
                            clubId = offer.clubId,
                            offerId = offer.id,
                        ),
                    ),
                ),
                MessageDecisionOption(
                    id = "decline",
                    label = "Recusar a proposta",
                    effects = listOf(
                        MessageEffect(
                            kind = MessageEffectKind.DECLINE_JOB,
                            clubId = offer.clubId,
                            offerId = offer.id,
                        ),
                    ),
                ),
            ),
            ignoredEffects = listOf(
                MessageEffect(
                    kind = MessageEffectKind.DECLINE_JOB,
                    clubId = offer.clubId,
                    offerId = offer.id,
                ),
            ),
        ),
    )

    // ------------------------------------------------------- objetivos

    private fun createBoardFor(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        seasonYear: Int,
        interviewContext: BoardInterviewContext = BoardInterviewContext.INITIAL,
    ): BoardState {
        val board = BoardEngine.createBoard(
            boardObjectiveContext(career, context, clubId, seasonYear),
            interviewContext = interviewContext,
        )
        return board.copy(
            lastEvaluationEpochDay = context.date.epochDay,
            lastFinancialHealth = career.clubs[clubId]?.let {
                FinanceEngine.healthFor(career, clubId)
            },
        )
    }

    private fun boardObjectiveContext(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        seasonYear: Int,
    ): BoardObjectiveContext {
        val primaryId = primaryLeagueOf(career, context, clubId)
            ?: CompetitionId(0L)
        val definition = CompetitionDefinitions.byId(primaryId)
        val members = leagueMembersOf(context, primaryId)
            .ifEmpty { context.competitions[primaryId]?.clubIds.orEmpty() }
            .ifEmpty { career.clubs.keys.sortedBy { it.value } }
        val peerStrengths = members
            .filter { it != clubId }
            .map { clubStrength(career, context, it) }
        val leagueDeadline = competitionDeadline(
            context, primaryId, seasonYear,
            fallback = when (primaryId) {
                CompetitionDefinitions.BRASILEIRAO.id -> GameDate(seasonYear, 12, 31)
                else -> GameDate(seasonYear, 5, 31)
            },
        )
        val playoffFormat = definition?.playoffFormat
        val playoffDeadline = if (playoffFormat == null) {
            null
        } else {
            val state = context.competitions[primaryId]
            val playoffMax = state?.playoffMatches
                ?.maxOfOrNull { it.date.epochDay }
            if (state != null && state.seasonYear == seasonYear &&
                playoffMax != null
            ) {
                maxOf(playoffMax, context.date.epochDay + 7L)
            } else {
                leagueDeadline + if (primaryId == CompetitionDefinitions.MLS.id) {
                    45L
                } else {
                    30L
                }
            }
        }
        val estadualId = estadualOf(context, clubId)
        val stateContext = estadualId?.let { stateId ->
            val participants = context.estadualMemberships[stateId]
                .orEmpty()
                .ifEmpty { context.competitions[stateId]?.clubIds.orEmpty() }
            BoardStateChampionshipContext(
                competitionId = stateId,
                participantCount = maxOf(2, participants.size),
                ownStrength = clubStrength(career, context, clubId),
                peerStrengths = participants
                    .filter { it != clubId }
                    .map { clubStrength(career, context, it) },
                deadlineEpochDay = competitionDeadline(
                    context, stateId, seasonYear,
                    fallback = GameDate(seasonYear, 4, 30),
                ),
            )
        }
        val club = career.clubs[clubId]
        val development = career.development.clubs[clubId]
        val youthSize = career.development.academy.youth.values.count {
            it.academyClubId == clubId && it.status != YouthStatus.RELEASED
        }
        val familiarity = club?.let {
            it.presetFamiliarity[it.tacticalPresetId]
        } ?: career.players.values
            .filter { it.clubId == clubId }
            .map { it.tacticalFamiliarity }
            .takeIf { it.isNotEmpty() }
            ?.average()?.roundToInt()
            ?: 50
        return BoardObjectiveContext(
            clubId = clubId,
            seasonYear = seasonYear,
            createdEpochDay = context.date.epochDay,
            leagueCompetitionId = primaryId,
            leagueSize = maxOf(2, members.size),
            ownStrength = clubStrength(career, context, clubId),
            peerStrengths = peerStrengths,
            reputation = reputationOf(career, context, clubId),
            leagueDeadlineEpochDay = leagueDeadline,
            hasPlayoffs = playoffFormat != null,
            playoffPlaces = playoffFormat?.playoffSpots ?: 0,
            playoffDeadlineEpochDay = playoffDeadline,
            stateChampionship = stateContext,
            weeklyRevenueEur = weeklyRevenueEur(career, context, clubId),
            currentCashEur = club?.balanceEur ?: 0L,
            wageBillWeeklyEur = FinanceEngine.wageBillWeeklyEur(career, clubId) +
                weeklyStaffCostEur(career, clubId),
            academyLevel = development?.academyLevel ?: 3,
            youthSquadSize = youthSize,
            presetFamiliarity = familiarity.coerceIn(0, 100),
            youthMinutesBaseline = youthMinutesBaseline(
                career, context, clubId, primaryId, members.size,
            ),
        )
    }


    /**
     * Linha de base de minutos de jovens (≤21): alocação esperada dos
     * minutos da temporada por overall, com teto por jogador — a mesma
     * conta da réplica de calibração dos objetivos da diretoria.
     */
    private fun youthMinutesBaseline(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        primaryId: CompetitionId,
        leagueSize: Int,
    ): Int {
        val squad = career.players.values.filter { it.clubId == clubId }
        if (squad.isEmpty()) return 0
        val games = when (primaryId) {
            CompetitionDefinitions.MLS.id -> 34
            CompetitionDefinitions.BRASILEIRAO.id -> 2 * (leagueSize - 1) + 5
            else -> 2 * (leagueSize - 1)
        }.coerceAtLeast(1)
        val cap = games * 90.0 * 0.92
        val weights = squad.map { exp((it.currentOverall - 75) / 3.5) }
        val alloc = DoubleArray(squad.size)
        val active = squad.indices.toMutableSet()
        var remaining = games * 11.0 * 90.0
        while (active.isNotEmpty() && remaining > 1.0) {
            val weightSum = active.sumOf { weights[it] }
            val capped = active.filter {
                alloc[it] + remaining * weights[it] / weightSum >= cap
            }
            if (capped.isEmpty()) {
                for (i in active) alloc[i] += remaining * weights[i] / weightSum
                break
            }
            for (i in capped) {
                remaining -= cap - alloc[i]
                alloc[i] = cap
                active.remove(i)
            }
        }
        return squad.indices.sumOf { i ->
            val player = squad[i]
            val age = context.playerAges[player.playerId]
                ?: context.playerBases[player.playerId]?.age
                ?: career.generatedPlayers[player.playerId]?.age
                ?: 27
            if (age <= 21) alloc[i] else 0.0
        }.roundToInt()
    }

    private fun competitionDeadline(
        context: ManagementContext,
        competitionId: CompetitionId,
        seasonYear: Int,
        fallback: GameDate,
    ): Long {
        val state = context.competitions[competitionId]
        val maxMatch = state?.matches?.maxOfOrNull { it.date.epochDay }
        val deadline = if (state != null && state.seasonYear == seasonYear &&
            maxMatch != null
        ) {
            maxMatch
        } else {
            fallback.epochDay
        }
        return maxOf(deadline, context.date.epochDay + 7L)
    }

    private fun weeklyRevenueEur(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
    ): Long {
        val finance = career.clubs[clubId]?.finance
        val fromSponsor = (finance?.sponsorWeeklyIncomeEur ?: 0L) * 5L / 2L
        val fromOperating = (finance?.operatingCostWeeklyEur ?: 0L) * 10L / 3L
        val fallback = reputationOf(career, context, clubId).toLong() * 1_500L
        return maxOf(fromSponsor, fromOperating, fallback)
    }

    /** Valores correntes que não dependem de tabela final. */
    private fun nonCompetitionObjectiveValues(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        board: BoardState,
    ): Map<String, Long> {
        val values = mutableMapOf<String, Long>()
        for (objective in board.objectives) {
            if (objective.status != BoardObjectiveStatus.IN_PROGRESS) continue
            val value = when (objective.metric) {
                BoardObjectiveMetric.CASH_BALANCE_EUR ->
                    career.clubs[clubId]?.balanceEur
                BoardObjectiveMetric.WAGE_TO_REVENUE_PERMILLE -> {
                    val revenue = weeklyRevenueEur(career, context, clubId)
                    if (revenue <= 0L) {
                        null
                    } else {
                        (FinanceEngine.wageBillWeeklyEur(career, clubId) +
                            weeklyStaffCostEur(career, clubId)) * 1000L / revenue
                    }
                }
                BoardObjectiveMetric.FINANCIAL_HEALTH_LEVEL ->
                    career.clubs[clubId]?.let {
                        (4 - FinanceEngine.healthFor(career, clubId).ordinal).toLong()
                    }
                BoardObjectiveMetric.YOUTH_MINUTES ->
                    youthMinutes(career, context, clubId).toLong()
                BoardObjectiveMetric.YOUTH_PROMOTIONS ->
                    youthPromotions(career, context, clubId, board.seasonYear).toLong()
                BoardObjectiveMetric.PRESET_FAMILIARITY -> {
                    val club = career.clubs[clubId]
                    (club?.presetFamiliarity?.get(club.tacticalPresetId)
                        ?: career.players.values
                            .filter { it.clubId == clubId }
                            .map { it.tacticalFamiliarity }
                            .takeIf { it.isNotEmpty() }
                            ?.average()?.roundToInt()
                        ?: 50).toLong()
                }
                BoardObjectiveMetric.LEAGUE_POSITION,
                BoardObjectiveMetric.STATE_POSITION,
                BoardObjectiveMetric.PLAYOFF_STAGE,
                BoardObjectiveMetric.PRESET_USAGE_PERCENT,
                -> null
            }
            if (value != null) values[objective.id] = value
        }
        return values
    }

    private fun objectiveValuesForCompletion(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        board: BoardState,
        completedState: CompetitionSeasonState,
        completedStandings: List<ClubId>,
        champion: ClubId?,
        playoffWinner: ClubId?,
    ): Map<String, Long> {
        val values = nonCompetitionObjectiveValues(
            career, context, clubId, board,
        ).toMutableMap()
        for (objective in board.objectives) {
            if (objective.status != BoardObjectiveStatus.IN_PROGRESS) continue
            val competitionId = objective.competitionId ?: continue
            val state = if (competitionId == completedState.competitionId) {
                completedState
            } else {
                context.competitions[competitionId]
                    ?.takeIf { it.isCompleted }
            } ?: continue
            val standings = if (competitionId == completedState.competitionId) {
                completedStandings
            } else {
                simpleStandings(state)
            }
            val stateChampion = if (competitionId == completedState.competitionId) {
                champion
            } else {
                state.championClubId
            }
            val statePlayoffWinner =
                if (competitionId == completedState.competitionId) {
                    playoffWinner
                } else {
                    state.playoffWinnerClubId
                }
            val value = competitionObjectiveValue(
                objective, clubId, state, standings, stateChampion, statePlayoffWinner,
            )
            if (value != null) values[objective.id] = value
        }
        return values
    }

    private fun competitionObjectiveValue(
        objective: BoardObjective,
        clubId: ClubId,
        state: CompetitionSeasonState,
        standings: List<ClubId>,
        champion: ClubId?,
        playoffWinner: ClubId?,
    ): Long? {
        val position = standings.indexOf(clubId) + 1
        return when (objective.metric) {
            BoardObjectiveMetric.LEAGUE_POSITION ->
                if (position >= 1) position.toLong() else null
            BoardObjectiveMetric.STATE_POSITION -> {
                if (position < 1) {
                    null
                } else {
                    statePosition(clubId, state, standings, champion).toLong()
                }
            }
            BoardObjectiveMetric.PLAYOFF_STAGE ->
                playoffStage(clubId, state, standings, champion, playoffWinner).toLong()
            else -> null
        }
    }

    private fun playoffStage(
        clubId: ClubId,
        state: CompetitionSeasonState,
        standings: List<ClubId>,
        champion: ClubId?,
        playoffWinner: ClubId?,
    ): Int {
        // Estágio na escala do formato (réplica em
        // tools/replica_diretoria.py): 1 = classificou, cada rodada
        // vencida sobe um degrau, topo = rodadas + 1 (teto 4). Antes o
        // mapeamento era fixo em semifinal=2/final=3/campeão=4: na
        // Championship o entrante já é semifinalista (nascia "superado")
        // e o 2º colocado, promovido direto sem entrar no playoff,
        // valia 0 e falhava o objetivo. Acesso direto vale o topo.
        val definition = CompetitionDefinitions.byId(state.competitionId)
        val rounds = state.playoffMatches.map { it.round }.distinct().sorted()
        val topStage = minOf(4, rounds.size + 1).coerceAtLeast(1)
        val position = standings.indexOf(clubId) + 1
        val directSlots = definition?.directPromotionSlots ?: 0
        if (position in 1..directSlots) return topStage
        if (clubId !in state.playoffEntrants) return 0
        if (champion == clubId || playoffWinner == clubId) return topStage
        if (rounds.isEmpty()) return 1
        val finalRound = rounds.max()
        val finalists = state.playoffMatches
            .filter { it.round == finalRound }
            .flatMap { listOf(it.homeClubId, it.awayClubId) }
            .toSet()
        if (clubId in finalists) return maxOf(1, topStage - 1)
        if (rounds.size >= 2) {
            val semifinalRound = rounds[rounds.size - 2]
            val semifinalists = state.playoffMatches
                .filter { it.round == semifinalRound }
                .flatMap { listOf(it.homeClubId, it.awayClubId) }
                .toSet()
            if (clubId in semifinalists) return maxOf(1, topStage - 2)
        }
        return 1
    }

    private fun statePosition(
        clubId: ClubId,
        state: CompetitionSeasonState,
        standings: List<ClubId>,
        champion: ClubId?,
    ): Int {
        if (champion == clubId) return 1
        val rounds = state.playoffMatches.map { it.round }.distinct().sorted()
        if (rounds.isEmpty()) return standings.indexOf(clubId) + 1
        val finalists = state.playoffMatches
            .filter { it.round == rounds.max() }
            .flatMap { listOf(it.homeClubId, it.awayClubId) }
            .toSet()
        if (clubId in finalists) return 2
        if (rounds.size >= 2) {
            val semifinalists = state.playoffMatches
                .filter { it.round == rounds[rounds.size - 2] }
                .flatMap { listOf(it.homeClubId, it.awayClubId) }
                .toSet()
            if (clubId in semifinalists) {
                val losers = semifinalists
                    .filter { it !in finalists }
                    .sortedBy { standings.indexOf(it) }
                return 3 + losers.indexOf(clubId).coerceAtLeast(0)
            }
        }
        return standings.indexOf(clubId) + 1
    }

    private fun simpleStandings(state: CompetitionSeasonState): List<ClubId> {
        data class Row(
            val clubId: ClubId,
            var points: Int = 0,
            var wins: Int = 0,
            var goalsFor: Int = 0,
            var goalsAgainst: Int = 0,
        )
        val rows = state.clubIds.associateWith { Row(it) }
        for (match in state.leagueMatches) {
            val outcome = match.outcome ?: continue
            val home = rows[match.homeClubId] ?: continue
            val away = rows[match.awayClubId] ?: continue
            home.goalsFor += outcome.homeGoals
            home.goalsAgainst += outcome.awayGoals
            away.goalsFor += outcome.awayGoals
            away.goalsAgainst += outcome.homeGoals
            when {
                outcome.homeGoals > outcome.awayGoals -> {
                    home.points += 3
                    home.wins++
                }
                outcome.homeGoals == outcome.awayGoals -> {
                    home.points++
                    away.points++
                }
                else -> {
                    away.points += 3
                    away.wins++
                }
            }
        }
        return rows.values.sortedWith(
            compareByDescending<Row> { it.points }
                .thenByDescending { it.wins }
                .thenByDescending { it.goalsFor - it.goalsAgainst }
                .thenByDescending { it.goalsFor }
                .thenBy { it.clubId.value },
        ).map { it.clubId }
    }

    private fun youthMinutes(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
    ): Int {
        val youthIds = career.development.academy.youth.values
            .filter { it.academyClubId == clubId }
            .map { it.playerId }
            .toSet()
        return career.players.values.sumOf { player ->
            val age = context.playerAges[player.playerId]
                ?: context.playerBases[player.playerId]?.age
                ?: career.generatedPlayers[player.playerId]?.age
                ?: 27
            if (player.playerId in youthIds ||
                (player.clubId == clubId && age <= 21)
            ) {
                player.stats.minutesPlayed
            } else {
                0
            }
        }
    }

    private fun youthPromotions(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        seasonYear: Int,
    ): Int {
        val primary = primaryLeagueOf(career, context, clubId)
        val seasonStart = if (primary == CompetitionDefinitions.BRASILEIRAO.id) {
            GameDate(seasonYear, 1, 1).epochDay
        } else {
            GameDate(seasonYear - 1, 7, 1).epochDay
        }
        return career.development.academy.youth.values.count { youth ->
            youth.academyClubId == clubId &&
                youth.promotedEpochDay >= seasonStart &&
                (youth.status == YouthStatus.PROMOTED ||
                    youth.status == YouthStatus.LOANED)
        }
    }

    private fun resultsSnapshot(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        board: BoardState,
    ): BoardResultsSnapshot? {
        val since = if (board.lastEvaluationEpochDay >= 0L) {
            board.lastEvaluationEpochDay
        } else {
            context.date.epochDay - BOARD_EVALUATION_INTERVAL_DAYS
        }
        var matches = 0
        var points = 0
        var expectedMilli = 0
        val ownStrength = clubStrength(career, context, clubId)
        for (state in context.competitions.values) {
            for (match in state.matches) {
                val outcome = match.outcome ?: continue
                if (match.homeClubId != clubId && match.awayClubId != clubId) {
                    continue
                }
                if (match.date.epochDay <= since ||
                    match.date.epochDay > context.date.epochDay
                ) {
                    continue
                }
                val isHome = match.homeClubId == clubId
                val goalsFor = if (isHome) outcome.homeGoals else outcome.awayGoals
                val goalsAgainst =
                    if (isHome) outcome.awayGoals else outcome.homeGoals
                matches++
                points += when {
                    goalsFor > goalsAgainst -> 3
                    goalsFor == goalsAgainst -> 1
                    else -> 0
                }
                val opponentId = if (isHome) match.awayClubId else match.homeClubId
                val diff = ownStrength - clubStrength(career, context, opponentId)
                expectedMilli += (1350 + diff * 45 + if (isHome) 180 else -80)
                    .coerceIn(250, 2700)
            }
        }
        if (matches == 0) return null
        return BoardResultsSnapshot(
            matchesPlayed = matches,
            points = points,
            expectedPointsMilli = expectedMilli,
        )
    }

    // ---------------------------------------------------------- entrevista

    private fun interviewSetup(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
        board: BoardState,
    ): BoardInterviewSetup {
        val estadualId = board.interview.stateCompetitionId
        val stateInterview = estadualId?.let { stateId ->
            val participants = context.estadualMemberships[stateId]
                .orEmpty()
                .ifEmpty { context.competitions[stateId]?.clubIds.orEmpty() }
            if (participants.size < 2) {
                null
            } else {
                BoardStateChampionshipInterview(
                    competitionId = stateId,
                    competitionName = competitionName(stateId),
                    participantNames = participants.map {
                        clubName(career, context, it)
                    },
                    deadlineEpochDay = competitionDeadline(
                        context, stateId, board.seasonYear,
                        fallback = GameDate(board.seasonYear, 4, 30),
                    ),
                )
            }
        }
        return BoardInterviewSetup(
            context = board.interview.context,
            clubName = clubName(career, context, clubId),
            weeklyRevenueEur = weeklyRevenueEur(career, context, clubId),
            stateChampionship = stateInterview,
        )
    }

    // ------------------------------------------------------------- helpers

    private fun leagueClubIds(
        career: CareerState,
        context: ManagementContext,
    ): List<ClubId> {
        val fromMemberships = context.leagueMemberships.values.flatten()
            .distinct()
            .filter { it in career.clubs }
        if (fromMemberships.isNotEmpty()) return fromMemberships
        val fromCompetitions = context.competitions.values
            .filter {
                CompetitionDefinitions.byId(it.competitionId)?.kind !=
                    CompetitionKind.STATE_CHAMPIONSHIP
            }
            .flatMap { it.clubIds }
            .distinct()
            .filter { it in career.clubs }
        if (fromCompetitions.isNotEmpty()) return fromCompetitions
        return career.clubs.keys.sortedBy { it.value }
    }

    private fun leagueMembersOf(
        context: ManagementContext,
        competitionId: CompetitionId,
    ): List<ClubId> = context.leagueMemberships[competitionId].orEmpty()

    private fun primaryLeagueOf(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
    ): CompetitionId? {
        for ((competitionId, members) in context.leagueMemberships) {
            if (clubId in members) return competitionId
        }
        for (state in context.competitions.values) {
            val definition = CompetitionDefinitions.byId(state.competitionId)
            if (definition != null &&
                definition.kind != CompetitionKind.STATE_CHAMPIONSHIP &&
                clubId in state.clubIds
            ) {
                return state.competitionId
            }
        }
        return career.management.boards[clubId]?.objectives
            ?.firstOrNull { it.kind == BoardObjectiveKind.LEAGUE_POSITION }
            ?.competitionId
    }

    private fun estadualOf(
        context: ManagementContext,
        clubId: ClubId,
    ): CompetitionId? {
        for ((competitionId, members) in context.estadualMemberships) {
            if (clubId in members) return competitionId
        }
        for (state in context.competitions.values) {
            val definition = CompetitionDefinitions.byId(state.competitionId)
            if (definition?.kind == CompetitionKind.STATE_CHAMPIONSHIP &&
                clubId in state.clubIds
            ) {
                return state.competitionId
            }
        }
        return null
    }

    private fun leagueTierOf(context: ManagementContext, clubId: ClubId): Int =
        if (context.leagueMemberships[CompetitionDefinitions.CHAMPIONSHIP.id]
                ?.contains(clubId) == true
        ) {
            2
        } else {
            1
        }

    private fun seasonYearForClub(
        career: CareerState,
        context: ManagementContext,
        clubId: ClubId,
    ): Int {
        val primary = primaryLeagueOf(career, context, clubId)
        val state = primary?.let { context.competitions[it] }
        if (state != null) return state.seasonYear
        return if (primary == CompetitionDefinitions.BRASILEIRAO.id) {
            context.date.year
        } else {
            financeSeasonYear(context.date)
        }
    }

    private fun financeSeasonYear(date: GameDate): Int =
        if (date.month >= 7) date.year + 1 else date.year

    private fun staffBudget(career: CareerState, clubId: ClubId): StaffBudgetInput =
        StaffBudgetInput(
            clubId = clubId,
            availableBudgetEur = FinanceEngine.availableTransferBudgetEur(
                career, clubId,
            ),
            wageMarginWeeklyEur = FinanceEngine.wageMarginWeeklyEur(career, clubId),
        )

    private fun postStaffEffect(
        career: CareerState,
        context: ManagementContext,
        effect: StaffLedgerEffect,
    ): CareerState = FinanceEngine.post(
        career = career,
        key = effect.suggestedKey,
        date = context.date,
        clubId = effect.clubId,
        type = FinanceEntryType.STAFF_WAGES,
        amountEur = effect.amountEur,
        detail = effect.detail,
    )

    private fun generateMessages(
        career: CareerState,
        events: List<MessageEngine.InboxSourceEvent>,
    ): CareerState {
        if (events.isEmpty()) return career
        val generated = MessageEngine.generate(career.management.inbox, events)
        return career.copy(
            management = career.management.copy(inbox = generated.inbox),
        )
    }

    private fun addProcessedKeys(
        career: CareerState,
        keys: List<String>,
    ): CareerState {
        if (keys.isEmpty()) return career
        val merged = (career.management.processedEffectKeys + keys)
            .toList()
            .takeLast(MAX_PROCESSED_EFFECT_KEYS)
            .toSet()
        return career.copy(
            management = career.management.copy(processedEffectKeys = merged),
        )
    }

    private fun boardManagerKey(
        clubId: ClubId,
        managerId: String,
        lastChangeEpochDay: Long?,
    ): String = "mgmt:board-manager:${clubId.value}:$managerId:" +
        "${lastChangeEpochDay ?: -1L}"

    private fun playerName(
        career: CareerState,
        context: ManagementContext,
        playerId: PlayerId,
    ): String = context.playerBases[playerId]?.name
        ?: career.generatedPlayers[playerId]?.name
        ?: "jogador ${playerId.value}"

    private fun competitionName(competitionId: CompetitionId): String =
        CompetitionDefinitions.byId(competitionId)?.name
            ?: "competição ${competitionId.value}"

    private fun generatedName(seed: Long, salt: Long): String {
        val first = listOf(
            "Andre", "Bruno", "Carlos", "Daniel", "Eduardo", "Fabio",
            "Gabriel", "Henrique", "Igor", "Joao", "Lucas", "Marcos",
            "Nicolas", "Otavio", "Paulo", "Rafael", "Sergio", "Tiago",
            "Victor", "James", "Oliver", "Mateo", "Lukas", "Felix",
            "Marco", "Pierre", "Antoine", "Santiago", "Diego", "Miguel",
        )
        val last = listOf(
            "Almeida", "Barbosa", "Cardoso", "Dias", "Esteves", "Ferreira",
            "Gomes", "Henriques", "Ignacio", "Jardim", "Lima", "Mendes",
            "Nogueira", "Oliveira", "Pinto", "Queiroz", "Ribeiro", "Santos",
            "Teixeira", "Vieira", "Smith", "Brown", "Wilson", "Garcia",
            "Fernandez", "Muller", "Schmidt", "Rossi", "Russo", "Dubois",
        )
        var hash = seed xor salt * -7046029254386353131L
        hash = hash xor (hash ushr 33)
        hash *= -4658895280553007687L
        hash = hash xor (hash ushr 29)
        val firstIndex = Math.floorMod(hash, first.size.toLong()).toInt()
        val lastIndex = Math.floorMod(hash / 31L, last.size.toLong()).toInt()
        return "${first[firstIndex]} ${last[lastIndex]}"
    }
}
