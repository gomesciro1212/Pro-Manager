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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.kaiser.promanager.core.model.Formation
import com.kaiser.promanager.core.model.LineupSlot
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.RoleInstruction
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.SetPieceDuty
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

// --------------------------------------------------------------- táticas

/** Abas do antigo (SquadTacticsScreen): Formações, Instruções, Funções. */
private enum class TacticsTabPm(val label: String) {
    FORMATIONS("Formações"),
    INSTRUCTIONS("Instruções"),
    ROLES("Funções"),
}

private enum class SquadGroupPm { STARTER, BENCH, OUT }

private data class TacticsCardPm(
    val playerId: PlayerId,
    val name: String,
    val position: Position,
    val overall: Int,
    val condition: Int,
    val form: Int,
    val group: SquadGroupPm,
    val badge: String?,
    val unavailable: Boolean,
)

private fun instructionPt(instruction: RoleInstruction): String =
    when (instruction) {
        RoleInstruction.DEFAULT -> "Padrão"
        RoleInstruction.ATTACKING -> "Atacar espaço"
        RoleInstruction.DEFENSIVE -> "Proteger costas"
        RoleInstruction.HOLD_POSITION -> "Guardar posição"
        RoleInstruction.ROAM -> "Liberdade"
        RoleInstruction.PRESS_MORE -> "Pressionar mais"
        RoleInstruction.PRESS_LESS -> "Pressionar menos"
        RoleInstruction.CUT_INSIDE -> "Cortar para dentro"
        RoleInstruction.STAY_WIDE -> "Manter largura"
    }

private fun dutyPt(duty: SetPieceDuty): String = when (duty) {
    SetPieceDuty.PENALTY -> "Pênalti"
    SetPieceDuty.FREE_KICK -> "Falta"
    SetPieceDuty.CORNER -> "Escanteio"
}

private fun fitPt(fit: com.kaiser.promanager.core.tactics.PositionFit): String =
    when (fit) {
        com.kaiser.promanager.core.tactics.PositionFit.PRIMARY ->
            "posição natural"
        com.kaiser.promanager.core.tactics.PositionFit.SECONDARY ->
            "posição secundária"
        com.kaiser.promanager.core.tactics.PositionFit.SAME_LINE ->
            "mesma linha"
        com.kaiser.promanager.core.tactics.PositionFit.ADJACENT_LINE ->
            "linha vizinha (improviso)"
        com.kaiser.promanager.core.tactics.PositionFit.IMPOSSIBLE ->
            "improviso impossível"
    }

/**
 * Táticas transportadas do antigo com todas as abas (item 17): Formações
 * (campo em perspectiva estilo EA FC 27 com miniface gerada, posição,
 * overall em losango, barra de condição e nome; reservas e fora da lista
 * em grade no mesmo card; tocar em dois jogadores troca), Instruções
 * (presets/mentalidade com parâmetros e custo, instrução individual) e
 * Funções (capitão e cobradores). O modo edição de formações (item 18)
 * troca jogadores entre vagas, muda a formação e ajusta instruções pelos
 * comandos existentes; posição livre arrastada não é persistida pelo
 * núcleo atual — declarado na tela, sem fingir que salva.
 */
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
    val squad = remember(context.world) {
        TacticsReadModel.squadScreen(
            career = context.world.career,
            playerBases = context.playerBases,
            clubBases = context.clubBases,
            clubId = clubId,
        )
    }
    val tokens = LocalTokens.current
    var tab by remember { mutableStateOf(TacticsTabPm.FORMATIONS) }
    var editMode by remember { mutableStateOf(false) }
    var acknowledge by remember { mutableStateOf(false) }
    var selectedId by remember(model.formation, model.presetId) {
        mutableStateOf<PlayerId?>(null)
    }

    val starterIds = model.starters.map { it.playerId }.toSet()
    val benchIds = model.bench.map { it.playerId }.toSet()
    fun cardOf(
        row: com.kaiser.promanager.core.tactics.TacticsPlayerRow,
        group: SquadGroupPm,
    ): TacticsCardPm = TacticsCardPm(
        playerId = row.playerId,
        name = row.name,
        position = row.position,
        overall = row.overall,
        condition = row.fitness,
        form = row.form,
        group = group,
        badge = when {
            row.unavailableReason != null -> "indisponível"
            row.isCaptain -> "capitão"
            row.duties.isNotEmpty() ->
                row.duties.joinToString(" · ") { dutyPt(it) }
            else -> null
        },
        unavailable = row.unavailableReason != null,
    )
    val starterCards = model.starters.map { cardOf(it, SquadGroupPm.STARTER) }
    val benchCards = model.bench.map { cardOf(it, SquadGroupPm.BENCH) }
    val outCards = squad.rows
        .filter { it.playerId !in starterIds && it.playerId !in benchIds }
        .map { row ->
            TacticsCardPm(
                playerId = row.playerId,
                name = row.name,
                position = row.position,
                overall = row.overall,
                condition = row.fitness,
                form = row.form,
                group = SquadGroupPm.OUT,
                badge = if (row.unavailableReason != null) {
                    "indisponível"
                } else {
                    null
                },
                unavailable = row.unavailableReason != null,
            )
        }
    val allCards = starterCards + benchCards + outCards
    val selected = allCards.firstOrNull { it.playerId == selectedId }

    fun applySwap(first: TacticsCardPm, second: TacticsCardPm) {
        val starters = model.starters.map {
            LineupSlot(it.position, it.playerId, it.instruction)
        }.toMutableList()
        val bench = model.bench.map { it.playerId }.toMutableList()
        fun starterIndex(id: PlayerId) =
            starters.indexOfFirst { it.playerId == id }
        when {
            first.group == SquadGroupPm.STARTER &&
                second.group == SquadGroupPm.STARTER -> {
                val a = starterIndex(first.playerId)
                val b = starterIndex(second.playerId)
                if (a < 0 || b < 0) return
                starters[a] = starters[a].copy(playerId = second.playerId)
                starters[b] = starters[b].copy(playerId = first.playerId)
            }
            first.group == SquadGroupPm.STARTER ||
                second.group == SquadGroupPm.STARTER -> {
                val starter =
                    if (first.group == SquadGroupPm.STARTER) first else second
                val other = if (starter == first) second else first
                val index = starterIndex(starter.playerId)
                if (index < 0) return
                starters[index] =
                    starters[index].copy(playerId = other.playerId)
                if (other.group == SquadGroupPm.BENCH) {
                    val benchIndex = bench.indexOf(other.playerId)
                    if (benchIndex >= 0) bench[benchIndex] = starter.playerId
                }
            }
            first.group == SquadGroupPm.BENCH ||
                second.group == SquadGroupPm.BENCH -> {
                val benchCard =
                    if (first.group == SquadGroupPm.BENCH) first else second
                val other = if (benchCard == first) second else first
                val benchIndex = bench.indexOf(benchCard.playerId)
                if (benchIndex < 0) return
                bench[benchIndex] = other.playerId
            }
            else -> return
        }
        holder.applyTactics(
            TacticsCommand.SetLineup(
                clubId = clubId,
                starters = starters,
                bench = bench,
                acknowledgeOutOfPosition = acknowledge,
            ),
        )
    }

    fun onCardTap(card: TacticsCardPm) {
        val current = selected
        when {
            current == null -> selectedId = card.playerId
            current.playerId == card.playerId -> selectedId = null
            current.group == SquadGroupPm.OUT &&
                card.group == SquadGroupPm.OUT ->
                selectedId = card.playerId
            else -> {
                applySwap(current, card)
                selectedId = null
            }
        }
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${model.presetName} · ${model.formation.label} · " +
                        "familiaridade ${model.presetFamiliarity}/100 · " +
                        "coesão ${model.cohesion}/100" +
                        if (model.assistantManaged) {
                            " · auxiliar monta"
                        } else {
                            ""
                        },
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val issue = model.issues.firstOrNull()
                Text(
                    issue?.message ?: if (selected != null) {
                        "${selected.name} selecionado: toque em outro " +
                            "jogador para trocar, ou nele de novo para soltar."
                    } else {
                        "${starterCards.size} titulares · " +
                            "${benchCards.size} reservas · " +
                            "${outCards.size} fora da lista. Toque em dois " +
                            "jogadores para trocar."
                    },
                    style = PmType.meta,
                    color = when {
                        issue?.blocking == true ->
                            tokens.error.toComposeColor()
                        issue != null -> tokens.warning.toComposeColor()
                        else -> tokens.textSecondary.toComposeColor()
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PmTabs(
                labels = TacticsTabPm.entries.map { it.label },
                selectedIndex = tab.ordinal,
                onSelect = { tab = TacticsTabPm.entries[it] },
                modifier = Modifier.width(360.dp),
            )
        }

        when (tab) {
            TacticsTabPm.FORMATIONS -> TacticsFormationsTabPm(
                holder = holder,
                clubId = clubId,
                formation = model.formation,
                starterCards = starterCards,
                benchCards = benchCards,
                outCards = outCards,
                selectedId = selectedId,
                editMode = editMode,
                acknowledge = acknowledge,
                onToggleEdit = {
                    editMode = !editMode
                    selectedId = null
                },
                onToggleAcknowledge = { acknowledge = !acknowledge },
                onCardTap = ::onCardTap,
                selected = selected,
                starterRow = model.starters.firstOrNull {
                    it.playerId == selectedId
                },
            )
            TacticsTabPm.INSTRUCTIONS -> TacticsInstructionsTabPm(
                holder = holder,
                clubId = clubId,
                model = model,
                selectedId = selectedId,
                onSelectStarter = { selectedId = it },
            )
            TacticsTabPm.ROLES -> TacticsRolesTabPm(
                holder = holder,
                clubId = clubId,
                model = model,
                starterCards = starterCards,
            )
        }
    }
}

@Composable
private fun TacticsFormationsTabPm(
    holder: AppHolder,
    clubId: com.kaiser.promanager.core.model.ClubId,
    formation: Formation,
    starterCards: List<TacticsCardPm>,
    benchCards: List<TacticsCardPm>,
    outCards: List<TacticsCardPm>,
    selectedId: PlayerId?,
    editMode: Boolean,
    acknowledge: Boolean,
    onToggleEdit: () -> Unit,
    onToggleAcknowledge: () -> Unit,
    onCardTap: (TacticsCardPm) -> Unit,
    selected: TacticsCardPm?,
    starterRow: com.kaiser.promanager.core.tactics.TacticsPlayerRow?,
) {
    val tokens = LocalTokens.current
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(Formation.entries, key = { it.name }) { option ->
                    PmChip(
                        label = option.label,
                        selected = option == formation,
                        onClick = {
                            if (option != formation) {
                                holder.applyTactics(
                                    TacticsCommand.SetFormation(clubId, option),
                                )
                            }
                        },
                    )
                }
            }
            PmChip(
                label = if (editMode) "Sair da edição" else "Editar formação",
                selected = editMode,
                onClick = onToggleEdit,
            )
            SecondaryButton("Auto escalar", enabled = !holder.isBusy) {
                holder.applyTactics(
                    TacticsCommand.DelegateToAssistant(clubId),
                )
            }
        }
        if (editMode) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Modo edição: troque jogadores entre vagas, mude a " +
                        "formação acima e ajuste a instrução do titular " +
                        "selecionado. Posição livre arrastada não é salva " +
                        "pelo núcleo atual.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                PmChip(
                    label = "Reconhecer improviso",
                    selected = acknowledge,
                    onClick = onToggleAcknowledge,
                )
                if (selected != null) {
                    SecondaryButton("Perfil") {
                        holder.fullProfilePlayerId = selected.playerId
                    }
                }
            }
            if (starterRow != null) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(RoleInstruction.entries, key = { it.name }) { option ->
                        PmChip(
                            label = instructionPt(option),
                            selected = option == starterRow.instruction,
                            onClick = {
                                if (option != starterRow.instruction) {
                                    holder.applyTactics(
                                        TacticsCommand.SetInstruction(
                                            clubId,
                                            starterRow.playerId,
                                            option,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PerspectivePitch(Modifier.weight(1.55f).fillMaxHeight()) { width, height ->
                val fractions = pitchSlotFractions(formation.slots)
                val usedSlots = mutableSetOf<Int>()
                starterCards.forEach { card ->
                    val slotIndex = formation.slots.indices.firstOrNull {
                        it !in usedSlots && formation.slots[it] == card.position
                    } ?: formation.slots.indices.firstOrNull {
                        it !in usedSlots
                    } ?: return@forEach
                    usedSlots += slotIndex
                    val (fx, fy) = fractions[slotIndex]
                    PitchPlayerCard(
                        name = card.name,
                        position = card.position,
                        overall = card.overall,
                        condition = card.condition,
                        selected = card.playerId == selectedId,
                        badge = card.badge,
                        unavailable = card.unavailable,
                        compact = true,
                        onClick = { onCardTap(card) },
                        modifier = Modifier.offset(
                            x = (fx * width - 42f).coerceAtLeast(2f).dp,
                            y = (fy * height - 44f).coerceAtLeast(2f).dp,
                        ),
                    )
                }
                if (starterCards.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "XI vazio: use Auto escalar ou monte pelo elenco.",
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                    }
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionHeader("Reservas (${benchCards.size})")
                if (benchCards.isEmpty()) {
                    EmptyState("Banco vazio.")
                } else {
                    CardGridPm(benchCards, selectedId, onCardTap)
                }
                SectionHeader("Fora da lista (${outCards.size})")
                if (outCards.isEmpty()) {
                    EmptyState("Todo o elenco está relacionado.")
                } else {
                    CardGridPm(outCards, selectedId, onCardTap)
                }
            }
        }
    }
}

@Composable
private fun CardGridPm(
    cards: List<TacticsCardPm>,
    selectedId: PlayerId?,
    onCardTap: (TacticsCardPm) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.chunked(3).forEach { rowCards ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowCards.forEach { card ->
                    PitchPlayerCard(
                        name = card.name,
                        position = card.position,
                        overall = card.overall,
                        condition = card.condition,
                        selected = card.playerId == selectedId,
                        badge = card.badge,
                        unavailable = card.unavailable,
                        compact = true,
                        onClick = { onCardTap(card) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TacticsInstructionsTabPm(
    holder: AppHolder,
    clubId: com.kaiser.promanager.core.model.ClubId,
    model: com.kaiser.promanager.core.tactics.TacticsScreenModel,
    selectedId: PlayerId?,
    onSelectStarter: (PlayerId?) -> Unit,
) {
    val tokens = LocalTokens.current
    var inspectedId by remember(model.presetId) {
        mutableStateOf(model.presetId)
    }
    val inspected = TacticalPresets.byId(inspectedId) ?: TacticalPresets.BALANCED
    val starter = model.starters.firstOrNull { it.playerId == selectedId }
        ?: model.starters.firstOrNull()
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader("Estilo / mentalidade")
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(TacticalPresets.ALL, key = { it.id }) { preset ->
                    PmCard(
                        title = preset.name +
                            if (preset.id == model.presetId) {
                                " · atual"
                            } else {
                                ""
                            },
                        highlight = preset.id == inspected.id,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { inspectedId = preset.id },
                    ) {
                        Text(
                            presetCostPt(preset),
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                    }
                }
            }
        }
        Column(
            Modifier
                .weight(1.2f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PmCard(
                title = "${inspected.name} · formação ${inspected.formation}",
                highlight = true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val p = inspected.parameters
                MetricBarRow("Ritmo", p.tempo)
                MetricBarRow("Pressão", p.pressingIntensity)
                MetricBarRow("Linha defensiva", p.defensiveLineHeight)
                MetricBarRow("Largura", p.width)
                MetricBarRow("Risco", p.riskTaking)
                MetricBarRow("Passe direto", p.passingDirectness)
                MetricBarRow("Contra-pressão", p.counterPressing)
                Text(
                    presetCostPt(inspected) +
                        if (inspected.id == model.presetId) {
                            " Familiaridade ${model.presetFamiliarity}/100."
                        } else {
                            " Trocar cobra familiaridade até o elenco " +
                                "aprender o estilo."
                        },
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                if (inspected.id != model.presetId) {
                    PrimaryButton(
                        "Aplicar ${inspected.name}",
                        enabled = !holder.isBusy,
                    ) {
                        holder.applyTactics(
                            TacticsCommand.SetPreset(clubId, inspected.id),
                        )
                    }
                }
            }
            SectionHeader("Instrução individual")
            if (model.starters.isEmpty()) {
                EmptyState("Sem titulares para instruir: monte o XI primeiro.")
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(model.starters, key = { it.playerId.value }) { row ->
                        PmChip(
                            label = "${row.position.labelPt} ${row.name}",
                            selected = starter?.playerId == row.playerId,
                            onClick = { onSelectStarter(row.playerId) },
                        )
                    }
                }
                if (starter != null) {
                    Text(
                        "${starter.name} · ${starter.position.labelPt} · " +
                            "${fitPt(starter.fit)} · forma ${starter.form} · " +
                            "condição ${starter.fitness}" +
                            (starter.unavailableReason?.let { " · $it" } ?: ""),
                        style = PmType.body,
                        color = tokens.textPrimary.toComposeColor(),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RoleInstruction.entries.chunked(3).forEach { options ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                options.forEach { option ->
                                    PmChip(
                                        label = instructionPt(option),
                                        selected = option == starter.instruction,
                                        onClick = {
                                            if (option != starter.instruction) {
                                                holder.applyTactics(
                                                    TacticsCommand.SetInstruction(
                                                        clubId,
                                                        starter.playerId,
                                                        option,
                                                    ),
                                                )
                                            }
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
}

@Composable
private fun TacticsRolesTabPm(
    holder: AppHolder,
    clubId: com.kaiser.promanager.core.model.ClubId,
    model: com.kaiser.promanager.core.tactics.TacticsScreenModel,
    starterCards: List<TacticsCardPm>,
) {
    val tokens = LocalTokens.current
    var target by remember { mutableStateOf<String?>(null) }
    val captain = model.starters.firstOrNull { it.playerId == model.captainId }
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionHeader("Capitania e bolas paradas")
            RoleRowPm(
                title = "Capitão",
                holderName = captain?.name,
                selected = target == "captain",
                onClick = { target = "captain" },
                onClear = if (captain != null) {
                    {
                        holder.applyTactics(
                            TacticsCommand.SetCaptain(clubId, null),
                        )
                    }
                } else {
                    null
                },
            )
            SetPieceDuty.entries.forEach { duty ->
                val takerId = model.setPieceTakers[duty]
                val taker = model.starters.firstOrNull {
                    it.playerId == takerId
                }
                RoleRowPm(
                    title = dutyPt(duty),
                    holderName = taker?.name,
                    selected = target == duty.name,
                    onClick = { target = duty.name },
                    onClear = if (taker != null) {
                        {
                            holder.applyTactics(
                                TacticsCommand.SetSetPieceTaker(
                                    clubId,
                                    duty,
                                    null,
                                ),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
            Text(
                "Vice-capitão não existe no núcleo atual; só o capitão e " +
                    "os cobradores são persistidos.",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
            SecondaryButton(
                "Auxiliar define escalação e funções",
                enabled = !holder.isBusy,
            ) {
                holder.applyTactics(
                    TacticsCommand.DelegateToAssistant(clubId),
                )
            }
        }
        Column(
            Modifier.weight(1.2f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader(
                when (target) {
                    "captain" -> "Escolher capitão (titulares)"
                    null -> "Toque numa função para escolher o titular"
                    else -> "Escolher cobrador (titulares)"
                },
            )
            if (starterCards.isEmpty()) {
                EmptyState("Sem titulares: monte o XI na aba Formações.")
            } else {
                LazyColumn(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(starterCards, key = { it.playerId.value }) { card ->
                        SimpleRow(
                            title = card.name,
                            meta = "${card.position.labelPt} · forma " +
                                "${card.form} · condição ${card.condition}" +
                                (card.badge?.let { " · $it" } ?: ""),
                            trailing = card.overall.toString(),
                            highlighted = card.playerId == model.captainId ||
                                model.setPieceTakers.values
                                    .contains(card.playerId),
                            onClick = {
                                when (target) {
                                    "captain" -> holder.applyTactics(
                                        TacticsCommand.SetCaptain(
                                            clubId,
                                            card.playerId,
                                        ),
                                    )
                                    null -> holder.fullProfilePlayerId =
                                        card.playerId
                                    else -> holder.applyTactics(
                                        TacticsCommand.SetSetPieceTaker(
                                            clubId,
                                            SetPieceDuty.valueOf(target!!),
                                            card.playerId,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoleRowPm(
    title: String,
    holderName: String?,
    selected: Boolean,
    onClick: () -> Unit,
    onClear: (() -> Unit)?,
) {
    val tokens = LocalTokens.current
    Row(
        Modifier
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
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
            )
            Text(
                holderName ?: "não definido — toque para escolher",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onClear != null) {
            SecondaryButton("Limpar", onClick = onClear)
        }
    }
}


// ---------------------------------------------------------------- treino

private enum class TrainingTabPm(val label: String) {
    OVERVIEW("Visão"),
    WEEK("Semana"),
    INDIVIDUAL("Individual"),
    REPORTS("Relatórios"),
}

private fun trainingFocusDescriptionPt(focus: TrainingFocus): String =
    when (focus) {
        TrainingFocus.BALANCED ->
            "Um pouco de tudo: manutenção geral sem especializar."
        TrainingFocus.TACTICAL_PRESET ->
            "Familiaridade com o preset tático do clube."
        TrainingFocus.TECHNICAL -> "Passe, domínio e técnica com a bola."
        TrainingFocus.PHYSICAL -> "Força, velocidade e resistência."
        TrainingFocus.MENTAL -> "Decisão, concentração e leitura de jogo."
        TrainingFocus.FINISHING -> "Finalização e presença de área."
        TrainingFocus.DEFENDING -> "Marcação, desarme e posicionamento."
        TrainingFocus.GOALKEEPING -> "Trabalho específico dos goleiros."
        TrainingFocus.RECOVERY ->
            "Recuperação: baixa a fadiga e o risco de lesão."
    }

private fun trainingFlagPt(
    flag: com.kaiser.promanager.core.model.TrainingReportFlag,
): String = when (flag) {
    com.kaiser.promanager.core.model.TrainingReportFlag.EVOLVED -> "evoluiu"
    com.kaiser.promanager.core.model.TrainingReportFlag.DECLINED -> "caiu"
    com.kaiser.promanager.core.model.TrainingReportFlag.AT_PHYSICAL_LIMIT ->
        "no limite físico"
    com.kaiser.promanager.core.model.TrainingReportFlag.INJURY_RISK ->
        "risco de lesão"
    com.kaiser.promanager.core.model.TrainingReportFlag
        .STAGNATED_NO_MINUTES -> "sem minutos, estagnado"
    com.kaiser.promanager.core.model.TrainingReportFlag.RECOVERED ->
        "recuperado"
    com.kaiser.promanager.core.model.TrainingReportFlag
        .TACTICAL_FAMILIARITY_UP -> "familiaridade tática subiu"
}

/**
 * Treino completo (item 19), linguagem das abas do antigo
 * (Visão/Semana/Individual/Relatórios) sobre os comandos existentes:
 * plano coletivo, intensidade, focos individuais com ajuste de carga e
 * relatório semanal com setas de evolução. Nada é decorativo: salvar
 * chama `TrainingEngine.setManualPlan`, auxiliar chama
 * `useAssistantPlan`.
 */
@Composable
fun TrainingScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val clubId = holder.userClubId
    val screen = remember(context.world) { ScreenReadModelBuilder.training(context) }
    val tokens = LocalTokens.current
    val plan = screen.plan.valueOrNull()
    val report = screen.lastReport.valueOrNull()
    var tab by remember { mutableStateOf(TrainingTabPm.OVERVIEW) }
    var focus by remember(plan?.weekStartDate, plan?.collectiveFocus) {
        mutableStateOf(plan?.collectiveFocus ?: TrainingFocus.BALANCED)
    }
    var intensity by remember(plan?.weekStartDate, plan?.intensity) {
        mutableStateOf(plan?.intensity ?: TrainingIntensity.MODERATE)
    }
    // Focos individuais editáveis: playerId -> (foco, ajuste -2..2).
    var individual by remember(plan?.weekStartDate, plan?.individualFocuses) {
        mutableStateOf(
            plan?.individualFocuses?.associate {
                it.playerId to (it.focus to it.intensityOffset)
            } ?: emptyMap(),
        )
    }
    val squad = remember(context.world, clubId) {
        if (clubId == null) {
            emptyList()
        } else {
            TacticsReadModel.squadScreen(
                career = context.world.career,
                playerBases = context.playerBases,
                clubBases = context.clubBases,
                clubId = clubId,
            ).rows
        }
    }
    val tacticsPresetId = remember(context.world, clubId) {
        if (clubId == null) {
            TacticalPresets.BALANCED.id
        } else {
            TacticsReadModel.tacticsScreen(
                career = context.world.career,
                playerBases = context.playerBases,
                clubBases = context.clubBases,
                clubId = clubId,
            )?.presetId ?: TacticalPresets.BALANCED.id
        }
    }
    val presetId = plan?.presetId ?: tacticsPresetId

    fun saveManual() {
        if (clubId == null) return
        val focuses = individual
        holder.careerCommand("Salvando o plano de treino…") { career, ctx, _ ->
            val weekStart = TrainingEngine.mondayOf(ctx.date.epochDay)
            when (
                val result = TrainingEngine.setManualPlan(
                    career = career,
                    command = TrainingEngine.SetTrainingPlanCommand(
                        clubId = clubId,
                        weekStartEpochDay = weekStart,
                        collectiveFocus = focus,
                        intensity = intensity,
                        presetId = presetId,
                        individualFocuses = focuses.map { (playerId, value) ->
                            TrainingEngine.IndividualFocusCommand(
                                playerId = playerId,
                                focus = value.first,
                                intensityOffset = value.second,
                            )
                        },
                    ),
                    currentEpochDay = ctx.date.epochDay,
                )
            ) {
                is TrainingEngine.TrainingCommandResult.Success ->
                    CareerCommandOutcome.Success(
                        result.career,
                        "Plano manual salvo: ${trainingFocusPt(focus)}, " +
                            "intensidade ${trainingIntensityPt(intensity)}, " +
                            "${focuses.size} foco(s) individual(is).",
                    )
                is TrainingEngine.TrainingCommandResult.Failure ->
                    CareerCommandOutcome.Failure(
                        trainingErrorPt(result.error),
                    )
            }
        }
    }

    fun useAssistant() {
        if (clubId == null) return
        holder.careerCommand("Voltando ao plano do auxiliar…") { career, ctx, pkg ->
            val weekStart = TrainingEngine.mondayOf(ctx.date.epochDay)
            when (
                val result = TrainingEngine.useAssistantPlan(
                    career = career,
                    clubId = clubId,
                    weekStartEpochDay = weekStart,
                    currentEpochDay = ctx.date.epochDay,
                    playerBases = pkg.players,
                    ages = ctx.playerAges,
                )
            ) {
                is TrainingEngine.TrainingCommandResult.Success ->
                    CareerCommandOutcome.Success(
                        result.career,
                        "Plano do auxiliar aplicado: " +
                            "${trainingFocusPt(result.plan.collectiveFocus)}, " +
                            "intensidade " +
                            "${trainingIntensityPt(result.plan.intensity)}.",
                    )
                is TrainingEngine.TrainingCommandResult.Failure ->
                    CareerCommandOutcome.Failure(
                        trainingErrorPt(result.error),
                    )
            }
        }
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Treino" + (screen.club?.name?.let { " · $it" } ?: ""),
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        clubId == null ->
                            "Você está sem clube no momento."
                        plan != null ->
                            "Semana de ${PtBrFormat.date(plan.weekStartDate)} · " +
                                "${trainingFocusPt(plan.collectiveFocus)} · " +
                                "intensidade " +
                                trainingIntensityPt(plan.intensity) +
                                if (plan.preparedByAssistant) {
                                    " · plano do auxiliar"
                                } else {
                                    " · plano seu"
                                }
                        else ->
                            "Nenhum plano preparado: monte na aba Semana " +
                                "ou peça o plano do auxiliar."
                    },
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PmTabs(
                labels = TrainingTabPm.entries.map { it.label },
                selectedIndex = tab.ordinal,
                onSelect = { tab = TrainingTabPm.entries[it] },
                modifier = Modifier.width(440.dp),
            )
        }

        if (clubId == null) {
            EmptyState(
                "Sem clube não há treino: assine com um clube para " +
                    "montar o plano da semana.",
            )
            return@Column
        }

        when (tab) {
            TrainingTabPm.OVERVIEW -> {
                val unavailable = squad.filter {
                    it.unavailableReason != null
                }
                val avgCondition = if (squad.isEmpty()) {
                    0
                } else {
                    squad.sumOf { it.fitness } / squad.size
                }
                val avgForm = if (squad.isEmpty()) {
                    0
                } else {
                    squad.sumOf { it.form } / squad.size
                }
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PmCard(
                            title = "Plano da semana",
                            highlight = true,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (plan == null) {
                                Text(
                                    "Nenhum plano ainda para esta semana.",
                                    style = PmType.body,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                )
                            } else {
                                DetailLine(
                                    "Semana de",
                                    PtBrFormat.date(plan.weekStartDate),
                                )
                                DetailLine(
                                    "Foco coletivo",
                                    trainingFocusPt(plan.collectiveFocus),
                                )
                                DetailLine(
                                    "Intensidade",
                                    trainingIntensityPt(plan.intensity) +
                                        " · carga ${plan.intensity.loadPoints}",
                                )
                                DetailLine(
                                    "Preparado por",
                                    if (plan.preparedByAssistant) {
                                        "auxiliar"
                                    } else {
                                        "você"
                                    },
                                )
                                DetailLine(
                                    "Focos individuais",
                                    plan.individualFocuses.size.toString(),
                                )
                            }
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(10.dp),
                            ) {
                                PrimaryButton("Ajustar semana") {
                                    tab = TrainingTabPm.WEEK
                                }
                                SecondaryButton(
                                    "Plano do auxiliar",
                                    enabled = !holder.isBusy,
                                    onClick = ::useAssistant,
                                )
                            }
                        }
                        PmCard(
                            title = "Estrutura e elenco",
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            DetailLine(
                                "Nível das instalações",
                                screen.facilitiesLevel?.toString(),
                            )
                            MetricBarRow("Condição média", avgCondition)
                            MetricBarRow("Forma média", avgForm)
                            DetailLine(
                                "Indisponíveis",
                                unavailable.size.toString(),
                            )
                        }
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader("Departamento médico / risco")
                        if (unavailable.isEmpty()) {
                            EmptyState(
                                "Ninguém indisponível: elenco inteiro " +
                                    "treinando.",
                            )
                        } else {
                            LazyColumn(
                                Modifier.weight(1f),
                                verticalArrangement =
                                    Arrangement.spacedBy(4.dp),
                            ) {
                                items(
                                    unavailable,
                                    key = { it.playerId.value },
                                ) { row ->
                                    SimpleRow(
                                        title = row.name,
                                        meta = "${row.position.labelPt} · " +
                                            (row.unavailableReason ?: ""),
                                        trailing = row.overall.toString(),
                                        onClick = {
                                            holder.fullProfilePlayerId =
                                                row.playerId
                                        },
                                    )
                                }
                            }
                        }
                        if (report != null) {
                            PmCard(
                                title = "Último relatório · semana de " +
                                    PtBrFormat.date(report.weekStartDate),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { tab = TrainingTabPm.REPORTS },
                            ) {
                                Text(
                                    report.summary,
                                    style = PmType.body,
                                    color = tokens.textPrimary
                                        .toComposeColor(),
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            TrainingTabPm.WEEK -> Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    Modifier.weight(1.2f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionHeader("Foco coletivo")
                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(TrainingFocus.entries, key = { it.name }) { option ->
                            PmCard(
                                title = trainingFocusPt(option),
                                highlight = option == focus,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { focus = option },
                            ) {
                                Text(
                                    trainingFocusDescriptionPt(option),
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                )
                            }
                        }
                    }
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SectionHeader("Intensidade")
                    TrainingIntensity.entries.forEach { option ->
                        PmChip(
                            label = "${trainingIntensityPt(option)} · " +
                                "carga ${option.loadPoints}",
                            selected = option == intensity,
                            onClick = { intensity = option },
                        )
                    }
                    GaugeBar(
                        label = "Carga da semana",
                        fraction = intensity.loadPoints / 110f,
                        valueLabel = intensity.loadPoints.toString(),
                    )
                    if (intensity == TrainingIntensity.HIGH ||
                        intensity == TrainingIntensity.VERY_HIGH
                    ) {
                        Text(
                            "Intensidade alta cobra fadiga e aumenta o " +
                                "risco de lesão na semana, principalmente " +
                                "com jogo congestionado.",
                            style = PmType.meta,
                            color = tokens.warning.toComposeColor(),
                        )
                    }
                    if (focus == TrainingFocus.RECOVERY) {
                        Text(
                            "Semana de recuperação: o elenco descansa, " +
                                "mas evolui pouco.",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                    }
                    Text(
                        "${individual.size} foco(s) individual(is) serão " +
                            "mantidos ao salvar (aba Individual).",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                    PrimaryButton(
                        "Salvar plano manual",
                        enabled = !holder.isBusy,
                        onClick = ::saveManual,
                    )
                    SecondaryButton(
                        "Plano do auxiliar",
                        enabled = !holder.isBusy,
                        onClick = ::useAssistant,
                    )
                }
            }
            TrainingTabPm.INDIVIDUAL -> {
                var selectedId by remember {
                    mutableStateOf<PlayerId?>(null)
                }
                val selected = squad.firstOrNull {
                    it.playerId == selectedId
                }
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        Modifier.weight(1.2f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader(
                            "Elenco · ${individual.size} com foco individual",
                        )
                        LazyColumn(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(squad, key = { it.playerId.value }) { row ->
                                val own = individual[row.playerId]
                                SimpleRow(
                                    title = row.name,
                                    meta = "${row.position.labelPt} · " +
                                        if (own == null) {
                                            "segue o coletivo " +
                                                "(${trainingFocusPt(focus)})"
                                        } else {
                                            trainingFocusPt(own.first) +
                                                " · ajuste " +
                                                signedOffset(own.second)
                                        } +
                                        (row.unavailableReason
                                            ?.let { " · $it" } ?: ""),
                                    trailing = row.overall.toString(),
                                    highlighted =
                                        row.playerId == selectedId,
                                    onClick = { selectedId = row.playerId },
                                )
                            }
                        }
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (selected == null) {
                            EmptyState(
                                "Selecione um jogador para dar foco " +
                                    "individual a ele.",
                            )
                        } else {
                            val own = individual[selected.playerId]
                            PmCard(
                                title = selected.name,
                                highlight = true,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                    horizontalArrangement =
                                        Arrangement.spacedBy(10.dp),
                                ) {
                                    GeneratedMiniface(selected.name, 52.dp)
                                    Column {
                                        Text(
                                            "${selected.position.labelPt} · " +
                                                "${selected.age} anos · " +
                                                "OVR ${selected.overall}",
                                            style = PmType.body,
                                            color = tokens.textPrimary
                                                .toComposeColor(),
                                        )
                                        Text(
                                            "condição ${selected.fitness} · " +
                                                "forma ${selected.form}",
                                            style = PmType.meta,
                                            color = tokens.textSecondary
                                                .toComposeColor(),
                                        )
                                    }
                                }
                            }
                            SectionHeader("Foco individual")
                            Column(
                                verticalArrangement =
                                    Arrangement.spacedBy(6.dp),
                            ) {
                                TrainingFocus.entries.chunked(2)
                                    .forEach { options ->
                                        Row(
                                            horizontalArrangement =
                                                Arrangement.spacedBy(6.dp),
                                        ) {
                                            options.forEach { option ->
                                                PmChip(
                                                    label = trainingFocusPt(
                                                        option,
                                                    ),
                                                    selected =
                                                        own?.first == option,
                                                    onClick = {
                                                        individual = individual +
                                                            (selected.playerId to
                                                                (option to
                                                                    (own?.second
                                                                        ?: 0)))
                                                    },
                                                )
                                            }
                                        }
                                    }
                            }
                            if (own != null) {
                                SectionHeader("Ajuste de carga")
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(6.dp),
                                ) {
                                    (-2..2).forEach { offset ->
                                        PmChip(
                                            label = signedOffset(offset),
                                            selected = own.second == offset,
                                            onClick = {
                                                individual = individual +
                                                    (selected.playerId to
                                                        (own.first to offset))
                                            },
                                        )
                                    }
                                }
                                SecondaryButton("Remover foco individual") {
                                    individual =
                                        individual - selected.playerId
                                }
                            }
                            PrimaryButton(
                                "Salvar plano com individuais",
                                enabled = !holder.isBusy,
                                onClick = ::saveManual,
                            )
                        }
                    }
                }
            }
            TrainingTabPm.REPORTS -> {
                if (report == null) {
                    EmptyState(
                        screen.lastReport.let {
                            (it as? ScreenContent.Absent)?.reasonPt
                                ?: "Nenhum relatório semanal ainda."
                        },
                    )
                } else {
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Semana de ${PtBrFormat.date(report.weekStartDate)}" +
                                " · ${report.summary}",
                            style = PmType.body,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        LazyColumn(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(
                                report.entries.sortedByDescending {
                                    it.overallAfter - it.overallBefore
                                },
                                key = { it.playerId.value },
                            ) { row ->
                                val delta =
                                    row.overallAfter - row.overallBefore
                                val arrow = when {
                                    delta > 0 -> "↑ +$delta"
                                    delta < 0 -> "↓ $delta"
                                    else -> "→ 0"
                                }
                                SimpleRow(
                                    title = row.playerName ?: "Jogador",
                                    meta = listOfNotNull(
                                        row.reason.takeIf {
                                            it.isNotBlank()
                                        },
                                        "fadiga ${row.fatigueBefore} → " +
                                            "${row.fatigueAfter}",
                                        "carga ${row.loadPoints}",
                                        row.flags.joinToString(", ") {
                                            trainingFlagPt(it)
                                        }.takeIf { it.isNotBlank() },
                                    ).joinToString(" · "),
                                    trailing = "${row.overallBefore} → " +
                                        "${row.overallAfter}  $arrow",
                                    onClick = {
                                        holder.fullProfilePlayerId =
                                            row.playerId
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

private fun signedOffset(offset: Int): String = when {
    offset > 0 -> "+$offset"
    else -> offset.toString()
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

// --------------------------------------------------------------- sub-20

/**
 * Sub-20 (item 20): só o elenco que está na base (status ACADEMY) —
 * promovido/emprestado/dispensado e sub-20 do profissional não entram.
 * Sem painel de perfil: a lista ocupa a tela e as ações (promover/
 * dispensar) moram na própria linha.
 */
@Composable
fun AcademyScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world) { ScreenReadModelBuilder.academy(context) }
    val tokens = LocalTokens.current
    var releaseCandidate by remember {
        mutableStateOf<Pair<PlayerId, String>?>(null)
    }
    val allRows = screen.youth.valueOrNull() ?: emptyList()
    val rows = allRows.filter { it.status == YouthStatus.ACADEMY }
    val sorted = rows.sortedWith(
        compareBy<com.kaiser.promanager.core.presentation.readmodel.YouthRow> {
            it.position?.line?.ordinal ?: 99
        }.thenByDescending { it.overall ?: 0 },
    )
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Sub-20 · ${rows.size} jovem(ns) na base",
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        screen.academyLevel?.let {
                            "academia nível $it"
                        },
                        screen.weeklyInvestmentEur?.let {
                            "investimento ${eur(it)}/semana"
                        },
                        screen.lastIntakeSeasonYear?.let { year ->
                            "última fornada $year · " +
                                "${screen.lastIntakeGeneratedCount ?: 0} jovens"
                        },
                    ).joinToString(" · ").ifBlank {
                        "Estrutura da base ainda sem dados."
                    },
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (rows.isNotEmpty()) {
                val avgOverall = rows.mapNotNull { it.overall }
                    .let { if (it.isEmpty()) 0 else it.sum() / it.size }
                PmChip(label = "OVR médio $avgOverall")
            }
        }
        if (sorted.isEmpty()) {
            EmptyState(
                if (allRows.isEmpty()) {
                    (screen.youth as? ScreenContent.Absent)?.reasonPt
                        ?: "Nenhum jovem na base sub-20 ainda."
                } else {
                    "Nenhum jovem está na base agora: os anteriores já " +
                        "foram promovidos, emprestados ou dispensados."
                },
            )
        } else {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val sectors = sorted.groupBy { it.position?.line }
                sectors.forEach { (line, players) ->
                    item(key = "youth-sector-${line?.name ?: "none"}") {
                        SectionHeader(
                            when (line) {
                                com.kaiser.promanager.core.model
                                    .PositionLine.GOALKEEPER -> "Goleiros"
                                com.kaiser.promanager.core.model
                                    .PositionLine.DEFENCE -> "Defesa"
                                com.kaiser.promanager.core.model
                                    .PositionLine.MIDFIELD -> "Meio-campo"
                                com.kaiser.promanager.core.model
                                    .PositionLine.ATTACK -> "Ataque"
                                null -> "Sem posição na base"
                            } + " (${players.size})",
                        )
                    }
                    items(players, key = { it.playerId.value }) { row ->
                        YouthRowPm(
                            row = row,
                            busy = holder.isBusy,
                            onPromote = {
                                holder.careerCommand("Promovendo o jovem…") {
                                        career, ctx, _ ->
                                    when (
                                        val result = AcademyEngine.promote(
                                            career,
                                            row.playerId,
                                            ctx.date.epochDay,
                                        )
                                    ) {
                                        is AcademyEngine.AcademyResult.Success ->
                                            CareerCommandOutcome.Success(
                                                result.career,
                                                "${row.name ?: "Jovem"} " +
                                                    "promovido ao " +
                                                    "profissional.",
                                            )
                                        is AcademyEngine.AcademyResult.Failure ->
                                            CareerCommandOutcome.Failure(
                                                result.reason,
                                            )
                                    }
                                }
                            },
                            onRelease = {
                                releaseCandidate = row.playerId to
                                    (row.name ?: "este jovem")
                            },
                            onProfile = {
                                holder.fullProfilePlayerId = row.playerId
                            },
                        )
                    }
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
                holder.careerCommand("Dispensando o jovem…") { career, _, _ ->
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
private fun YouthRowPm(
    row: com.kaiser.promanager.core.presentation.readmodel.YouthRow,
    busy: Boolean,
    onPromote: () -> Unit,
    onRelease: () -> Unit,
    onProfile: () -> Unit,
) {
    val tokens = LocalTokens.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GeneratedMiniface(row.name ?: "Jovem", 48.dp)
        val youthPosition = row.position
        if (youthPosition != null) {
            PositionChipPm(youthPosition)
        }
        Column(Modifier.weight(1f)) {
            Text(
                row.name ?: "Jovem sem nome na base",
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    row.age?.let { "$it anos" },
                    "potencial ${row.estimatedPotential.low}–" +
                        "${row.estimatedPotential.high}",
                    "${row.professionalMinutes} min de profissional",
                    "fornada ${row.intakeSeasonYear}",
                ).joinToString(" · "),
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val youthOverall = row.overall
        if (youthOverall != null) {
            OvrSealPm(youthOverall)
        }
        SecondaryButton("Perfil", onClick = onProfile)
        PrimaryButton(
            "Promover",
            enabled = !busy,
            onClick = onPromote,
        )
        SecondaryButton(
            "Dispensar",
            enabled = !busy,
            onClick = onRelease,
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
