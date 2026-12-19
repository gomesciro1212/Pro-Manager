package com.kaiser.promanager.core.presentation.theme

/**
 * Mínimos de contraste declarados do remaster, calculados por luminância
 * relativa WCAG (ver [ArgbColor.contrastRatio]).
 *
 * - Texto normal (inclui texto secundário, acento usado como texto e
 *   sucesso/alerta/erro usados como texto de estado): 4,5:1 sobre fundo,
 *   superfície e superfície elevada.
 * - Texto sobre acento preenchido: 4,5:1.
 * - Elemento gráfico grande/ícone (linhas do campo 2D) e anel de foco:
 *   3,0:1. Foco é indicador essencial, não decoração.
 * - Borda separadora: 1,8:1. A borda não é a única identificação do card
 *   (elevação e espaçamento também identificam), mas precisa ser
 *   perceptível na tela do Redmi 12; abaixo disso vira ruído invisível.
 * - Desabilitado: a WCAG isenta controle inativo, mas aqui ele continua
 *   legível num mínimo declarado de 3,0:1 e visivelmente apagado —
 *   abaixo dos 4,5:1 do texto habilitado —, com fundo distinguível da
 *   superfície ativa por pelo menos 1,12:1.
 */
object ThemeContrastMinimums {
    const val NORMAL_TEXT: Double = 4.5
    const val LARGE_OR_ICON: Double = 3.0
    const val FOCUS: Double = 3.0
    const val BORDER: Double = 1.8
    const val DISABLED_TEXT_MIN: Double = 3.0
    const val DISABLED_TEXT_MAX_EXCLUSIVE: Double = 4.5
    const val DISABLED_BACKGROUND_VS_SURFACE: Double = 1.12
}

/** Uma reprovação de tema, tipada para teste e diagnóstico legível. */
sealed interface ThemeViolation {

    /** Par frente/fundo abaixo do mínimo (ou acima do teto, no desabilitado). */
    data class Contrast(
        val foregroundToken: String,
        val backgroundToken: String,
        val actualRatio: Double,
        val requiredMinimum: Double,
        val rule: String,
    ) : ThemeViolation

    /** Token translúcido: contraste sobre fundo desconhecido não é garantível. */
    data class NotOpaque(val token: String, val alpha: Int) : ThemeViolation

    /**
     * Elevação invertida: espera-se luminância
     * fundo < superfície < superfície elevada nos temas claros e escuros,
     * para o painel de detalhe ler como camada acima da lista.
     */
    data class SurfaceOrder(
        val backgroundLuminance: Double,
        val surfaceLuminance: Double,
        val surfaceElevatedLuminance: Double,
    ) : ThemeViolation
}

/**
 * Validador de contraste dos temas: lista vazia aprova, qualquer item
 * reprova. É a mesma régua para os 8 temas reais e para tema futuro —
 * tema novo só entra no catálogo passando aqui.
 */
object ThemeContrastValidator {

    fun validate(theme: VisualTheme): List<ThemeViolation> {
        val tokens = theme.tokens
        val violations = mutableListOf<ThemeViolation>()

        for ((name, color) in tokens.namedTokens()) {
            if (!color.isOpaque) {
                violations += ThemeViolation.NotOpaque(token = name, alpha = color.alpha)
            }
        }

        val surfaces = listOf(
            "background" to tokens.background,
            "surface" to tokens.surface,
            "surfaceElevated" to tokens.surfaceElevated,
        )

        // Texto normal e cor de estado usada como texto: 4,5:1 nas 3 camadas.
        val normalText = listOf(
            "textPrimary" to tokens.textPrimary,
            "textSecondary" to tokens.textSecondary,
            "accent" to tokens.accent,
            "success" to tokens.success,
            "warning" to tokens.warning,
            "error" to tokens.error,
        )
        for ((foregroundName, foreground) in normalText) {
            for ((backgroundName, background) in surfaces) {
                checkMinimum(
                    violations, foregroundName, foreground,
                    backgroundName, background,
                    ThemeContrastMinimums.NORMAL_TEXT,
                    "texto normal sobre fundo/superfície",
                )
            }
        }

        checkMinimum(
            violations, "textOnAccent", tokens.textOnAccent,
            "accent", tokens.accent,
            ThemeContrastMinimums.NORMAL_TEXT,
            "texto sobre acento preenchido",
        )

        // Gráfico grande do campo 2D e anel de foco: 3,0:1.
        checkMinimum(
            violations, "pitchLine", tokens.pitchLine,
            "pitch", tokens.pitch,
            ThemeContrastMinimums.LARGE_OR_ICON,
            "linhas do campo 2D sobre o gramado",
        )
        for ((backgroundName, background) in surfaces) {
            checkMinimum(
                violations, "focus", tokens.focus,
                backgroundName, background,
                ThemeContrastMinimums.FOCUS,
                "foco visível sobre fundo/superfície",
            )
        }

        // Borda separadora perceptível nas 3 camadas.
        for ((backgroundName, background) in surfaces) {
            checkMinimum(
                violations, "border", tokens.border,
                backgroundName, background,
                ThemeContrastMinimums.BORDER,
                "borda separadora perceptível",
            )
        }

        // Desabilitado: legível no mínimo declarado, apagado abaixo do
        // habilitado e com fundo distinguível da superfície ativa.
        val disabledRatio = tokens.disabledText.contrastRatio(tokens.disabledBackground)
        if (disabledRatio < ThemeContrastMinimums.DISABLED_TEXT_MIN) {
            violations += ThemeViolation.Contrast(
                foregroundToken = "disabledText",
                backgroundToken = "disabledBackground",
                actualRatio = disabledRatio,
                requiredMinimum = ThemeContrastMinimums.DISABLED_TEXT_MIN,
                rule = "texto desabilitado legível no mínimo declarado",
            )
        }
        if (disabledRatio >= ThemeContrastMinimums.DISABLED_TEXT_MAX_EXCLUSIVE) {
            violations += ThemeViolation.Contrast(
                foregroundToken = "disabledText",
                backgroundToken = "disabledBackground",
                actualRatio = disabledRatio,
                requiredMinimum = ThemeContrastMinimums.DISABLED_TEXT_MAX_EXCLUSIVE,
                rule = "texto desabilitado visivelmente apagado (abaixo de 4,5:1)",
            )
        }
        checkMinimum(
            violations, "disabledBackground", tokens.disabledBackground,
            "surface", tokens.surface,
            ThemeContrastMinimums.DISABLED_BACKGROUND_VS_SURFACE,
            "fundo desabilitado distinguível da superfície ativa",
        )

        val backgroundLuminance = tokens.background.relativeLuminance()
        val surfaceLuminance = tokens.surface.relativeLuminance()
        val elevatedLuminance = tokens.surfaceElevated.relativeLuminance()
        if (!(backgroundLuminance < surfaceLuminance &&
                surfaceLuminance < elevatedLuminance)
        ) {
            violations += ThemeViolation.SurfaceOrder(
                backgroundLuminance = backgroundLuminance,
                surfaceLuminance = surfaceLuminance,
                surfaceElevatedLuminance = elevatedLuminance,
            )
        }

        return violations
    }

    /** Verdadeiro quando o tema passa em todas as regras. */
    fun isValid(theme: VisualTheme): Boolean = validate(theme).isEmpty()

    private fun checkMinimum(
        violations: MutableList<ThemeViolation>,
        foregroundName: String,
        foreground: ArgbColor,
        backgroundName: String,
        background: ArgbColor,
        minimum: Double,
        rule: String,
    ) {
        val ratio = foreground.contrastRatio(background)
        if (ratio < minimum) {
            violations += ThemeViolation.Contrast(
                foregroundToken = foregroundName,
                backgroundToken = backgroundName,
                actualRatio = ratio,
                requiredMinimum = minimum,
                rule = rule,
            )
        }
    }
}
