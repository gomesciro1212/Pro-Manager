package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.presentation.career.DashboardFormResult
import com.kaiser.promanager.core.presentation.career.DashboardFormSection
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

/**
 * Painel: exatamente os 4 blocos aprovados, sem quinto bloco. Próximo jogo
 * com forma V/E/D dentro, tabela resumida, mensagens/alertas e card simples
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
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(PmLayout.blockGap),
    ) {
        // 1. Próximo jogo (foco)
        when (val section = dashboard.nextMatch) {
            is DashboardNextMatchSection.NoneScheduled ->
                PmCard(title = "Próximo jogo", highlight = true) {
                    EmptyState(section.message)
                }
            is DashboardNextMatchSection.Scheduled -> {
                val match = section.match
                PmCard(
                    title = "Próximo jogo",
                    highlight = true,
                    onClick = { holder.destination = ScreenDestination.CALENDAR },
                ) {
                    Text(
                        listOfNotNull(
                            match.competitionName,
                            "rodada ${match.round}",
                            PtBrFormat.date(match.date),
                            when (match.daysUntil) {
                                0L -> "hoje"
                                1L -> "amanhã"
                                else -> "em ${match.daysUntil} dias"
                            },
                        ).joinToString(" · "),
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ClubSide(
                            name = match.home.name,
                            form = match.homeForm,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "×",
                            style = PmType.display,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        ClubSide(
                            name = match.away.name,
                            form = match.awayForm,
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
                title = "Tabela",
                modifier = Modifier.weight(1f).fillMaxSize(),
                onClick = { holder.destination = ScreenDestination.TABLE },
            ) {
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
                        )
                        val window = section.rows.filter {
                            kotlin.math.abs(it.position - section.userPosition) <= 2
                        }
                        window.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "${row.position}. ${row.club.name ?: "—"}",
                                    style = if (row.isUserClub) {
                                        PmType.bodyStrong
                                    } else {
                                        PmType.body
                                    },
                                    color = tokens.textPrimary.toComposeColor(),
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
                    title = "Mensagens",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    onClick = { holder.destination = ScreenDestination.MESSAGES },
                ) {
                    when (val section = dashboard.inbox) {
                        is DashboardInboxSection.Empty ->
                            EmptyState(section.message)
                        is DashboardInboxSection.Available -> {
                            Text(
                                "${section.unreadCount} não lida(s) · " +
                                    "${section.pendingDecisionCount} decisão(ões) " +
                                    "pendente(s)",
                                style = PmType.meta,
                                color = tokens.textSecondary.toComposeColor(),
                            )
                            section.highlights.take(3).forEach { highlight ->
                                Text(
                                    (if (highlight.pendingDecisionKind != null) {
                                        "Decisão: "
                                    } else {
                                        ""
                                    }) + highlight.title,
                                    style = PmType.bodyStrong,
                                    color = tokens.textPrimary.toComposeColor(),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                // 4. Card simples de movimentações do mercado
                PmCard(
                    title = "Mercado",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    onClick = { holder.destination = ScreenDestination.MARKET },
                ) {
                    when (val section = dashboard.market) {
                        is DashboardMarketSection.Empty ->
                            EmptyState(section.message)
                        is DashboardMarketSection.Movements ->
                            section.entries.take(3).forEach { movement ->
                                Text(
                                    "${movement.playerName ?: "Jogador"} → " +
                                        "${movement.toClub.name ?: "—"} · " +
                                        eur(movement.feeEur),
                                    style = PmType.body,
                                    color = tokens.textPrimary.toComposeColor(),
                                    maxLines = 1,
                                )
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
    form: DashboardFormSection,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        InitialsAvatar(name, PmLayout.minifaceSize)
        Text(
            name ?: "Clube sem nome na base",
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
        when (form) {
            is DashboardFormSection.NoneYet -> Text(
                form.message,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
            is DashboardFormSection.Available -> Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                form.entries.forEach { entry ->
                    val background = when (entry.result) {
                        DashboardFormResult.WIN -> tokens.success
                        DashboardFormResult.DRAW -> tokens.warning
                        DashboardFormResult.LOSS -> tokens.error
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(background.toComposeColor())
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            entry.result.labelPt,
                            style = PmType.meta,
                            color = tokens.textOnAccent.toComposeColor(),
                        )
                    }
                }
            }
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
fun SquadScreen(holder: AppHolder, detail: @Composable (PlayerProfileModel?) -> Unit) {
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
