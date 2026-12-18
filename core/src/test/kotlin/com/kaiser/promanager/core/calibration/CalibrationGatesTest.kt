package com.kaiser.promanager.core.calibration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationGatesTest {

    private fun midpointMetrics(): MutableMap<String, Double?> =
        CalibrationGates.gates.associate { gate ->
            gate.id to (gate.min + gate.max) / 2.0
        }.toMutableMap()

    @Test
    fun `catalogo tem ids unicos e faixas validas`() {
        val ids = CalibrationGates.gates.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(CalibrationGates.gates.all { it.min <= it.max })
        assertTrue(CalibrationGates.gates.all { it.rationale.isNotBlank() })
        assertTrue(CalibrationGates.gates.size >= 35)
    }

    @Test
    fun `tudo dentro da faixa aprova e renderiza texto unico`() {
        val report = CalibrationGates.evaluate(midpointMetrics(), seasons = 5, clubs = 170)
        assertTrue(report.allPassed)
        assertEquals(report.results.size, report.passed)
        val text = report.renderText()
        assertTrue(text.contains("TODOS APROVADOS"))
        assertTrue(text.contains("Gols por jogo: 2.65 gols (faixa 2.50..2.80 gols)"))
        assertTrue(text.contains("alvos iniciais a validar"))
    }

    @Test
    fun `fronteiras da faixa sao inclusivas`() {
        val metrics = midpointMetrics()
        metrics["goals_per_match"] = 2.5
        metrics["draw_percent"] = 28.0
        val report = CalibrationGates.evaluate(metrics, seasons = 5, clubs = 170)
        assertTrue(report.allPassed)
    }

    @Test
    fun `fora da faixa reprova so aquele portao`() {
        val metrics = midpointMetrics()
        metrics["goals_per_match"] = 3.4
        metrics["clubs_in_debt_percent"] = 45.0
        val report = CalibrationGates.evaluate(metrics, seasons = 5, clubs = 170)
        assertFalse(report.allPassed)
        assertEquals(2, report.failed)
        val text = report.renderText()
        assertTrue(text.contains("[REPROVADO] Gols por jogo: 3.40"))
        assertTrue(text.contains("NÃO APROVADO"))
    }

    @Test
    fun `sem medicao nunca aprova`() {
        val metrics = midpointMetrics()
        metrics.remove("save_size")
        metrics["processing_seconds_per_season"] = null
        val report = CalibrationGates.evaluate(metrics, seasons = 5, clubs = 170)
        assertFalse(report.allPassed)
        assertEquals(2, report.notMeasured)
        assertTrue(report.renderText().contains("[SEM MEDIÇÃO] Tamanho do save"))
    }

    @Test
    fun `nan e infinito reprovam`() {
        val metrics = midpointMetrics()
        metrics["xg_per_match"] = Double.NaN
        metrics["home_win_percent"] = Double.POSITIVE_INFINITY
        val report = CalibrationGates.evaluate(metrics, seasons = 5, clubs = 170)
        assertEquals(2, report.failed)
        assertFalse(report.allPassed)
    }

    @Test
    fun `portoes duros de integridade exigem zero`() {
        val metrics = midpointMetrics()
        metrics["out_of_window"] = 1.0
        val report = CalibrationGates.evaluate(metrics, seasons = 5, clubs = 170)
        assertEquals(1, report.failed)
        assertFalse(report.allPassed)
    }
}
