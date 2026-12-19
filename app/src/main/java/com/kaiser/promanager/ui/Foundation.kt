package com.kaiser.promanager.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/**
 * Fundação visual da onda 0 (estudo de reaproveitamento do antigo, 18 dez
 * 2026): a camada de apresentação que faltava ao remaster — vidro, chips,
 * abas, sheet, gauges, slot de escudo, forma, cabeçalho de seção, transição
 * de tela e fundo com a cor do clube.
 *
 * Mega transporte (19 dez 2026): famílias compartilhadas do antigo que ainda
 * faltavam ou estavam privadas/duplicadas por tela — tom semântico único
 * ([PmTone]), pill de estado/tendência, divisor rotulado, skeleton/loading,
 * stepper, célula de opção e botão de ícone com badge — dimensionadas para
 * os ~393dp de altura útil do Redmi horizontal (controles de 44dp, linhas
 * de 48–56dp, fonte mínima 12sp). Os compostos (banner, KPI, linha genérica,
 * busca, diálogo largo) vivem em Components.kt sobre estes primitivos.
 *
 * Frente A (19 dez 2026, noite): famílias do antigo que seguiam privadas
 * por tela ou ausentes — segmentado com ícones, item de timeline,
 * comparador A×B, barra de proporções, estrelas de nível, switch/slider
 * de ajuste e anel em volta de avatar/escudo. Sem duplicar o que já
 * existe: chip de posição é `PositionChipPm` (TeamComponents), forma é
 * [FormDots], progresso circular rotulado é [RingGauge], cabeçalho com
 * ação é [SectionHeader] e badge de contagem vive em [PmChip]/[PmTabs]/
 * [PmIconButton].
 *
 * Geometria herdada do `GlassSurface` do antigo (raio L = 16dp, borda 1dp em
 * gradiente do acento 0,45 -> 0,05, fundo vertical translúcido com brilho no
 * topo), adaptada ao horizontal e aos temas atuais: nenhuma cor literal,
 * tudo sai de [LocalTokens]/[MaterialTheme]. Fonte mínima 12sp ([PmType.meta])
 * e alvo de toque mínimo de 44dp ([PmLayout.minTouchTarget]) em todo controle.
 */

// Motion tokens da fundação: um ritmo só para tela, gauge e seleção.
private const val MOTION_SCREEN_MS = 300
private const val MOTION_GAUGE_MS = 650
private const val MOTION_SELECT_MS = 220

/** Cor de texto legível sobre um preenchimento de cor arbitrária (clube). */
@Composable
private fun onColorFor(fill: Color): Color {
    val tokens = LocalTokens.current
    return if (fill.luminance() > 0.55f) {
        tokens.background.toComposeColor()
    } else {
        tokens.textPrimary.toComposeColor()
    }
}

/** Cor semântica de um medidor: baixo = erro, médio = alerta, alto = sucesso. */
@Composable
private fun gaugeColor(fraction: Float): Color {
    val tokens = LocalTokens.current
    return when {
        fraction < 0.35f -> tokens.error.toComposeColor()
        fraction < 0.65f -> tokens.warning.toComposeColor()
        else -> tokens.success.toComposeColor()
    }
}

/** Tom semântico compartilhado (pills, banner, KPI, gauges): um só mapa
 * tom -> cor para o app inteiro, em vez das cópias privadas por tela. */
enum class PmTone { NEUTRAL, ACCENT, SUCCESS, WARNING, ERROR }

/** Preenchimento do tom; neutro é superfície elevada, nunca cor inventada. */
@Composable
internal fun PmTone.containerColor(): Color {
    val tokens = LocalTokens.current
    return when (this) {
        PmTone.NEUTRAL -> tokens.surfaceElevated.toComposeColor()
        PmTone.ACCENT -> tokens.accent.toComposeColor()
        PmTone.SUCCESS -> tokens.success.toComposeColor()
        PmTone.WARNING -> tokens.warning.toComposeColor()
        PmTone.ERROR -> tokens.error.toComposeColor()
    }
}

/** Texto legível sobre [containerColor] em qualquer tema (luminância). */
@Composable
internal fun PmTone.contentColor(): Color {
    val tokens = LocalTokens.current
    return when (this) {
        PmTone.NEUTRAL -> tokens.textSecondary.toComposeColor()
        PmTone.ACCENT -> tokens.textOnAccent.toComposeColor()
        else -> onColorFor(containerColor())
    }
}

/** Ícone padrão do tom (banner/pill sem ícone explícito). */
internal fun PmTone.defaultIcon(): ImageVector = when (this) {
    PmTone.NEUTRAL, PmTone.ACCENT -> Icons.Filled.Info
    PmTone.SUCCESS -> Icons.Filled.CheckCircle
    PmTone.WARNING -> Icons.Filled.Warning
    PmTone.ERROR -> Icons.Filled.Error
}

/**
 * Superfície de vidro: gradiente vertical translúcido, brilho radial do
 * acento no canto superior e borda em gradiente — a assinatura visual do
 * antigo, sobre os tokens do tema corrente. Serve de card hero/painel;
 * para card comum continua valendo o `PmCard` de Components.kt.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 16.dp,
    accentColor: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(16.dp)
    // Cor do clube quando dada (hero/detalhe); senão acento do tema.
    val accent = accentColor ?: tokens.accent.toComposeColor()
    var surfaceModifier = modifier.clip(shape)
    if (onClick != null) {
        surfaceModifier = surfaceModifier.clickable(role = Role.Button, onClick = onClick)
    }
    Box(
        modifier = surfaceModifier
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        tokens.textPrimary.toComposeColor().copy(alpha = 0.08f),
                        tokens.surface.toComposeColor().copy(alpha = 0.72f),
                    ),
                ),
            )
            .border(
                BorderStroke(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.45f),
                            accent.copy(alpha = 0.05f),
                        ),
                    ),
                ),
                shape,
            ),
    ) {
        // Brilho vetorial do acento, como a camada radial do antigo.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.14f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/**
 * Chip de filtro/ação: pílula de 44dp, ícone opcional, selecionado em acento.
 * Sem [onClick] é só rótulo (tag), sem alvo de toque fingido.
 */
@Composable
fun PmChip(
    label: String,
    selected: Boolean = false,
    icon: ImageVector? = null,
    count: Int? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(999.dp)
    val background by animateColorAsState(
        targetValue = when {
            !enabled -> tokens.disabledBackground.toComposeColor()
            selected -> tokens.accent.toComposeColor()
            else -> tokens.surface.toComposeColor()
        },
        animationSpec = tween(MOTION_SELECT_MS),
        label = "pmChipBackground",
    )
    val foreground = when {
        !enabled -> tokens.disabledText.toComposeColor()
        selected -> tokens.textOnAccent.toComposeColor()
        else -> tokens.textPrimary.toComposeColor()
    }
    var chipModifier = Modifier
        .heightIn(min = PmLayout.minTouchTarget)
        .clip(shape)
        .background(background)
        .border(
            1.dp,
            if (selected) {
                tokens.accent.toComposeColor()
            } else {
                tokens.border.toComposeColor()
            },
            shape,
        )
    if (onClick != null) {
        chipModifier = chipModifier
            .clickable(role = Role.Button, enabled = enabled, onClick = onClick)
            .semantics {
                this.selected = selected
                if (!enabled) disabled()
            }
    }
    Row(
        modifier = chipModifier.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = PmType.bodyStrong,
            color = foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Contagem ao vivo do filtro (antigo PlayerFilterLiveCount).
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (selected) {
                            tokens.textOnAccent.toComposeColor().copy(alpha = 0.22f)
                        } else {
                            tokens.surfaceElevated.toComposeColor()
                        },
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(
                    text = count.toString(),
                    style = PmType.meta,
                    color = foreground,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Abas segmentadas horizontais: trilho de superfície, aba ativa em pílula de
 * acento animada, cada aba com 44dp de altura e largura dividida por igual.
 */
@Composable
fun PmTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    counts: List<Int?> = emptyList(),
) {
    val tokens = LocalTokens.current
    val railShape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .clip(railShape)
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), railShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            val tabBackground by animateColorAsState(
                targetValue = if (isSelected) {
                    tokens.accent.toComposeColor()
                } else {
                    Color.Transparent
                },
                animationSpec = tween(MOTION_SELECT_MS),
                label = "pmTabBackground",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = PmLayout.minTouchTarget)
                    .clip(railShape)
                    .background(tabBackground)
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .semantics { selected = isSelected }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        style = if (isSelected) PmType.bodyStrong else PmType.body,
                        color = if (isSelected) {
                            tokens.textOnAccent.toComposeColor()
                        } else {
                            tokens.textSecondary.toComposeColor()
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val count = counts.getOrNull(index)
                    if (count != null && count > 0) {
                        Spacer(Modifier.width(5.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) {
                                        tokens.textOnAccent.toComposeColor()
                                            .copy(alpha = 0.22f)
                                    } else {
                                        tokens.error.toComposeColor()
                                    },
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = if (count > 99) "99+" else count.toString(),
                                style = PmType.meta,
                                color = tokens.textOnAccent.toComposeColor(),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Bottom sheet do Material 3 sobre os tokens do tema, sempre expandido (no
 * horizontal a meia altura esconde conteúdo) e com rolagem própria para
 * conteúdo mais alto que a tela. Conteúdo é coluna comum — não aninhar lista
 * preguiçosa dentro.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PmSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalTokens.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = tokens.surface.toComposeColor(),
        contentColor = tokens.textPrimary.toComposeColor(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PmLayout.edgeInset)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (title != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = PmType.blockTitle,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            content()
        }
    }
}

/**
 * Barra medidora animada com rótulo e valor opcional à direita. A cor é
 * semântica pela faixa (erro/alerta/sucesso), como os gauges do antigo.
 */
@Composable
fun GaugeBar(
    label: String,
    fraction: Float,
    valueLabel: String? = null,
    modifier: Modifier = Modifier,
    invert: Boolean = false,
    tone: PmTone? = null,
) {
    val tokens = LocalTokens.current
    val clamped = fraction.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(MOTION_GAUGE_MS),
        label = "gaugeBar",
    )
    // invert: menor é melhor (fadiga, risco); tone fixa a cor semântica.
    val barColor = tone?.containerColor()
        ?: gaugeColor(if (invert) 1f - clamped else clamped)
    Column(
        modifier = modifier.semantics {
            contentDescription = label + (valueLabel?.let { ", $it" } ?: "")
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (valueLabel != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = valueLabel,
                    style = PmType.tableNumber,
                    color = tokens.textPrimary.toComposeColor(),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                barColor.copy(alpha = 0.65f),
                                barColor,
                            ),
                        ),
                    ),
            )
        }
    }
}

/**
 * Anel medidor desenhado em Canvas (confiança da diretoria, força, veredito
 * de proposta), animado, com o valor no centro.
 */
@Composable
fun RingGauge(
    fraction: Float,
    centerLabel: String,
    size: Dp = 72.dp,
    modifier: Modifier = Modifier,
    label: String? = null,
    invert: Boolean = false,
    tone: PmTone? = null,
) {
    val tokens = LocalTokens.current
    val clamped = fraction.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(MOTION_GAUGE_MS),
        label = "ringGauge",
    )
    val arcColor = tone?.containerColor()
        ?: gaugeColor(if (invert) 1f - clamped else clamped)
    val trackColor = tokens.surfaceElevated.toComposeColor()
    Column(
        modifier = modifier.semantics {
            contentDescription = listOfNotNull(label, centerLabel).joinToString(", ")
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val strokeWidth = this.size.minDimension * 0.11f
            val inset = strokeWidth / 2f
            val arcSize = Size(
                this.size.width - strokeWidth,
                this.size.height - strokeWidth,
            )
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            drawArc(
                color = arcColor,
                startAngle = -90f,
                sweepAngle = 360f * animated,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
        }
        Text(
            text = centerLabel,
            style = if (size >= 72.dp) PmType.bigNumber else PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
    }
    if (label != null) {
        Text(
            text = label,
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    }
}

/**
 * Slot de escudo: escudo desenhado em Canvas com as iniciais do clube sobre a
 * cor primária (ou superfície elevada sem cor). É o lugar onde o PNG real
 * entra depois do transporte auditado — troca de imagem, não redesenho.
 * Nunca escudo de outro clube: sem nome, "?".
 */
@Composable
fun CrestSlot(
    name: String?,
    primaryColor: Color? = null,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier,
    secondaryColor: Color? = null,
) {
    val tokens = LocalTokens.current
    val fill = primaryColor ?: tokens.surfaceElevated.toComposeColor()
    val stroke = if (primaryColor != null) {
        tokens.border.toComposeColor()
    } else {
        tokens.accent.toComposeColor().copy(alpha = 0.55f)
    }
    val words = name?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }
    val initials = when {
        words.isNullOrEmpty() -> "?"
        words.size >= 2 -> words.take(2)
            .joinToString("") { it.first().uppercase() }
        else -> words.first().take(2).uppercase()
    }
    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = name ?: "clube sem nome" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val shield = Path().apply {
                moveTo(w * 0.50f, h * 0.02f)
                lineTo(w * 0.90f, h * 0.14f)
                lineTo(w * 0.90f, h * 0.52f)
                cubicTo(
                    w * 0.90f, h * 0.78f,
                    w * 0.72f, h * 0.92f,
                    w * 0.50f, h * 0.98f,
                )
                cubicTo(
                    w * 0.28f, h * 0.92f,
                    w * 0.10f, h * 0.78f,
                    w * 0.10f, h * 0.52f,
                )
                lineTo(w * 0.10f, h * 0.14f)
                close()
            }
            drawPath(path = shield, color = fill)
            // Faixa diagonal na cor secundária do clube, cortada pelo escudo.
            if (secondaryColor != null) {
                clipPath(shield) {
                    val sash = Path().apply {
                        moveTo(w * 0.10f, h * 0.72f)
                        lineTo(w * 0.90f, h * 0.28f)
                        lineTo(w * 0.90f, h * 0.48f)
                        lineTo(w * 0.10f, h * 0.92f)
                        close()
                    }
                    drawPath(path = sash, color = secondaryColor.copy(alpha = 0.85f))
                }
            }
            // Faixa diagonal de brilho, cortada pelo próprio escudo via
            // desenho contido: faixa translúcida sobre o preenchimento.
            drawPath(
                path = shield,
                brush = Brush.linearGradient(
                    colors = listOf(
                        tokens.textPrimary.toComposeColor().copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
            )
            drawPath(
                path = shield,
                color = stroke,
                style = Stroke(width = (w * 0.035f).coerceAtLeast(1.5f)),
            )
        }
        Text(
            text = initials,
            style = when {
                size >= 64.dp -> PmType.blockTitle
                size >= 40.dp -> PmType.bodyStrong
                else -> PmType.meta
            },
            color = onColorFor(fill),
            maxLines = 1,
        )
    }
}

/**
 * Forma recente: V verde, E cinza, D vermelho — a `FormDotsRow` do antigo.
 * Caractere fora de V/E/D sai em borda neutra, sem inventar resultado.
 */
@Composable
fun FormDots(
    results: List<Char>,
    modifier: Modifier = Modifier,
    dotSize: Dp = 22.dp,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier.semantics {
            contentDescription = "Forma recente: " +
                results.joinToString(", ") { it.toString() }
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        results.forEach { result ->
            val fill = when (result.uppercaseChar()) {
                'V' -> tokens.success.toComposeColor()
                'D' -> tokens.error.toComposeColor()
                'E' -> tokens.surfaceElevated.toComposeColor()
                else -> tokens.border.toComposeColor()
            }
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(fill),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = result.uppercaseChar().toString(),
                    style = PmType.meta,
                    color = if (result.uppercaseChar() == 'E') {
                        tokens.textSecondary.toComposeColor()
                    } else {
                        onColorFor(fill)
                    },
                )
            }
        }
    }
}

/** Cabeçalho de seção: ícone opcional em acento, título e fio que esmaece. */
@Composable
fun SectionHeader(
    title: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Column {
            Text(
                text = title,
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            tokens.border.toComposeColor(),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .heightIn(min = PmLayout.minTouchTarget)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    style = PmType.bodyStrong,
                    color = tokens.accent.toComposeColor(),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Transição de tela: ao trocar [key], o conteúdo entra com fade + deslize
 * horizontal curto e o anterior sai no sentido oposto. O remaster tinha zero
 * animação de tela; este é o movimento padrão de navegação da onda 0.
 */
@Composable
fun AnimatedScreen(
    key: Any,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedContent(
        targetState = key,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(tween(MOTION_SCREEN_MS)) +
                slideInHorizontally(tween(MOTION_SCREEN_MS)) { it / 12 })
                .togetherWith(
                    fadeOut(tween(MOTION_SCREEN_MS * 2 / 3)) +
                        slideOutHorizontally(tween(MOTION_SCREEN_MS)) { -it / 12 },
                )
        },
        label = "animatedScreen",
    ) {
        content()
    }
}

/**
 * Fundo adaptativo com a cor do clube: gradiente diagonal da cor primária
 * esmaecendo para o fundo do tema, com brilho radial no topo. Sem cor, cai
 * para fundo -> superfície do tema — nunca cor inventada de clube.
 */
@Composable
fun ClubTintBackground(
    primary: Color?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalTokens.current
    val background = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = if (primary != null) {
                    listOf(
                        primary.copy(alpha = 0.38f),
                        primary.copy(alpha = 0.12f),
                        background,
                    )
                } else {
                    listOf(
                        tokens.surface.toComposeColor(),
                        background,
                    )
                },
                start = Offset.Zero,
                end = Offset.Infinite,
            ),
        ),
    ) {
        if (primary != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                primary.copy(alpha = 0.20f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }
        content()
    }
}

// ------------------------------------------------- primitivos transportados
// Famílias do antigo que viviam privadas/duplicadas por tela (PmPill 52
// refs, MessagePillPm, OptionCellPm, LoadingBar) ou faltavam (tendência,
// divisor rotulado, skeleton, stepper, ícone com badge). Nome StatusPill
// (não PmPill) para não colidir/ambiguar com a cópia privada existente em
// ClubMarketScreens até a migração dela pelo coordenador.

/**
 * Pill de estado/rótulo sem clique (lesionado, shortlist, impacto, status
 * de proposta — `ProfileStatusPill`/`InboxImpactPill` do antigo). Altura
 * compacta de rótulo; ação continua sendo [PmChip]/botão de 44dp.
 */
@Composable
fun StatusPill(
    text: String,
    tone: PmTone = PmTone.NEUTRAL,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    val foreground = tone.contentColor()
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tone.containerColor())
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = text,
            style = PmType.meta,
            color = foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Pill de tendência: variação com sinal e seta (evolução de atributo,
 * posição na tabela, finanças). Zero é neutro; [invert] quando subir é
 * ruim (dívida, gols sofridos). [suffix] ex.: " pos", "%".
 */
@Composable
fun TrendPill(
    delta: Int,
    modifier: Modifier = Modifier,
    suffix: String = "",
    invert: Boolean = false,
) {
    val good = if (invert) delta < 0 else delta > 0
    val tone = when {
        delta == 0 -> PmTone.NEUTRAL
        good -> PmTone.SUCCESS
        else -> PmTone.ERROR
    }
    val icon = when {
        delta > 0 -> Icons.Filled.KeyboardArrowUp
        delta < 0 -> Icons.Filled.KeyboardArrowDown
        else -> Icons.Filled.Remove
    }
    val signed = if (delta > 0) "+$delta" else delta.toString()
    StatusPill(
        text = signed + suffix,
        tone = tone,
        icon = icon,
        modifier = modifier.semantics {
            contentDescription = "Variação $signed$suffix"
        },
    )
}

/** Divisor com rótulo central (grupos em sheet/diálogo/formulário). */
@Composable
fun LabeledDivider(
    label: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(tokens.border.toComposeColor()),
        )
        Text(
            text = label.uppercase(),
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(tokens.border.toComposeColor()),
        )
    }
}

/**
 * Bloco skeleton pulsante para carregamento real (holder ocupado), sem
 * dado falso: superfície elevada com alfa animado. [height] padrão de
 * linha de lista; compor 2–3 para simular a lista que vem.
 */
@Composable
fun PmSkeleton(
    modifier: Modifier = Modifier,
    height: Dp = PmLayout.listRowHeight,
) {
    val tokens = LocalTokens.current
    val transition = rememberInfiniteTransition(label = "pmSkeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pmSkeletonAlpha",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(PmLayout.cardRadius))
            .background(
                tokens.surfaceElevated.toComposeColor().copy(alpha = alpha),
            )
            .semantics { contentDescription = "Carregando" },
    )
}

/** Estado de carregamento nomeado: spinner + etapa real, nunca mudo. */
@Composable
fun LoadingState(
    label: String = "Carregando…",
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            color = tokens.accent.toComposeColor(),
            strokeWidth = 2.5.dp,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Stepper compacto de fluxo em etapas (criação, proposta encenada):
 * segmentos preenchidos até a etapa atual + rótulo opcional "2 de 4".
 * [currentStep] é 1-based e limitado ao intervalo válido.
 */
@Composable
fun PmStepper(
    currentStep: Int,
    totalSteps: Int,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val tokens = LocalTokens.current
    val total = totalSteps.coerceAtLeast(1)
    val current = currentStep.coerceIn(1, total)
    Column(
        modifier = modifier.semantics {
            contentDescription = label ?: "Etapa $current de $total"
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(total) { index ->
                val filled = index < current
                val segmentColor by animateColorAsState(
                    targetValue = if (filled) {
                        tokens.accent.toComposeColor()
                    } else {
                        tokens.surfaceElevated.toComposeColor()
                    },
                    animationSpec = tween(MOTION_SELECT_MS),
                    label = "pmStepperSegment",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(segmentColor),
                )
            }
        }
        if (label != null) {
            Text(
                text = label,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Célula de opção em grade (instruções táticas, foco de treino, presets):
 * 44dp, rótulo em até 2 linhas, selecionada em acento. Substitui fileiras
 * de chips que estouravam a altura do Redmi deitado.
 */
@Composable
fun PmOptionCell(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(10.dp)
    val background by animateColorAsState(
        targetValue = when {
            !enabled -> tokens.disabledBackground.toComposeColor()
            selected -> tokens.accent.toComposeColor()
            else -> tokens.surface.toComposeColor()
        },
        animationSpec = tween(MOTION_SELECT_MS),
        label = "pmOptionCellBackground",
    )
    Box(
        modifier = modifier
            .heightIn(min = PmLayout.minTouchTarget)
            .clip(shape)
            .background(background)
            .border(
                1.dp,
                if (selected && enabled) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.border.toComposeColor()
                },
                shape,
            )
            .clickable(role = Role.Button, enabled = enabled, onClick = onClick)
            .semantics {
                this.selected = selected
                if (!enabled) disabled()
            }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = PmType.bodyStrong,
            color = when {
                !enabled -> tokens.disabledText.toComposeColor()
                selected -> tokens.textOnAccent.toComposeColor()
                else -> tokens.textPrimary.toComposeColor()
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/**
 * Botão de ícone de 44dp com badge opcional (topbar/drawer/ações de card):
 * superfície, selecionado em acento, contagem real no canto. Sem badge
 * quando [badgeCount] é nulo ou zero — nada de ponto decorativo.
 */
@Composable
fun PmIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    badgeCount: Int? = null,
) {
    val tokens = LocalTokens.current
    Box(modifier = modifier.size(PmLayout.minTouchTarget)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    when {
                        !enabled -> tokens.disabledBackground.toComposeColor()
                        selected -> tokens.accent.toComposeColor()
                        else -> tokens.surface.toComposeColor()
                    },
                )
                .border(
                    1.dp,
                    if (selected && enabled) {
                        tokens.accent.toComposeColor()
                    } else {
                        tokens.border.toComposeColor()
                    },
                    CircleShape,
                )
                .clickable(role = Role.Button, enabled = enabled, onClick = onClick)
                .semantics {
                    this.contentDescription = contentDescription
                    this.selected = selected
                    if (!enabled) disabled()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    !enabled -> tokens.disabledText.toComposeColor()
                    selected -> tokens.textOnAccent.toComposeColor()
                    else -> tokens.textPrimary.toComposeColor()
                },
                modifier = Modifier.size(20.dp),
            )
        }
        if (badgeCount != null && badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(tokens.error.toComposeColor())
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                    style = PmType.meta,
                    color = tokens.textOnAccent.toComposeColor(),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Fechar padrão de banner/diálogo/sheet: alvo de 44dp, ícone de 18dp. */
@Composable
internal fun PmCloseButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Box(
        modifier = modifier
            .size(PmLayout.minTouchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = null,
            tint = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
    }
}

// ------------------------------------------- famílias do antigo (frente A)
// Segmentado com ícones, timeline, comparador, proporções, estrelas,
// switch/slider e anel de avatar: no antigo eram famílias próprias
// (SegmentedSwitch, TimelineEventItem, StatComparisonRow, InstructionSlider,
// nível em estrelas da comissão); no remaster viviam privados por tela
// (SpeedSelector da partida, eventos desenhados à mão, WinDrawLossBarPm)
// ou não existiam (0 switch, 0 slider). Dados sempre por parâmetro.

/**
 * Segmentado de ajuste com ícone opcional por opção (velocidade da
 * partida, modo de visão, Reservas/Fora, pausa automática): trilho de
 * 44dp, opção ativa em pílula de acento. É controle de ajuste, não
 * navegação — para trocar de aba continua valendo [PmTabs] (com badge).
 * [icons] é paralelo a [labels]; entrada nula/ausente sai só com texto.
 */
@Composable
fun PmSegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icons: List<ImageVector?> = emptyList(),
    enabled: Boolean = true,
) {
    if (labels.isEmpty()) return
    val tokens = LocalTokens.current
    val railShape = RoundedCornerShape(999.dp)
    val selected = selectedIndex.coerceIn(0, labels.lastIndex)
    Row(
        modifier = modifier
            .clip(railShape)
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), railShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selected
            val segmentBackground by animateColorAsState(
                targetValue = when {
                    isSelected && enabled -> tokens.accent.toComposeColor()
                    isSelected -> tokens.disabledBackground.toComposeColor()
                    else -> Color.Transparent
                },
                animationSpec = tween(MOTION_SELECT_MS),
                label = "pmSegmentedBackground",
            )
            val foreground = when {
                !enabled -> tokens.disabledText.toComposeColor()
                isSelected -> tokens.textOnAccent.toComposeColor()
                else -> tokens.textSecondary.toComposeColor()
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = PmLayout.minTouchTarget)
                    .clip(railShape)
                    .background(segmentBackground)
                    .clickable(
                        role = Role.Tab,
                        enabled = enabled,
                    ) { onSelect(index) }
                    .semantics {
                        this.selected = isSelected
                        if (!enabled) disabled()
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val icon = icons.getOrNull(index)
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = foreground,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = label,
                        style = if (isSelected) {
                            PmType.bodyStrong
                        } else {
                            PmType.body
                        },
                        color = foreground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Estado de um item de [PmTimelineItem] na linha do tempo. */
enum class PmTimelineState { DONE, CURRENT, UPCOMING }

/**
 * Item de timeline com trilho contínuo (eventos da partida, marcos do
 * calendário, histórico de transferências/carreira): marcador à esquerda
 * (minuto, data), ponto/ícone no trilho e título + metadado. Quem chama
 * passa [isFirst]/[isLast] da lista real para o fio não vazar nas pontas;
 * [PmTimelineState.UPCOMING] esmaece sem esconder o texto — esconder
 * lance não assistido é decisão de quem chama, não do componente.
 * Altura mínima de 48dp; clique só quando [onClick] existe.
 */
@Composable
fun PmTimelineItem(
    markerLabel: String,
    title: String,
    modifier: Modifier = Modifier,
    meta: String? = null,
    icon: ImageVector? = null,
    tone: PmTone = PmTone.ACCENT,
    state: PmTimelineState = PmTimelineState.DONE,
    isFirst: Boolean = false,
    isLast: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val upcoming = state == PmTimelineState.UPCOMING
    val dotColor = if (upcoming) {
        tokens.border.toComposeColor()
    } else {
        tone.containerColor()
    }
    var rowModifier = modifier
        .fillMaxWidth()
        .height(IntrinsicSize.Min)
        .heightIn(min = PmLayout.listRowCompactHeight)
        .clip(RoundedCornerShape(10.dp))
    if (onClick != null) {
        rowModifier = rowModifier.clickable(role = Role.Button, onClick = onClick)
    }
    Row(
        modifier = rowModifier
            .padding(horizontal = 8.dp)
            .semantics {
                contentDescription = listOfNotNull(markerLabel, title, meta)
                    .joinToString(", ")
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = markerLabel,
            style = PmType.tableNumber,
            color = if (upcoming) {
                tokens.textSecondary.toComposeColor()
            } else {
                tokens.accent.toComposeColor()
            },
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
        )
        Spacer(Modifier.width(8.dp))
        // Trilho: fio acima/abaixo do ponto, cortado nas pontas da lista.
        Column(
            modifier = Modifier.fillMaxHeight().width(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .width(2.dp)
                    .background(
                        if (isFirst) {
                            Color.Transparent
                        } else {
                            tokens.border.toComposeColor()
                        },
                    ),
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (state == PmTimelineState.CURRENT) {
                            dotColor
                        } else {
                            dotColor.copy(alpha = 0.16f)
                        },
                    )
                    .border(
                        if (state == PmTimelineState.CURRENT) 2.dp else 1.dp,
                        dotColor,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (state == PmTimelineState.CURRENT) {
                            tone.contentColor()
                        } else {
                            dotColor
                        },
                        modifier = Modifier.size(14.dp),
                    )
                } else {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (state == PmTimelineState.CURRENT) {
                                    tone.contentColor()
                                } else {
                                    dotColor
                                },
                            ),
                    )
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .width(2.dp)
                    .background(
                        if (isLast) {
                            Color.Transparent
                        } else {
                            tokens.border.toComposeColor()
                        },
                    ),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = if (state == PmTimelineState.CURRENT) {
                    PmType.bodyStrong
                } else {
                    PmType.body
                },
                color = if (upcoming) {
                    tokens.textSecondary.toComposeColor()
                } else {
                    tokens.textPrimary.toComposeColor()
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta != null) {
                Text(
                    text = meta,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Comparador A×B em uma linha de 28dp (estatísticas da partida,
 * pré-jogo, alvo × titular): valor, barra espelhada, rótulo central,
 * barra, valor — a `StatComparisonRow` do antigo, promovida da cópia
 * privada da partida. Barras normalizadas pelo maior dos dois (0×0 sai
 * só o trilho); [leftLabel]/[rightLabel] já formatados por quem chama
 * (decimal, %, €), cores dos clubes quando a tela as conhece.
 */
@Composable
fun PmCompareBar(
    label: String,
    leftValue: Float,
    rightValue: Float,
    leftLabel: String,
    rightLabel: String,
    modifier: Modifier = Modifier,
    leftColor: Color? = null,
    rightColor: Color? = null,
) {
    val tokens = LocalTokens.current
    fun clean(value: Float): Float =
        if (value.isFinite()) value.coerceAtLeast(0f) else 0f
    val left = clean(leftValue)
    val right = clean(rightValue)
    val maxValue = maxOf(left, right)
    val leftRatio by animateFloatAsState(
        targetValue = if (maxValue > 0f) left / maxValue else 0f,
        animationSpec = tween(MOTION_GAUGE_MS),
        label = "pmCompareLeft",
    )
    val rightRatio by animateFloatAsState(
        targetValue = if (maxValue > 0f) right / maxValue else 0f,
        animationSpec = tween(MOTION_GAUGE_MS),
        label = "pmCompareRight",
    )
    val leftFill = leftColor ?: tokens.accent.toComposeColor()
    val rightFill = rightColor ?: tokens.warning.toComposeColor()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .semantics {
                contentDescription = "$label: $leftLabel a $rightLabel"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = leftLabel,
            style = PmType.bodyStrong,
            color = if (left > right) {
                leftFill
            } else {
                tokens.textPrimary.toComposeColor()
            },
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(48.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (leftRatio > 0f) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(leftRatio.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(999.dp))
                        .background(leftFill),
                )
            }
        }
        Text(
            text = label,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(118.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (rightRatio > 0f) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(rightRatio.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(999.dp))
                        .background(rightFill),
                )
            }
        }
        Text(
            text = rightLabel,
            style = PmType.bodyStrong,
            color = if (right > left) {
                rightFill
            } else {
                tokens.textPrimary.toComposeColor()
            },
            maxLines = 1,
            modifier = Modifier.width(48.dp),
        )
    }
}

/** Parte de uma [PmProportionBar]: valor real, cor e rótulo opcional. */
data class PmProportionPart(
    val value: Float,
    val color: Color,
    val label: String? = null,
)

/**
 * Barra de proporções reais (V/E/D da carreira, entradas×saídas das
 * finanças, posse/território, peso salarial no orçamento): segmentos
 * animados na proporção dos valores, com legenda ponto+rótulo+% quando
 * alguma parte tem rótulo. Total zero/ausente sai só o trilho, sem
 * percentagem inventada.
 */
@Composable
fun PmProportionBar(
    parts: List<PmProportionPart>,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp,
) {
    val tokens = LocalTokens.current
    val cleanParts = parts.map { part ->
        part.copy(
            value = if (part.value.isFinite()) {
                part.value.coerceAtLeast(0f)
            } else {
                0f
            },
        )
    }
    val total = cleanParts.sumOf { it.value.toDouble() }.toFloat()
    val description = cleanParts
        .filter { it.label != null }
        .joinToString(", ") { part ->
            val percent = if (total > 0f) {
                (part.value / total * 100f).toInt()
            } else {
                0
            }
            "${part.label} $percent%"
        }
    Column(
        modifier = if (description.isEmpty()) {
            modifier
        } else {
            modifier.semantics { contentDescription = description }
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            if (total > 0f) {
                cleanParts.forEachIndexed { index, part ->
                    key(index) {
                        val share by animateFloatAsState(
                            targetValue = part.value / total,
                            animationSpec = tween(MOTION_GAUGE_MS),
                            label = "pmProportionShare",
                        )
                        if (share > 0f) {
                            Box(
                                Modifier
                                    .weight(share.coerceAtLeast(0.001f))
                                    .fillMaxHeight()
                                    .background(part.color),
                            )
                        }
                    }
                }
            }
        }
        if (total > 0f && cleanParts.any { it.label != null }) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                cleanParts.filter { it.label != null }.forEach { part ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(part.color),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "${part.label} " +
                                "${(part.value / total * 100f).toInt()}%",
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
}

/**
 * Nível em estrelas com meia estrela (qualidade da comissão/olheiro,
 * instalações, base, reputação): [value] na escala de [max], fora da
 * escala é limitado, nunca arredondado para cima em silêncio — a fração
 * aparece cortada na estrela. Só leitura; ajustar valor é slider/stepper.
 */
@Composable
fun RatingStars(
    value: Float,
    modifier: Modifier = Modifier,
    max: Int = 5,
    starSize: Dp = 18.dp,
    label: String? = null,
) {
    val tokens = LocalTokens.current
    val total = max.coerceAtLeast(1)
    val clean = if (value.isFinite()) value else 0f
    val clamped = clean.coerceIn(0f, total.toFloat())
    val valueText = if (clamped % 1f == 0f) {
        clamped.toInt().toString()
    } else {
        "%.1f".format(clamped).replace('.', ',')
    }
    Row(
        modifier = modifier.semantics {
            contentDescription =
                listOfNotNull(label, "$valueText de $total").joinToString(": ")
        },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { index ->
            val fill = (clamped - index).coerceIn(0f, 1f)
            Box(Modifier.size(starSize)) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = tokens.surfaceElevated.toComposeColor(),
                    modifier = Modifier.size(starSize),
                )
                if (fill > 0f) {
                    Box(
                        Modifier
                            .width(starSize * fill)
                            .height(starSize)
                            .clipToBounds(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = tokens.warning.toComposeColor(),
                            modifier = Modifier.size(starSize),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Linha de ajuste liga/desliga de 52dp (configurações, pausa automática
 * da partida, opções do editor): ícone opcional, título + metadado e
 * switch do tema. Sem fundo próprio — mora dentro de `PmCard`/sheet.
 * A linha inteira alterna; desabilitada declara o estado, não some.
 */
@Composable
fun PmSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    meta: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                role = Role.Switch,
                enabled = enabled,
            ) { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .semantics {
                contentDescription =
                    listOfNotNull(title, meta).joinToString(". ")
                if (!enabled) disabled()
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.disabledText.toComposeColor()
                },
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = PmType.bodyStrong,
                color = if (enabled) {
                    tokens.textPrimary.toComposeColor()
                } else {
                    tokens.disabledText.toComposeColor()
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta != null) {
                Text(
                    text = meta,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = tokens.textOnAccent.toComposeColor(),
                checkedTrackColor = tokens.accent.toComposeColor(),
                uncheckedThumbColor = tokens.textSecondary.toComposeColor(),
                uncheckedTrackColor = tokens.surfaceElevated.toComposeColor(),
                uncheckedBorderColor = tokens.border.toComposeColor(),
                disabledCheckedThumbColor =
                    tokens.disabledText.toComposeColor(),
                disabledCheckedTrackColor =
                    tokens.disabledBackground.toComposeColor(),
                disabledUncheckedThumbColor =
                    tokens.disabledText.toComposeColor(),
                disabledUncheckedTrackColor =
                    tokens.disabledBackground.toComposeColor(),
            ),
        )
    }
}

/**
 * Linha de slider de ajuste (instrução tática do antigo, filtro de
 * atributo do olheiro, velocidade/volume em configurações): rótulo +
 * valor formatado em cima, trilho embaixo — ~68dp no total, sem fundo
 * próprio (mora em `PmCard`/sheet). [onValueChangeFinished] é o ponto
 * de despachar comando ao núcleo; [onValueChange] só move o estado de
 * UI, para não disparar comando a cada pixel arrastado.
 */
@Composable
fun PmSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueLabel: String,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    meta: String? = null,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val clean = if (value.isFinite()) value else valueRange.start
    Column(
        modifier = modifier.semantics {
            contentDescription = "$label: $valueLabel"
            if (!enabled) disabled()
        },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = PmType.body,
                    color = if (enabled) {
                        tokens.textSecondary.toComposeColor()
                    } else {
                        tokens.disabledText.toComposeColor()
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta != null) {
                    Text(
                        text = meta,
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            StatusPill(
                text = valueLabel,
                tone = if (enabled) PmTone.ACCENT else PmTone.NEUTRAL,
            )
        }
        Slider(
            value = clean.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps.coerceAtLeast(0),
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
            colors = SliderDefaults.colors(
                thumbColor = tokens.accent.toComposeColor(),
                activeTrackColor = tokens.accent.toComposeColor(),
                inactiveTrackColor = tokens.surfaceElevated.toComposeColor(),
                disabledThumbColor = tokens.disabledText.toComposeColor(),
                disabledActiveTrackColor =
                    tokens.disabledBackground.toComposeColor(),
                disabledInactiveTrackColor =
                    tokens.surfaceElevated.toComposeColor(),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(PmLayout.minTouchTarget),
        )
    }
}

/**
 * Anel medidor em volta de avatar/escudo/miniface (condição/moral no
 * perfil, qualidade na comissão, confiança junto ao treinador): arco
 * animado de [fraction] sobre trilho, conteúdo no centro. Diferente de
 * [RingGauge], que põe o número no centro — aqui o centro é a identidade
 * e quem chama dimensiona o conteúdo para [size] menos ~10dp de anel.
 * Cor semântica pela faixa, ou [tone] fixo; [invert] quando menor é
 * melhor (fadiga, risco).
 */
@Composable
fun AvatarRing(
    fraction: Float,
    size: Dp,
    modifier: Modifier = Modifier,
    tone: PmTone? = null,
    invert: Boolean = false,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalTokens.current
    val clean = if (fraction.isFinite()) fraction else 0f
    val clamped = clean.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(MOTION_GAUGE_MS),
        label = "avatarRing",
    )
    val arcColor = tone?.containerColor()
        ?: gaugeColor(if (invert) 1f - clamped else clamped)
    val trackColor = tokens.surfaceElevated.toComposeColor()
    Box(
        modifier = modifier
            .size(size)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val strokeWidth = (this.size.minDimension * 0.055f)
                .coerceAtLeast(3f)
            val inset = strokeWidth / 2f
            val arcSize = Size(
                this.size.width - strokeWidth,
                this.size.height - strokeWidth,
            )
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            if (animated > 0f) {
                drawArc(
                    color = arcColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(
                        width = strokeWidth,
                        cap = StrokeCap.Round,
                    ),
                )
            }
        }
        Box(
            modifier = Modifier.padding(5.dp),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}
