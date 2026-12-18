package com.kaiser.promanager.core.presentation.career

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.InboxMessage
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.TransferRecord
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.season.SeasonProgression
import com.kaiser.promanager.core.season.SeasonWorldState

/**
 * Modelo de leitura do painel principal (documento-mestre, seção 4): próximo
 * jogo com a forma dos últimos jogos dentro dele, tabela da competição do
 * clube, mensagens/alertas e card simples de movimentações de mercado.
 *
 * Só leitura derivada do estado real do mundo: nenhum bloco inventa dado.
 * Ausência é estado vazio explícito com motivo em PT-BR — sem próximo jogo
 * agendado, sem movimentação ainda, caixa vazia, treinador sem clube.
 * Nome de clube/jogador ausente na base vem `null` (a UI decide o rótulo),
 * nunca um nome fabricado aqui.
 */

/** Referência leve a um clube para exibição e navegação. */
data class DashboardClubRef(
    val clubId: ClubId,
    val name: String?,
    val shortName: String?,
)

enum class DashboardFormResult(val labelPt: String) {
    WIN("V"),
    DRAW("E"),
    LOSS("D"),
}

/** Um jogo recente já disputado, do ponto de vista do clube da forma. */
data class DashboardFormEntry(
    val matchId: String,
    val competitionId: CompetitionId,
    val competitionName: String?,
    val date: GameDate,
    val opponent: DashboardClubRef,
    val home: Boolean,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val result: DashboardFormResult,
)

/** Forma recente: últimos jogos reais, do mais antigo para o mais recente. */
sealed interface DashboardFormSection {
    data class Available(val entries: List<DashboardFormEntry>) :
        DashboardFormSection

    /** Nenhum jogo disputado ainda: ausência declarada, não forma inventada. */
    data class NoneYet(val message: String) : DashboardFormSection
}

data class DashboardNextMatch(
    val matchId: String,
    val competitionId: CompetitionId,
    val competitionName: String?,
    val stage: MatchStage,
    val round: Int,
    val date: GameDate,
    /** Dias da data atual do mundo até o jogo (0 = hoje). */
    val daysUntil: Long,
    val home: DashboardClubRef,
    val away: DashboardClubRef,
    val userIsHome: Boolean,
    val homeForm: DashboardFormSection,
    val awayForm: DashboardFormSection,
)

sealed interface DashboardNextMatchSection {
    data class Scheduled(val match: DashboardNextMatch) :
        DashboardNextMatchSection

    data class NoneScheduled(val message: String) : DashboardNextMatchSection
}

data class DashboardTableRow(
    val position: Int,
    val club: DashboardClubRef,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val goalDifference: Int,
    val points: Int,
    val isUserClub: Boolean,
)

sealed interface DashboardTableSection {
    data class Available(
        val competitionId: CompetitionId,
        val competitionName: String?,
        val seasonYear: Int,
        val rows: List<DashboardTableRow>,
        /** Posição do clube do usuário (1-based). */
        val userPosition: Int,
    ) : DashboardTableSection

    data class Unavailable(val message: String) : DashboardTableSection
}

/** Mensagem em destaque no painel, com a fonte real que a gerou. */
data class DashboardInboxHighlight(
    val sourceKey: String,
    val sourceKind: MessageSourceKind,
    val title: String,
    val body: String,
    val priority: MessagePriority,
    val read: Boolean,
    val createdDate: GameDate,
    val expiresDate: GameDate,
    val clubId: ClubId?,
    val playerId: PlayerId?,
    val competitionId: CompetitionId?,
    val amountEur: Long,
    /** Decisão esperando resposta, quando a mensagem pede uma. */
    val pendingDecisionKind: MessageDecisionKind?,
    val decisionExpiresDate: GameDate?,
)

sealed interface DashboardInboxSection {
    data class Available(
        val unreadCount: Int,
        val pendingDecisionCount: Int,
        val urgentUnreadCount: Int,
        /** Decisões pendentes primeiro, depois urgência e recência. */
        val highlights: List<DashboardInboxHighlight>,
    ) : DashboardInboxSection

    data class Empty(val message: String) : DashboardInboxSection
}

/** Movimentação concluída do mercado, como registrada no histórico. */
data class DashboardMarketMovement(
    val date: GameDate,
    val kind: NegotiationKind,
    val playerId: PlayerId,
    val playerName: String?,
    /** Clube de origem; `null` em contratação de agente livre. */
    val fromClub: DashboardClubRef?,
    val toClub: DashboardClubRef,
    val feeEur: Long,
    val weeklyWageEur: Long,
    val involvesUserClub: Boolean,
)

sealed interface DashboardMarketSection {
    /** Mais recentes primeiro. */
    data class Movements(val entries: List<DashboardMarketMovement>) :
        DashboardMarketSection

    data class Empty(val message: String) : DashboardMarketSection
}

/**
 * Painel inteiro do clube do usuário numa data do mundo. [club] é `null`
 * quando o treinador está sem clube (demitido/entre empregos): os blocos
 * viram ausência explícita em vez de apontar para um clube qualquer.
 */
data class HomeDashboard(
    val date: GameDate,
    val club: DashboardClubRef?,
    val nextMatch: DashboardNextMatchSection,
    val table: DashboardTableSection,
    val inbox: DashboardInboxSection,
    val market: DashboardMarketSection,
)

/** Constrói o [HomeDashboard] a partir do estado real do mundo. */
object HomeDashboardModel {

    const val FORM_MATCHES: Int = 5
    const val DEFAULT_MESSAGE_LIMIT: Int = 5
    const val DEFAULT_MARKET_LIMIT: Int = 5

    fun from(
        world: SeasonWorldState,
        clubBases: Map<ClubId, ClubBase>,
        playerBases: Map<PlayerId, PlayerBase>,
        messageLimit: Int = DEFAULT_MESSAGE_LIMIT,
        marketLimit: Int = DEFAULT_MARKET_LIMIT,
    ): HomeDashboard {
        require(messageLimit >= 1) { "HomeDashboardModel: messageLimit deve ser >= 1" }
        require(marketLimit >= 1) { "HomeDashboardModel: marketLimit deve ser >= 1" }
        val career = world.career
        val userClubId = career.currentClubId
        return HomeDashboard(
            date = world.currentDate,
            club = userClubId?.let { clubRef(clubBases, it) },
            nextMatch = nextMatchSection(world, clubBases, userClubId),
            table = tableSection(world, clubBases, userClubId),
            inbox = inboxSection(world, messageLimit),
            market = marketSection(world, clubBases, playerBases, marketLimit),
        )
    }

    // ------------------------------------------------------------ próximo jogo

    private fun nextMatchSection(
        world: SeasonWorldState,
        clubBases: Map<ClubId, ClubBase>,
        userClubId: ClubId?,
    ): DashboardNextMatchSection {
        if (userClubId == null) {
            return DashboardNextMatchSection.NoneScheduled(
                "Você está sem clube no momento: nenhum jogo agendado.",
            )
        }
        val next = world.competitions.values
            .flatMap { it.matches }
            .filter { match ->
                !match.isPlayed &&
                    match.date >= world.currentDate &&
                    (match.homeClubId == userClubId ||
                        match.awayClubId == userClubId)
            }
            .minWithOrNull(
                compareBy<ScheduledMatch> { it.date }
                    .thenBy { it.competitionId.value }
                    .thenBy { it.id },
            )
            ?: return DashboardNextMatchSection.NoneScheduled(
                "Nenhum próximo jogo agendado para o seu clube.",
            )
        return DashboardNextMatchSection.Scheduled(
            DashboardNextMatch(
                matchId = next.id,
                competitionId = next.competitionId,
                competitionName = competitionName(next.competitionId),
                stage = next.stage,
                round = next.round,
                date = next.date,
                daysUntil = world.currentDate.daysUntil(next.date),
                home = clubRef(clubBases, next.homeClubId),
                away = clubRef(clubBases, next.awayClubId),
                userIsHome = next.homeClubId == userClubId,
                homeForm = formSection(world, clubBases, next.homeClubId),
                awayForm = formSection(world, clubBases, next.awayClubId),
            ),
        )
    }

    private fun formSection(
        world: SeasonWorldState,
        clubBases: Map<ClubId, ClubBase>,
        clubId: ClubId,
    ): DashboardFormSection {
        val played = world.competitions.values
            .flatMap { it.matches }
            .filter { match ->
                match.isPlayed &&
                    (match.homeClubId == clubId || match.awayClubId == clubId)
            }
            .sortedWith(
                compareBy<ScheduledMatch> { it.date }.thenBy { it.id },
            )
            .takeLast(FORM_MATCHES)
        if (played.isEmpty()) {
            return DashboardFormSection.NoneYet(
                "Nenhum jogo disputado ainda nesta carreira.",
            )
        }
        return DashboardFormSection.Available(
            played.map { match ->
                val outcome = match.outcome
                    ?: error("jogo filtrado como disputado sem resultado")
                val home = match.homeClubId == clubId
                val goalsFor = if (home) outcome.homeGoals else outcome.awayGoals
                val goalsAgainst = if (home) {
                    outcome.awayGoals
                } else {
                    outcome.homeGoals
                }
                DashboardFormEntry(
                    matchId = match.id,
                    competitionId = match.competitionId,
                    competitionName = competitionName(match.competitionId),
                    date = match.date,
                    opponent = clubRef(
                        clubBases,
                        if (home) match.awayClubId else match.homeClubId,
                    ),
                    home = home,
                    goalsFor = goalsFor,
                    goalsAgainst = goalsAgainst,
                    result = when {
                        goalsFor > goalsAgainst -> DashboardFormResult.WIN
                        goalsFor < goalsAgainst -> DashboardFormResult.LOSS
                        else -> DashboardFormResult.DRAW
                    },
                )
            },
        )
    }

    // ---------------------------------------------------------------- tabela

    private fun tableSection(
        world: SeasonWorldState,
        clubBases: Map<ClubId, ClubBase>,
        userClubId: ClubId?,
    ): DashboardTableSection {
        if (userClubId == null) {
            return DashboardTableSection.Unavailable(
                "Você está sem clube no momento: nenhuma tabela para mostrar.",
            )
        }
        val competitionId = primaryCompetitionOf(world, userClubId)
            ?: return DashboardTableSection.Unavailable(
                "Seu clube não está em nenhuma competição em andamento.",
            )
        val state = world.competitions[competitionId]
            ?: return DashboardTableSection.Unavailable(
                "A competição do seu clube ainda não foi agendada.",
            )
        if (CompetitionDefinitions.byId(competitionId) == null) {
            return DashboardTableSection.Unavailable(
                "Competição do seu clube desconhecida neste pacote.",
            )
        }
        if (userClubId !in state.clubIds) {
            return DashboardTableSection.Unavailable(
                "Seu clube não está na edição atual da competição.",
            )
        }
        val rows = SeasonProgression.standingsOf(state).map { row ->
            DashboardTableRow(
                position = row.position,
                club = clubRef(clubBases, row.clubId),
                played = row.played,
                won = row.won,
                drawn = row.drawn,
                lost = row.lost,
                goalsFor = row.goalsFor,
                goalsAgainst = row.goalsAgainst,
                goalDifference = row.goalDifference,
                points = row.points,
                isUserClub = row.clubId == userClubId,
            )
        }
        val userPosition = rows.firstOrNull { it.isUserClub }?.position
            ?: return DashboardTableSection.Unavailable(
                "Seu clube não aparece na tabela da competição.",
            )
        return DashboardTableSection.Available(
            competitionId = competitionId,
            competitionName = competitionName(competitionId),
            seasonYear = state.seasonYear,
            rows = rows,
            userPosition = userPosition,
        )
    }

    /**
     * Competição principal do clube: a liga dele; sem liga (clube só de
     * Estadual, mundo migrado), o Estadual; por fim qualquer competição em
     * andamento com o clube. Desempate determinístico pelo ID.
     */
    private fun primaryCompetitionOf(
        world: SeasonWorldState,
        clubId: ClubId,
    ): CompetitionId? {
        fun firstContaining(
            memberships: Map<CompetitionId, List<ClubId>>,
        ): CompetitionId? = memberships.entries
            .filter { clubId in it.value }
            .minByOrNull { it.key.value }
            ?.key
        return firstContaining(world.leagueMemberships)
            ?: firstContaining(world.estadualMemberships)
            ?: world.competitions.values
                .filter { clubId in it.clubIds }
                .minByOrNull { it.competitionId.value }
                ?.competitionId
    }

    // ----------------------------------------------------------------- caixa

    private fun inboxSection(
        world: SeasonWorldState,
        messageLimit: Int,
    ): DashboardInboxSection {
        val inbox = world.career.management.inbox
        if (inbox.messages.isEmpty()) {
            return DashboardInboxSection.Empty(
                "Caixa de entrada vazia: nenhuma mensagem ainda.",
            )
        }
        val highlights = inbox.messages
            .sortedWith(
                compareByDescending<InboxMessage> {
                    it.hasPendingDecision
                }.thenByDescending { !it.read }
                    .thenByDescending { it.priority.rank }
                    .thenByDescending { it.createdEpochDay }
                    .thenBy { it.sourceKey },
            )
            .take(messageLimit)
            .map { message ->
                DashboardInboxHighlight(
                    sourceKey = message.sourceKey,
                    sourceKind = message.sourceKind,
                    title = message.title,
                    body = message.body,
                    priority = message.priority,
                    read = message.read,
                    createdDate = GameDate.fromEpochDay(message.createdEpochDay),
                    expiresDate = GameDate.fromEpochDay(message.expiresEpochDay),
                    clubId = message.clubId,
                    playerId = message.playerId,
                    competitionId = message.competitionId,
                    amountEur = message.amountEur,
                    pendingDecisionKind = message.decision
                        ?.takeIf { it.isPending }
                        ?.kind,
                    decisionExpiresDate = message.decision
                        ?.takeIf { it.isPending }
                        ?.let { GameDate.fromEpochDay(it.expiresEpochDay) },
                )
            }
        return DashboardInboxSection.Available(
            unreadCount = inbox.unreadCount,
            pendingDecisionCount = inbox.pendingDecisionCount,
            urgentUnreadCount = inbox.messages.count {
                !it.read && it.priority == MessagePriority.URGENT
            },
            highlights = highlights,
        )
    }

    // ---------------------------------------------------------------- mercado

    private fun marketSection(
        world: SeasonWorldState,
        clubBases: Map<ClubId, ClubBase>,
        playerBases: Map<PlayerId, PlayerBase>,
        marketLimit: Int,
    ): DashboardMarketSection {
        val history = world.career.market.history
        if (history.isEmpty()) {
            return DashboardMarketSection.Empty(
                "Nenhuma movimentação de mercado ainda.",
            )
        }
        val userClubId = world.career.currentClubId
        // Mais recente primeiro; no mesmo dia, o registro posterior no
        // histórico é o mais recente (ordem de execução do mercado).
        val recent = history.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<TransferRecord>> {
                    it.value.epochDay
                }.thenByDescending { it.index },
            )
            .take(marketLimit)
            .map { (_, record) ->
                DashboardMarketMovement(
                    date = GameDate.fromEpochDay(record.epochDay),
                    kind = record.kind,
                    playerId = record.playerId,
                    playerName = playerBases[record.playerId]?.name
                        ?: world.career.generatedPlayers[record.playerId]?.name,
                    fromClub = record.fromClubId?.let { clubRef(clubBases, it) },
                    toClub = clubRef(clubBases, record.toClubId),
                    feeEur = record.feeEur,
                    weeklyWageEur = record.weeklyWageEur,
                    involvesUserClub = userClubId != null &&
                        (record.fromClubId == userClubId ||
                            record.toClubId == userClubId),
                )
            }
        return DashboardMarketSection.Movements(recent)
    }

    // ----------------------------------------------------------------- apoio

    private fun clubRef(
        clubBases: Map<ClubId, ClubBase>,
        clubId: ClubId,
    ): DashboardClubRef {
        val base = clubBases[clubId]
        return DashboardClubRef(
            clubId = clubId,
            name = base?.name,
            shortName = base?.shortName,
        )
    }

    private fun competitionName(competitionId: CompetitionId): String? =
        CompetitionDefinitions.byId(competitionId)?.name
}
