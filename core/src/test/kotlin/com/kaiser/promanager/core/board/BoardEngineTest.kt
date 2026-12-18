package com.kaiser.promanager.core.board

import com.kaiser.promanager.core.model.BoardConfidenceCause
import com.kaiser.promanager.core.model.BoardInterviewContext
import com.kaiser.promanager.core.model.BoardInterviewStatus
import com.kaiser.promanager.core.model.BoardObjective
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.BoardObjectiveMetric
import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.BoardPressureLevel
import com.kaiser.promanager.core.model.BoardPressureState
import com.kaiser.promanager.core.model.BoardState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.FinancialHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BoardEngineTest {

    private val club = ClubId(7L)
    private val league = CompetitionId(1L)
    private val estadual = CompetitionId(50L)

    // -------------------------------------------------------------- fixtures

    private fun strongContext(): BoardObjectiveContext = BoardObjectiveContext(
        clubId = club,
        seasonYear = 2027,
        createdEpochDay = 20000L,
        leagueCompetitionId = league,
        leagueSize = 20,
        ownStrength = 86,
        peerStrengths = (0 until 19).map { 62 + it },
        reputation = 92,
        leagueDeadlineEpochDay = 20300L,
        weeklyRevenueEur = 4_000_000L,
        currentCashEur = 10_000_000L,
        wageBillWeeklyEur = 2_000_000L,
        academyLevel = 5,
        youthSquadSize = 18,
        presetFamiliarity = 60,
    )

    private fun weakContext(): BoardObjectiveContext = BoardObjectiveContext(
        clubId = club,
        seasonYear = 2027,
        createdEpochDay = 20000L,
        leagueCompetitionId = league,
        leagueSize = 20,
        ownStrength = 58,
        peerStrengths = (0 until 19).map { 65 + it },
        reputation = 35,
        leagueDeadlineEpochDay = 20300L,
        weeklyRevenueEur = 400_000L,
        currentCashEur = -1_000_000L,
        wageBillWeeklyEur = 300_000L,
        academyLevel = 2,
        youthSquadSize = 8,
        presetFamiliarity = 40,
    )

    private fun firstAnswers(setup: BoardInterviewSetup): Map<String, String> =
        BoardEngine.interviewQuestions(setup).associate { it.id to it.options.first().id }

    private fun interviewSuccess(result: BoardInterviewResult): BoardInterviewResult.Success =
        when (result) {
            is BoardInterviewResult.Success -> result
            is BoardInterviewResult.Failure ->
                throw AssertionError("entrevista falhou: ${result.error.message}")
        }

    private fun evaluationSuccess(result: BoardEvaluationResult): BoardEvaluationResult.Success =
        when (result) {
            is BoardEvaluationResult.Success -> result
            is BoardEvaluationResult.Failure ->
                throw AssertionError("avaliação falhou: ${result.error.message}")
        }

    private fun assertIllegalArgument(block: () -> Unit) {
        try {
            block()
            fail("esperava IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // invariante cobrada
        }
    }

    private fun leagueObjective(objectives: List<BoardObjective>): BoardObjective =
        objectives.first { it.kind == BoardObjectiveKind.LEAGUE_POSITION }

    // ------------------------------------------------------------- objetivos

    @Test
    fun `objetivo de liga coerente para clube forte e clube fraco`() {
        val strong = leagueObjective(BoardEngine.generateObjectives(strongContext()))
        val weak = leagueObjective(BoardEngine.generateObjectives(weakContext()))

        // Forte briga pelo título; nunca recebe meta de permanência.
        assertEquals(1L, strong.stretchValue)
        assertTrue("meta do forte deveria ser top 3, foi ${strong.targetValue}", strong.targetValue <= 3L)
        // Fraco luta na parte de baixo; nunca recebe meta de título.
        assertTrue("meta do fraco deveria ser parte de baixo, foi ${weak.targetValue}", weak.targetValue >= 16L)
        assertTrue("superação do fraco não pode ser título", weak.stretchValue >= 12L)
        assertTrue(strong.weight >= weak.weight)

        // Posição esperada relativa aos pares.
        assertEquals(
            1,
            BoardEngine.expectedLeaguePosition(86, (0 until 19).map { 62 + it }, 92, 20),
        )
        assertEquals(
            20,
            BoardEngine.expectedLeaguePosition(58, (0 until 19).map { 65 + it }, 35, 20),
        )
    }


    @Test
    fun `jovens e identidade com meta gradual relativa a linha de base`() {
        // Réplica tools/replica_objetivos_jovens_identidade.py: meta fixa
        // de jovens polarizava (28/16/57) e identidade 65/75 era trivial
        // mantendo o preset (100% superado). Metas relativas à linha de
        // base do elenco e ao ponto de partida da familiaridade.
        fun objective(context: BoardObjectiveContext, kind: BoardObjectiveKind) =
            BoardEngine.generateObjectives(context).first { it.kind == kind }

        val comJovemTitular = objective(
            strongContext().copy(youthMinutesBaseline = 6000),
            BoardObjectiveKind.YOUTH_DEVELOPMENT,
        )
        assertEquals(6000L * 62 / 100 + 500L, comJovemTitular.targetValue)
        assertEquals(6000L * 108 / 100 + 750L, comJovemTitular.stretchValue)

        val semJovemDeNivel = objective(
            weakContext().copy(youthMinutesBaseline = 300),
            BoardObjectiveKind.YOUTH_DEVELOPMENT,
        )
        // Piso alcançável dando minutos de propósito, sem meta impossível.
        assertEquals(450L, semJovemDeNivel.targetValue)
        assertTrue(semJovemDeNivel.stretchValue > semJovemDeNivel.targetValue)

        val identidade = objective(strongContext(), BoardObjectiveKind.IDENTITY)
        assertEquals(82L, identidade.targetValue) // início 60 + 22, teto 82
        assertEquals(89L, identidade.stretchValue) // início 60 + 31, teto 89
        val identidadeNova = objective(weakContext(), BoardObjectiveKind.IDENTITY)
        assertEquals(62L, identidadeNova.targetValue) // início 40 + 22
        assertEquals(71L, identidadeNova.stretchValue)
    }

    @Test
    fun `geracao deterministica com financas jovens e identidade`() {
        val first = BoardEngine.generateObjectives(strongContext())
        val second = BoardEngine.generateObjectives(strongContext())
        assertEquals(first, second)

        val kinds = first.map { it.kind }.toSet()
        assertTrue(BoardObjectiveKind.FINANCE in kinds)
        assertTrue(BoardObjectiveKind.YOUTH_DEVELOPMENT in kinds)
        assertTrue(BoardObjectiveKind.IDENTITY in kinds)
        assertFalse(BoardObjectiveKind.PLAYOFF in kinds)
        assertFalse(BoardObjectiveKind.STATE_CHAMPIONSHIP in kinds)

        // Objetivo financeiro é sempre a razão folha/receita (réplica
        // sobre a base v1): saudável mantém a razão atual com folga de
        // 2,5 p.p. (supera: melhorar a razão); estourado reduz 2,5 p.p.
        // (supera: 5 p.p.), sem meta absoluta impossível nem meta de
        // reter o caixa que inclui o orçamento.
        val strongFinance = first.first { it.kind == BoardObjectiveKind.FINANCE }
        assertEquals(BoardObjectiveMetric.WAGE_TO_REVENUE_PERMILLE, strongFinance.metric)
        // Forte: folha 2 mi sobre receita 4 mi = 50%.
        assertEquals(525L, strongFinance.targetValue)
        assertEquals(500L, strongFinance.stretchValue)
        val weakFinance = BoardEngine.generateObjectives(weakContext())
            .first { it.kind == BoardObjectiveKind.FINANCE }
        assertEquals(BoardObjectiveMetric.WAGE_TO_REVENUE_PERMILLE, weakFinance.metric)
        // Fraco: folha 300 mil sobre receita 400 mil = 75%.
        assertEquals(725L, weakFinance.targetValue)
        assertEquals(700L, weakFinance.stretchValue)

        // Consequência declarada e auditável desde a assinatura.
        val leagueObj = leagueObjective(first)
        assertTrue(leagueObj.consequence.budgetDeltaEurOnExceeded > leagueObj.consequence.budgetDeltaEurOnMet)
        assertTrue(leagueObj.consequence.budgetDeltaEurOnMet > 0L)
        assertTrue(leagueObj.consequence.budgetDeltaEurOnFailed < 0L)
        assertTrue(leagueObj.consequence.patienceDeltaOnFailed < 0)
    }

    @Test
    fun `playoff e estadual so quando aplicavel e plausivel`() {
        val mlsLike = strongContext().copy(
            leagueSize = 30,
            ownStrength = 78,
            peerStrengths = (0 until 29).map { 60 + (it % 15) },
            hasPlayoffs = true,
            playoffPlaces = 16,
            playoffDeadlineEpochDay = 20330L,
            stateChampionship = BoardStateChampionshipContext(
                competitionId = estadual,
                participantCount = 6,
                ownStrength = 80,
                peerStrengths = listOf(78, 75, 72, 70, 65),
                deadlineEpochDay = 20120L,
            ),
        )
        val objectives = BoardEngine.generateObjectives(mlsLike)
        val playoff = objectives.first { it.kind == BoardObjectiveKind.PLAYOFF }
        assertTrue(playoff.targetValue in 1L..2L)
        val state = objectives.first { it.kind == BoardObjectiveKind.STATE_CHAMPIONSHIP }
        assertEquals(estadual, state.competitionId)
        assertTrue(state.deadlineEpochDay < mlsLike.leagueDeadlineEpochDay)

        // Fraco longe das vagas: cobrar playoff seria contrato incoerente.
        val weakPlayoff = BoardEngine.generateObjectives(
            weakContext().copy(hasPlayoffs = true, playoffPlaces = 4),
        )
        assertFalse(weakPlayoff.any { it.kind == BoardObjectiveKind.PLAYOFF })
    }

    // ------------------------------------------------------------ entrevista

    @Test
    fun `entrevista muda estado deterministicamente com resumo de efeitos`() {
        val state = BoardEngine.initialState(club, 2027, reputation = 70)
        val setup = BoardInterviewSetup(clubName = "Clube Exemplo", weeklyRevenueEur = 1_000_000L)
        assertEquals(10, BoardEngine.interviewQuestions(setup).size)

        val answers = firstAnswers(setup)
        val first = interviewSuccess(BoardEngine.answerInterview(state, setup, answers, 20000L))
        val second = interviewSuccess(BoardEngine.answerInterview(state, setup, answers, 20000L))
        assertEquals(first, second)

        assertEquals(BoardInterviewStatus.COMPLETED, first.state.interview.status)
        assertEquals(10, first.summary.details.size)
        assertEquals(first.state.confidence, first.summary.confidenceAfter)
        assertEquals(
            first.state.confidence - state.confidence,
            first.summary.totalEffects.confidenceDelta,
        )
        // Orçamento em euros = semanas de receita somadas das opções.
        val weeks = first.summary.details.sumOf { it.effects.budgetDeltaWeeksOfRevenue }
        assertEquals(weeks.toLong() * 1_000_000L, first.summary.totalEffects.budgetDeltaEur)
        // Confiança mudou por evento com causa registrada.
        assertEquals(1, first.state.confidenceHistory.size)
        val event = first.state.confidenceHistory.single()
        assertEquals(BoardConfidenceCause.INTERVIEW, event.cause)
        assertEquals(state.confidence, event.confidenceBefore)
        assertEquals(first.state.confidence, event.confidenceAfter)
        assertNull(first.summary.stateObjective)
    }

    @Test
    fun `entrevista invalida nao muta e nao repete`() {
        val state = BoardEngine.initialState(club, 2027, reputation = 70)
        val setup = BoardInterviewSetup(clubName = "Clube Exemplo", weeklyRevenueEur = 1_000_000L)
        val answers = firstAnswers(setup)

        val missing = BoardEngine.answerInterview(state, setup, answers - "ambition", 20000L)
        assertTrue(missing is BoardInterviewResult.Failure)
        assertTrue((missing as BoardInterviewResult.Failure).error is BoardError.MissingAnswer)

        val unknownOption = BoardEngine.answerInterview(
            state, setup, answers + ("ambition" to "nao_existe"), 20000L,
        )
        assertTrue(unknownOption is BoardInterviewResult.Failure)
        assertTrue((unknownOption as BoardInterviewResult.Failure).error is BoardError.UnknownOption)

        // Depois dos erros, a entrevista continua pendente e respondível.
        val success = interviewSuccess(BoardEngine.answerInterview(state, setup, answers, 20000L))
        val repeat = BoardEngine.answerInterview(success.state, setup, answers, 20001L)
        assertTrue(repeat is BoardInterviewResult.Failure)
        assertTrue(
            (repeat as BoardInterviewResult.Failure).error is BoardError.InterviewAlreadyCompleted,
        )
        assertEquals(success.state.confidence, success.summary.confidenceAfter)
    }

    @Test
    fun `variacao brasileira apresenta estadual e gera objetivo coerente`() {
        val participants = listOf("Clube Exemplo", "Rival A", "Rival B", "Rival C", "Rival D", "Rival E")
        val setup = BoardInterviewSetup(
            clubName = "Clube Exemplo",
            weeklyRevenueEur = 2_000_000L,
            stateChampionship = BoardStateChampionshipInterview(
                competitionId = estadual,
                competitionName = "Campeonato Estadual Exemplo",
                participantNames = participants,
                deadlineEpochDay = 20120L,
            ),
        )
        val questions = BoardEngine.interviewQuestions(setup)
        assertEquals(11, questions.size)
        val stateQuestion = questions.first { it.id == "state_championship" }
        assertTrue(stateQuestion.prompt.contains("Campeonato Estadual Exemplo"))
        assertTrue(stateQuestion.prompt.contains("Rival A"))

        val state = BoardEngine.initialState(
            club, 2027, reputation = 80, stateCompetitionId = estadual,
        )
        val answers = firstAnswers(setup) + ("state_championship" to "state_champion")
        val success = interviewSuccess(BoardEngine.answerInterview(state, setup, answers, 20000L))
        val objective = success.summary.stateObjective
        assertNotNull(objective)
        assertEquals(BoardObjectiveKind.STATE_CHAMPIONSHIP, objective!!.kind)
        assertEquals(1L, objective.targetValue)
        assertEquals(20120L, objective.deadlineEpochDay)
        assertTrue(success.state.objectives.any { it.id == objective.id })

        // Promessa modesta substitui o objetivo estadual genérico em curso,
        // sem duplicar.
        val board = BoardEngine.createBoard(
            strongContext().copy(
                stateChampionship = BoardStateChampionshipContext(
                    competitionId = estadual,
                    participantCount = 6,
                    ownStrength = 80,
                    peerStrengths = listOf(78, 75, 72, 70, 65),
                    deadlineEpochDay = 20120L,
                ),
            ),
        )
        val modest = firstAnswers(setup) + ("state_championship" to "state_preparation")
        val replaced = interviewSuccess(BoardEngine.answerInterview(board, setup, modest, 20000L))
        val stateObjectives = replaced.state.objectives
            .filter { it.kind == BoardObjectiveKind.STATE_CHAMPIONSHIP }
        assertEquals(1, stateObjectives.size)
        assertEquals(6L, stateObjectives.single().targetValue)
    }

    @Test
    fun `entrevista de contratacao reutiliza o mesmo modelo`() {
        val state = BoardEngine.initialState(
            club, 2028, reputation = 65,
            interviewContext = BoardInterviewContext.HIRING,
        )
        val hiringSetup = BoardInterviewSetup(
            context = BoardInterviewContext.HIRING,
            clubName = "Novo Clube",
            weeklyRevenueEur = 500_000L,
        )
        val success = interviewSuccess(
            BoardEngine.answerInterview(state, hiringSetup, firstAnswers(hiringSetup), 20400L),
        )
        assertEquals(BoardInterviewContext.HIRING, success.state.interview.context)
        assertEquals(BoardInterviewStatus.COMPLETED, success.state.interview.status)

        // Contexto divergente é erro tipado, sem mutar.
        val wrongSetup = hiringSetup.copy(context = BoardInterviewContext.INITIAL)
        val mismatch = BoardEngine.answerInterview(state, wrongSetup, firstAnswers(wrongSetup), 20400L)
        assertTrue(mismatch is BoardInterviewResult.Failure)
        assertTrue(
            (mismatch as BoardInterviewResult.Failure).error is BoardError.InterviewContextMismatch,
        )
    }

    // ------------------------------------------------------------- avaliação

    @Test
    fun `confianca so muda com evento e avaliacao sem sinal nao muda`() {
        val state = BoardEngine.initialState(club, 2027, reputation = 50)
        val quiet = evaluationSuccess(
            BoardEngine.evaluate(
                state,
                BoardEvaluationInput(evaluationKey = "eval-quiet", epochDay = 20030L),
            ),
        )
        assertEquals(state.confidence, quiet.state.confidence)
        assertTrue(quiet.report.eventsAdded.isEmpty())
        assertTrue(quiet.state.confidenceHistory.isEmpty())
        assertEquals(listOf("eval-quiet"), quiet.state.processedEvaluationKeys)

        val good = evaluationSuccess(
            BoardEngine.evaluate(
                quiet.state,
                BoardEvaluationInput(
                    evaluationKey = "eval-good",
                    epochDay = 20060L,
                    results = BoardResultsSnapshot(
                        matchesPlayed = 10,
                        points = 25,
                        expectedPointsMilli = 15000,
                    ),
                ),
            ),
        )
        assertTrue(good.state.confidence > quiet.state.confidence)
        val event = good.report.eventsAdded.single { it.cause == BoardConfidenceCause.MATCH_RESULTS }
        assertEquals(quiet.state.confidence, event.confidenceBefore)
        assertEquals(good.state.confidence, event.confidenceAfter)
        assertEquals("eval-good", event.sourceKey)
    }

    @Test
    fun `paciencia amortece queda de confianca por resultados ruins`() {
        val base = BoardEngine.initialState(club, 2027, reputation = 50)
        val badResults = BoardResultsSnapshot(matchesPlayed = 10, points = 5, expectedPointsMilli = 15000)
        val patient = evaluationSuccess(
            BoardEngine.evaluate(
                base.copy(patience = 90),
                BoardEvaluationInput("eval-bad-patient", 20030L, results = badResults),
            ),
        )
        val impatient = evaluationSuccess(
            BoardEngine.evaluate(
                base.copy(patience = 10),
                BoardEvaluationInput("eval-bad-impatient", 20030L, results = badResults),
            ),
        )
        assertTrue(patient.state.confidence > impatient.state.confidence)
        assertTrue(patient.state.confidence < base.confidence)
    }

    @Test
    fun `avaliacao idempotente nao dobra efeito nem resolucao`() {
        val board = BoardEngine.createBoard(strongContext())
        val leagueObj = leagueObjective(board.objectives)
        val input = BoardEvaluationInput(
            evaluationKey = "eval-season-end",
            epochDay = 20300L,
            kind = BoardEvaluationKind.SEASON_END,
            objectiveValues = mapOf(leagueObj.id to 2L),
        )
        val first = evaluationSuccess(BoardEngine.evaluate(board, input))
        assertFalse(first.report.alreadyProcessed)
        assertEquals(1, first.report.resolvedObjectives.size)
        assertEquals(1, first.report.effects.size)

        val second = evaluationSuccess(BoardEngine.evaluate(first.state, input))
        assertTrue(second.report.alreadyProcessed)
        assertEquals(first.state, second.state)
        assertTrue(second.report.effects.isEmpty())
        assertTrue(second.report.resolvedObjectives.isEmpty())
    }

    @Test
    fun `consequencia gradual em sequencia ate demissao recomendada`() {
        var state = BoardEngine.initialState(club, 2027, reputation = 50)
            .copy(confidence = 10, patience = 10)
        val terrible = BoardResultsSnapshot(matchesPlayed = 10, points = 0, expectedPointsMilli = 20000)
        val levels = mutableListOf<BoardPressureLevel>()
        var ultimatumDeadline: Long? = null
        var restrictionBudgetDelta = 0L
        var dismissal = false
        for (index in 0 until 4) {
            val result = evaluationSuccess(
                BoardEngine.evaluate(
                    state,
                    BoardEvaluationInput(
                        evaluationKey = "eval-crisis-$index",
                        epochDay = 20000L + index * 30L,
                        results = terrible,
                        transferBudgetEur = 8_000_000L,
                    ),
                ),
            )
            state = result.state
            levels += result.report.pressureAfter
            if (result.report.pressureAfter == BoardPressureLevel.ULTIMATUM) {
                ultimatumDeadline = state.pressure.ultimatumDeadlineEpochDay
                assertNotNull(state.pressure.ultimatumMinConfidence)
            }
            result.report.effects
                .firstOrNull { it.ledgerKey.endsWith("pressure-restriction") }
                ?.let { restrictionBudgetDelta = it.budgetDeltaEur }
            dismissal = result.report.dismissalRecommended
        }
        // Um degrau por avaliação, nunca salto direto para demissão.
        assertEquals(
            listOf(
                BoardPressureLevel.WARNING,
                BoardPressureLevel.ULTIMATUM,
                BoardPressureLevel.RESTRICTED_AUTONOMY,
                BoardPressureLevel.DISMISSAL_RECOMMENDED,
            ),
            levels,
        )
        assertEquals(20030L + BoardEngine.ULTIMATUM_DAYS, ultimatumDeadline)
        assertEquals(-2_000_000L, restrictionBudgetDelta)
        assertEquals(BoardEngine.RESTRICTION_BUDGET_CUT_PERCENT, state.pressure.budgetRestrictionPercent)
        assertTrue(dismissal)
        // Cada escalada ficou registrada com causa.
        assertEquals(
            4,
            state.confidenceHistory.count { it.cause == BoardConfidenceCause.PRESSURE_ESCALATION },
        )
    }

    @Test
    fun `pressao alivia um degrau quando confianca recupera`() {
        // Recalibração registrada (tools/replica_diretoria.py): limiar de
        // aviso 64 - paciência/4 = 52 com paciência 50, e o alívio exige
        // limiar + 8 = 60 após a memória (-1 a partir de 62). Com 60 a
        // memória derrubava para 59 e a histerese segurava o aviso.
        val state = BoardEngine.initialState(club, 2027, reputation = 50).copy(
            confidence = 62,
            patience = 50,
            pressure = BoardPressureState(
                level = BoardPressureLevel.WARNING,
                sinceEpochDay = 19900L,
                reason = "Aviso anterior.",
            ),
        )
        val result = evaluationSuccess(
            BoardEngine.evaluate(
                state,
                BoardEvaluationInput(evaluationKey = "eval-recovery", epochDay = 20030L),
            ),
        )
        assertEquals(BoardPressureLevel.STABLE, result.report.pressureAfter)
        assertTrue(
            result.report.eventsAdded.any { it.cause == BoardConfidenceCause.PRESSURE_RELIEF },
        )
    }

    @Test
    fun `objetivo cumprido superado e falhado geram efeitos auditaveis opostos`() {
        val board = BoardEngine.createBoard(strongContext())
        val leagueObj = leagueObjective(board.objectives)

        fun seasonEnd(value: Long, key: String): BoardEvaluationResult.Success =
            evaluationSuccess(
                BoardEngine.evaluate(
                    board,
                    BoardEvaluationInput(
                        evaluationKey = key,
                        epochDay = 20300L,
                        kind = BoardEvaluationKind.SEASON_END,
                        objectiveValues = mapOf(leagueObj.id to value),
                    ),
                ),
            )

        val met = seasonEnd(leagueObj.targetValue, "eval-met")
        val exceeded = seasonEnd(1L, "eval-exceeded")
        val failed = seasonEnd(12L, "eval-failed")

        assertEquals(BoardObjectiveStatus.MET, met.report.resolvedObjectives.single().status)
        assertEquals(BoardObjectiveStatus.EXCEEDED, exceeded.report.resolvedObjectives.single().status)
        assertEquals(BoardObjectiveStatus.FAILED, failed.report.resolvedObjectives.single().status)

        val metEffect = met.report.effects.single()
        val exceededEffect = exceeded.report.effects.single()
        val failedEffect = failed.report.effects.single()
        assertTrue(metEffect.budgetDeltaEur > 0L)
        assertTrue(exceededEffect.budgetDeltaEur > metEffect.budgetDeltaEur)
        assertTrue(failedEffect.budgetDeltaEur < 0L)
        assertTrue(metEffect.patienceDelta > 0)
        assertTrue(failedEffect.patienceDelta < 0)
        assertTrue(metEffect.reputationDelta > 0)
        assertTrue(failedEffect.reputationDelta < 0)
        assertTrue(met.state.confidence > board.confidence)
        assertTrue(failed.state.confidence < board.confidence)
        assertTrue(metEffect.ledgerKey.contains("MET"))
        assertTrue(failedEffect.ledgerKey.contains("FAILED"))
        // Objetivos sem valor apurado ficam listados, não resolvidos no escuro.
        assertTrue(met.report.unresolvedObjectiveIds.isNotEmpty())
        assertFalse(met.report.unresolvedObjectiveIds.contains(leagueObj.id))
    }

    @Test
    fun `objetivo estadual resolve no prazo em avaliacao periodica`() {
        val board = BoardEngine.createBoard(
            strongContext().copy(
                stateChampionship = BoardStateChampionshipContext(
                    competitionId = estadual,
                    participantCount = 6,
                    ownStrength = 80,
                    peerStrengths = listOf(78, 75, 72, 70, 65),
                    deadlineEpochDay = 20120L,
                ),
            ),
        )
        val stateObj = board.objectives.first { it.kind == BoardObjectiveKind.STATE_CHAMPIONSHIP }
        val leagueObj = leagueObjective(board.objectives)
        val result = evaluationSuccess(
            BoardEngine.evaluate(
                board,
                BoardEvaluationInput(
                    evaluationKey = "eval-after-estadual",
                    epochDay = 20125L,
                    objectiveValues = mapOf(stateObj.id to 1L, leagueObj.id to 5L),
                ),
            ),
        )
        // Estadual vencido resolve; liga ainda em curso não resolve cedo.
        assertEquals(listOf(stateObj.id), result.report.resolvedObjectives.map { it.id })
        assertEquals(
            BoardObjectiveStatus.IN_PROGRESS,
            result.state.objective(leagueObj.id)!!.status,
        )
    }

    @Test
    fun `financas e clima movem confianca com causa registrada`() {
        val state = BoardEngine.initialState(club, 2027, reputation = 50)
            .copy(lastFinancialHealth = FinancialHealth.HEALTHY)
        val result = evaluationSuccess(
            BoardEngine.evaluate(
                state,
                BoardEvaluationInput(
                    evaluationKey = "eval-finances",
                    epochDay = 20030L,
                    financialHealth = FinancialHealth.CRISIS,
                    squadMorale = 25,
                    fanSupportSignal = 20,
                ),
            ),
        )
        assertTrue(result.state.confidence < state.confidence)
        assertTrue(result.state.fanSupport < state.fanSupport)
        val causes = result.report.eventsAdded.map { it.cause }
        assertTrue(BoardConfidenceCause.FINANCES in causes)
        assertTrue(BoardConfidenceCause.MORALE_FANS in causes)
        assertEquals(FinancialHealth.CRISIS, result.state.lastFinancialHealth)

        // Mesma saúde na avaliação seguinte: sem transição, sem evento financeiro.
        val again = evaluationSuccess(
            BoardEngine.evaluate(
                result.state,
                BoardEvaluationInput(
                    evaluationKey = "eval-finances-2",
                    epochDay = 20060L,
                    financialHealth = FinancialHealth.CRISIS,
                ),
            ),
        )
        assertFalse(again.report.eventsAdded.any { it.cause == BoardConfidenceCause.FINANCES })
    }

    @Test
    fun `comando invalido de avaliacao nao muta`() {
        val board = BoardEngine.createBoard(strongContext())
        val leagueObj = leagueObjective(board.objectives)

        val unknown = BoardEngine.evaluate(
            board,
            BoardEvaluationInput(
                evaluationKey = "eval-unknown",
                epochDay = 20030L,
                objectiveValues = mapOf("board-obj:inexistente" to 1L),
            ),
        )
        assertTrue(unknown is BoardEvaluationResult.Failure)
        assertTrue((unknown as BoardEvaluationResult.Failure).error is BoardError.UnknownObjective)

        val invalidValue = BoardEngine.evaluate(
            board,
            BoardEvaluationInput(
                evaluationKey = "eval-invalid-value",
                epochDay = 20030L,
                objectiveValues = mapOf(leagueObj.id to 0L),
            ),
        )
        assertTrue(invalidValue is BoardEvaluationResult.Failure)
        assertTrue(
            (invalidValue as BoardEvaluationResult.Failure).error is BoardError.InvalidObjectiveValue,
        )

        val ok = evaluationSuccess(
            BoardEngine.evaluate(
                board,
                BoardEvaluationInput(evaluationKey = "eval-ok", epochDay = 20030L),
            ),
        )
        val regression = BoardEngine.evaluate(
            ok.state,
            BoardEvaluationInput(evaluationKey = "eval-past", epochDay = 20000L),
        )
        assertTrue(regression is BoardEvaluationResult.Failure)
        assertTrue(
            (regression as BoardEvaluationResult.Failure).error is BoardError.InvalidEvaluationDate,
        )
        // Estado original segue íntegro e avaliável.
        assertTrue(board.processedEvaluationKeys.isEmpty())
        assertEquals(BoardObjectiveStatus.IN_PROGRESS, board.objective(leagueObj.id)!!.status)
    }

    @Test
    fun `entrevista neutra nao protege mais que uma temporada`() {
        // Réplica: entrevista neutra (2ª opção) somava +9 de confiança e
        // +29 de paciência; com a escala registrada, +4/+14.
        val state = BoardEngine.initialState(club, 2027, reputation = 50)
        val setup = BoardInterviewSetup(clubName = "Clube Exemplo", weeklyRevenueEur = 1_000_000L)
        val neutral = BoardEngine.interviewQuestions(setup)
            .associate { it.id to it.options[1].id }
        val success = interviewSuccess(
            BoardEngine.answerInterview(state, setup, neutral, 20000L),
        )
        assertEquals(state.confidence + 4, success.state.confidence)
        assertEquals(state.patience + 14, success.state.patience)
    }

    @Test
    fun `demissao e alcancavel mesmo com diretoria paciente`() {
        // Réplica: paciência alta tornava a demissão impossível no limiar
        // antigo. Confiança no piso tem que ao menos entrar em aviso e
        // escalar um degrau por avaliação.
        var state = BoardEngine.initialState(club, 2027, reputation = 50)
            .copy(confidence = 0, patience = 90)
        val terrible = BoardResultsSnapshot(matchesPlayed = 10, points = 0, expectedPointsMilli = 20000)
        val levels = mutableListOf<BoardPressureLevel>()
        for (index in 0 until 4) {
            val result = evaluationSuccess(
                BoardEngine.evaluate(
                    state,
                    BoardEvaluationInput(
                        evaluationKey = "eval-patient-crisis-$index",
                        epochDay = 20000L + index * 30L,
                        results = terrible,
                    ),
                ),
            )
            state = result.state
            levels += result.report.pressureAfter
        }
        assertEquals(BoardPressureLevel.WARNING, levels.first())
        assertEquals(BoardPressureLevel.DISMISSAL_RECOMMENDED, levels.last())
    }

    @Test
    fun `invariantes do estado sao cobradas`() {
        assertIllegalArgument {
            BoardState(clubId = club, confidence = 101, seasonYear = 2027)
        }
        assertIllegalArgument {
            BoardObjective(
                id = "obj-invalido",
                kind = BoardObjectiveKind.LEAGUE_POSITION,
                metric = BoardObjectiveMetric.LEAGUE_POSITION,
                title = "Meta invertida",
                targetValue = 4L,
                stretchValue = 8L,
                weight = 40,
                seasonYear = 2027,
                createdEpochDay = 20000L,
                deadlineEpochDay = 20300L,
            )
        }
        assertIllegalArgument {
            BoardPressureState(level = BoardPressureLevel.ULTIMATUM)
        }
    }
}
