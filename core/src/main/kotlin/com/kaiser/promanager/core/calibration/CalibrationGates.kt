package com.kaiser.promanager.core.calibration

import com.kaiser.promanager.core.season.SeasonHarnessReport
import com.kaiser.promanager.core.text.PtBrFormat
import kotlin.math.abs

/**
 * Portões de aceitação de calibração e mundo longo.
 *
 * As faixas são ALVOS INICIAIS derivados do desenho atual dos sistemas
 * (ritmo de abertura da IA no mercado, custos semanais de academia/staff,
 * confiança inicial 55, fornada de 4–8 jovens/clube, alvos do motor de
 * partida 2,5–2,8 gols/jogo). Nenhuma faixa é número medido: medição só
 * existe quando o harness de vários anos rodar no CI. Regra de uso:
 * constante de calibração só muda com o relatório destes portões
 * antes/depois; portão sem medição reprova (nunca aprova no escuro).
 */
data class CalibrationGate(
    val id: String,
    val label: String,
    val unit: String,
    val min: Double,
    val max: Double,
    val rationale: String,
) {
    init {
        require(id.isNotBlank()) { "CalibrationGate.id vazio" }
        require(min <= max) { "CalibrationGate $id com faixa invertida: $min..$max" }
    }
}

enum class GateStatus { PASS, FAIL, NOT_MEASURED }

data class GateResult(
    val gate: CalibrationGate,
    val measured: Double?,
    val status: GateStatus,
)

data class CalibrationGateReport(
    val results: List<GateResult>,
    val seasons: Int,
    val clubs: Int,
) {
    val passed: Int get() = results.count { it.status == GateStatus.PASS }
    val failed: Int get() = results.count { it.status == GateStatus.FAIL }
    val notMeasured: Int get() = results.count { it.status == GateStatus.NOT_MEASURED }
    val allPassed: Boolean get() = results.isNotEmpty() && passed == results.size

    /** Texto único, pronto para colar no relatório de fundação após o CI. */
    fun renderText(): String = buildString {
        appendLine(
            "Portões de calibração (alvos iniciais a validar, não medidos " +
                "antes do CI): ${PtBrFormat.plural(seasons, "temporada", "temporadas")}, ${PtBrFormat.plural(clubs, "clube", "clubes")}",
        )
        appendLine(
            "Resumo: ${PtBrFormat.plural(passed, "aprovado", "aprovados")}, ${PtBrFormat.plural(failed, "reprovado", "reprovados")}, " +
                "$notMeasured sem medição de ${results.size} portões" +
                if (allPassed) " — TODOS APROVADOS" else " — NÃO APROVADO",
        )
        for (result in results) {
            val gate = result.gate
            val mark = when (result.status) {
                GateStatus.PASS -> "APROVADO"
                GateStatus.FAIL -> "REPROVADO"
                GateStatus.NOT_MEASURED -> "SEM MEDIÇÃO"
            }
            val value = result.measured?.let { format(it) } ?: "—"
            appendLine(
                "- [$mark] ${gate.label}: $value ${gate.unit} " +
                    "(faixa ${format(gate.min)}..${format(gate.max)} ${gate.unit})",
            )
        }
    }

    private fun format(value: Double): String = PtBrFormat.decimal2(value)
}

/**
 * Medições externas ao [SeasonHarnessReport] que o CI precisa fornecer:
 * deriva de força por liga, propostas totais ao usuário, tamanho do
 * save e tempo de processamento. Nulo = não medido = portão reprovado.
 */
data class CalibrationExternalMetrics(
    val seasons: Int,
    val clubs: Int,
    /** Delta da média do melhor XI por liga, início→fim, em overall. */
    val leagueStrengthDriftByLeague: Map<String, Double> = emptyMap(),
    /** Propostas de emprego geradas para o usuário no período. */
    val jobOffersTotal: Int? = null,
    val saveBytes: Long? = null,
    val saveGrowthBytesPerSeason: Long? = null,
    val processingSecondsPerSeason: Double? = null,
) {
    init {
        require(seasons > 0) { "seasons deve ser positivo: $seasons" }
        require(clubs > 0) { "clubs deve ser positivo: $clubs" }
    }
}

object CalibrationGates {

    val gates: List<CalibrationGate> = listOf(
        // Integridade do mundo (duros: qualquer desvio é bug, não calibração).
        gate("out_of_window", "Jogos fora da janela", "jogos", 0.0, 0.0,
            "calendário declarativo não admite jogo fora da janela"),
        gate("duplicates", "Problemas de duplicidade", "problemas", 0.0, 0.0,
            "fixture duplicada ou clube duas vezes na rodada é bug"),
        gate("matches_per_season", "Jogos por temporada", "jogos", 3000.0, 3700.0,
            "8 ligas somam ~3.194 jogos de pontos corridos + Estaduais/playoffs"),
        gate("players_ratio", "Jogadores fim/início", "razão", 0.92, 1.08,
            "mundo não esvazia nem infla: fornada repõe aposentadorias"),
        gate("free_agent_share", "Agentes livres no fim", "% dos jogadores", 0.0, 8.0,
            "livre demais indica mercado que não absorve; base v1 tem ~2,3%"),
        // Motor de partida.
        gate("goals_per_match", "Gols por jogo", "gols", 2.5, 2.8,
            "alvo inicial do motor; réplica analítica indicou 2,65"),
        gate("home_win_percent", "Vitórias do mandante", "%", 42.0, 48.0,
            "mando ~45% no desenho; réplica indicou 44,5%"),
        gate("draw_percent", "Empates", "%", 22.0, 28.0,
            "empate ~25% no desenho; réplica indicou 25,8%"),
        gate("xg_per_match", "xG por jogo", "xG", 2.4, 2.9,
            "xG acompanha gols sem inflar chance"),
        gate("xg_goals_gap", "|xG - gols| por jogo", "xG", 0.0, 0.25,
            "conversão coerente com a qualidade das chances"),
        // Mercado e finanças.
        gate("summer_movements_per_club", "Movimentações de verão", "por clube/temporada", 0.8, 2.5,
            "IA abre 3–5 negociações/dia no verão; nem toda abertura executa"),
        gate("january_movements_per_club", "Movimentações de janeiro", "por clube/temporada", 0.1, 0.6,
            "IA abre 1–2 negociações/dia em janeiro"),
        gate("summer_fees_per_club", "Taxas de verão", "€ mi por clube/temporada", 0.5, 40.0,
            "dinheiro gira sem inflacionar o mundo inteiro"),
        gate("january_fees_per_club", "Taxas de janeiro", "€ mi por clube/temporada", 0.05, 15.0,
            "janela curta movimenta menos que o verão"),
        gate("average_weekly_wage_bill", "Folha semanal média", "€ mil/clube", 20.0, 2500.0,
            "de clube pequeno a elite; fora disso a economia quebrou"),
        gate("clubs_in_debt_percent", "Clubes em dívida no fim", "% dos clubes", 0.0, 20.0,
            "dívida existe e cobra, mas não vira o estado normal do mundo"),
        gate("board_injections_per_season", "Aportes da diretoria", "por temporada", 0.0, 17.0,
            "aporte é crise rara (teto ~10% dos clubes/temporada), não rotina"),
        // Força ao longo dos anos.
        gate("strength_drift_per_season", "Deriva da força média", "overall/temporada", -0.35, 0.35,
            "média do melhor XI estável entre temporadas"),
        gate("max_league_strength_drift", "Maior deriva de liga", "overall/temporada", 0.0, 0.5,
            "nenhuma liga descola das outras ao longo dos anos"),
        gate("strength_gap", "Distância topo-base de força", "overall", 8.0, 28.0,
            "elite existe sem esmagar a base do mundo"),
        gate("top_five_share", "Força nos 5 clubes mais fortes", "%", 3.0, 4.5,
            "concentração limitada; igualdade total seria ~2,9% em 170 clubes"),
        // Base, treino e scout.
        gate("promoted_youth_per_club", "Jovens promovidos", "por clube/temporada", 0.2, 2.0,
            "fornada de 4–8/clube; só parte chega ao profissional"),
        gate("potential_inside_range", "Potencial dentro da faixa estimada", "%", 70.0, 100.0,
            "faixa larga da base precisa conter a verdade na maioria"),
        gate("generated_potential_gap", "|potencial médio gerado - ponto médio estimado|", "overall", 0.0, 8.0,
            "a faixa estimada da base é de potencial (overall é exato e visível); " +
                "estimativa sem viés grande contra o potencial realizado"),
        gate("scout_error_ratio", "Erro do olheiro N5 / N1", "razão", 0.0, 0.85,
            "olheiro melhor estima melhor no agregado (réplica ~0,62)"),
        gate("scout_error_level5", "Erro médio do olheiro nível 5", "overall", 0.0, 4.0,
            "topo da escala precisa ser preciso de verdade"),
        gate("scout_width_ratio", "Largura da faixa N5 / N1", "razão", 0.0, 0.8,
            "observação de olheiro bom aperta a faixa"),
        gate("training_injury_flags_per_club", "Alertas de lesão do treino", "por clube/temporada", 0.0, 20.0,
            "carga cobra sem virar epidemia"),
        // Gestão.
        gate("sackings_per_club", "Demissões de treinador", "por clube/temporada", 0.02, 0.35,
            "pressão gradual demite, sem rotatividade absurda"),
        gate("manager_changes_per_club", "Trocas de treinador", "por clube/temporada", 0.02, 0.4,
            "mercado de treinadores vivo e estável"),
        gate("job_offers_per_season", "Propostas ao usuário", "por temporada", 0.0, 12.0,
            "proposta é evento, não spam; desemprego longo não é beco"),
        gate("vacant_clubs_percent", "Clubes vagos no fim", "% dos clubes", 0.0, 5.0,
            "vaga é preenchida; mundo não fica sem treinador"),
        gate("average_board_confidence", "Confiança média das diretorias", "0-100", 40.0, 70.0,
            "inicia em 55; média colada no teto ou no piso indica viés"),
        gate("objectives_failed_share", "Objetivos falhados", "% dos resolvidos", 15.0, 60.0,
            "objetivo coerente nem sempre se cumpre nem sempre falha"),
        gate("staff_cost_per_club_week", "Custo de comissão", "€ mil/clube/semana", 2.0, 80.0,
            "comissão completa sem comer a folha do elenco"),
        gate("academy_cost_per_club_week", "Custo de academia", "€ mil/clube/semana", 2.0, 100.0,
            "elite ~€85 mil/semana no desenho; média bem abaixo disso"),
        // Save e processamento (medidos no CI).
        gate("save_size", "Tamanho do save do mundo", "MB", 0.0, 25.0,
            "save texto versionado precisa caber e abrir rápido no Redmi 12"),
        gate("save_growth_per_season", "Crescimento do save", "MB/temporada", 0.0, 2.0,
            "livro-caixa/históricos podados; crescimento sem teto reprova"),
        gate("processing_seconds_per_season", "Processamento por temporada", "s no CI", 0.0, 180.0,
            "temporada completa com tudo ligado em tempo aceitável de CI"),
    )

    private fun gate(
        id: String,
        label: String,
        unit: String,
        min: Double,
        max: Double,
        rationale: String,
    ): CalibrationGate = CalibrationGate(id, label, unit, min, max, rationale)

    /** Avalia métricas por id de portão; ausente ou NaN nunca aprova. */
    fun evaluate(
        metrics: Map<String, Double?>,
        seasons: Int,
        clubs: Int,
    ): CalibrationGateReport {
        val results = gates.map { gate ->
            val measured = metrics[gate.id]
            val status = when {
                measured == null -> GateStatus.NOT_MEASURED
                measured.isNaN() || measured.isInfinite() -> GateStatus.FAIL
                measured in gate.min..gate.max -> GateStatus.PASS
                else -> GateStatus.FAIL
            }
            GateResult(gate, measured, status)
        }
        return CalibrationGateReport(results, seasons, clubs)
    }

    /** Extrai as métricas do relatório do harness + medições externas do CI. */
    fun evaluate(
        report: SeasonHarnessReport,
        external: CalibrationExternalMetrics,
    ): CalibrationGateReport {
        val seasons = external.seasons.toDouble()
        val clubs = external.clubs.toDouble()
        val summer = report.marketWindows.filter { it.windowKey.startsWith("SUMMER") }
        val january = report.marketWindows.filter { it.windowKey.startsWith("JANUARY") }
        val development = report.development
        val management = report.management
        val snapshots = report.strengthSnapshots
        val objectivesResolved = management.objectivesMet +
            management.objectivesExceeded + management.objectivesFailed
        val scoutError1 = development.scoutPotentialErrorByLevel[1]
        val scoutError5 = development.scoutPotentialErrorByLevel[5]
        val scoutWidth1 = development.scoutRangeWidthByLevel[1]
        val scoutWidth5 = development.scoutRangeWidthByLevel[5]

        val metrics = mutableMapOf<String, Double?>(
            "out_of_window" to report.outOfWindowMatches.size.toDouble(),
            "duplicates" to report.duplicateProblems.size.toDouble(),
            "matches_per_season" to report.matchesPlayed / seasons,
            "goals_per_match" to report.matchesPerMatchGoals,
            "home_win_percent" to report.homeWinPercent,
            "draw_percent" to report.drawPercent,
            "xg_per_match" to report.xgPerMatch,
            "xg_goals_gap" to abs(report.xgPerMatch - report.matchesPerMatchGoals),
            "summer_movements_per_club" to
                summer.sumOf { it.movements } / (clubs * seasons),
            "january_movements_per_club" to
                january.sumOf { it.movements } / (clubs * seasons),
            "summer_fees_per_club" to
                summer.sumOf { it.totalFeesEur } / 1_000_000.0 / (clubs * seasons),
            "january_fees_per_club" to
                january.sumOf { it.totalFeesEur } / 1_000_000.0 / (clubs * seasons),
            "clubs_in_debt_percent" to report.clubsInDebt * 100.0 / clubs,
            "board_injections_per_season" to report.boardInjections / seasons,
            "promoted_youth_per_club" to
                development.promotedYouth / (clubs * seasons),
            "training_injury_flags_per_club" to
                development.trainingInjuryRiskFlags / (clubs * seasons),
            "sackings_per_club" to management.sackings / (clubs * seasons),
            "manager_changes_per_club" to
                management.managerClubChanges / (clubs * seasons),
            "vacant_clubs_percent" to management.vacantClubs * 100.0 / clubs,
            "academy_cost_per_club_week" to
                development.academyCostsEur / 1000.0 / (clubs * 52.0 * seasons),
        )
        if (report.wageBillByClub.isNotEmpty()) {
            metrics["average_weekly_wage_bill"] =
                report.wageBillByClub.values.average() / 1000.0
        }
        if (snapshots.size >= 2) {
            val first = snapshots.first()
            val last = snapshots.last()
            metrics["strength_drift_per_season"] =
                (last.averageTopXiOverall - first.averageTopXiOverall) / seasons
            metrics["strength_gap"] =
                last.strongestTopXiOverall - last.weakestTopXiOverall
            metrics["top_five_share"] = last.topFiveSharePercent
        }
        if (external.leagueStrengthDriftByLeague.isNotEmpty()) {
            metrics["max_league_strength_drift"] =
                external.leagueStrengthDriftByLeague.values
                    .maxOf { abs(it) } / seasons
        }
        if (development.initialPlayers > 0) {
            metrics["players_ratio"] =
                development.finalPlayers.toDouble() / development.initialPlayers
            if (development.finalPlayers > 0) {
                metrics["free_agent_share"] =
                    development.finalFreeAgents * 100.0 / development.finalPlayers
            }
            metrics["potential_inside_range"] =
                development.generatedPotentialInsideRangePercent
            // Potencial contra faixa de potencial. Overall é exato e
            // visível, sem faixa estimada: compará-lo com o ponto médio
            // da faixa de potencial media a distância overall→potencial
            // dos jovens (~16,6), não erro de estimativa.
            metrics["generated_potential_gap"] = abs(
                development.generatedAveragePotential -
                    development.generatedAverageEstimatedPotentialMidpoint,
            )
        }
        if (scoutError1 != null && scoutError5 != null && scoutError1 > 0.0) {
            metrics["scout_error_ratio"] = scoutError5 / scoutError1
        }
        if (scoutError5 != null) metrics["scout_error_level5"] = scoutError5
        if (scoutWidth1 != null && scoutWidth5 != null && scoutWidth1 > 0.0) {
            metrics["scout_width_ratio"] = scoutWidth5 / scoutWidth1
        }
        if (management.boards > 0) {
            metrics["average_board_confidence"] = management.averageBoardConfidence
            metrics["staff_cost_per_club_week"] =
                management.weeklyStaffCostEur / 1000.0 / clubs
        }
        if (objectivesResolved > 0) {
            metrics["objectives_failed_share"] =
                management.objectivesFailed * 100.0 / objectivesResolved
        }
        external.jobOffersTotal?.let {
            metrics["job_offers_per_season"] = it / seasons
        }
        external.saveBytes?.let { metrics["save_size"] = it / 1_000_000.0 }
        external.saveGrowthBytesPerSeason?.let {
            metrics["save_growth_per_season"] = it / 1_000_000.0
        }
        external.processingSecondsPerSeason?.let {
            metrics["processing_seconds_per_season"] = it
        }
        return evaluate(metrics, external.seasons, external.clubs)
    }
}
