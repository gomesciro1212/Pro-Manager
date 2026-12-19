package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.presentation.career.DashboardFormSection
import com.kaiser.promanager.core.presentation.readmodel.DetailPanelKind
import com.kaiser.promanager.core.presentation.readmodel.MessageRow
import com.kaiser.promanager.core.presentation.readmodel.ScreenReadModelBuilder
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.tactics.PlayerProfileModel
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/** Ícone de cada destino do drawer (material-icons-extended). */
private fun destinationIcon(destination: ScreenDestination): ImageVector =
    when (destination) {
        ScreenDestination.HOME -> Icons.Filled.Dashboard
        ScreenDestination.CALENDAR -> Icons.Filled.CalendarMonth
        ScreenDestination.TABLE -> Icons.Filled.Leaderboard
        ScreenDestination.MESSAGES -> Icons.Filled.Mail
        ScreenDestination.SQUAD -> Icons.Filled.Groups
        ScreenDestination.TACTICS -> Icons.Filled.SportsSoccer
        ScreenDestination.TRAINING -> Icons.Filled.FitnessCenter
        ScreenDestination.ACADEMY -> Icons.Filled.School
        ScreenDestination.MARKET -> Icons.Filled.Storefront
        ScreenDestination.SCOUTING -> Icons.Filled.TravelExplore
        ScreenDestination.FINANCES -> Icons.Filled.Payments
        ScreenDestination.BOARD -> Icons.Filled.AccountBalance
        ScreenDestination.STAFF -> Icons.Filled.Badge
        ScreenDestination.MANAGER_HISTORY -> Icons.Filled.History
        ScreenDestination.SETTINGS -> Icons.Filled.Settings
        ScreenDestination.EDITOR -> Icons.Filled.Edit
    }

/**
 * Cor primária real do clube no pacote de dados; `null` sem clube, sem
 * clube na base ou com cor zerada (ausência declarada, nunca cor inventada
 * para o tint do fundo). Quem desenha escudo decide o fallback visual.
 */
internal fun clubPrimaryColor(holder: AppHolder, clubId: ClubId?): Color? {
    if (clubId == null) return null
    val argb = holder.dataPackage?.clubs?.get(clubId)?.primaryColorArgb
        ?: return null
    return if (argb == 0) null else Color(argb)
}

/** Tint do clube só quando há cor real; sem cor, fundo liso do tema. */
@Composable
private fun ClubTintOrPlain(
    primary: Color?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    if (primary != null) {
        ClubTintBackground(primary = primary, modifier = modifier, content = content)
    } else {
        Box(modifier = modifier, content = content)
    }
}

/**
 * Shell dentro da carreira: drawer 216dp + conteúdo flexível + detalhe
 * 320dp quando o destino declara [DetailPanelKind]. Destino sem detalhe
 * usa a largura toda; destino com detalhe mantém a coluna (estado vazio
 * honesto sem seleção) para o conteúdo não pular de largura.
 *
 * Camada visual (onda 1 do estudo de reaproveitamento): fundo com tint da
 * cor real do clube, drawer com ícone por destino e todos os badges do
 * modelo, cabeçalho com escudo/clube/treinador, topbar com escudo, clube,
 * data e a ação primária Avançar sempre visível — mesmo comando do holder
 * (`advance`/`advanceTarget`) que antes só aparecia no Painel, sem lógica
 * nova — e transição animada na troca de destino.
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
    val club = holder.dashboard()?.club
    val clubColor = clubPrimaryColor(holder, holder.userClubId)
    val accent = tokens.accent.toComposeColor()
    ClubTintOrPlain(primary = clubColor, modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Drawer
            Column(
                modifier = Modifier
                    .width(PmLayout.drawerWidth)
                    .fillMaxHeight()
                    .background(tokens.surface.toComposeColor().copy(alpha = 0.94f))
                    .padding(12.dp),
            ) {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 12.dp,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (club != null) {
                            CrestSlot(
                                name = club.name ?: club.shortName ?: "Clube",
                                primaryColor = clubColor,
                                size = 44.dp,
                                modifier = Modifier,
                            )
                        } else {
                            InitialsAvatar(world.career.managerName, 44.dp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                club?.name ?: "Sem clube",
                                style = PmType.bodyStrong,
                                color = tokens.textPrimary.toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = tokens.textSecondary.toComposeColor(),
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    world.career.managerName,
                                    style = PmType.meta,
                                    color = tokens.textSecondary.toComposeColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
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
                                style = PmType.meta.copy(letterSpacing = 1.sp),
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
                                            accent.copy(alpha = 0.16f)
                                        } else {
                                            Color.Transparent
                                        },
                                    )
                                    .clickable {
                                        holder.destination = entry.destination
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .height(24.dp)
                                        .background(
                                            if (selected) accent else Color.Transparent,
                                        ),
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    destinationIcon(entry.destination),
                                    contentDescription = null,
                                    tint = if (selected) {
                                        accent
                                    } else {
                                        tokens.textSecondary.toComposeColor()
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(10.dp))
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
                                    overflow = TextOverflow.Ellipsis,
                                )
                                entry.badges.forEach { badge ->
                                    Spacer(Modifier.width(4.dp))
                                    PmBadge(badge)
                                }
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
                    if (club != null) {
                        CrestSlot(
                            name = club.name ?: club.shortName ?: "Clube",
                            primaryColor = clubColor,
                            size = 36.dp,
                            modifier = Modifier,
                        )
                    } else {
                        InitialsAvatar(world.career.managerName, 36.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            holder.destination.labelPt,
                            style = PmType.screenTitle,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            club?.name ?: "Sem clube",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.CalendarMonth,
                            contentDescription = null,
                            tint = tokens.textSecondary.toComposeColor(),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            PtBrFormat.date(world.currentDate),
                            style = PmType.bodyStrong,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                        )
                    }
                    // Ação primária sempre visível, em qualquer destino:
                    // mesmo comando e mesmo rótulo declarando o destino
                    // do avanço que o Painel já usava.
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
                Box(Modifier.weight(1f)) {
                    AnimatedScreen(key = holder.destination.name) {
                        Box(Modifier.fillMaxSize()) {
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
                }
            }
            // Painel de detalhe
            if (holder.destination.detailPanel != DetailPanelKind.NONE) {
                Column(
                    modifier = Modifier
                        .width(PmLayout.detailPanelWidth)
                        .fillMaxHeight()
                        .background(
                            tokens.surfaceElevated.toComposeColor()
                                .copy(alpha = 0.96f),
                        )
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
        SectionHeader(
            title = "Próximo jogo",
            icon = Icons.Filled.SportsSoccer,
            modifier = Modifier,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CrestSlot(
                name = match.home.name ?: match.home.shortName ?: "Clube",
                primaryColor = clubPrimaryColor(holder, match.home.clubId),
                size = 40.dp,
                modifier = Modifier,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    "${match.home.name ?: "—"} × ${match.away.name ?: "—"}",
                    style = PmType.bodyStrong,
                    color = LocalTokens.current.textPrimary.toComposeColor(),
                    maxLines = 2,
                )
                val form = match.homeForm
                if (form is DashboardFormSection.Available) {
                    FormDots(
                        results = form.entries.map { it.result.labelPt.first() },
                        modifier = Modifier,
                    )
                }
            }
            CrestSlot(
                name = match.away.name ?: match.away.shortName ?: "Clube",
                primaryColor = clubPrimaryColor(holder, match.away.clubId),
                size = 40.dp,
                modifier = Modifier,
            )
        }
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
        SectionHeader(
            title = "Negociações",
            icon = Icons.Filled.Storefront,
            modifier = Modifier,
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
        SectionHeader(
            title = "Objetivos",
            icon = Icons.Filled.Flag,
            modifier = Modifier,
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
        SectionHeader(
            title = "Comissão técnica",
            icon = Icons.Filled.Badge,
            modifier = Modifier,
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
