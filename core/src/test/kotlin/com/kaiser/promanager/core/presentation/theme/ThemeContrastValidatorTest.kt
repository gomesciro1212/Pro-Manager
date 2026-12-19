package com.kaiser.promanager.core.presentation.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * O validador precisa reprovar tema ruim de propósito, nomeando o par —
 * teste que só aprova tema bom não prova régua nenhuma.
 */
class ThemeContrastValidatorTest {

    private val base: VisualTheme = VisualThemes.DARK_VOLT

    private fun variant(change: (ThemeTokens) -> ThemeTokens): VisualTheme =
        base.copy(tokens = change(base.tokens))

    private fun contrastViolations(theme: VisualTheme): List<ThemeViolation.Contrast> =
        ThemeContrastValidator.validate(theme)
            .filterIsInstance<ThemeViolation.Contrast>()

    @Test
    fun `contraste conhecido preto branco igual e simetrico`() {
        assertEquals(21.0, ArgbColor.BLACK.contrastRatio(ArgbColor.WHITE), 0.001)
        assertEquals(1.0, ArgbColor.WHITE.contrastRatio(ArgbColor.WHITE), 0.001)
        val a = ArgbColor.opaque(0x38BDF8)
        val b = ArgbColor.opaque(0x0A0F16)
        assertEquals(a.contrastRatio(b), b.contrastRatio(a), 0.000001)
        assertEquals(0.0, ArgbColor.BLACK.relativeLuminance(), 0.001)
        assertEquals(1.0, ArgbColor.WHITE.relativeLuminance(), 0.001)
    }

    @Test
    fun `canais e construcao de cor sao exatos`() {
        val color = ArgbColor.opaque(0x38BDF8)
        assertEquals(0xFF, color.alpha)
        assertEquals(0x38, color.red)
        assertEquals(0xBD, color.green)
        assertEquals(0xF8, color.blue)
        assertTrue(color.isOpaque)
        assertEquals(color, ArgbColor.rgb(0x38, 0xBD, 0xF8))
        assertEquals(color, ArgbColor(0x0038BDF8).asOpaque())
        try {
            ArgbColor.rgb(256, 0, 0)
            fail("canal fora da faixa deveria rejeitar")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
        try {
            ArgbColor.opaque(0x1000000)
            fail("RGB fora da faixa deveria rejeitar")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }

    @Test
    fun `tema bom passa e tema com texto igual ao fundo reprova nomeando o par`() {
        assertTrue(ThemeContrastValidator.isValid(base))
        val bad = variant { it.copy(textPrimary = it.background) }
        val violations = contrastViolations(bad)
        assertTrue(violations.isNotEmpty())
        assertTrue(
            violations.any {
                it.foregroundToken == "textPrimary" &&
                    it.backgroundToken == "background" &&
                    it.actualRatio < it.requiredMinimum
            }
        )
    }

    @Test
    fun `acento fraco e texto sobre acento fraco reprovam`() {
        val weakAccent = variant { it.copy(accent = it.surfaceElevated) }
        assertTrue(
            contrastViolations(weakAccent).any { it.foregroundToken == "accent" }
        )
        val weakOnAccent = variant { it.copy(textOnAccent = it.accent) }
        assertTrue(
            contrastViolations(weakOnAccent).any {
                it.foregroundToken == "textOnAccent" && it.backgroundToken == "accent"
            }
        )
    }

    @Test
    fun `estado ilegivel foco invisivel e borda invisivel reprovam`() {
        val badState = variant { it.copy(error = it.surface) }
        assertTrue(
            contrastViolations(badState).any { it.foregroundToken == "error" }
        )
        val badFocus = variant { it.copy(focus = it.background) }
        assertTrue(
            contrastViolations(badFocus).any { it.foregroundToken == "focus" }
        )
        val badBorder = variant { it.copy(border = it.surface) }
        assertTrue(
            contrastViolations(badBorder).any { it.foregroundToken == "border" }
        )
        val badPitch = variant { it.copy(pitchLine = it.pitch) }
        assertTrue(
            contrastViolations(badPitch).any { it.foregroundToken == "pitchLine" }
        )
    }

    @Test
    fun `desabilitado ilegivel ou brilhante demais reprova`() {
        val unreadable = variant { it.copy(disabledText = it.disabledBackground) }
        assertTrue(
            contrastViolations(unreadable).any {
                it.foregroundToken == "disabledText" &&
                    it.actualRatio < ThemeContrastMinimums.DISABLED_TEXT_MIN
            }
        )
        val tooBright = variant { it.copy(disabledText = it.textPrimary) }
        assertTrue(
            contrastViolations(tooBright).any {
                it.foregroundToken == "disabledText" &&
                    it.actualRatio >= ThemeContrastMinimums.DISABLED_TEXT_MAX_EXCLUSIVE
            }
        )
        val sameBackground = variant { it.copy(disabledBackground = it.surface) }
        assertTrue(
            contrastViolations(sameBackground).any {
                it.foregroundToken == "disabledBackground"
            }
        )
    }

    @Test
    fun `token translucido reprova como nao opaco`() {
        val translucent = variant { it.copy(accent = ArgbColor(0x8038BDF8.toInt())) }
        val violations = ThemeContrastValidator.validate(translucent)
        assertTrue(
            violations.any {
                it is ThemeViolation.NotOpaque && it.token == "accent" && it.alpha == 0x80
            }
        )
    }

    @Test
    fun `ordem de superficie invertida reprova`() {
        val inverted = variant {
            it.copy(background = it.surfaceElevated, surfaceElevated = it.background)
        }
        val violations = ThemeContrastValidator.validate(inverted)
        assertTrue(violations.any { it is ThemeViolation.SurfaceOrder })
    }
}
