package com.kaiser.promanager.core.calibration

import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceBudgetTest {

    @Test
    fun `orcamento cobre avanco save partida e todas as telas`() {
        val ids = PerformanceBudget.gates.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(
            ids.containsAll(
                listOf(
                    "advance_day_no_matches",
                    "advance_day_full_round",
                    "advance_week",
                    "advance_season_device",
                    "save_world",
                    "load_world",
                ),
            ),
        )
        assertEquals(
            ScreenDestination.values().size,
            PerformanceBudget.screenGates.size,
        )
        assertTrue(PerformanceBudget.gates.all { it.unit == "ms" && it.max > 0.0 })
        assertTrue(PerformanceBudget.gates.all { it.rationale.isNotBlank() })
    }

    @Test
    fun `sem medicao nunca aprova e alvo e inclusivo`() {
        val unmeasured = PerformanceBudget.evaluate(emptyMap())
        assertTrue(unmeasured.all { it.status == GateStatus.NOT_MEASURED })
        assertTrue(
            PerformanceBudget.renderText(unmeasured).contains("NÃO APROVADO"),
        )
        val atTarget = PerformanceBudget.evaluate(
            PerformanceBudget.gates.associate { it.id to it.max },
        )
        assertTrue(atTarget.all { it.status == GateStatus.PASS })
        assertTrue(
            PerformanceBudget.renderText(atTarget).contains("TODOS APROVADOS"),
        )
        val over = PerformanceBudget.evaluate(
            PerformanceBudget.gates.associate { it.id to it.max + 1.0 },
        )
        assertTrue(over.all { it.status == GateStatus.FAIL })
    }
}
