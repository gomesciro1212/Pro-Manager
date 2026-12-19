package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Search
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
import com.kaiser.promanager.core.presentation.career.DashboardFormSection
import com.kaiser.promanager.core.presentation.career.DashboardInboxHighlight
import com.kaiser.promanager.core.presentation.career.DashboardInboxSection
import com.kaiser.promanager.core.presentation.career.DashboardMarketSection
import com.kaiser.promanager.core.presentation.career.DashboardNextMatchSection
import com.kaiser.promanager.core.presentation.career.DashboardTableSection
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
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
 * com miniface gerada, chip de posição por setor e selo OVR. Sem
 * painel lateral: tocar num jogador abre o perfil completo em tela
 * cheia (mesmos campos do antigo perfil simplificado, nas abas).
 */
@Composable
fun SquadScreen(holder: AppHolder) {
    val context = holder.readContext()
    val clubId = holder.userClubId
    if (context == null || clubId == null) {
        SquadEmptyPm(
            title = "Sem clube no momento",
            reason = "O elenco volta quando você assinar com um clube.",
        )
        return
    }
    val tokens = LocalTokens.current
    var view by remember { mutableStateOf(SquadViewPm.GENERAL) }
    var sort by remember { mutableStateOf(SquadSortPm.POSITION) }
    var query by remember { mutableStateOf("") }
    val model = remember(context.world, clubId) {
        TacticsReadModel.squadScreen(
            career = context.world.career,
            playerBases = context.playerBases,
            clubBases = context.clubBases,
            clubId = clubId,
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

    // Altura útil no Redmi deitado ≈309dp (topbar do shell já mostra
    // "Elenco"): cabeçalho em UMA linha de 44dp, sem título duplicado,
    // para a lista ficar com ~210dp (4 linhas + setor visíveis).
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${lines.size} jogadores · OVR médio $avgOverall · " +
                        "XI ${lines.count { it.row.inStartingXi }} · " +
                        "banco ${lines.count { it.row.onBench }}",
                    style = PmType.bodyStrong,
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
                SquadHealthStripPm(
                    available = lines.size - unavailable,
                    total = lines.size,
                    label = if (exceptions.isEmpty()) {
                        "todos disponíveis"
                    } else {
                        exceptions.joinToString(" · ")
                    },
                    alert = exceptions.isNotEmpty(),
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
                modifier = Modifier.width(284.dp),
            )
            SquadSearchField(query) { query = it }
        }

        if (lines.isEmpty()) {
            SquadEmptyPm(
                title = "Elenco profissional vazio",
                reason = "Nenhum jogador no elenco principal agora. " +
                    "Contratações e promoções da base aparecem aqui.",
                modifier = Modifier.weight(1f),
            )
        } else if (visible.isEmpty()) {
            SquadEmptyPm(
                title = "Nenhum jogador encontrado",
                reason = "Nada para \"${query.trim()}\" neste elenco.",
                actionLabel = "Limpar busca",
                onAction = { query = "" },
                modifier = Modifier.weight(1f),
            )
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
                                seasonYear = seasonYear,
                                onClick = {
                                    holder.fullProfilePlayerId =
                                        it.row.playerId
                                },
                            )
                        }
                    }
                } else {
                    items(visible, key = { it.row.playerId.value }) {
                        SquadLineRowPm(
                            line = it,
                            view = view,
                            seasonYear = seasonYear,
                            onClick = {
                                holder.fullProfilePlayerId = it.row.playerId
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SquadSearchField(query: String, onQuery: (String) -> Unit) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
            .width(150.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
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
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { onQuery("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Limpar busca",
                    tint = tokens.textSecondary.toComposeColor(),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SectorHeaderPm(
    line: com.kaiser.promanager.core.model.PositionLine,
    players: List<SquadLinePm>,
    modifier: Modifier = Modifier,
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
    val tone = players.firstOrNull()?.let { sectorColor(it.row.position) }
        ?: tokens.accent.toComposeColor()
    val best = players.maxByOrNull { it.row.overall }
    Row(
        modifier.fillMaxWidth().padding(top = 4.dp, bottom = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tone),
        )
        Text(title, style = PmType.bodyStrong, color = tone, maxLines = 1)
        StatusPillPm("${players.size}", PillTonePm.ACCENT)
        Text(
            "OVR médio $avg",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
        )
        Box(
            Modifier
                .width(64.dp)
                .height(5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            Box(
                Modifier
                    .fillMaxWidth((avg / 100f).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(tone),
            )
        }
        if (best != null) {
            Text(
                "melhor: ${best.row.name} ${best.row.overall}",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        val out = players.count { it.row.unavailableReason != null }
        if (out > 0) {
            StatusPillPm("$out fora", PillTonePm.WARNING)
        }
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
        Spacer(Modifier.width(4.dp))
        HeaderCellPm("POS", SquadSortPm.POSITION, sort, Modifier.width(52.dp), onSort)
        // Espaço da miniface da linha (36dp) para alinhar as colunas.
        Box(Modifier.width(36.dp))
        Text(
            "JOGADOR",
            style = PmType.meta,
            color = LocalTokens.current.textSecondary.toComposeColor(),
            modifier = Modifier.weight(1f),
        )
        when (view) {
            SquadViewPm.GENERAL -> {
                HeaderCellPm("IDADE", SquadSortPm.AGE, sort, Modifier.width(44.dp), onSort)
                HeaderCellPm("COND", null, sort, Modifier.width(52.dp), onSort)
                HeaderCellPm("MORAL", null, sort, Modifier.width(56.dp), onSort)
                HeaderCellPm("POT", null, sort, Modifier.width(58.dp), onSort)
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
    var cell = modifier.height(36.dp)
    if (sortKey != null) {
        cell = cell.clickable { onSort(sortKey) }
    }
    Box(
        cell
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (active) {
                    tokens.accent.toComposeColor().copy(alpha = 0.16f)
                } else {
                    Color.Transparent
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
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
    seasonYear: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val row = line.row
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surface.toComposeColor())
            .border(
                1.dp,
                when {
                    row.unavailableReason != null ->
                        tokens.warning.toComposeColor().copy(alpha = 0.65f)
                    row.inStartingXi ->
                        tokens.accent.toComposeColor().copy(alpha = 0.55f)
                    else -> tokens.border.toComposeColor()
                },
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(sectorColor(row.position)),
        )
        Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) {
            PositionChipPm(row.position)
        }
        GeneratedMiniface(row.name, 36.dp)
        Column(Modifier.weight(1f)) {
            Text(
                row.name,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    row.nationalityCode,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                )
                when {
                    row.inStartingXi -> StatusPillPm("TITULAR", PillTonePm.ACCENT)
                    row.onBench -> StatusPillPm("BANCO", PillTonePm.NEUTRAL)
                }
                val pot = line.potential
                if (row.age <= 21 && pot != null && pot - row.overall >= 5) {
                    StatusPillPm(
                        "PROMESSA +${pot - row.overall}",
                        PillTonePm.SUCCESS,
                    )
                }
                if (line.listed) {
                    StatusPillPm("LISTADO", PillTonePm.WARNING)
                }
                row.unavailableReason?.let { reason ->
                    StatusPillPm(
                        reason.uppercase(),
                        PillTonePm.ERROR,
                        Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
        when (view) {
            SquadViewPm.GENERAL -> {
                NumberCellPm(row.age.toString(), 44.dp)
                BarCellPm(row.fitness, 52.dp)
                BarCellPm(row.morale, 56.dp)
                val pot = line.potential
                NumberCellPm(
                    when {
                        pot == null -> "—"
                        pot > row.overall -> "$pot ▲${pot - row.overall}"
                        pot < row.overall -> "$pot ▼${row.overall - pot}"
                        else -> pot.toString()
                    },
                    58.dp,
                    color = when {
                        pot == null -> null
                        pot > row.overall -> tokens.success.toComposeColor()
                        pot < row.overall -> tokens.warning.toComposeColor()
                        else -> null
                    },
                )
            }
            SquadViewPm.FORM -> {
                BarCellPm(row.form, 60.dp)
                NumberCellPm(line.minutes.toString(), 56.dp)
                NumberCellPm("${line.goals}/${line.assists}", 56.dp)
                RatingPillPm(line.ratingText, line.ratingSort)
            }
            SquadViewPm.CONTRACT -> {
                NumberCellPm(
                    line.marketValueEur?.let { eur(it) } ?: "—",
                    92.dp,
                )
                val until = line.contractUntil
                NumberCellPm(
                    until?.toString() ?: "—",
                    56.dp,
                    color = if (until != null && until <= seasonYear + 1) {
                        tokens.warning.toComposeColor()
                    } else {
                        null
                    },
                )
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

/** Número 0–100 com barrinha semântica embaixo (condição/moral/forma
 * do antigo, sem aumentar a altura da linha). */
@Composable
private fun BarCellPm(value: Int, width: androidx.compose.ui.unit.Dp) {
    Column(
        modifier = Modifier.width(width),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value.toString(),
            style = PmType.tableNumber,
            color = valueColor(value),
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
        ConditionBar(value, Modifier.width(width - 8.dp))
    }
}

/** Nota média como selo colorido (família de badges do antigo). */
@Composable
private fun RatingPillPm(text: String, rating: Double) {
    val tokens = LocalTokens.current
    Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) {
        if (rating < 0) {
            Text(
                "—",
                style = PmType.tableNumber,
                color = tokens.textSecondary.toComposeColor(),
            )
        } else {
            val tone = valueColor((rating * 10).toInt().coerceIn(0, 100))
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(tone.copy(alpha = 0.18f))
                    .border(1.dp, tone.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text,
                    style = PmType.tableNumber,
                    color = tone,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Faixa de disponibilidade do elenco: gauge animado + exceções reais,
 * na mesma linha que antes era só texto (altura do cabeçalho intacta). */
@Composable
private fun SquadHealthStripPm(
    available: Int,
    total: Int,
    label: String,
    alert: Boolean,
) {
    val tokens = LocalTokens.current
    val fraction = if (total == 0) 1f else available.toFloat() / total
    val animated by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(450),
        label = "squadAvailability",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .width(72.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(animated.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (alert) {
                            tokens.warning.toComposeColor()
                        } else {
                            tokens.success.toComposeColor()
                        },
                    ),
            )
        }
        Text(
            "$available/$total disp. · $label",
            style = PmType.meta,
            color = if (alert) {
                tokens.warning.toComposeColor()
            } else {
                tokens.textSecondary.toComposeColor()
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Estado vazio desenhado do antigo: ícone em círculo, título, motivo
 * real e ação quando existe — nunca lista muda. */
@Composable
private fun SquadEmptyPm(
    title: String,
    reason: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(tokens.surface.toComposeColor())
                .border(
                    1.dp,
                    tokens.border.toComposeColor(),
                    RoundedCornerShape(16.dp),
                )
                .padding(horizontal = 24.dp, vertical = 18.dp),
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        tokens.accent.toComposeColor().copy(alpha = 0.14f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (actionLabel != null) {
                        Icons.Filled.PersonSearch
                    } else {
                        Icons.Filled.Groups
                    },
                    contentDescription = null,
                    tint = tokens.accent.toComposeColor(),
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                title,
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
                textAlign = TextAlign.Center,
            )
            Text(
                reason,
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                SecondaryButton(actionLabel, onClick = onAction)
            }
        }
    }
}
