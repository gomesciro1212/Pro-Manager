package com.kaiser.promanager.core.presentation.theme

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Resultado da regra de cor do clube como detalhe.
 *
 * [detail] é a cor de detalhe já legível no tema; [textOnDetail] é o
 * texto/ícone sobre um preenchimento pequeno dessa cor; [adjusted] diz
 * se a cor original do clube precisou de ajuste de luminosidade;
 * [minimumContrastVsSurfaces] é o pior contraste do detalhe contra
 * fundo, superfície e superfície elevada do tema (sempre ≥ 4,5:1).
 */
data class ClubAccentDetail(
    val detail: ArgbColor,
    val textOnDetail: ArgbColor,
    val adjusted: Boolean,
    val minimumContrastVsSurfaces: Double,
)

/**
 * Cor do clube como **detalhe**, nunca inundando a interface
 * (documento-mestre, seção 4: "cor do clube como detalhe, para testar").
 *
 * Uso previsto do detalhe: filete sob o nome do clube, anel do escudo,
 * indicador de seleção no drawer, chip pequeno. Fundo de tela, card
 * inteiro e texto corrido continuam nos tokens do tema.
 *
 * Regra automática e determinística: se a cor primária do clube já tem
 * contraste ≥ 4,5:1 contra fundo, superfície e superfície elevada do
 * tema, ela é usada como está. Senão, a luminosidade HSL anda em passos
 * fixos de 0,005 em direção ao polo oposto ao tema (clareia em tema
 * escuro, escurece em tema claro), preservando matiz e saturação, até
 * passar com margem interna de 4,55:1. Clube preto em tema escuro vira
 * cinza claro legível; clube branco ou amarelo vivo em tema claro vira
 * cinza/oliva escuro legível — a identidade de matiz se mantém onde ela
 * existe.
 *
 * O texto sobre o detalhe é preto ou branco, o de maior contraste: para
 * qualquer cor, um dos dois sempre alcança pelo menos √21 ≈ 4,58:1,
 * então o par detalhe/texto é garantido sem busca.
 *
 * Se nem o polo (preto/branco puro) passasse — tema hipotético com
 * superfícies em luminâncias muito distantes entre si —, o detalhe cai
 * para o acento do tema, que o [ThemeContrastValidator] já garante.
 * Nos 8 temas reais esse caminho não é alcançado.
 */
object ClubAccentRule {

    /** Contraste mínimo garantido do detalhe e do texto sobre ele. */
    const val MINIMUM_CONTRAST: Double = 4.5

    /** Alvo interno da busca, com margem sobre o mínimo garantido. */
    private const val SEARCH_TARGET: Double = 4.55

    /** Passo fixo de luminosidade HSL; fixo para ser determinístico. */
    private const val LIGHTNESS_STEP: Double = 0.005

    fun detailFor(clubPrimary: ArgbColor, theme: VisualTheme): ClubAccentDetail {
        val original = clubPrimary.asOpaque()
        val surfaces = listOf(
            theme.tokens.background,
            theme.tokens.surface,
            theme.tokens.surfaceElevated,
        )

        fun minimumContrast(candidate: ArgbColor): Double =
            surfaces.minOf { candidate.contrastRatio(it) }

        if (minimumContrast(original) >= MINIMUM_CONTRAST) {
            return result(original, adjusted = false, minimumContrast(original))
        }

        val hsl = Hsl.from(original)
        val direction = if (theme.isDark) LIGHTNESS_STEP else -LIGHTNESS_STEP
        var lightness = hsl.lightness
        // No máximo 200 passos cobrem todo o intervalo 0..1 de luminosidade.
        var steps = 0
        while (steps < 200) {
            steps++
            lightness = (lightness + direction).coerceIn(0.0, 1.0)
            val candidate = hsl.copy(lightness = lightness).toArgbColor()
            val contrast = minimumContrast(candidate)
            if (contrast >= SEARCH_TARGET) {
                return result(candidate, adjusted = true, contrast)
            }
            if (lightness == 0.0 || lightness == 1.0) {
                break
            }
        }

        val fallback = theme.tokens.accent
        return result(fallback, adjusted = true, minimumContrast(fallback))
    }

    private fun result(
        detail: ArgbColor,
        adjusted: Boolean,
        minimumContrastVsSurfaces: Double,
    ): ClubAccentDetail {
        val blackRatio = ArgbColor.BLACK.contrastRatio(detail)
        val whiteRatio = ArgbColor.WHITE.contrastRatio(detail)
        return ClubAccentDetail(
            detail = detail,
            textOnDetail = if (blackRatio >= whiteRatio) ArgbColor.BLACK else ArgbColor.WHITE,
            adjusted = adjusted,
            minimumContrastVsSurfaces = minimumContrastVsSurfaces,
        )
    }

    /** HSL com matiz em graus (0..360) e saturação/luminosidade em 0..1. */
    private data class Hsl(
        val hueDegrees: Double,
        val saturation: Double,
        val lightness: Double,
    ) {
        fun toArgbColor(): ArgbColor {
            val chroma = (1.0 - abs(2.0 * lightness - 1.0)) * saturation
            val huePrime = hueDegrees / 60.0
            val x = chroma * (1.0 - abs(huePrime % 2.0 - 1.0))
            val (r1, g1, b1) = when {
                huePrime < 1.0 -> Triple(chroma, x, 0.0)
                huePrime < 2.0 -> Triple(x, chroma, 0.0)
                huePrime < 3.0 -> Triple(0.0, chroma, x)
                huePrime < 4.0 -> Triple(0.0, x, chroma)
                huePrime < 5.0 -> Triple(x, 0.0, chroma)
                else -> Triple(chroma, 0.0, x)
            }
            val match = lightness - chroma / 2.0
            return ArgbColor.rgb(
                red = ((r1 + match) * 255.0).roundToInt().coerceIn(0, 255),
                green = ((g1 + match) * 255.0).roundToInt().coerceIn(0, 255),
                blue = ((b1 + match) * 255.0).roundToInt().coerceIn(0, 255),
            )
        }

        companion object {
            fun from(color: ArgbColor): Hsl {
                val r = color.red / 255.0
                val g = color.green / 255.0
                val b = color.blue / 255.0
                val maxChannel = max(r, max(g, b))
                val minChannel = min(r, min(g, b))
                val lightness = (maxChannel + minChannel) / 2.0
                val delta = maxChannel - minChannel
                if (delta == 0.0) {
                    // Cinza/preto/branco: matiz indefinido, saturação zero.
                    return Hsl(hueDegrees = 0.0, saturation = 0.0, lightness = lightness)
                }
                val saturation = delta / (1.0 - abs(2.0 * lightness - 1.0))
                val hue = when (maxChannel) {
                    r -> 60.0 * (((g - b) / delta) % 6.0)
                    g -> 60.0 * ((b - r) / delta + 2.0)
                    else -> 60.0 * ((r - g) / delta + 4.0)
                }
                return Hsl(
                    hueDegrees = if (hue < 0.0) hue + 360.0 else hue,
                    saturation = saturation.coerceIn(0.0, 1.0),
                    lightness = lightness,
                )
            }
        }
    }
}
