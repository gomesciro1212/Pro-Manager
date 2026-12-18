package com.kaiser.promanager.core.presentation.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Os 8 temas reais cobrados par a par nos mínimos declarados, sem
 * depender só do validador: se o validador afrouxar, este teste pega.
 */
class VisualThemesContrastTest {

    private fun assertRatioAtLeast(
        theme: VisualTheme,
        foregroundName: String,
        foreground: ArgbColor,
        backgroundName: String,
        background: ArgbColor,
        minimum: Double,
    ) {
        val ratio = foreground.contrastRatio(background)
        assertTrue(
            "${theme.id}: $foregroundName/$backgroundName = $ratio < $minimum",
            ratio >= minimum,
        )
    }

    private fun surfaces(theme: VisualTheme): List<Pair<String, ArgbColor>> = listOf(
        "background" to theme.tokens.background,
        "surface" to theme.tokens.surface,
        "surfaceElevated" to theme.tokens.surfaceElevated,
    )

    @Test
    fun `catalogo tem 8 temas com id e nome unicos`() {
        assertEquals(8, VisualThemes.all.size)
        assertEquals(8, VisualThemes.all.map { it.id }.distinct().size)
        assertEquals(8, VisualThemes.all.map { it.displayName }.distinct().size)
        assertEquals(8, VisualThemes.all.count { it.isDark })
        assertEquals(VisualThemes.DARK_VOLT, VisualThemes.default)
        assertEquals(VisualThemes.EMERALD_TURF, VisualThemes.byId("emerald_turf"))
        assertNull(VisualThemes.byId("tema-que-nao-existe"))
    }

    @Test
    fun `temas sao visualmente distintos entre si`() {
        assertEquals(
            8,
            VisualThemes.all.map { it.tokens.background }.distinct().size,
        )
        assertEquals(8, VisualThemes.all.map { it.tokens.accent }.distinct().size)
    }

    @Test
    fun `todos os tokens dos 8 temas sao opacos`() {
        for (theme in VisualThemes.all) {
            for ((name, color) in theme.tokens.namedTokens()) {
                assertTrue("${theme.id}: token $name translucido", color.isOpaque)
            }
        }
    }

    @Test
    fun `texto normal tem pelo menos 4_5 sobre fundo e superficies`() {
        for (theme in VisualThemes.all) {
            val foregrounds = listOf(
                "textPrimary" to theme.tokens.textPrimary,
                "textSecondary" to theme.tokens.textSecondary,
                "accent" to theme.tokens.accent,
                "success" to theme.tokens.success,
                "warning" to theme.tokens.warning,
                "error" to theme.tokens.error,
            )
            for ((foregroundName, foreground) in foregrounds) {
                for ((backgroundName, background) in surfaces(theme)) {
                    assertRatioAtLeast(
                        theme, foregroundName, foreground,
                        backgroundName, background,
                        ThemeContrastMinimums.NORMAL_TEXT,
                    )
                }
            }
        }
    }

    @Test
    fun `texto sobre acento tem pelo menos 4_5`() {
        for (theme in VisualThemes.all) {
            assertRatioAtLeast(
                theme, "textOnAccent", theme.tokens.textOnAccent,
                "accent", theme.tokens.accent,
                ThemeContrastMinimums.NORMAL_TEXT,
            )
        }
    }

    @Test
    fun `linhas do campo e foco tem pelo menos 3_0`() {
        for (theme in VisualThemes.all) {
            assertRatioAtLeast(
                theme, "pitchLine", theme.tokens.pitchLine,
                "pitch", theme.tokens.pitch,
                ThemeContrastMinimums.LARGE_OR_ICON,
            )
            for ((backgroundName, background) in surfaces(theme)) {
                assertRatioAtLeast(
                    theme, "focus", theme.tokens.focus,
                    backgroundName, background,
                    ThemeContrastMinimums.FOCUS,
                )
            }
        }
    }

    @Test
    fun `borda separadora e perceptivel nas tres camadas`() {
        for (theme in VisualThemes.all) {
            for ((backgroundName, background) in surfaces(theme)) {
                assertRatioAtLeast(
                    theme, "border", theme.tokens.border,
                    backgroundName, background,
                    ThemeContrastMinimums.BORDER,
                )
            }
        }
    }

    @Test
    fun `desabilitado e legivel apagado e distinguivel`() {
        for (theme in VisualThemes.all) {
            val ratio = theme.tokens.disabledText
                .contrastRatio(theme.tokens.disabledBackground)
            assertTrue(
                "${theme.id}: desabilitado ilegivel ($ratio)",
                ratio >= ThemeContrastMinimums.DISABLED_TEXT_MIN,
            )
            assertTrue(
                "${theme.id}: desabilitado parece habilitado ($ratio)",
                ratio < ThemeContrastMinimums.DISABLED_TEXT_MAX_EXCLUSIVE,
            )
            assertRatioAtLeast(
                theme, "disabledBackground", theme.tokens.disabledBackground,
                "surface", theme.tokens.surface,
                ThemeContrastMinimums.DISABLED_BACKGROUND_VS_SURFACE,
            )
        }
    }

    @Test
    fun `elevacao sobe de luminancia do fundo ao painel de detalhe`() {
        for (theme in VisualThemes.all) {
            val background = theme.tokens.background.relativeLuminance()
            val surface = theme.tokens.surface.relativeLuminance()
            val elevated = theme.tokens.surfaceElevated.relativeLuminance()
            assertTrue(
                "${theme.id}: ordem de superficie invertida",
                background < surface && surface < elevated,
            )
        }
    }

    @Test
    fun `validador aprova os 8 temas reais`() {
        for (theme in VisualThemes.all) {
            val violations = ThemeContrastValidator.validate(theme)
            assertTrue("${theme.id}: $violations", violations.isEmpty())
        }
    }
}
