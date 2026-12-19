package com.kaiser.promanager.core.presentation.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cor do clube extrema não pode virar detalhe ilegível em nenhum tema:
 * preto, branco e amarelo vivo são os casos que quebram regra ingênua.
 */
class ClubAccentTest {

    /**
     * Tema claro sintético só para exercitar o ramo claro da regra: os 8
     * temas reais do jogo atual são todos escuros, nenhum claro entra no
     * catálogo por esta fixture.
     */
    private val lightFixture: VisualTheme = VisualThemes.DARK_VOLT.copy(
        id = "fixture-claro",
        displayName = "Fixture Claro",
        isDark = false,
        tokens = VisualThemes.DARK_VOLT.tokens.copy(
            background = ArgbColor.opaque(0xE9EDF2),
            surface = ArgbColor.opaque(0xF7F9FB),
            surfaceElevated = ArgbColor.opaque(0xFFFFFF),
        ),
    )

    private fun assertLegible(club: ArgbColor, theme: VisualTheme) {
        val result = ClubAccentRule.detailFor(club, theme)
        val surfaces = listOf(
            theme.tokens.background,
            theme.tokens.surface,
            theme.tokens.surfaceElevated,
        )
        for (surface in surfaces) {
            val ratio = result.detail.contrastRatio(surface)
            assertTrue(
                "clube ${club.argb} em ${theme.id}: detalhe/superficie = $ratio",
                ratio >= ClubAccentRule.MINIMUM_CONTRAST,
            )
        }
        assertTrue(result.minimumContrastVsSurfaces >= ClubAccentRule.MINIMUM_CONTRAST)
        val textRatio = result.textOnDetail.contrastRatio(result.detail)
        assertTrue(
            "clube ${club.argb} em ${theme.id}: texto/detalhe = $textRatio",
            textRatio >= ClubAccentRule.MINIMUM_CONTRAST,
        )
        assertTrue(result.detail.isOpaque)
        assertTrue(
            result.textOnDetail == ArgbColor.BLACK ||
                result.textOnDetail == ArgbColor.WHITE
        )
    }

    @Test
    fun `preto branco e amarelo vivo sao legiveis nos 8 temas`() {
        val extremes = listOf(
            ArgbColor.BLACK,
            ArgbColor.WHITE,
            ArgbColor.opaque(0xFFFF00),
        )
        for (theme in VisualThemes.all) {
            for (club in extremes) {
                assertLegible(club, theme)
            }
        }
    }

    @Test
    fun `varredura de cores de clube e legivel nos 8 temas`() {
        val clubs = listOf(
            0xFF0000, 0x00FF00, 0x0000FF, 0xFF00FF, 0x00FFFF, 0xFFA500,
            0x808080, 0x404040, 0xC0C0C0, 0x7F1D1D, 0x14532D, 0x1E3A8A,
            0xFACC15, 0xEC4899, 0x06B6D4, 0x84CC16, 0xF97316, 0x8B5CF6,
            0x0F766E, 0x9A3412, 0x334155, 0xFDE68A, 0x111827, 0xFEF3C7,
        ).map { ArgbColor.opaque(it) }
        for (theme in VisualThemes.all) {
            for (club in clubs) {
                assertLegible(club, theme)
            }
        }
    }

    @Test
    fun `cor ja legivel nao e ajustada`() {
        val yellowOnDark = ClubAccentRule.detailFor(
            ArgbColor.opaque(0xFFFF00), VisualThemes.DARK_VOLT
        )
        assertFalse(yellowOnDark.adjusted)
        assertEquals(ArgbColor.opaque(0xFFFF00), yellowOnDark.detail)

        val blackOnLight = ClubAccentRule.detailFor(
            ArgbColor.BLACK, lightFixture
        )
        assertFalse(blackOnLight.adjusted)
        assertEquals(ArgbColor.BLACK, blackOnLight.detail)
        assertEquals(ArgbColor.WHITE, blackOnLight.textOnDetail)

        val whiteOnDark = ClubAccentRule.detailFor(
            ArgbColor.WHITE, VisualThemes.DARK_VOLT
        )
        assertFalse(whiteOnDark.adjusted)
        assertEquals(ArgbColor.BLACK, whiteOnDark.textOnDetail)
    }

    @Test
    fun `cor ilegivel e ajustada preservando o matiz`() {
        val blackOnDark = ClubAccentRule.detailFor(
            ArgbColor.BLACK, VisualThemes.DARK_VOLT
        )
        assertTrue(blackOnDark.adjusted)
        // Preto clareado continua cinza neutro, sem inventar matiz.
        assertEquals(blackOnDark.detail.red, blackOnDark.detail.green)
        assertEquals(blackOnDark.detail.green, blackOnDark.detail.blue)
        assertTrue(blackOnDark.detail.red > 0)

        val whiteOnLight = ClubAccentRule.detailFor(
            ArgbColor.WHITE, lightFixture
        )
        assertTrue(whiteOnLight.adjusted)
        assertEquals(whiteOnLight.detail.red, whiteOnLight.detail.green)
        assertEquals(whiteOnLight.detail.green, whiteOnLight.detail.blue)
        assertTrue(whiteOnLight.detail.red < 255)

        // Amarelo vivo em tema claro escurece para oliva: R = G, B = 0.
        val yellowOnLight = ClubAccentRule.detailFor(
            ArgbColor.opaque(0xFFFF00), lightFixture
        )
        assertTrue(yellowOnLight.adjusted)
        assertEquals(yellowOnLight.detail.red, yellowOnLight.detail.green)
        assertEquals(0, yellowOnLight.detail.blue)

        // Vermelho puro em tema claro escurece mantendo G = B.
        val redOnLight = ClubAccentRule.detailFor(
            ArgbColor.opaque(0xFF0000), lightFixture
        )
        assertTrue(redOnLight.adjusted)
        assertEquals(redOnLight.detail.green, redOnLight.detail.blue)
        assertTrue(redOnLight.detail.red > redOnLight.detail.green)
    }

    @Test
    fun `regra e deterministica e normaliza alfa`() {
        val club = ArgbColor(0x80FFFF00.toInt())
        for (theme in VisualThemes.all) {
            val first = ClubAccentRule.detailFor(club, theme)
            val second = ClubAccentRule.detailFor(club, theme)
            assertEquals(first, second)
            assertTrue(first.detail.isOpaque)
        }
    }
}
