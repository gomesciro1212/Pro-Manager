package com.kaiser.promanager.core.match

import com.kaiser.promanager.core.rng.DeterministicRng

/**
 * Harness de calibração do motor: muitas partidas entre os mesmos times,
 * distribuição medida e comparada aos alvos iniciais do documento de
 * sistemas (2,5–2,8 gols/jogo, mando ~45%, empate ~25%).
 *
 * Isto mede; não prova calibração final. Os números só valem depois de
 * executados no CI, com seeds de ajuste separadas das de validação.
 */
data class MatchCalibrationReport(
    val matches: Int,
    val detailed: Boolean,
    val goalsPerMatch: Double,
    val homeWinPercent: Double,
    val drawPercent: Double,
    val awayWinPercent: Double,
    val homeXgPerMatch: Double,
    val awayXgPerMatch: Double,
    val shotsPerMatch: Double,
    val yellowCardsPerMatch: Double,
    val redCardsPerMatch: Double,
) {
    fun renderText(): String = buildString {
        appendLine(
            "Calibração (${if (detailed) "detalhada" else "agregada"}): " +
                "$matches jogos",
        )
        appendLine("gols/jogo=${format(goalsPerMatch)} (alvo 2.5-2.8)")
        appendLine(
            "mando=${format(homeWinPercent)}% (alvo ~45), " +
                "empate=${format(drawPercent)}% (alvo ~25), " +
                "visitante=${format(awayWinPercent)}%",
        )
        appendLine(
            "xG/jogo mandante=${format(homeXgPerMatch)}, " +
                "visitante=${format(awayXgPerMatch)}",
        )
        appendLine(
            "chutes/jogo=${format(shotsPerMatch)}, " +
                "amarelos/jogo=${format(yellowCardsPerMatch)}, " +
                "vermelhos/jogo=${format(redCardsPerMatch)}",
        )
    }

    private fun format(value: Double): String {
        val rounded = (value * 100.0).toInt() / 100.0
        return rounded.toString()
    }
}

object MatchCalibration {

    /**
     * Simula [matches] partidas do mesmo confronto. Cada partida usa um
     * stream próprio derivado da seed base: reproduzível e independente
     * da ordem de execução.
     */
    fun simulate(
        input: MatchInput,
        matches: Int,
        seed: Long,
        detailed: Boolean = false,
    ): MatchCalibrationReport {
        require(matches > 0) { "simulate: matches deve ser positivo: $matches" }
        val rng = DeterministicRng(seed)
        var goals = 0
        var homeWins = 0
        var draws = 0
        var awayWins = 0
        var homeXg = 0.0
        var awayXg = 0.0
        var shots = 0
        var yellows = 0
        var reds = 0
        for (index in 0 until matches) {
            val stream = rng.stream("calibration:$index")
            val result = if (detailed) {
                when (val simulation = MatchEngine.simulateDetailed(input, stream)) {
                    is MatchSimulationResult.Success -> simulation.result
                    is MatchSimulationResult.Failure ->
                        error("calibração sem comandos falhou: ${simulation.errors}")
                }
            } else {
                MatchEngine.simulateAggregate(input, stream)
            }
            goals += result.homeGoals + result.awayGoals
            when {
                result.homeGoals > result.awayGoals -> homeWins++
                result.homeGoals < result.awayGoals -> awayWins++
                else -> draws++
            }
            homeXg += result.homeStats.xg
            awayXg += result.awayStats.xg
            shots += result.homeStats.shots + result.awayStats.shots
            yellows += result.homeStats.yellowCards + result.awayStats.yellowCards
            reds += result.homeStats.redCards + result.awayStats.redCards
        }
        fun percent(count: Int): Double = count * 100.0 / matches
        return MatchCalibrationReport(
            matches = matches,
            detailed = detailed,
            goalsPerMatch = goals.toDouble() / matches,
            homeWinPercent = percent(homeWins),
            drawPercent = percent(draws),
            awayWinPercent = percent(awayWins),
            homeXgPerMatch = homeXg / matches,
            awayXgPerMatch = awayXg / matches,
            shotsPerMatch = shots.toDouble() / matches,
            yellowCardsPerMatch = yellows.toDouble() / matches,
            redCardsPerMatch = reds.toDouble() / matches,
        )
    }
}
