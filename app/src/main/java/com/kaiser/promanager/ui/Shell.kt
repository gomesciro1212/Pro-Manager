package com.kaiser.promanager.ui

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MenuOpen
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.presentation.career.DashboardInboxSection
import com.kaiser.promanager.core.presentation.career.DashboardNextMatchSection
import com.kaiser.promanager.core.presentation.readmodel.NavigationState
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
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
 * Chip da barra superior do antigo (`TopCareerIdentityRow`): contexto
 * real clicável (data, caixa de entrada, próximo jogo) em 36dp, sem
 * roubar altura do conteúdo. Sem [onClick], é só leitura.
 */
@Composable
private fun TopBarChip(
    icon: ImageVector,
    label: String,
    description: String,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(999.dp)
    var chipModifier = Modifier
        .heightIn(min = 36.dp)
        .clip(shape)
        .background(tokens.surface.toComposeColor())
        .border(1.dp, tokens.border.toComposeColor(), shape)
    if (onClick != null) {
        chipModifier = chipModifier.clickable(
            role = Role.Button,
            onClick = onClick,
        )
    }
    Row(
        modifier = chipModifier
            .semantics { contentDescription = description }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.accent.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
        Text(
            label,
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Shell dentro da carreira com drawer que abre e fecha (item 10 do
 * relatório): aberto, o menu lateral completo de 216dp; fechado, um
 * trilho de ícones de 68dp com badges — em ambos os estados o conteúdo
 * reflui e cada tela se adapta à largura disponível. O botão Menu na
 * barra superior alterna; escolher um destino com o drawer aberto
 * volta ao trilho, devolvendo a largura à tela. Sem painel de detalhe
 * lateral (pedido do Kaiser ao ver o Mercado): o conteúdo ocupa toda a
 * largura ao lado do drawer e cada tela mostra o seu detalhe dentro
 * dela — perfil completo, leitura de mensagem, negociações na aba
 * Propostas, objetivos na Diretoria, papéis vagos na Comissão.
 */
@Composable
fun CareerShell(holder: AppHolder) {
    val tokens = LocalTokens.current
    val navigation = holder.navigation()
    val world = holder.world
    if (navigation == null || world == null) {
        Box(
            modifier = Modifier.fillMaxSize().padding(PmLayout.edgeInset),
            contentAlignment = Alignment.Center,
        ) {
            GlassSurface(contentPadding = 16.dp) {
                SectionHeader(
                    title = "Nenhuma carreira aberta",
                    icon = Icons.Filled.SportsSoccer,
                )
                Text(
                    "Abra ou crie uma carreira no menu inicial " +
                        "para entrar no clube.",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        }
        return
    }
    holder.fullProfilePlayerId?.let { playerId ->
        FullPlayerProfileScreen(holder, playerId)
        return
    }
    var drawerOpen by remember { mutableStateOf(false) }
    var showExitSheet by remember { mutableStateOf(false) }
    val drawerWidth by animateDpAsState(
        targetValue = if (drawerOpen) PmLayout.drawerWidth else 68.dp,
        animationSpec = tween(240),
        label = "careerDrawerWidth",
    )
    val dashboard = holder.dashboard()
    val club = dashboard?.club
    val unreadCount = (dashboard?.inbox as? DashboardInboxSection.Available)
        ?.unreadCount ?: 0
    val pendingDecisions =
        (dashboard?.inbox as? DashboardInboxSection.Available)
            ?.pendingDecisionCount ?: 0
    val nextMatchDays =
        (dashboard?.nextMatch as? DashboardNextMatchSection.Scheduled)
            ?.match?.daysUntil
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
                pendingCount = navigation.sections
                    .sumOf { section ->
                        section.entries.sumOf { it.totalBadgeCount }
                    },
                onExitCareer = { showExitSheet = true },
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
                    .padding(horizontal = PmLayout.edgeInset, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PmLayout.topBarHeight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                            .padding(horizontal = 10.dp, vertical = 8.dp),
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
                        // Só o ícone: o rótulo "Menu" roubava largura do
                        // nome do clube/treinador ao lado (truncamento
                        // visto no print); a descrição acessível fica.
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
                            listOfNotNull(
                                club?.name ?: "Sem clube",
                                world.career.managerName
                                    .takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TopBarChip(
                        icon = Icons.Filled.CalendarMonth,
                        label = PtBrFormat.date(world.currentDate),
                        description = "Data atual, abrir calendário",
                        onClick = {
                            holder.destination =
                                ScreenDestination.CALENDAR
                        },
                    )
                    if (unreadCount > 0) {
                        TopBarChip(
                            icon = Icons.Filled.Mail,
                            label = if (pendingDecisions > 0) {
                                "$unreadCount ($pendingDecisions)"
                            } else {
                                unreadCount.toString()
                            },
                            description = "$unreadCount mensagem(ns) " +
                                "não lida(s), abrir mensagens",
                            onClick = {
                                holder.destination =
                                    ScreenDestination.MESSAGES
                            },
                        )
                    }
                    if (nextMatchDays != null) {
                        TopBarChip(
                            icon = Icons.Filled.Event,
                            label = when (nextMatchDays) {
                                0L -> "Hoje"
                                1L -> "Amanhã"
                                else -> "Em ${nextMatchDays}d"
                            },
                            description = "Próximo jogo, abrir calendário",
                            onClick = {
                                holder.destination =
                                    ScreenDestination.CALENDAR
                            },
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
                                ScreenDestination.MESSAGES -> MessagesScreen(holder)
                                ScreenDestination.SQUAD -> SquadScreen(holder)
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
        }
    }
    // Sheet de sair/salvar do antigo: sair deixou de ser toque direto
    // sem confirmação. Os dois caminhos usam os comandos existentes
    // do holder, que gravam o autosave no slot atual antes de sair;
    // falha de gravação continua aparecendo como erro na tela.
    if (showExitSheet) {
        PmSheet(
            onDismiss = { showExitSheet = false },
            title = "Sair da carreira?",
            subtitle = listOfNotNull(
                club?.name ?: "Sem clube",
                world.career.managerName.takeIf { it.isNotBlank() },
                PtBrFormat.date(world.currentDate),
            ).joinToString(" · "),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (club != null) {
                    CrestSlot(
                        name = club.name ?: club.shortName ?: "Clube",
                        primaryColor = clubColor,
                        size = 44.dp,
                    )
                } else {
                    InitialsAvatar(world.career.managerName, 44.dp)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "O salvamento automático grava a carreira " +
                            "no slot atual antes de sair. Você pode " +
                            "continuar depois pelo menu ou pelos slots.",
                        style = PmType.body,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                    if (nextMatchDays != null || unreadCount > 0) {
                        Text(
                            listOfNotNull(
                                nextMatchDays?.let { days ->
                                    when (days) {
                                        0L -> "Próximo jogo: hoje"
                                        1L -> "Próximo jogo: amanhã"
                                        else ->
                                            "Próximo jogo em ${days}d"
                                    }
                                },
                                unreadCount.takeIf { it > 0 }?.let {
                                    "$it mensagem(ns) não lida(s)"
                                },
                            ).joinToString(" · "),
                            style = PmType.meta,
                            color = tokens.textSecondary
                                .toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(
                    label = "Salvar e ver carreiras",
                    icon = Icons.Filled.Save,
                    enabled = !holder.isBusy,
                ) {
                    showExitSheet = false
                    holder.openSlotsFromCareer()
                }
                SecondaryButton(
                    label = "Salvar e ir ao menu",
                    icon = Icons.Filled.Home,
                    enabled = !holder.isBusy,
                ) {
                    showExitSheet = false
                    holder.exitToMenu()
                }
                SecondaryButton(
                    label = "Continuar jogando",
                    icon = Icons.Filled.PlayArrow,
                ) { showExitSheet = false }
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
    pendingCount: Int,
    onExitCareer: () -> Unit,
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
                // Clube e treinador legíveis (print: "Nott..." / "M..."):
                // nome do clube pode quebrar em 2 linhas ao lado do
                // escudo e o treinador ganha a largura inteira do card
                // na linha de baixo, também em até 2 linhas.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                        Spacer(Modifier.width(10.dp))
                        Text(
                            clubName ?: "Sem clube",
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (pendingCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Filled.Mail,
                                contentDescription = null,
                                tint = tokens.warning.toComposeColor(),
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                "$pendingCount pendência(s) no menu",
                                style = PmType.meta,
                                color = tokens.warning.toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Person,
                            contentDescription = null,
                            tint = tokens.textSecondary.toComposeColor(),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            managerName,
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                        val sectionBadges = section.entries
                            .sumOf { it.totalBadgeCount }
                        Row(
                            modifier = Modifier.padding(
                                top = 10.dp, bottom = 4.dp, start = 8.dp,
                                end = 8.dp,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                section.labelPt.uppercase(),
                                style = PmType.meta
                                    .copy(letterSpacing = 1.sp),
                                color = tokens.textSecondary
                                    .toComposeColor(),
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (sectionBadges > 0) {
                                Box(
                                    modifier = Modifier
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
                                        sectionBadges.toString(),
                                        style = PmType.meta,
                                        color = tokens.textOnAccent
                                            .toComposeColor(),
                                    )
                                }
                            }
                        }
                    }
                }
                items(
                    section.entries,
                    key = { it.destination.name },
                ) { entry ->
                    val selected = entry.destination == holder.destination
                    val selectedBackground by animateColorAsState(
                        targetValue = if (selected) {
                            accent.copy(alpha = 0.16f)
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(220),
                        label = "drawerSelectedBackground",
                    )
                    if (open) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PmLayout.minTouchTarget)
                                .clip(RoundedCornerShape(8.dp))
                                .background(selectedBackground)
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
                                .background(selectedBackground)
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
        // Indicador de save: o holder grava autosave após cada ação
        // aceita, mas não expõe horário da última gravação — o
        // indicador declara só o que é verdade (ativo, ou o rótulo
        // de ocupação real enquanto um comando roda).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    tokens.success.toComposeColor().copy(alpha = 0.12f),
                )
                .semantics {
                    contentDescription = holder.busyLabel
                        ?: "Salvamento automático ativo"
                }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (open) {
                Arrangement.Start
            } else {
                Arrangement.Center
            },
        ) {
            Icon(
                Icons.Filled.Save,
                contentDescription = null,
                tint = tokens.success.toComposeColor(),
                modifier = Modifier.size(18.dp),
            )
            if (open) {
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        holder.busyLabel ?: "Autosave ativo",
                        style = PmType.body,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (holder.busyLabel == null) {
                        Text(
                            "Grava após cada ação",
                            style = PmType.meta,
                            color = tokens.textSecondary
                                .toComposeColor(),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        // Sair da carreira do antigo (`NavigationSidebar`): abre o
        // sheet de sair/salvar, sem perder a carreira.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = PmLayout.minTouchTarget)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onExitCareer)
                .semantics {
                    contentDescription =
                        "Sair da carreira, abrir opções de salvar"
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
                Icons.Filled.Logout,
                contentDescription = null,
                tint = tokens.textSecondary.toComposeColor(),
                modifier = Modifier.size(20.dp),
            )
            if (open) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "Sair da carreira",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
