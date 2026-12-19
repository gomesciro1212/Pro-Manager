package com.kaiser.promanager.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.scouting.ScoutingEngine
import com.kaiser.promanager.core.scouting.ScoutingResult
import com.kaiser.promanager.core.tactics.TacticsEngine
import com.kaiser.promanager.core.tactics.TacticsReadModel
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.state.CareerCommandOutcome
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Perfil completo em tela cheia (sem drawer, sem painel lateral):
 * hero fixo à esquerda estilo card EA FC do antigo (miniface gerada,
 * OVR exato em losango, posição, clube, valor) e abas à direita
 * (Visão geral / Atributos com radar hexagonal / Temporada /
 * Contrato). Tudo dimensionado para a altura do Redmi deitado
 * (~393dp): nenhuma aba precisa rolar. Próprio clube mostra atributo
 * verdadeiro; alheio só estimativa do scout em faixa, com o radar
 * desenhando o polígono de incerteza — verdade nunca vaza.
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
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(horizontal = PmLayout.edgeInset, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Hero lateral fixo.
        Column(
            modifier = Modifier
                .width(248.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            tokens.surfaceElevated.toComposeColor(),
                            tokens.surface.toComposeColor(),
                        ),
                    ),
                )
                .border(
                    1.dp,
                    tokens.accent.toComposeColor().copy(alpha = 0.45f),
                    RoundedCornerShape(16.dp),
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GeneratedMiniface(profile.name, 84.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    OvrDiamond(profile.overall, size = 46.dp)
                    Text(
                        "OVR exato",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                    )
                    PositionChipPm(profile.position)
                }
            }
            Text(
                profile.name,
                style = PmType.screenTitle,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${profile.position.labelPt}" +
                    (profile.secondaryPositions
                        .takeIf { it.isNotEmpty() }
                        ?.joinToString(", ", prefix = " (", postfix = ")") {
                            it.labelPt
                        } ?: "") +
                    " · ${profile.age} anos · ${profile.nationalityCode}",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                profile.clubName ?: "Agente livre",
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            profile.unavailableReason?.let { reason ->
                Text(
                    reason,
                    style = PmType.bodyStrong,
                    color = tokens.warning.toComposeColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            DetailLine(
                "Valor de mercado",
                profile.marketValueEur?.let { eur(it) },
            )
            if (profile.ownClub) {
                DetailLine("Potencial", profile.potential?.toString())
                DetailLine("Papel no elenco", profile.squadRole)
            } else {
                val estimate = profile.estimatedPotential
                DetailLine(
                    "Potencial estimado",
                    estimate?.let { "${it.low}–${it.high}" },
                )
                DetailLine(
                    "Confiança do scout",
                    profile.estimateConfidence?.toString(),
                )
            }
        }
        // Abas + conteúdo + ações: conteúdo com peso, ações sempre
        // visíveis embaixo (nada cortado pela altura).
        Column(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PmTabs(
                labels = listOf(
                    "Visão geral", "Atributos", "Temporada", "Contrato",
                ),
                selectedIndex = tab.ordinal,
                onSelect = { tab = ProfileTab.entries[it] },
                modifier = Modifier.fillMaxWidth(),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    ProfileTab.OVERVIEW -> ProfileOverviewPm(profile)
                    ProfileTab.ATTRIBUTES -> ProfileAttributesPm(profile)
                    ProfileTab.SEASON -> ProfileSeasonPm(profile)
                    ProfileTab.CONTRACT -> ProfileContractPm(profile)
                }
            }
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
                SecondaryButton("Voltar") {
                    holder.fullProfilePlayerId = null
                }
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

private typealias ProfileModel =
    com.kaiser.promanager.core.tactics.PlayerProfileModel

/** Tile de métrica do perfil: rótulo, valor grande e barra opcional. */
@Composable
private fun ProfileTilePm(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    barValue: Int? = null,
    note: String? = null,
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
            style = PmType.bigNumber,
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProfileOverviewPm(profile: ProfileModel) {
    val tokens = LocalTokens.current
    if (!profile.ownClub) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val estimate = profile.estimatedPotential
                ProfileTilePm(
                    label = "Potencial estimado",
                    value = estimate?.let { "${it.low}–${it.high}" } ?: "—",
                    modifier = Modifier.weight(1f),
                    note = if (estimate == null) {
                        "sem relatório do scout"
                    } else {
                        "faixa, não valor exato"
                    },
                )
                ProfileTilePm(
                    label = "Confiança do scout",
                    value = profile.estimateConfidence?.toString() ?: "—",
                    modifier = Modifier.weight(1f),
                    barValue = profile.estimateConfidence,
                )
                ProfileTilePm(
                    label = "Valor de mercado",
                    value = profile.marketValueEur?.let { eur(it) } ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                if (profile.estimatedPotential == null) {
                    "Sem estimativa do scout. Peça um relatório abaixo " +
                        "ou na tela de Olheiros: o overall é exato, o " +
                        "resto só aparece como faixa estimada."
                } else {
                    "Jogador de outro clube: overall exato, potencial e " +
                        "atributos apenas como faixa estimada do scout, " +
                        "que estreita com observação."
                },
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
        return
    }
    val potential = profile.potential
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileTilePm(
                label = "Potencial",
                value = potential?.toString() ?: "—",
                modifier = Modifier.weight(1f),
                note = potential?.let {
                    val delta = it - profile.overall
                    when {
                        delta > 0 -> "+$delta sobre o OVR atual"
                        delta < 0 -> "$delta sob o OVR atual"
                        else -> "no teto do OVR atual"
                    }
                },
            )
            ProfileTilePm(
                label = "Forma (0–100)",
                value = profile.form?.toString() ?: "—",
                modifier = Modifier.weight(1f),
                barValue = profile.form,
            )
            ProfileTilePm(
                label = "Moral (0–100)",
                value = profile.morale?.toString() ?: "—",
                modifier = Modifier.weight(1f),
                barValue = profile.morale,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileTilePm(
                label = "Condição física (0–100)",
                value = profile.fitness?.toString() ?: "—",
                modifier = Modifier.weight(1f),
                barValue = profile.fitness,
            )
            ProfileTilePm(
                label = "Fadiga acumulada",
                value = profile.fatigue?.toString() ?: "—",
                modifier = Modifier.weight(1f),
                note = "sobe com minutos e carga",
            )
            ProfileTilePm(
                label = "Familiaridade tática (0–100)",
                value = profile.tacticalFamiliarity?.toString() ?: "—",
                modifier = Modifier.weight(1f),
                barValue = profile.tacticalFamiliarity,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileTilePm(
                label = "Papel no elenco",
                value = profile.squadRole ?: "—",
                modifier = Modifier.weight(1f),
            )
            ProfileTilePm(
                label = "Valor de mercado",
                value = profile.marketValueEur?.let { eur(it) } ?: "—",
                modifier = Modifier.weight(2f),
            )
        }
    }
}

/** Eixo do radar: média dos atributos reais (ou das faixas) do grupo. */
private data class RadarAxisPm(val label: String, val low: Int, val high: Int)

private fun radarAxesPm(profile: ProfileModel): List<RadarAxisPm> {
    val exact = profile.attributes.orEmpty()
    val estimated = profile.estimatedAttributes.orEmpty()
    val goalkeeper = exact.containsKey("reflexes") ||
        estimated.containsKey("reflexes")
    val groups = if (goalkeeper) {
        listOf(
            "Reflexo" to listOf("reflexes"),
            "Segurança" to listOf("handling"),
            "Jogo aéreo" to listOf("aerialReach", "jumping"),
            "Um contra um" to listOf("oneOnOne"),
            "Distribuição" to listOf("distribution", "passing"),
            "Posicionamento" to listOf("positioning", "composure"),
        )
    } else {
        listOf(
            "Ritmo" to listOf("pace", "agility"),
            "Finalização" to listOf("finishing", "heading"),
            "Passe" to listOf("passing", "vision", "crossing"),
            "Drible" to listOf("dribbling", "technique"),
            "Defesa" to listOf("tackling", "positioning"),
            "Físico" to listOf("strength", "stamina", "jumping"),
        )
    }
    return groups.mapNotNull { (label, keys) ->
        val exactValues = keys.mapNotNull { exact[it] }
        val ranges = keys.mapNotNull { estimated[it] }
        when {
            exactValues.isNotEmpty() -> {
                val avg = exactValues.sum() / exactValues.size
                RadarAxisPm(label, avg, avg)
            }
            ranges.isNotEmpty() -> RadarAxisPm(
                label,
                ranges.sumOf { it.low } / ranges.size,
                ranges.sumOf { it.high } / ranges.size,
            )
            else -> null
        }
    }
}

/**
 * Radar hexagonal do antigo: polígono exato para o próprio jogador;
 * para alheio, faixa entre o polígono baixo e o alto (incerteza do
 * scout desenhada, sem inventar ponto exato).
 */
@Composable
private fun HexRadarPm(axes: List<RadarAxisPm>, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    val gridColor = tokens.border.toComposeColor()
    val accent = tokens.accent.toComposeColor()
    Box(modifier = modifier) {
        Canvas(Modifier.fillMaxSize().padding(18.dp)) {
            if (axes.size < 3) return@Canvas
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = minOf(size.width, size.height) / 2f
            fun point(index: Int, fraction: Float): Offset {
                val angle = -PI / 2.0 + index * 2.0 * PI / axes.size
                return Offset(
                    center.x + (radius * fraction * cos(angle)).toFloat(),
                    center.y + (radius * fraction * sin(angle)).toFloat(),
                )
            }
            fun polygon(fractions: List<Float>): Path = Path().apply {
                fractions.forEachIndexed { index, fraction ->
                    val p = point(index, fraction)
                    if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
                close()
            }
            listOf(0.33f, 0.66f, 1f).forEach { ring ->
                drawPath(
                    polygon(List(axes.size) { ring }),
                    gridColor,
                    style = Stroke(width = 1.5f),
                )
            }
            axes.indices.forEach { index ->
                drawLine(gridColor, center, point(index, 1f), strokeWidth = 1f)
            }
            val highFractions = axes.map { (it.high / 100f).coerceIn(0f, 1f) }
            val lowFractions = axes.map { (it.low / 100f).coerceIn(0f, 1f) }
            drawPath(polygon(highFractions), accent.copy(alpha = 0.28f))
            if (lowFractions != highFractions) {
                drawPath(
                    polygon(lowFractions),
                    accent.copy(alpha = 0.45f),
                )
                drawPath(
                    polygon(lowFractions),
                    accent,
                    style = Stroke(width = 2f),
                )
            }
            drawPath(
                polygon(highFractions),
                accent,
                style = Stroke(width = 2.5f),
            )
        }
        // Rótulos dos eixos nas pontas (ordem do relógio, topo primeiro).
        val alignments = listOf(
            Alignment.TopCenter,
            Alignment.CenterEnd,
            Alignment.CenterEnd,
            Alignment.BottomCenter,
            Alignment.CenterStart,
            Alignment.CenterStart,
        )
        val yOffsets = listOf(0, -56, 56, 0, 56, -56)
        axes.take(6).forEachIndexed { index, axis ->
            Text(
                text = if (axis.low == axis.high) {
                    "${axis.label} ${axis.high}"
                } else {
                    "${axis.label} ${axis.low}–${axis.high}"
                },
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                modifier = Modifier
                    .align(alignments[index])
                    .offset(y = yOffsets[index].dp),
            )
        }
    }
}

@Composable
private fun ProfileAttributesPm(profile: ProfileModel) {
    val tokens = LocalTokens.current
    val axes = remember(profile) { radarAxesPm(profile) }
    if (profile.ownClub) {
        val attributes = profile.attributes.orEmpty()
        if (attributes.isEmpty()) {
            EmptyState("Atributos não disponíveis para este jogador.")
            return
        }
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HexRadarPm(axes, Modifier.width(232.dp).fillMaxHeight())
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                attributes.entries
                    .sortedByDescending { it.value }
                    .chunked(2)
                    .forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            pair.forEach { (name, value) ->
                                MetricBarRow(
                                    label = attributePt(name),
                                    value = value,
                                    modifier = Modifier.weight(1f),
                                    labelWidth = 96.dp,
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
            }
        }
        return
    }
    val estimated = profile.estimatedAttributes.orEmpty()
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "Estimativas do scout" +
                (profile.estimateConfidence?.let { " · confiança $it" }
                    ?: "") +
                ". Atributo verdadeiro de jogador alheio nunca é mostrado.",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (estimated.isEmpty()) {
            EmptyState(
                "Sem estimativa ainda. Observe o jogador com um " +
                    "olheiro para estreitar as faixas.",
            )
        } else {
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HexRadarPm(axes, Modifier.width(232.dp).fillMaxHeight())
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    estimated.entries
                        .sortedBy { it.key }
                        .chunked(2)
                        .forEach { pair ->
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(14.dp),
                            ) {
                                pair.forEach { (name, range) ->
                                    RangeBarRowPm(
                                        label = attributePt(name),
                                        low = range.low,
                                        high = range.high,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                }
            }
        }
    }
}

/** Barra de faixa estimada: segmento low–high sobre a trilha 0–100. */
@Composable
private fun RangeBarRowPm(
    label: String,
    low: Int,
    high: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(96.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            val start = (low.coerceIn(0, 100)) / 100f
            val end = (high.coerceIn(0, 100)) / 100f
            Box(
                Modifier
                    .fillMaxWidth(end)
                    .height(7.dp)
                    .padding(start = 0.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(
                            if (end > 0f) {
                                ((end - start) / end).coerceIn(0f, 1f)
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
        Text(
            "$low–$high",
            style = PmType.tableNumber,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
            modifier = Modifier.width(52.dp),
        )
    }
}

@Composable
private fun ProfileSeasonPm(profile: ProfileModel) {
    val tokens = LocalTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileTilePm(
                label = "Jogos na temporada",
                value = profile.seasonAppearances?.toString() ?: "—",
                modifier = Modifier.weight(1f),
            )
            ProfileTilePm(
                label = "Gols",
                value = profile.seasonGoals?.toString() ?: "—",
                modifier = Modifier.weight(1f),
            )
            ProfileTilePm(
                label = "Assistências",
                value = profile.seasonAssists?.toString() ?: "—",
                modifier = Modifier.weight(1f),
            )
            ProfileTilePm(
                label = "Nota média",
                value = profile.averageRating?.let {
                    PtBrFormat.decimal2(it)
                } ?: "—",
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            "Números da temporada corrente nesta carreira. Histórico " +
                "de temporadas anteriores não é guardado pelo núcleo " +
                "atual, então não é desenhado aqui.",
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
        )
    }
}

@Composable
private fun ProfileContractPm(profile: ProfileModel) {
    val tokens = LocalTokens.current
    if (!profile.ownClub) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileTilePm(
                    label = "Valor de mercado",
                    value = profile.marketValueEur?.let { eur(it) } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                ProfileTilePm(
                    label = "Clube atual",
                    value = profile.clubName ?: "Agente livre",
                    modifier = Modifier.weight(2f),
                )
            }
            Text(
                "Contrato de jogador alheio não é público. A proposta " +
                    "no Mercado declara salário e anos antes de enviar.",
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileTilePm(
                label = "Salário semanal",
                value = profile.weeklyWageEur?.let { eur(it) } ?: "—",
                modifier = Modifier.weight(1f),
            )
            ProfileTilePm(
                label = "Contrato até a temporada",
                value = profile.contractUntilSeasonYear?.toString() ?: "—",
                modifier = Modifier.weight(1f),
            )
            ProfileTilePm(
                label = "Valor de mercado",
                value = profile.marketValueEur?.let { eur(it) } ?: "—",
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            "Renovar abre a proposta de novo salário e anos; o jogador " +
                "pode recusar e a margem salarial é conferida pelo núcleo.",
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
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
    "technique" -> "Técnica"
    "jumping" -> "Impulsão"
    "aerialReach" -> "Alcance aéreo"
    "oneOnOne" -> "Um contra um"
    "distribution" -> "Distribuição"
    "longShots", "long_shots" -> "Chute de longe"
    "penalties" -> "Pênaltis"
    "freeKicks", "free_kicks" -> "Bola parada"
    else -> name.replaceFirstChar { it.uppercase() }
}
