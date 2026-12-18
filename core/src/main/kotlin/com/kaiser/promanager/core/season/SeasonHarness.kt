package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.competition.CalendarWindow
import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.FinancialHealth
import com.kaiser.promanager.core.model.PlayerExitReason
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TrainingReportFlag
import com.kaiser.promanager.core.model.YouthOrigin
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.text.PtBrFormat

/**
 * Harness de simulação de temporadas inteiras.
 *
 * Quem produz resultado é o motor de partida na resolução agregada
 * ([MatchEngineResultProvider]); o harness só avança o mundo e mede:
 * campeões, acesso/rebaixamento, jogos por clube, janela de calendário,
 * duplicidades, gols/jogo, xG/jogo e distribuição mando/empate/visitante.
 */

/** Relatório agregado e legível de uma simulação de temporadas. */
data class SeasonHarnessReport(
    val world: SeasonWorldState,
    val simulatedUntil: GameDate,
    val matchesPlayed: Int,
    val champions: List<CompetitionSeasonSummary>,
    val promotionRelegationEvents: List<SeasonEvent>,
    /** Jogos de pontos corridos por clube, somando todas as competições. */
    val leagueMatchesPerClub: Map<ClubId, Int>,
    /** Jogos fora da janela de calendário da competição (deve ser vazio). */
    val outOfWindowMatches: List<ScheduledMatch>,
    /** IDs de jogo duplicados ou clube duas vezes na mesma rodada. */
    val duplicateProblems: List<String>,
    val totalGoals: Int,
    val homeWins: Int = 0,
    val draws: Int = 0,
    val awayWins: Int = 0,
    /** xG somado em milésimos, como gravado nos resultados. */
    val totalXgMilli: Int = 0,
    /** Movimentações e gasto por janela de mercado. */
    val marketWindows: List<MarketWindowReport> = emptyList(),
    /** Folha semanal final por clube. */
    val wageBillByClub: Map<ClubId, Long> = emptyMap(),
    /** Clubes por nível de saúde financeira ao fim da simulação. */
    val financialHealthCounts: Map<FinancialHealth, Int> = emptyMap(),
    /** Clubes com caixa negativo ao fim (dívida visível, nunca clamp). */
    val clubsInDebt: Int = 0,
    /** Aportes da diretoria registrados no ledger. */
    val boardInjections: Int = 0,
    /** Distribuição de força (média do melhor XI) ao longo dos anos. */
    val strengthSnapshots: List<StrengthSnapshot> = emptyList(),
    /** Base/treino/scout ao longo da simulação (vazio se desligado). */
    val development: DevelopmentHarnessReport = DevelopmentHarnessReport(),
    /** Diretoria/comissão/mensagens/treinador (zerado se desligado). */
    val management: ManagementHarnessReport = ManagementHarnessReport(),
    /** Aposentadorias/saídas do mundo (zerado se desligado). */
    val retirement: RetirementHarnessReport = RetirementHarnessReport(),
) {
    val matchesPerMatchGoals: Double
        get() = if (matchesPlayed == 0) 0.0 else totalGoals.toDouble() / matchesPlayed

    val xgPerMatch: Double
        get() = if (matchesPlayed == 0) {
            0.0
        } else {
            totalXgMilli.toDouble() / 1000.0 / matchesPlayed
        }

    val homeWinPercent: Double
        get() = if (matchesPlayed == 0) 0.0 else homeWins * 100.0 / matchesPlayed

    val drawPercent: Double
        get() = if (matchesPlayed == 0) 0.0 else draws * 100.0 / matchesPlayed

    val awayWinPercent: Double
        get() = if (matchesPlayed == 0) 0.0 else awayWins * 100.0 / matchesPlayed

    fun renderText(): String = buildString {
        appendLine("Simulação de temporadas até ${PtBrFormat.date(simulatedUntil)}")
        appendLine("Jogos disputados: $matchesPlayed, gols: $totalGoals")
        appendLine(
            "Gols/jogo: ${PtBrFormat.decimal2(matchesPerMatchGoals)}, xG/jogo: ${PtBrFormat.decimal2(xgPerMatch)}, " +
                "mando ${PtBrFormat.decimal1(homeWinPercent)}%, empate ${PtBrFormat.decimal1(drawPercent)}%, " +
                "visitante ${PtBrFormat.decimal1(awayWinPercent)}%",
        )
        appendLine("Campeões:")
        for (summary in champions) {
            val definition = CompetitionDefinitions.byId(summary.competitionId)
            appendLine(
                "- ${definition?.name ?: summary.competitionId.value} " +
                    "${summary.seasonYear}: campeão ${summary.championClubId?.value}, " +
                    "prêmios ${PtBrFormat.eur(summary.totalPrizePaidEur)}",
            )
        }
        appendLine("Acesso/rebaixamento:")
        for (event in promotionRelegationEvents) {
            appendLine("- ${PtBrFormat.date(event.date)}: ${event.detail}")
        }
        if (marketWindows.isNotEmpty()) {
            appendLine("Mercado por janela:")
            for (window in marketWindows) {
                appendLine(
                    "- ${window.windowKey}: ${window.movements} movimentações, " +
                        "${PtBrFormat.eur(window.totalFeesEur)} em taxas",
                )
            }
        }
        appendLine(
            "Finanças: clubes em dívida $clubsInDebt, " +
                "aportes da diretoria $boardInjections, saúde $financialHealthCounts",
        )
        for (snapshot in strengthSnapshots) {
            appendLine(
                "Força ${PtBrFormat.date(snapshot.date)}: média XI ${PtBrFormat.decimal1(snapshot.averageTopXiOverall)}, " +
                    "topo ${PtBrFormat.decimal1(snapshot.strongestTopXiOverall)}, " +
                    "base ${PtBrFormat.decimal1(snapshot.weakestTopXiOverall)}, " +
                    "top-5 com ${PtBrFormat.decimal1(snapshot.topFiveSharePercent)}% da força",
            )
        }
        if (development.generatedYouth > 0 || development.scoutReports > 0 ||
            development.trainingReports > 0
        ) {
            appendLine(
                "Desenvolvimento: jogadores ${development.initialPlayers} → " +
                    "${development.finalPlayers} " +
                    "(contratados ${development.finalContracted}, " +
                    "livres ${development.finalFreeAgents}); " +
                    "fornadas ${development.generatedYouth} jovens, " +
                    "promovidos ${development.promotedYouth}, " +
                    "dispensados ${development.releasedYouth}, " +
                    "sub-20 ativo ${development.activeYouth}",
            )
            appendLine(
                "Evolução média de overall por idade inicial: " +
                    development.averageOverallChangeByAgeBand.entries
                        .joinToString { "${it.key}=${PtBrFormat.decimal2(it.value)}" },
            )
            appendLine(
                "Potencial realizado: potencial médio dos gerados " +
                    "${PtBrFormat.decimal1(development.generatedAveragePotential)}, faixa estimada " +
                    "de potencial média " +
                    "${PtBrFormat.decimal1(development.generatedAverageEstimatedPotentialMidpoint)}, " +
                    "potencial dentro da faixa " +
                    "${PtBrFormat.decimal1(development.generatedPotentialInsideRangePercent)}%; " +
                    "overall médio dos gerados " +
                    "${PtBrFormat.decimal1(development.generatedAverageOverall)} " +
                    "(exato e visível, sem faixa estimada)",
            )
            appendLine(
                "Olheiros: relatórios ${development.scoutReports}, " +
                    "conhecimento ${development.knowledgeEntries}, " +
                    "erro médio de potencial por nível " +
                    development.scoutPotentialErrorByLevel.entries
                        .joinToString { "N${it.key}=${PtBrFormat.decimal2(it.value)}" } +
                    ", largura média por nível " +
                    development.scoutRangeWidthByLevel.entries
                        .joinToString { "N${it.key}=${PtBrFormat.decimal2(it.value)}" },
            )
            appendLine(
                "Treino: relatórios ${development.trainingReports}, " +
                    "evoluções ${development.trainingEvolutions}, " +
                    "declínios ${development.trainingDeclines}, " +
                    "alertas de lesão ${development.trainingInjuryRiskFlags}; " +
                    "custos da base ${PtBrFormat.eur(development.academyCostsEur)}, " +
                    "olheiros ${PtBrFormat.eur(development.scoutWagesEur)}",
            )
        }
        if (management.boards > 0 || management.staffMembers > 0) {
            appendLine(
                "Gestão: diretorias ${management.boards}, comissão " +
                    "${management.staffMembers} funcionários, confiança " +
                    "média ${PtBrFormat.decimal1(management.averageBoardConfidence)}, " +
                    "objetivos superados ${management.objectivesExceeded}, " +
                    "cumpridos ${management.objectivesMet}, falhados " +
                    "${management.objectivesFailed}",
            )
            appendLine(
                "Treinador: demissões ${management.sackings}, trocas de " +
                    "clube ${management.managerClubChanges}, clubes vagos " +
                    "${management.vacantClubs}, propostas pendentes " +
                    "${management.pendingJobOffers}, clube do usuário " +
                    "${management.userClubId}",
            )
            appendLine(
                "Comissão: custo no livro-caixa ${PtBrFormat.eur(management.staffCostEur)}, " +
                    "folha semanal ${PtBrFormat.eur(management.weeklyStaffCostEur)}; " +
                    "mensagens ${management.inboxMessages} " +
                    "(${management.unreadMessages} não lidas)",
            )
        }
        if (retirement.totalExits > 0 || retirement.announcedPending > 0) {
            appendLine(
                "Saídas do mundo: ${retirement.totalExits} " +
                    "(aposentadorias ${retirement.retirements}, " +
                    "agentes livres ${retirement.longTermFreeAgents}, " +
                    "jovens dispensados ${retirement.releasedYouth}); " +
                    "anunciadas pendentes ${retirement.announcedPending}; " +
                    "jogadores no mundo ${retirement.initialPlayers} → " +
                    "${retirement.finalPlayers}",
            )
            for ((seasonYear, count) in retirement.exitsBySeasonYear) {
                appendLine("- Saídas $seasonYear: $count")
            }
        }
        appendLine("Jogos fora da janela: ${outOfWindowMatches.size}")
        appendLine("Problemas de duplicidade: ${duplicateProblems.size}")
        for (problem in duplicateProblems) {
            appendLine("- $problem")
        }
    }
}

/** Movimentações de uma janela: volume e dinheiro que girou. */
data class MarketWindowReport(
    /** Ex.: "SUMMER-2026", "JANUARY-2027". */
    val windowKey: String,
    val movements: Int,
    val totalFeesEur: Long,
)

/** Força dos elencos num ponto da simulação (média do melhor XI). */
data class StrengthSnapshot(
    val date: GameDate,
    val clubsMeasured: Int,
    val averageTopXiOverall: Double,
    val strongestTopXiOverall: Double,
    val weakestTopXiOverall: Double,
    /** Fatia da força total concentrada nos 5 clubes mais fortes, %. */
    val topFiveSharePercent: Double,
)

/** Métricas de base/treino/scout e reposição do mundo no harness. */
data class DevelopmentHarnessReport(
    val initialPlayers: Int = 0,
    val finalPlayers: Int = 0,
    val finalContracted: Int = 0,
    val finalFreeAgents: Int = 0,
    val generatedYouth: Int = 0,
    val promotedYouth: Int = 0,
    val releasedYouth: Int = 0,
    val activeYouth: Int = 0,
    /** Delta médio de overall por faixa de idade no início da simulação. */
    val averageOverallChangeByAgeBand: Map<String, Double> = emptyMap(),
    /**
     * Overall médio atual dos gerados. Overall é exato e sempre visível
     * (decisão do Kaiser): não existe faixa estimada de overall, então
     * este número nunca se compara com a faixa de potencial.
     */
    val generatedAverageOverall: Double = 0.0,
    /** Potencial verdadeiro médio dos gerados (verdade interna). */
    val generatedAveragePotential: Double = 0.0,
    /**
     * Ponto médio médio da faixa estimada de **potencial** dos gerados
     * (`estimatedPotentialLow/High` da base). Compara-se com
     * [generatedAveragePotential], nunca com o overall atual.
     */
    val generatedAverageEstimatedPotentialMidpoint: Double = 0.0,
    val generatedPotentialInsideRangePercent: Double = 0.0,
    val scoutReports: Int = 0,
    val knowledgeEntries: Int = 0,
    /** |ponto médio estimado - potencial verdadeiro| por nível do olheiro. */
    val scoutPotentialErrorByLevel: Map<Int, Double> = emptyMap(),
    val scoutRangeWidthByLevel: Map<Int, Double> = emptyMap(),
    val trainingReports: Int = 0,
    val trainingEvolutions: Int = 0,
    val trainingDeclines: Int = 0,
    val trainingInjuryRiskFlags: Int = 0,
    val academyCostsEur: Long = 0L,
    val scoutWagesEur: Long = 0L,
)

/**
 * Métricas de gestão do harness, derivadas do estado final, das chaves
 * de efeitos processados e do ledger financeiro — nada inventado.
 * Demissões/trocas/objetivos contam as chaves `mgmt:*` gravadas pela
 * gestão; custo de comissão é a soma (positiva) dos lançamentos
 * STAFF_WAGES.
 */
data class ManagementHarnessReport(
    /** Diretorias inicializadas ao fim da simulação. */
    val boards: Int = 0,
    /** Funcionários de comissão técnica ao fim da simulação. */
    val staffMembers: Int = 0,
    /** Demissões de treinador registradas (chaves mgmt:sacked:*). */
    val sackings: Int = 0,
    /** Trocas de clube do treinador (chaves mgmt:manager-change:*). */
    val managerClubChanges: Int = 0,
    /** Objetivos de diretoria resolvidos, por desfecho. */
    val objectivesMet: Int = 0,
    val objectivesExceeded: Int = 0,
    val objectivesFailed: Int = 0,
    /** Confiança média das diretorias ao fim (0.0 sem diretorias). */
    val averageBoardConfidence: Double = 0.0,
    /** Custo total de comissão no ledger, positivo. */
    val staffCostEur: Long = 0L,
    /** Folha semanal corrente da comissão ao fim da simulação. */
    val weeklyStaffCostEur: Long = 0L,
    /** Clubes sem treinador ao fim da simulação. */
    val vacantClubs: Int = 0,
    /** Propostas de emprego pendentes para o usuário ao fim. */
    val pendingJobOffers: Int = 0,
    val inboxMessages: Int = 0,
    val unreadMessages: Int = 0,
    /** Clube atual do usuário (id), null se desempregado/sem gestão. */
    val userClubId: Long? = null,
)

/**
 * Métricas de aposentadoria/saída do harness, derivadas do arquivo de
 * saídas retido no estado final — nada inventado. Temporada antiga fora
 * da retenção do arquivo não entra na contagem por temporada.
 */
data class RetirementHarnessReport(
    val totalExits: Int = 0,
    val retirements: Int = 0,
    val longTermFreeAgents: Int = 0,
    val releasedYouth: Int = 0,
    /** Aposentadorias anunciadas ainda não efetivadas. */
    val announcedPending: Int = 0,
    val exitsBySeasonYear: Map<Int, Int> = emptyMap(),
    val initialPlayers: Int = 0,
    val finalPlayers: Int = 0,
)

object SeasonHarness {

    /**
     * Simula o mundo até [until] com o motor de partida e devolve o
     * relatório agregado. O mundo de entrada não é modificado.
     */
    fun simulate(
        world: SeasonWorldState,
        until: GameDate,
        provider: MatchResultProvider,
        options: AdvanceOptions = AdvanceOptions(),
    ): SeasonHarnessReport {
        // Avança em trechos até as vésperas das sobrescritas de temporada
        // (31/dez e 30/jun) e 1º/jul para a foto de força. O estado guarda
        // uma temporada por competição: medir só o estado final subconta
        // temporadas já encerradas e sobrescritas. O acumulador observa
        // cada trecho e soma só partidas novas (dedup por id), sem reter
        // as partidas; ids guardados são só da temporada corrente de
        // cada competição.
        var current = world
        val snapshots = mutableListOf(strengthSnapshot(current))
        val accumulator = MatchAccumulator()
        accumulator.observe(current)
        while (current.currentDate < until) {
            val chunkEnd = minOf(until, nextBoundary(current.currentDate))
            current = SeasonProgression.advanceTo(
                current,
                chunkEnd,
                provider,
                options,
            ).world
            accumulator.observe(current)
            if (chunkEnd.month == 7 && chunkEnd.day == 1) {
                snapshots += strengthSnapshot(current)
            }
        }
        val newWorld = current

        return SeasonHarnessReport(
            world = newWorld,
            simulatedUntil = until,
            matchesPlayed = accumulator.matchesPlayed,
            champions = newWorld.completedSeasons,
            promotionRelegationEvents = newWorld.eventLedger.filter {
                it.type == SeasonEventType.PROMOTION_RELEGATION
            },
            leagueMatchesPerClub = accumulator.leagueMatchesPerClub,
            outOfWindowMatches = accumulator.outOfWindowMatches,
            duplicateProblems = accumulator.duplicateProblems,
            totalGoals = accumulator.totalGoals,
            homeWins = accumulator.homeWins,
            draws = accumulator.draws,
            awayWins = accumulator.awayWins,
            totalXgMilli = accumulator.totalXgMilli,
            marketWindows = marketWindowReports(newWorld),
            wageBillByClub = newWorld.career.clubs.keys.associateWith { clubId ->
                FinanceEngine.wageBillWeeklyEur(newWorld.career, clubId)
            },
            financialHealthCounts = newWorld.career.clubs.values
                .groupingBy { it.finance.health }
                .eachCount(),
            clubsInDebt = newWorld.career.clubs.values.count { it.balanceEur < 0L },
            boardInjections = newWorld.career.financeLedger.count {
                it.type == FinanceEntryType.BOARD_INJECTION
            },
            strengthSnapshots = snapshots,
            development = developmentReport(world, newWorld),
            management = managementReport(newWorld),
            retirement = retirementReport(world, newWorld),
        )
    }

    /** Próxima fronteira de observação depois de [date]. */
    private fun nextBoundary(date: GameDate): GameDate {
        val candidates = listOf(
            GameDate(date.year, 6, 30),
            GameDate(date.year, 7, 1),
            GameDate(date.year, 12, 31),
            GameDate(date.year + 1, 6, 30),
        )
        return candidates.first { it > date }
    }

    /**
     * Agregados de partidas observadas ao longo da simulação, sem reter
     * as partidas: só ids da temporada corrente de cada competição
     * (descartados quando a temporada avança), contadores e infratores.
     * [leagueMatchesPerClub] é cumulativo entre temporadas observadas.
     */
    private class MatchAccumulator {
        var matchesPlayed: Int = 0
            private set
        var totalGoals: Int = 0
            private set
        var homeWins: Int = 0
            private set
        var draws: Int = 0
            private set
        var awayWins: Int = 0
            private set
        var totalXgMilli: Int = 0
            private set
        val leagueMatchesPerClub: MutableMap<ClubId, Int> = mutableMapOf()
        val outOfWindowMatches: MutableList<ScheduledMatch> = mutableListOf()
        val duplicateProblems: MutableList<String> = mutableListOf()

        private val seasonByCompetition: MutableMap<CompetitionId, Int> =
            mutableMapOf()
        private val scheduledIds: MutableMap<CompetitionId, MutableSet<String>> =
            mutableMapOf()
        private val playedIds: MutableMap<CompetitionId, MutableSet<String>> =
            mutableMapOf()
        private val reportedProblems: MutableSet<String> = mutableSetOf()

        fun observe(world: SeasonWorldState) {
            for (competition in world.competitions.values) {
                val competitionId = competition.competitionId
                if (seasonByCompetition[competitionId] != competition.seasonYear) {
                    seasonByCompetition[competitionId] = competition.seasonYear
                    scheduledIds[competitionId] = mutableSetOf()
                    playedIds[competitionId] = mutableSetOf()
                }
                val scheduled = scheduledIds.getValue(competitionId)
                val played = playedIds.getValue(competitionId)
                for (match in competition.matches) {
                    if (scheduled.add(match.id)) {
                        if (match.stage == MatchStage.LEAGUE) {
                            leagueMatchesPerClub[match.homeClubId] =
                                (leagueMatchesPerClub[match.homeClubId] ?: 0) + 1
                            leagueMatchesPerClub[match.awayClubId] =
                                (leagueMatchesPerClub[match.awayClubId] ?: 0) + 1
                        }
                        if (isOutOfWindow(match)) {
                            outOfWindowMatches += match
                        }
                    }
                    val outcome = match.outcome
                    if (outcome != null && played.add(match.id)) {
                        matchesPlayed++
                        totalGoals += outcome.homeGoals + outcome.awayGoals
                        totalXgMilli += outcome.homeXgMilli + outcome.awayXgMilli
                        when {
                            outcome.homeGoals > outcome.awayGoals -> homeWins++
                            outcome.homeGoals == outcome.awayGoals -> draws++
                            else -> awayWins++
                        }
                    }
                }
                reportDuplicates(competition.matches)
            }
        }

        private fun reportDuplicates(matches: List<ScheduledMatch>) {
            val duplicateIds = matches.groupBy { it.id }
                .filterValues { it.size > 1 }
            for ((id, group) in duplicateIds) {
                val problem = "ID duplicado $id (${group.size} jogos)"
                if (reportedProblems.add(problem)) duplicateProblems += problem
            }
            val byRound = matches.groupBy {
                Triple(it.competitionId, it.seasonYear, Triple(it.stage, it.round, it.leg))
            }
            for ((key, group) in byRound) {
                val playing = group.flatMap { listOf(it.homeClubId, it.awayClubId) }
                val duplicated = playing.groupBy { it }
                    .filterValues { it.size > 1 }.keys
                for (clubId in duplicated) {
                    val problem =
                        "Clube ${clubId.value} duas vezes na rodada ${key.third.second} " +
                            "da competição ${key.first.value}/${key.second}"
                    if (reportedProblems.add(problem)) {
                        duplicateProblems += problem
                    }
                }
            }
        }
    }

    private fun retirementReport(
        initial: SeasonWorldState,
        final: SeasonWorldState,
    ): RetirementHarnessReport {
        val retirement = final.career.retirement
        val exits = retirement.exits
        return RetirementHarnessReport(
            totalExits = exits.size,
            retirements = exits.count {
                it.reason == PlayerExitReason.RETIREMENT
            },
            longTermFreeAgents = exits.count {
                it.reason == PlayerExitReason.LONG_TERM_FREE_AGENT
            },
            releasedYouth = exits.count {
                it.reason == PlayerExitReason.RELEASED_YOUTH_NO_PROGRESS
            },
            announcedPending = retirement.announcements.size,
            exitsBySeasonYear = exits.groupingBy { it.seasonYear }
                .eachCount().toSortedMap(),
            initialPlayers = initial.career.players.size,
            finalPlayers = final.career.players.size,
        )
    }

    private fun managementReport(world: SeasonWorldState): ManagementHarnessReport {
        val career = world.career
        val management = career.management
        val effectKeys = management.processedEffectKeys
        fun objectiveCount(suffix: String): Int = effectKeys.count {
            it.startsWith("mgmt:objective:") && it.endsWith(suffix)
        }
        return ManagementHarnessReport(
            boards = management.boards.size,
            staffMembers = management.staff.members.size,
            sackings = effectKeys.count { it.startsWith("mgmt:sacked:") },
            managerClubChanges = effectKeys.count {
                it.startsWith("mgmt:manager-change:")
            },
            objectivesMet = objectiveCount(":MET"),
            objectivesExceeded = objectiveCount(":EXCEEDED"),
            objectivesFailed = objectiveCount(":FAILED"),
            averageBoardConfidence = management.boards.values
                .map { it.confidence }
                .let { if (it.isEmpty()) 0.0 else it.average() },
            staffCostEur = -career.financeLedger
                .filter { it.type == FinanceEntryType.STAFF_WAGES }
                .sumOf { it.amountEur },
            weeklyStaffCostEur = management.staff.members.values
                .sumOf { it.weeklyWageEur },
            vacantClubs = management.managerMarket?.vacantClubs?.size ?: 0,
            pendingJobOffers =
                management.managerMarket?.pendingOffers?.size ?: 0,
            inboxMessages = management.inbox.messages.size,
            unreadMessages = management.inbox.messages.count { !it.read },
            userClubId = management.managerMarket?.userClubId?.value
                ?: career.currentClubId?.value,
        )
    }

    private fun developmentReport(
        initial: SeasonWorldState,
        final: SeasonWorldState,
    ): DevelopmentHarnessReport {
        val career = final.career
        val youth = career.development.academy.youth.values
        val generated = youth.filter {
            it.origin == YouthOrigin.GENERATED
        }
        fun ageBand(age: Int): String = when {
            age <= 18 -> "<=18"
            age <= 21 -> "19-21"
            age <= 24 -> "22-24"
            age <= 27 -> "25-27"
            age <= 30 -> "28-30"
            age <= 33 -> "31-33"
            else -> "34+"
        }
        val deltas = mutableMapOf<String, MutableList<Int>>()
        for ((playerId, before) in initial.career.players) {
            val after = career.players[playerId] ?: continue
            val age = initial.playerAges[playerId] ?: continue
            deltas.getOrPut(ageBand(age)) { mutableListOf() } +=
                after.currentOverall - before.currentOverall
        }
        val scoutLevelById = career.development.scouting.scouts
            .mapValues { it.value.level }
        val errorsByLevel = mutableMapOf<Int, MutableList<Double>>()
        val widthsByLevel = mutableMapOf<Int, MutableList<Double>>()
        for (report in career.development.scouting.reports) {
            val level = scoutLevelById[report.scoutId] ?: continue
            val truth = career.players[report.playerId]?.currentPotential
                ?: continue
            errorsByLevel.getOrPut(level) { mutableListOf() } +=
                kotlin.math.abs(report.estimatedPotential.midpoint - truth)
            widthsByLevel.getOrPut(level) { mutableListOf() } +=
                report.estimatedPotential.width.toDouble()
        }
        val trainingEntries = career.development.trainingReports
            .flatMap { it.entries }
        return DevelopmentHarnessReport(
            initialPlayers = initial.career.players.size,
            finalPlayers = career.players.size,
            finalContracted = career.players.values.count { it.clubId != null },
            finalFreeAgents = career.players.values.count { it.clubId == null },
            generatedYouth = generated.size,
            promotedYouth = youth.count { it.status == YouthStatus.PROMOTED },
            releasedYouth = youth.count { it.status == YouthStatus.RELEASED },
            activeYouth = youth.count {
                it.status == YouthStatus.ACADEMY || it.status == YouthStatus.LOANED
            },
            averageOverallChangeByAgeBand = deltas.entries
                .sortedBy { it.key }
                .associate { it.key to it.value.average() },
            generatedAverageOverall = generated
                .mapNotNull { career.players[it.playerId]?.currentOverall }
                .let { if (it.isEmpty()) 0.0 else it.average() },
            generatedAveragePotential = generated
                .mapNotNull { career.players[it.playerId]?.currentPotential }
                .let { if (it.isEmpty()) 0.0 else it.average() },
            generatedAverageEstimatedPotentialMidpoint = generated
                .map { (it.estimatedPotentialLow + it.estimatedPotentialHigh) / 2.0 }
                .let { if (it.isEmpty()) 0.0 else it.average() },
            generatedPotentialInsideRangePercent = generated
                .mapNotNull { state ->
                    career.players[state.playerId]?.let { player ->
                        player.currentPotential in
                            state.estimatedPotentialLow..state.estimatedPotentialHigh
                    }
                }
                .let { inside ->
                    if (inside.isEmpty()) {
                        0.0
                    } else {
                        inside.count { it } * 100.0 / inside.size
                    }
                },
            scoutReports = career.development.scouting.reports.size,
            knowledgeEntries = career.development.scouting.knowledge.size,
            scoutPotentialErrorByLevel = errorsByLevel.entries
                .sortedBy { it.key }
                .associate { it.key to it.value.average() },
            scoutRangeWidthByLevel = widthsByLevel.entries
                .sortedBy { it.key }
                .associate { it.key to it.value.average() },
            trainingReports = career.development.trainingReports.size,
            trainingEvolutions = trainingEntries.count {
                TrainingReportFlag.EVOLVED in it.flags
            },
            trainingDeclines = trainingEntries.count {
                TrainingReportFlag.DECLINED in it.flags
            },
            trainingInjuryRiskFlags = trainingEntries.count {
                TrainingReportFlag.INJURY_RISK in it.flags
            },
            academyCostsEur = -career.financeLedger
                .filter { it.type == FinanceEntryType.ACADEMY_COSTS }
                .sumOf { it.amountEur },
            scoutWagesEur = -career.financeLedger
                .filter { it.type == FinanceEntryType.SCOUT_WAGES }
                .sumOf { it.amountEur },
        )
    }

    private fun marketWindowReports(world: SeasonWorldState): List<MarketWindowReport> {
        val grouped = LinkedHashMap<String, MutableList<Long>>()
        for (record in world.career.market.history) {
            // Renovação não é movimentação de janela: jogador não troca
            // de clube. Contá-la inflava o portão de movimentações
            // quando a CPU passou a renovar contratos (medição errada,
            // faixa do portão inalterada).
            if (record.kind == NegotiationKind.RENEWAL) continue
            val date = GameDate.fromEpochDay(record.epochDay)
            val window = MarketEngine.windowAt(date) ?: "OUTSIDE"
            val key = "$window-${date.year}"
            grouped.getOrPut(key) { mutableListOf() } += record.feeEur
        }
        return grouped.entries
            .sortedBy { it.key }
            .map { (key, fees) ->
                MarketWindowReport(
                    windowKey = key,
                    movements = fees.size,
                    totalFeesEur = fees.sum(),
                )
            }
    }

    private fun strengthSnapshot(world: SeasonWorldState): StrengthSnapshot {
        val strengths = world.career.clubs.keys.mapNotNull { clubId ->
            val overalls = world.career.players.values
                .filter {
                    it.clubId == clubId &&
                        it.squadRole != SquadRole.YOUTH
                }
                .map { it.currentOverall }
                .sortedDescending()
            if (overalls.size < 11) {
                null
            } else {
                overalls.take(11).average()
            }
        }
        if (strengths.isEmpty()) {
            return StrengthSnapshot(world.currentDate, 0, 0.0, 0.0, 0.0, 0.0)
        }
        val total = strengths.sum()
        val topFive = strengths.sortedDescending().take(5).sum()
        return StrengthSnapshot(
            date = world.currentDate,
            clubsMeasured = strengths.size,
            averageTopXiOverall = strengths.average(),
            strongestTopXiOverall = strengths.max(),
            weakestTopXiOverall = strengths.min(),
            topFiveSharePercent = if (total == 0.0) 0.0 else topFive * 100.0 / total,
        )
    }

    private fun isOutOfWindow(match: ScheduledMatch): Boolean {
        val definition = CompetitionDefinitions.byId(match.competitionId) ?: return true
        return when (definition.calendarWindow) {
            CalendarWindow.AUGUST_TO_MAY ->
                match.date.month in 6..7

            CalendarWindow.JULY_TO_MAY_WINTER_BREAK ->
                match.date.month == 1 || match.date.month == 6

            CalendarWindow.JANUARY_TO_DECEMBER ->
                match.date.year != match.seasonYear

            CalendarWindow.EARLY_YEAR ->
                match.date.year != match.seasonYear || match.date.month > 4
        }
    }
}
