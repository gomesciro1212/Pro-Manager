package com.kaiser.promanager.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.kaiser.promanager.core.management.ManagementCommandResult
import com.kaiser.promanager.core.management.ManagementEngine
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.BoardPressureLevel
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.ScoutRecommendation
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.StaffSpecialty
import com.kaiser.promanager.core.model.TenureEndReason
import com.kaiser.promanager.core.presentation.readmodel.BoardObjectiveRow
import com.kaiser.promanager.core.presentation.readmodel.MarketSearchRow
import com.kaiser.promanager.core.presentation.readmodel.NegotiationRow
import com.kaiser.promanager.core.presentation.readmodel.ScoutReportRow
import com.kaiser.promanager.core.presentation.readmodel.ScreenReadModelBuilder
import com.kaiser.promanager.core.presentation.theme.AvatarAxis
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarSelection
import com.kaiser.promanager.core.scouting.ComparisonRow
import com.kaiser.promanager.core.scouting.PublicSearchFilter
import com.kaiser.promanager.core.scouting.ScoutingEngine
import com.kaiser.promanager.core.scouting.ScoutingResult
import com.kaiser.promanager.core.staff.StaffCandidate
import com.kaiser.promanager.core.staff.StaffEngine
import com.kaiser.promanager.core.tactics.TacticsEngine
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.state.CareerCommandOutcome
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor
import kotlin.math.cos
import kotlin.math.sin

/**
 * Frente D (itens 21–25 do relatório de playtest, 19 dez 2026): Mercado,
 * Olheiros, Diretoria, Comissão Técnica e Treinador transportados/
 * redesenhados do Pro Manager antigo para o horizontal, sobre os read
 * models e comandos existentes do núcleo — nenhum sistema novo, nenhum
 * placeholder, nenhum botão morto.
 *
 * Regra de informação herdada: overall de terceiro é exato e sempre
 * visível; potencial e atributos de terceiro só aparecem como faixa
 * estimada do olheiro (com incerteza desenhada), nunca a verdade da base.
 * O único dado da base exibido no Mercado é o valor de referência
 * público do jogador, rotulado como tal.
 */

// ------------------------------------------------------------ peças comuns

/** Pílula de estado/rótulo sobre tokens; sem clique fingido. */
@Composable
private fun PmPill(text: String, tone: PillTone = PillTone.NEUTRAL) {
    val tokens = LocalTokens.current
    val (background, foreground) = when (tone) {
        PillTone.NEUTRAL -> tokens.surfaceElevated.toComposeColor() to
            tokens.textSecondary.toComposeColor()
        PillTone.ACCENT -> tokens.accent.toComposeColor() to
            tokens.textOnAccent.toComposeColor()
        PillTone.SUCCESS -> tokens.success.toComposeColor() to
            tokens.textOnAccent.toComposeColor()
        PillTone.WARNING -> tokens.warning.toComposeColor() to
            tokens.textOnAccent.toComposeColor()
        PillTone.ERROR -> tokens.error.toComposeColor() to
            tokens.textOnAccent.toComposeColor()
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text,
            style = PmType.meta,
            color = foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private enum class PillTone { NEUTRAL, ACCENT, SUCCESS, WARNING, ERROR }

/** Cor do setor, como a linguagem de posição do antigo. */
@Composable
private fun positionTone(position: Position): PillTone = when (position.line) {
    PositionLine.GOALKEEPER -> PillTone.WARNING
    PositionLine.DEFENCE -> PillTone.ACCENT
    PositionLine.MIDFIELD -> PillTone.SUCCESS
    PositionLine.ATTACK -> PillTone.ERROR
}

/**
 * Faixa estimada desenhada: trilho 30–99, faixa do olheiro em acento e,
 * quando dado, o overall exato como marcador — a incerteza fica visível
 * em vez de virar um número falso.
 */
@Composable
private fun EstimateRangeBar(
    label: String,
    range: EstimateRange,
    overallMarker: Int? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    fun fraction(value: Int): Float =
        ((value - 30).toFloat() / 69f).coerceIn(0f, 1f)
    Column(
        modifier = modifier.semantics {
            contentDescription = "$label estimado entre ${range.low} e " +
                "${range.high}" +
                (overallMarker?.let { ", overall exato $it" } ?: "")
        },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${range.low}–${range.high}",
                style = PmType.tableNumber,
                color = tokens.textPrimary.toComposeColor(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            val start = fraction(range.low)
            val width = (fraction(range.high) - start).coerceAtLeast(0.02f)
            Box(
                modifier = Modifier
                    .fillMaxWidth(start + width)
                    .fillMaxHeight()
                    .padding(start = 0.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(width / (start + width))
                        .fillMaxHeight()
                        .align(Alignment.CenterEnd)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    tokens.accent.toComposeColor()
                                        .copy(alpha = 0.45f),
                                    tokens.accent.toComposeColor(),
                                ),
                            ),
                        ),
                )
            }
            if (overallMarker != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction(overallMarker))
                        .fillMaxHeight(),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .align(Alignment.CenterEnd)
                            .background(tokens.warning.toComposeColor()),
                    )
                }
            }
        }
    }
}

/** Nome PT do atributo estimado; chave desconhecida sai legível, não crua. */
private fun attributePt(key: String): String = when (key.lowercase()) {
    "finishing" -> "Finalização"
    "shooting" -> "Chute"
    "passing" -> "Passe"
    "dribbling" -> "Drible"
    "pace", "speed" -> "Velocidade"
    "acceleration" -> "Aceleração"
    "strength" -> "Força"
    "stamina" -> "Fôlego"
    "defending", "tackling" -> "Desarme"
    "marking" -> "Marcação"
    "positioning" -> "Posicionamento"
    "vision" -> "Visão"
    "crossing" -> "Cruzamento"
    "heading" -> "Cabeceio"
    "technique" -> "Técnica"
    "composure" -> "Frieza"
    "workrate", "work_rate" -> "Intensidade"
    "reflexes" -> "Reflexos"
    "handling" -> "Segurança"
    "aerial" -> "Jogo aéreo"
    "distribution" -> "Saída de bola"
    "oneonone", "one_on_one" -> "Um contra um"
    else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

private fun recommendationPt(recommendation: ScoutRecommendation): String =
    when (recommendation) {
        ScoutRecommendation.SIGN -> "Contratar"
        ScoutRecommendation.SHORTLIST -> "Shortlist"
        ScoutRecommendation.MONITOR -> "Monitorar"
        ScoutRecommendation.AVOID -> "Evitar"
    }

private fun recommendationTone(
    recommendation: ScoutRecommendation,
): PillTone = when (recommendation) {
    ScoutRecommendation.SIGN -> PillTone.SUCCESS
    ScoutRecommendation.SHORTLIST -> PillTone.ACCENT
    ScoutRecommendation.MONITOR -> PillTone.WARNING
    ScoutRecommendation.AVOID -> PillTone.ERROR
}

private fun clubMarketOutcome(
    result: MarketEngine.MarketResult,
    detail: String,
): CareerCommandOutcome = when (result) {
    is MarketEngine.MarketResult.Success ->
        CareerCommandOutcome.Success(result.career, detail)
    is MarketEngine.MarketResult.Failure ->
        CareerCommandOutcome.Failure(result.reason)
}

private fun clubScoutingOutcome(
    result: ScoutingResult,
    detail: String,
): CareerCommandOutcome = when (result) {
    is ScoutingResult.Success ->
        CareerCommandOutcome.Success(result.career, detail)
    is ScoutingResult.Failure ->
        CareerCommandOutcome.Failure(result.error.message)
}

private fun clubManagementOutcome(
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

/** Diálogo largo horizontal sobre vidro; conteúdo rola, ações fixas.
 * Tetos dimensionados p/ a tela de 432dp de altura: 400dp de diálogo
 * (margem da janela inclusa) e 316dp de rolagem sob o título. */
@Composable
private fun WideDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 400.dp),
            contentPadding = 16.dp,
        ) {
            Text(
                title,
                style = PmType.blockTitle,
                color = LocalTokens.current.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Column(
                modifier = Modifier
                    .heightIn(max = 316.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
            }
        }
    }
}


// ------------------------------------------- cena do antigo (frente E)
// Componentes de cena transportados da linguagem do antigo (card de
// proposta/contrato, anel de veredito, radar de incerteza, vazio com
// ícone) sobre os mesmos read models: nenhum número novo é inventado,
// frações derivam dos valores reais já exibidos nas telas.

/** Vazio de cena: ícone em selo + título + caminho, sem botão morto. */
@Composable
private fun SceneEmptyPm(
    icon: ImageVector,
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surface.toComposeColor())
            .border(
                1.dp, tokens.border.toComposeColor(),
                RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    tokens.accent.toComposeColor().copy(alpha = 0.16f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(24.dp),
            )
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
                hint,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Gauge compacto de cena (rótulo+valor, barra de 7dp): ~34dp no total. */
@Composable
private fun SceneGaugePm(
    label: String,
    fraction: Float,
    valueLabel: String,
    danger: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val clamped = fraction.coerceIn(0f, 1f)
    val barColor = when {
        danger -> tokens.error.toComposeColor()
        clamped >= 0.65f -> tokens.success.toComposeColor()
        clamped >= 0.35f -> tokens.warning.toComposeColor()
        else -> tokens.accent.toComposeColor()
    }
    Column(
        modifier = modifier.semantics {
            contentDescription = "$label, $valueLabel"
        },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                valueLabel,
                style = PmType.tableNumber,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped.coerceAtLeast(0.02f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(barColor.copy(alpha = 0.55f), barColor),
                        ),
                    ),
            )
        }
    }
}

/**
 * Pilha de custo do card de proposta/contrato do antigo: barra segmentada
 * proporcional aos valores reais + legenda com os mesmos valores.
 */
@Composable
private fun CostStackPm(
    segments: List<Pair<String, Long>>,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val visible = segments.filter { it.second > 0L }
    if (visible.isEmpty()) return
    val palette = listOf(
        tokens.accent.toComposeColor(),
        tokens.warning.toComposeColor(),
        tokens.success.toComposeColor(),
        tokens.error.toComposeColor(),
    )
    val total = visible.sumOf { it.second }.coerceAtLeast(1L)
    Column(
        modifier = modifier.semantics {
            contentDescription = visible.joinToString(", ") {
                "${it.first} ${eur(it.second)}"
            }
        },
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            visible.forEachIndexed { index, segment ->
                Box(
                    modifier = Modifier
                        .weight(
                            (segment.second.toFloat() / total.toFloat())
                                .coerceAtLeast(0.03f),
                        )
                        .fillMaxHeight()
                        .background(palette[index % palette.size]),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            visible.forEachIndexed { index, segment ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette[index % palette.size]),
                    )
                    Text(
                        "${segment.first} ${eur(segment.second)}",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Prazo como barra: fração restante do período real aberto→expira. */
@Composable
private fun DeadlineBarPm(
    daysRemaining: Long,
    totalDays: Long,
    modifier: Modifier = Modifier,
) {
    val total = totalDays.coerceAtLeast(1L)
    SceneGaugePm(
        label = "Prazo para responder",
        fraction = daysRemaining.toFloat() / total.toFloat(),
        valueLabel = "${daysRemaining.coerceAtLeast(0L)} dia(s)",
        danger = daysRemaining <= 3L,
        modifier = modifier,
    )
}

/**
 * Anel de veredito do antigo: confiança e encaixe do olheiro como anéis
 * (0–100 do núcleo), sem nota composta inventada.
 */
@Composable
private fun VerdictRingsPm(
    confidence: Int,
    presetFit: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RingGauge(
                fraction = confidence / 100f,
                centerLabel = confidence.toString(),
                size = 54.dp,
            )
            Text(
                "confiança",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RingGauge(
                fraction = presetFit / 100f,
                centerLabel = presetFit.toString(),
                size = 54.dp,
            )
            Text(
                "encaixe",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
        Text(
            "Veredito do olheiro: confiança na leitura e encaixe " +
                "no preset atual, na escala do núcleo.",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Radar hexagonal de incerteza (o `HexagonRadarChart` do antigo): o
 * polígono cheio é o piso estimado, o contorno é o teto e o ponto é o
 * meio da faixa — a largura entre eles é a incerteza do olheiro.
 */
@Composable
private fun EstimateRadarPm(
    attributes: Map<String, EstimateRange>,
    modifier: Modifier = Modifier,
) {
    val axes = attributes.entries
        .sortedByDescending { it.value.midpoint }
        .take(6)
    if (axes.size < 3) return
    val tokens = LocalTokens.current
    val accent = tokens.accent.toComposeColor()
    val grid = tokens.border.toComposeColor()
    val marker = tokens.warning.toComposeColor()
    fun fraction(value: Double): Float =
        ((value - 20.0) / 79.0).toFloat().coerceIn(0.05f, 1f)
    Column(
        modifier = modifier.semantics {
            contentDescription = "Radar de atributos estimados: " +
                axes.joinToString(", ") {
                    "${attributePt(it.key)} ${it.value.low} a ${it.value.high}"
                }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(168.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * 0.36f
                fun point(index: Int, frac: Float): Offset {
                    val angle = (-90.0 + index * 360.0 / axes.size) *
                        kotlin.math.PI / 180.0
                    return Offset(
                        center.x + (radius * frac * cos(angle)).toFloat(),
                        center.y + (radius * frac * sin(angle)).toFloat(),
                    )
                }
                // Grade: anéis hexagonais + raios.
                listOf(0.34f, 0.67f, 1f).forEach { ring ->
                    val path = Path()
                    axes.indices.forEach { index ->
                        val p = point(index, ring)
                        if (index == 0) path.moveTo(p.x, p.y)
                        else path.lineTo(p.x, p.y)
                    }
                    path.close()
                    drawPath(path, grid, style = Stroke(width = 1f))
                }
                axes.indices.forEach { index ->
                    drawLine(grid, center, point(index, 1f), strokeWidth = 1f)
                }
                // Piso cheio, teto em contorno, meio como ponto.
                val lowPath = Path()
                val highPath = Path()
                axes.forEachIndexed { index, entry ->
                    val low = point(index, fraction(entry.value.low.toDouble()))
                    val high = point(
                        index, fraction(entry.value.high.toDouble()),
                    )
                    if (index == 0) {
                        lowPath.moveTo(low.x, low.y)
                        highPath.moveTo(high.x, high.y)
                    } else {
                        lowPath.lineTo(low.x, low.y)
                        highPath.lineTo(high.x, high.y)
                    }
                }
                lowPath.close()
                highPath.close()
                drawPath(lowPath, accent.copy(alpha = 0.30f))
                drawPath(
                    highPath, accent,
                    style = Stroke(width = 2f, cap = StrokeCap.Round),
                )
                axes.forEachIndexed { index, entry ->
                    drawCircle(
                        marker, radius = 4f,
                        center = point(index, fraction(entry.value.midpoint)),
                    )
                }
            }
            axes.forEachIndexed { index, entry ->
                val angle = (-90.0 + index * 360.0 / axes.size) *
                    kotlin.math.PI / 180.0
                val labelRadius = 66f
                val x = 84f + (labelRadius * cos(angle)).toFloat() - 30f
                val y = 84f + (labelRadius * sin(angle)).toFloat() - 9f
                Text(
                    attributePt(entry.key),
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .offset(x = x.dp, y = y.dp)
                        .width(60.dp),
                )
            }
        }
        Text(
            "Radar estimado: cheio = piso, contorno = teto, " +
                "ponto = meio da faixa.",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Nível do olheiro em segmentos (1–5), como o card da comissão antiga. */
@Composable
private fun LevelSegmentsPm(level: Int, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier.semantics {
            contentDescription = "Nível $level de 5"
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(5) { index ->
            Box(
                Modifier
                    .width(22.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (index < level) {
                            tokens.warning.toComposeColor()
                        } else {
                            tokens.surfaceElevated.toComposeColor()
                        },
                    ),
            )
        }
    }
}

/** Barra V/E/D do treinador: proporções reais da carreira. */
@Composable
private fun WinDrawLossBarPm(
    wins: Int,
    draws: Int,
    losses: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val total = (wins + draws + losses).coerceAtLeast(1)
    Column(
        modifier = modifier.semantics {
            contentDescription =
                "$wins vitórias, $draws empates, $losses derrotas"
        },
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            if (wins > 0) {
                Box(
                    Modifier.weight(wins.toFloat() / total)
                        .fillMaxHeight()
                        .background(tokens.success.toComposeColor()),
                )
            }
            if (draws > 0) {
                Box(
                    Modifier.weight(draws.toFloat() / total)
                        .fillMaxHeight()
                        .background(tokens.border.toComposeColor()),
                )
            }
            if (losses > 0) {
                Box(
                    Modifier.weight(losses.toFloat() / total)
                        .fillMaxHeight()
                        .background(tokens.error.toComposeColor()),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "${wins}V",
                style = PmType.meta,
                color = tokens.success.toComposeColor(),
            )
            Text(
                "${draws}E",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
            Text(
                "${losses}D",
                style = PmType.meta,
                color = tokens.error.toComposeColor(),
            )
        }
    }
}

/** Chip de dinheiro do cabeçalho do mercado (verba/margem reais). */
@Composable
private fun MoneyChipPm(label: String, value: String) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tokens.surface.toComposeColor())
            .border(
                1.dp, tokens.border.toComposeColor(),
                RoundedCornerShape(999.dp),
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Payments,
            contentDescription = null,
            tint = tokens.accent.toComposeColor(),
            modifier = Modifier.size(17.dp),
        )
        Text(
            label,
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
        )
        Text(
            value,
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
    }
}

// ----------------------------------------------------------------- Mercado

private enum class MarketTabPm(val label: String) {
    SEARCH("Busca"),
    PROPOSALS("Propostas"),
    FREE_AGENTS("Livres"),
    SHORTLIST("Shortlist"),
}

private enum class MarketSortPm(val label: String) {
    OVERALL("Overall"),
    AGE("Mais jovens"),
    POTENTIAL("Potencial"),
    VALUE("Valor"),
}

/**
 * Item 21 — Mercado do antigo adaptado ao horizontal: abas
 * Busca/Propostas/Agentes livres/Shortlist (sem Rumores/Leilão, que não
 * têm sistema no núcleo), linha rica com escudo gerado, posição por
 * setor, valor de referência público e potencial só estimado, detalhe
 * lateral do alvo e proposta em etapas sobre os comandos existentes.
 */
@Composable
fun MarketBoardScreen(holder: AppHolder) {
    val context = holder.readContext()
        ?: return EmptyState("Sem carreira aberta.")
    val clubId = holder.userClubId
    val tokens = LocalTokens.current
    var tab by remember { mutableStateOf(MarketTabPm.SEARCH) }
    var query by remember { mutableStateOf("") }
    var position by remember { mutableStateOf<Position?>(null) }
    var sort by remember { mutableStateOf(MarketSortPm.OVERALL) }
    var selectedId by remember { mutableStateOf<PlayerId?>(null) }
    var proposalTarget by remember { mutableStateOf<PlayerId?>(null) }
    var counterTarget by remember { mutableStateOf<Long?>(null) }
    // Cutscene de conclusão: guarda a linha aceita e só celebra quando
    // o núcleo confirma (negociação sai das ativas ou vira aceita/
    // concluída); recusa mantém a linha aberta e nada é celebrado.
    var pendingDeal by remember { mutableStateOf<NegotiationRow?>(null) }
    var concludedDeal by remember { mutableStateOf<NegotiationRow?>(null) }
    // Shortlist comparada: até 3 alvos lado a lado (cabe no horizontal).
    var compareIds by remember { mutableStateOf<Set<PlayerId>>(emptySet()) }

    // Projeção do app sobre o read model: busca por nome/posição no
    // núcleo (overall exato + estimativa do olheiro), limite largo para
    // as abas de agentes livres/shortlist terem matéria real.
    val screen = remember(context.world, query, position) {
        ScreenReadModelBuilder.market(
            context,
            filter = PublicSearchFilter(
                position = position,
                nameQuery = query.trim().ifBlank { null },
            ),
            limit = 400,
        )
    }
    val finances = remember(context.world) {
        ScreenReadModelBuilder.finances(context).finances.valueOrNull()
    }
    val window = MarketEngine.windowAt(context.today)
    val searchRows = screen.search.valueOrNull().orEmpty()
    val negotiations = screen.negotiations.valueOrNull().orEmpty()
    val shortlistRows = screen.shortlist.valueOrNull().orEmpty()

    fun referenceValue(playerId: PlayerId): Long? =
        holder.dataPackage?.players?.get(playerId)?.marketValueEur

    fun sorted(rows: List<MarketSearchRow>): List<MarketSearchRow> =
        when (sort) {
            MarketSortPm.OVERALL -> rows.sortedByDescending {
                it.public.overall
            }
            MarketSortPm.AGE -> rows.sortedWith(
                compareBy<MarketSearchRow> { it.public.age }
                    .thenByDescending { it.public.overall },
            )
            MarketSortPm.POTENTIAL -> rows.sortedByDescending {
                it.estimate?.estimatedPotential?.midpoint ?: -1.0
            }
            MarketSortPm.VALUE -> rows.sortedByDescending {
                referenceValue(it.public.playerId) ?: -1L
            }
        }

    val visibleRows = when (tab) {
        MarketTabPm.SEARCH -> sorted(searchRows)
        MarketTabPm.FREE_AGENTS -> sorted(
            searchRows.filter { it.public.clubId == null },
        )
        else -> emptyList()
    }
    val selected = visibleRows.firstOrNull {
        it.public.playerId == selectedId
    } ?: visibleRows.firstOrNull()

    LaunchedEffect(pendingDeal, holder.isBusy, negotiations) {
        val pending = pendingDeal ?: return@LaunchedEffect
        if (holder.isBusy) return@LaunchedEffect
        val current = negotiations.firstOrNull {
            it.negotiationId == pending.negotiationId
        }
        when {
            current == null ||
                current.status == NegotiationStatus.ACCEPTED ||
                current.status == NegotiationStatus.COMPLETED -> {
                concludedDeal = current ?: pending
                pendingDeal = null
            }
            else -> pendingDeal = null // recusado: erro já visível
        }
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Janela + orçamento numa linha só: o contexto da decisão sem
        // roubar altura da lista (Redmi horizontal: 348dp úteis).
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PmPill(
                if (window == null) {
                    "Janela fechada"
                } else if (window == "JANUARY") {
                    "Janela aberta · janeiro"
                } else {
                    "Janela aberta · verão"
                },
                if (window == null) PillTone.WARNING else PillTone.SUCCESS,
            )
            Text(
                if (window == null) {
                    "Transferências e empréstimos abrem em janeiro e " +
                        "de julho a 1º de setembro; agente livre " +
                        "continua negociável."
                } else {
                    "Propostas de transferência e empréstimo " +
                        "aceitas agora."
                },
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (tab == MarketTabPm.SEARCH ||
                tab == MarketTabPm.FREE_AGENTS
            ) {
                Box(Modifier.width(230.dp)) {
                    PmTextField("Buscar por nome", query) {
                        query = it
                    }
                }
            }
            if (finances != null) {
                MoneyChipPm(
                    "Verba", eur(finances.transferBudgetEur),
                )
                MoneyChipPm(
                    "Margem",
                    signedEur(finances.wageMarginWeeklyEur) + "/sem",
                )
            }
        }
        // Lista a esquerda, detalhe do alvo a direita ocupando a
        // altura toda sob o cabecalho (antes o detalhe dividia a
        // altura com abas/busca/chips e ficava achatado).
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                Modifier.weight(1.35f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PmTabs(
                    labels = MarketTabPm.entries.map { entry ->
                        when (entry) {
                            MarketTabPm.PROPOSALS ->
                                "${entry.label} (${negotiations.size})"
                            MarketTabPm.SHORTLIST ->
                                "${entry.label} (${shortlistRows.size})"
                            else -> entry.label
                        }
                    },
                    selectedIndex = tab.ordinal,
                    onSelect = { tab = MarketTabPm.entries[it] },
                    modifier = Modifier.fillMaxWidth(),
                )
                when (tab) {
                    MarketTabPm.SEARCH, MarketTabPm.FREE_AGENTS -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.weight(0.85f)) {
                                ChipRow(
                                    options = MarketSortPm.entries,
                                    selected = sort,
                                    label = { it.label },
                                    onSelect = { sort = it },
                                )
                            }
                            Box(
                                Modifier
                                    .width(1.dp)
                                    .height(28.dp)
                                    .background(
                                        tokens.border.toComposeColor(),
                                    ),
                            )
                            Box(Modifier.weight(1.15f)) {
                                ChipRow(
                                    options = listOf<Position?>(null) +
                                        Position.entries,
                                    selected = position,
                                    label = {
                                        it?.labelPt
                                            ?: "Todas as posições"
                                    },
                                    onSelect = { position = it },
                                )
                            }
                        }
                        Text(
                            "${visibleRows.size} jogador(es) · overall " +
                                "exato; potencial só estimado pelo olheiro",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (visibleRows.isEmpty()) {
                            SceneEmptyPm(
                                icon = Icons.Filled.Storefront,
                                title = if (
                                    tab == MarketTabPm.FREE_AGENTS
                                ) {
                                    "Nenhum agente livre nesta busca"
                                } else {
                                    "Nenhum jogador com esses filtros"
                                },
                                hint = "Limpe o nome ou a posição " +
                                    "para ampliar a busca.",
                            )
                        } else {
                            LazyColumn(
                                Modifier.weight(1f),
                                verticalArrangement =
                                    Arrangement.spacedBy(4.dp),
                            ) {
                                items(
                                    visibleRows,
                                    key = { it.public.playerId.value },
                                ) { row ->
                                    MarketPlayerRowPm(
                                        holder = holder,
                                        row = row,
                                        referenceValueEur = referenceValue(
                                            row.public.playerId,
                                        ),
                                        selected = selected?.public
                                            ?.playerId ==
                                            row.public.playerId,
                                        onClick = {
                                            selectedId = row.public.playerId
                                        },
                                    )
                                }
                            }
                        }
                    }
                    MarketTabPm.PROPOSALS -> {
                        // Resumo que vivia no painel lateral, agora
                        // dentro da propria aba (sem duplicar a lista):
                        // ativas e prazo mais curto; aceitar/
                        // contrapropor/recusar/retirar continuam em
                        // cada card abaixo.
                        if (negotiations.isNotEmpty()) {
                            val nearest = negotiations.minByOrNull {
                                it.daysToExpiry
                            }
                            Text(
                                "${negotiations.size} negociação(ões) " +
                                    "ativa(s)" +
                                    (nearest?.let {
                                        " · prazo mais curto: " +
                                            "${it.playerName ?: "Jogador"}" +
                                            " · ${it.daysToExpiry} dia(s)"
                                    } ?: ""),
                                style = PmType.meta,
                                color = tokens.textSecondary
                                    .toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (negotiations.isEmpty()) {
                            SceneEmptyPm(
                                icon = Icons.Filled.Handshake,
                                title = "Nenhuma negociação ativa",
                                hint = "Faça uma proposta na aba " +
                                    "Busca; a resposta aparece aqui.",
                            )
                        } else {
                            LazyColumn(
                                Modifier.weight(1f),
                                verticalArrangement =
                                    Arrangement.spacedBy(6.dp),
                            ) {
                                items(
                                    negotiations,
                                    key = { it.negotiationId },
                                ) { row ->
                                    NegotiationCardPm(
                                        holder = holder,
                                        row = row,
                                        onCounter = {
                                            counterTarget =
                                                row.negotiationId
                                        },
                                        onAccepting = {
                                            pendingDeal = row
                                        },
                                    )
                                }
                            }
                        }
                    }
                    MarketTabPm.SHORTLIST -> {
                        if (shortlistRows.isEmpty()) {
                            SceneEmptyPm(
                                icon = Icons.Filled.Star,
                                title = "Shortlist vazia",
                                hint = "Marque alvos na Busca ou nos " +
                                    "relatórios dos olheiros.",
                            )
                        } else {
                            val compared = shortlistRows.filter {
                                it.playerId in compareIds
                            }
                            if (compared.size >= 2) {
                                ShortlistComparePm(
                                    holder = holder,
                                    rows = compared,
                                    clubNameOf = { playerId ->
                                        searchRows.firstOrNull {
                                            it.public.playerId == playerId
                                        }?.public?.clubName
                                    },
                                    onClear = { compareIds = emptySet() },
                                )
                            } else {
                                Text(
                                    "Toque em Comparar em 2 ou 3 alvos " +
                                        "para vê-los lado a lado " +
                                        "(${compared.size}/3 marcados).",
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            LazyColumn(
                                Modifier.weight(1f),
                                verticalArrangement =
                                    Arrangement.spacedBy(4.dp),
                            ) {
                                items(
                                    shortlistRows.sortedWith(
                                        compareBy<ComparisonRow> {
                                            it.shortlistPriority ?: 99
                                        }.thenByDescending { it.score },
                                    ),
                                    key = { it.playerId.value },
                                ) { row ->
                                    ComparisonRowPm(
                                        holder = holder,
                                        row = row,
                                        clubName = searchRows.firstOrNull {
                                            it.public.playerId == row.playerId
                                        }?.public?.clubName,
                                        canAct = clubId != null,
                                        onPropose = {
                                            proposalTarget = row.playerId
                                        },
                                        compareSelected =
                                            row.playerId in compareIds,
                                        onToggleCompare = {
                                            compareIds = when {
                                                row.playerId in
                                                    compareIds ->
                                                    compareIds -
                                                        row.playerId
                                                compareIds.size >= 3 ->
                                                    compareIds
                                                else ->
                                                    compareIds +
                                                        row.playerId
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (tab == MarketTabPm.SEARCH ||
                tab == MarketTabPm.FREE_AGENTS
            ) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (selected == null) {
                        SceneEmptyPm(
                            icon = Icons.Filled.PersonSearch,
                            title = "Selecione um jogador",
                            hint = "A estimativa do olheiro e a " +
                                "proposta em etapas aparecem aqui.",
                        )
                    } else {
                        MarketTargetDetailPm(
                            holder = holder,
                            row = selected,
                            referenceValueEur = referenceValue(
                                selected.public.playerId,
                            ),
                            canAct = clubId != null,
                            onPropose = {
                                proposalTarget =
                                    selected.public.playerId
                            },
                        )
                    }
                }
            }
        }
    }

    proposalTarget?.let { playerId ->
        val row = searchRows.firstOrNull { it.public.playerId == playerId }
        val shortlistRow = shortlistRows.firstOrNull {
            it.playerId == playerId
        }
        if (clubId != null && (row != null || shortlistRow != null)) {
            ProposalStagedDialog(
                title = "Proposta por " +
                    (row?.public?.name ?: shortlistRow?.name ?: "jogador"),
                freeAgent = (row?.public?.clubId
                    ?: shortlistRow?.clubId) == null,
                referenceValueEur = referenceValue(playerId),
                transferBudgetEur = finances?.transferBudgetEur,
                wageMarginWeeklyEur = finances?.wageMarginWeeklyEur,
                onDismiss = { proposalTarget = null },
                onSubmit = { kind, terms ->
                    proposalTarget = null
                    holder.careerCommand("Enviando a proposta…") {
                            career, commandContext, pkg ->
                        clubMarketOutcome(
                            MarketEngine.openNegotiation(
                                career = career,
                                date = commandContext.date,
                                seasonYear = career.seasonYear,
                                kind = kind,
                                playerId = playerId,
                                buyerClubId = clubId,
                                terms = terms,
                                playerBases = TacticsEngine
                                    .effectiveBases(career, pkg.players),
                                clubBases = pkg.clubs,
                            ),
                            "Proposta enviada. A resposta aparece em " +
                                "Propostas.",
                        )
                    }
                },
            )
        }
    }
    counterTarget?.let { negotiationId ->
        val row = negotiations.firstOrNull {
            it.negotiationId == negotiationId
        }
        if (row != null && clubId != null) {
            ProposalStagedDialog(
                title = "Contraproposta: ${row.playerName ?: "jogador"}",
                freeAgent = row.kind == NegotiationKind.FREE_AGENT,
                fixedKind = row.kind,
                counterOf = row,
                referenceValueEur = referenceValue(row.playerId),
                initialFeeEur = row.feeEur,
                initialWageEur = row.weeklyWageEur,
                initialYears = row.contractYears.coerceAtLeast(1),
                transferBudgetEur = finances?.transferBudgetEur,
                wageMarginWeeklyEur = finances?.wageMarginWeeklyEur,
                onDismiss = { counterTarget = null },
                onSubmit = { _, terms ->
                    counterTarget = null
                    holder.careerCommand("Enviando a contraproposta…") {
                            career, commandContext, pkg ->
                        clubMarketOutcome(
                            MarketEngine.counterOffer(
                                career = career,
                                date = commandContext.date,
                                seasonYear = career.seasonYear,
                                negotiationId = negotiationId,
                                fromClubId = clubId,
                                terms = terms,
                                playerBases = TacticsEngine
                                    .effectiveBases(career, pkg.players),
                                clubBases = pkg.clubs,
                            ),
                            "Contraproposta enviada.",
                        )
                    }
                },
            )
        }
    }
    concludedDeal?.let { deal ->
        DealConcludedCutscenePm(
            holder = holder,
            deal = deal,
            onDismiss = { concludedDeal = null },
        )
    }
}

/**
 * Cutscene curta e pulável de negócio concluído (a `TransferCutscene`
 * do antigo, sem inventar dado): jogador em destaque com miniface e
 * OVR exato, de onde para onde, termos reais aceitos e custo total do
 * contrato. Só aparece depois da confirmação do núcleo.
 */
@Composable
private fun DealConcludedCutscenePm(
    holder: AppHolder,
    deal: NegotiationRow,
    onDismiss: () -> Unit,
) {
    val tokens = LocalTokens.current
    var shown by remember(deal.negotiationId) { mutableStateOf(false) }
    LaunchedEffect(deal.negotiationId) { shown = true }
    val reveal by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(650),
        label = "dealReveal",
    )
    val title = when {
        deal.kind == NegotiationKind.RENEWAL -> "Renovação concluída"
        deal.kind == NegotiationKind.LOAN && deal.userIsBuyer ->
            "Empréstimo fechado"
        deal.userIsBuyer -> "Contratação concluída"
        else -> "Venda concluída"
    }
    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
            contentPadding = 18.dp,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = tokens.success.toComposeColor(),
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        title.uppercase(),
                        style = PmType.blockTitle,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                    )
                    PmPill(negotiationKindPt(deal.kind), PillTone.SUCCESS)
                }
                // Faixa de revelação: miniface cresce com o véu da cor
                // do comprador; escudos marcam origem → destino.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(118.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    tokens.surfaceElevated
                                        .toComposeColor(),
                                    tokens.accent.toComposeColor()
                                        .copy(alpha = 0.35f * reveal),
                                    tokens.surfaceElevated
                                        .toComposeColor(),
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement =
                            Arrangement.spacedBy(18.dp),
                    ) {
                        Column(
                            horizontalAlignment =
                                Alignment.CenterHorizontally,
                        ) {
                            CrestSlot(
                                name = deal.seller?.name,
                                primaryColor = clubPrimaryColor(
                                    holder, deal.seller?.clubId,
                                ),
                                size = 52.dp,
                            )
                            Text(
                                deal.seller?.name ?: "Agente livre",
                                style = PmType.meta,
                                color = tokens.textSecondary
                                    .toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.SwapHoriz,
                            contentDescription = "para",
                            tint = tokens.accent.toComposeColor(),
                            modifier = Modifier.size(28.dp),
                        )
                        GeneratedMiniface(
                            deal.playerName ?: "Jogador",
                            (64 + 28 * reveal).dp,
                            clubColor = clubPrimaryColor(
                                holder, deal.buyer.clubId,
                            ),
                        )
                        Icon(
                            imageVector = Icons.Filled.SwapHoriz,
                            contentDescription = "para",
                            tint = tokens.accent.toComposeColor(),
                            modifier = Modifier.size(28.dp),
                        )
                        Column(
                            horizontalAlignment =
                                Alignment.CenterHorizontally,
                        ) {
                            CrestSlot(
                                name = deal.buyer.name,
                                primaryColor = clubPrimaryColor(
                                    holder, deal.buyer.clubId,
                                ),
                                size = 52.dp,
                            )
                            Text(
                                deal.buyer.name ?: "—",
                                style = PmType.meta,
                                color = tokens.textSecondary
                                    .toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        deal.playerName ?: "Jogador",
                        style = PmType.screenTitle,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    deal.playerOverall?.let { OvrSealPm(it) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (deal.feeEur > 0L) {
                        MoneyChipPm("Taxa", eur(deal.feeEur))
                    }
                    MoneyChipPm(
                        "Salário", eur(deal.weeklyWageEur) + "/sem",
                    )
                    MoneyChipPm(
                        "Contrato", "${deal.contractYears} ano(s)",
                    )
                    MoneyChipPm(
                        "Custo total",
                        eur(
                            deal.feeEur + deal.weeklyWageEur * 52L *
                                deal.contractYears.coerceAtLeast(1),
                        ),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Continuar", onClick = onDismiss)
                    SecondaryButton("Ver perfil") {
                        onDismiss()
                        holder.fullProfilePlayerId = deal.playerId
                    }
                }
            }
        }
    }
}

/**
 * Shortlist comparada lado a lado: 2–3 colunas com as mesmas métricas
 * alinhadas (OVR exato; potencial/confiança/encaixe só estimados) e o
 * melhor valor de cada linha em destaque. Idade menor vence; o resto,
 * maior vence. Sem coluna decorativa: tudo vem da [ComparisonRow].
 */
@Composable
private fun ShortlistComparePm(
    holder: AppHolder,
    rows: List<ComparisonRow>,
    clubNameOf: (PlayerId) -> String?,
    onClear: () -> Unit,
) {
    val tokens = LocalTokens.current
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = 10.dp,
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 252.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Comparando ${rows.size} alvos",
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton("Limpar", onClick = onClear)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.width(92.dp))
                rows.forEach { row ->
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GeneratedMiniface(
                            row.name,
                            36.dp,
                            clubColor = clubPrimaryColor(
                                holder, row.clubId,
                            ),
                        )
                        Text(
                            row.name,
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${row.position.labelPt} · " +
                                (clubNameOf(row.playerId)
                                    ?: if (row.clubId == null) {
                                        "Agente livre"
                                    } else {
                                        "Clube atual"
                                    }),
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            CompareMetricRowPm(
                "Overall", rows.map { it.overall.toString() },
                bestIndex = rows.indices.maxByOrNull {
                    rows[it].overall
                },
            )
            CompareMetricRowPm(
                "Potencial est.",
                rows.map {
                    "${it.estimatedPotential.low}–" +
                        "${it.estimatedPotential.high}"
                },
                bestIndex = rows.indices.maxByOrNull {
                    rows[it].estimatedPotential.midpoint
                },
            )
            CompareMetricRowPm(
                "Nota do alvo", rows.map { it.score.toString() },
                bestIndex = rows.indices.maxByOrNull { rows[it].score },
            )
            CompareMetricRowPm(
                "Encaixe", rows.map { it.presetFit.toString() },
                bestIndex = rows.indices.maxByOrNull {
                    rows[it].presetFit
                },
            )
            CompareMetricRowPm(
                "Confiança", rows.map { it.confidence.toString() },
                bestIndex = rows.indices.maxByOrNull {
                    rows[it].confidence
                },
            )
            CompareMetricRowPm(
                "Idade", rows.map { "${it.age} anos" },
                bestIndex = rows.indices.minByOrNull { rows[it].age },
            )
            CompareMetricRowPm(
                "Observações", rows.map { it.observations.toString() },
                bestIndex = rows.indices.maxByOrNull {
                    rows[it].observations
                },
            )
        }
    }
}

@Composable
private fun CompareMetricRowPm(
    label: String,
    values: List<String>,
    bestIndex: Int?,
) {
    val tokens = LocalTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.width(92.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        values.forEachIndexed { index, value ->
            val best = index == bestIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (best) {
                            tokens.success.toComposeColor()
                                .copy(alpha = 0.22f)
                        } else {
                            tokens.surfaceElevated.toComposeColor()
                        },
                    )
                    .padding(vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    value,
                    style = PmType.tableNumber,
                    color = if (best) {
                        tokens.success.toComposeColor()
                    } else {
                        tokens.textPrimary.toComposeColor()
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

/** Linha rica do mercado: miniface gerada, escudo, setor, valor, OVR. */
@Composable
private fun MarketPlayerRowPm(
    holder: AppHolder,
    row: MarketSearchRow,
    referenceValueEur: Long?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val public = row.public
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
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
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics {
                contentDescription = "${public.name}, " +
                    "${public.position.labelPt}, overall ${public.overall}"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GeneratedMiniface(
            public.name,
            40.dp,
            clubColor = clubPrimaryColor(holder, public.clubId),
        )
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    public.name,
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                PositionChipPm(public.position)
                if (row.onShortlist) PmPill("Shortlist", PillTone.ACCENT)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CrestSlot(
                    name = public.clubName,
                    primaryColor = clubPrimaryColor(holder, public.clubId),
                    size = 20.dp,
                    modifier = Modifier,
                )
                Text(
                    "${public.clubName ?: "Agente livre"} · " +
                        "${public.age} anos · ${public.nationalityCode}" +
                        (row.estimate?.let {
                            " · potencial ${it.estimatedPotential.low}–" +
                                "${it.estimatedPotential.high} " +
                                "(confiança ${it.confidence})"
                        } ?: " · sem observação do olheiro"),
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (referenceValueEur != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    eur(referenceValueEur),
                    style = PmType.tableNumber,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Text(
                    "valor ref.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        }
        OvrSealPm(public.overall)
    }
}

/** Detalhe lateral do alvo: estimativa com incerteza e ações reais. */
@Composable
private fun MarketTargetDetailPm(
    holder: AppHolder,
    row: MarketSearchRow,
    referenceValueEur: Long?,
    canAct: Boolean,
    onPropose: () -> Unit,
) {
    val tokens = LocalTokens.current
    val public = row.public
    val clubId = holder.userClubId
    GlassSurface(modifier = Modifier.fillMaxSize(), contentPadding = 12.dp) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GeneratedMiniface(
                    public.name,
                    52.dp,
                    clubColor = clubPrimaryColor(holder, public.clubId),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        public.name,
                        style = PmType.blockTitle,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${public.position.labelPt}" +
                            (if (public.secondaryPositions.isNotEmpty()) {
                                " · também " + public.secondaryPositions
                                    .joinToString("/") { it.labelPt }
                            } else {
                                ""
                            }) +
                            " · ${public.age} anos · " +
                            public.nationalityCode,
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CrestSlot(
                            name = public.clubName,
                            primaryColor = clubPrimaryColor(
                                holder, public.clubId,
                            ),
                            size = 20.dp,
                            modifier = Modifier,
                        )
                        Text(
                            public.clubName ?: "Agente livre",
                            style = PmType.body,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                OvrSealPm(public.overall)
            }
            if (referenceValueEur != null) {
                DetailLine(
                    "Valor de referência (base)",
                    eur(referenceValueEur),
                )
            }
            val estimate = row.estimate
            if (estimate == null) {
                SceneEmptyPm(
                    icon = Icons.Filled.PersonSearch,
                    title = "Sem observação do olheiro",
                    hint = row.estimateAbsencePt
                        ?: "Potencial e atributos ainda não foram " +
                        "estimados. Envie um olheiro em missão " +
                        "para estreitar a faixa.",
                )
            } else {
                EstimateRangeBar(
                    label = "Potencial estimado",
                    range = estimate.estimatedPotential,
                    overallMarker = public.overall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PmPill(
                        "confiança ${estimate.confidence}",
                        PillTone.ACCENT,
                    )
                    PmPill("encaixe ${estimate.presetFit}")
                    PmPill(
                        "${estimate.observations} observação(ões)",
                    )
                }
            }
            // Acoes antes dos atributos: a decisao fica visivel sem
            // rolagem; as faixas estimadas rolam abaixo.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    "Fazer proposta",
                    enabled = !holder.isBusy && canAct,
                ) { onPropose() }
                SecondaryButton(
                    if (row.onShortlist) {
                        "Tirar da shortlist"
                    } else {
                        "Shortlist"
                    },
                    enabled = !holder.isBusy && canAct && clubId != null,
                ) {
                    holder.careerCommand("Atualizando shortlist…") {
                            career, commandContext, _ ->
                        val result = if (row.onShortlist) {
                            ScoutingEngine.removeFromShortlist(
                                career, clubId!!, public.playerId,
                            )
                        } else {
                            ScoutingEngine.addToShortlist(
                                career, commandContext.date, clubId!!,
                                public.playerId,
                            )
                        }
                        clubScoutingOutcome(
                            result,
                            if (row.onShortlist) {
                                "Fora da shortlist."
                            } else {
                                "Na shortlist."
                            },
                        )
                    }
                }
                SecondaryButton("Perfil") {
                    holder.fullProfilePlayerId = public.playerId
                }
            }
            if (!canAct) {
                Text(
                    "Sem clube no momento: propostas voltam quando " +
                        "você assumir um clube.",
                    style = PmType.meta,
                    color = tokens.warning.toComposeColor(),
                )
            }
            if (estimate != null) {
                VerdictRingsPm(
                    confidence = estimate.confidence,
                    presetFit = estimate.presetFit,
                    modifier = Modifier.fillMaxWidth(),
                )
                EstimateRadarPm(
                    attributes = estimate.estimatedAttributes,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Atributos em faixas estimadas (conhecimento " +
                        "${estimate.knowledgeMilli}/1000), não a " +
                        "verdade do jogador.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                estimate.estimatedAttributes.entries
                    .sortedByDescending { it.value.midpoint }
                    .take(8)
                    .chunked(2)
                    .forEach { pair ->
                        Row(
                            horizontalArrangement =
                                Arrangement.spacedBy(12.dp),
                        ) {
                            pair.forEach { (key, range) ->
                                EstimateRangeBar(
                                    attributePt(key),
                                    range,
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

/** Card de proposta aberta, com decisão pelos comandos do núcleo. */
@Composable
private fun NegotiationCardPm(
    holder: AppHolder,
    row: NegotiationRow,
    onCounter: () -> Unit,
    onAccepting: () -> Unit = {},
) {
    val tokens = LocalTokens.current
    val clubId = holder.userClubId
    PmCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GeneratedMiniface(row.playerName ?: "Jogador", 40.dp)
            Column(Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        row.playerName ?: "Jogador",
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    PmPill(negotiationKindPt(row.kind), PillTone.ACCENT)
                    PmPill(
                        negotiationStatusPt(row.status),
                        when (row.status) {
                            NegotiationStatus.COUNTERED -> PillTone.WARNING
                            NegotiationStatus.ACCEPTED -> PillTone.SUCCESS
                            else -> PillTone.NEUTRAL
                        },
                    )
                    if (row.daysToExpiry <= 3) {
                        PmPill(
                            "expira em ${row.daysToExpiry} dia(s)",
                            PillTone.ERROR,
                        )
                    }
                }
                Text(
                    "${row.buyer.name ?: "—"} ← " +
                        "${row.seller?.name ?: "agente livre"} · taxa " +
                        "${eur(row.feeEur)} · salário " +
                        "${eur(row.weeklyWageEur)}/sem · " +
                        "${row.contractYears} ano(s) · aberta em " +
                        "${PtBrFormat.date(row.openedDate)} · expira em " +
                        PtBrFormat.date(row.expiresDate) +
                        if (row.failureReason.isNotBlank()) {
                            " · ${row.failureReason}"
                        } else {
                            ""
                        },
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val playerOverall = row.playerOverall
            if (playerOverall != null) {
                OvrSealPm(playerOverall)
            }
        }
        DeadlineBarPm(
            daysRemaining = row.daysToExpiry,
            totalDays = row.expiresDate.epochDay -
                row.openedDate.epochDay,
            modifier = Modifier.fillMaxWidth(),
        )
        CostStackPm(
            segments = listOf(
                "Taxa" to row.feeEur,
                "Salários" to row.weeklyWageEur * 52L *
                    row.contractYears.coerceAtLeast(1),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        val open = row.status == NegotiationStatus.OPEN ||
            row.status == NegotiationStatus.COUNTERED
        if (open && clubId != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!row.lastOfferFromUserClub) {
                    PrimaryButton("Aceitar", enabled = !holder.isBusy) {
                        onAccepting()
                        holder.careerCommand("Aceitando…") {
                                career, commandContext, pkg ->
                            clubMarketOutcome(
                                MarketEngine.accept(
                                    career, commandContext.date,
                                    career.seasonYear,
                                    row.negotiationId, clubId,
                                    TacticsEngine.effectiveBases(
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
                        onClick = onCounter,
                    )
                    SecondaryButton("Recusar", enabled = !holder.isBusy) {
                        holder.careerCommand("Recusando…") {
                                career, commandContext, _ ->
                            clubMarketOutcome(
                                MarketEngine.reject(
                                    career, commandContext.date,
                                    row.negotiationId, clubId,
                                ),
                                "Proposta recusada.",
                            )
                        }
                    }
                } else {
                    Text(
                        "Aguardando o outro lado responder.",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        modifier = Modifier.weight(1f),
                    )
                    SecondaryButton(
                        "Retirar proposta",
                        enabled = !holder.isBusy,
                    ) {
                        holder.careerCommand("Retirando…") {
                                career, commandContext, _ ->
                            clubMarketOutcome(
                                MarketEngine.withdraw(
                                    career, commandContext.date,
                                    row.negotiationId, clubId,
                                ),
                                "Proposta retirada; reserva liberada.",
                            )
                        }
                    }
                }
                SecondaryButton("Perfil") {
                    holder.fullProfilePlayerId = row.playerId
                }
            }
        }
    }
}

/** Linha de comparação da shortlist (só estimativas + OVR exato). */
@Composable
private fun ComparisonRowPm(
    holder: AppHolder,
    row: ComparisonRow,
    clubName: String?,
    canAct: Boolean,
    onPropose: () -> Unit,
    compareSelected: Boolean? = null,
    onToggleCompare: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val clubId = holder.userClubId
    PmCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GeneratedMiniface(
                row.name,
                40.dp,
                clubColor = clubPrimaryColor(holder, row.clubId),
            )
            Column(Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        row.name,
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    PositionChipPm(row.position)
                    PmPill(
                        "prioridade ${row.shortlistPriority ?: "—"}",
                        PillTone.ACCENT,
                    )
                }
                Text(
                    "${clubName ?: if (row.clubId == null) {
                        "Agente livre"
                    } else {
                        "Clube atual"
                    }} · ${row.age} anos · potencial estimado " +
                        "${row.estimatedPotential.low}–" +
                        "${row.estimatedPotential.high} · confiança " +
                        "${row.confidence} · encaixe ${row.presetFit} · " +
                        "${row.observations} observação(ões)",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                EstimateRangeBar(
                    label = "Potencial estimado",
                    range = row.estimatedPotential,
                    overallMarker = row.overall,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RingGauge(
                    fraction = row.score / 100f,
                    centerLabel = row.score.toString(),
                    size = 46.dp,
                )
                Text(
                    "nota do alvo",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            OvrSealPm(row.overall)
        }
        if (canAct && clubId != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    "Fazer proposta",
                    enabled = !holder.isBusy,
                    onClick = onPropose,
                )
                if (compareSelected != null && onToggleCompare != null) {
                    SecondaryButton(
                        if (compareSelected) {
                            "Comparando ✓"
                        } else {
                            "Comparar"
                        },
                        onClick = onToggleCompare,
                    )
                }
                SecondaryButton(
                    "Prioridade −",
                    enabled = !holder.isBusy,
                ) {
                    holder.careerCommand("Ajustando prioridade…") {
                            career, _, _ ->
                        clubScoutingOutcome(
                            ScoutingEngine.setShortlistPriority(
                                career, clubId, row.playerId,
                                ((row.shortlistPriority ?: 3) - 1)
                                    .coerceAtLeast(1),
                            ),
                            "Prioridade ajustada.",
                        )
                    }
                }
                SecondaryButton(
                    "Prioridade +",
                    enabled = !holder.isBusy,
                ) {
                    holder.careerCommand("Ajustando prioridade…") {
                            career, _, _ ->
                        clubScoutingOutcome(
                            ScoutingEngine.setShortlistPriority(
                                career, clubId, row.playerId,
                                ((row.shortlistPriority ?: 3) + 1)
                                    .coerceAtMost(5),
                            ),
                            "Prioridade ajustada.",
                        )
                    }
                }
                SecondaryButton("Perfil") {
                    holder.fullProfilePlayerId = row.playerId
                }
                SecondaryButton("Remover", enabled = !holder.isBusy) {
                    holder.careerCommand("Removendo…") { career, _, _ ->
                        clubScoutingOutcome(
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

/**
 * Cena da contraproposta: o que está na mesa (termos reais da
 * negociação aberta, quem propôs e prazo) contra a sua resposta, com
 * o delta de cada termo ao vivo enquanto edita as etapas abaixo.
 */
@Composable
private fun CounterSceneStripPm(
    onTable: NegotiationRow,
    feeEur: Long,
    wageEur: Long,
    years: Int,
) {
    val tokens = LocalTokens.current
    fun delta(label: String, mine: Long, theirs: Long, suffix: String) =
        "$label ${eur(mine)}$suffix (" +
            (if (mine == theirs) {
                "igual"
            } else {
                (if (mine > theirs) "+" else "−") +
                    eur(kotlin.math.abs(mine - theirs))
            }) + ")"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                tokens.warning.toComposeColor().copy(alpha = 0.14f),
            )
            .border(
                1.dp,
                tokens.warning.toComposeColor().copy(alpha = 0.55f),
                RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics {
                contentDescription = "Contraproposta sobre os termos " +
                    "na mesa de ${onTable.playerName ?: "jogador"}"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Handshake,
            contentDescription = null,
            tint = tokens.warning.toComposeColor(),
            modifier = Modifier.size(26.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                "Na mesa: taxa ${eur(onTable.feeEur)} · salário " +
                    "${eur(onTable.weeklyWageEur)}/sem · " +
                    "${onTable.contractYears} ano(s) · expira em " +
                    "${onTable.daysToExpiry} dia(s)",
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Sua resposta: " +
                    delta("taxa", feeEur, onTable.feeEur, "") +
                    " · " +
                    delta(
                        "salário", wageEur, onTable.weeklyWageEur,
                        "/sem",
                    ) +
                    " · $years ano(s)" +
                    (if (years == onTable.contractYears) {
                        " (igual)"
                    } else {
                        " (${if (years > onTable.contractYears) {
                            "+"
                        } else {
                            ""
                        }}${years - onTable.contractYears})"
                    }),
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PmPill(
            negotiationStatusPt(onTable.status),
            PillTone.WARNING,
        )
    }
}

/**
 * Proposta em etapas, como a cena do antigo: 1) tipo e taxa (presets
 * sobre o valor de referência, entrada/parcelas que fecham a taxa,
 * venda futura; no empréstimo, parte do salário, opção de compra e
 * retorno), 2) contrato (salário, anos, luvas, cláusula), 3) resumo
 * com custo total e impacto no orçamento antes de enviar. Todos os
 * termos vão para [NegotiationTerms] do núcleo, sem campo decorativo.
 */
@Composable
private fun ProposalStagedDialog(
    title: String,
    freeAgent: Boolean,
    fixedKind: NegotiationKind? = null,
    referenceValueEur: Long? = null,
    initialFeeEur: Long = 0L,
    initialWageEur: Long = 0L,
    initialYears: Int = 3,
    transferBudgetEur: Long? = null,
    wageMarginWeeklyEur: Long? = null,
    /** Negociação respondida, quando é contraproposta (cena na mesa). */
    counterOf: NegotiationRow? = null,
    onDismiss: () -> Unit,
    onSubmit: (NegotiationKind, NegotiationTerms) -> Unit,
) {
    val tokens = LocalTokens.current
    var step by remember { mutableStateOf(0) }
    var kind by remember {
        mutableStateOf(
            fixedKind ?: if (freeAgent) {
                NegotiationKind.FREE_AGENT
            } else {
                NegotiationKind.TRANSFER
            },
        )
    }
    var feeText by remember {
        mutableStateOf(
            (if (initialFeeEur > 0L) {
                initialFeeEur
            } else {
                referenceValueEur ?: 0L
            }).toString(),
        )
    }
    var upfrontPercent by remember { mutableStateOf(100) }
    var installments by remember { mutableStateOf(0) }
    var sellOn by remember { mutableStateOf(0) }
    var loanShare by remember { mutableStateOf(100) }
    var buyOptionText by remember { mutableStateOf("") }
    var recall by remember { mutableStateOf(false) }
    var wageText by remember { mutableStateOf(initialWageEur.toString()) }
    var years by remember { mutableStateOf(initialYears.coerceIn(1, 5)) }
    var bonusText by remember { mutableStateOf("0") }
    var clauseText by remember { mutableStateOf("") }

    val fee = if (kind == NegotiationKind.FREE_AGENT) {
        0L
    } else {
        feeText.toLongOrNull() ?: 0L
    }
    val wage = wageText.toLongOrNull() ?: 0L
    val bonus = bonusText.toLongOrNull() ?: 0L
    // Entrada + parcelas fecham a taxa ao euro (exigência do núcleo):
    // a parcela é o resto dividido e a entrada absorve o arredondamento.
    val installmentEur = if (installments > 0 && fee > 0L) {
        (fee * (100 - upfrontPercent) / 100L) / installments
    } else {
        0L
    }
    val upfrontEur = fee - installmentEur * installments
    val terms = NegotiationTerms(
        feeEur = fee,
        upfrontEur = upfrontEur,
        installmentCount = if (installmentEur > 0L) installments else 0,
        installmentEur = installmentEur,
        weeklyWageEur = wage,
        contractYears = years,
        signingBonusEur = bonus,
        releaseClauseEur = clauseText.toLongOrNull(),
        sellOnPercent = if (kind == NegotiationKind.TRANSFER) sellOn else 0,
        loanWageSharePercent = if (kind == NegotiationKind.LOAN) {
            loanShare
        } else {
            100
        },
        loanBuyOptionEur = if (kind == NegotiationKind.LOAN) {
            buyOptionText.toLongOrNull()
        } else {
            null
        },
        loanRecallAllowed = kind == NegotiationKind.LOAN && recall,
    )

    WideDialog(title = title, onDismiss = onDismiss) {
        PmTabs(
            labels = listOf(
                "1 · ${if (freeAgent) "Tipo" else "Clube e taxa"}",
                "2 · Contrato",
                "3 · Resumo",
            ),
            selectedIndex = step,
            onSelect = { step = it },
            modifier = Modifier.fillMaxWidth(),
        )
        if (counterOf != null) {
            CounterSceneStripPm(
                onTable = counterOf,
                feeEur = fee,
                wageEur = wage,
                years = years,
            )
        }
        // Etapas em duas colunas (horizontal): cada etapa cabe no
        // dialogo de 400dp sem rolagem, botoes sempre visiveis.
        when (step) {
            0 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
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
                        } else {
                            PmPill(negotiationKindPt(kind), PillTone.ACCENT)
                        }
                        if (kind == NegotiationKind.FREE_AGENT) {
                            Text(
                                "Agente livre: sem taxa ao clube " +
                                    "anterior. Luvas, salário e anos " +
                                    "ficam na etapa do contrato.",
                                style = PmType.body,
                                color = tokens.textSecondary
                                    .toComposeColor(),
                            )
                        } else {
                            if (referenceValueEur != null &&
                                referenceValueEur > 0L
                            ) {
                                Text(
                                    "Valor de referência (base): " +
                                        eur(referenceValueEur),
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                )
                                ChipRow(
                                    options = listOf(80, 100, 120, 150),
                                    selected = null,
                                    label = { "$it% do valor" },
                                    onSelect = { percent ->
                                        feeText = (referenceValueEur *
                                            percent / 100L).toString()
                                    },
                                )
                            }
                            PmTextField(
                                if (kind == NegotiationKind.LOAN) {
                                    "Taxa de empréstimo (€)"
                                } else {
                                    "Taxa de transferência (€)"
                                },
                                feeText,
                                numeric = true,
                            ) {
                                feeText = it.filter { ch -> ch.isDigit() }
                            }
                            if (referenceValueEur != null &&
                                referenceValueEur > 0L
                            ) {
                                SceneGaugePm(
                                    label = "Taxa vs valor de referência",
                                    fraction = fee.toFloat() /
                                        referenceValueEur.toFloat(),
                                    valueLabel = "${
                                        fee * 100L / referenceValueEur
                                    }%",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (transferBudgetEur != null &&
                                transferBudgetEur > 0L
                            ) {
                                SceneGaugePm(
                                    label = "Entrada vs verba",
                                    fraction = upfrontEur.toFloat() /
                                        transferBudgetEur.toFloat(),
                                    valueLabel = eur(upfrontEur) +
                                        " de " + eur(transferBudgetEur),
                                    danger = upfrontEur >
                                        transferBudgetEur,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    if (kind != NegotiationKind.FREE_AGENT) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement =
                                Arrangement.spacedBy(10.dp),
                        ) {
                            StepperField(
                                label = "Parcelas anuais depois da entrada",
                                valueText = installments.toString(),
                                onMinus = {
                                    installments =
                                        (installments - 1).coerceAtLeast(0)
                                },
                                onPlus = {
                                    installments =
                                        (installments + 1).coerceAtMost(4)
                                },
                            )
                            if (installments > 0) {
                                ChipRow(
                                    options = listOf(25, 50, 75),
                                    selected = upfrontPercent,
                                    label = { "Entrada de $it%" },
                                    onSelect = { upfrontPercent = it },
                                )
                                Text(
                                    "Entrada ${eur(upfrontEur)} agora + " +
                                        "$installments parcela(s) " +
                                        "anual(is) de " +
                                        "${eur(installmentEur)}.",
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                )
                            }
                            if (kind == NegotiationKind.TRANSFER) {
                                StepperField(
                                    label = "Venda futura ao clube " +
                                        "vendedor (%)",
                                    valueText = "$sellOn%",
                                    onMinus = {
                                        sellOn =
                                            (sellOn - 5).coerceAtLeast(0)
                                    },
                                    onPlus = {
                                        sellOn =
                                            (sellOn + 5).coerceAtMost(50)
                                    },
                                )
                            }
                            if (kind == NegotiationKind.LOAN) {
                                StepperField(
                                    label = "Salário pago por você (%)",
                                    valueText = "$loanShare%",
                                    onMinus = {
                                        loanShare = (loanShare - 10)
                                            .coerceAtLeast(0)
                                    },
                                    onPlus = {
                                        loanShare = (loanShare + 10)
                                            .coerceAtMost(100)
                                    },
                                )
                                PmTextField(
                                    "Opção de compra (€, vazio = " +
                                        "sem opção)",
                                    buyOptionText,
                                    numeric = true,
                                ) {
                                    buyOptionText =
                                        it.filter { ch -> ch.isDigit() }
                                }
                                ChipRow(
                                    options = listOf(false, true),
                                    selected = recall,
                                    label = {
                                        if (it) {
                                            "Clube pode pedir retorno"
                                        } else {
                                            "Sem retorno antecipado"
                                        }
                                    },
                                    onSelect = { recall = it },
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PmTextField(
                            "Salário semanal (€)",
                            wageText,
                            numeric = true,
                        ) {
                            wageText = it.filter { ch -> ch.isDigit() }
                        }
                        StepperField(
                            label = "Anos de contrato",
                            valueText = years.toString(),
                            onMinus = {
                                years = (years - 1).coerceAtLeast(1)
                            },
                            onPlus = {
                                years = (years + 1).coerceAtMost(5)
                            },
                        )
                    }
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PmTextField("Luvas (€)", bonusText, numeric = true) {
                            bonusText = it.filter { ch -> ch.isDigit() }
                        }
                        PmTextField(
                            "Cláusula de rescisão (€, vazio = " +
                                "sem cláusula)",
                            clauseText,
                            numeric = true,
                        ) {
                            clauseText = it.filter { ch -> ch.isDigit() }
                        }
                    }
                }
                if (wageMarginWeeklyEur != null &&
                    wageMarginWeeklyEur > 0L
                ) {
                    SceneGaugePm(
                        label = "Salário vs margem semanal",
                        fraction = wage.toFloat() /
                            wageMarginWeeklyEur.toFloat(),
                        valueLabel = eur(wage) + "/sem de " +
                            eur(wageMarginWeeklyEur) + "/sem",
                        danger = wage > wageMarginWeeklyEur,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                CostStackPm(
                    segments = listOf(
                        "Salários ($years ano(s))" to
                            wage * 52L * years,
                        "Luvas" to bonus,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> {
                CostStackPm(
                    segments = listOf(
                        "Entrada" to upfrontEur,
                        "Parcelas" to installmentEur * installments,
                        "Salários" to wage * 52L * years,
                        "Luvas" to bonus,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (transferBudgetEur != null &&
                    transferBudgetEur > 0L
                ) {
                    SceneGaugePm(
                        label = "Entrada + luvas vs verba",
                        fraction = (upfrontEur + bonus).toFloat() /
                            transferBudgetEur.toFloat(),
                        valueLabel = eur(upfrontEur + bonus) +
                            " de " + eur(transferBudgetEur),
                        danger = upfrontEur + bonus >
                            transferBudgetEur,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                DetailLine("Tipo", negotiationKindPt(kind))
                if (kind != NegotiationKind.FREE_AGENT) {
                    DetailLine("Taxa", eur(fee))
                    DetailLine("Entrada agora", eur(upfrontEur))
                    if (installments > 0 && installmentEur > 0L) {
                        DetailLine(
                            "Parcelas",
                            "$installments × ${eur(installmentEur)} " +
                                "(anual)",
                        )
                    }
                    if (sellOn > 0 &&
                        kind == NegotiationKind.TRANSFER
                    ) {
                        DetailLine("Venda futura", "$sellOn%")
                    }
                    if (kind == NegotiationKind.LOAN) {
                        DetailLine(
                            "Salário pago por você",
                            "$loanShare%",
                        )
                        terms.loanBuyOptionEur?.let {
                            DetailLine("Opção de compra", eur(it))
                        }
                        DetailLine(
                            "Retorno antecipado",
                            if (recall) "permitido" else "não",
                        )
                    }
                }
                DetailLine(
                    "Contrato",
                    "${eur(wage)}/semana · $years ano(s)",
                )
                if (bonus > 0L) DetailLine("Luvas", eur(bonus))
                terms.releaseClauseEur?.let {
                    DetailLine("Cláusula de rescisão", eur(it))
                }
                DetailLine(
                    "Custo total plurianual",
                    eur(terms.totalCostEur()),
                )
                if (transferBudgetEur != null &&
                    upfrontEur + bonus > transferBudgetEur
                ) {
                    Text(
                        "Atenção: entrada + luvas (" +
                            eur(upfrontEur + bonus) +
                            ") passam do orçamento de transferência (" +
                            eur(transferBudgetEur) +
                            "). O núcleo pode recusar.",
                        style = PmType.meta,
                        color = tokens.warning.toComposeColor(),
                    )
                }
                if (wageMarginWeeklyEur != null &&
                    wage > wageMarginWeeklyEur
                ) {
                    Text(
                        "Atenção: o salário passa da margem salarial " +
                            "semanal (" + eur(wageMarginWeeklyEur) +
                            "). O núcleo pode recusar.",
                        style = PmType.meta,
                        color = tokens.warning.toComposeColor(),
                    )
                }
                Text(
                    "O outro lado responde nas Propostas; aceitar, " +
                        "contrapropor e recusar acontecem lá, pelos " +
                        "comandos do núcleo.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step > 0) {
                SecondaryButton("Voltar") { step -= 1 }
            }
            if (step < 2) {
                PrimaryButton("Continuar") { step += 1 }
            } else {
                PrimaryButton("Enviar proposta") {
                    onSubmit(kind, terms)
                }
            }
            SecondaryButton("Cancelar", onClick = onDismiss)
        }
    }
}

// ---------------------------------------------------------------- Olheiros

private enum class ScoutTabPm(val label: String) {
    SCOUTS("Olheiros"),
    MISSIONS("Missões"),
    REPORTS("Relatórios"),
    SHORTLIST("Shortlist"),
}

private enum class ReportSortPm(val label: String) {
    CONFIDENCE("Confiança"),
    FIT("Encaixe"),
    OVERALL("Overall"),
}

private val scoutRegionsPm = listOf(
    "WORLD", "BRA", "ENG", "ESP", "ITA", "GER", "FRA", "USA", "ARG", "POR",
)

private fun regionPt(code: String): String = when (code.uppercase()) {
    "WORLD" -> "Mundo todo"
    "BRA" -> "Brasil"
    "ENG" -> "Inglaterra"
    "ESP" -> "Espanha"
    "ITA" -> "Itália"
    "GER" -> "Alemanha"
    "FRA" -> "França"
    "USA" -> "Estados Unidos"
    "ARG" -> "Argentina"
    "POR" -> "Portugal"
    else -> code
}

/**
 * Item 22 — Olheiros redesenhados trazendo a profundidade do sistema:
 * central com contadores, card com nível/especialidade/região e missão
 * ativa, missões com progresso, relatórios com faixa estimada +
 * incerteza + recomendação + encaixe, e shortlist priorizada. Overall
 * sempre exato; potencial/atributos só estimados.
 */
@Composable
fun ScoutingBoardScreen(holder: AppHolder) {
    val context = holder.readContext()
        ?: return EmptyState("Sem carreira aberta.")
    val clubId = holder.userClubId
    val screen = remember(context.world) {
        ScreenReadModelBuilder.scouting(context, limit = 200)
    }
    val tokens = LocalTokens.current
    var tab by remember { mutableStateOf(ScoutTabPm.SCOUTS) }
    var hireOpen by remember { mutableStateOf(false) }
    var missionScoutId by remember { mutableStateOf<String?>(null) }
    var fireCandidate by remember {
        mutableStateOf<Pair<String, String>?>(null)
    }
    var reportFilter by remember {
        mutableStateOf<ScoutRecommendation?>(null)
    }
    var reportSort by remember { mutableStateOf(ReportSortPm.CONFIDENCE) }
    var selectedReportId by remember { mutableStateOf<String?>(null) }

    val scouts = screen.scouts.valueOrNull().orEmpty()
    val missions = screen.missions.valueOrNull().orEmpty()
    val reports = screen.reports.valueOrNull().orEmpty()
    val shortlist = screen.shortlist.valueOrNull().orEmpty()
    val activeMissions = missions.filter { !it.completed }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader(
                title = "Central de olheiros",
                icon = Icons.Filled.TravelExplore,
                modifier = Modifier.weight(1f),
            )
            PmPill("${scouts.size} olheiro(s)")
            PmPill(
                "${activeMissions.size} missão(ões) ativa(s)",
                if (activeMissions.isNotEmpty()) {
                    PillTone.ACCENT
                } else {
                    PillTone.NEUTRAL
                },
            )
            PmPill("${reports.size} relatório(s)")
            PmPill("${shortlist.size} na shortlist")
            PrimaryButton(
                "Contratar olheiro",
                enabled = !holder.isBusy && clubId != null,
            ) { hireOpen = true }
        }
        PmTabs(
            labels = ScoutTabPm.entries.map { it.label },
            selectedIndex = tab.ordinal,
            onSelect = { tab = ScoutTabPm.entries[it] },
            modifier = Modifier.fillMaxWidth(),
        )
        when (tab) {
            ScoutTabPm.SCOUTS -> {
                if (scouts.isEmpty()) {
                    SceneEmptyPm(
                        icon = Icons.Filled.TravelExplore,
                        title = "Nenhum olheiro contratado",
                        hint = screen.scouts.let {
                            (it as? com.kaiser.promanager.core
                                .presentation.readmodel.ScreenContent.Absent)
                                ?.reasonPt
                        } ?: "Contrate um para começar a " +
                            "observar alvos.",
                    )
                } else {
                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            scouts.chunked(2),
                            key = { chunk ->
                                chunk.joinToString("-") { it.scoutId }
                            },
                        ) { chunk ->
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                chunk.forEach { scout ->
                                    Box(Modifier.weight(1f)) {
                                        ScoutCardPm(
                                            holder = holder,
                                            scout = scout,
                                            mission = missions
                                                .firstOrNull {
                                                    it.missionId ==
                                                        scout.activeMissionId
                                                },
                                            canAct = clubId != null,
                                            onMission = {
                                                missionScoutId =
                                                    scout.scoutId
                                            },
                                            onFire = {
                                                fireCandidate =
                                                    scout.scoutId to
                                                    scout.name
                                            },
                                        )
                                    }
                                }
                                if (chunk.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            ScoutTabPm.MISSIONS -> {
                if (missions.isEmpty()) {
                    SceneEmptyPm(
                        icon = Icons.Filled.TravelExplore,
                        title = "Nenhuma missão ainda",
                        hint = "Envie um olheiro pela aba " +
                            "Olheiros: região, posição e duração " +
                            "definem o que ele observa.",
                    )
                } else {
                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(missions, key = { it.missionId }) { mission ->
                            PmCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Row(
                                            horizontalArrangement =
                                                Arrangement.spacedBy(6.dp),
                                            verticalAlignment =
                                                Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                mission.scoutName
                                                    ?: "Olheiro",
                                                style = PmType.bodyStrong,
                                                color = tokens.textPrimary
                                                    .toComposeColor(),
                                            )
                                            PmPill(
                                                regionPt(mission.regionCode),
                                                PillTone.ACCENT,
                                            )
                                            mission.position?.let {
                                                PmPill(
                                                    it.labelPt,
                                                    positionTone(it),
                                                )
                                            }
                                            PmPill(
                                                scoutSpecialtyPt(
                                                    mission.specialty,
                                                ),
                                            )
                                            PmPill(
                                                if (mission.completed) {
                                                    "concluída"
                                                } else {
                                                    "em andamento"
                                                },
                                                if (mission.completed) {
                                                    PillTone.SUCCESS
                                                } else {
                                                    PillTone.WARNING
                                                },
                                            )
                                        }
                                        Text(
                                            "De ${PtBrFormat.date(mission.startedDate)}" +
                                                " até ${PtBrFormat.date(mission.endsDate)}" +
                                                " · ${mission.targetCount} alvo(s) observado(s)",
                                            style = PmType.meta,
                                            color = tokens.textSecondary
                                                .toComposeColor(),
                                            maxLines = 1,
                                            overflow =
                                                TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (!mission.completed &&
                                        clubId != null
                                    ) {
                                        SecondaryButton(
                                            "Cancelar missão",
                                            enabled = !holder.isBusy,
                                        ) {
                                            holder.careerCommand(
                                                "Cancelando a missão…",
                                            ) { career, _, _ ->
                                                clubScoutingOutcome(
                                                    ScoutingEngine
                                                        .cancelMission(
                                                            career, clubId,
                                                            mission.missionId,
                                                        ),
                                                    "Missão cancelada.",
                                                )
                                            }
                                        }
                                    }
                                }
                                val totalDays = (
                                    mission.endsDate.epochDay -
                                        mission.startedDate.epochDay
                                    ).coerceAtLeast(1L)
                                val elapsed = (
                                    totalDays - mission.daysRemaining
                                    ).coerceIn(0L, totalDays)
                                GaugeBar(
                                    label = if (mission.completed) {
                                        "Missão concluída"
                                    } else {
                                        "Progresso · faltam " +
                                            "${mission.daysRemaining} dia(s)"
                                    },
                                    fraction = if (mission.completed) {
                                        1f
                                    } else {
                                        elapsed.toFloat() /
                                            totalDays.toFloat()
                                    },
                                    valueLabel = "$elapsed/$totalDays dias",
                                )
                            }
                        }
                    }
                }
            }
            ScoutTabPm.REPORTS -> {
                val visibleReports = reports
                    .filter {
                        reportFilter == null ||
                            it.recommendation == reportFilter
                    }
                    .sortedByDescending {
                        when (reportSort) {
                            ReportSortPm.CONFIDENCE -> it.confidence
                            ReportSortPm.FIT -> it.presetFit
                            ReportSortPm.OVERALL -> it.overall
                        }
                    }
                val selectedReport = visibleReports.firstOrNull {
                    it.reportId == selectedReportId
                } ?: visibleReports.firstOrNull()
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        Modifier.weight(1.2f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.weight(1.2f)) {
                                ChipRow(
                                    options =
                                        listOf<ScoutRecommendation?>(null) +
                                            ScoutRecommendation.entries,
                                    selected = reportFilter,
                                    label = {
                                        it?.let { rec ->
                                            recommendationPt(rec)
                                        } ?: "Todas"
                                    },
                                    onSelect = { reportFilter = it },
                                )
                            }
                            Box(
                                Modifier
                                    .width(1.dp)
                                    .height(28.dp)
                                    .background(
                                        tokens.border.toComposeColor(),
                                    ),
                            )
                            Box(Modifier.weight(1f)) {
                                ChipRow(
                                    options = ReportSortPm.entries,
                                    selected = reportSort,
                                    label = { it.label },
                                    onSelect = { reportSort = it },
                                )
                            }
                        }
                        if (visibleReports.isEmpty()) {
                            SceneEmptyPm(
                                icon = Icons.Filled.PersonSearch,
                                title = "Nenhum relatório aqui",
                                hint = "Relatórios nascem das " +
                                    "missões dos olheiros.",
                            )
                        } else {
                            LazyColumn(
                                Modifier.weight(1f),
                                verticalArrangement =
                                    Arrangement.spacedBy(4.dp),
                            ) {
                                items(
                                    visibleReports,
                                    key = { it.reportId },
                                ) { report ->
                                    ReportRowPm(
                                        report = report,
                                        selected = selectedReport
                                            ?.reportId == report.reportId,
                                        onClick = {
                                            selectedReportId =
                                                report.reportId
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (selectedReport == null) {
                            SceneEmptyPm(
                                icon = Icons.Filled.PersonSearch,
                                title = "Selecione um relatório",
                                hint = "As faixas estimadas e a " +
                                    "recomendação aparecem aqui.",
                            )
                        } else {
                            ReportDetailPm(
                                holder = holder,
                                report = selectedReport,
                                onShortlist = shortlist.any {
                                    it.playerId ==
                                        selectedReport.playerId
                                },
                                canAct = clubId != null,
                            )
                        }
                    }
                }
            }
            ScoutTabPm.SHORTLIST -> {
                if (shortlist.isEmpty()) {
                    SceneEmptyPm(
                        icon = Icons.Filled.Star,
                        title = "Shortlist vazia",
                        hint = "Adicione alvos dos relatórios ou " +
                            "da busca do Mercado.",
                    )
                } else {
                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(
                            shortlist.sortedWith(
                                compareBy<ComparisonRow> {
                                    it.shortlistPriority ?: 99
                                }.thenByDescending { it.score },
                            ),
                            key = { it.playerId.value },
                        ) { row ->
                            ComparisonRowPm(
                                holder = holder,
                                row = row,
                                clubName = null,
                                canAct = clubId != null,
                                onPropose = {
                                    holder.destination =
                                        com.kaiser.promanager.core
                                            .presentation.readmodel
                                            .ScreenDestination.MARKET
                                },
                            )
                        }
                    }
                    Text(
                        "“Fazer proposta” abre o Mercado; a proposta " +
                            "em etapas fica na aba Shortlist de lá, com " +
                            "o mesmo alvo.",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                }
            }
        }
    }

    if (hireOpen && clubId != null) {
        HireScoutDialogPm(
            onDismiss = { hireOpen = false },
            onSubmit = { name, level, specialty, region, years ->
                hireOpen = false
                holder.careerCommand("Contratando o olheiro…") {
                        career, commandContext, _ ->
                    clubScoutingOutcome(
                        ScoutingEngine.hireScout(
                            career, commandContext.date, clubId, name,
                            level, specialty, region, years,
                        ),
                        "Olheiro $name contratado.",
                    )
                }
            },
        )
    }
    missionScoutId?.let { scoutId ->
        if (clubId != null) {
            val scout = scouts.firstOrNull { it.scoutId == scoutId }
            MissionDialogPm(
                scoutName = scout?.name ?: "olheiro",
                defaultRegion = scout?.regionCode ?: "WORLD",
                defaultSpecialty = scout?.specialty
                    ?: ScoutSpecialty.GENERAL,
                onDismiss = { missionScoutId = null },
                onSubmit = { region, position, specialty, days ->
                    missionScoutId = null
                    holder.careerCommand("Iniciando a missão…") {
                            career, commandContext, _ ->
                        clubScoutingOutcome(
                            ScoutingEngine.startMission(
                                career = career,
                                date = commandContext.date,
                                clubId = clubId,
                                scoutId = scoutId,
                                regionCode = region,
                                position = position,
                                specialty = specialty,
                                durationDays = days,
                            ),
                            "Missão iniciada em ${regionPt(region)} " +
                                "por $days dias.",
                        )
                    }
                },
            )
        }
    }
    fireCandidate?.let { (scoutId, name) ->
        DecisionDialog(
            title = "Dispensar $name?",
            body = "O olheiro sai da comissão e a missão dele é " +
                "encerrada. Relatórios já entregues ficam.",
            confirmLabel = "Dispensar",
            onConfirm = {
                fireCandidate = null
                if (clubId != null) {
                    holder.careerCommand("Dispensando o olheiro…") {
                            career, commandContext, _ ->
                        clubScoutingOutcome(
                            ScoutingEngine.fireScout(
                                career, clubId, scoutId,
                                commandContext.date,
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
private fun ScoutCardPm(
    holder: AppHolder,
    scout: com.kaiser.promanager.core.presentation.readmodel.ScoutRow,
    mission: com.kaiser.promanager.core.presentation.readmodel
        .ScoutMissionRow?,
    canAct: Boolean,
    onMission: () -> Unit,
    onFire: () -> Unit,
) {
    val tokens = LocalTokens.current
    PmCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InitialsAvatar(scout.name, 44.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    scout.name,
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PmPill(
                        scoutSpecialtyPt(scout.specialty),
                        PillTone.ACCENT,
                    )
                    PmPill(regionPt(scout.regionCode))
                    PmPill(
                        if (mission != null) "em missão" else "disponível",
                        if (mission != null) {
                            PillTone.WARNING
                        } else {
                            PillTone.SUCCESS
                        },
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "★".repeat(scout.level) +
                        "☆".repeat((5 - scout.level).coerceAtLeast(0)),
                    style = PmType.bodyStrong,
                    color = tokens.warning.toComposeColor(),
                )
                Text(
                    "nível ${scout.level}/5",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                LevelSegmentsPm(scout.level)
            }
        }
        Text(
            "Contrato até ${scout.contractUntilSeasonYear} · " +
                "${eur(scout.weeklyWageEur)}/semana" +
                (mission?.let {
                    " · missão em ${regionPt(it.regionCode)} até " +
                        PtBrFormat.date(it.endsDate) +
                        " (${it.daysRemaining} dia(s), " +
                        "${it.targetCount} alvo(s))"
                } ?: " · sem missão ativa"),
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (canAct) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrimaryButton(
                    "Nova missão",
                    enabled = !holder.isBusy && mission == null,
                    disabledReason = if (mission != null) {
                        "Já está em missão."
                    } else {
                        null
                    },
                    onClick = onMission,
                )
                SecondaryButton(
                    "Dispensar",
                    enabled = !holder.isBusy,
                    onClick = onFire,
                )
            }
        }
    }
}

@Composable
private fun ReportRowPm(
    report: ScoutReportRow,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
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
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GeneratedMiniface(report.playerName ?: "Jogador", 40.dp)
        Column(Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    report.playerName ?: "Jogador",
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                report.position?.let { PositionChipPm(it) }
                PmPill(
                    recommendationPt(report.recommendation),
                    recommendationTone(report.recommendation),
                )
            }
            Text(
                "potencial ${report.estimatedPotential.low}–" +
                    "${report.estimatedPotential.high} · confiança " +
                    "${report.confidence} · encaixe ${report.presetFit} · " +
                    PtBrFormat.date(report.createdDate),
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OvrSealPm(report.overall)
    }
}

@Composable
private fun ReportDetailPm(
    holder: AppHolder,
    report: ScoutReportRow,
    onShortlist: Boolean,
    canAct: Boolean,
) {
    val tokens = LocalTokens.current
    val clubId = holder.userClubId
    GlassSurface(modifier = Modifier.fillMaxSize(), contentPadding = 12.dp) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GeneratedMiniface(
                    report.playerName ?: "Jogador",
                    52.dp,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        report.playerName ?: "Jogador",
                        style = PmType.blockTitle,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        report.position?.let { PositionChipPm(it) }
                        PmPill(
                            recommendationPt(report.recommendation),
                            recommendationTone(report.recommendation),
                        )
                    }
                    Text(
                        "Relatório de " +
                            PtBrFormat.date(report.createdDate),
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                }
                OvrSealPm(report.overall)
            }
            if (report.summary.isNotBlank()) {
                Text(
                    report.summary,
                    style = PmType.body,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            EstimateRangeBar(
                label = "Potencial estimado (marcador = OVR exato)",
                range = report.estimatedPotential,
                overallMarker = report.overall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PmPill("confiança ${report.confidence}", PillTone.ACCENT)
                PmPill("encaixe ${report.presetFit}")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    if (onShortlist) {
                        "Tirar da shortlist"
                    } else {
                        "Shortlist"
                    },
                    enabled = !holder.isBusy && canAct && clubId != null,
                ) {
                    holder.careerCommand("Atualizando shortlist…") {
                            career, commandContext, _ ->
                        val result = if (onShortlist) {
                            ScoutingEngine.removeFromShortlist(
                                career, clubId!!, report.playerId,
                            )
                        } else {
                            ScoutingEngine.addToShortlist(
                                career, commandContext.date, clubId!!,
                                report.playerId,
                            )
                        }
                        clubScoutingOutcome(
                            result,
                            if (onShortlist) {
                                "Fora da shortlist."
                            } else {
                                "Na shortlist."
                            },
                        )
                    }
                }
                SecondaryButton("Perfil") {
                    holder.fullProfilePlayerId = report.playerId
                }
            }
            VerdictRingsPm(
                confidence = report.confidence,
                presetFit = report.presetFit,
                modifier = Modifier.fillMaxWidth(),
            )
            EstimateRadarPm(
                attributes = report.estimatedAttributes,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Atributos são faixas estimadas pelo olheiro — a " +
                    "largura da faixa é a incerteza. Mais observações " +
                    "estreitam a faixa.",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
            report.estimatedAttributes.entries
                .sortedByDescending { it.value.midpoint }
                .take(8)
                .chunked(2)
                .forEach { pair ->
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { (key, range) ->
                            EstimateRangeBar(
                                attributePt(key),
                                range,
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

@Composable
private fun HireScoutDialogPm(
    onDismiss: () -> Unit,
    onSubmit: (String, Int, ScoutSpecialty, String, Int) -> Unit,
) {
    val tokens = LocalTokens.current
    var name by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(3) }
    var specialty by remember { mutableStateOf(ScoutSpecialty.GENERAL) }
    var region by remember { mutableStateOf("WORLD") }
    var years by remember { mutableStateOf(2) }
    WideDialog(title = "Contratar olheiro", onDismiss = onDismiss) {
        // Duas colunas: cabe no dialogo horizontal sem rolagem.
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PmTextField("Nome do olheiro", name) { name = it }
                StepperField(
                    "Nível (1–5)", level.toString(),
                    onMinus = { level = (level - 1).coerceAtLeast(1) },
                    onPlus = { level = (level + 1).coerceAtMost(5) },
                )
                GaugeBar(
                    label = "Qualidade de observação",
                    fraction = level / 5f,
                    valueLabel = "$level/5",
                )
                Text(
                    "Nível maior observa com faixas mais estreitas e " +
                        "confiança mais alta — e custa mais por semana.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Especialidade",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                ChipRow(
                    options = ScoutSpecialty.entries,
                    selected = specialty,
                    label = { scoutSpecialtyPt(it) },
                    onSelect = { specialty = it },
                )
                Text(
                    "Região de atuação",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                ChipRow(
                    options = scoutRegionsPm,
                    selected = region,
                    label = { regionPt(it) },
                    onSelect = { region = it },
                )
                StepperField(
                    "Anos de contrato", years.toString(),
                    onMinus = { years = (years - 1).coerceAtLeast(1) },
                    onPlus = { years = (years + 1).coerceAtMost(5) },
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LevelSegmentsPm(level)
            Text(
                (name.trim().ifBlank { "Novo olheiro" }) +
                    " · ${scoutSpecialtyPt(specialty)} · " +
                    "${regionPt(region)} · $years ano(s) · " +
                    eur(
                        ScoutingEngine.weeklyWageEur(
                            level, specialty, region,
                        ),
                    ) + "/semana, na folha única da comissão.",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
                "Contratar",
                enabled = name.isNotBlank(),
                disabledReason = if (name.isBlank()) {
                    "Dê um nome ao olheiro."
                } else {
                    null
                },
            ) { onSubmit(name.trim(), level, specialty, region, years) }
            SecondaryButton("Cancelar", onClick = onDismiss)
        }
    }
}

@Composable
private fun MissionDialogPm(
    scoutName: String,
    defaultRegion: String,
    defaultSpecialty: ScoutSpecialty,
    onDismiss: () -> Unit,
    onSubmit: (String, Position?, ScoutSpecialty, Int) -> Unit,
) {
    val tokens = LocalTokens.current
    var region by remember { mutableStateOf(defaultRegion) }
    var position by remember { mutableStateOf<Position?>(null) }
    var specialty by remember { mutableStateOf(defaultSpecialty) }
    var days by remember { mutableStateOf(14) }
    WideDialog(
        title = "Nova missão · $scoutName",
        onDismiss = onDismiss,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Região observada",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                ChipRow(
                    options = scoutRegionsPm,
                    selected = region,
                    label = { regionPt(it) },
                    onSelect = { region = it },
                )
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
            }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Especialidade aplicada",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                ChipRow(
                    options = ScoutSpecialty.entries,
                    selected = specialty,
                    label = { scoutSpecialtyPt(it) },
                    onSelect = { specialty = it },
                )
                Text(
                    "Duração",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                ChipRow(
                    options = listOf(7, 14, 28, 42),
                    selected = days,
                    label = { "$it dias" },
                    onSelect = { days = it },
                )
                SceneGaugePm(
                    label = "Duração da missão",
                    fraction = days / 42f,
                    valueLabel = "$days dias",
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Missão mais longa observa mais alvos e estreita " +
                        "as faixas; o relatório chega ao fim da missão " +
                        "e o conhecimento fica guardado no clube.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Iniciar missão") {
                onSubmit(region, position, specialty, days)
            }
            SecondaryButton("Cancelar", onClick = onDismiss)
        }
    }
}

// ---------------------------------------------------------------- Diretoria

private fun pressurePt(level: BoardPressureLevel): String = when (level) {
    BoardPressureLevel.STABLE -> "Sem pressão formal"
    BoardPressureLevel.WARNING -> "Aviso formal"
    BoardPressureLevel.ULTIMATUM -> "Ultimato"
    BoardPressureLevel.RESTRICTED_AUTONOMY -> "Autonomia reduzida"
    BoardPressureLevel.DISMISSAL_RECOMMENDED -> "Demissão recomendada"
}

private fun pressureTone(level: BoardPressureLevel): PillTone = when (level) {
    BoardPressureLevel.STABLE -> PillTone.SUCCESS
    BoardPressureLevel.WARNING -> PillTone.WARNING
    BoardPressureLevel.ULTIMATUM -> PillTone.ERROR
    BoardPressureLevel.RESTRICTED_AUTONOMY -> PillTone.ERROR
    BoardPressureLevel.DISMISSAL_RECOMMENDED -> PillTone.ERROR
}

private fun objectiveKindPt(kind: BoardObjectiveKind): String = when (kind) {
    BoardObjectiveKind.LEAGUE_POSITION -> "Liga"
    BoardObjectiveKind.STATE_CHAMPIONSHIP -> "Estadual"
    BoardObjectiveKind.PLAYOFF -> "Playoffs"
    BoardObjectiveKind.FINANCE -> "Finanças"
    BoardObjectiveKind.YOUTH_DEVELOPMENT -> "Base"
    BoardObjectiveKind.IDENTITY -> "Identidade"
}

private fun objectiveStatusPt(status: BoardObjectiveStatus): String =
    when (status) {
        BoardObjectiveStatus.IN_PROGRESS -> "em andamento"
        BoardObjectiveStatus.MET -> "cumprido"
        BoardObjectiveStatus.EXCEEDED -> "superado"
        BoardObjectiveStatus.FAILED -> "não cumprido"
    }

private fun objectiveTargetPt(objective: BoardObjectiveRow): String =
    when (objective.kind) {
        BoardObjectiveKind.LEAGUE_POSITION,
        BoardObjectiveKind.STATE_CHAMPIONSHIP ->
            "meta: terminar até o ${objective.targetValue}º lugar" +
                " · superação: ${objective.stretchValue}º"
        BoardObjectiveKind.FINANCE ->
            "meta: ${eur(objective.targetValue)}" +
                " · superação: ${eur(objective.stretchValue)}"
        else -> "meta: ${objective.targetValue}" +
            " · superação: ${objective.stretchValue}"
    }

/**
 * Item 23 — Diretoria do antigo adaptada ao horizontal: anel de
 * confiança, pilares (paciência/ambição/torcida), escada de pressão com
 * motivo e ultimato, objetivos com prazo/peso/risco e a linha do tempo
 * do que moveu a confiança. Sem pedido à diretoria fingido: o núcleo
 * não tem esse comando.
 */
@Composable
fun BoardRoomScreen(holder: AppHolder) {
    val context = holder.readContext()
        ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world) {
        ScreenReadModelBuilder.board(context)
    }
    val tokens = LocalTokens.current
    var tab by remember { mutableStateOf(0) }
    ScreenSection(screen.board, Modifier.fillMaxSize()) { board ->
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassSurface(
                modifier = Modifier.width(330.dp).fillMaxHeight(),
                contentPadding = 16.dp,
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SectionHeader(
                        title = "Diretoria",
                        icon = Icons.Filled.AccountBalance,
                        modifier = Modifier,
                    )
                    RingGauge(
                        fraction = board.confidence / 100f,
                        centerLabel = board.confidence.toString(),
                        size = 132.dp,
                    )
                    Text(
                        "Confiança da diretoria",
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                    )
                    PmPill(
                        pressurePt(board.pressureLevel),
                        pressureTone(board.pressureLevel),
                    )
                    if (board.pressureReason.isNotBlank()) {
                        Text(
                            board.pressureReason,
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                    }
                    board.ultimatumDeadlineDate?.let { deadline ->
                        PmPill(
                            "Ultimato até ${PtBrFormat.date(deadline)}",
                            PillTone.ERROR,
                        )
                    }
                    GaugeBar(
                        label = "Paciência",
                        fraction = board.patience / 100f,
                        valueLabel = board.patience.toString(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GaugeBar(
                        label = "Ambição",
                        fraction = board.ambition / 100f,
                        valueLabel = board.ambition.toString(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GaugeBar(
                        label = "Apoio da torcida",
                        fraction = board.fanSupport / 100f,
                        valueLabel = board.fanSupport.toString(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "A pressão sobe e desce um degrau por " +
                            "avaliação; objetivos cumpridos ou falhados " +
                            "movem orçamento, paciência e reputação.",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                }
            }
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PmTabs(
                    labels = listOf(
                        "Objetivos (${board.objectives.size})",
                        "O que moveu a confiança",
                    ),
                    selectedIndex = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (tab == 0) {
                    // Resumo que vivia no painel lateral, agora dentro
                    // da Diretoria: objetivos em risco com prazo (o
                    // detalhe de cada um segue nos cards abaixo;
                    // confiança/pressão já estão no bloco ao lado).
                    val atRisk = board.objectives.filter {
                        it.atRisk && !it.status.isResolved
                    }
                    BoardChargeScenePm(
                        confidence = board.confidence,
                        pressureLevel = board.pressureLevel,
                        pressureReason = board.pressureReason,
                        ultimatumLabel = board.ultimatumDeadlineDate
                            ?.let { PtBrFormat.date(it) },
                        atRisk = atRisk,
                    )
                    if (board.objectives.isEmpty()) {
                        EmptyState(
                            "Nenhum objetivo vigente nesta temporada.",
                        )
                    } else {
                        LazyColumn(
                            Modifier.weight(1f),
                            verticalArrangement =
                                Arrangement.spacedBy(6.dp),
                        ) {
                            items(
                                board.objectives.sortedWith(
                                    compareBy<BoardObjectiveRow> {
                                        it.status.isResolved
                                    }.thenByDescending { it.atRisk }
                                        .thenBy { it.daysToDeadline },
                                ),
                                key = { it.objectiveId },
                            ) { objective ->
                                ObjectiveCardPm(objective)
                            }
                        }
                    }
                } else {
                    if (board.confidenceExplanation.isEmpty()) {
                        EmptyState(
                            "Nenhum evento de confiança registrado " +
                                "ainda nesta passagem.",
                        )
                    } else {
                        LazyColumn(
                            Modifier.weight(1f),
                            verticalArrangement =
                                Arrangement.spacedBy(4.dp),
                        ) {
                            items(
                                board.confidenceExplanation,
                                key = {
                                    it.date.epochDay.toString() +
                                        it.description
                                },
                            ) { event ->
                                PmCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        verticalAlignment =
                                            Alignment.CenterVertically,
                                        horizontalArrangement =
                                            Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                event.description,
                                                style = PmType.bodyStrong,
                                                color = tokens.textPrimary
                                                    .toComposeColor(),
                                            )
                                            Text(
                                                PtBrFormat.date(event.date),
                                                style = PmType.meta,
                                                color = tokens
                                                    .textSecondary
                                                    .toComposeColor(),
                                            )
                                        }
                                        PmPill(
                                            (if (event.confidenceDelta >= 0) {
                                                "+"
                                            } else {
                                                ""
                                            }) +
                                                "${event.confidenceDelta} " +
                                                "(${event.confidenceBefore}" +
                                                " → " +
                                                "${event.confidenceAfter})",
                                            when {
                                                event.confidenceDelta > 0 ->
                                                    PillTone.SUCCESS
                                                event.confidenceDelta < 0 ->
                                                    PillTone.ERROR
                                                else -> PillTone.NEUTRAL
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
}

/**
 * Cena de cobrança da diretoria (reunião do antigo, sem reunião
 * fingida): quando há objetivo em risco, pressão formal ou ultimato,
 * o presidente cobra com os números reais — confiança, motivo, prazo
 * mais curto e peso somado do que está em risco. Sem risco, a cena
 * vira o reconhecimento enxuto, também só com dado real.
 */
@Composable
private fun BoardChargeScenePm(
    confidence: Int,
    pressureLevel: BoardPressureLevel,
    pressureReason: String,
    ultimatumLabel: String?,
    atRisk: List<BoardObjectiveRow>,
) {
    val tokens = LocalTokens.current
    val charged = atRisk.isNotEmpty() ||
        pressureLevel != BoardPressureLevel.STABLE ||
        ultimatumLabel != null
    val tone = when {
        pressureLevel == BoardPressureLevel.ULTIMATUM ||
            pressureLevel ==
            BoardPressureLevel.DISMISSAL_RECOMMENDED ||
            pressureLevel ==
            BoardPressureLevel.RESTRICTED_AUTONOMY ->
            tokens.error.toComposeColor()
        charged -> tokens.warning.toComposeColor()
        else -> tokens.success.toComposeColor()
    }
    val nearest = atRisk.minByOrNull { it.daysToDeadline }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tone.copy(alpha = 0.13f))
            .border(1.dp, tone.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .semantics {
                contentDescription = if (charged) {
                    "Cobrança da diretoria: ${pressurePt(pressureLevel)}"
                } else {
                    "Diretoria sem cobrança formal"
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tone.copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (charged) {
                    Icons.Filled.Gavel
                } else {
                    Icons.Filled.CheckCircle
                },
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(24.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    if (charged) {
                        "A diretoria cobra"
                    } else {
                        "Diretoria tranquila"
                    },
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                )
                PmPill(
                    pressurePt(pressureLevel),
                    pressureTone(pressureLevel),
                )
                if (ultimatumLabel != null) {
                    PmPill("ultimato até $ultimatumLabel", PillTone.ERROR)
                }
            }
            Text(
                when {
                    atRisk.isNotEmpty() ->
                        "${atRisk.size} objetivo(s) em risco" +
                            (nearest?.let {
                                " · o mais urgente é “${it.title}”, " +
                                    "prazo em ${it.daysToDeadline} " +
                                    "dia(s) (${PtBrFormat.date(
                                        it.deadlineDate,
                                    )})"
                            } ?: "") +
                            " · peso somado na avaliação: " +
                            "${atRisk.sumOf { it.weight }}"
                    pressureReason.isNotBlank() -> pressureReason
                    else -> "Nenhum objetivo em risco no momento; " +
                        "confiança em $confidence."
                },
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (atRisk.isNotEmpty() && pressureReason.isNotBlank()) {
                Text(
                    pressureReason,
                    style = PmType.meta,
                    color = tone,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                confidence.toString(),
                style = PmType.bigNumber,
                color = tone,
                maxLines = 1,
            )
            Text(
                "confiança",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ObjectiveCardPm(objective: BoardObjectiveRow) {
    val tokens = LocalTokens.current
    PmCard(
        modifier = Modifier.fillMaxWidth(),
        highlight = objective.atRisk && !objective.status.isResolved,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        objective.title,
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    PmPill(
                        objectiveKindPt(objective.kind),
                        PillTone.ACCENT,
                    )
                    PmPill(
                        objectiveStatusPt(objective.status),
                        when (objective.status) {
                            BoardObjectiveStatus.MET,
                            BoardObjectiveStatus.EXCEEDED ->
                                PillTone.SUCCESS
                            BoardObjectiveStatus.FAILED -> PillTone.ERROR
                            BoardObjectiveStatus.IN_PROGRESS ->
                                PillTone.NEUTRAL
                        },
                    )
                    if (objective.atRisk &&
                        !objective.status.isResolved
                    ) {
                        PmPill("em risco", PillTone.ERROR)
                    }
                }
                Text(
                    objective.description,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
                Text(
                    objectiveTargetPt(objective) +
                        (objective.finalValue?.let {
                            " · resultado: $it"
                        } ?: ""),
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    PtBrFormat.date(objective.deadlineDate),
                    style = PmType.tableNumber,
                    color = if (!objective.status.isResolved &&
                        objective.daysToDeadline <= 30
                    ) {
                        tokens.warning.toComposeColor()
                    } else {
                        tokens.textPrimary.toComposeColor()
                    },
                )
                Text(
                    if (objective.status.isResolved) {
                        "prazo encerrado"
                    } else {
                        "prazo · ${objective.daysToDeadline} dia(s)"
                    },
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        }
        GaugeBar(
            label = "Peso na avaliação da diretoria",
            fraction = (objective.weight / 100f).coerceIn(0f, 1f),
            valueLabel = objective.weight.toString(),
        )
        if (!objective.status.isResolved) {
            // Urgência do prazo sem escala inventada: a barra enche
            // conforme o prazo aperta nos últimos 90 dias declarados.
            SceneGaugePm(
                label = "Prazo até a cobrança",
                fraction = (1f - objective.daysToDeadline
                    .coerceIn(0L, 90L) / 90f),
                valueLabel = "${objective.daysToDeadline} dia(s)",
                danger = objective.atRisk ||
                    objective.daysToDeadline <= 30L,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ---------------------------------------------------------- Comissão técnica

private fun staffSpecialtyLabelPt(specialty: StaffSpecialty): String =
    when (specialty) {
        StaffSpecialty.GENERAL -> "Geral"
        StaffSpecialty.TACTICAL -> "Tática"
        StaffSpecialty.MAN_MANAGEMENT -> "Gestão de grupo"
        StaffSpecialty.CONDITIONING -> "Condicionamento"
        StaffSpecialty.INJURY_PREVENTION -> "Prevenção de lesões"
        StaffSpecialty.PHYSIOTHERAPY -> "Fisioterapia"
        StaffSpecialty.REHABILITATION -> "Reabilitação"
        StaffSpecialty.SPORTS_MEDICINE -> "Medicina esportiva"
        StaffSpecialty.SHOT_STOPPING -> "Defesas"
        StaffSpecialty.DISTRIBUTION -> "Saída de bola"
        StaffSpecialty.YOUTH_DEVELOPMENT -> "Desenvolvimento de jovens"
        StaffSpecialty.TALENT_IDENTIFICATION -> "Identificação de talentos"
        StaffSpecialty.PLAYER_PATHWAY -> "Transição para o profissional"
        StaffSpecialty.YOUTH -> "Base"
        StaffSpecialty.GOALKEEPERS -> "Goleiros"
        StaffSpecialty.DEFENDERS -> "Defensores"
        StaffSpecialty.MIDFIELDERS -> "Meio-campistas"
        StaffSpecialty.ATTACKERS -> "Atacantes"
        StaffSpecialty.TACTICAL_FIT -> "Encaixe tático"
    }

/**
 * Item 24 — Comissão Técnica redesenhada, sem o bloco de custo semanal
 * total: grade de cards por papel com qualidade, especialidade e
 * contrato; papéis vagos viram ação de contratar no topo. Salário só
 * aparece onde a decisão pede (candidatos e renovação).
 */
@Composable
fun StaffBoardScreen(holder: AppHolder) {
    val context = holder.readContext()
        ?: return EmptyState("Sem carreira aberta.")
    val clubId = holder.userClubId
    val screen = remember(context.world) {
        ScreenReadModelBuilder.staff(context)
    }
    val tokens = LocalTokens.current
    var hireRole by remember { mutableStateOf<StaffRole?>(null) }
    var fireCandidate by remember {
        mutableStateOf<Pair<String, String>?>(null)
    }
    var renewCandidate by remember {
        mutableStateOf<Triple<String, String, Long>?>(null)
    }
    val members = screen.members.valueOrNull().orEmpty()

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader(
                title = "Comissão técnica",
                icon = Icons.Filled.Badge,
                modifier = Modifier.weight(1f),
            )
            PmPill("${members.size} membro(s)")
            if (screen.vacantRoles.isEmpty()) {
                PmPill("todos os papéis ocupados", PillTone.SUCCESS)
            } else {
                PmPill(
                    "${screen.vacantRoles.size} papel(is) vago(s)",
                    PillTone.WARNING,
                )
            }
        }
        if (screen.vacantRoles.isNotEmpty()) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 12.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Papéis vagos:",
                        style = PmType.bodyStrong,
                        color = tokens.warning.toComposeColor(),
                    )
                    screen.vacantRoles.forEach { role ->
                        SecondaryButton(
                            "Contratar ${staffRolePt(role)}",
                            enabled = !holder.isBusy && clubId != null,
                        ) { hireRole = role }
                    }
                }
            }
        }
        if (members.isEmpty()) {
            EmptyState(
                "Nenhum membro da comissão técnica contratado ainda.",
            )
        } else {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    members.chunked(2),
                    key = { chunk ->
                        chunk.joinToString("-") { it.memberId }
                    },
                ) { chunk ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        chunk.forEach { member ->
                            Box(Modifier.weight(1f)) {
                                StaffCardPm(
                                    holder = holder,
                                    member = member,
                                    canAct = clubId != null,
                                    onRenew = {
                                        renewCandidate = Triple(
                                            member.memberId,
                                            member.name,
                                            member.weeklyWageEur,
                                        )
                                    },
                                    onFire = {
                                        fireCandidate =
                                            member.memberId to member.name
                                    },
                                    onCandidates = {
                                        hireRole = member.role
                                    },
                                )
                            }
                        }
                        if (chunk.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    hireRole?.let { role ->
        if (clubId != null) {
            StaffCandidatesDialogPm(
                holder = holder,
                role = role,
                onDismiss = { hireRole = null },
                onHire = { candidate, seasons ->
                    hireRole = null
                    holder.careerCommand("Contratando para a comissão…") {
                            career, commandContext, _ ->
                        clubManagementOutcome(
                            ManagementEngine.hireStaff(
                                career, commandContext, clubId,
                                candidate, seasons,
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
        val member = context.world.career.management.staff
            .members[memberId]
        val severance = member?.let {
            StaffEngine.severanceEur(it, context.today.epochDay)
        }
        DecisionDialog(
            title = "Demitir $name?",
            body = "Indenização estimada: " +
                (severance?.let { eur(it) }
                    ?: "a calcular pelo núcleo") +
                ". O papel fica vago até nova contratação.",
            confirmLabel = "Demitir",
            onConfirm = {
                fireCandidate = null
                if (clubId != null) {
                    holder.careerCommand("Demitindo…") {
                            career, commandContext, _ ->
                        clubManagementOutcome(
                            ManagementEngine.fireStaff(
                                career, commandContext, clubId, memberId,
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
        RenewStaffDialogPm(
            name = name,
            currentWageEur = currentWage,
            onDismiss = { renewCandidate = null },
            onSubmit = { extraSeasons, newWage ->
                renewCandidate = null
                if (clubId != null) {
                    holder.careerCommand("Renovando o contrato…") {
                            career, commandContext, _ ->
                        clubManagementOutcome(
                            ManagementEngine.renewStaff(
                                career, commandContext, clubId, memberId,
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

@Composable
private fun StaffCardPm(
    holder: AppHolder,
    member: com.kaiser.promanager.core.presentation.readmodel.StaffRow,
    canAct: Boolean,
    onRenew: () -> Unit,
    onFire: () -> Unit,
    onCandidates: () -> Unit,
) {
    val tokens = LocalTokens.current
    PmCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InitialsAvatar(member.name, 52.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    member.name,
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PmPill(staffRolePt(member.role), PillTone.ACCENT)
                    PmPill(staffSpecialtyLabelPt(member.specialty))
                    member.scoutLevel?.let { level ->
                        PmPill("olheiro nível $level/5")
                    }
                    member.regionCode?.let { region ->
                        PmPill(regionPt(region))
                    }
                }
            }
            RingGauge(
                fraction = member.quality / 100f,
                centerLabel = member.quality.toString(),
                size = 56.dp,
            )
        }
        GaugeBar(
            label = "Qualidade",
            fraction = member.quality / 100f,
            valueLabel = member.quality.toString(),
        )
        Text(
            "Contrato até ${member.contractUntilSeasonYear}",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
        )
        if (canAct) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(
                    "Renovar",
                    enabled = !holder.isBusy,
                    onClick = onRenew,
                )
                if (member.role != StaffRole.SCOUT) {
                    SecondaryButton(
                        "Ver candidatos",
                        enabled = !holder.isBusy,
                        onClick = onCandidates,
                    )
                }
                SecondaryButton(
                    "Demitir",
                    enabled = !holder.isBusy,
                    onClick = onFire,
                )
            }
        }
    }
}

@Composable
private fun StaffCandidatesDialogPm(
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
    WideDialog(
        title = "Candidatos: ${staffRolePt(role)}",
        onDismiss = onDismiss,
    ) {
        StepperField(
            "Temporadas de contrato", seasons.toString(),
            onMinus = { seasons = (seasons - 1).coerceAtLeast(1) },
            onPlus = { seasons = (seasons + 1).coerceAtMost(5) },
        )
        if (candidates.isEmpty()) {
            EmptyState("Nenhum candidato disponível para o papel.")
        }
        candidates.forEach { candidate ->
            PmCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InitialsAvatar(candidate.name, 48.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            candidate.name,
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        Row(
                            horizontalArrangement =
                                Arrangement.spacedBy(6.dp),
                        ) {
                            PmPill(
                                staffSpecialtyLabelPt(candidate.specialty),
                                PillTone.ACCENT,
                            )
                            PmPill(
                                "${eur(candidate.weeklyWageEur)}/semana",
                            )
                            PmPill(
                                "luvas " +
                                    eur(
                                        candidate
                                            .effectiveSigningBonusEur,
                                    ),
                            )
                        }
                    }
                    RingGauge(
                        fraction = candidate.quality / 100f,
                        centerLabel = candidate.quality.toString(),
                        size = 56.dp,
                    )
                }
                GaugeBar(
                    label = "Qualidade",
                    fraction = candidate.quality / 100f,
                    valueLabel = candidate.quality.toString(),
                )
                PrimaryButton(
                    "Contratar por $seasons temporada(s)",
                    enabled = !holder.isBusy,
                ) { onHire(candidate, seasons) }
            }
        }
        SecondaryButton("Fechar", onClick = onDismiss)
    }
}

@Composable
private fun RenewStaffDialogPm(
    name: String,
    currentWageEur: Long,
    onDismiss: () -> Unit,
    onSubmit: (Int, Long) -> Unit,
) {
    val tokens = LocalTokens.current
    var extraSeasons by remember { mutableStateOf(1) }
    var wageText by remember { mutableStateOf(currentWageEur.toString()) }
    WideDialog(title = "Renovar: $name", onDismiss = onDismiss) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Renovar") {
                onSubmit(
                    extraSeasons,
                    wageText.toLongOrNull() ?: currentWageEur,
                )
            }
            SecondaryButton("Cancelar", onClick = onDismiss)
        }
    }
}

// --------------------------------------------------------------- Treinador

private fun tenureEndPt(reason: TenureEndReason): String = when (reason) {
    TenureEndReason.ONGOING -> "atual"
    TenureEndReason.RESIGNED -> "pediu demissão"
    TenureEndReason.SACKED -> "demitido"
    TenureEndReason.CONTRACT_ENDED -> "fim de contrato"
    TenureEndReason.MUTUAL_AGREEMENT -> "acordo mútuo"
}

/**
 * Item 25 — destino Treinador (antes Carreira): avatar desenhado a
 * partir da seleção gravada, informações do treinador, dados de
 * carreira (reputação, retrospecto, passagens, temporadas, prêmios e
 * recordes), propostas de emprego pendentes e pedido de demissão,
 * tudo sobre comandos existentes.
 */
@Composable
fun CoachScreen(holder: AppHolder) {
    val context = holder.readContext()
        ?: return EmptyState("Sem carreira aberta.")
    val screen = remember(context.world) {
        ScreenReadModelBuilder.managerHistory(context)
    }
    val settings = remember(context.world, holder.slots) {
        ScreenReadModelBuilder.settings(context, holder.slots)
    }
    val tokens = LocalTokens.current
    var tab by remember { mutableStateOf(0) }
    var offerDecision by remember {
        mutableStateOf<Triple<String, String, Boolean>?>(null)
    }
    var resignOpen by remember { mutableStateOf(false) }
    val offers = screen.pendingOffers.valueOrNull().orEmpty()

    ScreenSection(screen.history, Modifier.fillMaxSize()) { history ->
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Painel de identidade dimensionado p/ os 348dp uteis:
            // avatar+nome+clube+reputacao em linha, aparencia em
            // grade de 2 colunas, demissao visivel sem rolagem.
            GlassSurface(
                modifier = Modifier.width(308.dp).fillMaxHeight(),
                contentPadding = 12.dp,
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val avatar = settings.selectedAvatar
                    // Copia local: currentClub e val publica do :core,
                    // smart cast sobre ela nao vale neste modulo.
                    val currentClub = history.currentClub
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (avatar != null) {
                            CoachAvatarCanvas(avatar, 116.dp)
                        } else {
                            InitialsAvatar(history.managerName, 116.dp)
                        }
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement =
                                Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                history.managerName,
                                style = PmType.blockTitle,
                                color = tokens.textPrimary
                                    .toComposeColor(),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(6.dp),
                            ) {
                                if (currentClub != null) {
                                    CrestSlot(
                                        name = currentClub.name
                                            ?: currentClub.shortName,
                                        primaryColor = clubPrimaryColor(
                                            holder, currentClub.clubId,
                                        ),
                                        size = 24.dp,
                                        modifier = Modifier,
                                    )
                                    Text(
                                        currentClub.name
                                            ?: "Clube atual",
                                        style = PmType.bodyStrong,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                        maxLines = 2,
                                        overflow =
                                            TextOverflow.Ellipsis,
                                    )
                                } else {
                                    PmPill(
                                        "sem clube no momento",
                                        PillTone.WARNING,
                                    )
                                }
                            }
                            Row(
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                RingGauge(
                                    fraction = history.reputation / 100f,
                                    centerLabel =
                                        history.reputation.toString(),
                                    size = 56.dp,
                                )
                                Text(
                                    "Reputação",
                                    style = PmType.bodyStrong,
                                    color = tokens.textPrimary
                                        .toComposeColor(),
                                )
                            }
                        }
                    }
                    if (history.totalMatches > 0) {
                        WinDrawLossBarPm(
                            wins = history.totalWins,
                            draws = history.totalDraws,
                            losses = history.totalLosses,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (avatar != null) {
                        Text(
                            "Aparência escolhida",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        val appearance = AvatarAxis.entries
                            .mapNotNull { axis ->
                                ManagerAvatarCatalog.find(
                                    axis, avatar.idFor(axis),
                                )?.let { option ->
                                    axis.displayName to
                                        option.displayName
                                }
                            }
                        appearance.chunked(2).forEach { pair ->
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(12.dp),
                            ) {
                                pair.forEach { (axisName, optionName) ->
                                    Text(
                                        "$axisName: $optionName",
                                        style = PmType.meta,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow =
                                            TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        Text(
                            "Carreira sem avatar gravado: iniciais do " +
                                "treinador, sem aparência inventada.",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                    }
                    if (currentClub != null) {
                        SecondaryButton(
                            "Pedir demissão",
                            enabled = !holder.isBusy,
                        ) { resignOpen = true }
                    }
                }
            }
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 10.dp,
                ) {
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp),
                    ) {
                    CoachStatCardPm(
                        label = "Jogos",
                        value = history.totalMatches.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    CoachStatCardPm(
                        label = "Vitórias",
                        value = history.totalWins.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    CoachStatCardPm(
                        label = "Empates",
                        value = history.totalDraws.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    CoachStatCardPm(
                        label = "Derrotas",
                        value = history.totalLosses.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    CoachStatCardPm(
                        label = "Aproveitamento",
                        value = if (history.totalMatches > 0) {
                            val percent = (
                                history.totalWins * 3 +
                                    history.totalDraws
                                ) * 100 /
                                (history.totalMatches * 3)
                            "$percent%"
                        } else {
                            "—"
                        },
                        modifier = Modifier.weight(1f),
                    )
                    CoachStatCardPm(
                        label = "Títulos",
                        value = history.titles.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    }
                }
                PmTabs(
                    labels = listOf(
                        "Passagens e temporadas",
                        "Propostas (${offers.size})",
                        "Prêmios e recordes",
                    ),
                    selectedIndex = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                when (tab) {
                    0 -> LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (history.tenures.isEmpty() &&
                            history.seasons.isEmpty()
                        ) {
                            item {
                                SceneEmptyPm(
                                    icon = Icons.Filled.Work,
                                    title = "Nenhuma passagem ainda",
                                    hint = "Passagens e temporadas " +
                                        "nascem dos clubes que você " +
                                        "treinar nesta carreira.",
                                )
                            }
                        }
                        items(
                            history.tenures,
                            key = {
                                it.club.clubId.value +
                                    it.startedDate.epochDay
                            },
                        ) { tenure ->
                            PmCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                    horizontalArrangement =
                                        Arrangement.spacedBy(10.dp),
                                ) {
                                    CrestSlot(
                                        name = tenure.clubName,
                                        primaryColor = clubPrimaryColor(
                                            holder, tenure.club.clubId,
                                        ),
                                        size = 32.dp,
                                        modifier = Modifier,
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            tenure.clubName,
                                            style = PmType.bodyStrong,
                                            color = tokens.textPrimary
                                                .toComposeColor(),
                                        )
                                        Text(
                                            PtBrFormat.date(
                                                tenure.startedDate,
                                            ) + " → " +
                                                (tenure.endedDate?.let {
                                                    PtBrFormat.date(it)
                                                } ?: "atual"),
                                            style = PmType.meta,
                                            color = tokens.textSecondary
                                                .toComposeColor(),
                                        )
                                    }
                                    PmPill(
                                        tenureEndPt(tenure.endReason),
                                        if (tenure.ongoing) {
                                            PillTone.SUCCESS
                                        } else {
                                            PillTone.NEUTRAL
                                        },
                                    )
                                }
                            }
                        }
                        items(
                            history.seasons,
                            key = {
                                it.clubName + it.seasonYear +
                                    it.competitionName
                            },
                        ) { season ->
                            PmCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${season.clubName} · " +
                                                "${season.seasonYear}",
                                            style = PmType.bodyStrong,
                                            color = tokens.textPrimary
                                                .toComposeColor(),
                                        )
                                        Text(
                                            season.competitionName +
                                                " · ${season.matches}J " +
                                                "${season.wins}V " +
                                                "${season.draws}E " +
                                                "${season.losses}D",
                                            style = PmType.meta,
                                            color = tokens.textSecondary
                                                .toComposeColor(),
                                        )
                                    }
                                    if (season.matches > 0) {
                                        WinDrawLossBarPm(
                                            wins = season.wins,
                                            draws = season.draws,
                                            losses = season.losses,
                                            modifier = Modifier
                                                .width(150.dp),
                                        )
                                    }
                                    season.finalPosition?.let { position ->
                                        PmPill(
                                            "${position}º" +
                                                (season.clubCount?.let {
                                                    " de $it"
                                                } ?: ""),
                                            PillTone.ACCENT,
                                        )
                                    }
                                    if (season.champion) {
                                        PmPill("campeão", PillTone.SUCCESS)
                                    }
                                    if (season.promoted) {
                                        PmPill("acesso", PillTone.SUCCESS)
                                    }
                                    if (season.relegated) {
                                        PmPill("rebaixado", PillTone.ERROR)
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        if (offers.isEmpty()) {
                            SceneEmptyPm(
                                icon = Icons.Filled.Handshake,
                                title = "Nenhuma proposta pendente",
                                hint = "Propostas chegam conforme " +
                                    "a reputação e as vagas dos clubes.",
                            )
                        } else {
                            LazyColumn(
                                Modifier.weight(1f),
                                verticalArrangement =
                                    Arrangement.spacedBy(6.dp),
                            ) {
                                items(offers, key = { it.offerId }) { offer ->
                                    PmCard(
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            verticalAlignment =
                                                Alignment.CenterVertically,
                                            horizontalArrangement =
                                                Arrangement.spacedBy(10.dp),
                                        ) {
                                            CrestSlot(
                                                name = offer.clubName,
                                                primaryColor =
                                                    clubPrimaryColor(
                                                        holder,
                                                        offer.club.clubId,
                                                    ),
                                                size = 40.dp,
                                                modifier = Modifier,
                                            )
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    offer.clubName,
                                                    style =
                                                        PmType.bodyStrong,
                                                    color = tokens
                                                        .textPrimary
                                                        .toComposeColor(),
                                                )
                                                Text(
                                                    "${offer.objectiveSummary}" +
                                                        " · " +
                                                        "${eur(offer.weeklySalaryEur)}/semana" +
                                                        " · ${offer.contractYears} ano(s)" +
                                                        " · proposta de " +
                                                        PtBrFormat.date(
                                                            offer.offeredDate,
                                                        ) +
                                                        " · expira em " +
                                                        PtBrFormat.date(
                                                            offer.expiresDate,
                                                        ) +
                                                        " (${offer.daysToExpiry} dia(s))",
                                                    style = PmType.meta,
                                                    color = tokens
                                                        .textSecondary
                                                        .toComposeColor(),
                                                )
                                            }
                                            if (offer.daysToExpiry <= 3) {
                                                PmPill(
                                                    "expira logo",
                                                    PillTone.ERROR,
                                                )
                                            }
                                        }
                                        DeadlineBarPm(
                                            daysRemaining =
                                                offer.daysToExpiry,
                                            totalDays =
                                                offer.expiresDate.epochDay -
                                                    offer.offeredDate
                                                        .epochDay,
                                            modifier = Modifier
                                                .fillMaxWidth(),
                                        )
                                        CostStackPm(
                                            segments = listOf(
                                                "Salários" to
                                                    offer.weeklySalaryEur *
                                                        52L *
                                                        offer.contractYears
                                                            .coerceAtLeast(1),
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth(),
                                        )
                                        Row(
                                            horizontalArrangement =
                                                Arrangement.spacedBy(8.dp),
                                        ) {
                                            PrimaryButton(
                                                "Aceitar proposta",
                                                enabled = !holder.isBusy,
                                            ) {
                                                offerDecision = Triple(
                                                    offer.offerId,
                                                    offer.clubName,
                                                    true,
                                                )
                                            }
                                            SecondaryButton(
                                                "Recusar",
                                                enabled = !holder.isBusy,
                                            ) {
                                                offerDecision = Triple(
                                                    offer.offerId,
                                                    offer.clubName,
                                                    false,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (history.awards.isEmpty() &&
                            history.records.isEmpty()
                        ) {
                            item {
                                SceneEmptyPm(
                                    icon = Icons.Filled.EmojiEvents,
                                    title = "Nenhum prêmio ou recorde",
                                    hint = "Eles nascem dos " +
                                        "resultados, não de lista " +
                                        "decorativa.",
                                )
                            }
                        }
                        items(history.awards) { award ->
                            PmCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp),
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector =
                                            Icons.Filled.EmojiEvents,
                                        contentDescription = null,
                                        tint = tokens.warning
                                            .toComposeColor(),
                                        modifier = Modifier.size(22.dp),
                                    )
                                    PmPill("Prêmio", PillTone.WARNING)
                                    Text(
                                        award,
                                        style = PmType.body,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                    )
                                }
                            }
                        }
                        items(history.records) { record ->
                            PmCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp),
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector =
                                            Icons.Filled.Leaderboard,
                                        contentDescription = null,
                                        tint = tokens.accent
                                            .toComposeColor(),
                                        modifier = Modifier.size(22.dp),
                                    )
                                    PmPill("Recorde", PillTone.ACCENT)
                                    Text(
                                        record,
                                        style = PmType.body,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                    )
                                }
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
                "Você assume o $clubName e a entrevista com o " +
                    "presidente fica pendente nas mensagens/objetivos."
            } else {
                "A proposta é recusada e registrada; o clube entra " +
                    "em espera antes de procurar de novo."
            },
            confirmLabel = if (accept) "Aceitar" else "Recusar",
            onConfirm = {
                offerDecision = null
                holder.careerCommand(
                    if (accept) {
                        "Aceitando a proposta…"
                    } else {
                        "Recusando…"
                    },
                ) { career, commandContext, _ ->
                    clubManagementOutcome(
                        ManagementEngine.respondJobOffer(
                            career, commandContext, offerId, accept,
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
    if (resignOpen) {
        DecisionDialog(
            title = "Pedir demissão?",
            body = "Você deixa o clube atual e fica sem clube até " +
                "aceitar uma proposta. A passagem é encerrada como " +
                "pedido de demissão e a reputação cai um pouco.",
            confirmLabel = "Pedir demissão",
            onConfirm = {
                resignOpen = false
                holder.careerCommand("Pedindo demissão…") {
                        career, commandContext, _ ->
                    clubManagementOutcome(
                        ManagementEngine.resignUser(
                            career, commandContext,
                        ),
                        "Você pediu demissão e está sem clube.",
                    )
                }
            },
            onDismiss = { resignOpen = false },
        )
    }
}

@Composable
private fun CoachStatCardPm(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value,
            style = PmType.bigNumber,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
        Text(
            label,
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Avatar do treinador desenhado em Canvas a partir da seleção gravada
 * (pele, cabelo e cor, barba, traje e cor, acessório) — mesma fonte de
 * verdade da criação; o canvas da criação é privado da frente de
 * abertura, então o desenho aqui é próprio, sobre o mesmo catálogo.
 */
@Composable
private fun CoachAvatarCanvas(
    selection: ManagerAvatarSelection,
    size: Dp,
) {
    val tokens = LocalTokens.current
    fun catalogColor(axis: AvatarAxis, fallback: Color): Color =
        ManagerAvatarCatalog.find(axis, selection.idFor(axis))?.color
            ?.toComposeColor() ?: fallback
    val skin = catalogColor(AvatarAxis.SKIN_TONE, Color(0xFFF1C27D))
    val hair = catalogColor(AvatarAxis.HAIR_COLOR, Color(0xFF4E2F1D))
    val outfit = catalogColor(
        AvatarAxis.OUTFIT_COLOR, Color(0xFF1E293B),
    )
    val accent = tokens.accent.toComposeColor()
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.16f))
            .background(
                Brush.radialGradient(
                    listOf(
                        tokens.surfaceElevated.toComposeColor(),
                        tokens.background.toComposeColor(),
                    ),
                ),
            )
            .border(
                width = 2.dp,
                brush = Brush.linearGradient(
                    listOf(accent, accent.copy(alpha = 0.35f)),
                ),
                shape = RoundedCornerShape(size * 0.16f),
            )
            .semantics {
                contentDescription = "Avatar do treinador"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.20f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.5f, h * 0.4f),
                    radius = w * 0.45f,
                ),
                radius = w * 0.45f,
                center = Offset(w * 0.5f, h * 0.4f),
            )
            // Tronco com o traje escolhido.
            val torsoTop = h * 0.62f
            drawPath(
                path = Path().apply {
                    moveTo(w * 0.12f, h)
                    lineTo(w * 0.18f, torsoTop + h * 0.06f)
                    cubicTo(
                        w * 0.26f, torsoTop,
                        w * 0.74f, torsoTop,
                        w * 0.82f, torsoTop + h * 0.06f,
                    )
                    lineTo(w * 0.88f, h)
                    close()
                },
                color = outfit,
            )
            when {
                selection.outfitId.contains("suit") -> {
                    drawPath(
                        path = Path().apply {
                            moveTo(w * 0.42f, torsoTop)
                            lineTo(w * 0.58f, torsoTop)
                            lineTo(w * 0.50f, h * 0.84f)
                            close()
                        },
                        color = Color.White.copy(alpha = 0.92f),
                    )
                    drawPath(
                        path = Path().apply {
                            moveTo(w * 0.47f, torsoTop + h * 0.02f)
                            lineTo(w * 0.53f, torsoTop + h * 0.02f)
                            lineTo(w * 0.50f, h * 0.80f)
                            close()
                        },
                        color = accent,
                    )
                }
                selection.outfitId.contains("tracksuit") ||
                    selection.outfitId.contains("training") -> {
                    drawLine(
                        accent,
                        Offset(w * 0.50f, torsoTop),
                        Offset(w * 0.50f, h),
                        strokeWidth = w * 0.03f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        accent.copy(alpha = 0.7f),
                        Offset(w * 0.20f, torsoTop + h * 0.08f),
                        Offset(w * 0.16f, h),
                        strokeWidth = w * 0.025f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        accent.copy(alpha = 0.7f),
                        Offset(w * 0.80f, torsoTop + h * 0.08f),
                        Offset(w * 0.84f, h),
                        strokeWidth = w * 0.025f,
                        cap = StrokeCap.Round,
                    )
                }
                else -> {
                    drawArc(
                        color = accent.copy(alpha = 0.85f),
                        startAngle = 20f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(w * 0.38f, torsoTop - h * 0.04f),
                        size = Size(w * 0.24f, h * 0.12f),
                        style = Stroke(
                            width = w * 0.03f,
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            }
            // Pescoço e cabeça.
            drawRect(
                color = skin.copy(alpha = 0.92f),
                topLeft = Offset(w * 0.42f, h * 0.50f),
                size = Size(w * 0.16f, h * 0.14f),
            )
            val headCenter = Offset(w * 0.5f, h * 0.40f)
            val rx = w * 0.21f
            val ry = h * 0.24f
            drawOval(
                color = skin,
                topLeft = Offset(headCenter.x - rx, headCenter.y - ry),
                size = Size(rx * 2f, ry * 2f),
            )
            val ear = w * 0.05f
            drawCircle(skin, ear, Offset(headCenter.x - rx, headCenter.y))
            drawCircle(skin, ear, Offset(headCenter.x + rx, headCenter.y))
            // Barba (antes da boca, para a boca ficar por cima).
            val facial = selection.facialHairId
            if (!facial.contains("none") && !facial.contains("clean")) {
                val beardAlpha = if (facial.contains("stubble")) {
                    0.35f
                } else {
                    0.9f
                }
                val beardBottom = if (facial.contains("long")) {
                    ry * 1.25f
                } else {
                    ry * 1.02f
                }
                drawArc(
                    color = hair.copy(alpha = beardAlpha),
                    startAngle = 15f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(
                        headCenter.x - rx * 0.92f,
                        headCenter.y - ry * 0.55f,
                    ),
                    size = Size(rx * 1.84f, beardBottom * 1.55f),
                    style = Stroke(
                        width = w * 0.075f,
                        cap = StrokeCap.Round,
                    ),
                )
                if (facial.contains("mustache") ||
                    facial.contains("beard") ||
                    facial.contains("goatee")
                ) {
                    drawLine(
                        hair.copy(alpha = beardAlpha),
                        Offset(
                            headCenter.x - w * 0.055f,
                            headCenter.y + ry * 0.34f,
                        ),
                        Offset(
                            headCenter.x + w * 0.055f,
                            headCenter.y + ry * 0.34f,
                        ),
                        strokeWidth = w * 0.028f,
                        cap = StrokeCap.Round,
                    )
                }
            }
            // Sobrancelhas, olhos, nariz e boca.
            val eyeY = headCenter.y - ry * 0.08f
            val eyeSpacing = rx * 0.46f
            val browY = eyeY - h * 0.035f
            drawLine(
                hair,
                Offset(headCenter.x - eyeSpacing - w * 0.045f, browY),
                Offset(headCenter.x - eyeSpacing + w * 0.045f, browY),
                strokeWidth = w * 0.02f,
                cap = StrokeCap.Round,
            )
            drawLine(
                hair,
                Offset(headCenter.x + eyeSpacing - w * 0.045f, browY),
                Offset(headCenter.x + eyeSpacing + w * 0.045f, browY),
                strokeWidth = w * 0.02f,
                cap = StrokeCap.Round,
            )
            val eyeColor = Color(0xFF1E293B)
            drawCircle(
                eyeColor, w * 0.022f,
                Offset(headCenter.x - eyeSpacing, eyeY),
            )
            drawCircle(
                eyeColor, w * 0.022f,
                Offset(headCenter.x + eyeSpacing, eyeY),
            )
            drawLine(
                skin.copy(
                    red = skin.red * 0.82f,
                    green = skin.green * 0.82f,
                    blue = skin.blue * 0.82f,
                ),
                Offset(headCenter.x, eyeY + h * 0.02f),
                Offset(headCenter.x - w * 0.012f, headCenter.y + ry * 0.18f),
                strokeWidth = w * 0.016f,
                cap = StrokeCap.Round,
            )
            drawLine(
                Color(0xFF7F1D1D).copy(alpha = 0.65f),
                Offset(headCenter.x - w * 0.04f, headCenter.y + ry * 0.44f),
                Offset(headCenter.x + w * 0.04f, headCenter.y + ry * 0.44f),
                strokeWidth = w * 0.014f,
                cap = StrokeCap.Round,
            )
            // Cabelo por estilo escolhido.
            val hairStyle = selection.hairStyleId
            when {
                hairStyle.contains("calvo") || hairStyle.contains("bald") ->
                    Unit
                hairStyle.contains("comprido") -> {
                    drawArc(
                        color = hair,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(
                            headCenter.x - rx * 1.08f,
                            headCenter.y - ry * 1.12f,
                        ),
                        size = Size(rx * 2.16f, ry * 1.7f),
                    )
                    drawRect(
                        color = hair,
                        topLeft = Offset(
                            headCenter.x - rx * 1.08f,
                            headCenter.y - ry * 0.3f,
                        ),
                        size = Size(w * 0.07f, h * 0.30f),
                    )
                    drawRect(
                        color = hair,
                        topLeft = Offset(
                            headCenter.x + rx * 1.08f - w * 0.07f,
                            headCenter.y - ry * 0.3f,
                        ),
                        size = Size(w * 0.07f, h * 0.30f),
                    )
                }
                hairStyle.contains("mohawk") -> {
                    drawPath(
                        path = Path().apply {
                            moveTo(headCenter.x - w * 0.05f, headCenter.y - ry * 0.55f)
                            cubicTo(
                                headCenter.x - w * 0.06f,
                                headCenter.y - ry * 1.45f,
                                headCenter.x + w * 0.06f,
                                headCenter.y - ry * 1.45f,
                                headCenter.x + w * 0.05f,
                                headCenter.y - ry * 0.55f,
                            )
                            close()
                        },
                        color = hair,
                    )
                }
                hairStyle.contains("ondulado") -> {
                    for (i in -3..3) {
                        drawCircle(
                            hair,
                            w * 0.075f,
                            Offset(
                                headCenter.x + i * w * 0.062f,
                                headCenter.y - ry * 0.92f +
                                    kotlin.math.abs(i) * h * 0.018f,
                            ),
                        )
                    }
                }
                hairStyle.contains("raspado") ||
                    hairStyle.contains("curto") -> {
                    drawArc(
                        color = hair.copy(alpha = 0.92f),
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(
                            headCenter.x - rx * 1.02f,
                            headCenter.y - ry * 1.08f,
                        ),
                        size = Size(rx * 2.04f, ry * 1.25f),
                    )
                }
                else -> {
                    drawArc(
                        color = hair,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(
                            headCenter.x - rx * 1.05f,
                            headCenter.y - ry * 1.15f,
                        ),
                        size = Size(rx * 2.1f, ry * 1.45f),
                    )
                }
            }
            // Acessório.
            val accessory = selection.accessoryId
            when {
                accessory.contains("glasses") ||
                    accessory.contains("sunglasses") -> {
                    val lens = if (accessory.contains("sun")) {
                        Color(0xFF111827).copy(alpha = 0.9f)
                    } else {
                        Color.Transparent
                    }
                    listOf(-1f, 1f).forEach { side ->
                        val cx = headCenter.x + side * eyeSpacing
                        drawCircle(
                            color = lens,
                            radius = w * 0.062f,
                            center = Offset(cx, eyeY),
                        )
                        drawCircle(
                            color = eyeColor,
                            radius = w * 0.062f,
                            center = Offset(cx, eyeY),
                            style = Stroke(width = w * 0.014f),
                        )
                    }
                    drawLine(
                        eyeColor,
                        Offset(headCenter.x - eyeSpacing, eyeY),
                        Offset(headCenter.x + eyeSpacing, eyeY),
                        strokeWidth = w * 0.012f,
                    )
                }
                accessory.contains("cap") ||
                    accessory.contains("hat") -> {
                    drawArc(
                        color = outfit,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(
                            headCenter.x - rx * 1.12f,
                            headCenter.y - ry * 1.22f,
                        ),
                        size = Size(rx * 2.24f, ry * 1.35f),
                    )
                    drawRect(
                        color = outfit,
                        topLeft = Offset(
                            headCenter.x - rx * 1.3f,
                            headCenter.y - ry * 0.62f,
                        ),
                        size = Size(rx * 2.6f, h * 0.035f),
                    )
                }
                accessory.contains("headset") ||
                    accessory.contains("earpiece") -> {
                    drawArc(
                        color = eyeColor,
                        startAngle = 200f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(
                            headCenter.x - rx * 1.18f,
                            headCenter.y - ry * 1.18f,
                        ),
                        size = Size(rx * 2.36f, ry * 2.1f),
                        style = Stroke(width = w * 0.02f),
                    )
                    drawCircle(
                        eyeColor,
                        w * 0.04f,
                        Offset(headCenter.x + rx * 1.05f, eyeY + h * 0.03f),
                    )
                }
                else -> Unit
            }
        }
    }
}
