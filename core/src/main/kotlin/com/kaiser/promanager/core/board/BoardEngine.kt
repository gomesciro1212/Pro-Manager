package com.kaiser.promanager.core.board

import com.kaiser.promanager.core.model.BoardConfidenceCause
import com.kaiser.promanager.core.model.BoardConfidenceEvent
import com.kaiser.promanager.core.model.BoardEffects
import com.kaiser.promanager.core.model.BoardInterviewAnswer
import com.kaiser.promanager.core.model.BoardInterviewContext
import com.kaiser.promanager.core.model.BoardInterviewEffects
import com.kaiser.promanager.core.model.BoardInterviewOption
import com.kaiser.promanager.core.model.BoardInterviewQuestion
import com.kaiser.promanager.core.model.BoardInterviewState
import com.kaiser.promanager.core.model.BoardInterviewStatus
import com.kaiser.promanager.core.model.BoardInterviewTopic
import com.kaiser.promanager.core.model.BoardObjective
import com.kaiser.promanager.core.model.BoardObjectiveConsequence
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.BoardObjectiveMetric
import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.BoardPressureLevel
import com.kaiser.promanager.core.model.BoardPressureState
import com.kaiser.promanager.core.model.BoardState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.FinancialHealth
import com.kaiser.promanager.core.text.PtBrFormat
import kotlin.math.max
import kotlin.math.min

/**
 * Motor da diretoria/presidente: objetivos-contrato, entrevista e avaliações.
 *
 * Regras centrais (documento-mestre 3.1/3.3, skill de sistemas):
 * - Objetivo é contrato coerente com força do elenco e reputação, relativo
 *   aos pares da liga: clube forte não recebe meta de permanência, clube
 *   fraco não recebe meta de título.
 * - Confiança só muda por evento com causa registrada
 *   ([BoardConfidenceEvent]); nunca salto sem evento.
 * - Consequência é gradual: aviso → ultimato com prazo/meta → restrição de
 *   orçamento/autonomia → demissão recomendada, um degrau por avaliação.
 *   Quem executa demissão/orçamento/moral/reputação é o coordenador, a
 *   partir dos [BoardEffects] estruturados devolvidos aqui — o motor não
 *   mexe em finanças direto.
 * - Tudo determinístico e puro: sem Android, sem `kotlin.random`, datas em
 *   epochDay, dinheiro em euros. Comando inválido devolve erro tipado e
 *   não muta nada; avaliação repetida pela mesma chave é no-op auditado.
 */

/** Por que um comando da diretoria foi rejeitado. Erro tipado, nunca exceção. */
sealed interface BoardError {
    val message: String

    /** Entrevista já respondida: uma vez só por clube/contratação. */
    class InterviewAlreadyCompleted : BoardError {
        override val message: String get() = "A entrevista com o presidente já foi respondida."
    }

    data class InterviewContextMismatch(
        val expected: BoardInterviewContext,
        val actual: BoardInterviewContext,
    ) : BoardError {
        override val message: String
            get() = "Contexto de entrevista divergente: estado é $expected, comando é $actual."
    }

    /** Variação brasileira do comando não bate com a do estado. */
    data class StateChampionshipMismatch(
        val expectedCompetitionId: CompetitionId?,
        val actualCompetitionId: CompetitionId?,
    ) : BoardError {
        override val message: String
            get() = "Estadual da entrevista divergente: estado=${expectedCompetitionId?.value}, " +
                "comando=${actualCompetitionId?.value}."
    }

    data class UnknownQuestion(val questionId: String) : BoardError {
        override val message: String get() = "Pergunta desconhecida na entrevista: $questionId."
    }

    data class MissingAnswer(val questionId: String) : BoardError {
        override val message: String get() = "Falta responder à pergunta: $questionId."
    }

    data class UnknownOption(val questionId: String, val optionId: String) : BoardError {
        override val message: String get() = "Opção desconhecida '$optionId' na pergunta $questionId."
    }

    data class InvalidEvaluationDate(val detail: String) : BoardError {
        override val message: String get() = detail
    }

    data class UnknownObjective(val objectiveId: String) : BoardError {
        override val message: String get() = "Objetivo desconhecido nesta diretoria: $objectiveId."
    }

    data class InvalidObjectiveValue(val objectiveId: String, val value: Long) : BoardError {
        override val message: String get() = "Valor inválido $value para o objetivo $objectiveId."
    }
}

/** Contexto do estadual para gerar o objetivo estadual genérico. */
data class BoardStateChampionshipContext(
    val competitionId: CompetitionId,
    /** Número de participantes do estadual (ex.: 6). */
    val participantCount: Int,
    /** Força do próprio elenco (overall médio do melhor XI), 1..99. */
    val ownStrength: Int,
    /** Forças dos demais participantes, mesma escala. */
    val peerStrengths: List<Int> = emptyList(),
    val deadlineEpochDay: Long,
) {
    init {
        require(participantCount >= 2) { "BoardStateChampionshipContext.participantCount deve ser >= 2" }
        require(ownStrength in 1..99) { "BoardStateChampionshipContext.ownStrength fora de 1..99" }
        require(peerStrengths.all { it in 1..99 }) { "BoardStateChampionshipContext.peerStrengths fora de 1..99" }
    }
}

/**
 * Entradas explícitas da geração de objetivos, para o coordenador ligar a
 * partir do mundo real (força do melhor XI, pares da liga, reputação,
 * finanças, academia, preset). Função pura: mesmas entradas, mesmos
 * objetivos.
 */
data class BoardObjectiveContext(
    val clubId: ClubId,
    val seasonYear: Int,
    val createdEpochDay: Long,
    val leagueCompetitionId: CompetitionId,
    /** Número de clubes da liga (ex.: 20, 24, 30). */
    val leagueSize: Int,
    /** Força do próprio elenco (overall médio do melhor XI), 1..99. */
    val ownStrength: Int,
    /** Forças dos demais clubes da liga, mesma escala. */
    val peerStrengths: List<Int> = emptyList(),
    /** Reputação estrutural do clube ([com.kaiser.promanager.core.model.ClubBase.reputation]), 1..100. */
    val reputation: Int,
    val leagueDeadlineEpochDay: Long,
    /** A liga tem playoffs cobráveis (MLS, Championship, estadual)? */
    val hasPlayoffs: Boolean = false,
    /** Vagas de playoff a partir do topo da tabela (aproximação do formato). */
    val playoffPlaces: Int = 0,
    val playoffDeadlineEpochDay: Long? = null,
    /** Estadual do clube brasileiro, quando aplicável. */
    val stateChampionship: BoardStateChampionshipContext? = null,
    /** Receita semanal de referência, para escalar consequências em euros. */
    val weeklyRevenueEur: Long = 0L,
    val currentCashEur: Long = 0L,
    val wageBillWeeklyEur: Long = 0L,
    /** Nível da academia, 1..5. */
    val academyLevel: Int = 3,
    /** Jovens acompanhados no sub-20/base. */
    val youthSquadSize: Int = 0,
    /** Familiaridade atual do elenco com o preset vigente, 0..100. */
    val presetFamiliarity: Int = 50,
    /**
     * Minutos esperados de jovens (≤21) na temporada pela alocação do
     * elenco atual; 0 = sem linha de base (meta antiga por academia).
     */
    val youthMinutesBaseline: Int = 0,
) {
    init {
        require(seasonYear in 2000..2100) { "BoardObjectiveContext.seasonYear fora de 2000..2100" }
        require(leagueSize >= 2) { "BoardObjectiveContext.leagueSize deve ser >= 2" }
        require(ownStrength in 1..99) { "BoardObjectiveContext.ownStrength fora de 1..99" }
        require(peerStrengths.all { it in 1..99 }) { "BoardObjectiveContext.peerStrengths fora de 1..99" }
        require(reputation in 1..100) { "BoardObjectiveContext.reputation fora de 1..100" }
        require(weeklyRevenueEur >= 0L) { "BoardObjectiveContext.weeklyRevenueEur negativo" }
        require(wageBillWeeklyEur >= 0L) { "BoardObjectiveContext.wageBillWeeklyEur negativo" }
        require(academyLevel in 1..5) { "BoardObjectiveContext.academyLevel fora de 1..5" }
        require(youthSquadSize >= 0) { "BoardObjectiveContext.youthSquadSize negativo" }
        require(presetFamiliarity in 0..100) { "BoardObjectiveContext.presetFamiliarity fora de 0..100" }
        require(youthMinutesBaseline >= 0) { "BoardObjectiveContext.youthMinutesBaseline negativo" }
        require(!hasPlayoffs || playoffPlaces >= 1) {
            "BoardObjectiveContext: playoffs sem vagas informadas"
        }
    }
}

/** Estadual apresentado pelo presidente na entrevista (variação brasileira). */
data class BoardStateChampionshipInterview(
    val competitionId: CompetitionId,
    /** Nome legível do estadual (ex.: "Campeonato Paulista"). */
    val competitionName: String,
    /** Clubes participantes, incluindo o próprio clube. */
    val participantNames: List<String>,
    val deadlineEpochDay: Long,
) {
    init {
        require(competitionName.isNotBlank()) { "BoardStateChampionshipInterview.competitionName vazio" }
        require(participantNames.size >= 2) {
            "BoardStateChampionshipInterview precisa de ao menos 2 participantes"
        }
        require(participantNames.all { it.isNotBlank() }) {
            "BoardStateChampionshipInterview.participantNames com nome vazio"
        }
    }
}

/**
 * Preparação da entrevista: mesmo modelo para a inicial e para a de
 * contratação ([BoardInterviewContext.HIRING]), mudando só o contexto.
 */
data class BoardInterviewSetup(
    val context: BoardInterviewContext = BoardInterviewContext.INITIAL,
    val clubName: String,
    val presidentName: String = "",
    /** Receita semanal de referência: converte efeito de orçamento em euros. */
    val weeklyRevenueEur: Long = 0L,
    /** Presente só para clube brasileiro: pergunta extra do estadual. */
    val stateChampionship: BoardStateChampionshipInterview? = null,
) {
    init {
        require(clubName.isNotBlank()) { "BoardInterviewSetup.clubName vazio" }
        require(weeklyRevenueEur >= 0L) { "BoardInterviewSetup.weeklyRevenueEur negativo" }
    }
}

/** Detalhe auditável de uma resposta da entrevista. */
data class BoardInterviewAnswerDetail(
    val questionId: String,
    val optionId: String,
    val effects: BoardInterviewEffects,
)

/** Resumo de efeitos da entrevista respondida, para UI e coordenador. */
data class BoardInterviewSummary(
    val details: List<BoardInterviewAnswerDetail>,
    /**
     * Efeitos totais: confiança/paciência/ambição/torcida já aplicados no
     * estado (deltas reais pós-clamp); orçamento em euros e moral são para
     * o coordenador aplicar nas finanças/vestiário.
     */
    val totalEffects: BoardEffects,
    val confidenceAfter: Int,
    val patienceAfter: Int,
    val ambitionAfter: Int,
    val fanSupportAfter: Int,
    /** Objetivo estadual criado/substituído pela promessa, se houve. */
    val stateObjective: BoardObjective? = null,
)

/** Resultado do comando de responder à entrevista. */
sealed interface BoardInterviewResult {
    data class Success(
        val state: BoardState,
        val summary: BoardInterviewSummary,
    ) : BoardInterviewResult

    data class Failure(val error: BoardError) : BoardInterviewResult
}

/** Tipo de avaliação da diretoria. */
enum class BoardEvaluationKind {
    /** Avaliação periódica (ex.: mensal): resultados, finanças, humor, prazos vencidos. */
    PERIODIC,

    /** Avaliação de fim de temporada: resolve os objetivos com valor apurado. */
    SEASON_END,
}

/** Resultados recentes contra o esperado pela força do elenco. */
data class BoardResultsSnapshot(
    val matchesPlayed: Int,
    val points: Int,
    /** Pontos esperados no período, em milésimos (12500 = 12,5 pontos). */
    val expectedPointsMilli: Int,
) {
    init {
        require(matchesPlayed >= 0) { "BoardResultsSnapshot.matchesPlayed negativo" }
        require(points >= 0) { "BoardResultsSnapshot.points negativo" }
        require(expectedPointsMilli >= 0) { "BoardResultsSnapshot.expectedPointsMilli negativo" }
    }
}

/**
 * Entradas de uma avaliação. [evaluationKey] é a trava de idempotência
 * (ex.: "board-eval:7:2027:2026-11"): reprocessar a mesma chave é no-op.
 * Sinais ausentes (`null`) simplesmente não geram evento — confiança nunca
 * muda sem causa registrada.
 */
data class BoardEvaluationInput(
    val evaluationKey: String,
    val epochDay: Long,
    val kind: BoardEvaluationKind = BoardEvaluationKind.PERIODIC,
    val results: BoardResultsSnapshot? = null,
    /** Valor apurado/atual por objetivo (ID -> valor na unidade da métrica). */
    val objectiveValues: Map<String, Long> = emptyMap(),
    val financialHealth: FinancialHealth? = null,
    /** Moral média do vestiário, 0..100. */
    val squadMorale: Int? = null,
    /** Humor observado da torcida, 0..100. */
    val fanSupportSignal: Int? = null,
    /** Orçamento de transferência vigente, para dimensionar a restrição. */
    val transferBudgetEur: Long = 0L,
) {
    init {
        require(evaluationKey.isNotBlank()) { "BoardEvaluationInput.evaluationKey vazia" }
        require(squadMorale == null || squadMorale in 0..100) {
            "BoardEvaluationInput.squadMorale fora de 0..100"
        }
        require(fanSupportSignal == null || fanSupportSignal in 0..100) {
            "BoardEvaluationInput.fanSupportSignal fora de 0..100"
        }
        require(transferBudgetEur >= 0L) { "BoardEvaluationInput.transferBudgetEur negativo" }
    }
}

/** Relatório auditável de uma avaliação processada (ou repetida). */
data class BoardEvaluationReport(
    val evaluationKey: String,
    /** `true` se a chave já tinha sido processada: nada mudou. */
    val alreadyProcessed: Boolean,
    val confidenceBefore: Int,
    val confidenceAfter: Int,
    /** Eventos registrados nesta avaliação, em ordem. */
    val eventsAdded: List<BoardConfidenceEvent>,
    /** Objetivos resolvidos nesta avaliação, já com desfecho e valor final. */
    val resolvedObjectives: List<BoardObjective>,
    /** Objetivos em curso sem valor apurado no fim de temporada. */
    val unresolvedObjectiveIds: List<String>,
    val pressureBefore: BoardPressureLevel,
    val pressureAfter: BoardPressureLevel,
    /** Diretoria recomenda demissão: o coordenador decide/executa. */
    val dismissalRecommended: Boolean,
    /** Efeitos para o coordenador aplicar (orçamento, reputação, recibo). */
    val effects: List<BoardEffects>,
)

/** Resultado do comando de avaliar a diretoria. */
sealed interface BoardEvaluationResult {
    data class Success(
        val state: BoardState,
        val report: BoardEvaluationReport,
    ) : BoardEvaluationResult

    data class Failure(val error: BoardError) : BoardEvaluationResult
}

object BoardEngine {

    /**
     * Retenção do histórico de confiança (eventos mais recentes).
     * Medido em regime: o histórico das diretorias crescia +0,91 MB
     * por temporada no save (maior item depois do ledger) com o teto
     * antigo de 240 por clube; a UI lê só os 8 eventos mais recentes,
     * então 32 guarda 4× a janela exibida sem pagar o resto.
     */
    const val MAX_HISTORY_EVENTS: Int = 32

    /**
     * Retenção das chaves de avaliação processadas (mais recentes).
     * Avaliação é periódica (28 dias) e monotônica: 24 chaves cobrem
     * ~2 temporadas de idempotência, muito além de qualquer
     * reprocessamento plausível; as 480 antigas só pesavam no save.
     */
    const val MAX_PROCESSED_KEYS: Int = 24

    /** Prazo padrão do ultimato, em dias. */
    const val ULTIMATUM_DAYS: Long = 45L

    /** Corte de orçamento ao entrar em restrição de autonomia, %. */
    const val RESTRICTION_BUDGET_CUT_PERCENT: Int = 25

    // ------------------------------------------------------------ criação

    /**
     * Diretoria nova de um clube, ainda sem objetivos e com a entrevista
     * pendente. Clube de reputação alta nasce com mais confiança inicial e
     * ambição, mas menos paciência; clube pequeno, o inverso.
     */
    fun initialState(
        clubId: ClubId,
        seasonYear: Int,
        reputation: Int,
        interviewContext: BoardInterviewContext = BoardInterviewContext.INITIAL,
        stateCompetitionId: CompetitionId? = null,
    ): BoardState {
        require(reputation in 1..100) { "BoardEngine.initialState: reputation fora de 1..100: $reputation" }
        return BoardState(
            clubId = clubId,
            confidence = (55 + (reputation - 50) / 10).coerceIn(40, 70),
            patience = (75 - (reputation - 50) / 2).coerceIn(35, 85),
            ambition = ((reputation * 4 + 100) / 5).coerceIn(20, 95),
            fanSupport = 55,
            seasonYear = seasonYear,
            interview = BoardInterviewState(
                status = BoardInterviewStatus.PENDING,
                context = interviewContext,
                stateCompetitionId = stateCompetitionId,
            ),
        )
    }

    /** Diretoria nova já com os objetivos da temporada gerados do contexto. */
    fun createBoard(
        context: BoardObjectiveContext,
        interviewContext: BoardInterviewContext = BoardInterviewContext.INITIAL,
    ): BoardState = initialState(
        clubId = context.clubId,
        seasonYear = context.seasonYear,
        reputation = context.reputation,
        interviewContext = interviewContext,
        stateCompetitionId = context.stateChampionship?.competitionId,
    ).copy(objectives = generateObjectives(context))

    /**
     * Posição esperada na liga pela força relativa aos pares, ajustada pela
     * ambição que a reputação impõe (gigante caído é cobrado acima do
     * elenco; clube pequeno de boa reputação local, idem em menor grau).
     * Sem pares informados, a reputação sozinha posiciona o clube.
     */
    fun expectedLeaguePosition(
        ownStrength: Int,
        peerStrengths: List<Int>,
        reputation: Int,
        leagueSize: Int,
    ): Int {
        require(ownStrength in 1..99) { "BoardEngine.expectedLeaguePosition: ownStrength fora de 1..99" }
        require(reputation in 1..100) { "BoardEngine.expectedLeaguePosition: reputation fora de 1..100" }
        require(leagueSize >= 2) { "BoardEngine.expectedLeaguePosition: leagueSize deve ser >= 2" }
        if (peerStrengths.isEmpty()) {
            val fromReputation = leagueSize - (reputation - 1) * (leagueSize - 1) / 99
            return fromReputation.coerceIn(1, leagueSize)
        }
        val strongerPeers = peerStrengths.count { it > ownStrength }
        val equalPeers = peerStrengths.count { it == ownStrength }
        val rawRank = 1 + strongerPeers + equalPeers / 2
        val fieldSize = peerStrengths.size + 1
        val scaledRank = if (fieldSize == leagueSize) {
            rawRank
        } else {
            (rawRank * leagueSize + fieldSize / 2) / fieldSize
        }
        val ambitionShift = (reputation - 60) / 20
        return (scaledRank - ambitionShift).coerceIn(1, leagueSize)
    }

    /** Desfecho projetado de um objetivo para um valor, sem resolver nada. */
    fun projectedStatus(objective: BoardObjective, value: Long): BoardObjectiveStatus =
        resolveStatus(objective, value)

    private fun resolveStatus(objective: BoardObjective, value: Long): BoardObjectiveStatus =
        if (objective.metric.higherIsBetter) {
            when {
                value >= objective.stretchValue -> BoardObjectiveStatus.EXCEEDED
                value >= objective.targetValue -> BoardObjectiveStatus.MET
                else -> BoardObjectiveStatus.FAILED
            }
        } else {
            when {
                value <= objective.stretchValue -> BoardObjectiveStatus.EXCEEDED
                value <= objective.targetValue -> BoardObjectiveStatus.MET
                else -> BoardObjectiveStatus.FAILED
            }
        }

    // ------------------------------------------------- geração de objetivos

    /**
     * Gera os objetivos-contrato da temporada a partir do contexto explícito.
     * Sempre: liga, finanças, jovens e identidade. Quando aplicável:
     * estadual e playoff (playoff só se a classificação for plausível pela
     * força — cobrar playoff de quem deve terminar longe dele é incoerente).
     */
    fun generateObjectives(context: BoardObjectiveContext): List<BoardObjective> {
        val objectives = mutableListOf<BoardObjective>()
        val expected = expectedLeaguePosition(
            ownStrength = context.ownStrength,
            peerStrengths = context.peerStrengths,
            reputation = context.reputation,
            leagueSize = context.leagueSize,
        )
        val hasExtraCompetition = context.hasPlayoffs || context.stateChampionship != null
        objectives += leagueObjective(context, expected, weight = if (hasExtraCompetition) 40 else 50)
        context.stateChampionship?.let { objectives += stateObjective(context, it) }
        if (context.hasPlayoffs) {
            playoffObjective(context, expected)?.let { objectives += it }
        }
        objectives += financeObjective(context)
        objectives += youthObjective(context)
        objectives += identityObjective(context)
        return objectives
    }

    private fun leagueObjective(
        context: BoardObjectiveContext,
        expectedPosition: Int,
        weight: Int,
    ): BoardObjective {
        val tolerance = max(1, context.leagueSize / 8)
        val worstAcceptable = if (context.leagueSize >= 4) context.leagueSize - 1 else context.leagueSize
        val target = min(expectedPosition + tolerance, worstAcceptable)
        val stretch = max(1, expectedPosition - tolerance)
        val title = when {
            target <= 1 -> "Ser campeão da liga"
            stretch <= 1 -> "Brigar pelo título e terminar até a ${target}ª posição"
            target <= 4 -> "Terminar entre os $target primeiros da liga"
            target >= context.leagueSize - 2 -> "Evitar as últimas posições (até a ${target}ª)"
            else -> "Terminar até a ${target}ª posição da liga"
        }
        return BoardObjective(
            id = objectiveId(context, BoardObjectiveKind.LEAGUE_POSITION),
            kind = BoardObjectiveKind.LEAGUE_POSITION,
            metric = BoardObjectiveMetric.LEAGUE_POSITION,
            competitionId = context.leagueCompetitionId,
            title = title,
            description = "Força do elenco ${context.ownStrength} contra os pares da liga e " +
                "reputação ${context.reputation}: posição esperada ${expectedPosition}ª de " +
                "${context.leagueSize}. Cumpre até a ${target}ª; supera até a ${stretch}ª.",
            targetValue = target.toLong(),
            stretchValue = stretch.toLong(),
            weight = weight,
            seasonYear = context.seasonYear,
            createdEpochDay = context.createdEpochDay,
            deadlineEpochDay = context.leagueDeadlineEpochDay,
            consequence = consequenceFor(weight, context.weeklyRevenueEur),
        )
    }

    private fun stateObjective(
        context: BoardObjectiveContext,
        state: BoardStateChampionshipContext,
    ): BoardObjective {
        val expected = expectedLeaguePosition(
            ownStrength = state.ownStrength,
            peerStrengths = state.peerStrengths,
            reputation = context.reputation,
            leagueSize = state.participantCount,
        )
        val worstAcceptable = if (state.participantCount >= 4) {
            state.participantCount - 1
        } else {
            state.participantCount
        }
        val target = min(expected + 1, worstAcceptable)
        val stretch = max(1, expected - 1)
        return BoardObjective(
            id = objectiveId(context, BoardObjectiveKind.STATE_CHAMPIONSHIP) + ":${state.competitionId.value}",
            kind = BoardObjectiveKind.STATE_CHAMPIONSHIP,
            metric = BoardObjectiveMetric.STATE_POSITION,
            competitionId = state.competitionId,
            title = "Terminar o estadual até a ${target}ª posição",
            description = "Estadual com ${state.participantCount} clubes: posição esperada " +
                "${expected}ª pela força do elenco. Cumpre até a ${target}ª; supera até a ${stretch}ª.",
            targetValue = target.toLong(),
            stretchValue = stretch.toLong(),
            weight = 15,
            seasonYear = context.seasonYear,
            createdEpochDay = context.createdEpochDay,
            deadlineEpochDay = state.deadlineEpochDay,
            consequence = consequenceFor(15, context.weeklyRevenueEur),
        )
    }

    private fun playoffObjective(
        context: BoardObjectiveContext,
        expectedPosition: Int,
    ): BoardObjective? {
        // Longe demais das vagas: cobrar playoff seria contrato incoerente.
        if (expectedPosition > context.playoffPlaces + 3) return null
        val strongSeed = expectedPosition <= max(1, context.playoffPlaces / 2)
        val target = if (strongSeed) 2L else 1L
        val stretch = if (strongSeed) 3L else 2L
        val title = if (strongSeed) {
            "Chegar à semifinal dos playoffs"
        } else {
            "Classificar para os playoffs"
        }
        return BoardObjective(
            id = objectiveId(context, BoardObjectiveKind.PLAYOFF),
            kind = BoardObjectiveKind.PLAYOFF,
            metric = BoardObjectiveMetric.PLAYOFF_STAGE,
            competitionId = context.leagueCompetitionId,
            title = title,
            description = "Posição esperada ${expectedPosition}ª com ${context.playoffPlaces} vagas " +
                "de playoff. Estágio: 1 = classificou, 2 = semifinal, 3 = final, 4 = campeão.",
            targetValue = target,
            stretchValue = stretch,
            weight = 15,
            seasonYear = context.seasonYear,
            createdEpochDay = context.createdEpochDay,
            deadlineEpochDay = context.playoffDeadlineEpochDay ?: context.leagueDeadlineEpochDay,
            consequence = consequenceFor(15, context.weeklyRevenueEur),
        )
    }

    private fun financeObjective(context: BoardObjectiveContext): BoardObjective {
        // Réplica sobre a base v1 (tools/replica_diretoria.py): 111/170
        // clubes nascem acima de 65% de folha/receita, com corte mediano
        // de 28,8% para chegar a 65% numa temporada — meta absoluta era
        // impossível sem desmonte. E o caixa inicial inclui o orçamento
        // de transferência: meta de reter o caixa punia gastar o orçamento.
        // Regra registrada: o objetivo financeiro é sempre a razão
        // folha/receita; quem está acima de 65% reduz 2,5 p.p. (supera:
        // 5 p.p.), quem já está saudável mantém a razão atual com folga
        // de 2,5 p.p. até o teto de 65% (supera: melhorar a razão).
        // Sem receita de referência, cai para a meta de caixa.
        if (context.weeklyRevenueEur <= 0L) {
            val cushion = 4L * context.weeklyRevenueEur
            val target = max(context.currentCashEur, cushion)
            return BoardObjective(
                id = objectiveId(context, BoardObjectiveKind.FINANCE),
                kind = BoardObjectiveKind.FINANCE,
                metric = BoardObjectiveMetric.CASH_BALANCE_EUR,
                title = "Fechar a temporada com caixa saudável",
                description = "Caixa atual de ${PtBrFormat.eur(context.currentCashEur)}. Cumpre mantendo ao menos " +
                    "${PtBrFormat.eur(target)}; supera com ${PtBrFormat.eur(target + cushion)} ou mais.",
                targetValue = target,
                stretchValue = target + cushion,
                weight = 20,
                seasonYear = context.seasonYear,
                createdEpochDay = context.createdEpochDay,
                deadlineEpochDay = context.leagueDeadlineEpochDay,
                consequence = consequenceFor(20, context.weeklyRevenueEur),
            )
        }
        val wageRatioPermille =
            context.wageBillWeeklyEur * 1000L / context.weeklyRevenueEur
        val target: Long
        var stretch: Long
        if (wageRatioPermille > 650L) {
            target = wageRatioPermille - 25L
            stretch = wageRatioPermille - 50L
        } else {
            target = min(650L, wageRatioPermille + 25L)
            stretch = min(600L, wageRatioPermille)
        }
        if (stretch >= target) stretch = target - 25L
        val title = if (wageRatioPermille > 650L) {
            "Reduzir a folha para até ${PtBrFormat.percentPermille(target.toInt())} da receita"
        } else {
            "Manter a folha até ${PtBrFormat.percentPermille(target.toInt())} da receita"
        }
        return BoardObjective(
            id = objectiveId(context, BoardObjectiveKind.FINANCE),
            kind = BoardObjectiveKind.FINANCE,
            metric = BoardObjectiveMetric.WAGE_TO_REVENUE_PERMILLE,
            title = title,
            description = "Folha atual em ${PtBrFormat.percentPermille(wageRatioPermille.toInt())} da receita semanal. " +
                "Cumpre em ${PtBrFormat.percentPermille(target.toInt())} ou menos; " +
                "supera em ${PtBrFormat.percentPermille(stretch.toInt())} ou menos.",
            targetValue = target,
            stretchValue = stretch,
            weight = 20,
            seasonYear = context.seasonYear,
            createdEpochDay = context.createdEpochDay,
            deadlineEpochDay = context.leagueDeadlineEpochDay,
            consequence = consequenceFor(20, context.weeklyRevenueEur),
        )
    }

    private fun youthObjective(context: BoardObjectiveContext): BoardObjective {
        // Meta gradual relativa à linha de base do elenco (réplica
        // tools/replica_objetivos_jovens_identidade.py): meta fixa por
        // academia polarizava — clube com jovem titular superava sem
        // esforço e clube sem jovem de nível falhava quase sempre
        // (28/16/57). Relativa: 24/39/38, falha 34–43% por academia.
        val baseline = context.youthMinutesBaseline
        val target: Int
        val stretch: Int
        if (baseline > 0) {
            target = max(450, baseline * 62 / 100 + context.academyLevel * 100)
            stretch = max(target + 450, baseline * 108 / 100 + context.academyLevel * 150)
        } else {
            val baseTarget = 900 + context.academyLevel * 450
            target = when {
                context.youthSquadSize == 0 -> 450
                context.youthSquadSize < 6 -> baseTarget * 2 / 3
                else -> baseTarget
            }
            stretch = target * 3 / 2
        }
        return BoardObjective(
            id = objectiveId(context, BoardObjectiveKind.YOUTH_DEVELOPMENT),
            kind = BoardObjectiveKind.YOUTH_DEVELOPMENT,
            metric = BoardObjectiveMetric.YOUTH_MINUTES,
            title = "Dar ao menos $target minutos a jovens da base",
            description = "Academia nível ${context.academyLevel} com ${context.youthSquadSize} jovens " +
                "acompanhados e linha de base de $baseline minutos esperados do elenco atual. " +
                "Cumpre com $target minutos no profissional; supera com $stretch.",
            targetValue = target.toLong(),
            stretchValue = stretch.toLong(),
            weight = 15,
            seasonYear = context.seasonYear,
            createdEpochDay = context.createdEpochDay,
            deadlineEpochDay = context.leagueDeadlineEpochDay,
            consequence = consequenceFor(15, context.weeklyRevenueEur),
        )
    }

    private fun identityObjective(context: BoardObjectiveContext): BoardObjective {
        // Meta gradual relativa ao início (mesma réplica): com ganho
        // decrescente rumo ao equilíbrio por continuidade, manter com
        // XI estável supera, rodar muito cumpre e trocar tarde falha.
        val target = min(82, context.presetFamiliarity + 22)
        val stretch = min(89, context.presetFamiliarity + 31)
        return BoardObjective(
            id = objectiveId(context, BoardObjectiveKind.IDENTITY),
            kind = BoardObjectiveKind.IDENTITY,
            metric = BoardObjectiveMetric.PRESET_FAMILIARITY,
            title = "Consolidar a identidade de jogo do preset",
            description = "Familiaridade atual do elenco com o preset: ${context.presetFamiliarity}. " +
                "Cumpre em $target ou mais; supera em $stretch ou mais.",
            targetValue = target.toLong(),
            stretchValue = stretch.toLong(),
            weight = 10,
            seasonYear = context.seasonYear,
            createdEpochDay = context.createdEpochDay,
            deadlineEpochDay = context.leagueDeadlineEpochDay,
            consequence = consequenceFor(10, context.weeklyRevenueEur),
        )
    }

    /**
     * Consequência declarada padrão, proporcional ao peso e à receita:
     * cumprir libera cerca de (peso/20) semanas de receita de orçamento,
     * superar 1,5x isso, falhar corta metade; paciência e reputação seguem
     * o peso. Auditável desde a assinatura do objetivo.
     */
    private fun consequenceFor(weight: Int, weeklyRevenueEur: Long): BoardObjectiveConsequence {
        val metBudget = weeklyRevenueEur * weight / 20L
        return BoardObjectiveConsequence(
            budgetDeltaEurOnMet = metBudget,
            budgetDeltaEurOnExceeded = metBudget * 3L / 2L,
            budgetDeltaEurOnFailed = -metBudget / 2L,
            patienceDeltaOnMet = max(2, weight / 8),
            patienceDeltaOnExceeded = max(3, weight / 5),
            patienceDeltaOnFailed = -max(3, weight / 5),
            reputationDeltaOnMet = if (weight >= 30) 1 else 0,
            reputationDeltaOnExceeded = if (weight >= 30) 2 else 1,
            reputationDeltaOnFailed = if (weight >= 30) -2 else -1,
        )
    }

    private fun objectiveId(context: BoardObjectiveContext, kind: BoardObjectiveKind): String =
        "board-obj:${context.clubId.value}:${context.seasonYear}:${kind.name}"

    // ---------------------------------------------------------- entrevista

    /**
     * Catálogo da entrevista como dado: 10 perguntas do presidente, cada uma
     * com opções de efeitos reais e determinísticos (confiança, paciência,
     * ambição, orçamento em semanas de receita, torcida, moral). Clube
     * brasileiro ganha a pergunta extra do estadual, apresentando os
     * participantes e cobrando a expectativa sobre ele. O mesmo catálogo
     * serve à entrevista inicial e à de contratação.
     */
    fun interviewQuestions(setup: BoardInterviewSetup): List<BoardInterviewQuestion> {
        val president = if (setup.presidentName.isNotBlank()) {
            "Presidente ${setup.presidentName}: "
        } else {
            "Presidente: "
        }
        val questions = mutableListOf(
            BoardInterviewQuestion(
                id = "ambition",
                topic = BoardInterviewTopic.AMBITION,
                prompt = president + "qual é a sua ambição aqui no ${setup.clubName}?",
                options = listOf(
                    option(
                        "title_now",
                        "Brigar pelo título desde já.",
                        conf = 4,
                        patience = -6,
                        ambition = 8,
                        fans = 4,
                    ),
                    option("steady_growth", "Projeto sólido: crescer ano a ano.", conf = 2, patience = 6, ambition = 2),
                    option(
                        "stabilize_first",
                        "Primeiro estabilizar o clube, depois pensar grande.",
                        conf = -1,
                        patience = 10,
                        ambition = -4,
                        fans = -3,
                    ),
                ),
            ),
            BoardInterviewQuestion(
                id = "playing_style",
                topic = BoardInterviewTopic.PLAYING_STYLE,
                prompt = president + "que futebol o torcedor vai ver em campo?",
                options = listOf(
                    option(
                        "offensive_identity",
                        "Futebol ofensivo, com a nossa cara.",
                        conf = 3,
                        patience = -2,
                        fans = 5,
                        morale = 3,
                    ),
                    option("balanced", "Equilíbrio: competir em todo jogo.", conf = 2, patience = 3),
                    option(
                        "pragmatic",
                        "Pragmatismo total: o resultado manda.",
                        conf = 1,
                        patience = 2,
                        fans = -4,
                        morale = -2,
                    ),
                ),
            ),
            BoardInterviewQuestion(
                id = "youth",
                topic = BoardInterviewTopic.YOUTH,
                prompt = president + "e a base? Nossa torcida cobra ver os meninos jogando.",
                options = listOf(
                    option(
                        "youth_priority",
                        "Base é prioridade: jovem bom vai ter minutos.",
                        conf = 3,
                        patience = 5,
                        budgetWeeks = -2,
                        morale = 2,
                    ),
                    option("youth_balanced", "Jovem entra quando estiver pronto, sem forçar.", conf = 2, patience = 2),
                    option(
                        "ready_squad",
                        "Prefiro elenco pronto; base é para o futuro.",
                        conf = -2,
                        patience = -3,
                        ambition = 3,
                        budgetWeeks = 2,
                    ),
                ),
            ),
            BoardInterviewQuestion(
                id = "finances",
                topic = BoardInterviewTopic.FINANCES,
                prompt = president + "o caixa não é infinito. Como você trata o dinheiro do clube?",
                options = listOf(
                    option(
                        "responsible",
                        "Responsabilidade total: nada de loucura.",
                        conf = 4,
                        patience = 4,
                        budgetWeeks = -1,
                        morale = -2,
                    ),
                    option(
                        "invest_criteria",
                        "Investir com critério, onde o elenco precisa.",
                        conf = 2,
                        budgetWeeks = 2,
                    ),
                    option(
                        "spend_to_win",
                        "Para vencer agora, tem que gastar agora.",
                        conf = -3,
                        patience = -5,
                        ambition = 6,
                        budgetWeeks = 4,
                    ),
                ),
            ),
            BoardInterviewQuestion(
                id = "squad_market",
                topic = BoardInterviewTopic.SQUAD_MARKET,
                prompt = president + "o elenco atual te atende ou vem reformulação?",
                options = listOf(
                    option("targeted_signings", "Reforços pontuais, sem desmontar o grupo.", conf = 3),
                    option(
                        "deep_rebuild",
                        "Reformulação profunda, com paciência.",
                        conf = -1,
                        patience = 6,
                        budgetWeeks = 3,
                        morale = -4,
                    ),
                    option(
                        "trust_squad",
                        "Confio neste elenco: ele pode entregar mais.",
                        conf = 2,
                        budgetWeeks = -1,
                        morale = 5,
                    ),
                ),
            ),
            BoardInterviewQuestion(
                id = "fans",
                topic = BoardInterviewTopic.FANS,
                prompt = president + "qual é o papel da torcida no seu projeto?",
                options = listOf(
                    option("fans_part", "A torcida é parte do projeto, dentro e fora de campo.", conf = 2, fans = 6),
                    option("focus_pitch", "Meu foco é o campo; a torcida vem com o resultado.", conf = 1, fans = -2),
                    option(
                        "promise_show",
                        "Prometo espetáculo em todo jogo em casa.",
                        conf = -1,
                        patience = -4,
                        fans = 8,
                        morale = 2,
                    ),
                ),
            ),
            BoardInterviewQuestion(
                id = "pressure",
                topic = BoardInterviewTopic.PRESSURE,
                prompt = president + "quando vier a sequência ruim, como você reage?",
                options = listOf(
                    option(
                        "take_responsibility",
                        "Assumo a responsabilidade e protejo o grupo.",
                        conf = 4,
                        patience = 3,
                    ),
                    option(
                        "need_backing",
                        "Preciso de tempo e de respaldo público da diretoria.",
                        conf = -2,
                        patience = 8,
                    ),
                    option(
                        "results_rule",
                        "Resultado manda: sem desculpas, para ninguém.",
                        conf = 2,
                        patience = -6,
                        ambition = 4,
                    ),
                ),
            ),
            BoardInterviewQuestion(
                id = "staff_structure",
                topic = BoardInterviewTopic.STAFF_STRUCTURE,
                prompt = president + "e a sua comissão técnica? Você traz a sua equipe?",
                options = listOf(
                    option(
                        "full_staff",
                        "Quero comissão completa e autonomia para montar.",
                        conf = -1,
                        patience = 3,
                        budgetWeeks = -2,
                        morale = 2,
                    ),
                    option("club_structure", "Trabalho com a estrutura que o clube já tem.", conf = 3, patience = 2),
                    option(
                        "do_it_all",
                        "Eu acumulo funções e economizo para o clube.",
                        conf = 1,
                        budgetWeeks = 1,
                        morale = -3,
                    ),
                ),
            ),
            BoardInterviewQuestion(
                id = "long_term",
                topic = BoardInterviewTopic.LONG_TERM,
                prompt = president + "você se vê aqui por muitos anos?",
                options = listOf(
                    option("build_era", "Quero construir uma era neste clube.", conf = 3, patience = 8, ambition = 3),
                    option(
                        "contract_is_contract",
                        "Contrato é contrato: avaliem pelo trabalho.",
                        conf = 1,
                        patience = 2,
                    ),
                    option(
                        "open_to_offers",
                        "Se vier proposta maior, a gente conversa.",
                        conf = -5,
                        patience = -4,
                        fans = -3,
                    ),
                ),
            ),
            BoardInterviewQuestion(
                id = "discipline",
                topic = BoardInterviewTopic.DISCIPLINE,
                prompt = president + "como você comanda o vestiário?",
                options = listOf(
                    option("clear_rules", "Regras claras: ninguém acima do grupo.", conf = 3, morale = 3),
                    option(
                        "star_treatment",
                        "Gestão individual: estrela tem tratamento próprio.",
                        conf = -1,
                        fans = 2,
                        morale = -2,
                    ),
                    option(
                        "hands_off",
                        "Vestiário se resolve sozinho; eu cuido do campo.",
                        conf = -2,
                        patience = 2,
                        morale = -4,
                    ),
                ),
            ),
        )
        setup.stateChampionship?.let { state ->
            questions += BoardInterviewQuestion(
                id = "state_championship",
                topic = BoardInterviewTopic.STATE_CHAMPIONSHIP,
                prompt = president + "antes do Brasileirão vem o ${state.competitionName}, com " +
                    state.participantNames.joinToString(", ") +
                    ". O que a torcida pode esperar do ${setup.clubName} no estadual?",
                options = listOf(
                    option(
                        "state_champion", "Entrar para ser campeão estadual.",
                        conf = 4, patience = -5, ambition = 6, fans = 5,
                        stateTarget = 1,
                    ),
                    option(
                        "state_final", "Chegar à final é a nossa obrigação.",
                        conf = 2, fans = 2,
                        stateTarget = 2,
                    ),
                    option(
                        "state_semifinal", "Semifinal é o mínimo aceitável.",
                        conf = 1, patience = 3,
                        stateTarget = 4,
                    ),
                    option(
                        "state_preparation", "Estadual é preparação para o Brasileirão.",
                        conf = -3, patience = 6, ambition = -3, fans = -4,
                        stateTarget = state.participantNames.size,
                    ),
                ),
            )
        }
        return questions
    }

    private fun option(
        id: String,
        label: String,
        conf: Int = 0,
        patience: Int = 0,
        ambition: Int = 0,
        budgetWeeks: Int = 0,
        fans: Int = 0,
        morale: Int = 0,
        stateTarget: Int? = null,
    ): BoardInterviewOption = BoardInterviewOption(
        id = id,
        label = label,
        effects = BoardInterviewEffects(
            // Réplica (tools/replica_diretoria.py): somadas as 10
            // perguntas, confiança/paciência cheias davam +32/+49 nos
            // extremos e +9/+29 na entrevista neutra — proteção maior
            // que uma temporada inteira de resultados. Regra registrada:
            // confiança e paciência da entrevista valem metade por opção
            // (truncando para zero); ambição, orçamento, torcida e moral
            // não mudam.
            confidenceDelta = conf / 2,
            patienceDelta = patience / 2,
            ambitionDelta = ambition,
            budgetDeltaWeeksOfRevenue = budgetWeeks,
            fanSupportDelta = fans,
            moraleDelta = morale,
        ),
        stateChampionshipTargetPosition = stateTarget,
    )

    /**
     * Comando de responder à entrevista: validado por inteiro antes de
     * qualquer efeito (erro tipado, sem mutar em erro), uma vez só, com
     * resumo de efeitos. A promessa sobre o estadual cria/substitui o
     * objetivo estadual em curso; objetivo estadual já resolvido não é
     * reescrito (auditoria).
     */
    fun answerInterview(
        state: BoardState,
        setup: BoardInterviewSetup,
        answers: Map<String, String>,
        epochDay: Long,
    ): BoardInterviewResult {
        if (state.interview.status == BoardInterviewStatus.COMPLETED) {
            return BoardInterviewResult.Failure(BoardError.InterviewAlreadyCompleted())
        }
        if (setup.context != state.interview.context) {
            return BoardInterviewResult.Failure(
                BoardError.InterviewContextMismatch(state.interview.context, setup.context),
            )
        }
        val setupStateId = setup.stateChampionship?.competitionId
        if (setupStateId != state.interview.stateCompetitionId) {
            return BoardInterviewResult.Failure(
                BoardError.StateChampionshipMismatch(state.interview.stateCompetitionId, setupStateId),
            )
        }
        val questions = interviewQuestions(setup)
        val questionIds = questions.map { it.id }.toSet()
        val unknownQuestion = answers.keys.filter { it !in questionIds }.sorted().firstOrNull()
        if (unknownQuestion != null) {
            return BoardInterviewResult.Failure(BoardError.UnknownQuestion(unknownQuestion))
        }
        for (question in questions) {
            val optionId = answers[question.id]
                ?: return BoardInterviewResult.Failure(BoardError.MissingAnswer(question.id))
            if (question.options.none { it.id == optionId }) {
                return BoardInterviewResult.Failure(BoardError.UnknownOption(question.id, optionId))
            }
        }

        val details = questions.map { question ->
            val chosen = question.options.first { it.id == answers.getValue(question.id) }
            BoardInterviewAnswerDetail(question.id, chosen.id, chosen.effects)
        }
        val confidenceAfter = (state.confidence + details.sumOf { it.effects.confidenceDelta }).coerceIn(0, 100)
        val patienceAfter = (state.patience + details.sumOf { it.effects.patienceDelta }).coerceIn(0, 100)
        val ambitionAfter = (state.ambition + details.sumOf { it.effects.ambitionDelta }).coerceIn(0, 100)
        val fanSupportAfter = (state.fanSupport + details.sumOf { it.effects.fanSupportDelta }).coerceIn(0, 100)
        val budgetDeltaEur = details.sumOf { it.effects.budgetDeltaWeeksOfRevenue }.toLong() *
            setup.weeklyRevenueEur
        val moraleDelta = details.sumOf { it.effects.moraleDelta }

        val interviewKey = "board:interview:${state.clubId.value}:${state.seasonYear}:${setup.context.name}"
        val event = BoardConfidenceEvent(
            key = interviewKey,
            sourceKey = interviewKey,
            epochDay = epochDay,
            cause = BoardConfidenceCause.INTERVIEW,
            description = if (setup.context == BoardInterviewContext.HIRING) {
                "Entrevista de contratação com o presidente: alinhamento inicial registrado."
            } else {
                "Entrevista inicial com o presidente: alinhamento inicial registrado."
            },
            confidenceBefore = state.confidence,
            confidenceAfter = confidenceAfter,
            patienceDelta = patienceAfter - state.patience,
            fanSupportDelta = fanSupportAfter - state.fanSupport,
        )

        var objectives = state.objectives
        var stateObjective: BoardObjective? = null
        val stateSetup = setup.stateChampionship
        if (stateSetup != null) {
            val chosen = questions.first { it.id == "state_championship" }
                .options.first { it.id == answers.getValue("state_championship") }
            val target = min(
                chosen.stateChampionshipTargetPosition ?: stateSetup.participantNames.size,
                stateSetup.participantNames.size,
            )
            val stretch = when {
                target <= 1 -> 1
                target <= 4 -> max(1, target - 2)
                else -> max(2, stateSetup.participantNames.size / 2)
            }
            val promised = BoardObjective(
                id = "board-obj:${state.clubId.value}:${state.seasonYear}:" +
                    "${BoardObjectiveKind.STATE_CHAMPIONSHIP.name}:${stateSetup.competitionId.value}",
                kind = BoardObjectiveKind.STATE_CHAMPIONSHIP,
                metric = BoardObjectiveMetric.STATE_POSITION,
                competitionId = stateSetup.competitionId,
                title = if (target <= 1) {
                    "Ser campeão do ${stateSetup.competitionName}"
                } else {
                    "Terminar o ${stateSetup.competitionName} até a ${target}ª posição"
                },
                description = "Expectativa assumida na entrevista com o presidente: " +
                    "cumpre até a ${target}ª posição; supera até a ${stretch}ª.",
                targetValue = target.toLong(),
                stretchValue = stretch.toLong(),
                weight = 15,
                seasonYear = state.seasonYear,
                createdEpochDay = epochDay,
                deadlineEpochDay = stateSetup.deadlineEpochDay,
                consequence = consequenceFor(15, setup.weeklyRevenueEur),
            )
            val existingIndex = objectives.indexOfFirst {
                it.kind == BoardObjectiveKind.STATE_CHAMPIONSHIP &&
                    it.competitionId == stateSetup.competitionId &&
                    it.seasonYear == state.seasonYear
            }
            when {
                existingIndex < 0 -> {
                    objectives = objectives + promised
                    stateObjective = promised
                }
                objectives[existingIndex].status == BoardObjectiveStatus.IN_PROGRESS -> {
                    objectives = objectives.toMutableList().also { it[existingIndex] = promised }
                    stateObjective = promised
                }
                else -> stateObjective = null
            }
        }

        val newState = state.copy(
            confidence = confidenceAfter,
            patience = patienceAfter,
            ambition = ambitionAfter,
            fanSupport = fanSupportAfter,
            objectives = objectives,
            confidenceHistory = (state.confidenceHistory + event).takeLast(MAX_HISTORY_EVENTS),
            interview = state.interview.copy(
                status = BoardInterviewStatus.COMPLETED,
                answers = details.map { BoardInterviewAnswer(it.questionId, it.optionId) },
                completedEpochDay = epochDay,
            ),
        )
        val summary = BoardInterviewSummary(
            details = details,
            totalEffects = BoardEffects(
                ledgerKey = interviewKey,
                description = "Efeitos da entrevista com o presidente.",
                budgetDeltaEur = budgetDeltaEur,
                confidenceDelta = confidenceAfter - state.confidence,
                patienceDelta = patienceAfter - state.patience,
                ambitionDelta = ambitionAfter - state.ambition,
                fanSupportDelta = fanSupportAfter - state.fanSupport,
                moraleDelta = moraleDelta,
            ),
            confidenceAfter = confidenceAfter,
            patienceAfter = patienceAfter,
            ambitionAfter = ambitionAfter,
            fanSupportAfter = fanSupportAfter,
            stateObjective = stateObjective,
        )
        return BoardInterviewResult.Success(newState, summary)
    }

    /**
     * Delta externo auditável de confiança (decisão de mensagem, resposta
     * à imprensa/diretoria): a confiança só muda com evento registrado,
     * nunca por escrita direta no espelho. Idempotente por [sourceKey]:
     * repetir a mesma fonte devolve o estado intacto. A escada de pressão
     * não se move aqui; quem a move é a próxima avaliação.
     */
    fun applyConfidenceDelta(
        state: BoardState,
        delta: Int,
        epochDay: Long,
        sourceKey: String,
        description: String,
        patienceDelta: Int = 0,
        fanSupportDelta: Int = 0,
    ): BoardState {
        require(sourceKey.isNotBlank()) { "applyConfidenceDelta: sourceKey vazia" }
        require(description.isNotBlank()) { "applyConfidenceDelta: description vazia" }
        val eventKey = "external:$sourceKey"
        if (state.confidenceHistory.any { it.key == eventKey }) return state
        val newConfidence = (state.confidence + delta).coerceIn(0, 100)
        val newPatience = (state.patience + patienceDelta).coerceIn(0, 100)
        val newFanSupport = (state.fanSupport + fanSupportDelta).coerceIn(0, 100)
        if (newConfidence == state.confidence && newPatience == state.patience &&
            newFanSupport == state.fanSupport
        ) {
            return state
        }
        val event = BoardConfidenceEvent(
            key = eventKey,
            sourceKey = sourceKey,
            epochDay = epochDay,
            cause = BoardConfidenceCause.MORALE_FANS,
            description = description,
            confidenceBefore = state.confidence,
            confidenceAfter = newConfidence,
            patienceDelta = newPatience - state.patience,
            fanSupportDelta = newFanSupport - state.fanSupport,
        )
        return state.copy(
            confidence = newConfidence,
            patience = newPatience,
            fanSupport = newFanSupport,
            confidenceHistory = (state.confidenceHistory + event)
                .takeLast(MAX_HISTORY_EVENTS),
        )
    }

    // ----------------------------------------------------------- avaliação

    /**
     * Avaliação periódica ou de fim de temporada. Sinais viram eventos com
     * causa, nesta ordem: resultados contra o esperado, finanças, moral/
     * torcida, objetivos vencidos/apurados, memória (só periódica) e, por
     * fim, a escada de consequência — um degrau por avaliação, para cima ou
     * para baixo. Chave já processada é no-op auditado; comando inválido
     * (data regredindo, objetivo desconhecido, valor impossível) devolve
     * erro tipado sem mutar.
     */
    fun evaluate(state: BoardState, input: BoardEvaluationInput): BoardEvaluationResult {
        if (input.evaluationKey in state.processedEvaluationKeys) {
            return BoardEvaluationResult.Success(
                state = state,
                report = BoardEvaluationReport(
                    evaluationKey = input.evaluationKey,
                    alreadyProcessed = true,
                    confidenceBefore = state.confidence,
                    confidenceAfter = state.confidence,
                    eventsAdded = emptyList(),
                    resolvedObjectives = emptyList(),
                    unresolvedObjectiveIds = emptyList(),
                    pressureBefore = state.pressure.level,
                    pressureAfter = state.pressure.level,
                    dismissalRecommended =
                        state.pressure.level == BoardPressureLevel.DISMISSAL_RECOMMENDED,
                    effects = emptyList(),
                ),
            )
        }
        if (state.lastEvaluationEpochDay >= 0L && input.epochDay < state.lastEvaluationEpochDay) {
            return BoardEvaluationResult.Failure(
                BoardError.InvalidEvaluationDate(
                    "Avaliação em ${input.epochDay} antes da última (${state.lastEvaluationEpochDay}).",
                ),
            )
        }
        val unknownObjective = input.objectiveValues.keys
            .filter { id -> state.objectives.none { it.id == id } }
            .sorted()
            .firstOrNull()
        if (unknownObjective != null) {
            return BoardEvaluationResult.Failure(BoardError.UnknownObjective(unknownObjective))
        }
        for ((objectiveId, value) in input.objectiveValues) {
            val objective = state.objectives.first { it.id == objectiveId }
            if (!isValidObjectiveValue(objective.metric, value)) {
                return BoardEvaluationResult.Failure(
                    BoardError.InvalidObjectiveValue(objectiveId, value),
                )
            }
        }

        var confidence = state.confidence
        var patience = state.patience
        var fanSupport = state.fanSupport
        val events = mutableListOf<BoardConfidenceEvent>()
        val effects = mutableListOf<BoardEffects>()

        fun record(
            suffix: String,
            cause: BoardConfidenceCause,
            description: String,
            confidenceDeltaRaw: Int,
            patienceDeltaRaw: Int = 0,
            fanSupportDeltaRaw: Int = 0,
            forceEvent: Boolean = false,
        ) {
            val newConfidence = (confidence + confidenceDeltaRaw).coerceIn(0, 100)
            val newPatience = (patience + patienceDeltaRaw).coerceIn(0, 100)
            val newFanSupport = (fanSupport + fanSupportDeltaRaw).coerceIn(0, 100)
            val confidenceDelta = newConfidence - confidence
            val patienceDelta = newPatience - patience
            val fanDelta = newFanSupport - fanSupport
            if (forceEvent || confidenceDelta != 0 || patienceDelta != 0 || fanDelta != 0) {
                events += BoardConfidenceEvent(
                    key = "${input.evaluationKey}:$suffix",
                    sourceKey = input.evaluationKey,
                    epochDay = input.epochDay,
                    cause = cause,
                    description = description,
                    confidenceBefore = confidence,
                    confidenceAfter = newConfidence,
                    patienceDelta = patienceDelta,
                    fanSupportDelta = fanDelta,
                )
            }
            confidence = newConfidence
            patience = newPatience
            fanSupport = newFanSupport
        }

        // 1) Resultados contra o esperado pela força do elenco.
        val results = input.results
        if (results != null && results.matchesPlayed >= 3) {
            val diffPerMatchMilli =
                (results.points * 1000 - results.expectedPointsMilli) / results.matchesPlayed
            var delta = (diffPerMatchMilli / 90).coerceIn(-8, 8)
            if (delta < 0) {
                // Paciência amortece a queda: diretoria paciente cobra menos
                // por uma sequência ruim do mesmo tamanho.
                delta = delta * (100 - patience / 3) / 100
            }
            val expectedText = "${results.expectedPointsMilli / 1000}," +
                "${(results.expectedPointsMilli % 1000) / 100}"
            record(
                suffix = "results",
                cause = BoardConfidenceCause.MATCH_RESULTS,
                description = "Resultados: ${results.points} pontos em ${results.matchesPlayed} jogos, " +
                    "contra $expectedText esperados pela força do elenco.",
                confidenceDeltaRaw = delta,
                patienceDeltaRaw = when {
                    delta <= -4 -> -1
                    delta >= 4 -> 1
                    else -> 0
                },
                fanSupportDeltaRaw = when {
                    delta >= 4 -> 2
                    delta <= -4 -> -3
                    else -> 0
                },
            )
        }

        // 2) Finanças: só transição de escada de saúde mexe na confiança.
        var lastFinancialHealth = state.lastFinancialHealth
        val health = input.financialHealth
        if (health != null) {
            val previous = lastFinancialHealth
            if (previous != null && previous != health) {
                val stepsWorse = health.ordinal - previous.ordinal
                val delta = if (stepsWorse > 0) {
                    max(-10, -4 * stepsWorse)
                } else {
                    min(6, -2 * stepsWorse)
                }
                record(
                    suffix = "finances",
                    cause = BoardConfidenceCause.FINANCES,
                    description = "Saúde financeira mudou de $previous para $health.",
                    confidenceDeltaRaw = delta,
                    patienceDeltaRaw = if (stepsWorse > 0) -2 else 1,
                )
            }
            lastFinancialHealth = health
        }

        // 3) Moral do vestiário e humor da torcida.
        if (input.squadMorale != null || input.fanSupportSignal != null) {
            var delta = 0
            val parts = mutableListOf<String>()
            input.fanSupportSignal?.let { signal ->
                delta += when {
                    signal >= 75 -> 2
                    signal >= 65 -> 1
                    signal <= 25 -> -3
                    signal <= 35 -> -1
                    else -> 0
                }
                parts += "humor da torcida em $signal"
            }
            input.squadMorale?.let { morale ->
                delta += when {
                    morale >= 75 -> 1
                    morale <= 30 -> -2
                    morale <= 40 -> -1
                    else -> 0
                }
                parts += "moral do vestiário em $morale"
            }
            val fanDeltaRaw = input.fanSupportSignal
                ?.let { (it - fanSupport).coerceIn(-5, 5) } ?: 0
            record(
                suffix = "morale-fans",
                cause = BoardConfidenceCause.MORALE_FANS,
                description = "Clima do clube: " + parts.joinToString(", ") + ".",
                confidenceDeltaRaw = delta,
                fanSupportDeltaRaw = fanDeltaRaw,
            )
        }

        // 4) Objetivos vencidos (prazo) ou apurados no fim de temporada.
        val resolved = mutableListOf<BoardObjective>()
        val updatedObjectives = state.objectives.map { objective ->
            val value = input.objectiveValues[objective.id]
            val due = input.kind == BoardEvaluationKind.SEASON_END ||
                input.epochDay >= objective.deadlineEpochDay
            if (value == null || !due || objective.status != BoardObjectiveStatus.IN_PROGRESS) {
                objective
            } else {
                val status = resolveStatus(objective, value)
                val resolvedObjective = objective.copy(
                    status = status,
                    finalValue = value,
                    resolvedEpochDay = input.epochDay,
                )
                resolved += resolvedObjective
                val confidenceDeltaRaw = when (status) {
                    BoardObjectiveStatus.EXCEEDED -> max(4, objective.weight / 6)
                    BoardObjectiveStatus.MET -> max(2, objective.weight / 10)
                    BoardObjectiveStatus.FAILED -> -max(3, objective.weight / 5)
                    BoardObjectiveStatus.IN_PROGRESS -> 0
                }
                val fanDeltaRaw = when (objective.kind) {
                    BoardObjectiveKind.LEAGUE_POSITION,
                    BoardObjectiveKind.STATE_CHAMPIONSHIP,
                    BoardObjectiveKind.PLAYOFF,
                    -> when (status) {
                        BoardObjectiveStatus.EXCEEDED -> 4
                        BoardObjectiveStatus.MET -> 2
                        BoardObjectiveStatus.FAILED -> -4
                        BoardObjectiveStatus.IN_PROGRESS -> 0
                    }
                    else -> when (status) {
                        BoardObjectiveStatus.EXCEEDED -> 1
                        BoardObjectiveStatus.FAILED -> -1
                        else -> 0
                    }
                }
                val cause = when (status) {
                    BoardObjectiveStatus.EXCEEDED -> BoardConfidenceCause.OBJECTIVE_EXCEEDED
                    BoardObjectiveStatus.MET -> BoardConfidenceCause.OBJECTIVE_MET
                    BoardObjectiveStatus.FAILED -> BoardConfidenceCause.OBJECTIVE_FAILED
                    BoardObjectiveStatus.IN_PROGRESS -> BoardConfidenceCause.PERIODIC_REVIEW
                }
                val statusText = when (status) {
                    BoardObjectiveStatus.EXCEEDED -> "superado"
                    BoardObjectiveStatus.MET -> "cumprido"
                    BoardObjectiveStatus.FAILED -> "falhado"
                    BoardObjectiveStatus.IN_PROGRESS -> "em curso"
                }
                val confidenceBeforeObjective = confidence
                val patienceBeforeObjective = patience
                val fanBeforeObjective = fanSupport
                record(
                    suffix = "objective:${objective.id}",
                    cause = cause,
                    description = "Objetivo $statusText: ${objective.title} " +
                        "(valor final $value, meta ${objective.targetValue}).",
                    confidenceDeltaRaw = confidenceDeltaRaw,
                    patienceDeltaRaw = objective.consequence.patienceDeltaFor(status),
                    fanSupportDeltaRaw = fanDeltaRaw,
                    forceEvent = true,
                )
                effects += BoardEffects(
                    ledgerKey = "board:objective:${objective.id}:${status.name}",
                    description = "Consequência do objetivo $statusText: ${objective.title}.",
                    budgetDeltaEur = objective.consequence.budgetDeltaEurFor(status),
                    confidenceDelta = confidence - confidenceBeforeObjective,
                    patienceDelta = patience - patienceBeforeObjective,
                    reputationDelta = objective.consequence.reputationDeltaFor(status),
                    fanSupportDelta = fanSupport - fanBeforeObjective,
                )
                resolvedObjective
            }
        }
        val unresolvedIds = if (input.kind == BoardEvaluationKind.SEASON_END) {
            updatedObjectives
                .filter { it.status == BoardObjectiveStatus.IN_PROGRESS }
                .map { it.id }
        } else {
            emptyList()
        }

        // 5) Memória: confiança extrema tende ao neutro com o tempo, para a
        // diretoria não viver de um pico nem de um fundo para sempre.
        if (input.kind == BoardEvaluationKind.PERIODIC) {
            val diffFromNeutral = 50 - state.confidence
            if (diffFromNeutral >= 10 || diffFromNeutral <= -10) {
                record(
                    suffix = "memory",
                    cause = BoardConfidenceCause.MEMORY_DECAY,
                    description = "Memória da diretoria: a confiança tende ao nível neutro " +
                        "sem sinal novo que a sustente no extremo.",
                    confidenceDeltaRaw = (diffFromNeutral / 8).coerceIn(-3, 3),
                )
            }
        }

        // 6) Escada de consequência gradual: um degrau por avaliação.
        val pressureBefore = state.pressure
        // Réplica (tools/replica_diretoria.py): com 42 − paciência/4 e
        // degraus de 10/18/26, paciência ≥64 tornava a demissão
        // matematicamente impossível (limiar ≤0) e nenhuma temporada
        // simulada — nem treinador −8 de força — demitia. Regra
        // registrada: limiar 64 − paciência/4 e degraus de 7/13/19;
        // demissão normal segue rara, treinador ruim demite.
        // Ajuste 2026-12-18 (harness de 1 temporada: 37 demissões e 73
        // trocas = 0,43/clube, teto 0,40; cada demissão conta 2 trocas,
        // saída + contratação): limiar 63 − paciência/4 e último degrau
        // 20 em vez de 19 — um ponto a mais de paciência na escada
        // inteira e um a mais de autonomia restrita antes da demissão.
        // Réplica analítica da escada: ≈−18% de demissões (37 → ≈30,
        // trocas ≈61 = 0,36/clube), sem tornar demissão inalcançável.
        // Ajuste 2026-12-18 (harness de 2 temporadas: trocas 0,46/clube,
        // teto 0,40): limiar 62 − paciência/4 e último degrau 22 levou
        // a 0,43 — insuficiente. Limiar 60 e último degrau 24: mais
        // dois pontos de paciência na escada inteira.
        val warningThreshold = 60 - patience / 4
        val desiredLevel = when {
            confidence >= warningThreshold -> BoardPressureLevel.STABLE
            confidence >= warningThreshold - 7 -> BoardPressureLevel.WARNING
            confidence >= warningThreshold - 13 -> BoardPressureLevel.ULTIMATUM
            confidence >= warningThreshold - 24 -> BoardPressureLevel.RESTRICTED_AUTONOMY
            else -> BoardPressureLevel.DISMISSAL_RECOMMENDED
        }
        val ultimatumExpired = pressureBefore.level == BoardPressureLevel.ULTIMATUM &&
            pressureBefore.ultimatumDeadlineEpochDay != null &&
            input.epochDay > pressureBefore.ultimatumDeadlineEpochDay &&
            confidence < (pressureBefore.ultimatumMinConfidence ?: Int.MAX_VALUE)
        val ultimatumMet = pressureBefore.level == BoardPressureLevel.ULTIMATUM &&
            pressureBefore.ultimatumMinConfidence != null &&
            confidence >= pressureBefore.ultimatumMinConfidence
        val levels = BoardPressureLevel.values()
        val currentOrdinal = pressureBefore.level.ordinal
        val newOrdinal = when {
            ultimatumExpired -> min(currentOrdinal + 1, levels.size - 1)
            desiredLevel.ordinal > currentOrdinal -> currentOrdinal + 1
            ultimatumMet -> max(currentOrdinal - 1, 0)
            desiredLevel.ordinal < currentOrdinal && confidence >= warningThreshold + 8 ->
                currentOrdinal - 1
            else -> currentOrdinal
        }
        var pressureAfter = pressureBefore
        if (newOrdinal != currentOrdinal) {
            val newLevel = levels[newOrdinal]
            val escalating = newOrdinal > currentOrdinal
            val reason = when {
                ultimatumExpired && escalating ->
                    "Ultimato vencido sem recuperar a confiança mínima."
                escalating ->
                    "Confiança em $confidence, abaixo do tolerado pela paciência atual."
                ultimatumMet ->
                    "Ultimato cumprido: confiança recuperada para $confidence."
                else ->
                    "Confiança recuperada para $confidence; pressão aliviada um degrau."
            }
            pressureAfter = BoardPressureState(
                level = newLevel,
                sinceEpochDay = input.epochDay,
                ultimatumDeadlineEpochDay = if (newLevel == BoardPressureLevel.ULTIMATUM) {
                    input.epochDay + ULTIMATUM_DAYS
                } else {
                    null
                },
                ultimatumMinConfidence = if (newLevel == BoardPressureLevel.ULTIMATUM) {
                    (warningThreshold + 5).coerceIn(0, 100)
                } else {
                    null
                },
                budgetRestrictionPercent = when {
                    newLevel == BoardPressureLevel.RESTRICTED_AUTONOMY ->
                        RESTRICTION_BUDGET_CUT_PERCENT
                    newLevel == BoardPressureLevel.DISMISSAL_RECOMMENDED ->
                        max(pressureBefore.budgetRestrictionPercent, RESTRICTION_BUDGET_CUT_PERCENT)
                    else -> 0
                },
                reason = reason,
            )
            record(
                suffix = "pressure",
                cause = if (escalating) {
                    BoardConfidenceCause.PRESSURE_ESCALATION
                } else {
                    BoardConfidenceCause.PRESSURE_RELIEF
                },
                description = "Pressão da diretoria: ${pressureBefore.level} -> $newLevel. $reason",
                confidenceDeltaRaw = 0,
                forceEvent = true,
            )
            if (escalating && newLevel == BoardPressureLevel.RESTRICTED_AUTONOMY &&
                input.transferBudgetEur > 0L
            ) {
                effects += BoardEffects(
                    ledgerKey = "${input.evaluationKey}:pressure-restriction",
                    description = "Restrição de autonomia: corte de " +
                        "$RESTRICTION_BUDGET_CUT_PERCENT% do orçamento de transferência.",
                    budgetDeltaEur = -(input.transferBudgetEur * RESTRICTION_BUDGET_CUT_PERCENT / 100L),
                )
            }
        }

        val newState = state.copy(
            confidence = confidence,
            patience = patience,
            fanSupport = fanSupport,
            objectives = updatedObjectives,
            confidenceHistory = (state.confidenceHistory + events).takeLast(MAX_HISTORY_EVENTS),
            pressure = pressureAfter,
            processedEvaluationKeys = (state.processedEvaluationKeys + input.evaluationKey)
                .takeLast(MAX_PROCESSED_KEYS),
            lastEvaluationEpochDay = input.epochDay,
            lastFinancialHealth = lastFinancialHealth,
        )
        return BoardEvaluationResult.Success(
            state = newState,
            report = BoardEvaluationReport(
                evaluationKey = input.evaluationKey,
                alreadyProcessed = false,
                confidenceBefore = state.confidence,
                confidenceAfter = confidence,
                eventsAdded = events,
                resolvedObjectives = resolved,
                unresolvedObjectiveIds = unresolvedIds,
                pressureBefore = pressureBefore.level,
                pressureAfter = pressureAfter.level,
                dismissalRecommended =
                    pressureAfter.level == BoardPressureLevel.DISMISSAL_RECOMMENDED,
                effects = effects,
            ),
        )
    }

    private fun isValidObjectiveValue(metric: BoardObjectiveMetric, value: Long): Boolean =
        when (metric) {
            BoardObjectiveMetric.LEAGUE_POSITION,
            BoardObjectiveMetric.STATE_POSITION,
            -> value >= 1L
            BoardObjectiveMetric.PLAYOFF_STAGE -> value in 0L..4L
            BoardObjectiveMetric.PRESET_FAMILIARITY,
            BoardObjectiveMetric.PRESET_USAGE_PERCENT,
            -> value in 0L..100L
            BoardObjectiveMetric.WAGE_TO_REVENUE_PERMILLE,
            BoardObjectiveMetric.YOUTH_MINUTES,
            BoardObjectiveMetric.YOUTH_PROMOTIONS,
            -> value >= 0L
            BoardObjectiveMetric.CASH_BALANCE_EUR -> true
            BoardObjectiveMetric.FINANCIAL_HEALTH_LEVEL -> value in 0L..4L
        }
}
