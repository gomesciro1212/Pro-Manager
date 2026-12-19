package com.kaiser.promanager.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor
import kotlin.math.abs

/**
 * Componentes de equipe reaproveitados do Pro Soccer (elenco: selo OVR,
 * chip de posição por setor, face) e do antigo (campo de formação),
 * redesenhados sobre os tokens do remaster. O card de jogador do campo
 * segue a referência EA FC 27 que o Kaiser enviou: miniface gerada,
 * posição, overall em losango, barra de condição e nome — o mesmo
 * componente serve titulares, reservas e fora da lista.
 */

/** Cor do setor tático, sempre de token do tema (nunca cor literal). */
@Composable
fun sectorColor(position: Position): Color {
    val tokens = LocalTokens.current
    return when (position.line) {
        PositionLine.GOALKEEPER -> tokens.warning.toComposeColor()
        PositionLine.DEFENCE -> tokens.accent.toComposeColor()
        PositionLine.MIDFIELD -> tokens.success.toComposeColor()
        PositionLine.ATTACK -> tokens.error.toComposeColor()
    }
}

/** Cor semântica de um valor 0..100 (condição/forma/moral). */
@Composable
fun valueColor(value: Int): Color {
    val tokens = LocalTokens.current
    return when {
        value < 40 -> tokens.error.toComposeColor()
        value < 65 -> tokens.warning.toComposeColor()
        else -> tokens.success.toComposeColor()
    }
}

// Paletas da miniface gerada: identidade do rosto fictício, determinística
// pelo nome (mesmo jogador, mesmo rosto em toda tela). Não é asset real.
private val SKIN_TONES = listOf(
    Color(0xFFF1C27D), Color(0xFFE0AC69), Color(0xFFC68642),
    Color(0xFF8D5524), Color(0xFFFFDBAC), Color(0xFF6B4423),
)
private val HAIR_TONES = listOf(
    Color(0xFF1B1B1B), Color(0xFF3B2A20), Color(0xFF6B4A2B),
    Color(0xFFB07D3C), Color(0xFF8A8A8A), Color(0xFF2E2E2E),
)
private val SHIRT_TONES = listOf(
    Color(0xFF31567A), Color(0xFF7A3131), Color(0xFF2F6B4F),
    Color(0xFF5B4A7A), Color(0xFF8A6D2F), Color(0xFF37474F),
)

/**
 * Miniface gerada vetorial (rosto + cabelo + camisa desenhados em Canvas,
 * variação determinística pelo nome). Substitui o círculo de iniciais nas
 * telas de equipe até o transporte das minifaces reais; nunca é rosto de
 * outro jogador.
 */
@Composable
fun GeneratedMiniface(name: String, size: Dp, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    val seed = abs(name.hashCode())
    val skin = SKIN_TONES[seed % SKIN_TONES.size]
    val hair = HAIR_TONES[(seed / 7) % HAIR_TONES.size]
    val shirt = SHIRT_TONES[(seed / 13) % SHIRT_TONES.size]
    val bald = seed % 11 == 0
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(tokens.surfaceElevated.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), CircleShape)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            // Camisa (ombros) na base do círculo.
            drawRect(
                color = shirt,
                topLeft = Offset(w * 0.14f, h * 0.78f),
                size = Size(w * 0.72f, h * 0.30f),
            )
            // Pescoço e rosto.
            drawRect(
                color = skin,
                topLeft = Offset(w * 0.43f, h * 0.62f),
                size = Size(w * 0.14f, h * 0.20f),
            )
            drawOval(
                color = skin,
                topLeft = Offset(w * 0.28f, h * 0.14f),
                size = Size(w * 0.44f, h * 0.56f),
            )
            // Cabelo: arco sobre o topo da cabeça.
            if (!bald) {
                drawArc(
                    color = hair,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(w * 0.27f, h * 0.10f),
                    size = Size(w * 0.46f, h * 0.34f),
                )
            }
            // Olhos.
            val eyeY = h * 0.42f
            drawCircle(Color(0xFF222222), w * 0.028f, Offset(w * 0.41f, eyeY))
            drawCircle(Color(0xFF222222), w * 0.028f, Offset(w * 0.59f, eyeY))
            // Boca.
            drawLine(
                color = Color(0xFF7A4A3A),
                start = Offset(w * 0.44f, h * 0.58f),
                end = Offset(w * 0.56f, h * 0.58f),
                strokeWidth = w * 0.02f,
            )
        }
    }
}

/** Chip de posição colorido por setor (componente do Pro Soccer). */
@Composable
fun PositionChipPm(position: Position, modifier: Modifier = Modifier) {
    val tone = sectorColor(position)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tone.copy(alpha = 0.18f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = position.labelPt,
            style = PmType.meta,
            color = tone,
            maxLines = 1,
        )
    }
}

/** Selo de overall do Pro Soccer: número grande sobre cor da faixa. */
@Composable
fun OvrSealPm(overall: Int, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    val bg = valueColor((overall - 40).coerceIn(0, 100))
    Column(
        modifier = modifier
            .width(52.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = overall.toString(),
            style = PmType.blockTitle,
            color = tokens.background.toComposeColor(),
            maxLines = 1,
        )
        Text(
            text = "OVR",
            style = PmType.meta,
            color = tokens.background.toComposeColor(),
            maxLines = 1,
        )
    }
}

/** Barra fina de condição 0..100 com cor semântica. */
@Composable
fun ConditionBar(condition: Int, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    val fraction = (condition.coerceIn(0, 100)) / 100f
    Box(
        modifier = modifier
            .height(5.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(tokens.surfaceElevated.toComposeColor())
            .semantics { contentDescription = "condição $condition" },
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(valueColor(condition)),
        )
    }
}

/** Overall em losango (referência EA FC 27 do Kaiser). */
@Composable
fun OvrDiamond(overall: Int, size: Dp = 34.dp, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size * 0.72f)
                .rotate(45f)
                .clip(RoundedCornerShape(5.dp))
                .background(tokens.accent.toComposeColor())
                .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(5.dp)),
        )
        Text(
            text = overall.toString(),
            style = PmType.bodyStrong,
            color = tokens.textOnAccent.toComposeColor(),
            maxLines = 1,
        )
    }
}

/**
 * Card de jogador da referência EA FC 27: miniface gerada, posição,
 * overall em losango, barra de condição e nome. Mesmo componente no
 * campo (titulares), na grade de reservas e na de fora da lista.
 * [badge] é o marcador opcional (C de capitão, cobrança, indisponível).
 */
@Composable
fun PitchPlayerCard(
    name: String,
    position: Position,
    overall: Int,
    condition: Int,
    selected: Boolean,
    badge: String? = null,
    unavailable: Boolean = false,
    compact: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val borderColor = when {
        selected -> tokens.accent.toComposeColor()
        unavailable -> tokens.error.toComposeColor()
        else -> tokens.border.toComposeColor()
    }
    Column(
        modifier = modifier
            .width(if (compact) 84.dp else 92.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) {
                    tokens.surfaceElevated.toComposeColor()
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .border(if (selected) 2.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .semantics {
                contentDescription = "$name, ${position.labelPt}, " +
                    "overall $overall, condição $condition" +
                    (badge?.let { ", $it" } ?: "")
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GeneratedMiniface(name, if (compact) 34.dp else 40.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                OvrDiamond(overall, size = if (compact) 30.dp else 34.dp)
                Text(
                    text = position.labelPt,
                    style = PmType.meta,
                    color = sectorColor(position),
                    maxLines = 1,
                )
            }
        }
        ConditionBar(condition, Modifier.fillMaxWidth())
        Text(
            text = name,
            style = PmType.meta,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (badge != null) {
            Text(
                text = badge,
                style = PmType.meta,
                color = if (unavailable) {
                    tokens.error.toComposeColor()
                } else {
                    tokens.accent.toComposeColor()
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Campo em perspectiva (trapézio com faixas de gramado e marcações),
 * desenhado em Canvas sobre os tokens de gramado do tema. Os cards dos
 * titulares são posicionados por frações (x, y) dentro dele pelo chamador
 * via [content] com BoxWithConstraints.
 */
@Composable
fun PerspectivePitch(
    modifier: Modifier = Modifier,
    content: @Composable (widthDp: Float, heightDp: Float) -> Unit,
) {
    val tokens = LocalTokens.current
    val pitch = tokens.pitch.toComposeColor()
    val line = tokens.pitchLine.toComposeColor()
    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(14.dp)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Trapézio em perspectiva: topo mais estreito que a base.
            val inset = w * 0.10f
            val field = Path().apply {
                moveTo(inset, 0f)
                lineTo(w - inset, 0f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(field, pitch)
            // Faixas horizontais alternadas (profundidade).
            val stripes = 6
            for (i in 0 until stripes) {
                if (i % 2 == 0) continue
                val y0 = h * i / stripes
                val y1 = h * (i + 1) / stripes
                val left0 = inset * (1f - y0 / h)
                val left1 = inset * (1f - y1 / h)
                val stripe = Path().apply {
                    moveTo(left0, y0)
                    lineTo(w - left0, y0)
                    lineTo(w - left1, y1)
                    lineTo(left1, y1)
                    close()
                }
                drawPath(stripe, Color.White.copy(alpha = 0.05f))
            }
            val stroke = Stroke(width = 2f)
            drawPath(field, line.copy(alpha = 0.7f), style = stroke)
            // Linha de meio-campo e círculo central achatado (perspectiva).
            drawLine(
                line.copy(alpha = 0.7f),
                Offset(inset / 2f, h / 2f),
                Offset(w - inset / 2f, h / 2f),
                strokeWidth = 2f,
            )
            drawOval(
                color = line.copy(alpha = 0.7f),
                topLeft = Offset(w * 0.38f, h * 0.42f),
                size = Size(w * 0.24f, h * 0.16f),
                style = stroke,
            )
            // Áreas: topo (ataque) menor, base (defesa) maior.
            drawRect(
                color = line.copy(alpha = 0.7f),
                topLeft = Offset(w * 0.34f, 0f),
                size = Size(w * 0.32f, h * 0.13f),
                style = stroke,
            )
            drawRect(
                color = line.copy(alpha = 0.7f),
                topLeft = Offset(w * 0.28f, h * 0.84f),
                size = Size(w * 0.44f, h * 0.16f),
                style = stroke,
            )
        }
        content(maxWidth.value, maxHeight.value)
    }
}

/**
 * Posição (x, y) em frações do campo para cada vaga da formação, na ordem
 * de `Formation.slots`: goleiro embaixo, ataque em cima, com a largura
 * comprimida no topo pela perspectiva. Vagas repetidas (dois ZAG, dois CA)
 * se espalham na horizontal.
 */
fun pitchSlotFractions(slots: List<Position>): List<Pair<Float, Float>> {
    val byLine = slots.withIndex().groupBy { it.value.line }
    val result = MutableList(slots.size) { 0.5f to 0.5f }
    for ((line, entries) in byLine) {
        val y = when (line) {
            PositionLine.GOALKEEPER -> 0.86f
            PositionLine.DEFENCE -> 0.66f
            PositionLine.MIDFIELD -> 0.42f
            PositionLine.ATTACK -> 0.16f
        }
        // Ordena esquerda->direita pela lateralidade da posição.
        val ordered = entries.sortedBy { lateralRank(it.value) }
        val spread = when (line) {
            PositionLine.GOALKEEPER -> 0.0f
            PositionLine.DEFENCE -> 0.72f
            PositionLine.MIDFIELD -> 0.66f
            PositionLine.ATTACK -> 0.52f
        }
        ordered.forEachIndexed { index, entry ->
            val x = if (ordered.size == 1) {
                0.5f
            } else {
                0.5f - spread / 2f + spread * index / (ordered.size - 1)
            }
            // Laterais/meias de lado sobem um pouco; volantes descem.
            val yOffset = when (entry.value) {
                Position.RWB, Position.LWB -> -0.07f
                Position.RM, Position.LM -> -0.05f
                Position.DM -> 0.07f
                Position.AM, Position.CF -> 0.06f
                else -> 0f
            }
            result[entry.index] = x to (y + yOffset).coerceIn(0.06f, 0.92f)
        }
    }
    return result
}

private fun lateralRank(position: Position): Int = when (position) {
    Position.LB, Position.LWB, Position.LM, Position.LW -> 0
    Position.CB, Position.DM, Position.CM, Position.AM, Position.CF,
    Position.ST, Position.GK -> 1
    Position.RB, Position.RWB, Position.RM, Position.RW -> 2
}

/** Linha de métrica com barra (treino/perfil): rótulo, barra, valor. */
@Composable
fun MetricBarRow(
    label: String,
    value: Int,
    maxValue: Int = 100,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(150.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(
                        (value.toFloat() / maxValue.coerceAtLeast(1))
                            .coerceIn(0f, 1f),
                    )
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(valueColor(value * 100 / maxValue.coerceAtLeast(1))),
            )
        }
        Text(
            text = value.toString(),
            style = PmType.tableNumber,
            color = tokens.textPrimary.toComposeColor(),
            modifier = Modifier.width(36.dp),
            textAlign = TextAlign.End,
        )
    }
}
