package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.presentation.readmodel.DetailPanelKind
import com.kaiser.promanager.core.presentation.readmodel.MessageRow
import com.kaiser.promanager.core.presentation.readmodel.ScreenContent
import com.kaiser.promanager.core.presentation.readmodel.ScreenReadModelBuilder
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.tactics.PlayerProfileModel
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/**
 * Shell dentro da carreira: drawer 216dp + conteúdo flexível + detalhe
 * 320dp quando o destino declara [DetailPanelKind]. Destino sem detalhe
 * usa a largura toda; destino com detalhe mantém a coluna (estado vazio
 * honesto sem seleção) para o conteúdo não pular de largura.
 */
@Composable
fun CareerShell(holder: AppHolder) {
    val tokens = LocalTokens.current
    val navigation = holder.navigation()
    val world = holder.world
    if (navigation == null || world == null) {
        EmptyState("Nenhuma carreira aberta.")
        return
    }
    holder.fullProfilePlayerId?.let { playerId ->
        FullPlayerProfileScreen(holder, playerId)
        return
    }
    var detailMessage by remember(holder.destination) {
        mutableStateOf<MessageRow?>(null)
    }
    var detailProfile by remember(holder.destination) {
        mutableStateOf<PlayerProfileModel?>(null)
    }
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor()),
    ) {
        // Drawer
        Column(
            modifier = Modifier
                .width(PmLayout.drawerWidth)
                .fillMaxHeight()
                .background(tokens.surface.toComposeColor())
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InitialsAvatar(world.career.managerName, PmLayout.minifaceSize)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        world.career.managerName,
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        holder.dashboard()?.club?.name ?: "sem clube",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                navigation.sections.forEach { section ->
                    item(key = "group-" + section.group.name) {
                        Text(
                            section.labelPt.uppercase(),
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            modifier = Modifier.padding(
                                top = 10.dp, bottom = 4.dp, start = 8.dp,
                            ),
                        )
                    }
                    items(
                        section.entries,
                        key = { it.destination.name },
                    ) { entry ->
                        val selected = entry.destination == holder.destination
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PmLayout.minTouchTarget)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selected) {
                                        tokens.surfaceElevated.toComposeColor()
                                    } else {
                                        tokens.surface.toComposeColor()
                                    },
                                )
                                .clickable {
                                    holder.destination = entry.destination
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selected) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .height(24.dp)
                                        .background(tokens.accent.toComposeColor()),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                entry.labelPt,
                                style = if (selected) {
                                    PmType.bodyStrong
                                } else {
                                    PmType.body
                                },
                                color = tokens.textPrimary.toComposeColor(),
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                            )
                            entry.badges.firstOrNull()?.let { PmBadge(it) }
                        }
                    }
                }
            }
        }
        // Conteúdo
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = PmLayout.edgeInset, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PmLayout.topBarHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    holder.destination.labelPt,
                    style = PmType.screenTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    PtBrFormat.date(world.currentDate),
                    style = PmType.bodyStrong,
                    color = tokens.textSecondary.toComposeColor(),
                )
                if (holder.destination == ScreenDestination.HOME) {
                    val target = holder.advanceTarget()
                    PrimaryButton(
                        label = target?.let {
                            if (holder.advanceOpensUserMatch()) {
                                "Avançar e jogar · ${PtBrFormat.date(it)}"
                            } else {
                                "Avançar até ${PtBrFormat.date(it)}"
                            }
                        } ?: "Avançar",
                        enabled = !holder.isBusy,
                        onClick = holder::advance,
                    )
                }
            }
            Box(Modifier.weight(1f)) {
                when (holder.destination) {
                    ScreenDestination.HOME -> HomeScreen(holder)
                    ScreenDestination.CALENDAR -> CalendarScreen(holder)
                    ScreenDestination.TABLE -> TableScreen(holder)
                    ScreenDestination.MESSAGES -> MessagesScreen(holder) { row ->
                        detailMessage = row
                    }
                    ScreenDestination.SQUAD -> SquadScreen(holder) { profile ->
                        detailProfile = profile
                    }
                    ScreenDestination.TACTICS -> TacticsScreen(holder)
                    ScreenDestination.TRAINING -> TrainingScreen(holder)
                    ScreenDestination.ACADEMY -> AcademyScreen(holder)
                    ScreenDestination.MARKET -> MarketScreen(holder)
                    ScreenDestination.SCOUTING -> ScoutingScreen(holder)
                    ScreenDestination.FINANCES -> FinancesScreen(holder)
                    ScreenDestination.BOARD -> BoardScreen(holder)
                    ScreenDestination.STAFF -> StaffScreen(holder)
                    ScreenDestination.MANAGER_HISTORY ->
                        ManagerHistoryScreen(holder)
                    ScreenDestination.SETTINGS -> SettingsScreen(holder)
                    ScreenDestination.EDITOR -> EditorScreen(holder)
                }
            }
        }
        // Painel de detalhe
        if (holder.destination.detailPanel != DetailPanelKind.NONE) {
            Column(
                modifier = Modifier
                    .width(PmLayout.detailPanelWidth)
                    .fillMaxHeight()
                    .background(tokens.surfaceElevated.toComposeColor())
                    .padding(PmLayout.edgeInset),
            ) {
                when (holder.destination.detailPanel) {
                    DetailPanelKind.PLAYER_PROFILE ->
                        PlayerProfileDetail(holder, detailProfile)
                    DetailPanelKind.MESSAGE ->
                        MessageDetail(holder, detailMessage)
                    DetailPanelKind.MATCH -> MatchDetailPanel(holder)
                    DetailPanelKind.NEGOTIATION ->
                        NegotiationDetailPanel(holder)
                    DetailPanelKind.OBJECTIVE -> ObjectiveDetailPanel(holder)
                    DetailPanelKind.STAFF_MEMBER -> StaffDetailPanel(holder)
                    DetailPanelKind.NONE -> Unit
                }
            }
        }
    }
}

/** Detalhe do Calendário: próximo jogo real do Painel. */
@Composable
private fun MatchDetailPanel(holder: AppHolder) {
    val dashboard = holder.dashboard()
    val next = dashboard?.nextMatch as?
        com.kaiser.promanager.core.presentation.career
            .DashboardNextMatchSection.Scheduled
    if (next == null) {
        EmptyState("Nenhum jogo agendado para o seu clube.")
        return
    }
    val match = next.match
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Próximo jogo",
            style = PmType.blockTitle,
            color = LocalTokens.current.textPrimary.toComposeColor(),
        )
        DetailLine("Confronto", "${match.home.name ?: "—"} × ${match.away.name ?: "—"}")
        DetailLine("Competição", match.competitionName)
        DetailLine("Rodada", match.round.toString())
        DetailLine("Data", PtBrFormat.date(match.date))
        Text(
            "Avançar no Painel abre a partida assistida 2D deste jogo.",
            style = PmType.meta,
            color = LocalTokens.current.textSecondary.toComposeColor(),
        )
    }
}

/** Detalhe do Mercado: negociações abertas e prazo mais curto. */
@Composable
private fun NegotiationDetailPanel(holder: AppHolder) {
    val context = holder.readContext()
    if (context == null) {
        EmptyState("Sem carreira aberta.")
        return
    }
    val screen = remember(context.world) {
        ScreenReadModelBuilder.market(context)
    }
    val rows = screen.negotiations.valueOrNull()
        .orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Negociações",
            style = PmType.blockTitle,
            color = LocalTokens.current.textPrimary.toComposeColor(),
        )
        if (rows.isEmpty()) {
            EmptyState(
                "Nenhuma negociação ativa. Faça uma proposta na busca " +
                    "ao lado.",
            )
        } else {
            DetailLine("Ativas", rows.size.toString())
            rows.minByOrNull { it.daysToExpiry }?.let { nearest ->
                DetailLine(
                    "Prazo mais curto",
                    "${nearest.playerName ?: "Jogador"} · " +
                        "${nearest.daysToExpiry} dia(s)",
                )
            }
            Text(
                "Aceitar, contrapropor, recusar e retirar ficam em cada " +
                    "negociação, na lista ao lado.",
                style = PmType.meta,
                color = LocalTokens.current.textSecondary.toComposeColor(),
            )
        }
    }
}

/** Detalhe da Diretoria: objetivos em risco e pressão. */
@Composable
private fun ObjectiveDetailPanel(holder: AppHolder) {
    val context = holder.readContext()
    if (context == null) {
        EmptyState("Sem carreira aberta.")
        return
    }
    val screen = remember(context.world) {
        ScreenReadModelBuilder.board(context)
    }
    val board = screen.board.valueOrNull()
    if (board == null) {
        EmptyState("Diretoria ainda não inicializada nesta carreira.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Objetivos",
            style = PmType.blockTitle,
            color = LocalTokens.current.textPrimary.toComposeColor(),
        )
        DetailLine("Confiança", board.confidence.toString())
        DetailLine("Pressão", board.pressureLevel.toString())
        val atRisk = board.objectives.filter { it.atRisk }
        if (atRisk.isEmpty()) {
            EmptyState("Nenhum objetivo em risco no momento.")
        } else {
            atRisk.forEach { objective ->
                DetailLine(
                    objective.title,
                    "prazo ${PtBrFormat.date(objective.deadlineDate)}",
                )
            }
        }
    }
}

/** Detalhe da Comissão: papéis vagos e custo total. */
@Composable
private fun StaffDetailPanel(holder: AppHolder) {
    val context = holder.readContext()
    if (context == null) {
        EmptyState("Sem carreira aberta.")
        return
    }
    val screen = remember(context.world) {
        ScreenReadModelBuilder.staff(context)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Comissão técnica",
            style = PmType.blockTitle,
            color = LocalTokens.current.textPrimary.toComposeColor(),
        )
        DetailLine("Custo semanal", eur(screen.totalWeeklyWageEur))
        if (screen.vacantRoles.isEmpty()) {
            EmptyState("Todos os papéis ocupados.")
        } else {
            screen.vacantRoles.forEach { role ->
                DetailLine(staffRolePt(role), "vago")
            }
            Text(
                "Contratar fica no card de custo, na lista ao lado.",
                style = PmType.meta,
                color = LocalTokens.current.textSecondary.toComposeColor(),
            )
        }
    }
}
