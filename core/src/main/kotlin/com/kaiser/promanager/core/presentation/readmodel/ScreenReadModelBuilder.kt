package com.kaiser.promanager.core.presentation.readmodel

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.competition.MatchResult
import com.kaiser.promanager.core.competition.Standings
import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.JobOfferStatus
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.presentation.saves.SaveSlotState
import com.kaiser.promanager.core.presentation.theme.AvatarAxis
import com.kaiser.promanager.core.presentation.theme.AvatarDecodeResult
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarSelection
import com.kaiser.promanager.core.presentation.theme.VisualThemes
import com.kaiser.promanager.core.scouting.PublicSearchFilter
import com.kaiser.promanager.core.scouting.ScoutingEngine
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch

/**
 * Constrói os modelos de leitura das telas a partir do estado real.
 * Só leitura: nada aqui muta o mundo, consome RNG ou inventa dado.
 * Lista vazia vira [ScreenContent.Absent] com o motivo, nunca placeholder.
 */
object ScreenReadModelBuilder {

    const val DEFAULT_LIMIT: Int = 30

    private fun clubRef(context: ReadModelContext, clubId: ClubId): ClubRef {
        val base = context.clubBases[clubId]
        return ClubRef(
            clubId = clubId,
            name = base?.name,
            shortName = base?.shortName,
            isUserClub = clubId == context.userClubId,
        )
    }

    private fun userClubRef(context: ReadModelContext): ClubRef? =
        context.userClubId?.let { clubRef(context, it) }

    private fun playerName(context: ReadModelContext, playerId: PlayerId): String? =
        context.effectivePlayerBases[playerId]?.name

    private fun <T> content(
        items: List<T>,
        absencePt: String,
    ): ScreenContent<List<T>> =
        if (items.isEmpty()) {
            ScreenContent.Absent(absencePt)
        } else {
            ScreenContent.Available(items)
        }

    private fun noClub(): String =
        "Você está sem clube no momento: esta tela volta quando assinar com um clube."

    // ---------------------------------------------------------- Calendário

    fun calendar(
        context: ReadModelContext,
        limit: Int = DEFAULT_LIMIT,
    ): CalendarScreen {
        require(limit >= 1) { "calendar: limit deve ser >= 1" }
        val clubId = context.userClubId
            ?: return CalendarScreen(
                club = null,
                upcoming = ScreenContent.Absent(noClub()),
                results = ScreenContent.Absent(noClub()),
            )
        val matches = context.world.competitions.values
            .flatMap { it.matches }
            .filter { it.homeClubId == clubId || it.awayClubId == clubId }
        val upcoming = matches
            .filter { !it.isPlayed && it.date >= context.today }
            .sortedWith(compareBy<ScheduledMatch> { it.date }.thenBy { it.id })
            .take(limit)
            .map { calendarRow(context, it) }
        val results = matches
            .filter { it.isPlayed }
            .sortedWith(
                compareByDescending<ScheduledMatch> { it.date }.thenBy { it.id },
            )
            .take(limit)
            .map { calendarRow(context, it) }
        return CalendarScreen(
            club = clubRef(context, clubId),
            upcoming = content(
                upcoming,
                "Nenhum próximo jogo agendado para o seu clube.",
            ),
            results = content(
                results,
                "Nenhum jogo disputado ainda nesta temporada.",
            ),
        )
    }

    private fun calendarRow(
        context: ReadModelContext,
        match: ScheduledMatch,
    ): CalendarMatchRow = CalendarMatchRow(
        matchId = match.id,
        competitionId = match.competitionId,
        competitionName = CompetitionDefinitions.byId(match.competitionId)?.name,
        stage = match.stage,
        round = match.round,
        date = match.date,
        home = clubRef(context, match.homeClubId),
        away = clubRef(context, match.awayClubId),
        userIsHome = context.userClubId?.let { it == match.homeClubId },
        homeGoals = match.outcome?.homeGoals,
        awayGoals = match.outcome?.awayGoals,
        penaltyWinner = match.outcome?.penaltyWinnerClubId
            ?.let { clubRef(context, it) },
    )

    // -------------------------------------------------------------- Tabela

    /**
     * Tabela da competição pedida ou, sem pedido, da liga do clube do
     * usuário. Competição desconhecida/sem clubes é ausência declarada.
     */
    fun table(
        context: ReadModelContext,
        competitionId: CompetitionId? = null,
    ): TableScreen {
        val targetId = competitionId ?: context.userClubId?.let { clubId ->
            context.world.competitions.values
                .firstOrNull { clubId in it.clubIds }
                ?.competitionId
        }
        val competition = targetId?.let { context.world.competitions[it] }
            ?: return TableScreen(
                competitionId = targetId,
                competitionName = targetId
                    ?.let { CompetitionDefinitions.byId(it)?.name },
                seasonYear = null,
                champion = null,
                rows = ScreenContent.Absent(
                    if (context.userClubId == null && competitionId == null) {
                        noClub()
                    } else {
                        "Esta competição não está ativa no mundo atual."
                    },
                ),
                userPosition = null,
            )
        val definition = CompetitionDefinitions.byId(competition.competitionId)
        if (competition.clubIds.isEmpty() || definition == null) {
            return TableScreen(
                competitionId = competition.competitionId,
                competitionName = definition?.name,
                seasonYear = competition.seasonYear,
                champion = competition.championClubId
                    ?.let { clubRef(context, it) },
                rows = ScreenContent.Absent(
                    "A competição ainda não tem clubes definidos nesta temporada.",
                ),
                userPosition = null,
            )
        }
        val results = competition.matches
            .filter { it.stage == MatchStage.LEAGUE && it.outcome != null }
            .map { match ->
                val outcome = match.outcome!!
                MatchResult(
                    homeClubId = match.homeClubId,
                    awayClubId = match.awayClubId,
                    homeGoals = outcome.homeGoals,
                    awayGoals = outcome.awayGoals,
                    homeYellowCards = outcome.homeYellowCards,
                    homeRedCards = outcome.homeRedCards,
                    awayYellowCards = outcome.awayYellowCards,
                    awayRedCards = outcome.awayRedCards,
                )
            }
        val standings = Standings.compute(
            clubIds = competition.clubIds,
            results = results,
            format = definition.leagueFormat,
        )
        val clubCount = competition.clubIds.size
        val rows = standings.map { row ->
            TableRow(
                position = row.position,
                club = clubRef(context, row.clubId),
                played = row.played,
                won = row.won,
                drawn = row.drawn,
                lost = row.lost,
                goalsFor = row.goalsFor,
                goalsAgainst = row.goalsAgainst,
                goalDifference = row.goalsFor - row.goalsAgainst,
                points = row.points,
                zone = when {
                    definition.directPromotionSlots > 0 &&
                        row.position <= definition.directPromotionSlots ->
                        TableZone.PROMOTION
                    definition.playoffPromotionSlots > 0 &&
                        row.position <= definition.directPromotionSlots +
                        definition.playoffPromotionSlots ->
                        TableZone.PLAYOFF
                    definition.relegationSlots > 0 &&
                        row.position > clubCount - definition.relegationSlots ->
                        TableZone.RELEGATION
                    else -> TableZone.NONE
                },
            )
        }
        return TableScreen(
            competitionId = competition.competitionId,
            competitionName = definition.name,
            seasonYear = competition.seasonYear,
            champion = competition.championClubId
                ?.let { clubRef(context, it) },
            rows = ScreenContent.Available(rows),
            userPosition = rows.firstOrNull { it.club.isUserClub }?.position,
        )
    }

    // ------------------------------------------------------------- Mercado

    fun market(
        context: ReadModelContext,
        filter: PublicSearchFilter = PublicSearchFilter(),
        limit: Int = DEFAULT_LIMIT,
    ): MarketScreen {
        require(limit >= 1) { "market: limit deve ser >= 1" }
        val career = context.world.career
        val clubId = context.userClubId
        val effectiveFilter = filter.copy(
            excludeClubId = filter.excludeClubId ?: clubId,
            limit = limit,
        )
        val shortlistIds = if (clubId == null) {
            emptySet()
        } else {
            career.development.scouting.shortlist.values
                .filter { it.clubId == clubId }
                .map { it.playerId }
                .toSet()
        }
        val searchRows = ScoutingEngine.publicSearch(
            career = career,
            playerBases = context.effectivePlayerBases,
            clubBases = context.clubBases,
            leagueBases = context.leagueBases,
            filter = effectiveFilter,
        ).map { public ->
            // Estimativa só com conhecimento real do scout; sem observação
            // o jogador aparece só com a informação pública + overall.
            val estimate = clubId?.let {
                ScoutingEngine.estimateFor(
                    career = career,
                    clubId = it,
                    playerId = public.playerId,
                    playerBases = context.effectivePlayerBases,
                )
            }?.takeIf { it.knowledgeMilli > 0 }
            MarketSearchRow(
                public = public,
                estimate = estimate,
                estimateAbsencePt = if (estimate == null) {
                    "Sem observação do olheiro: potencial e atributos ainda " +
                        "não foram estimados."
                } else {
                    null
                },
                onShortlist = public.playerId in shortlistIds,
            )
        }
        val negotiations = if (clubId == null) {
            emptyList()
        } else {
            career.market.negotiations
                .filter {
                    it.status.isActive &&
                        (it.buyerClubId == clubId || it.sellerClubId == clubId)
                }
                .sortedBy { it.expiresEpochDay }
                .take(limit)
                .map { negotiation ->
                    NegotiationRow(
                        negotiationId = negotiation.id,
                        kind = negotiation.kind,
                        status = negotiation.status,
                        playerId = negotiation.playerId,
                        playerName = playerName(context, negotiation.playerId),
                        playerOverall = career.players[negotiation.playerId]
                            ?.currentOverall,
                        buyer = clubRef(context, negotiation.buyerClubId),
                        seller = negotiation.sellerClubId
                            ?.let { clubRef(context, it) },
                        userIsBuyer = negotiation.buyerClubId == clubId,
                        feeEur = negotiation.terms.feeEur,
                        weeklyWageEur = negotiation.terms.weeklyWageEur,
                        contractYears = negotiation.terms.contractYears,
                        openedDate = GameDate.fromEpochDay(
                            negotiation.openedEpochDay,
                        ),
                        expiresDate = GameDate.fromEpochDay(
                            negotiation.expiresEpochDay,
                        ),
                        daysToExpiry = negotiation.expiresEpochDay -
                            context.today.epochDay,
                        lastOfferFromUserClub =
                            negotiation.lastOfferFromClubId == clubId,
                        failureReason = negotiation.failureReason,
                    )
                }
        }
        val shortlist = if (clubId == null) {
            emptyList()
        } else {
            ScoutingEngine.shortlistRows(
                career = career,
                clubId = clubId,
                playerBases = context.effectivePlayerBases,
            ).take(limit)
        }
        return MarketScreen(
            club = userClubRef(context),
            search = content(
                searchRows,
                "Nenhum jogador encontrado com esses filtros.",
            ),
            negotiations = content(
                negotiations,
                if (clubId == null) {
                    noClub()
                } else {
                    "Nenhuma negociação ativa do seu clube."
                },
            ),
            shortlist = content(
                shortlist,
                if (clubId == null) {
                    noClub()
                } else {
                    "Shortlist vazia: nenhum alvo marcado ainda."
                },
            ),
        )
    }

    // --------------------------------------------------------------- Scout

    fun scouting(
        context: ReadModelContext,
        limit: Int = DEFAULT_LIMIT,
    ): ScoutingScreen {
        require(limit >= 1) { "scouting: limit deve ser >= 1" }
        val career = context.world.career
        val clubId = context.userClubId
            ?: return ScoutingScreen(
                club = null,
                scouts = ScreenContent.Absent(noClub()),
                missions = ScreenContent.Absent(noClub()),
                reports = ScreenContent.Absent(noClub()),
                shortlist = ScreenContent.Absent(noClub()),
            )
        val state = career.development.scouting
        val activeMissionByScout = state.missions.values
            .filter { it.clubId == clubId && !it.completed }
            .associateBy { it.scoutId }
        val scouts = state.scouts.values
            .filter { it.clubId == clubId }
            .sortedWith(
                compareByDescending<com.kaiser.promanager.core.model.ScoutState> {
                    it.level
                }.thenBy { it.scoutId },
            )
            .map { scout ->
                ScoutRow(
                    scoutId = scout.scoutId,
                    name = scout.name,
                    level = scout.level,
                    specialty = scout.specialty,
                    regionCode = scout.regionCode,
                    weeklyWageEur = scout.weeklyWageEur,
                    contractUntilSeasonYear = scout.contractUntilSeasonYear,
                    activeMissionId = activeMissionByScout[scout.scoutId]
                        ?.missionId,
                )
            }
        val missions = state.missions.values
            .filter { it.clubId == clubId }
            .sortedWith(
                compareBy<com.kaiser.promanager.core.model.ScoutMissionState> {
                    it.completed
                }.thenBy { it.endsEpochDay },
            )
            .take(limit)
            .map { mission ->
                ScoutMissionRow(
                    missionId = mission.missionId,
                    scoutId = mission.scoutId,
                    scoutName = state.scouts[mission.scoutId]?.name,
                    regionCode = mission.regionCode,
                    position = mission.position,
                    specialty = mission.specialty,
                    startedDate = GameDate.fromEpochDay(mission.startedEpochDay),
                    endsDate = GameDate.fromEpochDay(mission.endsEpochDay),
                    daysRemaining = mission.endsEpochDay -
                        context.today.epochDay,
                    targetCount = mission.targetPlayerIds.size,
                    completed = mission.completed,
                )
            }
        val reports = state.reports
            .filter { it.clubId == clubId }
            .sortedByDescending { it.createdEpochDay }
            .take(limit)
            .map { report ->
                ScoutReportRow(
                    reportId = report.reportId,
                    playerId = report.playerId,
                    playerName = playerName(context, report.playerId),
                    position = context.effectivePlayerBases[report.playerId]
                        ?.primaryPosition,
                    overall = report.overall,
                    estimatedPotential = report.estimatedPotential,
                    estimatedAttributes = report.estimatedAttributes,
                    confidence = report.confidence,
                    presetFit = report.presetFit,
                    recommendation = report.recommendation,
                    summary = report.summary,
                    createdDate = GameDate.fromEpochDay(report.createdEpochDay),
                )
            }
        val shortlist = ScoutingEngine.shortlistRows(
            career = career,
            clubId = clubId,
            playerBases = context.effectivePlayerBases,
        ).take(limit)
        return ScoutingScreen(
            club = clubRef(context, clubId),
            scouts = content(scouts, "Nenhum olheiro contratado ainda."),
            missions = content(missions, "Nenhuma missão de olheiro registrada."),
            reports = content(reports, "Nenhum relatório de olheiro ainda."),
            shortlist = content(
                shortlist,
                "Shortlist vazia: nenhum alvo marcado ainda.",
            ),
        )
    }

    // ---------------------------------------------------------------- Base

    fun academy(
        context: ReadModelContext,
        limit: Int = DEFAULT_LIMIT,
    ): AcademyScreen {
        require(limit >= 1) { "academy: limit deve ser >= 1" }
        val career = context.world.career
        val clubId = context.userClubId
            ?: return AcademyScreen(
                club = null,
                academyLevel = null,
                weeklyInvestmentEur = null,
                youth = ScreenContent.Absent(noClub()),
                lastIntakeSeasonYear = null,
                lastIntakeGeneratedCount = null,
            )
        val development = career.development.clubs[clubId]
        val youth = career.development.academy.youth.values
            .filter { it.academyClubId == clubId }
            .sortedWith(
                compareByDescending<com.kaiser.promanager.core.model.YouthPlayerState> {
                    career.players[it.playerId]?.currentOverall ?: 0
                }.thenBy { it.playerId.value },
            )
            .take(limit)
            .map { young ->
                val base = context.effectivePlayerBases[young.playerId]
                YouthRow(
                    playerId = young.playerId,
                    name = base?.name,
                    position = base?.primaryPosition,
                    age = context.world.playerAges[young.playerId] ?: base?.age,
                    overall = career.players[young.playerId]?.currentOverall,
                    estimatedPotential = EstimateRange(
                        low = young.estimatedPotentialLow,
                        high = young.estimatedPotentialHigh,
                    ),
                    status = young.status,
                    intakeSeasonYear = young.intakeSeasonYear,
                    professionalMinutes = young.professionalMinutes,
                    careerExpectation = young.careerExpectation,
                    developmentScoreMilli = young.developmentScoreMilli,
                )
            }
        val lastIntake = career.development.academy.intakes
            .filter { it.clubId == clubId }
            .maxByOrNull { it.seasonYear }
        return AcademyScreen(
            club = clubRef(context, clubId),
            academyLevel = development?.academyLevel,
            weeklyInvestmentEur = development?.academyInvestmentWeeklyEur,
            youth = content(
                youth,
                "Nenhum jovem na base sub-20 ainda: a próxima fornada " +
                    "chega na virada da temporada.",
            ),
            lastIntakeSeasonYear = lastIntake?.seasonYear,
            lastIntakeGeneratedCount = lastIntake?.generatedCount,
        )
    }

    // -------------------------------------------------------------- Treino

    fun training(context: ReadModelContext): TrainingScreen {
        val career = context.world.career
        val clubId = context.userClubId
            ?: return TrainingScreen(
                club = null,
                facilitiesLevel = null,
                plan = ScreenContent.Absent(noClub()),
                lastReport = ScreenContent.Absent(noClub()),
            )
        val plan = career.development.trainingPlans[clubId]?.let { state ->
            TrainingPlanView(
                weekStartDate = GameDate.fromEpochDay(state.weekStartEpochDay),
                collectiveFocus = state.collectiveFocus,
                intensity = state.intensity,
                presetId = state.presetId,
                preparedByAssistant = state.preparedByAssistant,
                individualFocuses = state.individualFocuses.map { focus ->
                    TrainingFocusRow(
                        playerId = focus.playerId,
                        playerName = playerName(context, focus.playerId),
                        focus = focus.focus,
                        intensityOffset = focus.intensityOffset,
                    )
                },
            )
        }
        val report = career.development.trainingReports
            .filter { it.clubId == clubId }
            .maxByOrNull { it.weekStartEpochDay }
            ?.let { state ->
                TrainingReportView(
                    weekStartDate = GameDate.fromEpochDay(
                        state.weekStartEpochDay,
                    ),
                    summary = state.summary,
                    entries = state.entries.map { entry ->
                        TrainingReportRow(
                            playerId = entry.playerId,
                            playerName = playerName(context, entry.playerId),
                            overallBefore = entry.overallBefore,
                            overallAfter = entry.overallAfter,
                            fatigueBefore = entry.fatigueBefore,
                            fatigueAfter = entry.fatigueAfter,
                            loadPoints = entry.loadPoints,
                            flags = entry.flags,
                            reason = entry.reason,
                        )
                    },
                )
            }
        return TrainingScreen(
            club = clubRef(context, clubId),
            facilitiesLevel = career.development.clubs[clubId]
                ?.trainingFacilitiesLevel,
            plan = plan?.let { ScreenContent.Available(it) }
                ?: ScreenContent.Absent(
                    "Nenhum plano de treino preparado para esta semana ainda.",
                ),
            lastReport = report?.let { ScreenContent.Available(it) }
                ?: ScreenContent.Absent(
                    "Nenhum relatório semanal de treino ainda: o primeiro " +
                        "fecha no fim da semana.",
                ),
        )
    }

    // ------------------------------------------------------------ Finanças

    fun finances(
        context: ReadModelContext,
        ledgerLimit: Int = DEFAULT_LIMIT,
    ): FinancesScreen {
        require(ledgerLimit >= 1) { "finances: ledgerLimit deve ser >= 1" }
        val career = context.world.career
        val clubId = context.userClubId
            ?: return FinancesScreen(
                club = null,
                finances = ScreenContent.Absent(noClub()),
                recentLedger = ScreenContent.Absent(noClub()),
            )
        val clubState = career.clubs[clubId]
            ?: return FinancesScreen(
                club = clubRef(context, clubId),
                finances = ScreenContent.Absent(
                    "O clube ainda não tem estado financeiro registrado.",
                ),
                recentLedger = ScreenContent.Absent(
                    "Nenhum lançamento financeiro registrado para o clube.",
                ),
            )
        val finance = clubState.finance
        val playerWages = career.players.values
            .filter { it.clubId == clubId }
            .sumOf { it.contract?.weeklyWageEur ?: 0L }
        val staffWages = career.management.staff.members.values
            .filter { it.clubId == clubId }
            .sumOf { it.weeklyWageEur }
        val wageBill = playerWages + staffWages
        val ledger = career.financeLedger
            .filter { it.clubId == clubId }
            .sortedWith(
                compareByDescending<com.kaiser.promanager.core.model.FinanceLedgerEntry> {
                    it.epochDay
                }.thenByDescending { it.key },
            )
            .take(ledgerLimit)
            .map { entry ->
                FinanceLedgerRow(
                    key = entry.key,
                    date = GameDate.fromEpochDay(entry.epochDay),
                    type = entry.type,
                    amountEur = entry.amountEur,
                    balanceAfterEur = entry.balanceAfterEur,
                    counterparty = entry.counterpartyClubId
                        ?.let { clubRef(context, it) },
                    playerId = entry.playerId,
                    playerName = entry.playerId
                        ?.let { playerName(context, it) },
                    detail = entry.detail,
                )
            }
        return FinancesScreen(
            club = clubRef(context, clubId),
            finances = ScreenContent.Available(
                FinancesView(
                    balanceEur = clubState.balanceEur,
                    transferBudgetEur = finance.transferBudgetEur,
                    wageBudgetWeeklyEur = finance.wageBudgetWeeklyEur,
                    currentWeeklyWageBillEur = wageBill,
                    wageMarginWeeklyEur = finance.wageBudgetWeeklyEur - wageBill,
                    sponsorWeeklyIncomeEur = finance.sponsorWeeklyIncomeEur,
                    operatingCostWeeklyEur = finance.operatingCostWeeklyEur,
                    seasonTransferSpendEur = finance.seasonTransferSpendEur,
                    seasonTransferIncomeEur = finance.seasonTransferIncomeEur,
                    health = finance.health,
                    canPayTransferFees = finance.health.canPayTransferFees,
                    canIncreaseWageBill = finance.health.canIncreaseWageBill,
                ),
            ),
            recentLedger = content(
                ledger,
                "Nenhum lançamento financeiro registrado para o clube ainda.",
            ),
        )
    }

    // ------------------------------------------------------------ Diretoria

    fun board(
        context: ReadModelContext,
        explanationLimit: Int = 8,
    ): BoardScreen {
        require(explanationLimit >= 1) { "board: explanationLimit >= 1" }
        val clubId = context.userClubId
            ?: return BoardScreen(
                club = null,
                board = ScreenContent.Absent(noClub()),
            )
        val board = context.world.career.management.boards[clubId]
            ?: return BoardScreen(
                club = clubRef(context, clubId),
                board = ScreenContent.Absent(
                    "A diretoria deste clube ainda não foi inicializada.",
                ),
            )
        val today = context.today.epochDay
        val view = BoardView(
            confidence = board.confidence,
            patience = board.patience,
            ambition = board.ambition,
            fanSupport = board.fanSupport,
            pressureLevel = board.pressure.level,
            pressureReason = board.pressure.reason,
            ultimatumDeadlineDate = board.pressure.ultimatumDeadlineEpochDay
                ?.let { GameDate.fromEpochDay(it) },
            objectives = board.objectives.map { objective ->
                val daysToDeadline = objective.deadlineEpochDay - today
                BoardObjectiveRow(
                    objectiveId = objective.id,
                    kind = objective.kind,
                    title = objective.title,
                    description = objective.description,
                    targetValue = objective.targetValue,
                    stretchValue = objective.stretchValue,
                    weight = objective.weight,
                    deadlineDate = GameDate.fromEpochDay(
                        objective.deadlineEpochDay,
                    ),
                    daysToDeadline = daysToDeadline,
                    status = objective.status,
                    finalValue = objective.finalValue,
                    atRisk = objective.status ==
                        BoardObjectiveStatus.IN_PROGRESS &&
                        daysToDeadline in
                        0..NavigationModel.OBJECTIVE_RISK_WINDOW_DAYS,
                )
            },
            confidenceExplanation = board.confidenceHistory
                .sortedByDescending { it.epochDay }
                .take(explanationLimit)
                .map { event ->
                    BoardConfidenceEventRow(
                        date = GameDate.fromEpochDay(event.epochDay),
                        description = event.description,
                        confidenceBefore = event.confidenceBefore,
                        confidenceAfter = event.confidenceAfter,
                        confidenceDelta = event.confidenceDelta,
                    )
                },
        )
        return BoardScreen(
            club = clubRef(context, clubId),
            board = ScreenContent.Available(view),
        )
    }

    // ------------------------------------------------------- Comissão técnica

    fun staff(context: ReadModelContext): StaffScreen {
        val clubId = context.userClubId
            ?: return StaffScreen(
                club = null,
                members = ScreenContent.Absent(noClub()),
                vacantRoles = emptyList(),
                totalWeeklyWageEur = 0L,
            )
        val members = context.world.career.management.staff.members.values
            .filter { it.clubId == clubId }
            .sortedWith(
                compareBy<com.kaiser.promanager.core.model.StaffMember> {
                    it.role.ordinal
                }.thenByDescending { it.quality },
            )
            .map { member ->
                StaffRow(
                    memberId = member.id,
                    name = member.name,
                    role = member.role,
                    quality = member.quality,
                    specialty = member.specialty,
                    weeklyWageEur = member.weeklyWageEur,
                    contractUntilSeasonYear = member.contractUntilSeasonYear,
                    scoutLevel = member.scoutLevel,
                    regionCode = member.regionCode,
                )
            }
        val filledRoles = members.map { it.role }.toSet()
        return StaffScreen(
            club = clubRef(context, clubId),
            members = content(
                members,
                "Nenhum membro da comissão técnica contratado ainda.",
            ),
            vacantRoles = StaffRole.values().toList().filter { it !in filledRoles },
            totalWeeklyWageEur = members.sumOf { it.weeklyWageEur },
        )
    }

    // ------------------------------------------------------ Mensagens/Notícias

    fun messages(
        context: ReadModelContext,
        limit: Int = DEFAULT_LIMIT,
    ): MessagesScreen {
        require(limit >= 1) { "messages: limit deve ser >= 1" }
        val inbox = context.world.career.management.inbox
        val rows = inbox.messages
            .sortedWith(
                compareByDescending<com.kaiser.promanager.core.model.InboxMessage> {
                    it.hasPendingDecision
                }.thenByDescending { it.priority.rank }
                    .thenByDescending { it.createdEpochDay }
                    .thenBy { it.sourceKey },
            )
            .take(limit)
            .map { message ->
                MessageRow(
                    sourceKey = message.sourceKey,
                    sourceKind = message.sourceKind,
                    title = message.title,
                    body = message.body,
                    priority = message.priority,
                    read = message.read,
                    createdDate = GameDate.fromEpochDay(message.createdEpochDay),
                    expiresDate = GameDate.fromEpochDay(message.expiresEpochDay),
                    club = message.clubId?.let { clubRef(context, it) },
                    playerId = message.playerId,
                    playerName = message.playerId
                        ?.let { playerName(context, it) },
                    amountEur = message.amountEur,
                    pendingDecisionKind = message.decision
                        ?.takeIf { it.isPending }
                        ?.kind,
                    decisionExpiresDate = message.decision
                        ?.takeIf { it.isPending }
                        ?.let { GameDate.fromEpochDay(it.expiresEpochDay) },
                    decisionOptions = message.decision
                        ?.takeIf { it.isPending }
                        ?.options
                        ?.map { option ->
                            MessageDecisionOptionRow(
                                id = option.id,
                                label = option.label,
                            )
                        }
                        ?: emptyList(),
                )
            }
        return MessagesScreen(
            unreadCount = inbox.unreadCount,
            urgentUnreadCount = inbox.messages.count {
                !it.read && it.priority == MessagePriority.URGENT
            },
            pendingDecisionCount = inbox.pendingDecisionCount,
            messages = content(rows, "Caixa de entrada vazia."),
        )
    }

    // --------------------------------------------------- Histórico do treinador

    fun managerHistory(context: ReadModelContext): ManagerHistoryScreen {
        val career = context.world.career
        val history = career.management.managerHistory
        val offers = career.management.managerMarket?.userOffers
            ?.filter { it.status == JobOfferStatus.PENDING }
            ?.sortedBy { it.expiresEpochDay }
            ?.map { offer ->
                JobOfferRow(
                    offerId = offer.id,
                    club = clubRef(context, offer.clubId),
                    clubName = offer.clubName,
                    status = offer.status,
                    offeredDate = GameDate.fromEpochDay(offer.offeredEpochDay),
                    expiresDate = GameDate.fromEpochDay(offer.expiresEpochDay),
                    daysToExpiry = offer.expiresEpochDay -
                        context.today.epochDay,
                    weeklySalaryEur = offer.weeklySalaryEur,
                    contractYears = offer.contractYears,
                    objective = offer.objective,
                    objectiveSummary = offer.objectiveSummary,
                )
            }
            ?: emptyList()
        val historyView = history?.let { state ->
            ManagerHistoryView(
                managerName = state.identity.name,
                reputation = state.reputation,
                currentClub = userClubRef(context),
                totalMatches = state.totalMatches,
                totalWins = state.totalWins,
                totalDraws = state.totalDraws,
                totalLosses = state.totalLosses,
                titles = state.titles,
                tenures = state.tenures
                    .sortedByDescending { it.startedEpochDay }
                    .map { tenure ->
                        ManagerTenureRow(
                            club = clubRef(context, tenure.clubId),
                            clubName = tenure.clubName,
                            startedDate = GameDate.fromEpochDay(
                                tenure.startedEpochDay,
                            ),
                            endedDate = tenure.endedEpochDay
                                ?.let { GameDate.fromEpochDay(it) },
                            endReason = tenure.endReason,
                            ongoing = tenure.isOngoing,
                        )
                    },
                seasons = state.seasons
                    .sortedByDescending { it.seasonYear }
                    .map { season ->
                        ManagerSeasonRow(
                            seasonYear = season.seasonYear,
                            clubName = season.clubName,
                            competitionName = season.competitionName,
                            finalPosition = season.finalPosition,
                            clubCount = season.clubCount,
                            champion = season.champion,
                            promoted = season.promoted,
                            relegated = season.relegated,
                            matches = season.matches,
                            wins = season.wins,
                            draws = season.draws,
                            losses = season.losses,
                        )
                    },
                awards = state.awards
                    .sortedByDescending { it.epochDay }
                    .map { "${it.title} (${it.seasonYear})" },
                records = state.records
                    .sortedByDescending { it.epochDay }
                    .map { record ->
                        if (record.detail.isBlank()) {
                            "${record.label}: ${record.value}"
                        } else {
                            "${record.label}: ${record.value} — ${record.detail}"
                        }
                    },
            )
        }
        return ManagerHistoryScreen(
            history = historyView?.let { ScreenContent.Available(it) }
                ?: ScreenContent.Absent(
                    "Histórico do treinador ainda não inicializado nesta carreira.",
                ),
            pendingOffers = content(
                offers,
                "Nenhuma proposta de emprego pendente.",
            ),
        )
    }

    // --------------------------------------------------------- Configurações

    fun settings(
        context: ReadModelContext,
        slots: List<SaveSlotState>,
    ): SettingsScreen {
        val career = context.world.career
        val avatar = career.managerAvatar?.let { encoded ->
            when (val result = ManagerAvatarSelection.decode(encoded)) {
                is AvatarDecodeResult.Success -> result.selection
                is AvatarDecodeResult.Failure -> null
            }
        }
        return SettingsScreen(
            managerName = career.managerName,
            selectedTheme = career.managerThemeId
                ?.let { VisualThemes.byId(it) },
            availableThemes = VisualThemes.all,
            selectedAvatar = avatar,
            avatarOptionsByAxis = AvatarAxis.values().toList().associateWith { axis ->
                ManagerAvatarCatalog.options(axis)
            },
            slots = slots,
        )
    }
}
