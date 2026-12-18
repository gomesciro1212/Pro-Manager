package com.kaiser.promanager.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaiser.promanager.core.presentation.theme.ArgbColor
import com.kaiser.promanager.core.presentation.theme.ThemeTokens
import com.kaiser.promanager.core.presentation.theme.VisualTheme

/**
 * Ponte tema do núcleo -> Compose.
 *
 * A verdade da cor é [ThemeTokens] (16 tokens por função, 8 temas escuros
 * em `VisualThemes`); aqui só converte [ArgbColor] para [Color] e mapeia
 * para o [ColorScheme] do Material 3. Nenhuma cor literal fora daqui:
 * tela consome token via [LocalTokens] ou `MaterialTheme.colorScheme`.
 * Dynamic color desligado: a identidade é do jogo, não do sistema.
 */

fun ArgbColor.toComposeColor(): Color = Color(argb)

/** Tokens correntes, para o que o ColorScheme não nomeia (pitch, focus…). */
val LocalTokens = staticCompositionLocalOf<ThemeTokens> {
    error("LocalTokens sem ProManagerTheme acima na árvore")
}

private fun ThemeTokens.toColorScheme(): ColorScheme = darkColorScheme(
    primary = accent.toComposeColor(),
    onPrimary = textOnAccent.toComposeColor(),
    background = background.toComposeColor(),
    onBackground = textPrimary.toComposeColor(),
    surface = surface.toComposeColor(),
    onSurface = textPrimary.toComposeColor(),
    surfaceVariant = surfaceElevated.toComposeColor(),
    onSurfaceVariant = textSecondary.toComposeColor(),
    outline = border.toComposeColor(),
    outlineVariant = border.toComposeColor(),
    error = error.toComposeColor(),
    onError = textOnAccent.toComposeColor(),
)

/**
 * Grade e medidas da especificação de UI horizontal (seção 1.2), num lugar
 * só. Tela não inventa dp solto: usa daqui ou propõe token novo.
 */
object PmLayout {
    val edgeInset = 16.dp
    val blockGap = 12.dp
    val cardPadding = 12.dp
    val cardPaddingHighlight = 16.dp
    val cardRadius = 12.dp
    val dialogRadius = 16.dp
    val topBarHeight = 48.dp
    val listRowHeight = 56.dp
    val listRowCompactHeight = 48.dp
    val drawerWidth = 216.dp
    val detailPanelWidth = 320.dp
    val minTouchTarget = 44.dp
    val crestSize = 24.dp
    val minifaceSize = 40.dp
    val minifaceLargeSize = 72.dp
}

/**
 * Papéis tipográficos da especificação (seção 1.2), espelhando `TypeRole`
 * do núcleo. Família do sistema neste scaffold: a Inter subset da skill
 * UI premium entra como asset de fonte próprio numa frente posterior —
 * declarado, não fingido com fonte emprestada. Números tabulares via
 * `fontFeatureSettings = "tnum"` nos papéis numéricos.
 */
object PmType {
    val display = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 28.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val screenTitle = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val blockTitle = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val body = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
    )
    val bodyStrong = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
    )
    val meta = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
    )
    val bigNumber = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    )
    val button = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
    )
    val tableNumber = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum",
    )
}

@Composable
fun ProManagerTheme(
    theme: VisualTheme,
    content: @Composable () -> Unit,
) {
    val tokens = theme.tokens
    CompositionLocalProvider(LocalTokens provides tokens) {
        MaterialTheme(
            colorScheme = tokens.toColorScheme(),
            typography = Typography(
                displaySmall = PmType.display,
                titleLarge = PmType.screenTitle,
                titleMedium = PmType.blockTitle,
                bodyMedium = PmType.body,
                bodySmall = PmType.meta,
                labelLarge = PmType.button,
            ),
            content = content,
        )
    }
}
