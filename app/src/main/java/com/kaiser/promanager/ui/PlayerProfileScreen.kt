package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.scouting.ScoutingEngine
import com.kaiser.promanager.core.scouting.ScoutingResult
import com.kaiser.promanager.core.tactics.TacticsEngine
import com.kaiser.promanager.core.tactics.TacticsReadModel
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.state.CareerCommandOutcome
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/**
 * Perfil completo em tela própria, abas Visão geral / Atributos /
 * Temporada / Contrato. Próprio clube mostra atributo verdadeiro; alheio
 * só estimativa do scout com confiança, declarada na aba.
 */

private enum class ProfileTab { OVERVIEW, ATTRIBUTES, SEASON, CONTRACT }

@Composable
fun FullPlayerProfileScreen(holder: AppHolder, playerId: PlayerId) {
    val tokens = LocalTokens.current
    val context = holder.readContext()
    val world = holder.world
    if (context == null || world == null) {
        EmptyState("Sem carreira aberta.")
        return
    }
    val viewerClubId = holder.userClubId
        ?: world.career.players[playerId]?.clubId
    if (viewerClubId == null) {
        EmptyState("Perfil indisponível sem clube de referência.")
        return
    }
    val profile = remember(world, playerId) {
        TacticsReadModel.profile(
            career = world.career,
            playerBases = context.playerBases,
            clubBases = context.clubBases,
            viewerClubId = viewerClubId,
            playerId = playerId,
        )
    }
    if (profile == null) {
        Column(
            Modifier.fillMaxSize().padding(PmLayout.edgeInset),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EmptyState("Jogador não encontrado nesta carreira.")
            SecondaryButton("Voltar") { holder.fullProfilePlayerId = null }
        }
        return
    }
    var tab by remember(playerId) { mutableStateOf(ProfileTab.OVERVIEW) }
    var renewOpen by remember(playerId) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(horizontal = PmLayout.edgeInset, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InitialsAvatar(profile.name, PmLayout.minifaceLargeSize)
            Column(Modifier.weight(1f)) {
                Text(
                    profile.name,
                    style = PmType.screenTitle,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Text(
                    "${profile.position.labelPt}" +
                        (profile.secondaryPositions
                            .takeIf { it.isNotEmpty() }
                            ?.joinToString(", ", prefix = " (", postfix = ")") {
                                it.labelPt
                            } ?: "") +
                        " · ${profile.age} anos · ${profile.nationalityCode} · " +
                        (profile.clubName ?: "agente livre"),
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                profile.unavailableReason?.let { reason ->
                    Text(
                        reason,
                        style = PmType.bodyStrong,
                        color = tokens.warning.toComposeColor(),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    profile.overall.toString(),
                    style = PmType.bigNumber,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Text(
                    "OVR exato",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            SecondaryButton("Voltar") { holder.fullProfilePlayerId = null }
        }
        ChipRow(
            options = ProfileTab.entries,
            selected = tab,
            label = { item ->
                when (item) {
                    ProfileTab.OVERVIEW -> "Visão geral"
                    ProfileTab.ATTRIBUTES -> "Atributos"
                    ProfileTab.SEASON -> "Temporada"
                    ProfileTab.CONTRACT -> "Contrato"
                }
            },
            onSelect = { tab = it },
        )
        when (tab) {
            ProfileTab.OVERVIEW -> Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (profile.ownClub) {
                    DetailLine("Potencial", profile.potential?.toString())
                    DetailLine("Forma (0–100)", profile.form?.toString())
                    DetailLine("Moral (0–100)", profile.morale?.toString())
                    DetailLine(
                        "Condição física (0–100)",
                        profile.fitness?.toString(),
                    )
                    DetailLine("Fadiga acumulada", profile.fatigue?.toString())
                    DetailLine(
                        "Familiaridade tática (0–100)",
                        profile.tacticalFamiliarity?.toString(),
                    )
                    DetailLine("Papel no elenco", profile.squadRole)
                } else {
                    val estimate = profile.estimatedPotential
                    if (estimate == null) {
                        EmptyState(
                            "Sem estimativa do scout. Peça um relatório " +
                                "abaixo ou na tela de Olheiros.",
                        )
                    } else {
                        DetailLine(
                            "Potencial estimado",
                            "${estimate.low}–${estimate.high}" +
                                (profile.estimateConfidence?.let {
                                    " · confiança $it"
                                } ?: ""),
                        )
                    }
                }
                DetailLine(
                    "Valor de mercado",
                    profile.marketValueEur?.let { eur(it) },
                )
            }
            ProfileTab.ATTRIBUTES -> {
                if (profile.ownClub) {
                    val attributes = profile.attributes.orEmpty()
                    if (attributes.isEmpty()) {
                        EmptyState("Atributos não disponíveis para este jogador.")
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            items(
                                attributes.entries.sortedByDescending {
                                    it.value
                                },
                                key = { it.key },
                            ) { (name, value) ->
                                DetailLine(attributePt(name), value.toString())
                            }
                        }
                    }
                } else {
                    val estimated = profile.estimatedAttributes.orEmpty()
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Estimativas do scout" +
                                (profile.estimateConfidence?.let {
                                    " · confiança $it"
                                } ?: "") +
                                ". Atributo verdadeiro de jogador alheio " +
                                "nunca é mostrado.",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        if (estimated.isEmpty()) {
                            EmptyState(
                                "Sem estimativa ainda. Observe o jogador " +
                                    "com um olheiro para estreitar as faixas.",
                            )
                        } else {
                            LazyColumn(
                                verticalArrangement =
                                    Arrangement.spacedBy(2.dp),
                            ) {
                                items(
                                    estimated.entries.sortedBy { it.key },
                                    key = { it.key },
                                ) { (name, range) ->
                                    DetailLine(
                                        attributePt(name),
                                        "${range.low}–${range.high}",
                                    )
                                }
                            }
                        }
                    }
                }
            }
            ProfileTab.SEASON -> Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DetailLine("Jogos", profile.seasonAppearances?.toString())
                DetailLine("Gols", profile.seasonGoals?.toString())
                DetailLine("Assistências", profile.seasonAssists?.toString())
                DetailLine(
                    "Nota média",
                    profile.averageRating?.let {
                        it.toString().replace('.', ',')
                    },
                )
            }
            ProfileTab.CONTRACT -> Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (profile.ownClub) {
                    DetailLine(
                        "Salário semanal",
                        profile.weeklyWageEur?.let { eur(it) },
                    )
                    DetailLine(
                        "Contrato até a temporada",
                        profile.contractUntilSeasonYear?.toString(),
                    )
                    DetailLine(
                        "Valor de mercado",
                        profile.marketValueEur?.let { eur(it) },
                    )
                } else {
                    EmptyState(
                        "Contrato de jogador alheio não é público. " +
                            "A proposta no Mercado declara salário e anos " +
                            "antes de enviar.",
                    )
                    DetailLine(
                        "Valor de mercado",
                        profile.marketValueEur?.let { eur(it) },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (profile.ownClub) {
                PrimaryButton(
                    "Renovar contrato",
                    enabled = !holder.isBusy,
                ) { renewOpen = true }
            } else {
                PrimaryButton("Negociar no Mercado") {
                    holder.fullProfilePlayerId = null
                    holder.destination = ScreenDestination.MARKET
                }
                ScoutActions(holder, playerId)
            }
        }
    }
    if (renewOpen) {
        RenewPlayerDialog(
            playerName = profile.name,
            currentWageEur = profile.weeklyWageEur ?: 0L,
            onDismiss = { renewOpen = false },
            onSubmit = { wage, years ->
                renewOpen = false
                holder.careerCommand("Renovando o contrato…") {
                        career, context, pkg ->
                    when (
                        val result = MarketEngine.renewContract(
                            career = career,
                            date = context.date,
                            seasonYear = career.seasonYear,
                            playerId = playerId,
                            weeklyWageEur = wage,
                            years = years,
                            releaseClauseEur = null,
                            playerBases = TacticsEngine.effectiveBases(
                                career, pkg.players,
                            ),
                        )
                    ) {
                        is MarketEngine.MarketResult.Success ->
                            CareerCommandOutcome.Success(
                                result.career,
                                "Renovação registrada para ${profile.name}. " +
                                    "Se o jogador recusar, fica no histórico " +
                                    "de negociações.",
                            )
                        is MarketEngine.MarketResult.Failure ->
                            CareerCommandOutcome.Failure(result.reason)
                    }
                }
            },
        )
    }
}

@Composable
private fun ScoutActions(holder: AppHolder, playerId: PlayerId) {
    val world = holder.world ?: return
    val clubId = holder.userClubId ?: return
    val scout = world.career.development.scouting.scouts.values
        .firstOrNull { it.clubId == clubId }
    if (scout == null) {
        SecondaryButton("Contratar olheiro") {
            holder.fullProfilePlayerId = null
            holder.destination = ScreenDestination.SCOUTING
        }
        return
    }
    SecondaryButton("Pedir relatório", enabled = !holder.isBusy) {
        holder.careerCommand("Pedindo relatório ao scout…") {
                career, context, pkg ->
            when (
                val result = ScoutingEngine.requestReport(
                    career, context.date, clubId, scout.scoutId, playerId,
                    TacticsEngine.effectiveBases(career, pkg.players),
                )
            ) {
                is ScoutingResult.Success -> CareerCommandOutcome.Success(
                    result.career,
                    "Relatório pedido a ${scout.name}.",
                )
                is ScoutingResult.Failure ->
                    CareerCommandOutcome.Failure(result.error.message)
            }
        }
    }
    SecondaryButton("Observar", enabled = !holder.isBusy) {
        holder.careerCommand("Observando o jogador…") { career, context, pkg ->
            when (
                val result = ScoutingEngine.observePlayer(
                    career, context.date, clubId, scout.scoutId, playerId,
                    TacticsEngine.effectiveBases(career, pkg.players),
                )
            ) {
                is ScoutingResult.Success -> CareerCommandOutcome.Success(
                    result.career,
                    "${scout.name} observando o jogador: as faixas " +
                        "estreitam com o conhecimento.",
                )
                is ScoutingResult.Failure ->
                    CareerCommandOutcome.Failure(result.error.message)
            }
        }
    }
}

@Composable
private fun RenewPlayerDialog(
    playerName: String,
    currentWageEur: Long,
    onDismiss: () -> Unit,
    onSubmit: (Long, Int) -> Unit,
) {
    val tokens = LocalTokens.current
    var wageText by remember { mutableStateOf(currentWageEur.toString()) }
    var years by remember { mutableStateOf(3) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated.toComposeColor(),
        title = {
            Text(
                "Renovar: $playerName",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PmTextField(
                    "Novo salário semanal (€)", wageText, numeric = true,
                ) { wageText = it.filter { ch -> ch.isDigit() } }
                StepperField(
                    "Anos", years.toString(),
                    onMinus = { years = (years - 1).coerceAtLeast(1) },
                    onPlus = { years = (years + 1).coerceAtMost(5) },
                )
                Text(
                    "Atual: ${eur(currentWageEur)}/semana. O jogador pode " +
                        "recusar; a margem salarial é conferida pelo núcleo.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        },
        confirmButton = {
            PrimaryButton("Propor renovação") {
                onSubmit(wageText.toLongOrNull() ?: currentWageEur, years)
            }
        },
        dismissButton = { SecondaryButton("Cancelar", onClick = onDismiss) },
    )
}

/** Nome estável de atributo do núcleo em PT-BR de exibição. */
private fun attributePt(name: String): String = when (name) {
    "pace" -> "Velocidade"
    "acceleration" -> "Aceleração"
    "finishing" -> "Finalização"
    "shooting" -> "Chute"
    "passing" -> "Passe"
    "vision" -> "Visão"
    "dribbling" -> "Drible"
    "ballControl", "ball_control" -> "Controle de bola"
    "defending", "tackling" -> "Desarme"
    "marking" -> "Marcação"
    "positioning" -> "Posicionamento"
    "heading" -> "Cabeceio"
    "strength" -> "Força"
    "stamina" -> "Resistência"
    "agility" -> "Agilidade"
    "balance" -> "Equilíbrio"
    "composure" -> "Frieza"
    "decisions", "decisionMaking" -> "Decisão"
    "workRate", "work_rate" -> "Entrega"
    "teamwork" -> "Trabalho em equipe"
    "leadership" -> "Liderança"
    "goalkeeping", "reflexes" -> "Reflexo (goleiro)"
    "handling" -> "Segurança (goleiro)"
    "aerial" -> "Jogo aéreo"
    "crossing" -> "Cruzamento"
    "longShots", "long_shots" -> "Chute de longe"
    "penalties" -> "Pênaltis"
    "freeKicks", "free_kicks" -> "Bola parada"
    else -> name.replaceFirstChar { it.uppercase() }
}
