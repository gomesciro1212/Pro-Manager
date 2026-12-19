package com.kaiser.promanager.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MenuOpen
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.presentation.readmodel.DetailPanelKind
import com.kaiser.promanager.core.presentation.readmodel.MessageRow
import com.kaiser.promanager.core.presentation.readmodel.NavigationState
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
        // Item 25: o destino Carreira virou Treinador.
        ScreenDestination.MANAGER_HISTORY -> Icons.Filled.Person
        ScreenDestination.SETTINGS -> Icons.Filled.Settings
        ScreenDestination.EDITOR -> Icons.Filled.Edit
    }

/**
 * Rótulo exibido do destino (item 25): o núcleo ainda chama o destino
 * de Carreira; na UI ele é Treinador, com ícone de pessoa. Os demais
 * destinos usam o rótulo do modelo de navegação.
 */
private fun destinationLabelPm(
    destination: ScreenDestination,
    fallback: String,
): String = if (destination == ScreenDestination.MANAGER_HISTORY) {
    "Treinador"
} else {
    fallback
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
 * Shell dentro da carreira com drawer que abre e fecha (item 10 do
 * relatório): aberto, o menu lateral completo de 216dp; fechado, um
 * trilho de ícones de 68dp com badges — em ambos os estados o conteúdo
 * reflui e cada tela se adapta à largura disponível. O botão Menu na
 * barra superior alterna; escolher um destino com o drawer aberto
 * volta ao trilho, devolvendo a largura à tela. Detalhe de 320dp
 * quando o destino declara [DetailPanelKind], exceto no Calendário:
 * o próximo jogo só aparece sob demanda em tela cheia (item 13).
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
    var drawerOpen by remember { mutableStateOf(false) }
    val drawerWidth by animateDpAsState(
        targetValue = if (drawerOpen) PmLayout.drawerWidth else 68.dp,
        animationSpec = tween(240),
        label = "careerDrawerWidth",
    )
    val club = holder.dashboard()?.club
    val clubColor = clubPrimaryColor(holder, holder.userClubId)
    ClubTintOrPlain(primary = clubColor, modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
            CareerDrawerPm(
                holder = holder,
                navigation = navigation,
                open = drawerOpen,
                width = drawerWidth,
                clubName = club?.name,
                clubShortName = club?.shortName,
                clubColor = clubColor,
                managerName = world.career.managerName,
                onToggle = { drawerOpen = !drawerOpen },
                onSelect = { destination ->
                    holder.destination = destination
                    drawerOpen = false
                },
            )
            // Conteúdo: reflui conforme o drawer abre/fecha.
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
                    Row(
                        modifier = Modifier
                            .heightIn(min = PmLayout.minTouchTarget)
                            .clip(RoundedCornerShape(10.dp))
                            .background(tokens.surface.toComposeColor())
                            .border(
                                1.dp,
                                tokens.border.toComposeColor(),
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { drawerOpen = !drawerOpen }
                            .semantics {
                                contentDescription = if (drawerOpen) {
                                    "Fechar menu lateral"
                                } else {
                                    "Abrir menu lateral"
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            if (drawerOpen) {
                                Icons.Filled.MenuOpen
                            } else {
                                Icons.Filled.Menu
                            },
                            contentDescription = null,
                            tint = tokens.textPrimary.toComposeColor(),
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            "Menu",
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                    }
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
                            destinationLabelPm(
                                holder.destination,
                                holder.destination.labelPt,
                            ),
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
            // Painel de detalhe. O Calendário fica sem painel: o bloco
            // de próximo jogo roubava largura da agenda (item 13) e
            // agora só abre sob demanda, em tela cheia, dentro dele.
            if (
                holder.destination.detailPanel != DetailPanelKind.NONE &&
                holder.destination != ScreenDestination.CALENDAR
            ) {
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
                        DetailPanelKind.MATCH -> Unit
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

/**
 * Drawer da carreira nos dois estados: aberto mostra clube, treinador,
 * grupos e rótulos com badges; fechado vira trilho de ícones com a
 * contagem de badges sobre o ícone. A largura anima e o conteúdo ao
 * lado reflui — nenhuma tela fica presa à largura antiga.
 */
@Composable
private fun CareerDrawerPm(
    holder: AppHolder,
    navigation: NavigationState,
    open: Boolean,
    width: Dp,
    clubName: String?,
    clubShortName: String?,
    clubColor: Color?,
    managerName: String,
    onToggle: () -> Unit,
    onSelect: (ScreenDestination) -> Unit,
) {
    val tokens = LocalTokens.current
    val accent = tokens.accent.toComposeColor()
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .clip(RectangleShape)
            .background(tokens.surface.toComposeColor().copy(alpha = 0.94f))
            .padding(if (open) 12.dp else 8.dp),
    ) {
        if (open) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 12.dp,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (clubName != null || clubShortName != null) {
                        CrestSlot(
                            name = clubName ?: clubShortName ?: "Clube",
                            primaryColor = clubColor,
                            size = 44.dp,
                            modifier = Modifier,
                        )
                    } else {
                        InitialsAvatar(managerName, 44.dp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            clubName ?: "Sem clube",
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
                                managerName,
                                style = PmType.meta,
                                color = tokens.textSecondary.toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        } else {
            Box(
                Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (clubName != null || clubShortName != null) {
                    CrestSlot(
                        name = clubName ?: clubShortName ?: "Clube",
                        primaryColor = clubColor,
                        size = 40.dp,
                        modifier = Modifier,
                    )
                } else {
                    InitialsAvatar(managerName, 40.dp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            navigation.sections.forEach { section ->
                if (open) {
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
                }
                items(
                    section.entries,
                    key = { it.destination.name },
                ) { entry ->
                    val selected = entry.destination == holder.destination
                    if (open) {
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
                                .clickable { onSelect(entry.destination) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .height(24.dp)
                                    .background(
                                        if (selected) {
                                            accent
                                        } else {
                                            Color.Transparent
                                        },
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
                                destinationLabelPm(
                                    entry.destination,
                                    entry.labelPt,
                                ),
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
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PmLayout.minTouchTarget)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) {
                                        accent.copy(alpha = 0.16f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .clickable { onSelect(entry.destination) }
                                .semantics {
                                    contentDescription = destinationLabelPm(
                                        entry.destination,
                                        entry.labelPt,
                                    ) +
                                        if (entry.totalBadgeCount > 0) {
                                            ", ${entry.totalBadgeCount} " +
                                                "pendência(s)"
                                        } else {
                                            ""
                                        }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                destinationIcon(entry.destination),
                                contentDescription = null,
                                tint = if (selected) {
                                    accent
                                } else {
                                    tokens.textSecondary.toComposeColor()
                                },
                                modifier = Modifier.size(22.dp),
                            )
                            if (entry.totalBadgeCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            tokens.error.toComposeColor(),
                                        )
                                        .padding(
                                            horizontal = 6.dp,
                                            vertical = 1.dp,
                                        ),
                                ) {
                                    Text(
                                        entry.totalBadgeCount.toString(),
                                        style = PmType.meta,
                                        color = tokens.textOnAccent
                                            .toComposeColor(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // Alternância também no rodapé do próprio drawer.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = PmLayout.minTouchTarget)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggle)
                .semantics {
                    contentDescription = if (open) {
                        "Fechar menu lateral"
                    } else {
                        "Abrir menu lateral"
                    }
                }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (open) {
                Arrangement.Start
            } else {
                Arrangement.Center
            },
        ) {
            Icon(
                if (open) {
                    Icons.Filled.ChevronLeft
                } else {
                    Icons.Filled.ChevronRight
                },
                contentDescription = null,
                tint = tokens.textSecondary.toComposeColor(),
                modifier = Modifier.size(20.dp),
            )
            if (open) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "Fechar menu",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        }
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
