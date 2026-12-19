package com.kaiser.promanager.core.presentation.readmodel

import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.BoardPressureLevel
import com.kaiser.promanager.core.model.JobOfferStatus
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.season.SeasonWorldState

/**
 * Navegação horizontal como dado (documento-mestre, seção 4): drawer
 * lateral agrupado + painel de detalhe. Nenhum badge é inventado: cada
 * contador deriva de estado real do mundo e some quando a contagem é zero.
 */

enum class DrawerGroup(val labelPt: String) {
    DAILY("Dia a dia"),
    TEAM("Equipe"),
    MARKET("Mercado"),
    CLUB("Clube"),
}

/** O que o painel de detalhe à direita mostra para o destino. */
enum class DetailPanelKind {
    NONE,
    PLAYER_PROFILE,
    MATCH,
    MESSAGE,
    NEGOTIATION,
    OBJECTIVE,
    STAFF_MEMBER,
}

enum class ScreenDestination(
    val group: DrawerGroup,
    val labelPt: String,
    val detailPanel: DetailPanelKind,
) {
    HOME(DrawerGroup.DAILY, "Painel", DetailPanelKind.NONE),
    CALENDAR(DrawerGroup.DAILY, "Calendário", DetailPanelKind.MATCH),
    TABLE(DrawerGroup.DAILY, "Tabela", DetailPanelKind.NONE),
    MESSAGES(DrawerGroup.DAILY, "Mensagens", DetailPanelKind.MESSAGE),
    SQUAD(DrawerGroup.TEAM, "Elenco", DetailPanelKind.PLAYER_PROFILE),
    TACTICS(DrawerGroup.TEAM, "Táticas", DetailPanelKind.PLAYER_PROFILE),
    TRAINING(DrawerGroup.TEAM, "Treino", DetailPanelKind.PLAYER_PROFILE),
    ACADEMY(DrawerGroup.TEAM, "Base sub-20", DetailPanelKind.PLAYER_PROFILE),
    MARKET(DrawerGroup.MARKET, "Mercado", DetailPanelKind.NEGOTIATION),
    SCOUTING(DrawerGroup.MARKET, "Olheiros", DetailPanelKind.PLAYER_PROFILE),
    FINANCES(DrawerGroup.CLUB, "Finanças", DetailPanelKind.NONE),
    BOARD(DrawerGroup.CLUB, "Diretoria", DetailPanelKind.OBJECTIVE),
    STAFF(DrawerGroup.CLUB, "Comissão técnica", DetailPanelKind.STAFF_MEMBER),
    MANAGER_HISTORY(DrawerGroup.CLUB, "Carreira", DetailPanelKind.NONE),
    SETTINGS(DrawerGroup.CLUB, "Configurações", DetailPanelKind.NONE),
    EDITOR(DrawerGroup.CLUB, "Editor", DetailPanelKind.PLAYER_PROFILE),
}

enum class BadgeKind(val labelPt: String) {
    URGENT_MESSAGE("Mensagem urgente não lida"),
    PENDING_DECISION("Decisão esperando resposta"),
    EXPIRING_JOB_OFFER("Proposta de emprego expirando"),
    EXPIRING_NEGOTIATION("Negociação expirando"),
    INJURED_PLAYER("Jogador lesionado"),
    OBJECTIVE_AT_RISK("Objetivo em risco"),
}

enum class BadgeSeverity { INFO, WARNING, URGENT }

data class NavigationBadge(
    val kind: BadgeKind,
    val count: Int,
    val severity: BadgeSeverity,
) {
    init {
        require(count >= 1) { "NavigationBadge: badge com contagem $count não existe" }
    }

    val labelPt: String get() = kind.labelPt
}

data class DrawerEntry(
    val destination: ScreenDestination,
    val badges: List<NavigationBadge> = emptyList(),
) {
    val labelPt: String get() = destination.labelPt
    val detailPanel: DetailPanelKind get() = destination.detailPanel
    val totalBadgeCount: Int get() = badges.sumOf { it.count }
}

data class DrawerSection(
    val group: DrawerGroup,
    val entries: List<DrawerEntry>,
) {
    val labelPt: String get() = group.labelPt
}

/**
 * Estado de navegação pronto para a UI: destino inicial é sempre o painel,
 * seleção corrente e painel de detalhe do destino selecionado.
 */
data class NavigationState(
    val initialDestination: ScreenDestination = ScreenDestination.HOME,
    val selected: ScreenDestination = ScreenDestination.HOME,
    val sections: List<DrawerSection>,
) {
    val detailPanel: DetailPanelKind get() = selected.detailPanel

    fun badgesFor(destination: ScreenDestination): List<NavigationBadge> =
        sections.flatMap { it.entries }
            .firstOrNull { it.destination == destination }
            ?.badges
            ?: emptyList()

    fun select(destination: ScreenDestination): NavigationState =
        copy(selected = destination)
}

object NavigationModel {

    /** Proposta pendente expirando em até uma semana vira badge. */
    const val JOB_OFFER_EXPIRY_WINDOW_DAYS: Long = 7L

    /** Negociação ativa expirando em até três dias vira badge. */
    const val NEGOTIATION_EXPIRY_WINDOW_DAYS: Long = 3L

    /** Objetivo em andamento com prazo em até um mês está em risco. */
    const val OBJECTIVE_RISK_WINDOW_DAYS: Long = 30L

    fun from(
        world: SeasonWorldState,
        selected: ScreenDestination = ScreenDestination.HOME,
    ): NavigationState {
        val badges = badgesByDestination(world)
        val sections = DrawerGroup.values().toList().map { group ->
            DrawerSection(
                group = group,
                entries = ScreenDestination.values().toList()
                    .filter { it.group == group }
                    .map { destination ->
                        DrawerEntry(
                            destination = destination,
                            badges = badges[destination] ?: emptyList(),
                        )
                    },
            )
        }
        return NavigationState(selected = selected, sections = sections)
    }

    private fun badgesByDestination(
        world: SeasonWorldState,
    ): Map<ScreenDestination, List<NavigationBadge>> {
        val career = world.career
        val today = world.currentDate.epochDay
        val result = mutableMapOf<ScreenDestination, MutableList<NavigationBadge>>()

        fun add(destination: ScreenDestination, badge: NavigationBadge?) {
            if (badge != null) {
                result.getOrPut(destination) { mutableListOf() } += badge
            }
        }

        fun badge(
            kind: BadgeKind,
            count: Int,
            severity: BadgeSeverity,
        ): NavigationBadge? =
            if (count >= 1) NavigationBadge(kind, count, severity) else null

        val inbox = career.management.inbox
        add(
            ScreenDestination.MESSAGES,
            badge(
                BadgeKind.URGENT_MESSAGE,
                inbox.messages.count {
                    !it.read && it.priority == MessagePriority.URGENT
                },
                BadgeSeverity.URGENT,
            ),
        )
        add(
            ScreenDestination.MESSAGES,
            badge(
                BadgeKind.PENDING_DECISION,
                inbox.pendingDecisionCount,
                BadgeSeverity.WARNING,
            ),
        )

        val expiringOffers = career.management.managerMarket?.userOffers
            ?.count { offer ->
                offer.status == JobOfferStatus.PENDING &&
                    offer.expiresEpochDay - today in 0..JOB_OFFER_EXPIRY_WINDOW_DAYS
            }
            ?: 0
        add(
            ScreenDestination.MANAGER_HISTORY,
            badge(
                BadgeKind.EXPIRING_JOB_OFFER,
                expiringOffers,
                BadgeSeverity.WARNING,
            ),
        )

        val userClubId = career.currentClubId
        if (userClubId != null) {
            val expiringNegotiations = career.market.negotiations.count {
                it.status.isActive &&
                    (it.buyerClubId == userClubId ||
                        it.sellerClubId == userClubId) &&
                    it.expiresEpochDay - today in
                    0..NEGOTIATION_EXPIRY_WINDOW_DAYS
            }
            add(
                ScreenDestination.MARKET,
                badge(
                    BadgeKind.EXPIRING_NEGOTIATION,
                    expiringNegotiations,
                    BadgeSeverity.WARNING,
                ),
            )

            val injured = career.players.values.count {
                it.clubId == userClubId && it.injury != null
            }
            add(
                ScreenDestination.SQUAD,
                badge(BadgeKind.INJURED_PLAYER, injured, BadgeSeverity.INFO),
            )

            val board = career.management.boards[userClubId]
            if (board != null) {
                val atRisk = board.objectives.count { objective ->
                    objective.status == BoardObjectiveStatus.IN_PROGRESS &&
                        objective.deadlineEpochDay - today in
                        0..OBJECTIVE_RISK_WINDOW_DAYS
                }
                val pressureCount =
                    if (board.pressure.level != BoardPressureLevel.STABLE) 1 else 0
                add(
                    ScreenDestination.BOARD,
                    badge(
                        BadgeKind.OBJECTIVE_AT_RISK,
                        maxOf(atRisk, pressureCount),
                        if (board.pressure.level ==
                            BoardPressureLevel.DISMISSAL_RECOMMENDED
                        ) {
                            BadgeSeverity.URGENT
                        } else {
                            BadgeSeverity.WARNING
                        },
                    ),
                )
            }
        }
        return result
    }
}
