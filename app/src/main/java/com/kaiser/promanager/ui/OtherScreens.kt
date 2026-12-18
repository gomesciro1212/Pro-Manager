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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.academy.AcademyEngine
import com.kaiser.promanager.core.data.DataPackageEditCommand
import com.kaiser.promanager.core.data.PlayerClubChange
import com.kaiser.promanager.core.management.ManagementCommandResult
import com.kaiser.promanager.core.management.ManagementEngine
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.model.TrainingFocus
import com.kaiser.promanager.core.model.TrainingIntensity
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.presentation.readmodel.MessageRow
import com.kaiser.promanager.core.presentation.readmodel.ScreenContent
import com.kaiser.promanager.core.presentation.readmodel.ScreenReadModelBuilder
import com.kaiser.promanager.core.scouting.ScoutingEngine
import com.kaiser.promanager.core.scouting.ScoutingResult
import com.kaiser.promanager.core.staff.StaffEngine
import com.kaiser.promanager.core.staff.StaffCandidate
import com.kaiser.promanager.core.training.TrainingEngine
import com.kaiser.promanager.state.CareerCommandOutcome
import com.kaiser.promanager.core.presentation.readmodel.TableZone
import com.kaiser.promanager.core.tactics.TacticsCommand
import com.kaiser.promanager.core.tactics.TacticsEngine
import com.kaiser.promanager.core.tactics.TacticsReadModel
import com.kaiser.promanager.core.tactics.TacticsTab
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/**
 * Demais destinos do drawer sobre os modelos de leitura reais do núcleo,
 * com os comandos ligados: decidir mensagem, plano de treino, promover/
 * dispensar da base, negociar no mercado, missão/shortlist de olheiros,
 * contratar/demitir/renovar comissão, responder proposta de emprego e
 * editar o pacote de dados. Toda ação chama o motor do núcleo pelo
 * holder; recusa tipada aparece como erro, sem mutar nada.
 */

@Composable
private fun SimpleRow(
    title: String,
    meta: String,
    trailing: String? = null,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    var modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .background(
            if (highlighted) {
                tokens.surfaceElevated.toComposeColor()
            } else {
                tokens.surface.toComposeColor()
            },
        )
    if (onClick != null) modifier = modifier.clickable(onClick = onClick)
    Row(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                meta,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                trailing,
                style = PmType.tableNumber,
                color = tokens.textPrimary.toComposeColor(),
            )
        }
    }
}

@Composable
fun CalendarScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world) { ScreenReadModelBuilder.calendar(context) }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Próximos jogos",
            style = PmType.blockTitle,
            color = LocalTokens.current.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.upcoming, Modifier.weight(1f)) { rows ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(rows, key = { it.matchId }) { row ->
                    SimpleRow(
                        title = "${row.home.name ?: "—"} × ${row.away.name ?: "—"}",
                        meta = listOfNotNull(
                            row.competitionName,
                            "rodada ${row.round}",
                            PtBrFormat.date(row.date),
                        ).joinToString(" · "),
                    )
                }
            }
        }
        Text(
            "Resultados recentes",
            style = PmType.blockTitle,
            color = LocalTokens.current.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.results, Modifier.weight(1f)) { rows ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(rows, key = { it.matchId }) { row ->
                    SimpleRow(
                        title = "${row.home.name ?: "—"} " +
                            "${row.homeGoals ?: "–"} × ${row.awayGoals ?: "–"} " +
                            "${row.away.name ?: "—"}",
                        meta = listOfNotNull(
                            row.competitionName,
                            PtBrFormat.date(row.date),
                            row.penaltyWinner?.name?.let { "pênaltis: $it" },
                        ).joinToString(" · "),
                    )
                }
            }
        }
    }
}

@Composable
fun TableScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world) { ScreenReadModelBuilder.table(context) }
    val tokens = LocalTokens.current
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            listOfNotNull(
                screen.competitionName,
                screen.seasonYear?.toString(),
                screen.champion?.name?.let { "campeão: $it" },
            ).joinToString(" · ").ifEmpty { "Tabela" },
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.rows, Modifier.weight(1f)) { rows ->
            LazyColumn {
                items(rows, key = { it.club.clubId.value }) { row ->
                    val zoneLabel = when (row.zone) {
                        TableZone.PROMOTION -> "acesso"
                        TableZone.PLAYOFF -> "playoff"
                        TableZone.RELEGATION -> "rebaixamento"
                        TableZone.NONE -> null
                    }
                    SimpleRow(
                        title = "${row.position}. ${row.club.name ?: "—"}" +
                            (zoneLabel?.let { " · $it" } ?: ""),
                        meta = "${row.played}J ${row.won}V ${row.drawn}E " +
                            "${row.lost}D · SG ${row.goalDifference}",
                        trailing = "${row.points} pts",
                        highlighted = row.club.isUserClub,
                    )
                }
            }
        }
        Text(
            "Zonas marcadas com rótulo textual; liga sem rebaixamento não " +
                "mostra zona de rebaixamento.",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
        )
    }
}

@Composable
fun MessagesScreen(holder: AppHolder, detail: (MessageRow?) -> Unit) {
    val context = holder.readContext()
    if (context == null) {
        SideEffect { detail(null) }
        EmptyState("Sem carreira aberta.")
        return
    }
    val screen = remember(context.world) { ScreenReadModelBuilder.messages(context) }
    var selectedKey by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "${screen.pendingDecisionCount} decisão(ões) pendente(s) · " +
                    "${screen.urgentUnreadCount} urgente(s) · " +
                    "${screen.unreadCount} não lida(s)",
                style = PmType.bodyStrong,
                color = LocalTokens.current.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
            SecondaryButton("Marcar todas como lidas") {
                holder.markAllMessagesRead()
            }
        }
        ScreenSection(screen.messages, Modifier.weight(1f)) { rows ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(rows, key = { it.sourceKey }) { row ->
                    SimpleRow(
                        title = (if (row.pendingDecisionKind != null) {
                            "Decisão: "
                        } else {
                            ""
                        }) + row.title,
                        meta = PtBrFormat.date(row.createdDate) +
                            (if (row.read) "" else " · não lida") +
                            (row.decisionExpiresDate?.let {
                                " · expira em ${PtBrFormat.date(it)}"
                            } ?: ""),
                        highlighted = row.sourceKey == selectedKey,
                        onClick = {
                            selectedKey = row.sourceKey
                            if (!row.read) holder.markMessageRead(row.sourceKey)
                        },
                    )
                }
            }
        }
    }
    val selected = screen.messages.valueOrNull()
        ?.firstOrNull { it.sourceKey == selectedKey }
    SideEffect { detail(selected) }
}

/** Detalhe da mensagem com decisão pelos ids expostos no modelo. */
@Composable
fun MessageDetail(holder: AppHolder, row: MessageRow?) {
    val tokens = LocalTokens.current
    if (row == null) {
        EmptyState("Selecione uma mensagem para ler.")
        return
    }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            row.title,
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        Text(
            PtBrFormat.date(row.createdDate) +
                (row.club?.name?.let { " · $it" } ?: ""),
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
        )
        LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    row.body,
                    style = PmType.body,
                    color = tokens.textPrimary.toComposeColor(),
                )
            }
        }
        if (row.decisionOptions.isNotEmpty()) {
            Text(
                "Decisão" + (row.decisionExpiresDate?.let {
                    " · expira em ${PtBrFormat.date(it)}"
                } ?: ""),
                style = PmType.bodyStrong,
                color = tokens.warning.toComposeColor(),
            )
            row.decisionOptions.forEach { option ->
                PrimaryButton(option.label, enabled = !holder.isBusy) {
                    holder.careerCommand("Registrando a decisão…") {
                            career, context, _ ->
                        when (
                            val result = ManagementEngine.decideInbox(
                                career, context, row.sourceKey, option.id,
                            )
                        ) {
                            is ManagementCommandResult.Success ->
                                CareerCommandOutcome.Success(
                                    result.career,
                                    result.detail.ifBlank {
                                        "Decisão registrada: ${option.label}"
                                    },
                                )
                            is ManagementCommandResult.Failure ->
                                CareerCommandOutcome.Failure(
                                    result.error.message,
                                )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TacticsScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val clubId = holder.userClubId
        ?: return EmptyState("Você está sem clube no momento.")
    val model = remember(context.world) {
        TacticsReadModel.tacticsScreen(
            career = context.world.career,
            playerBases = context.playerBases,
            clubBases = context.clubBases,
            clubId = clubId,
        )
    } ?: return EmptyState("Táticas indisponíveis para este clube.")
    var tab by remember { mutableStateOf(TacticsTab.LINEUP) }
    val tokens = LocalTokens.current
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "${model.presetName} · ${model.formation.label} · familiaridade " +
                "${model.presetFamiliarity}/100 · coesão ${model.cohesion}/100" +
                (if (model.assistantManaged) " · auxiliar monta" else ""),
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
        )
        model.issues.forEach { issue ->
            Text(
                issue.message,
                style = PmType.body,
                color = if (issue.blocking) {
                    tokens.error.toComposeColor()
                } else {
                    tokens.warning.toComposeColor()
                },
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(model.tabs) { item ->
                val label = when (item) {
                    TacticsTab.LINEUP -> "Escalação"
                    TacticsTab.INSTRUCTIONS -> "Instruções"
                    TacticsTab.SET_PIECES -> "Bola parada"
                    TacticsTab.STYLE -> "Estilo"
                }
                val selected = item == tab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (selected) {
                                tokens.accent.toComposeColor()
                            } else {
                                tokens.surface.toComposeColor()
                            },
                        )
                        .clickable { tab = item }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        label,
                        style = PmType.bodyStrong,
                        color = if (selected) {
                            tokens.textOnAccent.toComposeColor()
                        } else {
                            tokens.textPrimary.toComposeColor()
                        },
                    )
                }
            }
        }
        when (tab) {
            TacticsTab.LINEUP, TacticsTab.INSTRUCTIONS -> LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(model.starters, key = { it.playerId.value }) { row ->
                    PlayerRow(
                        name = row.name + if (row.isCaptain) " (C)" else "",
                        meta = "${row.position.labelPt} · ${row.instruction}" +
                            " · encaixe ${row.fit}",
                        overall = row.overall,
                        secondNumberLabel = "forma",
                        secondNumber = row.form,
                        selected = false,
                        unavailableReason = row.unavailableReason,
                        onClick = { holder.fullProfilePlayerId = row.playerId },
                    )
                }
                item {
                    Text(
                        "Banco",
                        style = PmType.blockTitle,
                        color = tokens.textPrimary.toComposeColor(),
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(model.bench, key = { "bench-" + it.playerId.value }) { row ->
                    PlayerRow(
                        name = row.name,
                        meta = row.position.labelPt,
                        overall = row.overall,
                        secondNumberLabel = "forma",
                        secondNumber = row.form,
                        selected = false,
                        unavailableReason = row.unavailableReason,
                        onClick = { holder.fullProfilePlayerId = row.playerId },
                    )
                }
            }
            TacticsTab.SET_PIECES -> Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (model.setPieceTakers.isEmpty()) {
                    EmptyState("Nenhum cobrador de bola parada definido.")
                } else {
                    model.setPieceTakers.forEach { (duty, playerId) ->
                        val name = (model.starters + model.bench)
                            .firstOrNull { it.playerId == playerId }?.name
                        DetailLine(duty.toString(), name ?: "jogador fora do XI")
                    }
                }
            }
            TacticsTab.STYLE -> LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(TacticalPresets.ALL, key = { it.id }) { preset ->
                    PmCard(
                        title = preset.name,
                        highlight = preset.id == model.presetId,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (preset.id != model.presetId) {
                                holder.applyTactics(
                                    TacticsCommand.SetPreset(clubId, preset.id),
                                )
                            }
                        },
                    ) {
                        Text(
                            presetCostPt(preset),
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        if (preset.id == model.presetId) {
                            Text(
                                "Preset atual · familiaridade " +
                                    "${model.presetFamiliarity}/100",
                                style = PmType.bodyStrong,
                                color = tokens.accent.toComposeColor(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrainingScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val clubId = holder.userClubId
    val screen = remember(context.world) { ScreenReadModelBuilder.training(context) }
    val tokens = LocalTokens.current
    val plan = screen.plan.valueOrNull()
    var focus by remember(plan?.weekStartDate, plan?.collectiveFocus) {
        mutableStateOf(plan?.collectiveFocus ?: TrainingFocus.BALANCED)
    }
    var intensity by remember(plan?.weekStartDate, plan?.intensity) {
        mutableStateOf(plan?.intensity ?: TrainingIntensity.MODERATE)
    }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenSection(screen.plan) { current ->
            PmCard(title = "Plano da semana", highlight = true) {
                DetailLine("Semana de", PtBrFormat.date(current.weekStartDate))
                DetailLine("Foco coletivo", trainingFocusPt(current.collectiveFocus))
                DetailLine("Intensidade", trainingIntensityPt(current.intensity))
                DetailLine(
                    "Preparado por",
                    if (current.preparedByAssistant) "auxiliar" else "você",
                )
                current.individualFocuses.forEach { individual ->
                    DetailLine(
                        individual.playerName ?: "Jogador",
                        trainingFocusPt(individual.focus),
                    )
                }
            }
        }
        if (plan != null && clubId != null) {
            PmCard(title = "Ajustar a semana") {
                Text(
                    "Foco coletivo",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                ChipRow(
                    options = TrainingFocus.entries,
                    selected = focus,
                    label = { trainingFocusPt(it) },
                    onSelect = { focus = it },
                )
                Text(
                    "Intensidade",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                ChipRow(
                    options = TrainingIntensity.entries,
                    selected = intensity,
                    label = { trainingIntensityPt(it) },
                    onSelect = { intensity = it },
                )
                if (intensity == TrainingIntensity.HIGH ||
                    intensity == TrainingIntensity.VERY_HIGH
                ) {
                    Text(
                        "Intensidade alta cobra fadiga e aumenta o risco " +
                            "de lesão na semana, principalmente com jogo " +
                            "congestionado.",
                        style = PmType.meta,
                        color = tokens.warning.toComposeColor(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(
                        "Salvar plano manual",
                        enabled = !holder.isBusy,
                    ) {
                        holder.careerCommand("Salvando o plano de treino…") {
                                career, context, _ ->
                            val weekStart = TrainingEngine.mondayOf(
                                context.date.epochDay,
                            )
                            when (
                                val result = TrainingEngine.setManualPlan(
                                    career = career,
                                    command = TrainingEngine
                                        .SetTrainingPlanCommand(
                                            clubId = clubId,
                                            weekStartEpochDay = weekStart,
                                            collectiveFocus = focus,
                                            intensity = intensity,
                                            presetId = plan.presetId,
                                            individualFocuses = plan
                                                .individualFocuses.map {
                                                    TrainingEngine
                                                        .IndividualFocusCommand(
                                                            playerId = it.playerId,
                                                            focus = it.focus,
                                                            intensityOffset =
                                                                it.intensityOffset,
                                                        )
                                                },
                                        ),
                                    currentEpochDay = context.date.epochDay,
                                )
                            ) {
                                is TrainingEngine.TrainingCommandResult.Success ->
                                    CareerCommandOutcome.Success(
                                        result.career,
                                        "Plano manual salvo: " +
                                            trainingFocusPt(focus) + ", " +
                                            "intensidade " +
                                            trainingIntensityPt(intensity) +
                                            ".",
                                    )
                                is TrainingEngine.TrainingCommandResult.Failure ->
                                    CareerCommandOutcome.Failure(
                                        trainingErrorPt(result.error),
                                    )
                            }
                        }
                    }
                    SecondaryButton(
                        "Plano do auxiliar",
                        enabled = !holder.isBusy,
                    ) {
                        holder.careerCommand("Voltando ao plano do auxiliar…") {
                                career, context, pkg ->
                            val weekStart = TrainingEngine.mondayOf(
                                context.date.epochDay,
                            )
                            when (
                                val result = TrainingEngine.useAssistantPlan(
                                    career = career,
                                    clubId = clubId,
                                    weekStartEpochDay = weekStart,
                                    currentEpochDay = context.date.epochDay,
                                    playerBases = pkg.players,
                                    ages = context.playerAges,
                                )
                            ) {
                                is TrainingEngine.TrainingCommandResult.Success ->
                                    CareerCommandOutcome.Success(
                                        result.career,
                                        "Plano do auxiliar aplicado: " +
                                            trainingFocusPt(
                                                result.plan.collectiveFocus,
                                            ) + ", intensidade " +
                                            trainingIntensityPt(
                                                result.plan.intensity,
                                            ) + ".",
                                    )
                                is TrainingEngine.TrainingCommandResult.Failure ->
                                    CareerCommandOutcome.Failure(
                                        trainingErrorPt(result.error),
                                    )
                            }
                        }
                    }
                }
            }
        }
        ScreenSection(screen.lastReport, Modifier.weight(1f)) { report ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    report.summary,
                    style = PmType.body,
                    color = tokens.textPrimary.toComposeColor(),
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(report.entries, key = { it.playerId.value }) { row ->
                        SimpleRow(
                            title = row.playerName ?: "Jogador",
                            meta = row.reason,
                            trailing = "${row.overallBefore} → ${row.overallAfter}",
                            onClick = {
                                holder.fullProfilePlayerId = row.playerId
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun trainingErrorPt(
    error: TrainingEngine.TrainingCommandError,
): String = when (error) {
    is TrainingEngine.TrainingCommandError.ClubNotFound ->
        "Clube não encontrado para o plano."
    is TrainingEngine.TrainingCommandError.ClubWithoutSquad ->
        "Elenco vazio: o auxiliar não tem quem treinar."
    is TrainingEngine.TrainingCommandError.PlayerNotFound ->
        "Jogador do foco individual não encontrado."
    is TrainingEngine.TrainingCommandError.PlayerNotInClub ->
        "Jogador do foco individual não é do clube."
    is TrainingEngine.TrainingCommandError.WeekNotMonday ->
        "A semana do plano precisa começar na segunda-feira."
    is TrainingEngine.TrainingCommandError.PastWeek ->
        "Essa semana já passou."
    is TrainingEngine.TrainingCommandError.WeekAlreadyProcessed ->
        "A semana já foi processada; o ajuste vale para a próxima."
    is TrainingEngine.TrainingCommandError.DuplicateIndividualFocus ->
        "Foco individual duplicado para o mesmo jogador."
    is TrainingEngine.TrainingCommandError.InvalidIntensityOffset ->
        "Ajuste individual de intensidade fora da faixa."
    is TrainingEngine.TrainingCommandError.UnknownPreset ->
        "Preset do plano desconhecido."
}

@Composable
fun AcademyScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world) { ScreenReadModelBuilder.academy(context) }
    var selectedId by remember { mutableStateOf<PlayerId?>(null) }
    var releaseCandidate by remember {
        mutableStateOf<Pair<PlayerId, String>?>(null)
    }
    val rows = screen.youth.valueOrNull()
        ?: emptyList()
    val selected = rows.firstOrNull { it.playerId == selectedId }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PmCard(title = "Estrutura da base") {
            DetailLine("Nível da academia", screen.academyLevel?.toString())
            DetailLine(
                "Investimento semanal",
                screen.weeklyInvestmentEur?.let { eur(it) },
            )
            DetailLine(
                "Última fornada",
                screen.lastIntakeSeasonYear?.let { year ->
                    "$year · ${screen.lastIntakeGeneratedCount ?: 0} jovens"
                },
            )
        }
        if (selected != null) {
            PmCard(
                title = selected.name ?: "Jovem da base",
                highlight = true,
            ) {
                DetailLine(
                    "Potencial estimado",
                    "${selected.estimatedPotential.low}–" +
                        "${selected.estimatedPotential.high}",
                )
                DetailLine("Situação", youthStatusPt(selected.status))
                DetailLine(
                    "Minutos de profissional",
                    selected.professionalMinutes.toString(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(
                        "Promover ao profissional",
                        enabled = !holder.isBusy &&
                            selected.status == YouthStatus.ACADEMY,
                        disabledReason = if (
                            selected.status != YouthStatus.ACADEMY
                        ) {
                            "Só jovem na base pode ser promovido agora."
                        } else {
                            null
                        },
                    ) {
                        holder.careerCommand("Promovendo o jovem…") {
                                career, context, _ ->
                            when (
                                val result = AcademyEngine.promote(
                                    career,
                                    selected.playerId,
                                    context.date.epochDay,
                                )
                            ) {
                                is AcademyEngine.AcademyResult.Success ->
                                    CareerCommandOutcome.Success(
                                        result.career,
                                        "${selected.name ?: "Jovem"} " +
                                            "promovido ao profissional.",
                                    )
                                is AcademyEngine.AcademyResult.Failure ->
                                    CareerCommandOutcome.Failure(result.reason)
                            }
                        }
                    }
                    SecondaryButton("Perfil completo") {
                        holder.fullProfilePlayerId = selected.playerId
                    }
                    SecondaryButton(
                        "Dispensar",
                        enabled = !holder.isBusy &&
                            selected.status == YouthStatus.ACADEMY,
                    ) {
                        releaseCandidate = selected.playerId to
                            (selected.name ?: "este jovem")
                    }
                }
            }
        }
        ScreenSection(screen.youth, Modifier.weight(1f)) { youthRows ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(youthRows, key = { it.playerId.value }) { row ->
                    SimpleRow(
                        title = row.name ?: "Jovem sem nome na base",
                        meta = listOfNotNull(
                            row.position?.labelPt,
                            row.age?.let { "$it anos" },
                            "potencial ${row.estimatedPotential.low}–" +
                                "${row.estimatedPotential.high}",
                            youthStatusPt(row.status),
                            "${row.professionalMinutes} min de profissional",
                        ).joinToString(" · "),
                        trailing = row.overall?.toString(),
                        highlighted = row.playerId == selectedId,
                        onClick = { selectedId = row.playerId },
                    )
                }
            }
        }
    }
    releaseCandidate?.let { (playerId, name) ->
        DecisionDialog(
            title = "Dispensar $name?",
            body = "O jovem sai da base e vira agente livre. " +
                "Não há volta nesta tela.",
            confirmLabel = "Dispensar",
            onConfirm = {
                releaseCandidate = null
                holder.careerCommand("Dispensando o jovem…") {
                        career, _, _ ->
                    when (val result = AcademyEngine.release(career, playerId)) {
                        is AcademyEngine.AcademyResult.Success ->
                            CareerCommandOutcome.Success(
                                result.career,
                                "$name dispensado da base.",
                            )
                        is AcademyEngine.AcademyResult.Failure ->
                            CareerCommandOutcome.Failure(result.reason)
                    }
                }
            },
            onDismiss = { releaseCandidate = null },
        )
    }
}

@Composable
fun MarketScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val clubId = holder.userClubId
    val screen = remember(context.world) { ScreenReadModelBuilder.market(context) }
    val tokens = LocalTokens.current
    var proposalTarget by remember { mutableStateOf<PlayerId?>(null) }
    var counterTarget by remember { mutableStateOf<Long?>(null) }
    val window = MarketEngine.windowAt(context.today)
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            if (window == null) {
                "Janela fechada: propostas de transferência/empréstimo " +
                    "abrem em janeiro e de julho a 1º de setembro. " +
                    "Agente livre continua negociável."
            } else {
                "Janela aberta (${if (window == "JANUARY") "janeiro" else "verão"})."
            },
            style = PmType.bodyStrong,
            color = if (window == null) {
                tokens.warning.toComposeColor()
            } else {
                tokens.success.toComposeColor()
            },
        )
        Text(
            "Negociações",
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.negotiations) { rows ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { row ->
                    PmCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${row.playerName ?: "Jogador"} · " +
                                negotiationKindPt(row.kind),
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        Text(
                            "${row.buyer.name ?: "—"} ← " +
                                "${row.seller?.name ?: "agente livre"} · " +
                                negotiationStatusPt(row.status) +
                                " · taxa ${eur(row.feeEur)} · salário " +
                                "${eur(row.weeklyWageEur)}/sem · " +
                                "${row.contractYears} ano(s) · expira em " +
                                "${PtBrFormat.date(row.expiresDate)} " +
                                "(${row.daysToExpiry} dias)" +
                                if (row.failureReason.isNotBlank()) {
                                    " · ${row.failureReason}"
                                } else {
                                    ""
                                },
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        val open = row.status == NegotiationStatus.OPEN ||
                            row.status == NegotiationStatus.COUNTERED
                        if (open && clubId != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!row.lastOfferFromUserClub) {
                                    PrimaryButton(
                                        "Aceitar",
                                        enabled = !holder.isBusy,
                                    ) {
                                        holder.careerCommand("Aceitando…") {
                                                career, context, pkg ->
                                            marketOutcome(
                                                MarketEngine.accept(
                                                    career, context.date,
                                                    career.seasonYear,
                                                    row.negotiationId, clubId,
                                                    TacticsEngine
                                                        .effectiveBases(
                                                            career, pkg.players,
                                                        ),
                                                    pkg.clubs,
                                                ),
                                                "Proposta aceita.",
                                            )
                                        }
                                    }
                                    SecondaryButton(
                                        "Contraproposta",
                                        enabled = !holder.isBusy,
                                    ) { counterTarget = row.negotiationId }
                                    SecondaryButton(
                                        "Recusar",
                                        enabled = !holder.isBusy,
                                    ) {
                                        holder.careerCommand("Recusando…") {
                                                career, context, _ ->
                                            marketOutcome(
                                                MarketEngine.reject(
                                                    career, context.date,
                                                    row.negotiationId, clubId,
                                                ),
                                                "Proposta recusada.",
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        "Aguardando o outro lado.",
                                        style = PmType.meta,
                                        color = tokens.textSecondary
                                            .toComposeColor(),
                                        modifier = Modifier.weight(1f),
                                    )
                                    SecondaryButton(
                                        "Retirar proposta",
                                        enabled = !holder.isBusy,
                                    ) {
                                        holder.careerCommand("Retirando…") {
                                                career, context, _ ->
                                            marketOutcome(
                                                MarketEngine.withdraw(
                                                    career, context.date,
                                                    row.negotiationId, clubId,
                                                ),
                                                "Proposta retirada; reserva " +
                                                    "liberada.",
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Text(
            "Busca (overall exato; potencial só estimado)",
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.search, Modifier.weight(1f)) { rows ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(rows, key = { it.public.playerId.value }) { row ->
                    Column {
                        PlayerRow(
                            name = row.public.name,
                            meta = "${row.public.position.labelPt} · " +
                                "${row.public.age} anos · " +
                                (row.public.clubName ?: "agente livre") +
                                (row.estimate?.let {
                                    " · potencial ${it.estimatedPotential.low}–" +
                                        "${it.estimatedPotential.high} " +
                                        "(confiança ${it.confidence})"
                                } ?: " · ${row.estimateAbsencePt ?: "sem estimativa"}"),
                            overall = row.public.overall,
                            secondNumberLabel = "encaixe",
                            secondNumber = row.estimate?.presetFit,
                            selected = row.onShortlist,
                            unavailableReason = null,
                            onClick = {
                                holder.fullProfilePlayerId =
                                    row.public.playerId
                            },
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 52.dp),
                        ) {
                            SecondaryButton(
                                "Fazer proposta",
                                enabled = !holder.isBusy && clubId != null,
                            ) { proposalTarget = row.public.playerId }
                            SecondaryButton(
                                if (row.onShortlist) {
                                    "Tirar da shortlist"
                                } else {
                                    "Shortlist"
                                },
                                enabled = !holder.isBusy && clubId != null,
                            ) {
                                holder.careerCommand("Atualizando shortlist…") {
                                        career, context, _ ->
                                    val result = if (row.onShortlist) {
                                        ScoutingEngine.removeFromShortlist(
                                            career, clubId!!,
                                            row.public.playerId,
                                        )
                                    } else {
                                        ScoutingEngine.addToShortlist(
                                            career, context.date, clubId!!,
                                            row.public.playerId,
                                        )
                                    }
                                    scoutingOutcome(
                                        result,
                                        if (row.onShortlist) {
                                            "Fora da shortlist."
                                        } else {
                                            "Na shortlist."
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    proposalTarget?.let { playerId ->
        val row = screen.search.valueOrNull()
            ?.firstOrNull { it.public.playerId == playerId }
        if (row != null && clubId != null) {
            ProposalDialog(
                title = "Proposta por ${row.public.name}",
                freeAgent = row.public.clubId == null,
                initialFeeEur = 0L,
                initialWageEur = 0L,
                onDismiss = { proposalTarget = null },
                onSubmit = { kind, terms ->
                    proposalTarget = null
                    holder.careerCommand("Enviando a proposta…") {
                            career, context, pkg ->
                        marketOutcome(
                            MarketEngine.openNegotiation(
                                career = career,
                                date = context.date,
                                seasonYear = career.seasonYear,
                                kind = kind,
                                playerId = playerId,
                                buyerClubId = clubId,
                                terms = terms,
                                playerBases = TacticsEngine.effectiveBases(
                                    career, pkg.players,
                                ),
                                clubBases = pkg.clubs,
                            ),
                            "Proposta enviada por ${row.public.name}. " +
                                "A resposta aparece em Negociações.",
                        )
                    }
                },
            )
        }
    }
    counterTarget?.let { negotiationId ->
        val row = screen.negotiations.valueOrNull()
            ?.firstOrNull { it.negotiationId == negotiationId }
        if (row != null && clubId != null) {
            ProposalDialog(
                title = "Contraproposta: ${row.playerName ?: "jogador"}",
                freeAgent = row.kind == NegotiationKind.FREE_AGENT,
                fixedKind = row.kind,
                initialFeeEur = row.feeEur,
                initialWageEur = row.weeklyWageEur,
                initialYears = row.contractYears.coerceAtLeast(1),
                onDismiss = { counterTarget = null },
                onSubmit = { _, terms ->
                    counterTarget = null
                    holder.careerCommand("Enviando a contraproposta…") {
                            career, context, pkg ->
                        marketOutcome(
                            MarketEngine.counterOffer(
                                career = career,
                                date = context.date,
                                seasonYear = career.seasonYear,
                                negotiationId = negotiationId,
                                fromClubId = clubId,
                                terms = terms,
                                playerBases = TacticsEngine.effectiveBases(
                                    career, pkg.players,
                                ),
                                clubBases = pkg.clubs,
                            ),
                            "Contraproposta enviada.",
                        )
                    }
                },
            )
        }
    }
}

private fun marketOutcome(
    result: MarketEngine.MarketResult,
    detail: String,
): CareerCommandOutcome = when (result) {
    is MarketEngine.MarketResult.Success ->
        CareerCommandOutcome.Success(result.career, detail)
    is MarketEngine.MarketResult.Failure ->
        CareerCommandOutcome.Failure(result.reason)
}

private fun scoutingOutcome(
    result: ScoutingResult,
    detail: String,
): CareerCommandOutcome = when (result) {
    is ScoutingResult.Success ->
        CareerCommandOutcome.Success(result.career, detail)
    is ScoutingResult.Failure ->
        CareerCommandOutcome.Failure(result.error.message)
}

/**
 * Fluxo básico de proposta: tipo, taxa, salário e anos, com custo
 * plurianual visível antes de enviar. Parcelas/cláusula ficam fora desta
 * frente (termos padrão do núcleo), declarado no diálogo.
 */
@Composable
private fun ProposalDialog(
    title: String,
    freeAgent: Boolean,
    fixedKind: NegotiationKind? = null,
    initialFeeEur: Long,
    initialWageEur: Long,
    initialYears: Int = 3,
    onDismiss: () -> Unit,
    onSubmit: (NegotiationKind, NegotiationTerms) -> Unit,
) {
    val tokens = LocalTokens.current
    var kind by remember {
        mutableStateOf(
            fixedKind ?: if (freeAgent) {
                NegotiationKind.FREE_AGENT
            } else {
                NegotiationKind.TRANSFER
            },
        )
    }
    var feeText by remember { mutableStateOf(initialFeeEur.toString()) }
    var wageText by remember { mutableStateOf(initialWageEur.toString()) }
    var years by remember { mutableStateOf(initialYears) }
    val fee = feeText.toLongOrNull() ?: 0L
    val wage = wageText.toLongOrNull() ?: 0L
    val multiYearCost = fee + wage * 52L * years
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated.toComposeColor(),
        title = {
            Text(title, style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor())
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (fixedKind == null) {
                    ChipRow(
                        options = if (freeAgent) {
                            listOf(NegotiationKind.FREE_AGENT)
                        } else {
                            listOf(
                                NegotiationKind.TRANSFER,
                                NegotiationKind.LOAN,
                            )
                        },
                        selected = kind,
                        label = { negotiationKindPt(it) },
                        onSelect = { kind = it },
                    )
                }
                if (kind != NegotiationKind.FREE_AGENT) {
                    PmTextField("Taxa (€)", feeText, numeric = true) {
                        feeText = it.filter { ch -> ch.isDigit() }
                    }
                }
                PmTextField("Salário semanal (€)", wageText, numeric = true) {
                    wageText = it.filter { ch -> ch.isDigit() }
                }
                StepperField(
                    label = "Anos de contrato",
                    valueText = years.toString(),
                    onMinus = { years = (years - 1).coerceAtLeast(1) },
                    onPlus = { years = (years + 1).coerceAtMost(5) },
                )
                Text(
                    "Custo plurianual: ${eur(multiYearCost)} " +
                        "(taxa + salário de $years ano(s)). " +
                        "Parcelas e cláusula não entram nesta proposta.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        },
        confirmButton = {
            PrimaryButton("Enviar proposta") {
                onSubmit(
                    kind,
                    NegotiationTerms(
                        feeEur = if (kind == NegotiationKind.FREE_AGENT) {
                            0L
                        } else {
                            fee
                        },
                        upfrontEur = if (
                            kind == NegotiationKind.FREE_AGENT
                        ) {
                            0L
                        } else {
                            fee
                        },
                        weeklyWageEur = wage,
                        contractYears = years,
                    ),
                )
            }
        },
        dismissButton = { SecondaryButton("Cancelar", onClick = onDismiss) },
    )
}

@Composable
fun ScoutingScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val clubId = holder.userClubId
    val screen = remember(context.world) { ScreenReadModelBuilder.scouting(context) }
    val tokens = LocalTokens.current
    var hireOpen by remember { mutableStateOf(false) }
    var missionScoutId by remember { mutableStateOf<String?>(null) }
    var fireCandidate by remember { mutableStateOf<Pair<String, String>?>(null) }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Olheiros",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                "Contratar olheiro",
                enabled = !holder.isBusy && clubId != null,
            ) { hireOpen = true }
        }
        ScreenSection(screen.scouts) { rows ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { row ->
                    PmCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            row.name,
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        Text(
                            "nível ${row.level} · " +
                                scoutSpecialtyPt(row.specialty) +
                                " · região ${row.regionCode} · " +
                                "${eur(row.weeklyWageEur)}/sem · contrato " +
                                "até ${row.contractUntilSeasonYear}" +
                                if (row.activeMissionId != null) {
                                    " · em missão"
                                } else {
                                    ""
                                },
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        if (clubId != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SecondaryButton(
                                    "Nova missão",
                                    enabled = !holder.isBusy &&
                                        row.activeMissionId == null,
                                ) { missionScoutId = row.scoutId }
                                SecondaryButton(
                                    "Dispensar",
                                    enabled = !holder.isBusy,
                                ) {
                                    fireCandidate = row.scoutId to row.name
                                }
                            }
                        }
                    }
                }
            }
        }
        Text(
            "Missões",
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.missions) { rows ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.forEach { row ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.weight(1f)) {
                            SimpleRow(
                                title = "${row.scoutName ?: "Olheiro"} · " +
                                    row.regionCode,
                                meta = listOfNotNull(
                                    row.position?.labelPt,
                                    scoutSpecialtyPt(row.specialty),
                                    "termina em ${PtBrFormat.date(row.endsDate)}",
                                    "${row.daysRemaining} dias restantes",
                                    "${row.targetCount} alvo(s)",
                                    if (row.completed) "concluída" else null,
                                ).joinToString(" · "),
                            )
                        }
                        if (!row.completed && clubId != null) {
                            SecondaryButton(
                                "Cancelar",
                                enabled = !holder.isBusy,
                            ) {
                                holder.careerCommand("Cancelando a missão…") {
                                        career, _, _ ->
                                    scoutingOutcome(
                                        ScoutingEngine.cancelMission(
                                            career, clubId, row.missionId,
                                        ),
                                        "Missão cancelada.",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Text(
            "Relatórios recentes",
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.reports, Modifier.weight(1f)) { rows ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(rows, key = { it.reportId }) { row ->
                    Column {
                        SimpleRow(
                            title = row.playerName ?: "Jogador",
                            meta = listOfNotNull(
                                row.position?.labelPt,
                                "potencial ${row.estimatedPotential.low}–" +
                                    "${row.estimatedPotential.high}",
                                "confiança ${row.confidence}",
                                "encaixe ${row.presetFit}",
                                row.recommendation.toString(),
                            ).joinToString(" · "),
                            trailing = row.overall.toString(),
                            onClick = {
                                holder.fullProfilePlayerId = row.playerId
                            },
                        )
                        if (clubId != null) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp),
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                SecondaryButton(
                                    "Adicionar à shortlist",
                                    enabled = !holder.isBusy,
                                ) {
                                    holder.careerCommand(
                                        "Adicionando à shortlist…",
                                    ) { career, context, _ ->
                                        scoutingOutcome(
                                            ScoutingEngine.addToShortlist(
                                                career, context.date, clubId,
                                                row.playerId,
                                            ),
                                            "Na shortlist.",
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Text(
            "Shortlist",
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.shortlist) { rows ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.forEach { row ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.weight(1f)) {
                            SimpleRow(
                                title = row.name,
                                meta = "${row.position.labelPt} · " +
                                    "potencial ${row.estimatedPotential.low}–" +
                                    "${row.estimatedPotential.high} · " +
                                    "confiança ${row.confidence} · " +
                                    "prioridade ${row.shortlistPriority ?: "—"}",
                                trailing = row.overall.toString(),
                                onClick = {
                                    holder.fullProfilePlayerId = row.playerId
                                },
                            )
                        }
                        if (clubId != null) {
                            SecondaryButton("−", enabled = !holder.isBusy) {
                                holder.careerCommand("Ajustando prioridade…") {
                                        career, _, _ ->
                                    scoutingOutcome(
                                        ScoutingEngine.setShortlistPriority(
                                            career, clubId, row.playerId,
                                            ((row.shortlistPriority ?: 3) - 1)
                                                .coerceAtLeast(1),
                                        ),
                                        "Prioridade ajustada.",
                                    )
                                }
                            }
                            SecondaryButton("+", enabled = !holder.isBusy) {
                                holder.careerCommand("Ajustando prioridade…") {
                                        career, _, _ ->
                                    scoutingOutcome(
                                        ScoutingEngine.setShortlistPriority(
                                            career, clubId, row.playerId,
                                            ((row.shortlistPriority ?: 3) + 1)
                                                .coerceAtMost(5),
                                        ),
                                        "Prioridade ajustada.",
                                    )
                                }
                            }
                            SecondaryButton(
                                "Remover",
                                enabled = !holder.isBusy,
                            ) {
                                holder.careerCommand("Removendo…") {
                                        career, _, _ ->
                                    scoutingOutcome(
                                        ScoutingEngine.removeFromShortlist(
                                            career, clubId, row.playerId,
                                        ),
                                        "Fora da shortlist.",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (hireOpen && clubId != null) {
        HireScoutDialog(
            onDismiss = { hireOpen = false },
            onSubmit = { name, level, specialty, region, years ->
                hireOpen = false
                holder.careerCommand("Contratando o olheiro…") {
                        career, context, _ ->
                    scoutingOutcome(
                        ScoutingEngine.hireScout(
                            career, context.date, clubId, name, level,
                            specialty, region, years,
                        ),
                        "Olheiro $name contratado.",
                    )
                }
            },
        )
    }
    missionScoutId?.let { scoutId ->
        if (clubId != null) {
            MissionDialog(
                onDismiss = { missionScoutId = null },
                onSubmit = { region, position, specialty, days ->
                    missionScoutId = null
                    holder.careerCommand("Iniciando a missão…") {
                            career, context, _ ->
                        scoutingOutcome(
                            ScoutingEngine.startMission(
                                career = career,
                                date = context.date,
                                clubId = clubId,
                                scoutId = scoutId,
                                regionCode = region,
                                position = position,
                                specialty = specialty,
                                durationDays = days,
                            ),
                            "Missão iniciada em $region por $days dias.",
                        )
                    }
                },
            )
        }
    }
    fireCandidate?.let { (scoutId, name) ->
        DecisionDialog(
            title = "Dispensar $name?",
            body = "O olheiro sai da comissão e a missão dele é encerrada.",
            confirmLabel = "Dispensar",
            onConfirm = {
                fireCandidate = null
                if (clubId != null) {
                    holder.careerCommand("Dispensando o olheiro…") {
                            career, context, _ ->
                        scoutingOutcome(
                            ScoutingEngine.fireScout(
                                career, clubId, scoutId, context.date,
                            ),
                            "$name dispensado.",
                        )
                    }
                }
            },
            onDismiss = { fireCandidate = null },
        )
    }
}

@Composable
private fun HireScoutDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, Int, ScoutSpecialty, String, Int) -> Unit,
) {
    val tokens = LocalTokens.current
    var name by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(3) }
    var specialty by remember { mutableStateOf(ScoutSpecialty.GENERAL) }
    var region by remember { mutableStateOf("WORLD") }
    var years by remember { mutableStateOf(2) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated.toComposeColor(),
        title = {
            Text("Contratar olheiro", style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor())
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PmTextField("Nome do olheiro", name) { name = it }
                StepperField(
                    "Nível (1–5)", level.toString(),
                    onMinus = { level = (level - 1).coerceAtLeast(1) },
                    onPlus = { level = (level + 1).coerceAtMost(5) },
                )
                ChipRow(
                    options = ScoutSpecialty.entries,
                    selected = specialty,
                    label = { scoutSpecialtyPt(it) },
                    onSelect = { specialty = it },
                )
                PmTextField("Região (código, ex.: WORLD, BRA, ENG)", region) {
                    region = it.uppercase()
                }
                StepperField(
                    "Anos de contrato", years.toString(),
                    onMinus = { years = (years - 1).coerceAtLeast(1) },
                    onPlus = { years = (years + 1).coerceAtMost(5) },
                )
                Text(
                    "Salário estimado: " +
                        eur(
                            ScoutingEngine.weeklyWageEur(
                                level, specialty, region.ifBlank { "WORLD" },
                            ),
                        ) + "/semana, na folha única da comissão.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        },
        confirmButton = {
            PrimaryButton(
                "Contratar",
                enabled = name.isNotBlank() && region.isNotBlank(),
                disabledReason = if (name.isBlank()) {
                    "Dê um nome ao olheiro."
                } else {
                    null
                },
            ) { onSubmit(name.trim(), level, specialty, region.trim(), years) }
        },
        dismissButton = { SecondaryButton("Cancelar", onClick = onDismiss) },
    )
}

@Composable
private fun MissionDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, Position?, ScoutSpecialty, Int) -> Unit,
) {
    val tokens = LocalTokens.current
    var region by remember { mutableStateOf("WORLD") }
    var position by remember { mutableStateOf<Position?>(null) }
    var specialty by remember { mutableStateOf(ScoutSpecialty.GENERAL) }
    var days by remember { mutableStateOf(14) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated.toComposeColor(),
        title = {
            Text("Nova missão", style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor())
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PmTextField("Região (código, ex.: WORLD, BRA, ENG)", region) {
                    region = it.uppercase()
                }
                Text(
                    "Posição procurada (opcional)",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                ChipRow(
                    options = listOf<Position?>(null) + Position.entries,
                    selected = position,
                    label = { it?.labelPt ?: "Qualquer" },
                    onSelect = { position = it },
                )
                ChipRow(
                    options = ScoutSpecialty.entries,
                    selected = specialty,
                    label = { scoutSpecialtyPt(it) },
                    onSelect = { specialty = it },
                )
                StepperField(
                    "Duração (dias)", days.toString(),
                    onMinus = { days = (days - 7).coerceAtLeast(7) },
                    onPlus = { days = (days + 7).coerceAtMost(56) },
                )
            }
        },
        confirmButton = {
            PrimaryButton(
                "Iniciar missão",
                enabled = region.isNotBlank(),
            ) { onSubmit(region.trim(), position, specialty, days) }
        },
        dismissButton = { SecondaryButton("Cancelar", onClick = onDismiss) },
    )
}

@Composable
fun FinancesScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world) { ScreenReadModelBuilder.finances(context) }
    val tokens = LocalTokens.current
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenSection(screen.finances) { finances ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PmCard(
                    title = "Saldo",
                    highlight = true,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        signedEur(finances.balanceEur),
                        style = PmType.bigNumber,
                        color = if (finances.balanceEur < 0) {
                            tokens.error.toComposeColor()
                        } else {
                            tokens.textPrimary.toComposeColor()
                        },
                    )
                    Text(
                        "saúde financeira: ${finances.health}",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                }
                PmCard(
                    title = "Orçamento de transferência",
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        eur(finances.transferBudgetEur),
                        style = PmType.bigNumber,
                        color = tokens.textPrimary.toComposeColor(),
                    )
                }
                PmCard(
                    title = "Margem salarial semanal",
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        signedEur(finances.wageMarginWeeklyEur),
                        style = PmType.bigNumber,
                        color = tokens.textPrimary.toComposeColor(),
                    )
                    Text(
                        "folha atual ${eur(finances.currentWeeklyWageBillEur)}" +
                            " de ${eur(finances.wageBudgetWeeklyEur)}",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                }
            }
        }
        Text(
            "Lançamentos recentes",
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.recentLedger, Modifier.weight(1f)) { rows ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(rows, key = { it.key }) { row ->
                    SimpleRow(
                        title = row.detail.ifBlank { row.type.toString() },
                        meta = "${PtBrFormat.date(row.date)} · saldo após " +
                            eur(row.balanceAfterEur),
                        trailing = signedEur(row.amountEur),
                    )
                }
            }
        }
    }
}

@Composable
fun BoardScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world) { ScreenReadModelBuilder.board(context) }
    ScreenSection(screen.board, Modifier.fillMaxSize()) { board ->
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PmCard(
                    title = "Confiança",
                    highlight = true,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        board.confidence.toString(),
                        style = PmType.bigNumber,
                        color = LocalTokens.current.textPrimary.toComposeColor(),
                    )
                    Text(
                        board.pressureReason,
                        style = PmType.meta,
                        color = LocalTokens.current.textSecondary.toComposeColor(),
                    )
                }
                PmCard(title = "Diretoria", modifier = Modifier.weight(1f)) {
                    DetailLine("Paciência", board.patience.toString())
                    DetailLine("Ambição", board.ambition.toString())
                    DetailLine("Torcida", board.fanSupport.toString())
                    DetailLine("Pressão", board.pressureLevel.toString())
                    DetailLine(
                        "Ultimato até",
                        board.ultimatumDeadlineDate?.let { PtBrFormat.date(it) },
                    )
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(board.objectives, key = { it.objectiveId }) { objective ->
                    SimpleRow(
                        title = objective.title,
                        meta = "${objective.description} · prazo " +
                            "${PtBrFormat.date(objective.deadlineDate)} · " +
                            objective.status.toString() +
                            if (objective.atRisk) " · em risco" else "",
                        trailing = objective.targetValue.toString(),
                    )
                }
                item {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "O que moveu a confiança",
                        style = PmType.blockTitle,
                        color = LocalTokens.current.textPrimary.toComposeColor(),
                    )
                }
                items(
                    board.confidenceExplanation,
                    key = { it.date.epochDay.toString() + it.description },
                ) { event ->
                    SimpleRow(
                        title = event.description,
                        meta = PtBrFormat.date(event.date),
                        trailing = "${event.confidenceBefore} → " +
                            "${event.confidenceAfter}",
                    )
                }
            }
        }
    }
}

@Composable
fun StaffScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val clubId = holder.userClubId
    val screen = remember(context.world) { ScreenReadModelBuilder.staff(context) }
    val tokens = LocalTokens.current
    var hireRole by remember { mutableStateOf<StaffRole?>(null) }
    var fireCandidate by remember { mutableStateOf<Pair<String, String>?>(null) }
    var renewCandidate by remember {
        mutableStateOf<Triple<String, String, Long>?>(null)
    }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PmCard(title = "Custo semanal total da comissão") {
            Text(
                eur(screen.totalWeeklyWageEur),
                style = PmType.bigNumber,
                color = tokens.textPrimary.toComposeColor(),
            )
            if (screen.vacantRoles.isNotEmpty()) {
                Text(
                    "Papéis vagos: " + screen.vacantRoles
                        .joinToString(", ") { staffRolePt(it) },
                    style = PmType.body,
                    color = tokens.warning.toComposeColor(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    screen.vacantRoles.forEach { role ->
                        SecondaryButton(
                            "Contratar ${staffRolePt(role)}",
                            enabled = !holder.isBusy && clubId != null,
                        ) { hireRole = role }
                    }
                }
            }
        }
        ScreenSection(screen.members, Modifier.weight(1f)) { rows ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(rows, key = { it.memberId }) { row ->
                    PmCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            row.name,
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        Text(
                            "${staffRolePt(row.role)} · qualidade " +
                                "${row.quality} · " +
                                staffSpecialtyPt(row.specialty) +
                                " · ${eur(row.weeklyWageEur)}/sem · " +
                                "contrato até ${row.contractUntilSeasonYear}",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        if (clubId != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SecondaryButton(
                                    "Renovar",
                                    enabled = !holder.isBusy,
                                ) {
                                    renewCandidate = Triple(
                                        row.memberId, row.name,
                                        row.weeklyWageEur,
                                    )
                                }
                                SecondaryButton(
                                    "Demitir",
                                    enabled = !holder.isBusy,
                                ) {
                                    fireCandidate = row.memberId to row.name
                                }
                                if (row.role != StaffRole.SCOUT) {
                                    SecondaryButton(
                                        "Ver candidatos",
                                        enabled = !holder.isBusy,
                                    ) { hireRole = row.role }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    hireRole?.let { role ->
        if (clubId != null) {
            StaffCandidatesDialog(
                holder = holder,
                role = role,
                onDismiss = { hireRole = null },
                onHire = { candidate, seasons ->
                    hireRole = null
                    holder.careerCommand("Contratando para a comissão…") {
                            career, context, _ ->
                        managementOutcome(
                            ManagementEngine.hireStaff(
                                career, context, clubId, candidate, seasons,
                            ),
                            "${candidate.name} contratado como " +
                                staffRolePt(role) + ".",
                        )
                    }
                },
            )
        }
    }
    fireCandidate?.let { (memberId, name) ->
        val member = context.world.career.management.staff.members[memberId]
        val severance = member?.let {
            StaffEngine.severanceEur(it, context.today.epochDay)
        }
        DecisionDialog(
            title = "Demitir $name?",
            body = "Indenização estimada: " +
                (severance?.let { eur(it) } ?: "a calcular pelo núcleo") +
                ". O papel fica vago até nova contratação.",
            confirmLabel = "Demitir",
            onConfirm = {
                fireCandidate = null
                if (clubId != null) {
                    holder.careerCommand("Demitindo…") { career, context, _ ->
                        managementOutcome(
                            ManagementEngine.fireStaff(
                                career, context, clubId, memberId,
                            ),
                            "$name demitido da comissão.",
                        )
                    }
                }
            },
            onDismiss = { fireCandidate = null },
        )
    }
    renewCandidate?.let { (memberId, name, currentWage) ->
        RenewStaffDialog(
            name = name,
            currentWageEur = currentWage,
            onDismiss = { renewCandidate = null },
            onSubmit = { extraSeasons, newWage ->
                renewCandidate = null
                if (clubId != null) {
                    holder.careerCommand("Renovando o contrato…") {
                            career, context, _ ->
                        managementOutcome(
                            ManagementEngine.renewStaff(
                                career, context, clubId, memberId,
                                extraSeasons, newWage,
                            ),
                            "Contrato de $name renovado.",
                        )
                    }
                }
            },
        )
    }
}

private fun managementOutcome(
    result: ManagementCommandResult,
    detail: String,
): CareerCommandOutcome = when (result) {
    is ManagementCommandResult.Success ->
        CareerCommandOutcome.Success(
            result.career,
            result.detail.ifBlank { detail },
        )
    is ManagementCommandResult.Failure ->
        CareerCommandOutcome.Failure(result.error.message)
}

@Composable
private fun StaffCandidatesDialog(
    holder: AppHolder,
    role: StaffRole,
    onDismiss: () -> Unit,
    onHire: (StaffCandidate, Int) -> Unit,
) {
    val tokens = LocalTokens.current
    val world = holder.world
    val context = holder.managementContext()
    val clubId = holder.userClubId
    var seasons by remember { mutableStateOf(2) }
    val candidates = remember(world, role) {
        if (world == null || context == null || clubId == null) {
            emptyList()
        } else {
            ManagementEngine.staffCandidates(
                world.career, context, clubId, role,
            )
        }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated.toComposeColor(),
        title = {
            Text(
                "Candidatos: ${staffRolePt(role)}",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StepperField(
                    "Temporadas de contrato", seasons.toString(),
                    onMinus = { seasons = (seasons - 1).coerceAtLeast(1) },
                    onPlus = { seasons = (seasons + 1).coerceAtMost(5) },
                )
                if (candidates.isEmpty()) {
                    EmptyState("Nenhum candidato disponível para o papel.")
                }
                LazyColumn(
                    Modifier.height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(candidates, key = { it.candidateId }) { candidate ->
                        PmCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                candidate.name,
                                style = PmType.bodyStrong,
                                color = tokens.textPrimary.toComposeColor(),
                            )
                            Text(
                                "qualidade ${candidate.quality} · " +
                                    staffSpecialtyPt(candidate.specialty) +
                                    " · ${eur(candidate.weeklyWageEur)}/sem" +
                                    " · luvas " +
                                    eur(candidate.effectiveSigningBonusEur),
                                style = PmType.meta,
                                color = tokens.textSecondary.toComposeColor(),
                            )
                            PrimaryButton(
                                "Contratar",
                                enabled = !holder.isBusy,
                            ) { onHire(candidate, seasons) }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { SecondaryButton("Fechar", onClick = onDismiss) },
    )
}

@Composable
private fun RenewStaffDialog(
    name: String,
    currentWageEur: Long,
    onDismiss: () -> Unit,
    onSubmit: (Int, Long) -> Unit,
) {
    val tokens = LocalTokens.current
    var extraSeasons by remember { mutableStateOf(1) }
    var wageText by remember { mutableStateOf(currentWageEur.toString()) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated.toComposeColor(),
        title = {
            Text("Renovar: $name", style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor())
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StepperField(
                    "Temporadas a mais", extraSeasons.toString(),
                    onMinus = {
                        extraSeasons = (extraSeasons - 1).coerceAtLeast(1)
                    },
                    onPlus = {
                        extraSeasons = (extraSeasons + 1).coerceAtMost(5)
                    },
                )
                PmTextField(
                    "Novo salário semanal (€)", wageText, numeric = true,
                ) { wageText = it.filter { ch -> ch.isDigit() } }
                Text(
                    "Salário atual: ${eur(currentWageEur)}/semana. " +
                        "Redução não é aceita pelo núcleo.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        },
        confirmButton = {
            PrimaryButton("Renovar") {
                onSubmit(extraSeasons, wageText.toLongOrNull() ?: currentWageEur)
            }
        },
        dismissButton = { SecondaryButton("Cancelar", onClick = onDismiss) },
    )
}

@Composable
fun ManagerHistoryScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world) {
        ScreenReadModelBuilder.managerHistory(context)
    }
    val tokens = LocalTokens.current
    var offerDecision by remember {
        mutableStateOf<Triple<String, String, Boolean>?>(null)
    }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenSection(screen.history) { history ->
            PmCard(title = history.managerName, highlight = true) {
                DetailLine("Reputação", history.reputation.toString())
                DetailLine("Clube atual", history.currentClub?.name)
                DetailLine(
                    "Jogos",
                    "${history.totalMatches} · ${history.totalWins}V " +
                        "${history.totalDraws}E ${history.totalLosses}D",
                )
                DetailLine("Títulos", history.titles.toString())
                history.tenures.forEach { tenure ->
                    DetailLine(
                        tenure.clubName,
                        PtBrFormat.date(tenure.startedDate) + " → " +
                            (tenure.endedDate?.let { PtBrFormat.date(it) }
                                ?: "atual"),
                    )
                }
                history.seasons.forEach { season ->
                    DetailLine(
                        "${season.clubName} · ${season.seasonYear}",
                        listOfNotNull(
                            season.finalPosition?.let { "${it}º" },
                            if (season.champion) "campeão" else null,
                            if (season.promoted) "acesso" else null,
                            if (season.relegated) "rebaixado" else null,
                            "${season.matches}J ${season.wins}V " +
                                "${season.draws}E ${season.losses}D",
                        ).joinToString(" · "),
                    )
                }
                history.awards.forEach { DetailLine("Prêmio", it) }
                history.records.forEach { DetailLine("Recorde", it) }
            }
        }
        Text(
            "Propostas pendentes",
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        ScreenSection(screen.pendingOffers, Modifier.weight(1f)) { rows ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(rows, key = { it.offerId }) { row ->
                    PmCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            row.clubName,
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        Text(
                            "${row.objectiveSummary} · " +
                                "${eur(row.weeklySalaryEur)}/sem · " +
                                "${row.contractYears} ano(s) · expira em " +
                                "${PtBrFormat.date(row.expiresDate)} " +
                                "(${row.daysToExpiry} dias)",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(
                                "Aceitar proposta",
                                enabled = !holder.isBusy,
                            ) {
                                offerDecision =
                                    Triple(row.offerId, row.clubName, true)
                            }
                            SecondaryButton(
                                "Recusar",
                                enabled = !holder.isBusy,
                            ) {
                                offerDecision =
                                    Triple(row.offerId, row.clubName, false)
                            }
                        }
                    }
                }
            }
        }
    }
    offerDecision?.let { (offerId, clubName, accept) ->
        DecisionDialog(
            title = if (accept) {
                "Aceitar o $clubName?"
            } else {
                "Recusar o $clubName?"
            },
            body = if (accept) {
                "Você assume o $clubName e a entrevista com o presidente " +
                    "fica pendente nas mensagens/objetivos."
            } else {
                "A proposta é recusada e registrada; o clube entra em " +
                    "espera antes de procurar de novo."
            },
            confirmLabel = if (accept) "Aceitar" else "Recusar",
            onConfirm = {
                offerDecision = null
                holder.careerCommand(
                    if (accept) "Aceitando a proposta…" else "Recusando…",
                ) { career, context, _ ->
                    managementOutcome(
                        ManagementEngine.respondJobOffer(
                            career, context, offerId, accept,
                        ),
                        if (accept) {
                            "Você assumiu o $clubName."
                        } else {
                            "Proposta do $clubName recusada."
                        },
                    )
                }
            },
            onDismiss = { offerDecision = null },
        )
    }
}

@Composable
fun SettingsScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world, holder.slots) {
        ScreenReadModelBuilder.settings(context, holder.slots)
    }
    val tokens = LocalTokens.current
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Tema (vale na hora)",
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(screen.availableThemes, key = { it.id }) { theme ->
                val selected = theme.id == holder.theme.id
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .clip(RoundedCornerShape(PmLayout.cardRadius))
                        .background(theme.tokens.surface.toComposeColor())
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) {
                                theme.tokens.accent.toComposeColor()
                            } else {
                                theme.tokens.border.toComposeColor()
                            },
                            RoundedCornerShape(PmLayout.cardRadius),
                        )
                        .clickable { holder.selectTheme(theme) }
                        .padding(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            theme.displayName,
                            style = PmType.bodyStrong,
                            color = theme.tokens.textPrimary.toComposeColor(),
                        )
                        Box(
                            Modifier
                                .width(28.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(theme.tokens.accent.toComposeColor()),
                        )
                    }
                }
            }
        }
        PmCard(title = "Treinador") {
            DetailLine("Nome", screen.managerName)
            DetailLine(
                "Avatar",
                if (screen.selectedAvatar == null) {
                    "padrão (carreira sem avatar gravado)"
                } else {
                    "personalizado"
                },
            )
        }
        PmCard(title = "Pacote de dados") {
            DetailLine(
                "Versão de conteúdo",
                holder.dataPackage?.contentVersion?.toString(),
            )
            DetailLine(
                "Clubes / jogadores",
                holder.dataPackage?.let {
                    "${it.clubs.size} / ${it.players.size}"
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(
                "Carreiras: exportar / importar",
                onClick = holder::openSlotsFromCareer,
            )
            SecondaryButton(
                "Salvar e voltar ao menu",
                onClick = holder::exitToMenu,
            )
        }
    }
}

@Composable
fun EditorScreen(holder: AppHolder) {
    val pkg = holder.dataPackage ?: return EmptyState("Pacote não carregado.")
    val dataPackage = holder.editedPackage ?: pkg.dataPackage
    val screen = remember(dataPackage) {
        com.kaiser.promanager.core.presentation.readmodel.EditorScreen
            .from(dataPackage)
    }
    val tokens = LocalTokens.current
    var playerQuery by remember { mutableStateOf("") }
    var clubQuery by remember { mutableStateOf("") }
    var selectedPlayerId by remember { mutableStateOf<String?>(null) }
    var selectedClubId by remember { mutableStateOf<String?>(null) }
    val playerMatches = remember(dataPackage, playerQuery) {
        if (playerQuery.isBlank()) {
            emptyList()
        } else {
            dataPackage.players
                .filter { it.name.contains(playerQuery, ignoreCase = true) }
                .take(12)
        }
    }
    val clubMatches = remember(dataPackage, clubQuery) {
        if (clubQuery.isBlank()) {
            emptyList()
        } else {
            dataPackage.clubs
                .filter { it.name.contains(clubQuery, ignoreCase = true) }
                .take(12)
        }
    }
    val selectedPlayer = dataPackage.players
        .firstOrNull { it.id == selectedPlayerId }
    val selectedClub = dataPackage.clubs
        .firstOrNull { it.id == selectedClubId }
    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            PmCard(title = "Pacote em uso", highlight = true) {
                DetailLine("Pacote", screen.packageId)
                DetailLine("Temporada", screen.season)
                DetailLine(
                    "Versão de conteúdo",
                    screen.contentVersion.toString() +
                        if (holder.editedPackage != null) {
                            " (editado nesta sessão)"
                        } else {
                            ""
                        },
                )
                DetailLine("Clubes", screen.clubCount.toString())
                DetailLine("Jogadores", screen.playerCount.toString())
                DetailLine("Agentes livres", screen.freeAgentCount.toString())
                DetailLine(
                    "Exceções de elenco declaradas",
                    screen.squadExceptionCount.toString(),
                )
                DetailLine(
                    "Aposentados declarados",
                    screen.retiredPlayerCount.toString(),
                )
                Text(
                    "Edição gera pacote versionado e validado pelo núcleo, " +
                        "vale na próxima abertura do app e nunca toca em " +
                        "save existente.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                if (holder.editedPackage != null) {
                    SecondaryButton(
                        "Restaurar pacote original",
                        enabled = !holder.isBusy,
                        onClick = holder::restoreOriginalPackage,
                    )
                }
            }
        }
        item {
            PmCard(title = "Editar jogador") {
                PmTextField("Buscar jogador pelo nome", playerQuery) {
                    playerQuery = it
                }
                playerMatches.forEach { player ->
                    SimpleRow(
                        title = player.name,
                        meta = "${player.primaryPosition.labelPt} · " +
                            "${player.age} anos · overall ${player.overall} · " +
                            "potencial ${player.potential}",
                        highlighted = player.id == selectedPlayerId,
                        onClick = { selectedPlayerId = player.id },
                    )
                }
                if (selectedPlayer != null) {
                    EditPlayerForm(
                        holder = holder,
                        playerId = selectedPlayer.id,
                        playerName = selectedPlayer.name,
                        initialOverall = selectedPlayer.overall,
                        initialPotential = selectedPlayer.potential,
                        initialValueEur = selectedPlayer.marketValueEur,
                        initialWageEur = selectedPlayer.weeklyWageEur,
                        initialContractUntil =
                            selectedPlayer.contractUntilSeasonYear,
                        currentClubName = dataPackage.clubs
                            .firstOrNull { it.id == selectedPlayer.clubId }
                            ?.name,
                    )
                }
            }
        }
        item {
            PmCard(title = "Editar clube") {
                PmTextField("Buscar clube pelo nome", clubQuery) {
                    clubQuery = it
                }
                clubMatches.forEach { club ->
                    SimpleRow(
                        title = club.name,
                        meta = "reputação ${club.reputation} · orçamento " +
                            eur(club.transferBudgetEur),
                        highlighted = club.id == selectedClubId,
                        onClick = { selectedClubId = club.id },
                    )
                }
                if (selectedClub != null) {
                    EditClubForm(
                        holder = holder,
                        clubId = selectedClub.id,
                        initialName = selectedClub.name,
                        initialReputation = selectedClub.reputation,
                        initialBudgetEur = selectedClub.transferBudgetEur,
                    )
                }
            }
        }
        item {
            Text(
                "Ligas do pacote",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
        }
        item {
            ScreenSection(screen.leagues) { rows ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    rows.forEach { row ->
                        SimpleRow(
                            title = row.name,
                            meta = "${row.clubCount} clubes",
                            trailing = "${row.playerCount} jog.",
                        )
                    }
                }
            }
        }
        if (screen.changelog.isNotEmpty()) {
            item {
                PmCard(title = "Changelog do pacote") {
                    screen.changelog.takeLast(8).forEach { entry ->
                        Text(
                            "• $entry",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditPlayerForm(
    holder: AppHolder,
    playerId: String,
    playerName: String,
    initialOverall: Int,
    initialPotential: Int,
    initialValueEur: Long,
    initialWageEur: Long,
    initialContractUntil: Int,
    currentClubName: String?,
) {
    var overall by remember(playerId) { mutableStateOf(initialOverall) }
    var potential by remember(playerId) { mutableStateOf(initialPotential) }
    var valueText by remember(playerId) {
        mutableStateOf(initialValueEur.toString())
    }
    var wageText by remember(playerId) {
        mutableStateOf(initialWageEur.toString())
    }
    var contractUntil by remember(playerId) {
        mutableStateOf(initialContractUntil)
    }
    var makeFreeAgent by remember(playerId) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "$playerName · clube atual: ${currentClubName ?: "agente livre"}",
            style = PmType.bodyStrong,
            color = LocalTokens.current.textPrimary.toComposeColor(),
        )
        StepperField(
            "Overall", overall.toString(),
            onMinus = { overall = (overall - 1).coerceAtLeast(1) },
            onPlus = { overall = (overall + 1).coerceAtMost(99) },
        )
        StepperField(
            "Potencial", potential.toString(),
            onMinus = { potential = (potential - 1).coerceAtLeast(1) },
            onPlus = { potential = (potential + 1).coerceAtMost(99) },
        )
        PmTextField("Valor de mercado (€)", valueText, numeric = true) {
            valueText = it.filter { ch -> ch.isDigit() }
        }
        PmTextField("Salário semanal (€)", wageText, numeric = true) {
            wageText = it.filter { ch -> ch.isDigit() }
        }
        StepperField(
            "Contrato até (ano da temporada)", contractUntil.toString(),
            onMinus = { contractUntil -= 1 },
            onPlus = { contractUntil += 1 },
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Virar agente livre",
                style = PmType.body,
                color = LocalTokens.current.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
            SecondaryButton(if (makeFreeAgent) "Sim" else "Não") {
                makeFreeAgent = !makeFreeAgent
            }
        }
        PrimaryButton("Aplicar edição do jogador", enabled = !holder.isBusy) {
            holder.applyEditorEdit(
                DataPackageEditCommand.EditPlayer(
                    playerId = playerId,
                    clubChange = if (makeFreeAgent) {
                        PlayerClubChange.FreeAgent
                    } else {
                        null
                    },
                    overall = overall,
                    potential = potential,
                    marketValueEur = valueText.toLongOrNull(),
                    weeklyWageEur = wageText.toLongOrNull(),
                    contractUntilSeasonYear = contractUntil,
                ),
            )
        }
    }
}

@Composable
private fun EditClubForm(
    holder: AppHolder,
    clubId: String,
    initialName: String,
    initialReputation: Int,
    initialBudgetEur: Long,
) {
    var name by remember(clubId) { mutableStateOf(initialName) }
    var reputation by remember(clubId) { mutableStateOf(initialReputation) }
    var budgetText by remember(clubId) {
        mutableStateOf(initialBudgetEur.toString())
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PmTextField("Nome do clube", name) { name = it }
        StepperField(
            "Reputação", reputation.toString(),
            onMinus = { reputation = (reputation - 1).coerceAtLeast(1) },
            onPlus = { reputation = (reputation + 1).coerceAtMost(100) },
        )
        PmTextField(
            "Orçamento de transferência (€)", budgetText, numeric = true,
        ) { budgetText = it.filter { ch -> ch.isDigit() } }
        PrimaryButton("Aplicar edição do clube", enabled = !holder.isBusy) {
            holder.applyEditorEdit(
                DataPackageEditCommand.EditClub(
                    clubId = clubId,
                    name = name.trim().takeIf { it.isNotBlank() },
                    transferBudgetEur = budgetText.toLongOrNull(),
                    reputation = reputation,
                ),
            )
        }
    }
}
