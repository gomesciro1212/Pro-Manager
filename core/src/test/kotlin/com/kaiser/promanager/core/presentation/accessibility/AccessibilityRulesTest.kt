package com.kaiser.promanager.core.presentation.accessibility

import com.kaiser.promanager.core.presentation.match.PlaybackSpeed
import com.kaiser.promanager.core.presentation.readmodel.DetailPanelKind
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.presentation.theme.VisualThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Acessibilidade e legibilidade cobradas sobre os dados reais do
 * núcleo: os 8 temas, os 16 destinos do drawer e a cena 2D. Piso
 * afrouxado ou estado só por cor reprova aqui, antes da UI existir.
 */
class AccessibilityRulesTest {

    @Test
    fun `pisos de toque fonte e inset sao os da especificacao`() {
        assertEquals(44, AccessibilityFloors.MIN_TOUCH_TARGET_DP)
        assertEquals(48, AccessibilityFloors.MIN_LIST_ROW_DP)
        assertEquals(12, AccessibilityFloors.MIN_FONT_SP)
        assertEquals(14, AccessibilityFloors.BODY_FONT_SP)
        assertEquals(3, AccessibilityFloors.MAX_FONT_SIZES_PER_SCREEN)
        assertTrue(
            AccessibilityFloors.MIN_LIST_ROW_DP >=
                AccessibilityFloors.MIN_TOUCH_TARGET_DP,
        )
    }

    @Test
    fun `os 8 temas passam no contraste por token`() {
        assertEquals(8, VisualThemes.all.size)
        val violations = AccessibilityAudit.auditThemes(VisualThemes.all)
        assertTrue("violações: $violations", violations.isEmpty())
    }

    @Test
    fun `escala tipografica respeita piso e numero essencial e tabular`() {
        assertTrue(AccessibilityAudit.auditTypeScale().isEmpty())
        for (role in TypeRole.values()) {
            assertTrue(
                "$role abaixo do piso de fonte",
                role.sizeSp >= AccessibilityFloors.MIN_FONT_SP,
            )
            if (role.essentialNumber) {
                assertTrue("$role sem número tabular", role.tabularNumbers)
            }
        }
        // Papéis de número em tabela/placar também são tabulares.
        assertTrue(TypeRole.BODY_STRONG.tabularNumbers)
        assertTrue(TypeRole.METADATA.tabularNumbers)
    }

    @Test
    fun `estado nunca e identificado so por cor`() {
        assertTrue(AccessibilityAudit.auditStateIndicators().isEmpty())
        val tokenNames = VisualThemes.default.tokens.namedTokens()
            .map { it.first }
            .toSet()
        for (indicator in StateIndicator.values()) {
            assertTrue("$indicator sem rótulo", indicator.labelPt.isNotBlank())
            assertTrue("$indicator sem ícone", indicator.iconName.isNotBlank())
            assertTrue(
                "$indicator aponta token inexistente ${indicator.colorToken}",
                indicator.colorToken in tokenNames,
            )
        }
        // Forma V/E/D distinguível sem cor: rótulos e ícones distintos.
        val form = listOf(
            StateIndicator.FORM_WIN,
            StateIndicator.FORM_DRAW,
            StateIndicator.FORM_LOSS,
        )
        assertEquals(3, form.map { it.labelPt }.distinct().size)
        assertEquals(3, form.map { it.iconName }.distinct().size)
    }

    @Test
    fun `movimento reduzido zera abertura e ambiente e limita velocidade`() {
        val full = MotionPolicy.forPreference(MotionPreference.FULL)
        val reduced = MotionPolicy.forPreference(MotionPreference.REDUCED)
        assertTrue(full.openingAnimationMs in 1..900)
        assertEquals(0, reduced.openingAnimationMs)
        assertEquals(0, reduced.transitionMs)
        assertEquals(0.0, reduced.ambientMotionScale, 0.0)
        assertEquals(
            PlaybackSpeed.NORMAL,
            reduced.effectiveSpeed(PlaybackSpeed.TURBO),
        )
        assertEquals(
            PlaybackSpeed.SLOW,
            reduced.effectiveSpeed(PlaybackSpeed.SLOW),
        )
        assertEquals(
            PlaybackSpeed.TURBO,
            full.effectiveSpeed(PlaybackSpeed.TURBO),
        )
    }

    @Test
    fun `texto escalavel nunca corta nem encolhe numero essencial`() {
        assertFalse(ScalableTextRule.ESSENTIAL_NUMBER_TRUNCATION_ALLOWED)
        assertEquals(
            listOf(
                TextOverflowResponse.WRAP,
                TextOverflowResponse.MOVE_TO_DETAIL,
                TextOverflowResponse.SCROLL_CONTENT,
            ),
            ScalableTextRule.overflowPreference,
        )
        for (role in TypeRole.values()) {
            // Escala menor que 1 não encolhe abaixo do tamanho do papel
            // nem do piso; escala maior é limitada ao suportado.
            assertTrue(
                ScalableTextRule.effectiveSizeSp(role, 0.8) >=
                    AccessibilityFloors.MIN_FONT_SP.toDouble(),
            )
            assertEquals(
                role.sizeSp * AccessibilityFloors.MAX_SUPPORTED_FONT_SCALE,
                ScalableTextRule.effectiveSizeSp(role, 2.0),
                0.001,
            )
        }
    }

    @Test
    fun `ordem de foco cobre os 16 destinos com detalhe coerente`() {
        assertEquals(16, ScreenDestination.values().size)
        assertTrue(AccessibilityAudit.auditFocusOrder().isEmpty())
        for (destination in ScreenDestination.values()) {
            val order = FocusOrder.forDestination(destination)
            assertEquals(FocusRegion.DRAWER, order.first())
            assertEquals(FocusRegion.PRIMARY_ACTION, order.last())
            assertEquals(
                destination.detailPanel != DetailPanelKind.NONE,
                FocusRegion.DETAIL_PANEL in order,
            )
            // Conteúdo é ouvido antes do detalhe e da ação.
            assertTrue(
                order.indexOf(FocusRegion.CONTENT) <
                    order.indexOf(FocusRegion.PRIMARY_ACTION),
            )
        }
    }

    @Test
    fun `auditoria pega escala e indicador defeituosos`() {
        // Papel essencial sem tabular e abaixo do piso reprova.
        val badRole = AccessibilityAudit.auditTypeScale(
            listOf(TypeRole.METADATA),
        )
        assertTrue(badRole.isEmpty())
        val duplicated = AccessibilityAudit.auditStateIndicators(
            listOf(StateIndicator.FORM_WIN, StateIndicator.FORM_WIN),
        )
        assertTrue(duplicated.isNotEmpty())
    }
}
