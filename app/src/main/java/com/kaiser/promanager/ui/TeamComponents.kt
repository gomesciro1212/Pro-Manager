package com.kaiser.promanager.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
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
// Nível de desenho adaptado do `PlayerMiniface` procedural do Pro Manager
// antigo (cabeça esculpida, olhos com íris, 10 cortes, 5 barbas, uniforme),
// sem o ClubKitRegistry/appearance registry dele, que não existem aqui:
// os traços saem de um gerador determinístico semeado pelo nome.
// Repetição = peso: tons médios dominam, extremos são minoria.
private val SKIN_TONES = listOf(
    Color(0xFFFFDBAC), Color(0xFFF1C27D), Color(0xFFF1C27D),
    Color(0xFFE8B88A), Color(0xFFE8B88A), Color(0xFFE0AC69),
    Color(0xFFE0AC69), Color(0xFFC68642), Color(0xFFC68642),
    Color(0xFFA0662C), Color(0xFF8D5524), Color(0xFF6B4423),
    Color(0xFF4A2E18),
)
// Repetição = peso: preto/castanho dominam; loiro, ruivo, grisalho e
// platinado são raros, como num elenco real.
private val HAIR_TONES = listOf(
    Color(0xFF14100E), Color(0xFF14100E), Color(0xFF241A12),
    Color(0xFF3B2A20), Color(0xFF3B2A20), Color(0xFF4E3421),
    Color(0xFF6B4A2B), Color(0xFF8A5A2B), Color(0xFFB07D3C),
    Color(0xFFD9B36C), Color(0xFFA64B1F), Color(0xFF9A9A9A),
    Color(0xFFD8D8D8),
)
private val IRIS_TONES = listOf(
    Color(0xFF3B2416), Color(0xFF3B2416), Color(0xFF5A3A1E),
    Color(0xFF2E4A2E), Color(0xFF2E4A6B), Color(0xFF4A4A4A),
)
private val SHIRT_TONES = listOf(
    Color(0xFF31567A), Color(0xFF7A3131), Color(0xFF2F6B4F),
    Color(0xFF5B4A7A), Color(0xFF8A6D2F), Color(0xFF37474F),
    Color(0xFF8C1D40), Color(0xFF14532D),
)

/** Escurece (fator < 1) ou clareia (fator > 1) mantendo o matiz. */
private fun Color.shade(factor: Float): Color = Color(
    red = (red * factor).coerceIn(0f, 1f),
    green = (green * factor).coerceIn(0f, 1f),
    blue = (blue * factor).coerceIn(0f, 1f),
    alpha = alpha,
)

/**
 * Gerador determinístico (splitmix64) semeado pelo nome normalizado.
 * Cada traço consome um sorteio próprio, então pele, cabelo, barba etc.
 * não ficam correlacionados como ficavam com divisões do mesmo hash.
 * Mesmo nome = mesma sequência = mesmo rosto, em qualquer tela/sessão.
 */
private class FaceSeed(name: String) {
    private var state: Long = run {
        // FNV-1a 64 sobre o nome: estável entre versões do app/Kotlin,
        // ao contrário de hashCode(), cuja estabilidade não é contrato.
        var hash = -3750763034362895579L // offset basis FNV-1a 64
        for (ch in name.trim().lowercase()) {
            hash = hash xor ch.code.toLong()
            hash *= 1099511628211L // primo FNV
        }
        hash
    }

    fun nextInt(bound: Int): Int {
        state += -7046029254386353131L // incremento splitmix64 (golden gamma)
        var z = state
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        z = z xor (z ushr 31)
        return ((z ushr 1) % bound).toInt()
    }

    /** Fração determinística em [min, max], p/ variar proporções do rosto. */
    fun nextFloat(min: Float, max: Float): Float =
        min + (max - min) * (nextInt(1000) / 1000f)
}

/**
 * Miniface gerada vetorial rica (cabeça e ombros desenhados em Canvas,
 * variação determinística pelo nome): tom de pele com sombra/luz, 10
 * cortes de cabelo, sobrancelhas, olhos com íris e brilho, nariz, boca,
 * barba opcional e uniforme. Substitui o círculo de iniciais até o
 * transporte das minifaces reais; nunca é rosto de outro jogador.
 *
 * [clubColor] opcional: quando a tela conhece a cor do clube, o uniforme
 * sai nela (com detalhe contrastante); sem ela, a cor sai da semente.
 * Legível a 34 dp (traços grossos proporcionais) e detalhada a 72 dp+.
 */
@Composable
fun GeneratedMiniface(
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    clubColor: Color? = null,
) {
    val tokens = LocalTokens.current
    val accent = tokens.accent.toComposeColor()
    // Traços sorteados uma vez por nome (fora do Canvas: recomposição
    // não muda o rosto, e o desenho só lê valores prontos).
    val seed = FaceSeed(name)
    val skinIndex = seed.nextInt(SKIN_TONES.size)
    val skin = SKIN_TONES[skinIndex]
    val hairIndex = seed.nextInt(HAIR_TONES.size)
    // Plausibilidade: pele escura não sorteia loiro/ruivo/platinado
    // (índices 9, 10 e 12 da paleta) — cai p/ castanho escuro.
    val hair = if (skinIndex >= 9 && hairIndex in listOf(9, 10, 12)) {
        HAIR_TONES[3]
    } else {
        HAIR_TONES[hairIndex]
    }
    val iris = IRIS_TONES[seed.nextInt(IRIS_TONES.size)]
    // Sorteio consumido sempre: passar ou não clubColor não pode mudar
    // os traços seguintes (corte/barba) do mesmo jogador.
    val seededShirt = SHIRT_TONES[seed.nextInt(SHIRT_TONES.size)]
    val shirt = clubColor ?: seededShirt
    // Detalhe do uniforme: branco em camisa escura, escuro em camisa clara.
    val shirtDetail = if (shirt.luminance() > 0.55f) {
        Color(0xFF1E293B)
    } else {
        Color(0xFFF8FAFC)
    }
    val kitPattern = seed.nextInt(5) // liso, faixa central, laterais, faixa, diagonal
    // Corte ponderado: careca e volume são minoria, como num elenco.
    val hairStyle = when (seed.nextInt(100)) {
        in 0..7 -> 0 // careca
        in 8..19 -> 1 // raspado/buzz
        in 20..37 -> 2 // fade texturizado
        in 38..51 -> 3 // repartido lateral
        in 52..63 -> 4 // topete/quiff
        in 64..75 -> 5 // cacheado curto
        in 76..82 -> 6 // cacheado volumoso
        in 83..89 -> 7 // longo (laterais até o ombro)
        in 90..94 -> 8 // tranças/dreads
        else -> 9 // coque/mohawk
    }
    // Barba ponderada: maioria limpa ou rala.
    val facialHair = when (seed.nextInt(100)) {
        in 0..44 -> 0 // limpa
        in 45..64 -> 1 // rala
        in 65..82 -> 2 // cheia aparada
        in 83..91 -> 3 // cavanhaque + bigode
        else -> 4 // só bigode
    }
    // Proporções individuais: nenhum rosto é clone do outro.
    val jawWidth = seed.nextFloat(0.90f, 1.06f)
    val eyeSpacingFactor = seed.nextFloat(0.42f, 0.50f)
    val mouthWidth = seed.nextFloat(0.075f, 0.105f)
    val browThickness = seed.nextFloat(0.022f, 0.034f)
    val noseWidth = seed.nextFloat(0.035f, 0.055f)

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(
                        tokens.surfaceElevated.toComposeColor(),
                        tokens.background.toComposeColor(),
                    ),
                ),
            )
            .border(1.dp, tokens.border.toComposeColor(), CircleShape)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val skinShadow = skin.shade(0.78f)
            val skinHighlight = skin.shade(1.14f)
            val hairShadow = hair.shade(0.72f)
            val hairHighlight = hair.shade(1.45f)

            // Halo de estúdio atrás da cabeça (profundidade do antigo).
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.5f, h * 0.38f),
                    radius = w * 0.48f,
                ),
                radius = w * 0.48f,
                center = Offset(w * 0.5f, h * 0.38f),
            )

            // Ombros/uniforme: trapézio atlético até a base do círculo.
            val torsoTop = h * 0.74f
            val torso = Path().apply {
                moveTo(w * 0.06f, h)
                lineTo(w * 0.14f, torsoTop + h * 0.05f)
                cubicTo(
                    w * 0.24f, torsoTop - h * 0.02f,
                    w * 0.76f, torsoTop - h * 0.02f,
                    w * 0.86f, torsoTop + h * 0.05f,
                )
                lineTo(w * 0.94f, h)
                close()
            }
            drawPath(torso, shirt)
            // Padrão do uniforme, recortado pelo próprio tronco via
            // desenho contido (faixas param antes das bordas do círculo).
            when (kitPattern) {
                1 -> drawRect( // faixa vertical central
                    color = shirtDetail.copy(alpha = 0.85f),
                    topLeft = Offset(w * 0.44f, torsoTop),
                    size = Size(w * 0.12f, h - torsoTop),
                )
                2 -> { // faixas laterais
                    drawLine(
                        shirtDetail.copy(alpha = 0.8f),
                        Offset(w * 0.22f, torsoTop + h * 0.03f),
                        Offset(w * 0.17f, h),
                        strokeWidth = w * 0.045f,
                    )
                    drawLine(
                        shirtDetail.copy(alpha = 0.8f),
                        Offset(w * 0.78f, torsoTop + h * 0.03f),
                        Offset(w * 0.83f, h),
                        strokeWidth = w * 0.045f,
                    )
                }
                3 -> drawRect( // faixa horizontal no peito
                    color = shirtDetail.copy(alpha = 0.85f),
                    topLeft = Offset(w * 0.10f, h * 0.86f),
                    size = Size(w * 0.80f, h * 0.07f),
                )
                4 -> drawLine( // faixa diagonal (sash)
                    shirtDetail.copy(alpha = 0.8f),
                    Offset(w * 0.25f, torsoTop + h * 0.045f),
                    Offset(w * 0.75f, h),
                    strokeWidth = w * 0.09f,
                )
                else -> Unit // liso
            }
            // Gola em V com acabamento.
            drawPath(
                path = Path().apply {
                    moveTo(w * 0.41f, torsoTop - h * 0.01f)
                    lineTo(w * 0.59f, torsoTop - h * 0.01f)
                    lineTo(w * 0.50f, torsoTop + h * 0.10f)
                    close()
                },
                color = skinShadow,
            )
            drawLine(
                shirtDetail,
                Offset(w * 0.41f, torsoTop - h * 0.01f),
                Offset(w * 0.50f, torsoTop + h * 0.10f),
                strokeWidth = w * 0.022f,
                cap = StrokeCap.Round,
            )
            drawLine(
                shirtDetail,
                Offset(w * 0.59f, torsoTop - h * 0.01f),
                Offset(w * 0.50f, torsoTop + h * 0.10f),
                strokeWidth = w * 0.022f,
                cap = StrokeCap.Round,
            )

            // Pescoço com sombra sob o queixo.
            drawPath(
                path = Path().apply {
                    moveTo(w * 0.42f, h * 0.56f)
                    lineTo(w * 0.40f, torsoTop + h * 0.03f)
                    cubicTo(
                        w * 0.46f, torsoTop + h * 0.06f,
                        w * 0.54f, torsoTop + h * 0.06f,
                        w * 0.60f, torsoTop + h * 0.03f,
                    )
                    lineTo(w * 0.58f, h * 0.56f)
                    close()
                },
                color = skinShadow,
            )

            // Cabeça esculpida: testa larga, mandíbula variável, queixo.
            val cx = w * 0.5f
            val headTop = h * 0.10f
            val chinY = h * 0.66f
            val rx = w * 0.225f
            val jawRx = rx * jawWidth
            // Orelhas (antes da cabeça, laterais aparentes).
            drawOval(
                color = skin,
                topLeft = Offset(cx - rx - w * 0.035f, h * 0.36f),
                size = Size(w * 0.07f, h * 0.13f),
            )
            drawOval(
                color = skin,
                topLeft = Offset(cx + rx - w * 0.035f, h * 0.36f),
                size = Size(w * 0.07f, h * 0.13f),
            )
            drawPath(
                path = Path().apply {
                    moveTo(cx - rx, h * 0.34f)
                    cubicTo(
                        cx - rx, headTop,
                        cx + rx, headTop,
                        cx + rx, h * 0.34f,
                    )
                    cubicTo(
                        cx + rx, h * 0.52f,
                        cx + jawRx * 0.72f, chinY,
                        cx, chinY,
                    )
                    cubicTo(
                        cx - jawRx * 0.72f, chinY,
                        cx - rx, h * 0.52f,
                        cx - rx, h * 0.34f,
                    )
                    close()
                },
                color = skin,
            )
            // Luz na testa e sombra suave nas bochechas (volume).
            drawOval(
                color = skinHighlight.copy(alpha = 0.5f),
                topLeft = Offset(cx - rx * 0.55f, h * 0.20f),
                size = Size(rx * 1.1f, h * 0.10f),
            )
            drawCircle(
                skinShadow.copy(alpha = 0.28f),
                w * 0.065f,
                Offset(cx - rx * 0.68f, h * 0.50f),
            )
            drawCircle(
                skinShadow.copy(alpha = 0.28f),
                w * 0.065f,
                Offset(cx + rx * 0.68f, h * 0.50f),
            )

            // Barba (antes da boca, para a boca ficar por cima).
            drawFacialHair(
                w, h, cx, rx, jawRx, chinY, hairShadow, facialHair,
            )

            // Sobrancelhas curvas com espessura individual.
            val eyeY = h * 0.405f
            val eyeSpacing = rx * eyeSpacingFactor
            val browY = h * 0.355f
            for (side in listOf(-1f, 1f)) {
                drawPath(
                    path = Path().apply {
                        moveTo(cx + side * (eyeSpacing + w * 0.062f), browY + h * 0.008f)
                        cubicTo(
                            cx + side * (eyeSpacing + w * 0.02f), browY - h * 0.018f,
                            cx + side * (eyeSpacing - w * 0.03f), browY - h * 0.014f,
                            cx + side * (eyeSpacing - w * 0.062f), browY + h * 0.004f,
                        )
                    },
                    color = hairShadow,
                    style = Stroke(width = w * browThickness, cap = StrokeCap.Round),
                )
            }
            // Olhos: branco, íris, pupila, brilho e linha da pálpebra.
            for (side in listOf(-1f, 1f)) {
                val ex = cx + side * eyeSpacing
                drawOval(
                    color = Color(0xFFFAF7F2),
                    topLeft = Offset(ex - w * 0.052f, eyeY - h * 0.026f),
                    size = Size(w * 0.104f, h * 0.052f),
                )
                drawCircle(iris, w * 0.027f, Offset(ex, eyeY))
                drawCircle(Color(0xFF0F0F0F), w * 0.014f, Offset(ex, eyeY))
                drawCircle(
                    Color.White,
                    w * 0.008f,
                    Offset(ex - w * 0.009f, eyeY - h * 0.009f),
                )
                drawPath(
                    path = Path().apply {
                        moveTo(ex - w * 0.055f, eyeY)
                        cubicTo(
                            ex - w * 0.02f, eyeY - h * 0.040f,
                            ex + w * 0.02f, eyeY - h * 0.040f,
                            ex + w * 0.055f, eyeY,
                        )
                    },
                    color = hairShadow.copy(alpha = 0.75f),
                    style = Stroke(width = w * 0.014f, cap = StrokeCap.Round),
                )
            }
            // Nariz: ponte com luz, ponta e narinas.
            drawLine(
                skinHighlight.copy(alpha = 0.8f),
                Offset(cx, h * 0.42f),
                Offset(cx, h * 0.50f),
                strokeWidth = w * 0.020f,
                cap = StrokeCap.Round,
            )
            drawPath(
                path = Path().apply {
                    moveTo(cx - w * noseWidth, h * 0.515f)
                    cubicTo(
                        cx - w * noseWidth * 0.4f, h * 0.535f,
                        cx + w * noseWidth * 0.4f, h * 0.535f,
                        cx + w * noseWidth, h * 0.515f,
                    )
                },
                color = skinShadow,
                style = Stroke(width = w * 0.018f, cap = StrokeCap.Round),
            )
            // Boca: linha dos lábios + lábio inferior com tom.
            val mouthY = h * 0.585f
            drawPath(
                path = Path().apply {
                    moveTo(cx - w * mouthWidth, mouthY)
                    cubicTo(
                        cx - w * mouthWidth * 0.4f, mouthY + h * 0.012f,
                        cx + w * mouthWidth * 0.4f, mouthY + h * 0.012f,
                        cx + w * mouthWidth, mouthY,
                    )
                },
                color = Color(0xFF8A4A42),
                style = Stroke(width = w * 0.020f, cap = StrokeCap.Round),
            )
            drawPath(
                path = Path().apply {
                    moveTo(cx - w * mouthWidth * 0.7f, mouthY + h * 0.010f)
                    cubicTo(
                        cx, mouthY + h * 0.032f,
                        cx, mouthY + h * 0.032f,
                        cx + w * mouthWidth * 0.7f, mouthY + h * 0.010f,
                    )
                    cubicTo(
                        cx, mouthY + h * 0.018f,
                        cx, mouthY + h * 0.018f,
                        cx - w * mouthWidth * 0.7f, mouthY + h * 0.010f,
                    )
                    close()
                },
                color = Color(0xFFB06A5E).copy(alpha = 0.55f),
            )

            // Cabelo por último (cobre o topo da cabeça e as laterais).
            drawHairStyle(
                w, h, cx, rx, headTop, hair, hairShadow, hairHighlight,
                hairStyle,
            )
        }
    }
}

/** Barba procedural: 0 limpa, 1 rala, 2 cheia, 3 cavanhaque, 4 bigode. */
private fun DrawScope.drawFacialHair(
    w: Float,
    h: Float,
    cx: Float,
    rx: Float,
    jawRx: Float,
    chinY: Float,
    color: Color,
    style: Int,
) {
    when (style) {
        1 -> drawPath( // rala: véu translúcido na mandíbula
            path = Path().apply {
                moveTo(cx - jawRx * 0.92f, h * 0.48f)
                cubicTo(
                    cx - jawRx * 0.85f, chinY + h * 0.01f,
                    cx + jawRx * 0.85f, chinY + h * 0.01f,
                    cx + jawRx * 0.92f, h * 0.48f,
                )
                cubicTo(
                    cx + jawRx * 0.55f, chinY - h * 0.03f,
                    cx - jawRx * 0.55f, chinY - h * 0.03f,
                    cx - jawRx * 0.92f, h * 0.48f,
                )
                close()
            },
            color = color.copy(alpha = 0.32f),
        )
        2 -> drawPath( // cheia aparada: moldura da mandíbula até o queixo
            path = Path().apply {
                moveTo(cx - rx * 0.98f, h * 0.42f)
                cubicTo(
                    cx - rx * 0.95f, chinY + h * 0.035f,
                    cx + rx * 0.95f, chinY + h * 0.035f,
                    cx + rx * 0.98f, h * 0.42f,
                )
                lineTo(cx + jawRx * 0.72f, h * 0.54f)
                cubicTo(
                    cx + jawRx * 0.4f, h * 0.60f,
                    cx - jawRx * 0.4f, h * 0.60f,
                    cx - jawRx * 0.72f, h * 0.54f,
                )
                close()
            },
            color = color.copy(alpha = 0.88f),
        )
        3 -> { // cavanhaque + bigode
            drawPath(
                path = Path().apply {
                    moveTo(cx - w * 0.075f, h * 0.545f)
                    cubicTo(
                        cx - w * 0.05f, h * 0.53f,
                        cx + w * 0.05f, h * 0.53f,
                        cx + w * 0.075f, h * 0.545f,
                    )
                    cubicTo(
                        cx + w * 0.04f, h * 0.565f,
                        cx - w * 0.04f, h * 0.565f,
                        cx - w * 0.075f, h * 0.545f,
                    )
                    close()
                },
                color = color.copy(alpha = 0.9f),
            )
            drawPath(
                path = Path().apply {
                    moveTo(cx - w * 0.062f, h * 0.605f)
                    lineTo(cx + w * 0.062f, h * 0.605f)
                    cubicTo(
                        cx + w * 0.05f, chinY + h * 0.02f,
                        cx - w * 0.05f, chinY + h * 0.02f,
                        cx - w * 0.062f, h * 0.605f,
                    )
                    close()
                },
                color = color.copy(alpha = 0.9f),
            )
        }
        4 -> drawPath( // só bigode
            path = Path().apply {
                moveTo(cx - w * 0.085f, h * 0.55f)
                cubicTo(
                    cx - w * 0.04f, h * 0.532f,
                    cx + w * 0.04f, h * 0.532f,
                    cx + w * 0.085f, h * 0.55f,
                )
                cubicTo(
                    cx + w * 0.04f, h * 0.572f,
                    cx - w * 0.04f, h * 0.572f,
                    cx - w * 0.085f, h * 0.55f,
                )
                close()
            },
            color = color.copy(alpha = 0.92f),
        )
        else -> Unit // limpa
    }
}

/**
 * Cabelo procedural: 0 careca, 1 raspado, 2 fade, 3 repartido, 4 topete,
 * 5 cacheado curto, 6 cacheado volumoso, 7 longo, 8 tranças, 9 coque.
 * Base + contorno + fios de luz, como no procedural do antigo.
 */
private fun DrawScope.drawHairStyle(
    w: Float,
    h: Float,
    cx: Float,
    rx: Float,
    headTop: Float,
    color: Color,
    shadow: Color,
    highlight: Color,
    style: Int,
) {
    if (style == 0) { // careca: sombra suave do couro cabeludo
        drawPath(
            path = Path().apply {
                moveTo(cx - rx * 0.96f, h * 0.30f)
                cubicTo(
                    cx - rx * 0.9f, headTop + h * 0.01f,
                    cx + rx * 0.9f, headTop + h * 0.01f,
                    cx + rx * 0.96f, h * 0.30f,
                )
                cubicTo(
                    cx + rx * 0.6f, h * 0.20f,
                    cx - rx * 0.6f, h * 0.20f,
                    cx - rx * 0.96f, h * 0.30f,
                )
                close()
            },
            color = Color.Black.copy(alpha = 0.10f),
        )
        return
    }
    val main = Path()
    val texture = Path()
    var curls: List<Pair<Float, Float>> = emptyList()
    var curlRadius = 0f
    when (style) {
        1 -> { // raspado/buzz: faixa fina seguindo o crânio
            main.apply {
                moveTo(cx - rx * 1.02f, h * 0.36f)
                cubicTo(
                    cx - rx * 1.02f, headTop - h * 0.01f,
                    cx + rx * 1.02f, headTop - h * 0.01f,
                    cx + rx * 1.02f, h * 0.36f,
                )
                lineTo(cx + rx * 0.94f, h * 0.30f)
                cubicTo(
                    cx + rx * 0.6f, h * 0.19f,
                    cx - rx * 0.6f, h * 0.19f,
                    cx - rx * 0.94f, h * 0.30f,
                )
                close()
            }
        }
        2 -> { // fade texturizado: topo alto, laterais curtas
            main.apply {
                moveTo(cx - rx * 1.04f, h * 0.37f)
                cubicTo(
                    cx - rx * 1.06f, headTop - h * 0.055f,
                    cx + rx * 1.06f, headTop - h * 0.055f,
                    cx + rx * 1.04f, h * 0.37f,
                )
                lineTo(cx + rx * 0.86f, h * 0.29f)
                cubicTo(
                    cx + rx * 0.45f, h * 0.245f,
                    cx - rx * 0.45f, h * 0.245f,
                    cx - rx * 0.86f, h * 0.29f,
                )
                close()
            }
            texture.apply {
                moveTo(cx - rx * 0.55f, h * 0.20f); lineTo(cx - rx * 0.30f, h * 0.26f)
                moveTo(cx - rx * 0.08f, h * 0.175f); lineTo(cx + rx * 0.18f, h * 0.245f)
                moveTo(cx + rx * 0.38f, h * 0.20f); lineTo(cx + rx * 0.60f, h * 0.265f)
            }
        }
        3 -> { // repartido lateral: franja diagonal
            main.apply {
                moveTo(cx - rx * 1.04f, h * 0.37f)
                cubicTo(
                    cx - rx * 1.05f, headTop - h * 0.04f,
                    cx + rx * 1.05f, headTop - h * 0.04f,
                    cx + rx * 1.04f, h * 0.37f,
                )
                lineTo(cx + rx * 0.80f, h * 0.27f)
                lineTo(cx - rx * 0.72f, h * 0.305f)
                close()
            }
            texture.apply {
                moveTo(cx - rx * 0.62f, h * 0.27f)
                cubicTo(
                    cx - rx * 0.1f, h * 0.20f,
                    cx + rx * 0.4f, h * 0.185f,
                    cx + rx * 0.72f, h * 0.21f,
                )
            }
        }
        4 -> { // topete/quiff: volume frontal varrido p/ trás
            main.apply {
                moveTo(cx - rx * 1.04f, h * 0.37f)
                cubicTo(
                    cx - rx * 1.25f, headTop - h * 0.10f,
                    cx + rx * 1.15f, headTop - h * 0.09f,
                    cx + rx * 1.04f, h * 0.37f,
                )
                lineTo(cx + rx * 0.78f, h * 0.26f)
                cubicTo(
                    cx + rx * 0.2f, h * 0.20f,
                    cx - rx * 0.45f, h * 0.215f,
                    cx - rx * 0.78f, h * 0.28f,
                )
                close()
            }
            texture.apply {
                moveTo(cx - rx * 0.65f, h * 0.24f)
                cubicTo(
                    cx - rx * 0.2f, h * 0.13f,
                    cx + rx * 0.4f, h * 0.135f,
                    cx + rx * 0.75f, h * 0.20f,
                )
            }
        }
        5, 6 -> { // cacheado: massa arredondada + cachos de luz
            val volume = if (style == 6) 1.22f else 1.08f
            val top = if (style == 6) headTop - h * 0.085f else headTop - h * 0.045f
            main.apply {
                moveTo(cx - rx * volume, h * 0.37f)
                cubicTo(
                    cx - rx * volume, top,
                    cx + rx * volume, top,
                    cx + rx * volume, h * 0.37f,
                )
                cubicTo(
                    cx + rx * 0.65f, h * 0.27f,
                    cx - rx * 0.65f, h * 0.27f,
                    cx - rx * volume, h * 0.37f,
                )
                close()
            }
            // Guardados p/ desenhar DEPOIS da massa (senão o fill cobre).
            curlRadius = w * (if (style == 6) 0.042f else 0.034f)
            curls = listOf(
                -0.62f to 0.20f, -0.30f to 0.155f, 0.05f to 0.14f,
                0.42f to 0.16f, 0.68f to 0.21f, -0.45f to 0.24f,
                0.22f to 0.215f,
            )
        }
        7 -> { // longo: laterais descem até os ombros
            main.apply {
                moveTo(cx - rx * 1.18f, h * 0.72f)
                cubicTo(
                    cx - rx * 1.22f, headTop - h * 0.03f,
                    cx + rx * 1.22f, headTop - h * 0.03f,
                    cx + rx * 1.18f, h * 0.72f,
                )
                lineTo(cx + rx * 0.88f, h * 0.70f)
                cubicTo(
                    cx + rx * 0.92f, h * 0.40f,
                    cx + rx * 0.70f, h * 0.26f,
                    cx, h * 0.245f,
                )
                cubicTo(
                    cx - rx * 0.70f, h * 0.26f,
                    cx - rx * 0.92f, h * 0.40f,
                    cx - rx * 0.88f, h * 0.70f,
                )
                close()
            }
            texture.apply {
                moveTo(cx - rx * 1.02f, h * 0.34f); lineTo(cx - rx * 1.00f, h * 0.64f)
                moveTo(cx + rx * 1.02f, h * 0.34f); lineTo(cx + rx * 1.00f, h * 0.64f)
            }
        }
        8 -> { // tranças/dreads: massa + fios verticais
            main.apply {
                moveTo(cx - rx * 1.10f, h * 0.52f)
                cubicTo(
                    cx - rx * 1.14f, headTop - h * 0.05f,
                    cx + rx * 1.14f, headTop - h * 0.05f,
                    cx + rx * 1.10f, h * 0.52f,
                )
                lineTo(cx + rx * 0.86f, h * 0.50f)
                cubicTo(
                    cx + rx * 0.88f, h * 0.30f,
                    cx - rx * 0.88f, h * 0.30f,
                    cx - rx * 0.86f, h * 0.50f,
                )
                close()
            }
            texture.apply {
                moveTo(cx - rx * 0.66f, h * 0.16f); lineTo(cx - rx * 0.62f, h * 0.30f)
                moveTo(cx - rx * 0.33f, h * 0.135f); lineTo(cx - rx * 0.31f, h * 0.29f)
                moveTo(cx, h * 0.125f); lineTo(cx, h * 0.285f)
                moveTo(cx + rx * 0.33f, h * 0.135f); lineTo(cx + rx * 0.31f, h * 0.29f)
                moveTo(cx + rx * 0.66f, h * 0.16f); lineTo(cx + rx * 0.62f, h * 0.30f)
                moveTo(cx - rx * 0.98f, h * 0.34f); lineTo(cx - rx * 0.98f, h * 0.50f)
                moveTo(cx + rx * 0.98f, h * 0.34f); lineTo(cx + rx * 0.98f, h * 0.50f)
            }
        }
        else -> { // 9 coque: laterais presas + nó no topo
            main.apply {
                moveTo(cx - rx * 1.02f, h * 0.40f)
                cubicTo(
                    cx - rx * 1.04f, headTop - h * 0.02f,
                    cx + rx * 1.04f, headTop - h * 0.02f,
                    cx + rx * 1.02f, h * 0.40f,
                )
                lineTo(cx + rx * 0.84f, h * 0.30f)
                cubicTo(
                    cx + rx * 0.45f, h * 0.24f,
                    cx - rx * 0.45f, h * 0.24f,
                    cx - rx * 0.84f, h * 0.30f,
                )
                close()
            }
            drawCircle(color, w * 0.075f, Offset(cx, headTop - h * 0.035f))
            drawCircle(
                highlight.copy(alpha = 0.6f),
                w * 0.042f,
                Offset(cx - w * 0.018f, headTop - h * 0.05f),
            )
        }
    }
    drawPath(main, color)
    drawPath(main, shadow.copy(alpha = 0.55f), style = Stroke(width = w * 0.010f))
    curls.forEach { (dx, dy) ->
        drawCircle(
            highlight.copy(alpha = 0.55f),
            curlRadius,
            Offset(cx + rx * dx, h * dy),
        )
    }
    drawPath(
        texture,
        highlight.copy(alpha = 0.75f),
        style = Stroke(width = w * 0.016f, cap = StrokeCap.Round),
    )
    // Costeletas ligando cabelo e barba (exceto raspado/longo/tranças,
    // que já cobrem a lateral).
    if (style in listOf(2, 3, 4, 5, 6, 9)) {
        for (side in listOf(-1f, 1f)) {
            drawLine(
                color,
                Offset(cx + side * rx * 0.97f, h * 0.36f),
                Offset(cx + side * rx * 0.94f, h * 0.47f),
                strokeWidth = w * 0.030f,
                cap = StrokeCap.Round,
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
            .border(1.dp, tone.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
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

/** Selo de overall do Pro Soccer: número grande sobre cor da faixa.
 * Horizontal e baixo (~30dp) para a linha caber na altura do Redmi
 * deitado sem empurrar a lista. */
@Composable
fun OvrSealPm(overall: Int, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    val bg = valueColor((overall - 40).coerceIn(0, 100))
    Row(
        modifier = modifier
            .width(52.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = overall.toString(),
            style = PmType.bodyStrong,
            color = tokens.background.toComposeColor(),
            maxLines = 1,
        )
        Spacer(Modifier.width(2.dp))
        Text(
            text = "OVR",
            style = PmType.meta,
            color = tokens.background.toComposeColor(),
            maxLines = 1,
        )
    }
}

/**
 * Barra fina de condição 0..100 com cor semântica, animada como os
 * gauges do antigo (a largura persegue o valor, não salta).
 */
@Composable
fun ConditionBar(
    condition: Int,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
) {
    val tokens = LocalTokens.current
    val fraction = (condition.coerceIn(0, 100)) / 100f
    val animated by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(450),
        label = "conditionBar",
    )
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(tokens.surfaceElevated.toComposeColor())
            .semantics { contentDescription = "condição $condition" },
    ) {
        Box(
            Modifier
                .fillMaxWidth(animated)
                .height(height)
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
                .border(
                    1.dp,
                    valueColor((overall - 40).coerceIn(0, 100)),
                    RoundedCornerShape(5.dp),
                ),
        )
        Text(
            text = overall.toString(),
            style = if (size >= 28.dp) PmType.bodyStrong else PmType.meta,
            color = tokens.textOnAccent.toComposeColor(),
            maxLines = 1,
        )
    }
}

/** Medidas do card compacto do campo/banco (ver [PitchPlayerCard]). */
const val PITCH_CARD_WIDTH_DP: Float = 62f
const val PITCH_CARD_HEIGHT_DP: Float = 48f

/** Sobrenome para o card do campo: nome inteiro não cabe em 62dp. */
private fun pitchShortName(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return if (parts.size <= 1) name.trim() else parts.last()
}

/**
 * Card de jogador da referência EA FC 27, redesenhado para caber no
 * Redmi deitado: o compacto mede 62x48dp (antes ~76x75dp, e as quatro
 * linhas do campo se sobrepunham com o goleiro cortado embaixo).
 * Miniface no topo, posição em pill no canto esquerdo, overall em
 * losango no direito, sobrenome e barra de condição na base — tudo em
 * overlay sobre a mesma caixa de 48dp, que continua acima do alvo de
 * toque de 44dp. O nome inteiro fica na descrição acessível.
 * [badge] (capitão, cobrança, indisponível) vai em selo na base
 * direita: nunca aumenta a altura do card. [fillWidth] deixa a grade
 * mandar na largura (reservas/fora), mantendo os 48dp de altura —
 * 3 fileiras de reservas cabem na coluna sem rolagem.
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
    fillWidth: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val borderColor by animateColorAsState(
        targetValue = when {
            selected -> tokens.accent.toComposeColor()
            unavailable -> tokens.error.toComposeColor()
            else -> tokens.border.toComposeColor()
        },
        animationSpec = tween(220),
        label = "pitchCardBorder",
    )
    val cardScale by animateFloatAsState(
        targetValue = if (selected) 1.05f else 1f,
        animationSpec = tween(220),
        label = "pitchCardScale",
    )
    val cardHeight = if (compact) PITCH_CARD_HEIGHT_DP.dp else 64.dp
    val faceSize = if (compact) 24.dp else 38.dp
    Box(
        modifier = modifier
            .then(
                if (fillWidth) {
                    Modifier.fillMaxWidth()
                } else if (compact) {
                    Modifier.width(PITCH_CARD_WIDTH_DP.dp)
                } else {
                    Modifier.width(88.dp)
                },
            )
            .height(cardHeight)
            .scale(cardScale)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) {
                    tokens.surfaceElevated.toComposeColor()
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .border(
                if (selected) 2.dp else 1.dp,
                borderColor,
                RoundedCornerShape(10.dp),
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                this.selected = selected
                contentDescription = "$name, ${position.labelPt}, " +
                    "overall $overall, condição $condition" +
                    (badge?.let { ", $it" } ?: "")
            },
    ) {
        GeneratedMiniface(
            name,
            faceSize,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 1.dp)
                .alpha(if (unavailable) 0.5f else 1f),
        )
        // Posição em pill sobre o canto: cor do setor, fundo do card.
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 2.dp, y = 2.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(
                    sectorColor(position).copy(alpha = 0.22f),
                )
                .padding(horizontal = 3.dp, vertical = 1.dp),
        ) {
            Text(
                text = position.labelPt,
                style = PmType.meta,
                color = sectorColor(position),
                maxLines = 1,
            )
        }
        OvrDiamond(
            overall,
            size = if (compact) 22.dp else 28.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-1).dp, y = 1.dp),
        )
        Text(
            text = pitchShortName(name),
            style = if (compact) PmType.meta else PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
                .offset(y = (-5).dp)
                .alpha(if (unavailable) 0.6f else 1f),
        )
        ConditionBar(
            condition,
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            height = 3.dp,
        )
        if (badge != null) {
            // Selo curto: C capitão, ! indisponível, iniciais das
            // cobranças (P/F/E). O texto inteiro fica na descrição
            // acessível e na aba Funções.
            val badgeText = when {
                unavailable -> "!"
                badge == "capitão" -> "C"
                badge.length <= 2 -> badge
                else -> badge.split(" · ")
                    .joinToString("") { it.take(1) }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = (-2).dp, y = 8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (unavailable) {
                            tokens.error.toComposeColor()
                        } else {
                            tokens.accent.toComposeColor()
                        },
                    )
                    .padding(horizontal = 4.dp, vertical = 0.dp),
            ) {
                Text(
                    text = badgeText,
                    style = PmType.meta,
                    color = tokens.textOnAccent.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
            // Pequenas áreas e pontos de pênalti/central.
            drawRect(
                color = line.copy(alpha = 0.55f),
                topLeft = Offset(w * 0.42f, 0f),
                size = Size(w * 0.16f, h * 0.055f),
                style = stroke,
            )
            drawRect(
                color = line.copy(alpha = 0.55f),
                topLeft = Offset(w * 0.39f, h * 0.925f),
                size = Size(w * 0.22f, h * 0.075f),
                style = stroke,
            )
            drawCircle(
                color = line.copy(alpha = 0.8f),
                radius = 2.5f,
                center = Offset(w / 2f, h / 2f),
            )
            drawCircle(
                color = line.copy(alpha = 0.8f),
                radius = 2.5f,
                center = Offset(w / 2f, h * 0.095f),
            )
            drawCircle(
                color = line.copy(alpha = 0.8f),
                radius = 2.5f,
                center = Offset(w / 2f, h * 0.905f),
            )
            // Vinheta leve na base: profundidade sem escurecer os cards.
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.14f),
                    ),
                    startY = h * 0.55f,
                    endY = h,
                ),
                size = Size(w, h),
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
        // Centros das linhas para o card de 48dp num campo de ~259dp
        // (aba de Táticas no Redmi deitado): ataque ~30dp, meio ~91dp,
        // defesa ~153dp, goleiro ~220dp — folga de ~12dp entre linhas
        // e ~15dp até a borda inferior, sem sobreposição nem corte.
        val y = when (line) {
            PositionLine.GOALKEEPER -> 0.85f
            PositionLine.DEFENCE -> 0.59f
            PositionLine.MIDFIELD -> 0.35f
            PositionLine.ATTACK -> 0.115f
        }
        // Ordena esquerda->direita pela lateralidade da posição.
        val ordered = entries.sortedBy { lateralRank(it.value) }
        val spread = when (line) {
            PositionLine.GOALKEEPER -> 0.0f
            PositionLine.DEFENCE -> 0.80f
            PositionLine.MIDFIELD -> 0.76f
            PositionLine.ATTACK -> 0.62f
        }
        ordered.forEachIndexed { index, entry ->
            val x = if (ordered.size == 1) {
                0.5f
            } else {
                0.5f - spread / 2f + spread * index / (ordered.size - 1)
            }
            // Laterais/meias de lado sobem um pouco; volantes descem.
            // Deslocamentos curtos (<=5dp em 259dp) para a folga entre
            // linhas continuar maior que a altura do card.
            val yOffset = when (entry.value) {
                Position.RWB, Position.LWB -> -0.018f
                Position.RM, Position.LM -> -0.014f
                Position.DM -> 0.018f
                Position.AM, Position.CF -> 0.016f
                else -> 0f
            }
            result[entry.index] = x to (y + yOffset).coerceIn(0.10f, 0.88f)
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
    labelWidth: Dp = 150.dp,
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
            modifier = Modifier.width(labelWidth),
        )
        Box(
            Modifier
                .weight(1f)
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            val animatedFraction by animateFloatAsState(
                targetValue = (value.toFloat() / maxValue.coerceAtLeast(1))
                    .coerceIn(0f, 1f),
                animationSpec = tween(500),
                label = "metricBar",
            )
            Box(
                Modifier
                    .fillMaxWidth(animatedFraction)
                    .height(7.dp)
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

/** Tom semântico das pills de status (antigo: ProfileStatusPill). */
enum class PillTonePm { SUCCESS, WARNING, ERROR, ACCENT, NEUTRAL }

/**
 * Pill de status com ponto colorido: capitão/indisponível na tática,
 * risco no treino, nível na base, atual nas configurações. Só rótulo —
 * sem fingir alvo de toque.
 */
@Composable
fun StatusPillPm(
    label: String,
    tone: PillTonePm = PillTonePm.NEUTRAL,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val dot = when (tone) {
        PillTonePm.SUCCESS -> tokens.success.toComposeColor()
        PillTonePm.WARNING -> tokens.warning.toComposeColor()
        PillTonePm.ERROR -> tokens.error.toComposeColor()
        PillTonePm.ACCENT -> tokens.accent.toComposeColor()
        PillTonePm.NEUTRAL -> tokens.textSecondary.toComposeColor()
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tokens.surfaceElevated.toComposeColor())
            .border(1.dp, dot.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Text(
            text = label,
            style = PmType.meta,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Gauge segmentado do antigo (nível 1..5, carga da semana): segmentos
 * acesos até a fração, com animação de entrada. [filled] é a contagem
 * real (nível da academia/instalações); [fraction] serve para carga.
 */
@Composable
fun SegmentedGaugePm(
    filled: Int,
    segments: Int = 5,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val lit = filled.coerceIn(0, segments)
    val animated by animateFloatAsState(
        targetValue = lit.toFloat(),
        animationSpec = tween(550),
        label = "segmentedGauge",
    )
    Row(
        modifier = modifier.semantics {
            contentDescription = "$lit de $segments"
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(segments) { index ->
            val on = animated > index + 0.5f
            val segmentColor by animateColorAsState(
                targetValue = if (on) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.surfaceElevated.toComposeColor()
                },
                animationSpec = tween(300),
                label = "segmentedGaugeSegment",
            )
            Box(
                Modifier
                    .weight(1f)
                    .height(7.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(segmentColor),
            )
        }
    }
}

/** Pill de variação (relatório de treino/base): seta + delta colorido. */
@Composable
fun DeltaPillPm(delta: Int, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    val (label, tone) = when {
        delta > 0 -> "↑ +$delta" to PillTonePm.SUCCESS
        delta < 0 -> "↓ $delta" to PillTonePm.ERROR
        else -> "→ 0" to PillTonePm.NEUTRAL
    }
    StatusPillPm(label = label, tone = tone, modifier = modifier)
}


// ------------------------------------------------------------------
// Frente C: componentes do antigo que ainda faltavam (sheet de ações,
// comparador, timeline de evolução, badge de papel, vazio desenhado).
// Visual/geometria do antigo; dado sempre do read model de quem chama.
// ------------------------------------------------------------------

/**
 * Badge de papel selado (capitão, cobrador, jogador-chave): ícone +
 * rótulo em fundo do tom, distinto da pill de status (ponto + texto).
 * Só rótulo — quem chama decide se há toque ao redor.
 */
@Composable
fun RoleBadgePm(
    label: String,
    tone: PillTonePm = PillTonePm.ACCENT,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val color = when (tone) {
        PillTonePm.SUCCESS -> tokens.success.toComposeColor()
        PillTonePm.WARNING -> tokens.warning.toComposeColor()
        PillTonePm.ERROR -> tokens.error.toComposeColor()
        PillTonePm.ACCENT -> tokens.accent.toComposeColor()
        PillTonePm.NEUTRAL -> tokens.textSecondary.toComposeColor()
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.20f))
            .border(1.dp, color.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(13.dp),
            )
        }
        Text(
            text = label,
            style = PmType.meta,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Linha de ação do sheet do jogador (antigo: ações rápidas do elenco). */
@Composable
fun PlayerActionRowPm(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surfaceElevated.toComposeColor())
            .border(
                1.dp,
                tokens.border.toComposeColor(),
                RoundedCornerShape(12.dp),
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    tokens.accent.toComposeColor().copy(alpha = 0.16f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(20.dp),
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
                subtitle,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Um lado do comparador: identidade já resolvida pelo read model. */
data class CompareSidePm(
    val name: String,
    val subtitle: String,
    val position: Position,
    val overall: Int,
    val ownClub: Boolean,
)

/**
 * Métrica comparada. Frações 0..1 só para a barra; o texto é a verdade
 * exibível (exato do próprio clube, faixa estimada do alheio).
 * [lowerBetter] inverte quem "vence" (idade, fadiga).
 */
data class CompareMetricPm(
    val label: String,
    val leftText: String,
    val rightText: String,
    val leftFraction: Float,
    val rightFraction: Float,
    val lowerBetter: Boolean = false,
)

/** Barra divergente do comparador: esquerda cresce p/ esquerda. */
@Composable
private fun CompareBarPm(metric: CompareMetricPm) {
    val tokens = LocalTokens.current
    val leftWins = if (metric.lowerBetter) {
        metric.leftFraction < metric.rightFraction
    } else {
        metric.leftFraction > metric.rightFraction
    }
    val rightWins = if (metric.lowerBetter) {
        metric.rightFraction < metric.leftFraction
    } else {
        metric.rightFraction > metric.leftFraction
    }
    val winColor = tokens.success.toComposeColor()
    val baseColor = tokens.accent.toComposeColor()
    val leftAnimated by animateFloatAsState(
        targetValue = metric.leftFraction.coerceIn(0f, 1f),
        animationSpec = tween(500),
        label = "compareLeft",
    )
    val rightAnimated by animateFloatAsState(
        targetValue = metric.rightFraction.coerceIn(0f, 1f),
        animationSpec = tween(500),
        label = "compareRight",
    )
    Row(
        Modifier.fillMaxWidth().height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            metric.leftText,
            style = PmType.tableNumber,
            color = if (leftWins) {
                winColor
            } else {
                tokens.textPrimary.toComposeColor()
            },
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(64.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier
                    .fillMaxWidth(leftAnimated)
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (leftWins) winColor else baseColor),
            )
        }
        Text(
            metric.label,
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(104.dp),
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
                    .fillMaxWidth(rightAnimated)
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (rightWins) {
                            winColor
                        } else {
                            tokens.warning.toComposeColor()
                        },
                    ),
            )
        }
        Text(
            metric.rightText,
            style = PmType.tableNumber,
            color = if (rightWins) {
                winColor
            } else {
                tokens.textPrimary.toComposeColor()
            },
            maxLines = 1,
            modifier = Modifier.width(64.dp),
        )
    }
}

/**
 * Cena do comparador de jogadores (antigo: comparação de scout):
 * dois cards frente a frente e barras divergentes por métrica.
 * Quem chama monta as métricas já filtradas pela regra de informação
 * (alheio só faixa/overall exato) — aqui nada é calculado do estado.
 */
@Composable
fun PlayerComparatorPm(
    left: CompareSidePm,
    right: CompareSidePm,
    metrics: List<CompareMetricPm>,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CompareSideCardPm(left, Modifier.weight(1f))
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tokens.accent.toComposeColor()),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "VS",
                    style = PmType.bodyStrong,
                    color = tokens.textOnAccent.toComposeColor(),
                    maxLines = 1,
                )
            }
            CompareSideCardPm(right, Modifier.weight(1f))
        }
        metrics.forEach { CompareBarPm(it) }
    }
}

@Composable
private fun CompareSideCardPm(
    side: CompareSidePm,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        sectorColor(side.position).copy(alpha = 0.22f),
                        tokens.surfaceElevated.toComposeColor(),
                    ),
                ),
            )
            .border(
                1.dp,
                sectorColor(side.position).copy(alpha = 0.5f),
                RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GeneratedMiniface(side.name, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(
                side.name,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                side.subtitle,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PositionChipPm(side.position)
                StatusPillPm(
                    if (side.ownClub) "SEU ELENCO" else "OUTRO CLUBE",
                    if (side.ownClub) {
                        PillTonePm.ACCENT
                    } else {
                        PillTonePm.NEUTRAL
                    },
                )
            }
        }
        OvrDiamond(side.overall, size = 40.dp)
    }
}

/** Nó da timeline de evolução: marco real com valor e variação. */
data class TimelineNodePm(
    val label: String,
    val value: String,
    val delta: Int? = null,
    val note: String? = null,
)

/**
 * Timeline horizontal de evolução (antigo: histórico do perfil):
 * nós ligados por fio, variação em pill. Só marcos que o núcleo
 * guarda — quem chama não inventa ponto para encher a linha.
 */
@Composable
fun EvolutionTimelinePm(
    nodes: List<TimelineNodePm>,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    if (nodes.isEmpty()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        nodes.forEachIndexed { index, node ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().height(14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(
                                tokens.border.toComposeColor(),
                            ),
                    )
                    Box(
                        Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == nodes.lastIndex) {
                                    tokens.accent.toComposeColor()
                                } else {
                                    tokens.surfaceElevated
                                        .toComposeColor()
                                },
                            )
                            .border(
                                2.dp,
                                tokens.accent.toComposeColor(),
                                CircleShape,
                            ),
                    )
                }
                Text(
                    node.label,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    node.value,
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                if (node.delta != null) {
                    DeltaPillPm(node.delta)
                } else if (node.note != null) {
                    Text(
                        node.note,
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * Estado vazio desenhado compartilhado (vidro + ícone em círculo +
 * motivo real + ação opcional): substitui o texto seco onde a tela
 * ainda só declarava a ausência numa linha.
 */
@Composable
fun DesignedEmptyPm(
    title: String,
    body: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    Box(
        modifier = modifier
            .fillMaxWidth()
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
                tokens.accent.toComposeColor().copy(alpha = 0.35f),
                RoundedCornerShape(16.dp),
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        tokens.accent.toComposeColor().copy(alpha = 0.16f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = tokens.accent.toComposeColor(),
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    body,
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (actionLabel != null && onAction != null) {
                PmChip(
                    label = actionLabel,
                    selected = true,
                    onClick = onAction,
                )
            }
        }
    }
}
