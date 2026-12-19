package com.kaiser.promanager.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.model.BoardInterviewOption
import com.kaiser.promanager.core.model.BoardInterviewQuestion
import com.kaiser.promanager.core.model.BoardInterviewTopic
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.presentation.career.CareerCreationDraft
import com.kaiser.promanager.core.presentation.career.CareerCreationEngine
import com.kaiser.promanager.core.presentation.career.CareerCreationResult
import com.kaiser.promanager.core.presentation.career.CareerCreationStep
import com.kaiser.promanager.core.presentation.career.ClubSummary
import com.kaiser.promanager.core.presentation.saves.SaveMetadata
import com.kaiser.promanager.core.presentation.saves.SaveSlotId
import com.kaiser.promanager.core.presentation.saves.SaveSlotState
import com.kaiser.promanager.core.presentation.theme.AvatarAxis
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarSelection
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Fora da carreira: carregamento, menu, slots e criação de carreira.
 * Relatório de playtest do Kaiser (19/12/2026), itens 1-9: identidade
 * melhorada na mesma ideia, fundo do Pro Manager antigo
 * (`AdaptiveCareerBackground` adaptado ao horizontal), menu sem
 * informação oculta, criação do treinador completa do antigo com
 * avatar desenhado refletindo as escolhas, sem tema na criação, clubes
 * em grid 3x3 glass com navegação entre ligas, sem wizard superior,
 * entrevista do presidente em chat inteiro (perguntas/respostas do
 * núcleo, encenação do antigo) e pós-entrevista com pré-temporada e
 * apresentação do Estadual sobre dados reais.
 */

/**
 * Fundo do Pro Manager antigo (`AdaptiveCareerBackground`), adaptado ao
 * horizontal e aos temas: gradiente vertical fundo -> superfície,
 * brilho radial do acento no canto superior direito e linhas táticas
 * de campo em acento translúcido (linha do meio vertical, círculo
 * central, áreas esquerda/direita). [primary] tinge o brilho com a cor
 * real do clube quando existe; sem clube, o acento do tema.
 */
@Composable
private fun OldBackground(
    modifier: Modifier = Modifier,
    primary: Color? = null,
    showPitchLines: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalTokens.current
    val glow = primary ?: tokens.accent.toComposeColor()
    val lineColor = tokens.accent.toComposeColor().copy(alpha = 0.16f)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        tokens.background.toComposeColor(),
                        tokens.surface.toComposeColor(),
                    ),
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            // Brilho radial no canto superior direito (antigo: 0,18).
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glow.copy(alpha = 0.18f),
                        glow.copy(alpha = 0f),
                    ),
                    center = Offset(w * 0.88f, 0f),
                    radius = maxOf(w, h) * 0.55f,
                ),
            )
            if (!showPitchLines) return@Canvas
            val stroke = 1.dp.toPx()
            val center = Offset(w / 2f, h / 2f)
            // Linha do meio vertical, de ponta a ponta.
            drawLine(
                color = lineColor,
                start = Offset(center.x, 0f),
                end = Offset(center.x, h),
                strokeWidth = stroke,
            )
            // Círculo central e ponto.
            drawCircle(
                color = lineColor,
                radius = 70.dp.toPx(),
                center = center,
                style = Stroke(width = stroke),
            )
            drawCircle(
                color = tokens.accent.toComposeColor().copy(alpha = 0.30f),
                radius = 2.dp.toPx(),
                center = center,
            )
            // Áreas esquerda/direita (58dp x 140dp, encostadas na borda).
            val boxW = 58.dp.toPx().coerceAtMost(w * 0.2f)
            val boxH = 140.dp.toPx().coerceAtMost(h)
            val boxTop = center.y - boxH / 2f
            val boxBottom = center.y + boxH / 2f
            drawPath(
                path = Path().apply {
                    moveTo(0f, boxTop)
                    lineTo(boxW, boxTop)
                    lineTo(boxW, boxBottom)
                    lineTo(0f, boxBottom)
                },
                color = lineColor,
                style = Stroke(width = stroke),
            )
            drawPath(
                path = Path().apply {
                    moveTo(w, boxTop)
                    lineTo(w - boxW, boxTop)
                    lineTo(w - boxW, boxBottom)
                    lineTo(w, boxBottom)
                },
                color = lineColor,
                style = Stroke(width = stroke),
            )
        }
        content()
    }
}

/**
 * Sinal do campo horizontal, mesma geometria melhorada do ícone
 * (campo arredondado com faixas de corte, áreas, linha do meio,
 * círculo central, trajetória e bola volt com gomo). [progress] 0..1
 * desenha as linhas; 1 é o sinal fechado. Sem texto.
 */
@Composable
fun PitchMark(width: Dp = 260.dp, progress: Float = 1f) {
    val tokens = LocalTokens.current
    val pitch = tokens.pitch.toComposeColor()
    val line = tokens.pitchLine.toComposeColor()
    val accent = tokens.accent.toComposeColor()
    val p = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = Modifier
            .width(width)
            .height(width * 0.46f),
    ) {
        val stroke = size.height * 0.055f
        val inset = stroke / 2f
        val fieldSize = Size(size.width - stroke, size.height - stroke)
        val corner = CornerRadius(size.height * 0.14f)
        val fieldPath = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = inset,
                    top = inset,
                    right = size.width - inset,
                    bottom = size.height - inset,
                    cornerRadius = corner,
                ),
            )
        }
        // Gramado com faixas de corte alternadas, recortado no campo.
        clipPath(fieldPath) {
            drawRect(color = pitch.copy(alpha = p), size = size)
            val band = size.width / 6f
            for (i in 0 until 6 step 2) {
                drawRect(
                    color = line.copy(alpha = 0.07f * p),
                    topLeft = Offset(band * i, 0f),
                    size = Size(band, size.height),
                )
            }
            drawRect(
                color = line.copy(alpha = 0.08f * p),
                size = Size(size.width, size.height * 0.3f),
            )
        }
        drawRoundRect(
            color = line.copy(alpha = (p * 1.6f).coerceAtMost(1f) * 0.92f),
            topLeft = Offset(inset, inset),
            size = fieldSize,
            cornerRadius = corner,
            style = Stroke(width = stroke),
        )
        // Áreas esquerda/direita.
        val boxAlpha = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
        if (boxAlpha > 0f) {
            val boxW = size.width * 0.16f
            val boxH = size.height * 0.52f
            val boxTop = (size.height - boxH) / 2f
            val thin = stroke * 0.65f
            drawPath(
                path = Path().apply {
                    moveTo(inset, boxTop)
                    lineTo(inset + boxW, boxTop)
                    lineTo(inset + boxW, boxTop + boxH)
                    lineTo(inset, boxTop + boxH)
                },
                color = line.copy(alpha = 0.8f * boxAlpha),
                style = Stroke(width = thin),
            )
            drawPath(
                path = Path().apply {
                    moveTo(size.width - inset, boxTop)
                    lineTo(size.width - inset - boxW, boxTop)
                    lineTo(size.width - inset - boxW, boxTop + boxH)
                    lineTo(size.width - inset, boxTop + boxH)
                },
                color = line.copy(alpha = 0.8f * boxAlpha),
                style = Stroke(width = thin),
            )
        }
        // Linha do meio, crescendo do centro.
        val halfLine = (size.height / 2f - inset) * p
        drawLine(
            color = line.copy(alpha = 0.92f),
            start = Offset(size.width / 2f, size.height / 2f - halfLine),
            end = Offset(size.width / 2f, size.height / 2f + halfLine),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        // Círculo central desenhando-se.
        val radius = size.height * 0.30f
        drawArc(
            color = line.copy(alpha = 0.92f),
            startAngle = -90f,
            sweepAngle = 360f * p,
            useCenter = false,
            topLeft = Offset(
                size.width / 2f - radius,
                size.height / 2f - radius,
            ),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        // Trajetória da jogada e bola volt deslocada, no fim do desenho.
        val ballAlpha = ((p - 0.6f) / 0.4f).coerceIn(0f, 1f)
        if (ballAlpha > 0f) {
            val ballCenter = Offset(size.width * 0.685f, size.height * 0.34f)
            val ballRadius = size.height * 0.105f
            drawPath(
                path = Path().apply {
                    moveTo(size.width * 0.38f, size.height * 0.78f)
                    quadraticBezierTo(
                        size.width * 0.55f,
                        size.height * 0.66f,
                        ballCenter.x - ballRadius * 0.8f,
                        ballCenter.y + ballRadius * 0.6f,
                    )
                },
                color = accent.copy(alpha = 0.55f * ballAlpha),
                style = Stroke(
                    width = stroke * 0.55f,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(size.height * 0.07f, size.height * 0.055f),
                    ),
                ),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.35f * ballAlpha),
                        accent.copy(alpha = 0f),
                    ),
                    center = ballCenter,
                    radius = ballRadius * 2.4f,
                ),
                radius = ballRadius * 2.4f,
                center = ballCenter,
            )
            drawCircle(
                color = accent.copy(alpha = ballAlpha),
                radius = ballRadius,
                center = ballCenter,
            )
            // Gomo escuro e brilho da bola.
            drawCircle(
                color = pitch.copy(alpha = ballAlpha),
                radius = ballRadius * 0.34f,
                center = ballCenter,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.9f * ballAlpha),
                radius = ballRadius * 0.2f,
                center = Offset(
                    ballCenter.x - ballRadius * 0.42f,
                    ballCenter.y - ballRadius * 0.42f,
                ),
            )
        }
    }
}

/**
 * Barra de carregamento melhorada na mesma ideia da anterior (fio de
 * acento crescendo sob a logo): trilho arredondado, preenchimento em
 * gradiente do acento com a bola na ponta e, depois que a logo fecha,
 * um brilho correndo o trilho enquanto o boot real continua — sem
 * porcentagem inventada.
 */
@Composable
private fun LoadingBar(progress: Float, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    val accent = tokens.accent.toComposeColor()
    val p = progress.coerceIn(0f, 1f)
    val transition = rememberInfiniteTransition(label = "loadingShimmer")
    val shimmer by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "loadingShimmerPos",
    )
    Canvas(modifier = modifier.width(340.dp).height(18.dp)) {
        val trackH = 6.dp.toPx()
        val trackTop = (size.height - trackH) / 2f
        val corner = CornerRadius(trackH / 2f)
        drawRoundRect(
            color = tokens.surfaceElevated.toComposeColor(),
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackH),
            cornerRadius = corner,
        )
        drawRoundRect(
            color = tokens.border.toComposeColor(),
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackH),
            cornerRadius = corner,
            style = Stroke(width = 1.dp.toPx()),
        )
        val fillW = size.width * p
        if (fillW > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(accent.copy(alpha = 0.55f), accent),
                    startX = 0f,
                    endX = size.width,
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(fillW, trackH),
                cornerRadius = corner,
            )
        }
        if (p >= 1f) {
            // Brilho correndo enquanto o carregamento real não termina.
            val glowW = size.width * 0.35f
            val glowX = shimmer * size.width - glowW / 2f
            clipPath(
                Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            left = 0f,
                            top = trackTop,
                            right = size.width,
                            bottom = trackTop + trackH,
                            cornerRadius = corner,
                        ),
                    )
                },
            ) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.45f),
                            Color.Transparent,
                        ),
                        startX = glowX,
                        endX = glowX + glowW,
                    ),
                    topLeft = Offset(glowX, trackTop),
                    size = Size(glowW, trackH),
                )
            }
        }
        // Bola na ponta do preenchimento.
        val ballR = 7.dp.toPx()
        val ballCenter = Offset(
            fillW.coerceIn(ballR, size.width - ballR),
            size.height / 2f,
        )
        drawCircle(color = accent, radius = ballR, center = ballCenter)
        drawCircle(
            color = tokens.pitch.toComposeColor(),
            radius = ballR * 0.34f,
            center = ballCenter,
        )
    }
}


/**
 * Tag de cena do antigo (`SaveSlotTag`/`impactBadge`): pílula curta de
 * contexto real (temporada, liga, tema), sem clique fingido. Altura
 * fixa de 28dp para caber nas barras compactas do horizontal.
 */
@Composable
private fun SceneTag(
    label: String,
    icon: ImageVector? = null,
    warning: Boolean = false,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(999.dp)
    val foreground = if (warning) {
        tokens.warning.toComposeColor()
    } else {
        tokens.textPrimary.toComposeColor()
    }
    Row(
        modifier = Modifier
            .height(28.dp)
            .clip(shape)
            .background(tokens.surfaceElevated.toComposeColor())
            .border(
                1.dp,
                if (warning) {
                    tokens.warning.toComposeColor().copy(alpha = 0.6f)
                } else {
                    tokens.border.toComposeColor()
                },
                shape,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (warning) {
                    foreground
                } else {
                    tokens.accent.toComposeColor()
                },
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            label,
            style = PmType.meta,
            color = foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Cabeçalho de cena do antigo (`ClubHeroHeader`/`TopCareerIdentityRow`
 * enxutos): ícone em caixa de acento, título e subtítulo numa linha de
 * 44dp — identidade sem comer a altura escassa do horizontal.
 */
@Composable
private fun SceneHeader(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier.heightIn(min = PmLayout.minTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tokens.accent.toComposeColor().copy(alpha = 0.16f))
                .border(
                    1.dp,
                    tokens.accent.toComposeColor().copy(alpha = 0.45f),
                    RoundedCornerShape(10.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = PmType.screenTitle,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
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
 * Linha de ação do menu do antigo (`MenuShortcutRow`): ícone, título,
 * subtítulo real e seta, em superfície de vidro compacta de 52dp.
 */
@Composable
private fun MenuActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(14.dp)
    val background by animateColorAsState(
        targetValue = tokens.surface.toComposeColor()
            .copy(alpha = if (enabled) 0.82f else 0.45f),
        animationSpec = tween(220),
        label = "menuActionBackground",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(background)
            .border(
                1.dp,
                tokens.accent.toComposeColor().copy(alpha = 0.35f),
                shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.accent.toComposeColor(),
            modifier = Modifier.size(24.dp),
        )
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
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Estado vazio desenhado do antigo: ícone, título e motivo real. */
@Composable
private fun EmptyScene(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = modifier.padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(tokens.surfaceElevated.toComposeColor())
                .border(1.dp, tokens.border.toComposeColor(), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            title,
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            body,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Abertura: fundo do antigo, o sinal desenha-se em ~900 ms (animação
 * mantida), nome abaixo e barra de carregamento melhorada. Toque pula
 * a animação; quem decide sair daqui é o fim do boot, não o relógio.
 */
@Composable
fun SplashScreen(busyLabel: String?) {
    val tokens = LocalTokens.current
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 900,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    OldBackground(
        modifier = Modifier.clickable {
            scope.launch { progress.snapTo(1f) }
        },
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PitchMark(width = 320.dp, progress = progress.value)
            Spacer(Modifier.height(10.dp))
            Text(
                "Pro Manager",
                style = PmType.display,
                color = tokens.textPrimary.toComposeColor()
                    .copy(alpha = progress.value),
            )
            Spacer(Modifier.height(8.dp))
            LoadingBar(progress = progress.value)
            Spacer(Modifier.height(6.dp))
            Text(
                busyLabel ?: "Carregando…",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
    }
}

/**
 * Menu inicial reorganizado (item 3): fundo do antigo, hero à esquerda
 * e ações à direita com rolagem própria — nenhuma informação fica
 * oculta em tela baixa; o que não cabe rola, não some.
 */
@Composable
fun MenuScreen(holder: AppHolder) {
    val tokens = LocalTokens.current
    val recent = holder.mostRecentOccupiedSlot()
    val meta = recent?.metadata
    val pkg = holder.dataPackage
    // Cor real do clube do save mais recente (pacote instalado); sem save
    // ou sem clube resolvido, o brilho é o acento do tema.
    val clubBase = meta?.userClubId?.let { pkg?.clubs?.get(it) }
    val primary = clubBase?.primaryColorArgb?.let { Color(it) }
    var aboutSection by remember { mutableStateOf<String?>(null) }

    OldBackground(primary = primary) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(PmLayout.edgeInset),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Hero: marca desenhada + nome + fatos reais do pacote.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
            ) {
                PitchMark(width = 264.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    "Pro Manager",
                    style = PmType.display,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .width(56.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(tokens.accent.toComposeColor()),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Manager de futebol horizontal: presets táticos que " +
                        "pesam na partida, base, treino e scout.",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                )
                if (pkg != null) {
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        MenuFact(
                            Icons.Filled.EmojiEvents,
                            "${pkg.leagues.size} ligas",
                        )
                        MenuFact(
                            Icons.Filled.Shield,
                            "${pkg.clubs.size} clubes",
                        )
                        MenuFact(
                            Icons.Filled.Groups,
                            "${PtBrFormat.integer(pkg.players.size.toLong())} jogadores",
                        )
                    }
                }
                // Próximo passo real do hero (card "continuar" do
                // antigo, sem inventar estado): com save, onde a
                // carreira parou; sem save, as 3 etapas reais da
                // criação que o botão ao lado abre.
                Spacer(Modifier.height(14.dp))
                if (recent != null && meta != null) {
                    SceneTag(
                        label = "Próximo passo: continuar" +
                            (meta.userClubName?.let { " no $it" } ?: "") +
                            " · ${meta.gameDate}",
                        icon = Icons.Filled.PlayArrow,
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SceneTag(
                            label = "1 · Treinador",
                            icon = Icons.Filled.Person,
                        )
                        SceneTag(
                            label = "2 · Clube",
                            icon = Icons.Filled.Shield,
                        )
                        SceneTag(
                            label = "3 · Presidente",
                            icon = Icons.Filled.Handshake,
                        )
                    }
                }
            }
            // Ações compactadas para os ~393dp: continuar, nova
            // carreira, carreiras e sobre/créditos sem rolagem.
            Column(
                modifier = Modifier
                    .width(392.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
            ) {
                if (recent != null && meta != null) {
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = 10.dp,
                    ) {
                        SectionHeader(
                            title = "Continuar carreira",
                            icon = Icons.Filled.PlayArrow,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CrestSlot(
                                name = meta.userClubName ?: meta.managerName,
                                primaryColor = primary,
                                size = 40.dp,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    meta.userClubName ?: when {
                                        meta.isUnemployed -> "Sem clube"
                                        else -> "Clube sem nome no pacote"
                                    },
                                    style = PmType.blockTitle,
                                    color = tokens.textPrimary.toComposeColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${meta.managerName} · temporada " +
                                        meta.seasonLabel,
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            horizontalArrangement =
                                Arrangement.spacedBy(6.dp),
                        ) {
                            SceneTag(
                                label = "Temporada ${meta.seasonLabel}",
                                icon = Icons.Filled.EmojiEvents,
                            )
                            SceneTag(label = recent.slot.labelPtBr)
                            SceneTag(label = "Data ${meta.gameDate}")
                        }
                        PrimaryButton(
                            label = "Continuar",
                            enabled = !holder.isBusy,
                        ) { holder.loadSlot(recent.slot) }
                    }
                    Spacer(Modifier.height(8.dp))
                    MenuActionRow(
                        icon = Icons.Filled.AddCircle,
                        title = "Nova carreira",
                        subtitle = "Criar treinador e escolher um clube",
                        enabled = !holder.isBusy,
                        onClick = holder::startCreation,
                    )
                } else {
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = 12.dp,
                    ) {
                        SectionHeader(
                            title = "Comece sua carreira",
                            icon = Icons.Filled.SportsSoccer,
                        )
                        Text(
                            "Nenhuma carreira salva ainda. Crie seu " +
                                "treinador, escolha um clube e passe pela " +
                                "entrevista com o presidente.",
                            style = PmType.body,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        PrimaryButton(
                            label = "Nova carreira",
                            enabled = !holder.isBusy,
                            onClick = holder::startCreation,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                MenuActionRow(
                    icon = Icons.Filled.FolderOpen,
                    title = "Carreiras",
                    subtitle = holder.slots
                        .count { it is SaveSlotState.Occupied }
                        .let { occupied ->
                            if (occupied > 0) {
                                "$occupied carreira(s) salva(s) · " +
                                    "slots, exportar e importar"
                            } else {
                                "Slots, exportar e importar saves"
                            }
                        },
                    enabled = !holder.isBusy,
                    onClick = holder::openSlots,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PmChip(
                        label = "Sobre",
                        selected = aboutSection == "sobre",
                        icon = Icons.Filled.Info,
                        onClick = { aboutSection = "sobre" },
                    )
                    PmChip(
                        label = "Créditos",
                        selected = aboutSection == "creditos",
                        icon = Icons.Filled.Star,
                        onClick = { aboutSection = "creditos" },
                    )
                }
            }
        }
    }

    aboutSection?.let { section ->
        PmSheet(onDismiss = { aboutSection = null }) {
            PitchMark(width = 160.dp)
            Text(
                if (section == "sobre") "Sobre o Pro Manager"
                else "Créditos",
                style = PmType.screenTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
            if (section == "sobre") {
                Text(
                    "Manager de futebol em tela horizontal: você " +
                        "assume um clube, monta o elenco, define " +
                        "presets táticos que pesam na partida 2D, " +
                        "cuida da base sub-20, do treino e do scout, " +
                        "e responde à diretoria.",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                )
                if (pkg != null) {
                    DetailLine("Ligas no pacote", pkg.leagues.size.toString())
                    DetailLine("Clubes no pacote", pkg.clubs.size.toString())
                    DetailLine(
                        "Jogadores no pacote",
                        PtBrFormat.integer(pkg.players.size.toLong()),
                    )
                    DetailLine(
                        "Versão do conteúdo",
                        pkg.contentVersion.toString(),
                    )
                }
                DetailLine("Versão do app", "1.0.0")
                Text(
                    "Saves ficam neste aparelho, em slots com " +
                        "exportar/importar por arquivo.",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                )
            } else {
                Text(
                    "Projeto pessoal do Kaiser: remaster horizontal " +
                        "do Pro Manager, reaproveitando as mecânicas " +
                        "do jogo original com núcleo, dados e " +
                        "interface refeitos.",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                )
                DetailLine("Desenho e direção", "Kaiser")
                DetailLine("Versão do app", "1.0.0")
                if (pkg != null) {
                    DetailLine(
                        "Versão do conteúdo",
                        pkg.contentVersion.toString(),
                    )
                }
            }
            PrimaryButton(label = "Fechar") { aboutSection = null }
        }
    }
}

/** Fato do pacote instalado no hero: ícone + número real, sem clique. */
@Composable
private fun MenuFact(icon: ImageVector, label: String) {
    val tokens = LocalTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.accent.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
        Text(
            label,
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
        )
    }
}

@Composable
fun SlotsScreen(holder: AppHolder) {
    val tokens = LocalTokens.current
    val context = LocalContext.current
    var deleteCandidate by remember {
        mutableStateOf<SaveSlotState.Occupied?>(null)
    }
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    var importTargetSlot by remember { mutableStateOf<SaveSlotId?>(null) }
    var importPreview by remember {
        mutableStateOf<Pair<String, SaveMetadata>?>(null)
    }
    // Filtro de slots do antigo (`SaveFilterChips`), sobre estado real.
    var slotFilter by remember { mutableStateOf(0) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        val pending = pendingExport
        pendingExport = null
        if (uri != null && pending != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(pending.first.toByteArray(Charsets.UTF_8))
                }
                holder.noticeMessage = "Save exportado: ${pending.second}"
            } catch (failure: Exception) {
                holder.errorMessage =
                    "Não foi possível gravar o arquivo: ${failure.message}"
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                if (text == null) {
                    holder.errorMessage = "Não foi possível ler o arquivo."
                } else {
                    holder.previewImport(text) { metadata ->
                        importPreview = text to metadata
                    }
                }
            } catch (failure: Exception) {
                holder.errorMessage =
                    "Não foi possível ler o arquivo: ${failure.message}"
            }
        }
    }

    OldBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(PmLayout.edgeInset),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SceneHeader(
                    icon = Icons.Filled.FolderOpen,
                    title = "Carreiras",
                    subtitle = holder.slots.count {
                        it is SaveSlotState.Occupied
                    }.let { occupied ->
                        "$occupied de ${holder.slots.size} slots ocupados"
                    },
                    modifier = Modifier.weight(1f),
                )
                val filterLabels = listOf("Todos", "Ocupados", "Vazios")
                filterLabels.forEachIndexed { index, label ->
                    PmChip(
                        label = label,
                        selected = slotFilter == index,
                        onClick = { slotFilter = index },
                    )
                }
                SecondaryButton("Voltar", onClick = holder::backToMenu)
            }
            // Slots em linha única: texto à esquerda, ações à direita —
            // os três cabem na altura sem rolagem.
            val visibleSlots = holder.slots.filter { slot ->
                when (slotFilter) {
                    1 -> slot is SaveSlotState.Occupied ||
                        slot is SaveSlotState.Unreadable
                    2 -> slot is SaveSlotState.Empty
                    else -> true
                }
            }
            if (visibleSlots.isEmpty()) {
                GlassSurface(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = 12.dp,
                ) {
                    EmptyScene(
                        icon = Icons.Filled.FolderOpen,
                        title = "Nenhum slot neste filtro",
                        body = "Troque o filtro acima para ver os " +
                            "outros slots.",
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            } else LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visibleSlots, key = { it.slot.number }) { slot ->
                    when (slot) {
                        is SaveSlotState.Empty -> GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = 10.dp,
                        ) {
                            Row(
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            tokens.surfaceElevated
                                                .toComposeColor(),
                                        )
                                        .border(
                                            1.dp,
                                            tokens.border.toComposeColor(),
                                            CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector =
                                            Icons.Filled.AddCircle,
                                        contentDescription = null,
                                        tint = tokens.accent
                                            .toComposeColor(),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${slot.slot.labelPtBr} · vazio",
                                        style = PmType.bodyStrong,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "Nenhuma carreira neste slot.",
                                        style = PmType.meta,
                                        color = tokens.textSecondary
                                            .toComposeColor(),
                                        maxLines = 1,
                                    )
                                }
                                SecondaryButton(
                                    "Nova carreira neste slot",
                                    onClick = holder::startCreation,
                                )
                                SecondaryButton(
                                    "Importar para este slot",
                                    enabled = !holder.isBusy,
                                ) {
                                    importTargetSlot = slot.slot
                                    importLauncher.launch(arrayOf("*/*"))
                                }
                            }
                        }
                        is SaveSlotState.Occupied -> GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = 10.dp,
                        ) {
                            Row(
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(10.dp),
                            ) {
                                CrestSlot(
                                    name = slot.metadata.userClubName
                                        ?: slot.metadata.managerName,
                                    size = 40.dp,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        slot.metadata.summaryPtBr(),
                                        style = PmType.bodyStrong,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        horizontalArrangement =
                                            Arrangement.spacedBy(6.dp),
                                    ) {
                                        SceneTag(
                                            label = "Temporada " +
                                                slot.metadata.seasonLabel,
                                            icon =
                                                Icons.Filled.EmojiEvents,
                                        )
                                        if (slot.metadata
                                                .migratedFromSchemaVersion !=
                                            null
                                        ) {
                                            SceneTag(
                                                label = "Save migrado",
                                                icon = Icons.Filled.Info,
                                            )
                                        }
                                    }
                                }
                                PrimaryButton("Jogar") {
                                    holder.loadSlot(slot.slot)
                                }
                                SecondaryButton(
                                    "Exportar",
                                    enabled = !holder.isBusy,
                                ) {
                                    holder.exportSlot(slot.slot) { text, name ->
                                        pendingExport = text to name
                                        exportLauncher.launch(name)
                                    }
                                }
                                SecondaryButton(
                                    "Importar por cima",
                                    enabled = !holder.isBusy,
                                ) {
                                    importTargetSlot = slot.slot
                                    importLauncher.launch(arrayOf("*/*"))
                                }
                                SecondaryButton("Apagar") {
                                    deleteCandidate = slot
                                }
                            }
                        }
                        is SaveSlotState.Unreadable -> GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = 10.dp,
                        ) {
                            Row(
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = tokens.error.toComposeColor(),
                                    modifier = Modifier.size(28.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${slot.slot.labelPtBr} · save ilegível",
                                        style = PmType.bodyStrong,
                                        color = tokens.error
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        slot.error.messagePtBr,
                                        style = PmType.meta,
                                        color = tokens.textSecondary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                SecondaryButton(
                                    "Importar por cima",
                                    enabled = !holder.isBusy,
                                ) {
                                    importTargetSlot = slot.slot
                                    importLauncher.launch(arrayOf("*/*"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    deleteCandidate?.let { candidate ->
        DecisionDialog(
            title = "Apagar esta carreira?",
            body = candidate.metadata.summaryPtBr() +
                "\nO save sai do slot e não volta.",
            confirmLabel = "Apagar save",
            onConfirm = {
                holder.deleteSlot(candidate.slot)
                deleteCandidate = null
            },
            onDismiss = { deleteCandidate = null },
        )
    }
    importPreview?.let { (text, metadata) ->
        val target = importTargetSlot
        val existing = holder.slots.firstOrNull { it.slot == target }
        DecisionDialog(
            title = "Importar para ${target?.labelPtBr ?: "slot"}?",
            body = "Entra: " + metadata.summaryPtBr() +
                when (existing) {
                    is SaveSlotState.Occupied ->
                        "\nSai (sobrescreve): " +
                            existing.metadata.summaryPtBr()
                    is SaveSlotState.Unreadable ->
                        "\nSai (sobrescreve): save ilegível atual."
                    else -> "\nO slot está vazio."
                },
            confirmLabel = "Importar",
            onConfirm = {
                importPreview = null
                if (target != null) {
                    holder.importToSlot(
                        target,
                        text,
                        confirmOverwrite =
                            existing !is SaveSlotState.Empty,
                    )
                }
            },
            onDismiss = { importPreview = null },
        )
    }
}

/**
 * Diálogo de decisão como sheet de cena do antigo
 * (`SaveDeleteSheet`): ícone, título, corpo real e ações lado a lado.
 * Mesma assinatura — quem chama não muda.
 */
@Composable
fun DecisionDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalTokens.current
    PmSheet(onDismiss = onDismiss) {
        SceneHeader(
            icon = Icons.Filled.WarningAmber,
            title = title,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            body,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton("Cancelar", onClick = onDismiss)
            PrimaryButton(confirmLabel, onClick = onConfirm)
        }
    }
}

// ---------------------------------------------------------- nova carreira

@Composable
fun CreationScreen(holder: AppHolder) {
    val draft = holder.draft ?: return
    AnimatedScreen(key = draft.step) {
        when (draft.step) {
            CareerCreationStep.MANAGER_PROFILE ->
                ManagerProfileStep(holder, draft)
            CareerCreationStep.CLUB_SELECTION ->
                ClubSelectionStep(holder, draft)
            CareerCreationStep.PRESIDENT_INTERVIEW ->
                InterviewStep(holder, draft)
            CareerCreationStep.CONFIRMATION ->
                ConfirmationStep(holder, draft)
            CareerCreationStep.COMPLETED -> Unit
        }
    }
}

private fun ManagerAvatarSelection.withOption(
    axis: AvatarAxis,
    optionId: String,
): ManagerAvatarSelection = when (axis) {
    AvatarAxis.SKIN_TONE -> copy(skinToneId = optionId)
    AvatarAxis.HAIR_STYLE -> copy(hairStyleId = optionId)
    AvatarAxis.HAIR_COLOR -> copy(hairColorId = optionId)
    AvatarAxis.FACIAL_HAIR -> copy(facialHairId = optionId)
    AvatarAxis.OUTFIT -> copy(outfitId = optionId)
    AvatarAxis.OUTFIT_COLOR -> copy(outfitColorId = optionId)
    AvatarAxis.ACCESSORY -> copy(accessoryId = optionId)
}

private fun avatarColor(
    axis: AvatarAxis,
    optionId: String,
    fallback: Color,
): Color = ManagerAvatarCatalog.find(axis, optionId)?.color
    ?.toComposeColor() ?: fallback

/**
 * Avatar do treinador desenhado em Canvas, transportado do
 * `TrainerAvatarVisualizer` do antigo e ligado aos ids do catálogo do
 * núcleo: cada escolha (pele, cabelo, cor, barba, traje, cor da roupa,
 * acessório) reflete na hora no desenho. Fundo e borda saem dos tokens
 * do tema, não das cores fixas do antigo.
 */
@Composable
private fun ManagerAvatarCanvas(
    selection: ManagerAvatarSelection,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val skin = avatarColor(
        AvatarAxis.SKIN_TONE, selection.skinToneId, Color(0xFFF1C27D),
    )
    val hair = avatarColor(
        AvatarAxis.HAIR_COLOR, selection.hairColorId, Color(0xFF4E2F1D),
    )
    val outfit = avatarColor(
        AvatarAxis.OUTFIT_COLOR, selection.outfitColorId, Color(0xFF1E293B),
    )
    val accent = tokens.accent.toComposeColor()
    Box(
        modifier = modifier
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
            ),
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
            drawCoachTorso(w, h, outfit, selection.outfitId, accent)
            // Pescoço e cabeça.
            drawRect(
                color = skin.copy(alpha = 0.92f),
                topLeft = Offset(w * 0.39f, h * 0.48f),
                size = Size(w * 0.22f, h * 0.18f),
            )
            val headCenter = Offset(w * 0.5f, h * 0.42f)
            val rx = w * 0.22f
            val ry = h * 0.25f
            drawOval(
                color = skin,
                topLeft = Offset(headCenter.x - rx, headCenter.y - ry),
                size = Size(rx * 2f, ry * 2f),
            )
            val ear = w * 0.055f
            drawCircle(skin, ear, Offset(headCenter.x - rx, headCenter.y))
            drawCircle(skin, ear, Offset(headCenter.x + rx, headCenter.y))
            drawFacialHair(w, h, headCenter, rx, ry, hair, selection.facialHairId)
            // Sobrancelhas, olhos, nariz e boca.
            val eyeY = headCenter.y - ry * 0.08f
            val eyeSpacing = rx * 0.46f
            val browY = eyeY - h * 0.035f
            drawLine(
                hair,
                Offset(headCenter.x - eyeSpacing - w * 0.05f, browY),
                Offset(headCenter.x - eyeSpacing + w * 0.05f, browY - h * 0.005f),
                strokeWidth = w * 0.022f,
                cap = StrokeCap.Round,
            )
            drawLine(
                hair,
                Offset(headCenter.x + eyeSpacing - w * 0.05f, browY - h * 0.005f),
                Offset(headCenter.x + eyeSpacing + w * 0.05f, browY),
                strokeWidth = w * 0.022f,
                cap = StrokeCap.Round,
            )
            val eyeR = w * 0.024f
            val eyeColor = Color(0xFF1E293B)
            drawCircle(eyeColor, eyeR, Offset(headCenter.x - eyeSpacing, eyeY))
            drawCircle(eyeColor, eyeR, Offset(headCenter.x + eyeSpacing, eyeY))
            drawCircle(
                Color.White,
                eyeR * 0.35f,
                Offset(headCenter.x - eyeSpacing - eyeR * 0.3f, eyeY - eyeR * 0.3f),
            )
            drawCircle(
                Color.White,
                eyeR * 0.35f,
                Offset(headCenter.x + eyeSpacing - eyeR * 0.3f, eyeY - eyeR * 0.3f),
            )
            val noseY = headCenter.y + ry * 0.16f
            drawPath(
                path = Path().apply {
                    moveTo(headCenter.x, eyeY + h * 0.02f)
                    lineTo(headCenter.x + w * 0.02f, noseY)
                    lineTo(headCenter.x - w * 0.015f, noseY)
                    close()
                },
                color = skin.copy(
                    red = skin.red * 0.85f,
                    green = skin.green * 0.85f,
                    blue = skin.blue * 0.85f,
                ),
            )
            val mouthY = headCenter.y + ry * 0.44f
            drawLine(
                Color(0xFF7F1D1D).copy(alpha = 0.65f),
                Offset(headCenter.x - w * 0.045f, mouthY),
                Offset(headCenter.x + w * 0.045f, mouthY),
                strokeWidth = w * 0.015f,
                cap = StrokeCap.Round,
            )
            drawHairStyle(w, h, headCenter, rx, ry, hair, selection.hairStyleId)
            drawAccessory(w, h, headCenter, eyeSpacing, eyeY, selection.accessoryId, outfit)
        }
    }
}

private fun DrawScope.drawCoachTorso(
    w: Float,
    h: Float,
    outfitColor: Color,
    outfitId: String,
    accent: Color,
) {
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
        color = outfitColor,
    )
    when (outfitId) {
        "outfit-suit-tie" -> {
            drawPath(
                path = Path().apply {
                    moveTo(w * 0.42f, torsoTop)
                    lineTo(w * 0.58f, torsoTop)
                    lineTo(w * 0.50f, h * 0.84f)
                    close()
                },
                color = Color(0xFFF8FAFC),
            )
            drawLine(
                outfitColor.copy(alpha = 0.5f),
                Offset(w * 0.38f, torsoTop),
                Offset(w * 0.46f, h * 0.86f),
                strokeWidth = w * 0.02f,
            )
            drawLine(
                outfitColor.copy(alpha = 0.5f),
                Offset(w * 0.62f, torsoTop),
                Offset(w * 0.54f, h * 0.86f),
                strokeWidth = w * 0.02f,
            )
            drawPath(
                path = Path().apply {
                    moveTo(w * 0.475f, torsoTop + h * 0.03f)
                    lineTo(w * 0.525f, torsoTop + h * 0.03f)
                    lineTo(w * 0.535f, h * 0.82f)
                    lineTo(w * 0.500f, h * 0.88f)
                    lineTo(w * 0.465f, h * 0.82f)
                    close()
                },
                color = accent.copy(alpha = 0.85f),
            )
        }
        "outfit-club-tracksuit" -> {
            drawLine(
                accent,
                Offset(w * 0.20f, torsoTop + h * 0.06f),
                Offset(w * 0.14f, h),
                strokeWidth = w * 0.028f,
            )
            drawLine(
                accent,
                Offset(w * 0.80f, torsoTop + h * 0.06f),
                Offset(w * 0.86f, h),
                strokeWidth = w * 0.028f,
            )
            drawLine(
                Color(0xFFE2E8F0),
                Offset(w * 0.5f, torsoTop),
                Offset(w * 0.5f, h),
                strokeWidth = w * 0.018f,
            )
        }
        "outfit-shirt-vest" -> {
            drawPath(
                path = Path().apply {
                    moveTo(w * 0.40f, torsoTop)
                    lineTo(w * 0.60f, torsoTop)
                    lineTo(w * 0.50f, h * 0.86f)
                    close()
                },
                color = Color(0xFFBAE6FD),
            )
            listOf(0.06f, 0.13f, 0.20f).forEach { dy ->
                drawCircle(
                    Color(0xFF0284C7),
                    w * 0.012f,
                    Offset(w * 0.5f, torsoTop + h * dy),
                )
            }
        }
        else -> {
            drawPath(
                path = Path().apply {
                    moveTo(w * 0.42f, torsoTop)
                    lineTo(w * 0.58f, torsoTop)
                    lineTo(w * 0.50f, h * 0.74f)
                    close()
                },
                color = Color(0xFF334155),
            )
        }
    }
}

private fun DrawScope.drawFacialHair(
    w: Float,
    h: Float,
    center: Offset,
    rx: Float,
    ry: Float,
    color: Color,
    facialHairId: String,
) {
    val jawY = center.y + ry * 0.28f
    val chinY = center.y + ry
    when (facialHairId) {
        "facial-stubble" -> drawPath(
            path = Path().apply {
                moveTo(center.x - rx * 0.85f, jawY)
                cubicTo(
                    center.x - rx * 0.6f, chinY + h * 0.02f,
                    center.x + rx * 0.6f, chinY + h * 0.02f,
                    center.x + rx * 0.85f, jawY,
                )
                lineTo(center.x + rx * 0.65f, chinY - h * 0.04f)
                lineTo(center.x - rx * 0.65f, chinY - h * 0.04f)
                close()
            },
            color = color.copy(alpha = 0.38f),
        )
        "facial-beard" -> drawPath(
            path = Path().apply {
                moveTo(center.x - rx * 0.92f, jawY - h * 0.02f)
                cubicTo(
                    center.x - rx * 0.75f, chinY + h * 0.07f,
                    center.x + rx * 0.75f, chinY + h * 0.07f,
                    center.x + rx * 0.92f, jawY - h * 0.02f,
                )
                lineTo(center.x + rx * 0.65f, jawY + h * 0.04f)
                lineTo(center.x, center.y + ry * 0.52f)
                lineTo(center.x - rx * 0.65f, jawY + h * 0.04f)
                close()
            },
            color = color.copy(alpha = 0.90f),
        )
        "facial-goatee" -> drawPath(
            path = Path().apply {
                moveTo(center.x - rx * 0.38f, center.y + ry * 0.32f)
                lineTo(center.x + rx * 0.38f, center.y + ry * 0.32f)
                lineTo(center.x + rx * 0.32f, chinY + h * 0.03f)
                lineTo(center.x - rx * 0.32f, chinY + h * 0.03f)
                close()
            },
            color = color.copy(alpha = 0.85f),
        )
        "facial-mustache" -> {
            val mustacheY = center.y + ry * 0.32f
            drawPath(
                path = Path().apply {
                    moveTo(center.x - rx * 0.48f, mustacheY + h * 0.015f)
                    quadraticBezierTo(
                        center.x, mustacheY - h * 0.015f,
                        center.x + rx * 0.48f, mustacheY + h * 0.015f,
                    )
                    quadraticBezierTo(
                        center.x, mustacheY + h * 0.025f,
                        center.x - rx * 0.48f, mustacheY + h * 0.015f,
                    )
                    close()
                },
                color = color,
            )
        }
        else -> Unit
    }
}

private fun DrawScope.drawHairStyle(
    w: Float,
    h: Float,
    center: Offset,
    rx: Float,
    ry: Float,
    color: Color,
    hairStyleId: String,
) {
    val topHead = center.y - ry
    when (hairStyleId) {
        "hair-curto-militar" -> drawPath(
            path = Path().apply {
                moveTo(center.x - rx * 0.98f, center.y - ry * 0.2f)
                cubicTo(
                    center.x - rx * 1.05f, topHead - h * 0.05f,
                    center.x + rx * 1.05f, topHead - h * 0.05f,
                    center.x + rx * 0.98f, center.y - ry * 0.2f,
                )
                lineTo(center.x + rx * 0.85f, center.y - ry * 0.5f)
                cubicTo(
                    center.x + rx * 0.5f, topHead + h * 0.04f,
                    center.x - rx * 0.5f, topHead + h * 0.04f,
                    center.x - rx * 0.85f, center.y - ry * 0.5f,
                )
                close()
            },
            color = color,
        )
        "hair-ondulado-moderno" -> drawPath(
            path = Path().apply {
                moveTo(center.x - rx * 1.1f, center.y - ry * 0.1f)
                cubicTo(
                    center.x - rx * 0.9f, topHead - h * 0.12f,
                    center.x + rx * 0.2f, topHead - h * 0.13f,
                    center.x + rx * 1.15f, topHead - h * 0.04f,
                )
                lineTo(center.x + rx * 1.05f, center.y - ry * 0.2f)
                cubicTo(
                    center.x + rx * 0.4f, topHead + h * 0.06f,
                    center.x - rx * 0.4f, topHead + h * 0.05f,
                    center.x - rx * 0.9f, center.y - ry * 0.4f,
                )
                close()
            },
            color = color,
        )
        "hair-raspado" -> drawPath(
            path = Path().apply {
                moveTo(center.x - rx * 0.95f, center.y - ry * 0.2f)
                cubicTo(
                    center.x - rx, topHead - h * 0.01f,
                    center.x + rx, topHead - h * 0.01f,
                    center.x + rx * 0.95f, center.y - ry * 0.2f,
                )
                close()
            },
            color = color.copy(alpha = 0.35f),
        )
        "hair-grisalho-calvo" -> {
            drawPath(
                path = Path().apply {
                    moveTo(center.x - rx * 1.02f, center.y - ry * 0.3f)
                    lineTo(center.x - rx * 1.02f, center.y + ry * 0.1f)
                    lineTo(center.x - rx * 0.82f, center.y + ry * 0.05f)
                    lineTo(center.x - rx * 0.82f, center.y - ry * 0.2f)
                    close()
                },
                color = color,
            )
            drawPath(
                path = Path().apply {
                    moveTo(center.x + rx * 1.02f, center.y - ry * 0.3f)
                    lineTo(center.x + rx * 1.02f, center.y + ry * 0.1f)
                    lineTo(center.x + rx * 0.82f, center.y + ry * 0.05f)
                    lineTo(center.x + rx * 0.82f, center.y - ry * 0.2f)
                    close()
                },
                color = color,
            )
        }
        "hair-comprido" -> drawPath(
            path = Path().apply {
                moveTo(center.x - rx * 1.15f, center.y + ry * 0.5f)
                lineTo(center.x - rx * 1.05f, center.y - ry * 0.3f)
                cubicTo(
                    center.x - rx * 0.8f, topHead - h * 0.09f,
                    center.x + rx * 0.8f, topHead - h * 0.09f,
                    center.x + rx * 1.05f, center.y - ry * 0.3f,
                )
                lineTo(center.x + rx * 1.15f, center.y + ry * 0.5f)
                lineTo(center.x + rx * 0.95f, center.y + ry * 0.4f)
                lineTo(center.x + rx * 0.80f, center.y - ry * 0.4f)
                lineTo(center.x - rx * 0.80f, center.y - ry * 0.4f)
                lineTo(center.x - rx * 0.95f, center.y + ry * 0.4f)
                close()
            },
            color = color,
        )
        else -> drawPath(
            // Clássico Tático (padrão do antigo).
            path = Path().apply {
                moveTo(center.x - rx * 1.05f, center.y - ry * 0.1f)
                cubicTo(
                    center.x - rx * 1.15f, topHead - h * 0.09f,
                    center.x + rx * 0.70f, topHead - h * 0.11f,
                    center.x + rx * 1.08f, center.y - ry * 0.2f,
                )
                lineTo(center.x + rx * 0.82f, center.y - ry * 0.4f)
                cubicTo(
                    center.x + rx * 0.3f, topHead + h * 0.06f,
                    center.x - rx * 0.5f, topHead + h * 0.02f,
                    center.x - rx * 0.85f, center.y - ry * 0.4f,
                )
                close()
            },
            color = color,
        )
    }
}

private fun DrawScope.drawAccessory(
    w: Float,
    h: Float,
    center: Offset,
    eyeSpacing: Float,
    eyeY: Float,
    accessoryId: String,
    outfitColor: Color,
) {
    when (accessoryId) {
        "accessory-glasses-elegant" -> {
            val frameW = w * 0.12f
            val frameH = h * 0.065f
            val frame = Color(0xFF1E293B)
            drawRoundRect(
                color = frame,
                topLeft = Offset(
                    center.x - eyeSpacing - frameW * 0.5f,
                    eyeY - frameH * 0.5f,
                ),
                size = Size(frameW, frameH),
                cornerRadius = CornerRadius(w * 0.02f),
                style = Stroke(width = w * 0.016f),
            )
            drawRoundRect(
                color = frame,
                topLeft = Offset(
                    center.x + eyeSpacing - frameW * 0.5f,
                    eyeY - frameH * 0.5f,
                ),
                size = Size(frameW, frameH),
                cornerRadius = CornerRadius(w * 0.02f),
                style = Stroke(width = w * 0.016f),
            )
            drawLine(
                frame,
                Offset(center.x - eyeSpacing + frameW * 0.5f, eyeY),
                Offset(center.x + eyeSpacing - frameW * 0.5f, eyeY),
                strokeWidth = w * 0.016f,
            )
        }
        "accessory-cap-tactical" -> {
            val capTop = center.y - h * 0.28f
            drawPath(
                path = Path().apply {
                    moveTo(center.x - w * 0.28f, capTop + h * 0.06f)
                    cubicTo(
                        center.x - w * 0.25f, capTop - h * 0.08f,
                        center.x + w * 0.25f, capTop - h * 0.08f,
                        center.x + w * 0.28f, capTop + h * 0.06f,
                    )
                    close()
                },
                color = outfitColor,
            )
            drawPath(
                path = Path().apply {
                    moveTo(center.x - w * 0.32f, capTop + h * 0.06f)
                    quadraticBezierTo(
                        center.x, capTop + h * 0.12f,
                        center.x + w * 0.32f, capTop + h * 0.06f,
                    )
                    lineTo(center.x + w * 0.26f, capTop + h * 0.04f)
                    quadraticBezierTo(
                        center.x, capTop + h * 0.09f,
                        center.x - w * 0.26f, capTop + h * 0.04f,
                    )
                    close()
                },
                color = outfitColor.copy(alpha = 0.9f),
            )
        }
        else -> Unit
    }
}

// Nomes do randomizador do antigo (TrainerRandomizer), só para a
// sugestão de nome/aparência — o nome final é o que o Kaiser deixar.
private val RANDOM_FIRST_NAMES = listOf(
    "Carlos", "Fernando", "Lucas", "Marcelo", "Roberto",
    "André", "Diego", "Gabriel", "Mateo", "Alexandre",
)
private val RANDOM_LAST_NAMES = listOf(
    "Ferraz", "Duarte", "Moreira", "Antunes", "Prado",
    "Costa", "Lima", "Ribeiro", "Vieira", "Carvalho",
)

private fun randomAvatar(random: Random): ManagerAvatarSelection {
    fun pick(axis: AvatarAxis): String =
        ManagerAvatarCatalog.options(axis).random(random).id
    return ManagerAvatarSelection(
        skinToneId = pick(AvatarAxis.SKIN_TONE),
        hairStyleId = pick(AvatarAxis.HAIR_STYLE),
        hairColorId = pick(AvatarAxis.HAIR_COLOR),
        facialHairId = pick(AvatarAxis.FACIAL_HAIR),
        outfitId = pick(AvatarAxis.OUTFIT),
        outfitColorId = pick(AvatarAxis.OUTFIT_COLOR),
        accessoryId = pick(AvatarAxis.ACCESSORY),
    )
}

/**
 * Criação do treinador completa do antigo, redesenhada horizontal
 * (item 4): abas Identidade/Aparência, nome + sobrenome, randomizador
 * e os 7 eixos de aparência com o avatar desenhado refletindo cada
 * escolha na hora. Tema fora da criação (item 5): a carreira nasce no
 * tema corrente do app, que se troca nas Configurações. Sem wizard
 * superior (item 7). Nacionalidade/idade/licença/filosofia do antigo
 * não têm campo no núcleo — não são fingidas aqui (ver relatório).
 */
@Composable
private fun ManagerProfileStep(holder: AppHolder, draft: CareerCreationDraft) {
    val tokens = LocalTokens.current
    val initialParts = remember(draft) {
        (draft.managerName ?: "").trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
    }
    var firstName by remember(draft) {
        mutableStateOf(initialParts.firstOrNull() ?: "")
    }
    var lastName by remember(draft) {
        mutableStateOf(initialParts.drop(1).joinToString(" "))
    }
    var avatar by remember(draft) {
        mutableStateOf(draft.avatar ?: ManagerAvatarCatalog.defaultSelection)
    }
    var tab by remember { mutableStateOf(0) }
    var axisIndex by remember { mutableStateOf(0) }
    val fullName = listOf(firstName.trim(), lastName.trim())
        .filter { it.isNotEmpty() }.joinToString(" ")

    OldBackground {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = PmLayout.edgeInset, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Prévia viva: título, avatar desenhado, nome e escolhas —
            // dimensionada para caber inteira, sem rolagem.
            GlassSurface(
                modifier = Modifier.width(264.dp).fillMaxHeight(),
                contentPadding = 12.dp,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        "Quem você é",
                        style = PmType.screenTitle,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(10.dp))
                    ManagerAvatarCanvas(avatar, 132.dp)
                    Spacer(Modifier.height(10.dp))
                        Text(
                            fullName.ifBlank { "Novo treinador" },
                            style = PmType.blockTitle,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            AvatarAxis.values().joinToString(" · ") { axis ->
                                ManagerAvatarCatalog
                                    .find(axis, avatar.idFor(axis))
                                    ?.displayName ?: ""
                            },
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    Spacer(Modifier.height(8.dp))
                    if (fullName.isNotBlank()) {
                        SceneTag(
                            label = "Identidade pronta",
                            icon = Icons.Filled.CheckCircle,
                        )
                    } else {
                        SceneTag(
                            label = "Informe nome e sobrenome",
                            icon = Icons.Filled.WarningAmber,
                            warning = true,
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                    PmTabs(
                        labels = listOf("Identidade", "Aparência"),
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassSurface(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = 12.dp,
                    ) {
                        if (tab == 0) {
                            SectionHeader(
                                title = "Identidade",
                                icon = Icons.Filled.Person,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement =
                                    Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(12.dp),
                                ) {
                                    OutlinedTextField(
                                        value = firstName,
                                        onValueChange = { firstName = it },
                                        label = { Text("Nome") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = lastName,
                                        onValueChange = { lastName = it },
                                        label = { Text("Sobrenome") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Text(
                                    "É o nome que a diretoria, a imprensa " +
                                        "e a torcida vão usar na carreira.",
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                )
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(10.dp),
                                ) {
                                    PmChip(
                                        label = "Sortear treinador",
                                        icon = Icons.Filled.Shuffle,
                                        onClick = {
                                            val random = Random.Default
                                            firstName =
                                                RANDOM_FIRST_NAMES
                                                    .random(random)
                                            lastName =
                                                RANDOM_LAST_NAMES
                                                    .random(random)
                                            avatar = randomAvatar(random)
                                        },
                                    )
                                    PmChip(
                                        label = "Aparência padrão",
                                        icon = Icons.Filled.Face,
                                        onClick = {
                                            avatar = ManagerAvatarCatalog
                                                .defaultSelection
                                        },
                                    )
                                }
                            }
                        } else {
                            SectionHeader(
                                title = "Aparência",
                                icon = Icons.Filled.Face,
                            )
                            // Um eixo por vez (linguagem de abas do
                            // antigo): seletor de eixos + opções do
                            // eixo em grade — cabe inteiro, sem a
                            // lista longa de 7 eixos rolando.
                            val axes = AvatarAxis.values().toList()
                            val axis = axes[axisIndex.coerceIn(0, axes.lastIndex)]
                            LazyRow(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                items(axes.indices.toList()) { index ->
                                    PmChip(
                                        label = axes[index].displayName,
                                        selected = index == axisIndex,
                                        onClick = { axisIndex = index },
                                    )
                                }
                            }
                            Text(
                                axis.displayName + " · " +
                                    (ManagerAvatarCatalog
                                        .find(axis, avatar.idFor(axis))
                                        ?.displayName ?: ""),
                                style = PmType.bodyStrong,
                                color = tokens.textPrimary
                                    .toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.weight(1f),
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                gridItems(
                                    ManagerAvatarCatalog.options(axis),
                                    key = { it.id },
                                ) { option ->
                                    AvatarOptionChip(
                                        label = option.displayName,
                                        swatch = option.color
                                            ?.toComposeColor(),
                                        selected =
                                            avatar.idFor(axis) ==
                                                option.id,
                                        onClick = {
                                            avatar = avatar.withOption(
                                                axis,
                                                option.id,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SecondaryButton(
                            "Cancelar",
                            onClick = holder::cancelCreation,
                        )
                        PrimaryButton(
                            label = "Continuar",
                            enabled = fullName.isNotBlank(),
                            disabledReason = if (fullName.isBlank()) {
                                "Informe o nome do treinador para continuar."
                            } else {
                                null
                            },
                        ) {
                            // Tema não se escolhe na criação (item 5):
                            // a carreira nasce no tema corrente do app.
                            val themeId = draft.themeId ?: holder.theme.id
                            when (
                                val result = CareerCreationEngine
                                    .submitManagerProfile(
                                        draft, fullName, avatar, themeId,
                                    )
                            ) {
                                is CareerCreationResult.Success ->
                                    holder.updateDraft(result.value)
                                is CareerCreationResult.Failure ->
                                    holder.errorMessage = result.error.message
                            }
                        }
                    }
            }
        }
    }
}

/** Opção de aparência: amostra de cor quando o eixo é cromático. */
@Composable
private fun AvatarOptionChip(
    label: String,
    swatch: Color?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PmLayout.minTouchTarget)
            .clip(shape)
            .background(
                if (selected) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.border.toComposeColor()
                },
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (swatch != null) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(
                        1.dp,
                        tokens.border.toComposeColor(),
                        CircleShape,
                    ),
            )
        }
        Icon(
            imageVector = if (selected) {
                Icons.Filled.CheckCircle
            } else {
                Icons.Filled.RadioButtonUnchecked
            },
            contentDescription = null,
            tint = if (selected) {
                tokens.textOnAccent.toComposeColor()
            } else {
                tokens.textSecondary.toComposeColor()
            },
            modifier = Modifier.size(18.dp),
        )
        Text(
            label,
            style = PmType.bodyStrong,
            color = if (selected) {
                tokens.textOnAccent.toComposeColor()
            } else {
                tokens.textPrimary.toComposeColor()
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Seleção de clubes (item 6): navegação entre ligas (setas + chips),
 * clubes em grid 3x3 com o card glass do antigo (`ClubCardGlass`
 * tingido pela cor do clube) e o card de informações do clube
 * selecionado mantido à direita, com abas Visão/Elenco/Destaques só
 * com dado real. Sem wizard superior (item 7).
 */
@Composable
private fun ClubSelectionStep(holder: AppHolder, draft: CareerCreationDraft) {
    val tokens = LocalTokens.current
    val leagues = remember(draft.input) {
        CareerCreationEngine.leagueChoices(draft.input)
    }
    var leagueIndex by remember { mutableStateOf(0) }
    var selectedClub by remember(draft) { mutableStateOf<ClubSummary?>(null) }
    var panelTab by remember { mutableStateOf(0) }
    val league = leagues.getOrNull(leagueIndex)

    OldBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = PmLayout.edgeInset, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Título + navegação entre ligas numa barra só: a altura
            // que sobra vai para o grid 3x3 caber inteiro.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Onde você começa",
                    style = PmType.screenTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                )
                LeagueNavButton(
                    icon = Icons.Filled.ChevronLeft,
                    description = "Liga anterior",
                    enabled = leagues.isNotEmpty(),
                    onClick = {
                        leagueIndex =
                            (leagueIndex - 1 + leagues.size) % leagues.size
                    },
                )
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(leagues.indices.toList()) { index ->
                        PmChip(
                            label = leagues[index].name,
                            selected = index == leagueIndex,
                            icon = Icons.Filled.EmojiEvents,
                            onClick = { leagueIndex = index },
                        )
                    }
                }
                if (league != null) {
                    SceneTag(
                        label = "${league.countryCode} · " +
                            "${leagueIndex + 1}/${leagues.size} · " +
                            "${league.clubs.size} clubes",
                        icon = Icons.Filled.EmojiEvents,
                    )
                }
                LeagueNavButton(
                    icon = Icons.Filled.ChevronRight,
                    description = "Próxima liga",
                    enabled = leagues.isNotEmpty(),
                    onClick = {
                        leagueIndex = (leagueIndex + 1) % leagues.size
                    },
                )
            }
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Grid + ações na coluna esquerda; o painel do clube
                // fica com a altura total (antes os botões embaixo
                // dele achatavam o conteúdo).
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlassSurface(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = 10.dp,
                    ) {
                        if (league == null) {
                            EmptyState("Nenhuma liga jogável no pacote.")
                        } else {
                            // Grid 3x3 do pedido do Kaiser: card de
                            // 72dp faz as 3 linhas caberem na altura
                            // da Redmi; ligas maiores rolam só o
                            // excedente.
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.weight(1f),
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                gridItems(
                                    league.clubs,
                                    key = { it.clubId.value },
                                ) { club ->
                                    ClubGlassCard(
                                        club = club,
                                        selected =
                                            selectedClub?.clubId ==
                                                club.clubId,
                                        onClick = {
                                            selectedClub = club
                                            panelTab = 0
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SecondaryButton("Voltar") {
                            when (
                                val result = CareerCreationEngine.back(draft)
                            ) {
                                is CareerCreationResult.Success ->
                                    holder.updateDraft(result.value)
                                is CareerCreationResult.Failure ->
                                    holder.errorMessage = result.error.message
                            }
                        }
                        PrimaryButton(
                            label = selectedClub?.let { "Assumir o ${it.name}" }
                                ?: "Assumir clube",
                            enabled = selectedClub != null,
                        ) {
                            val clubId: ClubId = selectedClub!!.clubId
                            when (
                                val result = CareerCreationEngine
                                    .selectClub(draft, clubId)
                            ) {
                                is CareerCreationResult.Success ->
                                    holder.updateDraft(result.value)
                                is CareerCreationResult.Failure ->
                                    holder.errorMessage = result.error.message
                            }
                        }
                        if (selectedClub == null) {
                            Text(
                                "Escolha um clube primeiro.",
                                style = PmType.meta,
                                color = tokens.warning.toComposeColor(),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.width(364.dp).fillMaxHeight(),
                ) {
                    val club = selectedClub
                    if (club == null) {
                        GlassSurface(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = 12.dp,
                        ) {
                            EmptyScene(
                                icon = Icons.Filled.Shield,
                                title = "Resumo do clube",
                                body = "Escolha um clube no grid para " +
                                    "ver força, orçamento, elenco e " +
                                    "expectativa reais dele.",
                                modifier = Modifier.fillMaxWidth()
                                    .weight(1f),
                            )
                        }
                    } else {
                        ClubSummaryPanel(
                            draft = draft,
                            club = club,
                            leagueClubs = leagues
                                .firstOrNull {
                                    it.competitionId ==
                                        club.leagueCompetitionId
                                }?.clubs ?: emptyList(),
                            panelTab = panelTab,
                            onTab = { panelTab = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LeagueNavButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Box(
        modifier = Modifier
            .size(PmLayout.minTouchTarget)
            .clip(CircleShape)
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tokens.textPrimary.toComposeColor(),
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * Card glass do clube, do `ClubCardGlass` do antigo, redimensionado
 * horizontal (72dp) para o grid 3x3 caber na altura da Redmi: vidro
 * tingido pela cor primária real, faixa da cor secundária (linguagem
 * do uniforme do antigo), escudo gerado à esquerda, nome e força do
 * melhor XI à direita, marcador de seleção no canto.
 */
@Composable
private fun ClubGlassCard(
    club: ClubSummary,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val primary = Color(club.primaryColorArgb)
    val secondary = Color(club.secondaryColorArgb)
    val onPrimary = if (primary.luminance() > 0.55f) {
        tokens.background.toComposeColor()
    } else {
        Color.White
    }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        primary.copy(alpha = 0.90f),
                        primary.copy(alpha = 0.62f),
                    ),
                ),
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                brush = Brush.linearGradient(
                    if (selected) {
                        listOf(
                            tokens.accent.toComposeColor(),
                            tokens.accent.toComposeColor()
                                .copy(alpha = 0.5f),
                        )
                    } else {
                        listOf(
                            secondary.copy(alpha = 0.6f),
                            Color.White.copy(alpha = 0.18f),
                        )
                    },
                ),
                shape = shape,
            )
            .clickable(onClick = onClick),
    ) {
        // Faixa do uniforme: cor secundária real na base do card.
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .align(Alignment.BottomStart)
                .background(secondary.copy(alpha = 0.85f)),
        )
        // Brilho de vidro no topo, como o GlassSurface do antigo.
        Box(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CrestSlot(name = club.name, primaryColor = primary, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    club.name,
                    style = PmType.bodyStrong,
                    color = onPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                club.bestElevenStrengthTenths?.let { tenths ->
                    Text(
                        "Força XI " +
                            PtBrFormat.decimal1(tenths / 10.0),
                        style = PmType.meta,
                        color = onPrimary.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) {
                            tokens.accent.toComposeColor()
                        } else {
                            Color.Transparent
                        },
                    )
                    .border(
                        1.5.dp,
                        if (selected) {
                            tokens.accent.toComposeColor()
                        } else {
                            onPrimary.copy(alpha = 0.8f)
                        },
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Clube selecionado",
                        tint = tokens.textOnAccent.toComposeColor(),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

/**
 * Mini-medidor do painel do clube: valor, rótulo e barra fina na
 * mesma coluna — três cabem lado a lado na altura de um gauge.
 */
@Composable
private fun MiniStat(
    label: String,
    value: String,
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            "$label $value",
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.accent.toComposeColor()),
            )
        }
    }
}

/** Card de informações do clube selecionado, mantido como estava. */
@Composable
private fun ClubSummaryPanel(
    draft: CareerCreationDraft,
    club: ClubSummary,
    leagueClubs: List<ClubSummary>,
    panelTab: Int,
    onTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    // Elenco real do pacote (draft.input), sem dado inventado.
    val squad = remember(draft.input, club.clubId) {
        draft.input.playerBases.values
            .filter { it.clubId == club.clubId }
            .sortedWith(
                compareByDescending<
                    com.kaiser.promanager.core.model.PlayerBase,
                > { it.overall }.thenBy { it.name },
            )
    }
    val tabs = buildList {
        add("Visão")
        if (squad.isNotEmpty()) add("Elenco")
        if (squad.isNotEmpty()) add("Destaques")
    }
    val tab = panelTab.coerceIn(0, tabs.lastIndex)
    ClubTintBackground(
        primary = Color(club.primaryColorArgb),
        modifier = modifier.clip(RoundedCornerShape(PmLayout.cardRadius)),
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxSize().padding(6.dp),
            contentPadding = 12.dp,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CrestSlot(
                    name = club.name,
                    primaryColor = Color(club.primaryColorArgb),
                    size = 46.dp,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        club.name,
                        style = PmType.blockTitle,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 2,
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SceneTag(
                            label = club.leagueName,
                            icon = Icons.Filled.EmojiEvents,
                        )
                        club.expectationLabel?.let { expectation ->
                            SceneTag(label = expectation)
                        }
                    }
                }
                club.bestElevenStrengthTenths?.let { tenths ->
                    RingGauge(
                        fraction = (tenths / 1000f).coerceIn(0f, 1f),
                        centerLabel = PtBrFormat.decimal1(tenths / 10.0),
                        size = 52.dp,
                    )
                }
            }
            // Reputação/orçamento/folha numa linha de mini-medidores
            // (antes: 3 gauges empilhados comiam a altura do painel).
            // Orçamento relativo ao maior da mesma liga; vals locais
            // porque smart cast de outro módulo quebra.
            val leagueMaxBudget = leagueClubs
                .mapNotNull { it.transferBudgetEur }
                .maxOrNull()
            val transferBudgetEur = club.transferBudgetEur
            val wageBudgetWeeklyEur = club.wageBudgetWeeklyEur
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniStat(
                    label = "Reputação",
                    value = club.reputation.toString(),
                    fraction = (club.reputation / 100f).coerceIn(0f, 1f),
                    modifier = Modifier.weight(1f),
                )
                if (transferBudgetEur != null &&
                    leagueMaxBudget != null &&
                    leagueMaxBudget > 0L
                ) {
                    MiniStat(
                        label = "Orçamento",
                        value = eur(transferBudgetEur),
                        fraction = (transferBudgetEur.toFloat() /
                            leagueMaxBudget.toFloat()).coerceIn(0f, 1f),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (wageBudgetWeeklyEur != null &&
                    wageBudgetWeeklyEur > 0L
                ) {
                    MiniStat(
                        label = "Folha / teto",
                        value = eur(club.wageBillWeeklyEur),
                        fraction = (club.wageBillWeeklyEur.toFloat() /
                            wageBudgetWeeklyEur.toFloat())
                            .coerceIn(0f, 1f),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (tabs.size > 1) {
                PmTabs(
                    labels = tabs,
                    selectedIndex = tab,
                    onSelect = onTab,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            when (tabs[tab]) {
                "Elenco" -> LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(squad, key = { it.id.value }) { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                p.primaryPosition.labelPt,
                                style = PmType.meta,
                                color = tokens.textSecondary.toComposeColor(),
                                modifier = Modifier.width(36.dp),
                            )
                            Text(
                                p.name,
                                style = PmType.body,
                                color = tokens.textPrimary.toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${p.age} anos",
                                style = PmType.meta,
                                color = tokens.textSecondary.toComposeColor(),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                p.overall.toString(),
                                style = PmType.bodyStrong,
                                color = tokens.textPrimary.toComposeColor(),
                            )
                        }
                    }
                }
                "Destaques" -> Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1.4f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            "Melhores do elenco",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                        )
                        squad.take(4).forEach { p ->
                            DetailLine(
                                "${p.name} · ${p.primaryPosition.labelPt}",
                                "OVR ${p.overall} · ${eur(p.marketValueEur)}",
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            "Promessa da base",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                        )
                        val prospect = squad.filter { it.age <= 21 }
                            .maxByOrNull { it.potential }
                        if (prospect != null) {
                            Text(
                                prospect.name,
                                style = PmType.bodyStrong,
                                color = tokens.textPrimary
                                    .toComposeColor(),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${prospect.age} anos · OVR " +
                                    "${prospect.overall} → pot. " +
                                    "${prospect.potential}",
                                style = PmType.meta,
                                color = tokens.textSecondary
                                    .toComposeColor(),
                                maxLines = 2,
                            )
                        } else {
                            Text(
                                "Sem sub-21 no elenco.",
                                style = PmType.meta,
                                color = tokens.textSecondary
                                    .toComposeColor(),
                            )
                        }
                    }
                }
                else -> {
                    // Visão em 2 colunas: 10 linhas viram 5, sem rolar.
                    val lines = listOf<Pair<String, String?>>(
                        "Elenco" to "${club.squadSize} jogadores",
                        "Média elenco" to club.squadAverageOverallTenths
                            ?.let { PtBrFormat.decimal1(it / 10.0) },
                        "Idade média" to club.averageAgeTenths
                            ?.let { PtBrFormat.decimal1(it / 10.0) },
                        "Margem de folha" to club.wageMarginWeeklyEur
                            ?.let { signedEur(it) },
                        "Pos. esperada" to club.expectedLeaguePosition
                            ?.toString(),
                        "Expectativa" to club.expectationLabel,
                        "Estadual" to club.stateChampionshipName,
                        "Estádio" to club.stadiumName?.let { name ->
                            club.stadiumCapacity?.let { capacity ->
                                "$name · " +
                                    PtBrFormat.integer(capacity.toLong())
                            } ?: name
                        },
                    ).filter { it.second != null }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        lines.chunked(2).forEach { pair ->
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(14.dp),
                            ) {
                                pair.forEach { (label, value) ->
                                    Column(Modifier.weight(1f)) {
                                        DetailLine(label, value)
                                    }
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
}

/** Fases da conversa com o presidente, como no antigo. */
private enum class InterviewPhase { QUESTIONS, SUMMARY, PRESEASON }

/** Rótulo PT-BR do tema de cada pergunta (resumo do acordo). */
private fun topicLabel(topic: BoardInterviewTopic): String = when (topic) {
    BoardInterviewTopic.AMBITION -> "Ambição"
    BoardInterviewTopic.PLAYING_STYLE -> "Estilo de jogo"
    BoardInterviewTopic.YOUTH -> "Base"
    BoardInterviewTopic.FINANCES -> "Finanças"
    BoardInterviewTopic.SQUAD_MARKET -> "Elenco e mercado"
    BoardInterviewTopic.FANS -> "Torcida"
    BoardInterviewTopic.PRESSURE -> "Pressão"
    BoardInterviewTopic.STAFF_STRUCTURE -> "Comissão técnica"
    BoardInterviewTopic.LONG_TERM -> "Longo prazo"
    BoardInterviewTopic.DISCIPLINE -> "Vestiário"
    BoardInterviewTopic.STATE_CHAMPIONSHIP -> "Estadual"
}

/**
 * Tags de impacto da resposta, derivadas dos efeitos reais da opção no
 * núcleo (o `impactBadge` do antigo, sem número inventado: orçamento é
 * em semanas de receita, como o motor declara).
 */
private fun impactTags(option: BoardInterviewOption): List<String> {
    val e = option.effects
    fun signed(value: Int): String = if (value > 0) "+$value" else "$value"
    return buildList {
        if (e.confidenceDelta != 0) {
            add("Confiança ${signed(e.confidenceDelta)}")
        }
        if (e.patienceDelta != 0) add("Paciência ${signed(e.patienceDelta)}")
        if (e.ambitionDelta != 0) add("Ambição ${signed(e.ambitionDelta)}")
        if (e.budgetDeltaWeeksOfRevenue != 0) {
            add(
                "Orçamento ${signed(e.budgetDeltaWeeksOfRevenue)} " +
                    "sem. de receita",
            )
        }
        if (e.fanSupportDelta != 0) {
            add("Torcida ${signed(e.fanSupportDelta)}")
        }
        if (e.moraleDelta != 0) add("Moral ${signed(e.moraleDelta)}")
        option.stateChampionshipTargetPosition?.let { target ->
            add(
                if (target == 1) {
                    "Meta no Estadual: título"
                } else {
                    "Meta no Estadual: top $target"
                },
            )
        }
        if (isEmpty()) add("Sem impacto direto")
    }
}

/**
 * Reação do presidente a cada resposta, encenação do antigo gerada do
 * sinal mais forte dos efeitos reais da opção escolhida — nenhuma
 * promessa de valor que o núcleo não declarou.
 */
private fun presidentReaction(
    option: BoardInterviewOption,
    clubName: String?,
): String {
    val e = option.effects
    val club = clubName ?: "o clube"
    return when {
        e.confidenceDelta >= 4 ->
            "Excelente! É essa ambição que eu queria ouvir para $club. " +
                "O conselho vai cobrar à altura, mas você terá meu apoio."
        e.budgetDeltaWeeksOfRevenue > 0 ->
            "Entendido. Vou alinhar com o financeiro o reforço de " +
                "orçamento que essa postura pede — e a cobrança vem junto."
        e.patienceDelta >= 4 ->
            "Sensato. Construção leva tempo, e você terá a paciência " +
                "da diretoria para fazer do seu jeito."
        e.fanSupportDelta >= 4 ->
            "A torcida vai gostar de ouvir isso. Arquibancada cheia " +
                "também é receita e pressão no adversário."
        e.confidenceDelta <= -3 ->
            "Uma postura cautelosa. Registro aqui: esperamos evolução " +
                "coletiva a cada rodada, mesmo sem promessa grande."
        e.budgetDeltaWeeksOfRevenue < 0 ->
            "Responsabilidade fiscal é bem-vinda. Caixa preservado " +
                "também é reforço no momento certo."
        else ->
            "Registrado. É um plano coerente com o momento de $club — " +
                "agora é fazer valer em campo."
    }
}

/** Opção de pré-temporada montada só com clubes/forças reais do pacote. */
private data class PreSeasonChoice(
    val id: String,
    val label: String,
    val description: String,
    val reaction: String,
    val opponents: List<Pair<String, Int>>,
    val averageStrengthTenths: Int?,
)

/**
 * Opções de pré-temporada nos três níveis do antigo (Fácil/Nivelado/
 * Difícil), com adversários reais escolhidos pela força do melhor XI
 * no pacote. O núcleo ainda não tem sistema de amistosos/pré-temporada:
 * a escolha é apresentação e conversa, sem prêmio nem efeito fingido
 * (bloqueio registrado no relatório da frente).
 */
private fun preSeasonChoices(
    draft: CareerCreationDraft,
    userClubId: ClubId,
): List<PreSeasonChoice> {
    val strengthByClub: Map<ClubId, Int> = draft.input.playerBases.values
        .groupBy { it.clubId }
        .mapNotNull { (clubIdOrNull, players) ->
            val clubId = clubIdOrNull ?: return@mapNotNull null
            val top = players.map { it.overall }.sortedDescending().take(11)
            if (top.size < 11) {
                null
            } else {
                clubId to (top.sum() * 10 / top.size)
            }
        }.toMap()
    val userStrength = strengthByClub[userClubId] ?: return emptyList()
    val candidates = strengthByClub.entries
        .filter { it.key != userClubId }
        .mapNotNull { (clubId, strength) ->
            draft.input.clubBases[clubId]?.let { base ->
                Triple(base.name, strength, clubId)
            }
        }
    fun pick(targetOffset: Int): List<Pair<String, Int>> = candidates
        .sortedBy { kotlin.math.abs(it.second - (userStrength + targetOffset)) }
        .take(4)
        .map { it.first to it.second }
    fun choice(
        id: String,
        label: String,
        description: String,
        reaction: String,
        targetOffset: Int,
    ): PreSeasonChoice {
        val opponents = pick(targetOffset)
        return PreSeasonChoice(
            id = id,
            label = label,
            description = description,
            reaction = reaction,
            opponents = opponents,
            averageStrengthTenths = opponents
                .takeIf { it.isNotEmpty() }
                ?.let { list -> list.sumOf { it.second } / list.size },
        )
    }
    return listOf(
        choice(
            id = "easy",
            label = "Fácil",
            description = "Adversários abaixo do seu elenco. " +
                "Ideal para testes de formação.",
            reaction = "Boa escolha para dar ritmo ao elenco e testar " +
                "variações táticas sem pressão excessiva.",
            targetOffset = -40,
        ),
        choice(
            id = "balanced",
            label = "Nivelado",
            description = "Confrontos parelhos com o seu elenco. " +
                "Alta competitividade.",
            reaction = "Teste equilibrado na medida certa. Vai nos dar " +
                "uma leitura real de onde a equipe está.",
            targetOffset = 0,
        ),
        choice(
            id = "hard",
            label = "Difícil",
            description = "Adversários acima do seu elenco. " +
                "Teste máximo antes da temporada.",
            reaction = "Desafio ambicioso. Excelente vitrine para o " +
                "elenco se corresponder em campo.",
            targetOffset = 40,
        ),
    )
}

/**
 * Entrevista com o presidente transportada inteira do antigo,
 * adaptando o formato ao horizontal (item 8): cabeçalho da conversa,
 * bolhas com avatar, "digitando" animado, tags de impacto, reação do
 * presidente a cada resposta, resumo do acordo e, no pós-entrevista
 * (item 9), seleção de pré-temporada e apresentação do Estadual no
 * padrão de card do antigo. Perguntas, respostas e envio são os
 * comandos existentes do núcleo; sem wizard superior (item 7).
 */
@Composable
private fun InterviewStep(holder: AppHolder, draft: CareerCreationDraft) {
    val tokens = LocalTokens.current
    val questions: List<BoardInterviewQuestion> = remember(draft) {
        when (val result = CareerCreationEngine.interviewQuestions(draft)) {
            is CareerCreationResult.Success -> result.value
            is CareerCreationResult.Failure -> {
                holder.errorMessage = result.error.message
                emptyList()
            }
        }
    }
    var index by remember(draft.selectedClubId) { mutableStateOf(0) }
    var answers by remember(draft.selectedClubId) {
        mutableStateOf(draft.interviewAnswers)
    }
    var typing by remember(draft.selectedClubId) { mutableStateOf(true) }
    var phase by remember(draft.selectedClubId) {
        mutableStateOf(InterviewPhase.QUESTIONS)
    }
    var preSeasonChoice by remember(draft.selectedClubId) {
        mutableStateOf<String?>(null)
    }
    val club = draft.selectedClubId?.let {
        CareerCreationEngine.clubSummary(draft.input, it)
    }
    val clubName = club?.name
        ?: draft.selectedClubId?.let { draft.input.clubBases[it]?.name }
    val managerName = draft.managerName ?: "Você"
    val managerAvatar = draft.avatar
        ?: ManagerAvatarCatalog.defaultSelection
    val preSeason = remember(draft) {
        draft.selectedClubId?.let { preSeasonChoices(draft, it) }
            ?: emptyList()
    }

    // "Digitando" breve antes de cada pergunta do presidente.
    LaunchedEffect(index, phase) {
        if (phase == InterviewPhase.QUESTIONS && questions.isNotEmpty()) {
            typing = true
            delay(700)
            typing = false
        } else {
            typing = false
        }
    }
    val listState = rememberLazyListState()
    val answeredCount = questions.count { answers[it.id] != null }
    // Clima da conversa: soma real dos efeitos das respostas já dadas
    // (confiança/paciência declaradas pelo núcleo), para o cabeçalho
    // reagir visualmente a cada resposta — sem humor inventado.
    val answeredOptions = questions.mapNotNull { question ->
        question.options.firstOrNull { it.id == answers[question.id] }
    }
    val moodConfidence = answeredOptions
        .sumOf { it.effects.confidenceDelta }
    val moodPatience = answeredOptions
        .sumOf { it.effects.patienceDelta }
    LaunchedEffect(index, typing, phase, answeredCount, preSeasonChoice) {
        val target = listState.layoutInfo.totalItemsCount - 1
        if (target >= 0) listState.animateScrollToItem(target)
    }

    OldBackground(
        primary = club?.let { Color(it.primaryColorArgb) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = PmLayout.edgeInset, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (questions.isEmpty()) {
                GlassSurface(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = 12.dp,
                ) {
                    EmptyScene(
                        icon = Icons.Filled.Handshake,
                        title = "Entrevista indisponível",
                        body = "Nenhuma pergunta de entrevista " +
                            "para este clube.",
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Conversa inteira: perguntas, respostas com impacto,
                    // reações, resumo e pós-entrevista.
                    GlassSurface(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        contentPadding = 12.dp,
                    ) {
                        ChatHeader(
                            club = club,
                            clubName = clubName,
                            moodConfidence = moodConfidence
                                .takeIf { answeredCount > 0 },
                            moodPatience = moodPatience
                                .takeIf { answeredCount > 0 },
                            status = when {
                                typing -> "digitando…"
                                phase == InterviewPhase.QUESTIONS ->
                                    "pergunta ${index + 1} de " +
                                        "${questions.size}"
                                phase == InterviewPhase.SUMMARY ->
                                    "resumo do acordo"
                                else -> "pré-temporada e Estadual"
                            },
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                if (phase == InterviewPhase.QUESTIONS) {
                                    "Pergunta ${index + 1} de " +
                                        "${questions.size}"
                                } else {
                                    "Entrevista concluída"
                                },
                                style = PmType.meta,
                                color = tokens.textSecondary
                                    .toComposeColor(),
                                maxLines = 1,
                            )
                            val progressFraction by animateFloatAsState(
                                targetValue = if (questions.isEmpty()) {
                                    0f
                                } else {
                                    answeredCount.toFloat() /
                                        questions.size
                                },
                                animationSpec = tween(350),
                                label = "interviewProgress",
                            )
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        tokens.surfaceElevated
                                            .toComposeColor(),
                                    ),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(progressFraction)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            tokens.accent.toComposeColor(),
                                        ),
                                )
                            }
                            Text(
                                "$answeredCount/${questions.size}",
                                style = PmType.meta,
                                color = tokens.textPrimary.toComposeColor(),
                                maxLines = 1,
                            )
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // No resumo/pré-temporada o histórico
                            // recolhe: só o card da fase, sem rolagem
                            // longa até o fim da conversa.
                            val visible = if (
                                phase == InterviewPhase.QUESTIONS
                            ) {
                                questions.take(index + 1)
                            } else {
                                emptyList()
                            }
                            items(visible, key = { it.id }) { question ->
                                val answerId = answers[question.id]
                                val isCurrent =
                                    phase == InterviewPhase.QUESTIONS &&
                                        question == questions[index]
                                Column(
                                    verticalArrangement =
                                        Arrangement.spacedBy(8.dp),
                                ) {
                                    if (!(isCurrent && typing)) {
                                        ChatBubble(
                                            author = "Presidente" +
                                                (clubName?.let { " · $it" }
                                                    ?: ""),
                                            text = question.prompt,
                                            fromPresident = true,
                                            club = club,
                                            managerAvatar = managerAvatar,
                                        )
                                    }
                                    if (answerId != null && !isCurrent) {
                                        question.options
                                            .firstOrNull { it.id == answerId }
                                            ?.let { option ->
                                                ChatBubble(
                                                    author = managerName,
                                                    text = option.label,
                                                    fromPresident = false,
                                                    club = club,
                                                    managerAvatar =
                                                        managerAvatar,
                                                    tags = impactTags(option),
                                                )
                                                ChatBubble(
                                                    author = "Presidente" +
                                                        (clubName?.let {
                                                            " · $it"
                                                        } ?: ""),
                                                    text = presidentReaction(
                                                        option,
                                                        clubName,
                                                    ),
                                                    fromPresident = true,
                                                    club = club,
                                                    managerAvatar =
                                                        managerAvatar,
                                                )
                                            }
                                    }
                                }
                            }
                            if (typing && phase == InterviewPhase.QUESTIONS) {
                                item(key = "typing") {
                                    TypingBubble(club, clubName)
                                }
                            }
                            if (phase != InterviewPhase.QUESTIONS) {
                                item(key = "summary-intro") {
                                    ChatBubble(
                                        author = "Presidente" +
                                            (clubName?.let { " · $it" } ?: ""),
                                        text = "Fechamos o acordo, " +
                                            "$managerName. Aqui está o " +
                                            "resumo do que combinamos:",
                                        fromPresident = true,
                                        club = club,
                                        managerAvatar = managerAvatar,
                                    )
                                }
                                item(key = "summary") {
                                    InterviewSummaryCard(
                                        draft = draft,
                                        club = club,
                                        clubName = clubName,
                                        questions = questions,
                                        answers = answers,
                                    )
                                }
                            }
                            if (phase == InterviewPhase.PRESEASON) {
                                item(key = "preseason-intro") {
                                    ChatBubble(
                                        author = "Presidente" +
                                            (clubName?.let { " · $it" } ?: ""),
                                        text = "Antes da temporada começar, " +
                                            "como você quer a " +
                                            "pré-temporada da equipe?",
                                        fromPresident = true,
                                        club = club,
                                        managerAvatar = managerAvatar,
                                    )
                                }
                                items(
                                    preSeason,
                                    key = { "preseason-${it.id}" },
                                ) { choice ->
                                    PreSeasonCard(
                                        choice = choice,
                                        selected =
                                            preSeasonChoice == choice.id,
                                        onClick = {
                                            preSeasonChoice = choice.id
                                        },
                                    )
                                }
                                val chosen = preSeason
                                    .firstOrNull { it.id == preSeasonChoice }
                                if (chosen != null) {
                                    item(key = "preseason-reaction") {
                                        ChatBubble(
                                            author = "Presidente" +
                                                (clubName?.let { " · $it" }
                                                    ?: ""),
                                            text = chosen.reaction,
                                            fromPresident = true,
                                            club = club,
                                            managerAvatar = managerAvatar,
                                        )
                                    }
                                } else if (preSeasonChoice == "skip") {
                                    item(key = "preseason-skip") {
                                        ChatBubble(
                                            author = "Presidente" +
                                                (clubName?.let { " · $it" }
                                                    ?: ""),
                                            text = "Sem pré-temporada, " +
                                                "então. Direto para a " +
                                                "competição — que o " +
                                                "elenco chegue pronto.",
                                            fromPresident = true,
                                            club = club,
                                            managerAvatar = managerAvatar,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // Painel lateral: respostas / acordo / envio.
                    Column(
                        modifier = Modifier.width(380.dp).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (phase) {
                            InterviewPhase.QUESTIONS -> {
                                val question = questions[index]
                                SectionHeader(
                                    title = "Sua resposta · " +
                                        topicLabel(question.topic),
                                    icon = Icons.Filled.BusinessCenter,
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(
                                            rememberScrollState(),
                                        ),
                                    verticalArrangement =
                                        Arrangement.spacedBy(8.dp),
                                ) {
                                    question.options.forEach { option ->
                                        ReplyOptionCard(
                                            option = option,
                                            selected =
                                                answers[question.id] ==
                                                    option.id,
                                            enabled = !typing,
                                            onClick = {
                                                answers = answers +
                                                    (question.id to option.id)
                                                if (
                                                    index <
                                                    questions.lastIndex
                                                ) {
                                                    index++
                                                } else {
                                                    phase =
                                                        InterviewPhase.SUMMARY
                                                }
                                            },
                                        )
                                    }
                                    if (typing) {
                                        Text(
                                            "O presidente está digitando…",
                                            style = PmType.meta,
                                            color = tokens.textSecondary
                                                .toComposeColor(),
                                        )
                                    }
                                }
                                SecondaryButton(
                                    "Pergunta anterior",
                                    enabled = index > 0,
                                ) { if (index > 0) index-- }
                            }
                            InterviewPhase.SUMMARY -> {
                                GlassSurface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentPadding = 12.dp,
                                ) {
                                    SectionHeader(
                                        title = "Acordo fechado?",
                                        icon = Icons.Filled.Handshake,
                                    )
                                    Column(
                                        verticalArrangement =
                                            Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            "Revise o resumo ao lado. " +
                                                "Depois vêm a " +
                                                "pré-temporada e a " +
                                                "apresentação da primeira " +
                                                "competição.",
                                            style = PmType.body,
                                            color = tokens.textSecondary
                                                .toComposeColor(),
                                        )
                                        DetailLine("Clube", clubName)
                                        DetailLine(
                                            "Expectativa",
                                            club?.expectationLabel,
                                        )
                                        DetailLine(
                                            "Posição esperada",
                                            club?.expectedLeaguePosition
                                                ?.toString(),
                                        )
                                    }
                                }
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(10.dp),
                                ) {
                                    SecondaryButton("Revisar respostas") {
                                        phase = InterviewPhase.QUESTIONS
                                        index = 0
                                    }
                                    PrimaryButton(
                                        label = "Pré-temporada e Estadual",
                                    ) { phase = InterviewPhase.PRESEASON }
                                }
                            }
                            InterviewPhase.PRESEASON -> {
                                // Apresentação do Estadual no painel
                                // lateral: na conversa ficam só os
                                // cards de pré-temporada.
                                StateChampionshipCard(
                                    draft = draft,
                                    club = club,
                                    clubName = clubName,
                                    questions = questions,
                                    answers = answers,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement =
                                        Arrangement.spacedBy(8.dp),
                                ) {
                                        Text(
                                            when (preSeasonChoice) {
                                                null ->
                                                    "Escolha o nível da " +
                                                        "pré-temporada ao " +
                                                        "lado, deixe o " +
                                                        "auxiliar escolher " +
                                                        "ou pule direto " +
                                                        "para a competição."
                                                "skip" ->
                                                    "Pré-temporada pulada: " +
                                                        "a temporada começa " +
                                                        "direto na primeira " +
                                                        "competição."
                                                else -> {
                                                    val label = preSeason
                                                        .firstOrNull {
                                                            it.id ==
                                                                preSeasonChoice
                                                        }?.label ?: ""
                                                    "Pré-temporada de nível " +
                                                        "$label escolhida."
                                                }
                                            },
                                            style = PmType.meta,
                                            color = tokens.textSecondary
                                                .toComposeColor(),
                                        )
                                        Row(
                                            horizontalArrangement =
                                                Arrangement.spacedBy(8.dp),
                                        ) {
                                        PmChip(
                                            label = "Auxiliar escolhe",
                                            selected =
                                                preSeasonChoice == "balanced",
                                            icon = Icons.Filled.Groups,
                                            onClick = {
                                                preSeasonChoice = "balanced"
                                            },
                                        )
                                        PmChip(
                                            label = "Pular pré-temporada",
                                            selected =
                                                preSeasonChoice == "skip",
                                            icon = Icons.Filled.PlayArrow,
                                            onClick = {
                                                preSeasonChoice = "skip"
                                            },
                                        )
                                        }
                                }
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(10.dp),
                                ) {
                                    SecondaryButton("Voltar ao resumo") {
                                        phase = InterviewPhase.SUMMARY
                                    }
                                    PrimaryButton(
                                        label = "Enviar respostas",
                                    enabled =
                                        answers.size == questions.size &&
                                            preSeasonChoice != null,
                                    disabledReason = when {
                                        answers.size < questions.size ->
                                            "Faltam " +
                                                "${questions.size - answers.size} " +
                                                "resposta(s)."
                                        preSeasonChoice == null ->
                                            "Escolha a pré-temporada " +
                                                "para enviar."
                                        else -> null
                                    },
                                ) {
                                        when (
                                            val result =
                                                CareerCreationEngine
                                                    .submitInterviewAnswers(
                                                        draft,
                                                        answers,
                                                    )
                                        ) {
                                            is CareerCreationResult
                                                .Success ->
                                                holder.updateDraft(
                                                    result.value,
                                                )
                                            is CareerCreationResult
                                                .Failure ->
                                                holder.errorMessage =
                                                    result.error.message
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
}

/** Cabeçalho da conversa, do `ChatConversationHeader` do antigo. */
@Composable
private fun ChatHeader(
    club: ClubSummary?,
    clubName: String?,
    status: String,
    moodConfidence: Int? = null,
    moodPatience: Int? = null,
) {
    val tokens = LocalTokens.current
    // Reação visual do presidente: a pílula de clima muda de cor com o
    // sinal da confiança acumulada das respostas reais (verde sobe,
    // alerta desce, acento neutro) e anima a troca a cada resposta.
    val moodColor by animateColorAsState(
        targetValue = when {
            moodConfidence == null -> tokens.accent.toComposeColor()
            moodConfidence > 0 -> tokens.success.toComposeColor()
            moodConfidence < 0 -> tokens.warning.toComposeColor()
            else -> tokens.accent.toComposeColor()
        },
        animationSpec = tween(350),
        label = "presidentMood",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (club != null) {
            CrestSlot(
                name = club.name,
                primaryColor = Color(club.primaryColorArgb),
                size = 40.dp,
            )
        } else {
            InitialsAvatar(clubName, PmLayout.minifaceSize)
        }
        Column(Modifier.weight(1f)) {
            Text(
                "Presidente" + (clubName?.let { " do $it" } ?: ""),
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(tokens.success.toComposeColor()),
                )
                Text(
                    status,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                )
            }
        }
        if (moodConfidence != null) {
            fun signed(value: Int): String =
                if (value > 0) "+$value" else "$value"
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(moodColor.copy(alpha = 0.16f))
                    .border(
                        1.dp,
                        moodColor.copy(alpha = 0.55f),
                        RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Handshake,
                    contentDescription = null,
                    tint = moodColor,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    "Confiança ${signed(moodConfidence)}" +
                        (moodPatience?.let {
                            " · Paciência ${signed(it)}"
                        } ?: ""),
                    style = PmType.meta,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        club?.expectationLabel?.let { expectation ->
            PmChip(label = expectation, icon = Icons.Filled.EmojiEvents)
        }
    }
}

/** Opção de resposta em card, com as tags de impacto reais. */
@Composable
private fun ReplyOptionCard(
    option: BoardInterviewOption,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PmLayout.minTouchTarget)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .border(
                1.dp,
                tokens.border.toComposeColor(),
                RoundedCornerShape(12.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (selected) {
                    Icons.Filled.CheckCircle
                } else {
                    Icons.Filled.RadioButtonUnchecked
                },
                contentDescription = null,
                tint = if (selected) {
                    tokens.textOnAccent.toComposeColor()
                } else {
                    tokens.textSecondary.toComposeColor()
                },
                modifier = Modifier.size(20.dp),
            )
            Text(
                option.label,
                style = PmType.bodyStrong,
                color = if (selected) {
                    tokens.textOnAccent.toComposeColor()
                } else {
                    tokens.textPrimary.toComposeColor()
                },
                modifier = Modifier.weight(1f),
            )
        }
        ImpactTagRow(
            tags = impactTags(option),
            onAccent = selected,
        )
    }
}

/** Tags de impacto (`ChatImpactTag` do antigo) em pílulas. */
@Composable
private fun ImpactTagRow(tags: List<String>, onAccent: Boolean = false) {
    val tokens = LocalTokens.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(tags) { tag ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (onAccent) {
                            tokens.textOnAccent.toComposeColor()
                                .copy(alpha = 0.16f)
                        } else {
                            tokens.accent.toComposeColor()
                                .copy(alpha = 0.16f)
                        },
                    )
                    .border(
                        1.dp,
                        if (onAccent) {
                            tokens.textOnAccent.toComposeColor()
                                .copy(alpha = 0.4f)
                        } else {
                            tokens.accent.toComposeColor()
                                .copy(alpha = 0.45f)
                        },
                        RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    tag,
                    style = PmType.meta,
                    color = if (onAccent) {
                        tokens.textOnAccent.toComposeColor()
                    } else {
                        tokens.textPrimary.toComposeColor()
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Bolha de chat do antigo: presidente à esquerda com o escudo do
 * clube, treinador à direita com o avatar desenhado e tags de impacto.
 */
@Composable
private fun ChatBubble(
    author: String,
    text: String,
    fromPresident: Boolean,
    club: ClubSummary?,
    managerAvatar: ManagerAvatarSelection,
    tags: List<String> = emptyList(),
) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (fromPresident) {
            Arrangement.Start
        } else {
            Arrangement.End
        },
    ) {
        if (fromPresident) {
            if (club != null) {
                CrestSlot(
                    name = club.name,
                    primaryColor = Color(club.primaryColorArgb),
                    size = 34.dp,
                )
            } else {
                InitialsAvatar(author, 34.dp)
            }
            Spacer(Modifier.width(8.dp))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .clip(
                    RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = if (fromPresident) 4.dp else 14.dp,
                        bottomEnd = if (fromPresident) 14.dp else 4.dp,
                    ),
                )
                .background(
                    if (fromPresident) {
                        tokens.surfaceElevated.toComposeColor()
                    } else {
                        tokens.accent.toComposeColor()
                    },
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                author,
                style = PmType.meta,
                color = if (fromPresident) {
                    tokens.textSecondary.toComposeColor()
                } else {
                    tokens.textOnAccent.toComposeColor()
                },
            )
            Text(
                text,
                style = PmType.body,
                color = if (fromPresident) {
                    tokens.textPrimary.toComposeColor()
                } else {
                    tokens.textOnAccent.toComposeColor()
                },
            )
            if (tags.isNotEmpty()) {
                ImpactTagRow(tags = tags, onAccent = !fromPresident)
            }
        }
        if (!fromPresident) {
            Spacer(Modifier.width(8.dp))
            ManagerAvatarCanvas(managerAvatar, 34.dp)
        }
    }
}

/** Indicador "digitando" com pontos em sequência, como no antigo. */
@Composable
private fun TypingBubble(club: ClubSummary?, clubName: String?) {
    val tokens = LocalTokens.current
    val phase = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            phase.animateTo(3f, tween(durationMillis = 900))
            phase.snapTo(0f)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (club != null) {
            CrestSlot(
                name = club.name,
                primaryColor = Color(club.primaryColorArgb),
                size = 36.dp,
            )
        } else {
            InitialsAvatar("Presidente", 36.dp)
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(tokens.surfaceElevated.toComposeColor())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { dot ->
                val distance = kotlin.math.abs(phase.value - dot)
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            tokens.textSecondary.toComposeColor().copy(
                                alpha = (1f - distance * 0.45f)
                                    .coerceIn(0.25f, 1f),
                            ),
                        ),
                )
            }
        }
        Text(
            "Presidente" + (clubName?.let { " do $it" } ?: "") +
                " está digitando…",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
        )
    }
}

/**
 * Card-resumo do acordo, do `ChatSummaryCard` do antigo: respostas por
 * tema e o total real dos efeitos que o núcleo vai aplicar.
 */
@Composable
private fun InterviewSummaryCard(
    draft: CareerCreationDraft,
    club: ClubSummary?,
    clubName: String?,
    questions: List<BoardInterviewQuestion>,
    answers: Map<String, String>,
) {
    val tokens = LocalTokens.current
    val chosen = questions.mapNotNull { question ->
        question.options.firstOrNull { it.id == answers[question.id] }
            ?.let { question to it }
    }
    val totals = chosen.fold(
        BoardInterviewOption(id = "total", label = "total"),
    ) { acc, (_, option) ->
        val a = acc.effects
        val e = option.effects
        acc.copy(
            effects = a.copy(
                confidenceDelta = (a.confidenceDelta + e.confidenceDelta)
                    .coerceIn(-20, 20),
                patienceDelta = (a.patienceDelta + e.patienceDelta)
                    .coerceIn(-20, 20),
                ambitionDelta = (a.ambitionDelta + e.ambitionDelta)
                    .coerceIn(-20, 20),
                budgetDeltaWeeksOfRevenue =
                    (a.budgetDeltaWeeksOfRevenue +
                        e.budgetDeltaWeeksOfRevenue).coerceIn(-8, 8),
                fanSupportDelta = (a.fanSupportDelta + e.fanSupportDelta)
                    .coerceIn(-20, 20),
                moraleDelta = (a.moraleDelta + e.moraleDelta)
                    .coerceIn(-20, 20),
            ),
        )
    }
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = 12.dp,
    ) {
        SectionHeader(
            title = "Resumo do acordo",
            icon = Icons.Filled.Handshake,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            draft.avatar?.let { avatar ->
                ManagerAvatarCanvas(avatar, 44.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    draft.managerName ?: "Treinador",
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                )
                Text(
                    listOfNotNull(
                        clubName,
                        club?.expectationLabel,
                        club?.expectedLeaguePosition?.let {
                            "posição esperada $it"
                        },
                    ).joinToString(" · "),
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 2,
                )
            }
            if (club != null) {
                CrestSlot(
                    name = club.name,
                    primaryColor = Color(club.primaryColorArgb),
                    size = 44.dp,
                )
            }
        }
        // Respostas em 2 colunas: 11 temas em 6 fileiras, sem rolar.
        chosen.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                pair.forEach { (question, option) ->
                    Column(Modifier.weight(1f)) {
                        DetailLine(topicLabel(question.topic), option.label)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text(
            "Efeito total das respostas ao enviar:",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
        )
        ImpactTagRow(tags = impactTags(totals))
    }
}

/**
 * Card de torneio de pré-temporada, do `ChatTournamentCard` do antigo,
 * redimensionado horizontal: nível e descrição à esquerda, adversários
 * reais em texto no meio, força média real à direita — sem prêmio
 * inventado e sem chips altos empurrando a tela.
 */
@Composable
private fun PreSeasonCard(
    choice: PreSeasonChoice,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(
                if (selected) {
                    tokens.accent.toComposeColor().copy(alpha = 0.16f)
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.border.toComposeColor()
                },
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.SportsSoccer,
            contentDescription = null,
            tint = tokens.accent.toComposeColor(),
            modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1.2f)) {
            Text(
                "Pré-temporada · nível ${choice.label}",
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                choice.description,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (choice.opponents.isNotEmpty()) {
            Text(
                choice.opponents.joinToString(" · ") { (name, strength) ->
                    "$name " + PtBrFormat.decimal1(strength / 10.0)
                },
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        choice.averageStrengthTenths?.let { average ->
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    PtBrFormat.decimal1(average / 10.0),
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                )
                Text(
                    "força média",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Pré-temporada selecionada",
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * Apresentação do Estadual no padrão de card do antigo (item 9):
 * nome real da competição, participantes reais da composição do
 * pacote com escudos gerados e a meta prometida na entrevista. Clube
 * sem Estadual vê a apresentação da sua liga, também com dado real.
 */
@Composable
private fun StateChampionshipCard(
    draft: CareerCreationDraft,
    club: ClubSummary?,
    clubName: String?,
    questions: List<BoardInterviewQuestion>,
    answers: Map<String, String>,
) {
    val tokens = LocalTokens.current
    val userClubId = draft.selectedClubId ?: return
    val estadualMembers = draft.input.estadualMemberships.values
        .firstOrNull { userClubId in it }
    val leagueMembers = draft.input.leagueMemberships.values
        .firstOrNull { userClubId in it }
    val members = estadualMembers ?: leagueMembers ?: return
    val isEstadual = estadualMembers != null
    val title = if (isEstadual) {
        club?.stateChampionshipName ?: "Campeonato Estadual"
    } else {
        club?.leagueName ?: "Liga nacional"
    }
    val target = questions
        .firstOrNull { it.topic == BoardInterviewTopic.STATE_CHAMPIONSHIP }
        ?.let { question ->
            question.options
                .firstOrNull { it.id == answers[question.id] }
                ?.stateChampionshipTargetPosition
        }
    val participants = members.mapNotNull { memberId ->
        draft.input.clubBases[memberId]
    }
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = 12.dp,
    ) {
        SectionHeader(
            title = if (isEstadual) {
                "Apresentação do Estadual"
            } else {
                "Apresentação da liga"
            },
            icon = Icons.Filled.EmojiEvents,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (club != null) {
                CrestSlot(
                    name = club.name,
                    primaryColor = Color(club.primaryColorArgb),
                    size = 44.dp,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 2,
                )
                Text(
                    listOfNotNull(
                        "${participants.size} clubes",
                        clubName?.let { "você comanda o $it" },
                        if (isEstadual) {
                            "antes do Brasileirão"
                        } else {
                            club?.expectationLabel
                        },
                    ).joinToString(" · "),
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 2,
                )
            }
            if (target != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (target == 1) "Título" else "Top $target",
                        style = PmType.blockTitle,
                        color = tokens.accent.toComposeColor(),
                    )
                    Text(
                        "meta prometida",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                }
            }
        }
        // Participantes reais, escudos gerados nas cores dos clubes.
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(participants, key = { it.id.value }) { participant ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(64.dp),
                ) {
                    CrestSlot(
                        name = participant.name,
                        primaryColor = Color(participant.primaryColorArgb),
                        size = 34.dp,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        participant.name,
                        style = PmType.meta,
                        color = if (participant.id == userClubId) {
                            tokens.accent.toComposeColor()
                        } else {
                            tokens.textSecondary.toComposeColor()
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmationStep(holder: AppHolder, draft: CareerCreationDraft) {
    val tokens = LocalTokens.current
    val profile = draft.profile
    val club = draft.selectedClubId?.let {
        CareerCreationEngine.clubSummary(draft.input, it)
    }
    // Cena de apresentação do antigo: treinador e escudo entram com
    // fade + escala curta ao abrir a confirmação (a transição de
    // etapa já existe; aqui é a encenação dentro da cena).
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val entrance by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(450, easing = FastOutSlowInEasing),
        label = "confirmationEntrance",
    )
    OldBackground(primary = club?.let { Color(it.primaryColorArgb) }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = PmLayout.edgeInset, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SceneHeader(
                icon = Icons.Filled.CheckCircle,
                title = "Pronto para começar",
                subtitle = listOfNotNull(
                    profile?.name,
                    club?.name,
                ).joinToString(" · ").ifBlank { null },
                modifier = Modifier.fillMaxWidth(),
            )
            GlassSurface(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = 14.dp,
            ) {
                SectionHeader(
                    title = "Resumo da carreira",
                    icon = Icons.Filled.CheckCircle,
                )
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    profile?.avatar?.let { avatar ->
                        ManagerAvatarCanvas(
                            avatar,
                            116.dp,
                            modifier = Modifier.graphicsLayer {
                                alpha = entrance
                                scaleX = 0.92f + 0.08f * entrance
                                scaleY = 0.92f + 0.08f * entrance
                            },
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        // Resumo em 2 colunas, sem rolagem.
                        val lines = listOf<Pair<String, String?>>(
                            "Treinador" to profile?.name,
                            "Clube" to club?.name,
                            "Liga" to club?.leagueName,
                            "Estadual" to club?.stateChampionshipName,
                            "Expectativa" to club?.expectationLabel,
                            "Posição esperada" to
                                club?.expectedLeaguePosition?.toString(),
                            "Respostas ao presidente" to
                                draft.interviewAnswers.size.toString(),
                        ).filter { it.second != null }
                        lines.chunked(2).forEach { pair ->
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(16.dp),
                            ) {
                                pair.forEach { (label, value) ->
                                    Column(Modifier.weight(1f)) {
                                        DetailLine(label, value)
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (club != null) {
                        CrestSlot(
                            name = club.name,
                            primaryColor = Color(club.primaryColorArgb),
                            size = 88.dp,
                            modifier = Modifier.graphicsLayer {
                                alpha = entrance
                                scaleX = 0.92f + 0.08f * entrance
                                scaleY = 0.92f + 0.08f * entrance
                            },
                        )
                    }
                }
                // Faixa visual do resumo: medidores reais do clube
                // (força do XI e reputação, mesmas escalas da escolha
                // de clube) e tags de elenco/orçamento quando o
                // pacote declara — ausência não vira número.
                if (club != null) {
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        club.bestElevenStrengthTenths?.let { tenths ->
                            GaugeBar(
                                label = "Força do XI",
                                fraction = (tenths / 1000f)
                                    .coerceIn(0f, 1f),
                                valueLabel =
                                    PtBrFormat.decimal1(tenths / 10.0),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        GaugeBar(
                            label = "Reputação",
                            fraction = (club.reputation / 100f)
                                .coerceIn(0f, 1f),
                            valueLabel = club.reputation.toString(),
                            modifier = Modifier.weight(1f),
                        )
                        Column(
                            verticalArrangement =
                                Arrangement.spacedBy(6.dp),
                        ) {
                            SceneTag(
                                label = "Elenco: ${club.squadSize}",
                                icon = Icons.Filled.Groups,
                            )
                            club.transferBudgetEur?.let { budget ->
                                SceneTag(
                                    label = "Orçamento: " +
                                        PtBrFormat.eur(budget),
                                    icon = Icons.Filled.BusinessCenter,
                                )
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton("Voltar") {
                    when (val result = CareerCreationEngine.back(draft)) {
                        is CareerCreationResult.Success ->
                            holder.updateDraft(result.value)
                        is CareerCreationResult.Failure ->
                            holder.errorMessage = result.error.message
                    }
                }
                PrimaryButton(
                    label = "Começar carreira",
                    enabled = !holder.isBusy,
                ) {
                    // Confirmar gera o mundo inteiro: fora da thread de UI.
                    holder.confirmFromDraft(draft)
                }
            }
        }
    }
}
