package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import com.kaiser.promanager.core.presentation.readmodel.ScreenContent
import com.kaiser.promanager.core.presentation.readmodel.ScreenReadModelBuilder
import com.kaiser.promanager.core.scouting.ScoutingEngine
import com.kaiser.promanager.core.scouting.ScoutingResult
import com.kaiser.promanager.core.staff.StaffEngine
import com.kaiser.promanager.core.staff.StaffCandidate
import com.kaiser.promanager.core.training.TrainingEngine
import com.kaiser.promanager.state.CareerCommandOutcome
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

/**
 * Célula de opção em grade (instruções táticas, foco de treino):
 * 44dp de altura, rótulo em até 2 linhas — substitui fileiras de
 * chips que estouravam a altura do Redmi deitado.
 */
@Composable
private fun OptionCellPm(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) {
                    tokens.accent.toComposeColor()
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
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = PmType.bodyStrong,
            color = if (selected) {
                tokens.textOnAccent.toComposeColor()
            } else {
                tokens.textPrimary.toComposeColor()
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** Métrica compacta de uma linha (parâmetros de preset, médias). */
@Composable
private fun MiniMetricPm(label: String, value: Int) {
    val tokens = LocalTokens.current
    Row(
        Modifier.fillMaxWidth().height(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(104.dp),
        )
        ConditionBar(value, Modifier.weight(1f))
        Text(
            value.toString(),
            style = PmType.tableNumber,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
            modifier = Modifier.width(30.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

/**
 * Linha compacta de jogador (48dp) com miniface gerada opcional:
 * listas de funções, treino individual, relatório e departamento
 * médico sem a altura dupla da SimpleRow.
 */
@Composable
private fun CompactPlayerRowPm(
    title: String,
    meta: String,
    trailing: String? = null,
    highlighted: Boolean = false,
    faceName: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    var modifier = Modifier
        .fillMaxWidth()
        .height(48.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(
            if (highlighted) {
                tokens.surfaceElevated.toComposeColor()
            } else {
                tokens.surface.toComposeColor()
            },
        )
        .border(
            1.dp,
            if (highlighted) {
                tokens.accent.toComposeColor()
            } else {
                tokens.border.toComposeColor()
            },
            RoundedCornerShape(10.dp),
        )
    if (onClick != null) modifier = modifier.clickable(onClick = onClick)
    Row(
        modifier = modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (faceName != null) {
            GeneratedMiniface(faceName, 36.dp)
        }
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Text(
                trailing,
                style = PmType.tableNumber,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
            )
        }
    }
}

/** Tile de resumo (treino/base): rótulo, valor e nota/barra opcionais. */
@Composable
private fun SummaryTilePm(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    barValue: Int? = null,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            label,
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            value,
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (barValue != null) {
            ConditionBar(barValue, Modifier.fillMaxWidth())
        }
        if (note != null) {
            Text(
                note,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Calendário transportado do antigo (itens 12-13): implementação em
 * `CareerBoardScreens.kt` — agenda Lista/Mês completa, próximo jogo só
 * sob demanda em tela cheia.
 */
@Composable
fun CalendarScreen(holder: AppHolder) = CalendarBoardScreen(holder)

/**
 * Tabela transportada do antigo (item 14): navegação entre ligas e abas
 * Tabela/Calendário/Gols/Assistências em `CareerBoardScreens.kt`.
 */
@Composable
fun TableScreen(holder: AppHolder) = TableBoardScreen(holder)

/**
 * Mensagens transportadas do antigo (item 15): filtros, seções não
 * lidas/lidas e leitura em área cheia dentro da própria tela em
 * `CareerBoardScreens.kt` (sem painel lateral).
 */
@Composable
fun MessagesScreen(holder: AppHolder) = MessagesBoardScreen(holder)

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
                modifier = Modifier.width(330.dp),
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
    // Campo à esquerda com TODA a altura da aba; formação, edição,
    // reservas e fora da lista na coluna da direita. Antes, chips e
    // modo edição roubavam altura do campo e os cards se sobrepunham.
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PerspectivePitch(Modifier.weight(1.65f).fillMaxHeight()) { width, height ->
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
                        x = (fx * width - 38f)
                            .coerceAtLeast(2f)
                            .coerceAtMost((width - 78f).coerceAtLeast(2f)).dp,
                        y = (fy * height - 31f)
                            .coerceAtLeast(2f)
                            .coerceAtMost((height - 64f).coerceAtLeast(2f)).dp,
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
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyRow(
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
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PmChip(
                    label = if (editMode) "Sair da edição" else "Editar",
                    selected = editMode,
                    onClick = onToggleEdit,
                )
                PmChip(
                    label = "Auto escalar",
                    selected = false,
                    onClick = {
                        if (!holder.isBusy) {
                            holder.applyTactics(
                                TacticsCommand.DelegateToAssistant(clubId),
                            )
                        }
                    },
                )
            }
            if (editMode) {
                Text(
                    "Modo edição: troque jogadores entre vagas, mude a " +
                        "formação acima e ajuste a instrução do titular " +
                        "selecionado. Posição livre arrastada não é salva " +
                        "pelo núcleo atual.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PmChip(
                        label = "Reconhecer improviso",
                        selected = acknowledge,
                        onClick = onToggleAcknowledge,
                    )
                    if (selected != null) {
                        PmChip(
                            label = "Perfil",
                            selected = false,
                            onClick = {
                                holder.fullProfilePlayerId =
                                    selected.playerId
                            },
                        )
                    }
                }
                if (starterRow != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RoleInstruction.entries.chunked(3).forEach { options ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                options.forEach { option ->
                                    OptionCellPm(
                                        label = instructionPt(option),
                                        selected =
                                            option == starterRow.instruction,
                                        modifier = Modifier.weight(1f),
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
                                repeat(3 - options.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "bench-header") {
                    SectionHeader("Reservas (${benchCards.size})")
                }
                item(key = "bench-grid") {
                    if (benchCards.isEmpty()) {
                        EmptyState("Banco vazio.")
                    } else {
                        CardGridPm(benchCards, selectedId, onCardTap)
                    }
                }
                item(key = "out-header") {
                    SectionHeader("Fora da lista (${outCards.size})")
                }
                item(key = "out-grid") {
                    if (outCards.isEmpty()) {
                        EmptyState("Todo o elenco está relacionado.")
                    } else {
                        CardGridPm(outCards, selectedId, onCardTap)
                    }
                }
            }
        }
    }
}

/**
 * Grade de cards com colunas pela largura real (drawer aberto ou
 * fechado): nunca corta card na horizontal nem fixa 3 colunas.
 */
@Composable
private fun CardGridPm(
    cards: List<TacticsCardPm>,
    selectedId: PlayerId?,
    onCardTap: (TacticsCardPm) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth.value + 8f) / 84f).toInt().coerceIn(2, 4)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cards.chunked(columns).forEach { rowCards ->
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
                            fillWidth = true,
                            onClick = { onCardTap(card) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - rowCards.size) {
                        Spacer(Modifier.weight(1f))
                    }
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
    // Três colunas que cabem na altura: presets | parâmetros do
    // preset inspecionado (com custo) | instrução individual em
    // grade. Sem rolagem vertical desnecessária.
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.weight(0.95f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader("Estilo / mentalidade")
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(TacticalPresets.ALL, key = { it.id }) { preset ->
                    val isInspected = preset.id == inspected.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isInspected) {
                                    tokens.surfaceElevated.toComposeColor()
                                } else {
                                    tokens.surface.toComposeColor()
                                },
                            )
                            .border(
                                1.dp,
                                if (isInspected) {
                                    tokens.accent.toComposeColor()
                                } else {
                                    tokens.border.toComposeColor()
                                },
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { inspectedId = preset.id }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            preset.name +
                                if (preset.id == model.presetId) {
                                    " · atual"
                                } else {
                                    ""
                                },
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            presetCostPt(preset),
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(1.05f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(tokens.surfaceElevated.toComposeColor())
                .border(
                    1.dp,
                    tokens.accent.toComposeColor().copy(alpha = 0.45f),
                    RoundedCornerShape(12.dp),
                )
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                "${inspected.name} · formação ${inspected.formation}",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val p = inspected.parameters
            MiniMetricPm("Ritmo", p.tempo)
            MiniMetricPm("Pressão", p.pressingIntensity)
            MiniMetricPm("Linha defensiva", p.defensiveLineHeight)
            MiniMetricPm("Largura", p.width)
            MiniMetricPm("Risco", p.riskTaking)
            MiniMetricPm("Passe direto", p.passingDirectness)
            MiniMetricPm("Contra-pressão", p.counterPressing)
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
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            if (inspected.id != model.presetId) {
                PrimaryButton(
                    "Aplicar ${inspected.name}",
                    enabled = !holder.isBusy,
                ) {
                    holder.applyTactics(
                        TacticsCommand.SetPreset(clubId, inspected.id),
                    )
                }
            } else {
                Text(
                    "Estilo atual · familiaridade " +
                        "${model.presetFamiliarity}/100 · coesão " +
                        "${model.cohesion}/100",
                    style = PmType.bodyStrong,
                    color = tokens.accent.toComposeColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(
            Modifier.weight(1.15f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RoleInstruction.entries.chunked(3).forEach { options ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                options.forEach { option ->
                                    OptionCellPm(
                                        label = instructionPt(option),
                                        selected =
                                            option == starter.instruction,
                                        modifier = Modifier.weight(1f),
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
                                repeat(3 - options.size) {
                                    Spacer(Modifier.weight(1f))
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
    // Funções à esquerda em linhas de 52dp (4 cabem com a nota);
    // titulares à direita em linhas compactas de 48dp com miniface.
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            Modifier.weight(1.2f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    SectionHeader(
                        when (target) {
                            "captain" -> "Escolher capitão (titulares)"
                            null -> "Toque numa função para escolher"
                            else -> "Escolher cobrador (titulares)"
                        },
                    )
                }
                PmChip(
                    label = "Auxiliar define tudo",
                    selected = false,
                    onClick = {
                        if (!holder.isBusy) {
                            holder.applyTactics(
                                TacticsCommand.DelegateToAssistant(clubId),
                            )
                        }
                    },
                )
            }
            if (starterCards.isEmpty()) {
                EmptyState("Sem titulares: monte o XI na aba Formações.")
            } else {
                LazyColumn(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    items(starterCards, key = { it.playerId.value }) { card ->
                        CompactPlayerRowPm(
                            title = card.name,
                            meta = "${card.position.labelPt} · forma " +
                                "${card.form} · condição ${card.condition}" +
                                (card.badge?.let { " · $it" } ?: ""),
                            trailing = card.overall.toString(),
                            highlighted = card.playerId == model.captainId ||
                                model.setPieceTakers.values
                                    .contains(card.playerId),
                            faceName = card.name,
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
            .height(52.dp)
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
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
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
            PmChip(label = "Limpar", selected = false, onClick = onClear)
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
        mutableStateOf<Map<PlayerId, Pair<TrainingFocus, Int>>>(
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
                modifier = Modifier.width(400.dp),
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
                // Três colunas na altura útil: plano | estrutura e
                // último relatório | departamento médico (lista).
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader("Plano da semana")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    tokens.surfaceElevated.toComposeColor(),
                                )
                                .border(
                                    1.dp,
                                    tokens.accent.toComposeColor()
                                        .copy(alpha = 0.45f),
                                    RoundedCornerShape(12.dp),
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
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
                        }
                        Spacer(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Ajustar") {
                                tab = TrainingTabPm.WEEK
                            }
                            SecondaryButton(
                                "Auxiliar",
                                enabled = !holder.isBusy,
                                onClick = ::useAssistant,
                            )
                        }
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader("Estrutura e elenco")
                        SummaryTilePm(
                            label = "Nível das instalações",
                            value = screen.facilitiesLevel?.toString()
                                ?: "—",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(tokens.surface.toComposeColor())
                                .border(
                                    1.dp,
                                    tokens.border.toComposeColor(),
                                    RoundedCornerShape(12.dp),
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MiniMetricPm("Condição média", avgCondition)
                            MiniMetricPm("Forma média", avgForm)
                            DetailLine(
                                "Indisponíveis",
                                unavailable.size.toString(),
                            )
                        }
                        if (report != null) {
                            PmCard(
                                title = "Último relatório · " +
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
                    Column(
                        Modifier.weight(1.1f).fillMaxHeight(),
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
                                    Arrangement.spacedBy(5.dp),
                            ) {
                                items(
                                    unavailable,
                                    key = { it.playerId.value },
                                ) { row ->
                                    CompactPlayerRowPm(
                                        title = row.name,
                                        meta = "${row.position.labelPt} · " +
                                            (row.unavailableReason ?: ""),
                                        trailing = row.overall.toString(),
                                        faceName = row.name,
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
            TrainingTabPm.WEEK -> Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    Modifier.weight(1.1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionHeader("Foco coletivo")
                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        items(TrainingFocus.entries, key = { it.name }) { option ->
                            val isSelected = option == focus
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) {
                                            tokens.surfaceElevated
                                                .toComposeColor()
                                        } else {
                                            tokens.surface.toComposeColor()
                                        },
                                    )
                                    .border(
                                        1.dp,
                                        if (isSelected) {
                                            tokens.accent.toComposeColor()
                                        } else {
                                            tokens.border.toComposeColor()
                                        },
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { focus = option }
                                    .padding(
                                        horizontal = 10.dp,
                                        vertical = 5.dp,
                                    ),
                                verticalArrangement =
                                    Arrangement.spacedBy(1.dp),
                            ) {
                                Text(
                                    trainingFocusPt(option),
                                    style = PmType.bodyStrong,
                                    color = tokens.textPrimary
                                        .toComposeColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    trainingFocusDescriptionPt(option),
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Column(
                    Modifier.weight(0.9f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionHeader("Intensidade")
                    TrainingIntensity.entries.forEach { option ->
                        OptionCellPm(
                            label = "${trainingIntensityPt(option)} · " +
                                "carga ${option.loadPoints}",
                            selected = option == intensity,
                            modifier = Modifier.fillMaxWidth(),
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
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (focus == TrainingFocus.RECOVERY) {
                        Text(
                            "Semana de recuperação: o elenco descansa, " +
                                "mas evolui pouco.",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionHeader("Resumo e salvar")
                    SummaryTilePm(
                        label = "Foco coletivo escolhido",
                        value = trainingFocusPt(focus),
                        modifier = Modifier.fillMaxWidth(),
                        note = trainingFocusDescriptionPt(focus),
                    )
                    SummaryTilePm(
                        label = "Focos individuais mantidos",
                        value = individual.size.toString(),
                        modifier = Modifier.fillMaxWidth(),
                        note = "editáveis na aba Individual",
                    )
                    Spacer(Modifier.weight(1f))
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
                // Elenco | foco em grade 3x3 | ajuste de carga e
                // salvar: as três colunas cabem na altura, sem a
                // rolagem da coluna única anterior.
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        Modifier.weight(1.15f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader(
                            "Elenco · ${individual.size} com foco",
                        )
                        LazyColumn(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            items(squad, key = { it.playerId.value }) { row ->
                                val own = individual[row.playerId]
                                CompactPlayerRowPm(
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
                                    faceName = row.name,
                                    onClick = { selectedId = row.playerId },
                                )
                            }
                        }
                    }
                    Column(
                        Modifier.weight(1.1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (selected == null) {
                            SectionHeader("Foco individual")
                            EmptyState(
                                "Selecione um jogador para dar foco " +
                                    "individual a ele.",
                            )
                        } else {
                            val own = individual[selected.playerId]
                            Row(
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(10.dp),
                            ) {
                                GeneratedMiniface(selected.name, 48.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        selected.name,
                                        style = PmType.blockTitle,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${selected.position.labelPt} · " +
                                            "${selected.age} anos · " +
                                            "OVR ${selected.overall} · " +
                                            "condição ${selected.fitness} · " +
                                            "forma ${selected.form}",
                                        style = PmType.meta,
                                        color = tokens.textSecondary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Column(
                                verticalArrangement =
                                    Arrangement.spacedBy(6.dp),
                            ) {
                                TrainingFocus.entries.chunked(3)
                                    .forEach { options ->
                                        Row(
                                            horizontalArrangement =
                                                Arrangement.spacedBy(6.dp),
                                        ) {
                                            options.forEach { option ->
                                                OptionCellPm(
                                                    label = trainingFocusPt(
                                                        option,
                                                    ),
                                                    selected =
                                                        own?.first == option,
                                                    modifier =
                                                        Modifier.weight(1f),
                                                    onClick = {
                                                        individual = individual +
                                                            (selected.playerId to
                                                                (option to
                                                                    (own?.second
                                                                        ?: 0)))
                                                    },
                                                )
                                            }
                                            repeat(3 - options.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                            }
                        }
                    }
                    Column(
                        Modifier.weight(0.9f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader("Ajuste de carga")
                        val ownSelected = selected?.let {
                            individual[it.playerId]
                        }
                        if (selected == null) {
                            Text(
                                "O ajuste (-2 a +2 sobre o coletivo) " +
                                    "aparece aqui depois de escolher o " +
                                    "jogador e o foco.",
                                style = PmType.meta,
                                color = tokens.textSecondary
                                    .toComposeColor(),
                            )
                        } else if (ownSelected == null) {
                            Text(
                                "${selected.name} segue o foco coletivo " +
                                    "(${trainingFocusPt(focus)}). Toque " +
                                    "num foco ao lado para individualizar.",
                                style = PmType.meta,
                                color = tokens.textSecondary
                                    .toComposeColor(),
                            )
                        } else {
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(6.dp),
                            ) {
                                (-2..2).forEach { offset ->
                                    OptionCellPm(
                                        label = signedOffset(offset),
                                        selected = ownSelected.second == offset,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            individual = individual +
                                                (selected.playerId to
                                                    (ownSelected.first to
                                                        offset))
                                        },
                                    )
                                }
                            }
                            SecondaryButton("Remover foco") {
                                individual =
                                    individual - selected.playerId
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        PrimaryButton(
                            "Salvar plano",
                            enabled = !holder.isBusy,
                            onClick = ::saveManual,
                        )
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
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        LazyColumn(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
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
                                CompactPlayerRowPm(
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
                                    faceName = row.playerName,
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
 * Sem painel de perfil: KPIs da academia no cabeçalho, lista em
 * largura cheia agrupada por setor, linha compacta com faixa de
 * potencial desenhada (estimativa, nunca verdade), tocar no jovem
 * abre o perfil em tela cheia e promover/dispensar moram na linha.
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${rows.size} jovem(ns) na base",
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        screen.lastIntakeSeasonYear?.let { year ->
                            "fornada $year · " +
                                "${screen.lastIntakeGeneratedCount ?: 0} jovens"
                        },
                        "potencial é faixa estimada, não valor exato",
                    ).joinToString(" · "),
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            screen.academyLevel?.let {
                PmChip(label = "Academia nível $it")
            }
            screen.weeklyInvestmentEur?.let {
                PmChip(label = "Investimento ${eur(it)}/semana")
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
            // Cabeçalho de colunas alinhado com a linha.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.width(40.dp))
                Box(Modifier.width(44.dp))
                Text(
                    "JOVEM",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "POTENCIAL ESTIMADO",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    modifier = Modifier.width(130.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Box(Modifier.width(52.dp))
                Box(Modifier.width(194.dp))
            }
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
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
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(10.dp))
            .clickable(onClick = onProfile)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GeneratedMiniface(row.name ?: "Jovem", 40.dp)
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            val youthPosition = row.position
            if (youthPosition != null) {
                PositionChipPm(youthPosition)
            }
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
                    "fornada ${row.intakeSeasonYear}",
                    "${row.professionalMinutes} min de profissional",
                ).joinToString(" · "),
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Faixa de potencial desenhada sobre 0–100 (estimativa).
        Column(
            Modifier.width(130.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                "${row.estimatedPotential.low}–" +
                    "${row.estimatedPotential.high}",
                style = PmType.tableNumber,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.surfaceElevated.toComposeColor()),
            ) {
                val start = row.estimatedPotential.low
                    .coerceIn(0, 100) / 100f
                val end = row.estimatedPotential.high
                    .coerceIn(0, 100) / 100f
                Box(
                    Modifier
                        .fillMaxWidth(end)
                        .fillMaxHeight(),
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(
                                if (end > 0f) {
                                    ((end - start) / end)
                                        .coerceIn(0f, 1f)
                                } else {
                                    0f
                                },
                            )
                            .align(Alignment.CenterEnd)
                            .clip(RoundedCornerShape(999.dp))
                            .background(tokens.accent.toComposeColor()),
                    )
                }
            }
        }
        val youthOverall = row.overall
        if (youthOverall != null) {
            OvrSealPm(youthOverall)
        } else {
            Box(Modifier.width(52.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PmChip(
                label = "Promover",
                selected = true,
                onClick = { if (!busy) onPromote() },
            )
            PmChip(
                label = "Dispensar",
                selected = false,
                onClick = { if (!busy) onRelease() },
            )
        }
    }
}


/**
 * Mercado transportado do antigo (item 21): abas, linha rica, detalhe
 * do alvo e proposta em etapas em `ClubMarketScreens.kt`.
 */
@Composable
fun MarketScreen(holder: AppHolder) = MarketBoardScreen(holder)

/**
 * Olheiros redesenhados (item 22): central, missões, relatórios com
 * incerteza e shortlist em `ClubMarketScreens.kt`.
 */
@Composable
fun ScoutingScreen(holder: AppHolder) = ScoutingBoardScreen(holder)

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

/**
 * Diretoria transportada do antigo (item 23): anel de confiança,
 * pilares, pressão, objetivos e linha do tempo em
 * `ClubMarketScreens.kt`.
 */
@Composable
fun BoardScreen(holder: AppHolder) = BoardRoomScreen(holder)

/**
 * Comissão Técnica redesenhada (item 24), sem bloco de custo semanal:
 * grade de cards por papel em `ClubMarketScreens.kt`.
 */
@Composable
fun StaffScreen(holder: AppHolder) = StaffBoardScreen(holder)

/**
 * Treinador (item 25, antes Carreira): avatar desenhado, dados de
 * carreira, propostas e demissão em `ClubMarketScreens.kt`.
 */
@Composable
fun ManagerHistoryScreen(holder: AppHolder) = CoachScreen(holder)

@Composable
fun SettingsScreen(holder: AppHolder) {
    val context = holder.readContext() ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world, holder.slots) {
        ScreenReadModelBuilder.settings(context, holder.slots)
    }
    val tokens = LocalTokens.current
    // Duas colunas p/ caber nos 348dp uteis sem rolagem: temas em
    // grade a esquerda, treinador/dados/acoes a direita. O tema
    // continua morando aqui e vale na hora.
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.weight(1.15f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader(title = "Tema (vale na hora)")
            screen.availableThemes.chunked(3).forEach { rowThemes ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowThemes.forEach { theme ->
                        val selected = theme.id == holder.theme.id
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(
                                    RoundedCornerShape(
                                        PmLayout.cardRadius,
                                    ),
                                )
                                .background(
                                    theme.tokens.surface.toComposeColor(),
                                )
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) {
                                        theme.tokens.accent
                                            .toComposeColor()
                                    } else {
                                        theme.tokens.border
                                            .toComposeColor()
                                    },
                                    RoundedCornerShape(
                                        PmLayout.cardRadius,
                                    ),
                                )
                                .clickable { holder.selectTheme(theme) }
                                .padding(10.dp),
                        ) {
                            Column(
                                verticalArrangement =
                                    Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    theme.displayName,
                                    style = PmType.bodyStrong,
                                    color = theme.tokens.textPrimary
                                        .toComposeColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(6.dp),
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                ) {
                                    listOf(
                                        theme.tokens.accent,
                                        theme.tokens.success,
                                        theme.tokens.warning,
                                    ).forEach { swatch ->
                                        Box(
                                            Modifier
                                                .width(22.dp)
                                                .height(10.dp)
                                                .clip(
                                                    RoundedCornerShape(
                                                        999.dp,
                                                    ),
                                                )
                                                .background(
                                                    swatch.toComposeColor(),
                                                ),
                                        )
                                    }
                                    if (selected) {
                                        Text(
                                            "atual",
                                            style = PmType.meta,
                                            color = theme.tokens.accent
                                                .toComposeColor(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    repeat(3 - rowThemes.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Column(
            Modifier.weight(0.85f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
            SecondaryButton(
                "Carreiras: exportar / importar",
                onClick = holder::openSlotsFromCareer,
            )
            SecondaryButton(
                "Salvar e voltar ao menu",
                onClick = holder::exitToMenu,
            )
            Text(
                "Tema atual: ${holder.theme.displayName}. A troca " +
                    "vale na hora em todas as telas.",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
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
