package com.kaiser.promanager.core.calibration

import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.text.PtBrFormat

/**
 * Orçamento de desempenho do Redmi 12 como dados/portões.
 *
 * São ALVOS honestos a medir no aparelho e no CI, nunca números
 * medidos: nenhuma medição existe ainda (sem Java local, sem APK).
 * Regra de uso igual à dos portões de calibração: operação sem
 * medição reprova, nunca aprova no escuro; alvo só muda com medição
 * antes/depois registrada. Mundo de referência: completo, 170 clubes
 * e 4.456 jogadores, todos os sistemas ligados.
 *
 * Tempos de avanço são do núcleo (progressão + sistemas), sem desenho
 * de tela; abertura de tela é montar o modelo de leitura da tela a
 * partir do estado já carregado, sem I/O.
 */
object PerformanceBudget {

    /** Portões fixos de avanço, save e partida. Unidade: ms. */
    val operationGates: List<CalibrationGate> = listOf(
        gate(
            "advance_day_no_matches", "Avançar um dia sem jogos", 100.0,
            "dia comum precisa parecer instantâneo ao tocar em avançar",
        ),
        gate(
            "advance_day_full_round", "Avançar um dia de rodada completa",
            500.0,
            "rodada de todas as ligas no mesmo dia é o pior dia do ano",
        ),
        gate(
            "advance_week", "Avançar uma semana", 2_000.0,
            "segunda-feira fecha treino/base e roda mercado/gestão",
        ),
        gate(
            "advance_season_device", "Avançar uma temporada no aparelho",
            60_000.0,
            "temporada contínua sem travar a carreira; CI tem portão próprio",
        ),
        gate(
            "save_world", "Salvar o mundo", 1_000.0,
            "save frequente não pode virar espera perceptível",
        ),
        gate(
            "load_world", "Carregar o mundo", 2_000.0,
            "abrir a carreira é a primeira impressão de fluidez",
        ),
        gate(
            "aggregate_match", "Simular uma partida agregada", 10.0,
            "milhares de partidas de fundo por temporada somam daqui",
        ),
        gate(
            "match_scene_frame", "Montar um quadro da cena 2D", 8.0,
            "metade do quadro de 60 fps; o resto é desenho do Android",
        ),
    )

    /** Um portão por tela: montar o modelo de leitura ao abrir. */
    val screenGates: List<CalibrationGate> = ScreenDestination.values().map {
        gate(
            "open_screen_${it.name.lowercase()}",
            "Abrir tela ${it.labelPt}",
            50.0,
            "modelo de leitura pronto dentro de poucos quadros",
        )
    }

    val gates: List<CalibrationGate> = operationGates + screenGates

    private fun gate(
        id: String,
        label: String,
        maxMs: Double,
        rationale: String,
    ): CalibrationGate = CalibrationGate(
        id = id,
        label = label,
        unit = "ms",
        min = 0.0,
        max = maxMs,
        rationale = rationale,
    )

    /** Avalia medições em ms por id de portão; ausente nunca aprova. */
    fun evaluate(measurementsMs: Map<String, Double?>): List<GateResult> =
        gates.map { gate ->
            val measured = measurementsMs[gate.id]
            val status = when {
                measured == null -> GateStatus.NOT_MEASURED
                measured.isNaN() || measured.isInfinite() || measured < 0.0 ->
                    GateStatus.FAIL
                measured <= gate.max -> GateStatus.PASS
                else -> GateStatus.FAIL
            }
            GateResult(gate, measured, status)
        }

    /** Texto único para colar no relatório após medir no CI/aparelho. */
    fun renderText(results: List<GateResult>): String = buildString {
        val passed = results.count { it.status == GateStatus.PASS }
        val failed = results.count { it.status == GateStatus.FAIL }
        val notMeasured = results.count { it.status == GateStatus.NOT_MEASURED }
        appendLine(
            "Orçamento de desempenho Redmi 12 (alvos a medir, não " +
                "medidos antes do CI/aparelho): ${results.size} portões",
        )
        appendLine(
            "Resumo: ${PtBrFormat.plural(passed, "aprovado", "aprovados")}, " +
                "${PtBrFormat.plural(failed, "reprovado", "reprovados")}, " +
                "$notMeasured sem medição" +
                if (passed == results.size && results.isNotEmpty()) {
                    " — TODOS APROVADOS"
                } else {
                    " — NÃO APROVADO"
                },
        )
        for (result in results) {
            val measured = result.measured?.let { "%.1f".format(it) } ?: "—"
            appendLine(
                "- ${result.gate.label}: $measured ms " +
                    "(alvo ≤ ${result.gate.max.toInt()} ms) " +
                    "[${result.status}]",
            )
        }
    }
}
