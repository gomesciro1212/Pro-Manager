package com.kaiser.promanager.core.presentation.readmodel

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.data.DataPackage
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.BoardPressureLevel
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.FinancialHealth
import com.kaiser.promanager.core.model.JobObjective
import com.kaiser.promanager.core.model.JobOfferStatus
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.ScoutRecommendation
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.StaffSpecialty
import com.kaiser.promanager.core.model.TenureEndReason
import com.kaiser.promanager.core.model.TrainingFocus
import com.kaiser.promanager.core.model.TrainingIntensity
import com.kaiser.promanager.core.model.TrainingReportFlag
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.presentation.saves.SaveSlotState
import com.kaiser.promanager.core.presentation.theme.AvatarAxis
import com.kaiser.promanager.core.presentation.theme.AvatarOption
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarSelection
import com.kaiser.promanager.core.presentation.theme.VisualTheme
import com.kaiser.promanager.core.scouting.ComparisonRow
import com.kaiser.promanager.core.scouting.PlayerEstimateView
import com.kaiser.promanager.core.scouting.PublicPlayerView
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.SeasonWorldState

/**
 * Modelos de leitura das telas restantes, prontos para a UI horizontal:
 * um foco por tela, densidade baixa (listas já limitadas) e ausência
 * sempre explícita — seção vazia declara o motivo em PT-BR, nunca vira
 * placeholder nem dado inventado.
 *
 * Informação permitida: jogador de outro clube aparece só com overall
 * exato ([PublicPlayerView]) e, quando o scout do clube já observou,
 * estimativas em faixa ([PlayerEstimateView]). Potencial/atributo
 * verdadeiros de jogador alheio não existem nestes modelos.
 */

/** Contexto de leitura: mundo + bases do pacote (gerados entram por cima). */
data class ReadModelContext(
    val world: SeasonWorldState,
    val clubBases: Map<ClubId, ClubBase>,
    val playerBases: Map<PlayerId, PlayerBase>,
    val leagueBases: Map<LeagueId, LeagueBase> = emptyMap(),
) {
    /** Bases efetivas: pacote + jovens gerados gravados na carreira. */
    val effectivePlayerBases: Map<PlayerId, PlayerBase>
        get() = playerBases + world.career.generatedPlayers

    val userClubId: ClubId? get() = world.career.currentClubId
    val today: GameDate get() = world.currentDate
}

/** Seção de tela: conteúdo real ou ausência declarada, nunca os dois. */
sealed interface ScreenContent<out T> {
    data class Available<T>(val value: T) : ScreenContent<T>
    data class Absent(val reasonPt: String) : ScreenContent<Nothing>
}

data class ClubRef(
    val clubId: ClubId,
    val name: String?,
    val shortName: String?,
    val isUserClub: Boolean,
)

// ---------------------------------------------------------- Calendário

data class CalendarMatchRow(
    val matchId: String,
    val competitionId: CompetitionId,
    val competitionName: String?,
    val stage: MatchStage,
    val round: Int,
    val date: GameDate,
    val home: ClubRef,
    val away: ClubRef,
    val userIsHome: Boolean?,
    /** Placar só quando o jogo já foi disputado; `null` = ainda não jogado. */
    val homeGoals: Int?,
    val awayGoals: Int?,
    val penaltyWinner: ClubRef?,
)

data class CalendarScreen(
    val club: ClubRef?,
    /** Próximos jogos do clube, do mais próximo ao mais distante. */
    val upcoming: ScreenContent<List<CalendarMatchRow>>,
    /** Resultados recentes do clube, do mais recente ao mais antigo. */
    val results: ScreenContent<List<CalendarMatchRow>>,
)

// -------------------------------------------------------------- Tabela

enum class TableZone { PROMOTION, PLAYOFF, RELEGATION, NONE }

data class TableRow(
    val position: Int,
    val club: ClubRef,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val goalDifference: Int,
    val points: Int,
    val zone: TableZone,
)

data class TableScreen(
    val competitionId: CompetitionId?,
    val competitionName: String?,
    val seasonYear: Int?,
    val champion: ClubRef?,
    val rows: ScreenContent<List<TableRow>>,
    val userPosition: Int?,
)

// ------------------------------------------------------------- Mercado

/**
 * Linha de busca do mercado: informação pública + overall exato sempre;
 * estimativa só quando o scout do clube já tem conhecimento do jogador.
 */
data class MarketSearchRow(
    val public: PublicPlayerView,
    val estimate: PlayerEstimateView?,
    /** Por que não há estimativa, quando [estimate] é `null`. */
    val estimateAbsencePt: String?,
    val onShortlist: Boolean,
)

data class NegotiationRow(
    val negotiationId: Long,
    val kind: NegotiationKind,
    val status: NegotiationStatus,
    val playerId: PlayerId,
    val playerName: String?,
    val playerOverall: Int?,
    val buyer: ClubRef,
    val seller: ClubRef?,
    val userIsBuyer: Boolean,
    val feeEur: Long,
    val weeklyWageEur: Long,
    val contractYears: Int,
    val openedDate: GameDate,
    val expiresDate: GameDate,
    val daysToExpiry: Long,
    val lastOfferFromUserClub: Boolean,
    val failureReason: String,
)

data class MarketScreen(
    val club: ClubRef?,
    val search: ScreenContent<List<MarketSearchRow>>,
    /** Negociações ativas envolvendo o clube do usuário. */
    val negotiations: ScreenContent<List<NegotiationRow>>,
    val shortlist: ScreenContent<List<ComparisonRow>>,
)

// --------------------------------------------------------------- Scout

data class ScoutRow(
    val scoutId: String,
    val name: String,
    val level: Int,
    val specialty: ScoutSpecialty,
    val regionCode: String,
    val weeklyWageEur: Long,
    val contractUntilSeasonYear: Int,
    val activeMissionId: String?,
)

data class ScoutMissionRow(
    val missionId: String,
    val scoutId: String,
    val scoutName: String?,
    val regionCode: String,
    val position: Position?,
    val specialty: ScoutSpecialty,
    val startedDate: GameDate,
    val endsDate: GameDate,
    val daysRemaining: Long,
    val targetCount: Int,
    val completed: Boolean,
)

data class ScoutReportRow(
    val reportId: String,
    val playerId: PlayerId,
    val playerName: String?,
    val position: Position?,
    /** Overall exato no momento do relatório. */
    val overall: Int,
    val estimatedPotential: EstimateRange,
    val estimatedAttributes: Map<String, EstimateRange>,
    val confidence: Int,
    val presetFit: Int,
    val recommendation: ScoutRecommendation,
    val summary: String,
    val createdDate: GameDate,
)

data class ScoutingScreen(
    val club: ClubRef?,
    val scouts: ScreenContent<List<ScoutRow>>,
    val missions: ScreenContent<List<ScoutMissionRow>>,
    val reports: ScreenContent<List<ScoutReportRow>>,
    val shortlist: ScreenContent<List<ComparisonRow>>,
)

// ---------------------------------------------------------------- Base

data class YouthRow(
    val playerId: PlayerId,
    val name: String?,
    val position: Position?,
    val age: Int?,
    /** Overall exato do jovem do próprio clube. */
    val overall: Int?,
    /** Potencial só como faixa estimada, mesmo na base do clube. */
    val estimatedPotential: EstimateRange,
    val status: YouthStatus,
    val intakeSeasonYear: Int,
    val professionalMinutes: Int,
    val careerExpectation: Int,
    val developmentScoreMilli: Int,
)

data class AcademyScreen(
    val club: ClubRef?,
    val academyLevel: Int?,
    val weeklyInvestmentEur: Long?,
    val youth: ScreenContent<List<YouthRow>>,
    val lastIntakeSeasonYear: Int?,
    val lastIntakeGeneratedCount: Int?,
)

// -------------------------------------------------------------- Treino

data class TrainingFocusRow(
    val playerId: PlayerId,
    val playerName: String?,
    val focus: TrainingFocus,
    val intensityOffset: Int,
)

data class TrainingPlanView(
    val weekStartDate: GameDate,
    val collectiveFocus: TrainingFocus,
    val intensity: TrainingIntensity,
    val presetId: String,
    val preparedByAssistant: Boolean,
    val individualFocuses: List<TrainingFocusRow>,
)

data class TrainingReportRow(
    val playerId: PlayerId,
    val playerName: String?,
    val overallBefore: Int,
    val overallAfter: Int,
    val fatigueBefore: Int,
    val fatigueAfter: Int,
    val loadPoints: Int,
    val flags: Set<TrainingReportFlag>,
    val reason: String,
)

data class TrainingReportView(
    val weekStartDate: GameDate,
    val summary: String,
    val entries: List<TrainingReportRow>,
)

data class TrainingScreen(
    val club: ClubRef?,
    val facilitiesLevel: Int?,
    val plan: ScreenContent<TrainingPlanView>,
    val lastReport: ScreenContent<TrainingReportView>,
)

// ------------------------------------------------------------ Finanças

data class FinanceLedgerRow(
    val key: String,
    val date: GameDate,
    val type: FinanceEntryType,
    val amountEur: Long,
    val balanceAfterEur: Long,
    val counterparty: ClubRef?,
    val playerId: PlayerId?,
    val playerName: String?,
    val detail: String,
)

data class FinancesView(
    val balanceEur: Long,
    val transferBudgetEur: Long,
    val wageBudgetWeeklyEur: Long,
    /** Folha semanal atual do elenco profissional + comissão, do estado. */
    val currentWeeklyWageBillEur: Long,
    val wageMarginWeeklyEur: Long,
    val sponsorWeeklyIncomeEur: Long,
    val operatingCostWeeklyEur: Long,
    val seasonTransferSpendEur: Long,
    val seasonTransferIncomeEur: Long,
    val health: FinancialHealth,
    val canPayTransferFees: Boolean,
    val canIncreaseWageBill: Boolean,
)

data class FinancesScreen(
    val club: ClubRef?,
    val finances: ScreenContent<FinancesView>,
    /** Lançamentos recentes do ledger, do mais novo ao mais antigo. */
    val recentLedger: ScreenContent<List<FinanceLedgerRow>>,
)

// ------------------------------------------------------------ Diretoria

data class BoardObjectiveRow(
    val objectiveId: String,
    val kind: BoardObjectiveKind,
    val title: String,
    val description: String,
    val targetValue: Long,
    val stretchValue: Long,
    val weight: Int,
    val deadlineDate: GameDate,
    val daysToDeadline: Long,
    val status: BoardObjectiveStatus,
    val finalValue: Long?,
    val atRisk: Boolean,
)

data class BoardConfidenceEventRow(
    val date: GameDate,
    val description: String,
    val confidenceBefore: Int,
    val confidenceAfter: Int,
    val confidenceDelta: Int,
)

data class BoardView(
    val confidence: Int,
    val patience: Int,
    val ambition: Int,
    val fanSupport: Int,
    val pressureLevel: BoardPressureLevel,
    val pressureReason: String,
    val ultimatumDeadlineDate: GameDate?,
    val objectives: List<BoardObjectiveRow>,
    /** Últimos eventos que moveram a confiança, mais recentes primeiro. */
    val confidenceExplanation: List<BoardConfidenceEventRow>,
)

data class BoardScreen(
    val club: ClubRef?,
    val board: ScreenContent<BoardView>,
)

// ------------------------------------------------------- Comissão técnica

data class StaffRow(
    val memberId: String,
    val name: String,
    val role: StaffRole,
    val quality: Int,
    val specialty: StaffSpecialty,
    val weeklyWageEur: Long,
    val contractUntilSeasonYear: Int,
    val scoutLevel: Int?,
    val regionCode: String?,
)

data class StaffScreen(
    val club: ClubRef?,
    val members: ScreenContent<List<StaffRow>>,
    /** Papéis sem ninguém contratado, declarados em vez de escondidos. */
    val vacantRoles: List<StaffRole>,
    val totalWeeklyWageEur: Long,
)

// ------------------------------------------------------ Mensagens/Notícias

/**
 * Opção de decisão como a UI precisa dela: o [id] que
 * `ManagementEngine.decideInbox` exige e o [label] para exibir. Os
 * efeitos internos da opção não vazam para o modelo de leitura.
 */
data class MessageDecisionOptionRow(
    val id: String,
    val label: String,
)

data class MessageRow(
    val sourceKey: String,
    val sourceKind: MessageSourceKind,
    val title: String,
    val body: String,
    val priority: MessagePriority,
    val read: Boolean,
    val createdDate: GameDate,
    val expiresDate: GameDate,
    val club: ClubRef?,
    val playerId: PlayerId?,
    val playerName: String?,
    val amountEur: Long,
    val pendingDecisionKind: MessageDecisionKind?,
    val decisionExpiresDate: GameDate?,
    /** Opções da decisão pendente, com id para decidir; vazio sem pendência. */
    val decisionOptions: List<MessageDecisionOptionRow>,
) {
    /** Só os rótulos, na mesma ordem de [decisionOptions] (compatibilidade). */
    val decisionOptionLabels: List<String>
        get() = decisionOptions.map { it.label }
}

data class MessagesScreen(
    val unreadCount: Int,
    val urgentUnreadCount: Int,
    val pendingDecisionCount: Int,
    /** Decisões pendentes primeiro, depois urgência e recência. */
    val messages: ScreenContent<List<MessageRow>>,
)

// --------------------------------------------------- Histórico do treinador

data class ManagerTenureRow(
    val club: ClubRef,
    val clubName: String,
    val startedDate: GameDate,
    val endedDate: GameDate?,
    val endReason: TenureEndReason,
    val ongoing: Boolean,
)

data class ManagerSeasonRow(
    val seasonYear: Int,
    val clubName: String,
    val competitionName: String,
    val finalPosition: Int?,
    val clubCount: Int?,
    val champion: Boolean,
    val promoted: Boolean,
    val relegated: Boolean,
    val matches: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
)

data class JobOfferRow(
    val offerId: String,
    val club: ClubRef,
    val clubName: String,
    val status: JobOfferStatus,
    val offeredDate: GameDate,
    val expiresDate: GameDate,
    val daysToExpiry: Long,
    val weeklySalaryEur: Long,
    val contractYears: Int,
    val objective: JobObjective,
    val objectiveSummary: String,
)

data class ManagerHistoryView(
    val managerName: String,
    val reputation: Int,
    val currentClub: ClubRef?,
    val totalMatches: Int,
    val totalWins: Int,
    val totalDraws: Int,
    val totalLosses: Int,
    val titles: Int,
    val tenures: List<ManagerTenureRow>,
    val seasons: List<ManagerSeasonRow>,
    val awards: List<String>,
    val records: List<String>,
)

data class ManagerHistoryScreen(
    val history: ScreenContent<ManagerHistoryView>,
    val pendingOffers: ScreenContent<List<JobOfferRow>>,
)

// --------------------------------------------------------- Configurações

data class SettingsScreen(
    val managerName: String,
    /** Tema escolhido; `null` em carreira migrada sem tema gravado. */
    val selectedTheme: VisualTheme?,
    val availableThemes: List<VisualTheme>,
    /** Avatar escolhido; `null` em carreira migrada sem avatar gravado. */
    val selectedAvatar: ManagerAvatarSelection?,
    val avatarOptionsByAxis: Map<AvatarAxis, List<AvatarOption>>,
    val slots: List<SaveSlotState>,
)

// --------------------------------------------------------------- Editor

data class EditorLeagueRow(
    val leagueId: String,
    val name: String,
    val clubCount: Int,
    val playerCount: Int,
)

data class EditorScreen(
    val packageId: String,
    val season: String,
    val schemaVersion: Int,
    val contentVersion: Int,
    val clubCount: Int,
    val playerCount: Int,
    val freeAgentCount: Int,
    val leagues: ScreenContent<List<EditorLeagueRow>>,
    val changelog: List<String>,
    val squadExceptionCount: Int,
    val retiredPlayerCount: Int,
) {
    companion object {
        fun from(dataPackage: DataPackage): EditorScreen {
            val playersByLeague = dataPackage.players
                .mapNotNull { player ->
                    player.clubId?.let { clubId ->
                        dataPackage.clubs.firstOrNull { it.id == clubId }
                            ?.leagueId
                    }
                }
                .groupingBy { it }
                .eachCount()
            val leagues = dataPackage.leagues.map { league ->
                EditorLeagueRow(
                    leagueId = league.id,
                    name = league.name,
                    clubCount = league.clubIds.size,
                    playerCount = playersByLeague[league.id] ?: 0,
                )
            }
            return EditorScreen(
                packageId = dataPackage.packageId,
                season = dataPackage.season,
                schemaVersion = dataPackage.schemaVersion,
                contentVersion = dataPackage.contentVersion,
                clubCount = dataPackage.clubs.size,
                playerCount = dataPackage.players.size,
                freeAgentCount = dataPackage.players.count { it.clubId == null },
                leagues = if (leagues.isEmpty()) {
                    ScreenContent.Absent("O pacote de dados não tem ligas.")
                } else {
                    ScreenContent.Available(leagues)
                },
                changelog = dataPackage.changelog,
                squadExceptionCount = dataPackage.squadExceptions.size,
                retiredPlayerCount = dataPackage.retiredPlayerIds.size,
            )
        }
    }
}
