package com.kaiser.promanager.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CalendarMonth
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
 * Painel: exatamente os 4 blocos aprovados, sem quinto bloco. Próximo jogo
 * como âncora (hero em vidro, escudos dos dois clubes, forma V/E/D dentro),
 * tabela resumida, mensagens/alertas com ícone por fonte e card simples
 * de mercado. Seção ausente declara o motivo vindo do modelo.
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
        // 1. Próximo jogo (âncora)
        when (val section = dashboard.nextMatch) {
            is DashboardNextMatchSection.NoneScheduled ->
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PmLayout.cardPaddingHighlight,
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
                    contentPadding = PmLayout.cardPaddingHighlight,
                ) {
                    SectionHeader(
                        title = "Próximo jogo",
                        icon = Icons.Filled.SportsSoccer,
                        modifier = Modifier,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.CalendarMonth,
                            contentDescription = null,
                            tint = tokens.textSecondary.toComposeColor(),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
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
                            modifier = Modifier.weight(1f),
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                "×",
                                style = PmType.display,
                                color = tokens.textSecondary.toComposeColor(),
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
                        ClubSide(
                            name = match.away.name,
                            primaryColor = clubPrimaryColor(holder, match.away.clubId),
                            form = match.awayForm,
                            isUserClub = !match.userIsHome,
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
                modifier = Modifier.weight(1f).fillMaxSize(),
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
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(PmLayout.blockGap),
            ) {
                // 3. Mensagens e alertas, decisões primeiro
                PmCard(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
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
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            section.highlights.take(3).forEach { highlight ->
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
                                        if (highlight.pendingDecisionKind != null) {
                                            Text(
                                                "Decisão pendente",
                                                style = PmType.meta,
                                                color = accent,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // 4. Card simples de movimentações do mercado
                PmCard(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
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
                            section.entries.take(3).forEach { movement ->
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
}

@Composable
private fun ClubSide(
    name: String?,
    primaryColor: Color?,
    form: DashboardFormSection,
    isUserClub: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CrestSlot(
            name = name ?: "Clube",
            primaryColor = primaryColor,
            size = 64.dp,
            modifier = Modifier,
        )
        Text(
            name ?: "Clube sem nome na base",
            style = PmType.blockTitle,
            color = if (isUserClub) {
                tokens.accent.toComposeColor()
            } else {
                tokens.textPrimary.toComposeColor()
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (isUserClub) {
            Text(
                "seu clube",
                style = PmType.meta,
                color = tokens.accent.toComposeColor(),
                maxLines = 1,
            )
        }
        when (form) {
            is DashboardFormSection.NoneYet -> Text(
                form.message,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                textAlign = TextAlign.Center,
            )
            is DashboardFormSection.Available -> FormDots(
                results = form.entries.map { it.result.labelPt.first() },
                modifier = Modifier,
            )
        }
    }
}

// ------------------------------------------------------------------ elenco

/**
 * Elenco: lista + perfil simplificado no painel de detalhe (padrão
 * aprovado). Overall exato + forma; perfil do próprio clube com dados
 * verdadeiros e botão para o perfil completo em abas.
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
    var selectedId by remember(clubId) { mutableStateOf<PlayerId?>(null) }
    val model = remember(context.world, selectedId) {
        TacticsReadModel.squadScreen(
            career = context.world.career,
            playerBases = context.playerBases,
            clubBases = context.clubBases,
            clubId = clubId,
            selectedPlayerId = selectedId,
        )
    }
    if (model.rows.isEmpty()) {
        EmptyState("O elenco profissional está vazio.")
    } else {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(model.rows, key = { it.playerId.value }) { row ->
                PlayerRow(
                    name = row.name,
                    meta = "${row.position.labelPt} · ${row.age} anos · " +
                        row.nationalityCode +
                        (if (row.inStartingXi) " · titular" else "") +
                        (if (row.onBench) " · banco" else ""),
                    overall = row.overall,
                    secondNumberLabel = "forma",
                    secondNumber = row.form,
                    selected = model.selectedProfile?.playerId == row.playerId,
                    unavailableReason = row.unavailableReason,
                    onClick = { selectedId = row.playerId },
                )
            }
        }
    }
    SideEffect { detail(model.selectedProfile) }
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
            InitialsAvatar(profile.name, PmLayout.minifaceLargeSize)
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
