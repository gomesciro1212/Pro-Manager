package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.presentation.career.DashboardFormSection
import com.kaiser.promanager.core.presentation.career.DashboardInboxHighlight
import com.kaiser.promanager.core.presentation.career.DashboardInboxSection
import com.kaiser.promanager.core.presentation.career.DashboardMarketSection
import com.kaiser.promanager.core.presentation.career.DashboardNextMatchSection
import com.kaiser.promanager.core.presentation.career.DashboardTableSection
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.tactics.PlayerProfileModel
import com.kaiser.promanager.core.tactics.TacticsReadModel
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/** Ícone do alerta pela fonte real da mensagem no núcleo. */
private fun alertIcon(highlight: DashboardInboxHighlight): ImageVector =
    when (highlight.sourceKind) {
        MessageSourceKind.MATCH -> Icons.Filled.SportsSoccer
        MessageSourceKind.MARKET -> Icons.Filled.Storefront
        MessageSourceKind.BOARD -> Icons.Filled.AccountBalance
        MessageSourceKind.ACADEMY -> Icons.Filled.School
        MessageSourceKind.INJURY -> Icons.Filled.Healing
        MessageSourceKind.FINANCE -> Icons.Filled.Payments
        MessageSourceKind.EMPLOYMENT -> Icons.Filled.Work
        MessageSourceKind.DECISION -> Icons.Filled.Gavel
    }

/**
 * Painel rebalanceado (item 11 do relatório): o Próximo jogo continua
 * sendo a âncora em vidro, mas compacto — uma linha de cabeçalho e os
 * dois clubes lado a lado com escudo, nome e forma — e os outros três
 * blocos aprovados (tabela resumida, mensagens/alertas e mercado)
 * dividem a altura restante em três colunas, sem achatamento. Seção
 * ausente declara o motivo vindo do modelo.
 */
@Composable
fun HomeScreen(holder: AppHolder) {
    val tokens = LocalTokens.current
    val dashboard = holder.dashboard()
    if (dashboard == null) {
        EmptyState("Nenhuma carreira aberta.")
        return
    }
    val accent = tokens.accent.toComposeColor()
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(PmLayout.blockGap),
    ) {
        // 1. Próximo jogo (âncora compacta)
        when (val section = dashboard.nextMatch) {
            is DashboardNextMatchSection.NoneScheduled ->
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PmLayout.cardPadding,
                ) {
                    SectionHeader(
                        title = "Próximo jogo",
                        icon = Icons.Filled.SportsSoccer,
                        modifier = Modifier,
                    )
                    EmptyState(section.message)
                }
            is DashboardNextMatchSection.Scheduled -> {
                val match = section.match
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(PmLayout.cardRadius))
                        .clickable {
                            holder.destination = ScreenDestination.CALENDAR
                        },
                    contentPadding = PmLayout.cardPadding,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Filled.SportsSoccer,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            "Próximo jogo",
                            style = PmType.blockTitle,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        Text(
                            listOfNotNull(
                                match.competitionName,
                                "rodada ${match.round}",
                                PtBrFormat.date(match.date),
                            ).joinToString(" · "),
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            when (match.daysUntil) {
                                0L -> "hoje"
                                1L -> "amanhã"
                                else -> "em ${match.daysUntil} dias"
                            },
                            style = PmType.bodyStrong,
                            color = accent,
                            maxLines = 1,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ClubSide(
                            name = match.home.name,
                            primaryColor = clubPrimaryColor(holder, match.home.clubId),
                            form = match.homeForm,
                            isUserClub = match.userIsHome,
                            alignEnd = true,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "×",
                            style = PmType.display,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        ClubSide(
                            name = match.away.name,
                            primaryColor = clubPrimaryColor(holder, match.away.clubId),
                            form = match.awayForm,
                            isUserClub = !match.userIsHome,
                            alignEnd = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(PmLayout.blockGap),
        ) {
            // 2. Tabela resumida em volta da posição do usuário
            PmCard(
                modifier = Modifier.weight(1.1f).fillMaxSize(),
                onClick = { holder.destination = ScreenDestination.TABLE },
            ) {
                SectionHeader(
                    title = "Tabela",
                    icon = Icons.Filled.Leaderboard,
                    modifier = Modifier,
                )
                when (val section = dashboard.table) {
                    is DashboardTableSection.Unavailable ->
                        EmptyState(section.message)
                    is DashboardTableSection.Available -> {
                        Text(
                            listOfNotNull(
                                section.competitionName,
                                "você em ${section.userPosition}º",
                            ).joinToString(" · "),
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val leaderPoints = section.rows.maxOfOrNull { it.points }
                            ?: 0
                        val userRow = section.rows.firstOrNull { it.isUserClub }
                        if (userRow != null && leaderPoints > 0) {
                            GaugeBar(
                                label = "Pontos em relação ao líder",
                                fraction = (userRow.points.toFloat() /
                                    leaderPoints).coerceIn(0f, 1f),
                                valueLabel = "${userRow.points}/$leaderPoints pts",
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        val window = section.rows.filter {
                            kotlin.math.abs(it.position - section.userPosition) <= 2
                        }
                        window.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    "${row.position}.",
                                    style = PmType.tableNumber,
                                    color = tokens.textSecondary.toComposeColor(),
                                    modifier = Modifier.width(28.dp),
                                )
                                CrestSlot(
                                    name = row.club.name
                                        ?: row.club.shortName ?: "Clube",
                                    primaryColor = clubPrimaryColor(holder, row.club.clubId),
                                    size = 20.dp,
                                    modifier = Modifier,
                                )
                                Text(
                                    row.club.name ?: "—",
                                    style = if (row.isUserClub) {
                                        PmType.bodyStrong
                                    } else {
                                        PmType.body
                                    },
                                    color = if (row.isUserClub) {
                                        accent
                                    } else {
                                        tokens.textPrimary.toComposeColor()
                                    },
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${row.points} pts",
                                    style = PmType.tableNumber,
                                    color = tokens.textSecondary.toComposeColor(),
                                )
                            }
                        }
                    }
                }
            }
            // 3. Mensagens e alertas, decisões primeiro
            PmCard(
                modifier = Modifier.weight(1f).fillMaxSize(),
                onClick = { holder.destination = ScreenDestination.MESSAGES },
            ) {
                SectionHeader(
                    title = "Mensagens",
                    icon = Icons.Filled.Mail,
                    modifier = Modifier,
                )
                when (val section = dashboard.inbox) {
                    is DashboardInboxSection.Empty ->
                        EmptyState(section.message)
                    is DashboardInboxSection.Available -> {
                        Text(
                            "${section.unreadCount} não lida(s) · " +
                                "${section.pendingDecisionCount} decisão(ões) " +
                                "pendente(s)" +
                                if (section.urgentUnreadCount > 0) {
                                    " · ${section.urgentUnreadCount} urgente(s)"
                                } else {
                                    ""
                                },
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        section.highlights.take(4).forEach { highlight ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    alertIcon(highlight),
                                    contentDescription = null,
                                    tint = when {
                                        highlight.pendingDecisionKind != null ->
                                            accent
                                        highlight.priority ==
                                            MessagePriority.URGENT ->
                                            tokens.error.toComposeColor()
                                        highlight.priority ==
                                            MessagePriority.HIGH ->
                                            tokens.warning.toComposeColor()
                                        else ->
                                            tokens.textSecondary
                                                .toComposeColor()
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        highlight.title,
                                        style = PmType.bodyStrong,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (highlight.pendingDecisionKind != null) {
                                            "Decisão pendente"
                                        } else {
                                            PtBrFormat.date(highlight.createdDate)
                                        },
                                        style = PmType.meta,
                                        color = if (
                                            highlight.pendingDecisionKind != null
                                        ) {
                                            accent
                                        } else {
                                            tokens.textSecondary.toComposeColor()
                                        },
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // 4. Card simples de movimentações do mercado
            PmCard(
                modifier = Modifier.weight(1f).fillMaxSize(),
                onClick = { holder.destination = ScreenDestination.MARKET },
            ) {
                SectionHeader(
                    title = "Mercado",
                    icon = Icons.Filled.Storefront,
                    modifier = Modifier,
                )
                when (val section = dashboard.market) {
                    is DashboardMarketSection.Empty ->
                        EmptyState(section.message)
                    is DashboardMarketSection.Movements ->
                        section.entries.take(4).forEach { movement ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Filled.SwapHoriz,
                                    contentDescription = null,
                                    tint = if (movement.involvesUserClub) {
                                        accent
                                    } else {
                                        tokens.textSecondary.toComposeColor()
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        movement.playerName ?: "Jogador",
                                        style = PmType.bodyStrong,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        (movement.fromClub?.name
                                            ?.let { "$it → " } ?: "") +
                                            (movement.toClub.name ?: "—"),
                                        style = PmType.meta,
                                        color = tokens.textSecondary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    eur(movement.feeEur),
                                    style = PmType.tableNumber,
                                    color = if (movement.involvesUserClub) {
                                        accent
                                    } else {
                                        tokens.textSecondary.toComposeColor()
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                }
            }
        }
    }
}

/**
 * Lado do confronto no Painel compacto: escudo ao lado de nome e forma,
 * espelhado para o mandante — mesma informação do hero antigo em cerca
 * de metade da altura.
 */
@Composable
private fun ClubSide(
    name: String?,
    primaryColor: Color?,
    form: DashboardFormSection,
    isUserClub: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!alignEnd) {
            CrestSlot(
                name = name ?: "Clube",
                primaryColor = primaryColor,
                size = 52.dp,
                modifier = Modifier,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = if (alignEnd) {
                Alignment.End
            } else {
                Alignment.Start
            },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                name ?: "Clube sem nome na base",
                style = PmType.blockTitle,
                color = if (isUserClub) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.textPrimary.toComposeColor()
                },
                textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when (form) {
                is DashboardFormSection.NoneYet -> Text(
                    form.message,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    textAlign = if (alignEnd) {
                        TextAlign.End
                    } else {
                        TextAlign.Start
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                is DashboardFormSection.Available -> FormDots(
                    results = form.entries.map { it.result.labelPt.first() },
                    modifier = Modifier,
                )
            }
            if (isUserClub) {
                Text(
                    "seu clube",
                    style = PmType.meta,
                    color = tokens.accent.toComposeColor(),
                    maxLines = 1,
                )
            }
        }
        if (alignEnd) {
            CrestSlot(
                name = name ?: "Clube",
                primaryColor = primaryColor,
                size = 52.dp,
                modifier = Modifier,
            )
        }
    }
}

// ------------------------------------------------------------------ elenco

/** Vista da lista do elenco (Pro Soccer): cada vista troca as colunas. */
private enum class SquadViewPm(val label: String) {
    GENERAL("Geral"),
    FORM("Forma"),
    CONTRACT("Contrato"),
}

private enum class SquadSortPm {
    POSITION, OVERALL, AGE, FORM, MINUTES, RATING, VALUE, WAGE,
}

/** Linha enriquecida do elenco: read model + estado do próprio clube. */
private data class SquadLinePm(
    val row: com.kaiser.promanager.core.tactics.SquadRow,
    val potential: Int?,
    val fatigue: Int?,
    val minutes: Int,
    val goals: Int,
    val assists: Int,
    val ratingText: String,
    val ratingSort: Double,
    val marketValueEur: Long?,
    val contractUntil: Int?,
    val weeklyWageEur: Long?,
    val listed: Boolean,
)

/**
 * Elenco reaproveitado do Pro Soccer (item 16 do relatório): barra com
 * meta por exceção (indisponíveis, contratos acabando), vistas
 * Geral/Forma/Contrato que trocam as colunas, busca, cabeçalho de coluna
 * tocável que ordena, agrupamento por setor na ordem de posição, linha
 * com miniface gerada, chip de posição por setor e selo OVR. O perfil
 * simplificado continua no painel de detalhe do shell.
 */
@Composable
fun SquadScreen(holder: AppHolder, detail: (PlayerProfileModel?) -> Unit) {
    val context = holder.readContext()
    val clubId = holder.userClubId
    if (context == null || clubId == null) {
        EmptyState(
            "Você está sem clube no momento: o elenco volta quando assinar " +
                "com um clube.",
        )
        SideEffect { detail(null) }
        return
    }
    val tokens = LocalTokens.current
    var selectedId by remember(clubId) { mutableStateOf<PlayerId?>(null) }
    var view by remember { mutableStateOf(SquadViewPm.GENERAL) }
    var sort by remember { mutableStateOf(SquadSortPm.POSITION) }
    var query by remember { mutableStateOf("") }
    val model = remember(context.world, selectedId) {
        TacticsReadModel.squadScreen(
            career = context.world.career,
            playerBases = context.playerBases,
            clubBases = context.clubBases,
            clubId = clubId,
            selectedPlayerId = selectedId,
        )
    }
    // Projeção da camada app: contrato/temporada/fadiga do próprio clube
    // (dado exato permitido) sobre as linhas do read model.
    val lines = remember(context.world, model.rows) {
        val career = context.world.career
        model.rows.map { row ->
            val state = career.players[row.playerId]
            val base = context.effectivePlayerBases[row.playerId]
            val stats = state?.stats
            val rating = if (stats != null && stats.ratedAppearances > 0) {
                stats.ratingMilliTotal.toDouble() /
                    stats.ratedAppearances / 1000.0
            } else {
                -1.0
            }
            SquadLinePm(
                row = row,
                potential = state?.currentPotential,
                fatigue = state?.accumulatedFatigue,
                minutes = stats?.minutesPlayed ?: 0,
                goals = stats?.goals ?: 0,
                assists = stats?.assists ?: 0,
                ratingText = if (rating < 0) {
                    "—"
                } else {
                    PtBrFormat.decimal2(rating)
                },
                ratingSort = rating,
                marketValueEur = base?.marketValueEur,
                contractUntil = state?.contract?.untilSeasonYear,
                weeklyWageEur = state?.contract?.weeklyWageEur,
                listed = state?.transferListed == true ||
                    state?.loanListed == true,
            )
        }
    }
    val visible = remember(lines, sort, query) {
        val filtered = lines.filter {
            query.isBlank() ||
                it.row.name.contains(query.trim(), ignoreCase = true)
        }
        when (sort) {
            SquadSortPm.POSITION -> filtered.sortedWith(
                compareBy<SquadLinePm> { it.row.position.line.ordinal }
                    .thenByDescending { it.row.overall },
            )
            SquadSortPm.OVERALL ->
                filtered.sortedByDescending { it.row.overall }
            SquadSortPm.AGE -> filtered.sortedWith(
                compareBy<SquadLinePm> { it.row.age }
                    .thenByDescending { it.row.overall },
            )
            SquadSortPm.FORM -> filtered.sortedByDescending { it.row.form }
            SquadSortPm.MINUTES -> filtered.sortedByDescending { it.minutes }
            SquadSortPm.RATING ->
                filtered.sortedByDescending { it.ratingSort }
            SquadSortPm.VALUE -> filtered.sortedByDescending {
                it.marketValueEur ?: -1L
            }
            SquadSortPm.WAGE -> filtered.sortedByDescending {
                it.weeklyWageEur ?: -1L
            }
        }
    }
    val avgOverall = if (lines.isEmpty()) {
        0
    } else {
        lines.sumOf { it.row.overall } / lines.size
    }
    val unavailable = lines.count { it.row.unavailableReason != null }
    val listed = lines.count { it.listed }
    val seasonYear = context.today.year
    val expiring = lines.count {
        val until = it.contractUntil
        until != null && until <= seasonYear + 1
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(
                    "Elenco · ${lines.size} jogadores · OVR médio $avgOverall",
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val exceptions = listOfNotNull(
                    if (unavailable > 0) {
                        "$unavailable indisponível(is)"
                    } else {
                        null
                    },
                    if (expiring > 0) {
                        "$expiring contrato(s) acabando"
                    } else {
                        null
                    },
                    if (listed > 0) "$listed listado(s)" else null,
                )
                Text(
                    if (exceptions.isEmpty()) {
                        "Nenhuma exceção exigindo ação agora."
                    } else {
                        exceptions.joinToString(" · ")
                    },
                    style = PmType.meta,
                    color = if (exceptions.isEmpty()) {
                        tokens.textSecondary.toComposeColor()
                    } else {
                        tokens.warning.toComposeColor()
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PmTabs(
                labels = SquadViewPm.entries.map { it.label },
                selectedIndex = view.ordinal,
                onSelect = { index ->
                    view = SquadViewPm.entries[index]
                    sort = when (view) {
                        SquadViewPm.GENERAL -> if (
                            sort == SquadSortPm.RATING ||
                            sort == SquadSortPm.MINUTES ||
                            sort == SquadSortPm.VALUE ||
                            sort == SquadSortPm.WAGE
                        ) {
                            SquadSortPm.POSITION
                        } else {
                            sort
                        }
                        SquadViewPm.FORM -> if (
                            sort == SquadSortPm.OVERALL ||
                            sort == SquadSortPm.AGE ||
                            sort == SquadSortPm.VALUE ||
                            sort == SquadSortPm.WAGE
                        ) {
                            SquadSortPm.RATING
                        } else {
                            sort
                        }
                        SquadViewPm.CONTRACT -> if (
                            sort != SquadSortPm.VALUE &&
                            sort != SquadSortPm.WAGE
                        ) {
                            SquadSortPm.POSITION
                        } else {
                            sort
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            )
            SquadSearchField(query) { query = it }
        }

        if (lines.isEmpty()) {
            EmptyState("O elenco profissional está vazio.")
        } else if (visible.isEmpty()) {
            EmptyState("Nenhum jogador encontrado para \"${query.trim()}\".")
            SecondaryButton("Limpar busca") { query = "" }
        } else {
            SquadColumnHeaderPm(view, sort) { sort = it }
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (sort == SquadSortPm.POSITION) {
                    val sectors = visible.groupBy { it.row.position.line }
                    sectors.forEach { (line, players) ->
                        item(key = "sector-${line.name}") {
                            SectorHeaderPm(line, players)
                        }
                        items(players, key = { it.row.playerId.value }) {
                            SquadLineRowPm(
                                line = it,
                                view = view,
                                selected = model.selectedProfile
                                    ?.playerId == it.row.playerId,
                                onClick = { selectedId = it.row.playerId },
                            )
                        }
                    }
                } else {
                    items(visible, key = { it.row.playerId.value }) {
                        SquadLineRowPm(
                            line = it,
                            view = view,
                            selected = model.selectedProfile
                                ?.playerId == it.row.playerId,
                            onClick = { selectedId = it.row.playerId },
                        )
                    }
                }
            }
        }
    }
    SideEffect { detail(model.selectedProfile) }
}

@Composable
private fun SquadSearchField(query: String, onQuery: (String) -> Unit) {
    val tokens = LocalTokens.current
    Box(
        modifier = Modifier
            .width(170.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (query.isEmpty()) {
            Text(
                "Buscar jogador",
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
            )
        }
        androidx.compose.foundation.text.BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = PmType.body.copy(
                color = tokens.textPrimary.toComposeColor(),
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(
                tokens.accent.toComposeColor(),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SectorHeaderPm(
    line: com.kaiser.promanager.core.model.PositionLine,
    players: List<SquadLinePm>,
) {
    val tokens = LocalTokens.current
    val title = when (line) {
        com.kaiser.promanager.core.model.PositionLine.GOALKEEPER -> "GOLEIROS"
        com.kaiser.promanager.core.model.PositionLine.DEFENCE -> "DEFESA"
        com.kaiser.promanager.core.model.PositionLine.MIDFIELD -> "MEIO-CAMPO"
        com.kaiser.promanager.core.model.PositionLine.ATTACK -> "ATAQUE"
    }
    val avg = if (players.isEmpty()) {
        0
    } else {
        players.sumOf { it.row.overall } / players.size
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            title,
            style = PmType.bodyStrong,
            color = tokens.accent.toComposeColor(),
        )
        Text(
            "${players.size} jogadores · OVR médio $avg",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
        )
    }
}

@Composable
private fun SquadColumnHeaderPm(
    view: SquadViewPm,
    sort: SquadSortPm,
    onSort: (SquadSortPm) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HeaderCellPm("POS", SquadSortPm.POSITION, sort, Modifier.width(52.dp), onSort)
        Text(
            "JOGADOR",
            style = PmType.meta,
            color = LocalTokens.current.textSecondary.toComposeColor(),
            modifier = Modifier.weight(1f),
        )
        when (view) {
            SquadViewPm.GENERAL -> {
                HeaderCellPm("IDADE", SquadSortPm.AGE, sort, Modifier.width(52.dp), onSort)
                HeaderCellPm("COND", null, sort, Modifier.width(52.dp), onSort)
                HeaderCellPm("MORAL", null, sort, Modifier.width(56.dp), onSort)
                HeaderCellPm("POT", null, sort, Modifier.width(44.dp), onSort)
            }
            SquadViewPm.FORM -> {
                HeaderCellPm("FORMA", SquadSortPm.FORM, sort, Modifier.width(60.dp), onSort)
                HeaderCellPm("MIN", SquadSortPm.MINUTES, sort, Modifier.width(56.dp), onSort)
                HeaderCellPm("G/A", null, sort, Modifier.width(56.dp), onSort)
                HeaderCellPm("NOTA", SquadSortPm.RATING, sort, Modifier.width(56.dp), onSort)
            }
            SquadViewPm.CONTRACT -> {
                HeaderCellPm("VALOR", SquadSortPm.VALUE, sort, Modifier.width(92.dp), onSort)
                HeaderCellPm("ATÉ", null, sort, Modifier.width(56.dp), onSort)
                HeaderCellPm("SALÁRIO", SquadSortPm.WAGE, sort, Modifier.width(92.dp), onSort)
            }
        }
        HeaderCellPm("OVR", SquadSortPm.OVERALL, sort, Modifier.width(52.dp), onSort)
    }
}

@Composable
private fun HeaderCellPm(
    label: String,
    sortKey: SquadSortPm?,
    sort: SquadSortPm,
    modifier: Modifier,
    onSort: (SquadSortPm) -> Unit,
) {
    val tokens = LocalTokens.current
    val active = sortKey != null && sortKey == sort
    var cell = modifier.height(44.dp)
    if (sortKey != null) {
        cell = cell.clickable { onSort(sortKey) }
    }
    Box(cell, contentAlignment = Alignment.Center) {
        Text(
            if (active) "$label ▾" else label,
            style = PmType.meta,
            color = if (active) {
                tokens.accent.toComposeColor()
            } else {
                tokens.textSecondary.toComposeColor()
            },
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SquadLineRowPm(
    line: SquadLinePm,
    view: SquadViewPm,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val row = line.row
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) {
                    tokens.surfaceElevated.toComposeColor()
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .border(
                1.dp,
                if (selected) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.border.toComposeColor()
                },
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) {
            PositionChipPm(row.position)
        }
        GeneratedMiniface(row.name, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(
                row.name,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                row.nationalityCode,
                if (row.inStartingXi) "titular" else null,
                if (row.onBench) "banco" else null,
                if (line.listed) "listado" else null,
                row.unavailableReason,
            ).joinToString(" · ")
            Text(
                meta,
                style = PmType.meta,
                color = if (row.unavailableReason != null) {
                    tokens.warning.toComposeColor()
                } else {
                    tokens.textSecondary.toComposeColor()
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (view) {
            SquadViewPm.GENERAL -> {
                NumberCellPm(row.age.toString(), 52.dp)
                NumberCellPm(row.fitness.toString(), 52.dp, valueColor(row.fitness))
                NumberCellPm(row.morale.toString(), 56.dp, valueColor(row.morale))
                NumberCellPm(line.potential?.toString() ?: "—", 44.dp)
            }
            SquadViewPm.FORM -> {
                NumberCellPm(row.form.toString(), 60.dp, valueColor(row.form))
                NumberCellPm(line.minutes.toString(), 56.dp)
                NumberCellPm("${line.goals}/${line.assists}", 56.dp)
                NumberCellPm(line.ratingText, 56.dp)
            }
            SquadViewPm.CONTRACT -> {
                NumberCellPm(
                    line.marketValueEur?.let { eur(it) } ?: "—",
                    92.dp,
                )
                NumberCellPm(line.contractUntil?.toString() ?: "—", 56.dp)
                NumberCellPm(
                    line.weeklyWageEur?.let { eur(it) } ?: "—",
                    92.dp,
                )
            }
        }
        OvrSealPm(row.overall)
    }
}

@Composable
private fun NumberCellPm(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    color: Color? = null,
) {
    val tokens = LocalTokens.current
    Text(
        text = text,
        style = PmType.tableNumber,
        color = color ?: tokens.textPrimary.toComposeColor(),
        maxLines = 1,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(width),
    )
}

/** Perfil simplificado no painel de detalhe (até 6 linhas + estimativa). */
@Composable
fun PlayerProfileDetail(holder: AppHolder, profile: PlayerProfileModel?) {
    val tokens = LocalTokens.current
    if (profile == null) {
        EmptyState("Selecione um jogador para ver o perfil.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GeneratedMiniface(profile.name, PmLayout.minifaceLargeSize)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    profile.name,
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Text(
                    "${profile.position.labelPt} · ${profile.age} anos · " +
                        (profile.clubName ?: "agente livre"),
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    profile.overall.toString(),
                    style = PmType.bigNumber,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Text(
                    "OVR",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        }
        profile.unavailableReason?.let { reason ->
            Text(
                reason,
                style = PmType.bodyStrong,
                color = tokens.warning.toComposeColor(),
            )
        }
        if (profile.ownClub) {
            DetailLine("Potencial", profile.potential?.toString())
            DetailLine("Forma", profile.form?.toString())
            DetailLine("Moral", profile.morale?.toString())
            DetailLine("Condição física", profile.fitness?.toString())
            DetailLine("Fadiga", profile.fatigue?.toString())
            DetailLine(
                "Salário semanal",
                profile.weeklyWageEur?.let { eur(it) },
            )
            DetailLine(
                "Contrato até",
                profile.contractUntilSeasonYear?.toString(),
            )
        } else {
            // Jogador alheio: estimativa em faixa com confiança, nunca exata.
            val estimate = profile.estimatedPotential
            if (estimate == null) {
                EmptyState(
                    "Sem estimativa do scout para este jogador. Peça um " +
                        "relatório na tela de Olheiros.",
                )
            } else {
                DetailLine(
                    "Potencial estimado",
                    "${estimate.low}–${estimate.high}" +
                        (profile.estimateConfidence?.let { " · confiança $it" }
                            ?: ""),
                )
            }
        }
        DetailLine("Valor de mercado", profile.marketValueEur?.let { eur(it) })
        DetailLine(
            "Temporada",
            profile.seasonAppearances?.let { appearances ->
                "$appearances jogos · ${profile.seasonGoals ?: 0} gols · " +
                    "${profile.seasonAssists ?: 0} assistências"
            },
        )
        Spacer(Modifier.height(4.dp))
        PrimaryButton("Abrir perfil completo") {
            holder.fullProfilePlayerId = profile.playerId
        }
    }
}
