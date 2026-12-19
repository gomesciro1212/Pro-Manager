package com.kaiser.promanager.core.presentation.theme

import kotlin.math.pow

/**
 * Cor como valor ARGB inteiro no núcleo puro, sem tipo Android/Compose.
 *
 * A camada de UI converte [argb] para o tipo de cor da plataforma; aqui a
 * cor é só dado, para temas, cor do clube e avatar serem testáveis em JVM
 * e serializáveis sem depender de framework gráfico.
 *
 * Contraste segue WCAG 2.x: luminância relativa sRGB e razão
 * `(Lclara + 0,05) / (Lescura + 0,05)`, de 1,0 (cores iguais) a 21,0
 * (preto sobre branco).
 */
@JvmInline
value class ArgbColor(val argb: Int) {

    /** Canal alfa, 0..255. Tokens de tema são sempre opacos (255). */
    val alpha: Int get() = (argb ushr 24) and 0xFF

    /** Canal vermelho, 0..255. */
    val red: Int get() = (argb ushr 16) and 0xFF

    /** Canal verde, 0..255. */
    val green: Int get() = (argb ushr 8) and 0xFF

    /** Canal azul, 0..255. */
    val blue: Int get() = argb and 0xFF

    /** Verdadeiro quando alfa é 255; cor translúcida não entra em token. */
    val isOpaque: Boolean get() = alpha == 0xFF

    /** Mesma cor RGB forçada opaca; normaliza entrada externa (ex.: clube). */
    fun asOpaque(): ArgbColor = ArgbColor(argb or OPAQUE_ALPHA)

    /**
     * Luminância relativa WCAG, 0,0 (preto) a 1,0 (branco).
     * O alfa não participa: contraste só faz sentido sobre cor opaca.
     */
    fun relativeLuminance(): Double =
        0.2126 * linearize(red) + 0.7152 * linearize(green) + 0.0722 * linearize(blue)

    /** Razão de contraste WCAG contra [other], 1,0..21,0, simétrica. */
    fun contrastRatio(other: ArgbColor): Double {
        val own = relativeLuminance()
        val theirs = other.relativeLuminance()
        val lighter = maxOf(own, theirs)
        val darker = minOf(own, theirs)
        return (lighter + 0.05) / (darker + 0.05)
    }

    companion object {
        /** Bits de alfa opaco; `0xFF000000` como [Int] é este valor. */
        private const val OPAQUE_ALPHA: Int = -0x1000000

        val BLACK: ArgbColor = ArgbColor(OPAQUE_ALPHA)
        val WHITE: ArgbColor = ArgbColor(OPAQUE_ALPHA or 0xFFFFFF)

        /** Cor opaca a partir de `0xRRGGBB`; rejeita valor fora da faixa. */
        fun opaque(rgb: Int): ArgbColor {
            require(rgb in 0..0xFFFFFF) { "RGB fora da faixa 0x000000..0xFFFFFF: $rgb" }
            return ArgbColor(OPAQUE_ALPHA or rgb)
        }

        /** Cor opaca a partir dos canais, cada um 0..255. */
        fun rgb(red: Int, green: Int, blue: Int): ArgbColor {
            require(red in 0..255 && green in 0..255 && blue in 0..255) {
                "canal fora da faixa 0..255: r=$red g=$green b=$blue"
            }
            return ArgbColor(OPAQUE_ALPHA or (red shl 16) or (green shl 8) or blue)
        }

        private fun linearize(channel: Int): Double {
            val srgb = channel / 255.0
            return if (srgb <= 0.03928) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
        }
    }
}
