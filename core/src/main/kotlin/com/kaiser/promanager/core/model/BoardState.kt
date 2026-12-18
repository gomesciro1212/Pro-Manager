package com.kaiser.promanager.core.model

/**
 * Diretoria/presidente: estado persistível puro, por clube.
 *
 * Desenho (documento-mestre 3.1/3.3): objetivo de diretoria é **contrato**
 * coerente com a força do elenco e a reputação, com memória e explicação.
 * A confiança só muda por evento registrado com causa legível e chave de
 * origem ([BoardConfidenceEvent]); consequência é gradual (aviso, ultimato,
 * restrição de autonomia/orçamento, demissão recomendada) antes de qualquer
 * demissão, e quem executa é o coordenador — este estado só declara.
 *
 * Este arquivo é só dado: sem Android, sem `kotlin.random`, datas em
 * epochDay [Long], dinheiro em euros [Long]. As regras vivem em
 * `core/board/BoardEngine.kt`. A integração com [CareerState]/save (incl.
 * espelhar [BoardState.confidence] em [ClubCareerState.boardConfidence] e
 * aplicar orçamento/moral/reputação dos efeitos) é do coordenador.
 */

/** Tipo de objetivo que a diretoria pode cobrar na temporada. */
enum class BoardObjectiveKind {
    /** Faixa de posição na liga principal. */
    LEAGUE_POSITION,

    /** Posição no campeonato estadual (variação brasileira). */
    STATE_CHAMPIONSHIP,

    /** Classificação e avanço nos playoffs, quando a liga tem. */
    PLAYOFF,

    /** Saúde financeira: caixa, folha ou nível de saúde. */
    FINANCE,

    /** Desenvolvimento de jovens: minutos ou promoções. */
    YOUTH_DEVELOPMENT,

    /** Identidade/estilo: familiaridade e uso do preset tático. */
    IDENTITY,
}

/**
 * Métrica numérica de um objetivo. [higherIsBetter] define a direção da
 * meta: posição é "menor é melhor"; minutos/caixa/familiaridade, o
 * contrário. O valor final é sempre um [Long] na unidade da métrica.
 */
enum class BoardObjectiveMetric(val higherIsBetter: Boolean) {
    /** Posição final na tabela da liga (1 = campeão). */
    LEAGUE_POSITION(higherIsBetter = false),

    /** Posição final no estadual (1 = campeão; semifinalista = 3 ou 4). */
    STATE_POSITION(higherIsBetter = false),

    /**
     * Estágio alcançado nos playoffs: 0 = não classificou, 1 = classificou,
     * 2 = semifinal, 3 = final, 4 = campeão. O coordenador mapeia o formato
     * real da competição para esta escala.
     */
    PLAYOFF_STAGE(higherIsBetter = true),

    /** Saldo de caixa em euros no prazo do objetivo. */
    CASH_BALANCE_EUR(higherIsBetter = true),

    /** Folha salarial sobre a receita, em milésimos (650 = 65%). */
    WAGE_TO_REVENUE_PERMILLE(higherIsBetter = false),

    /** Nível de saúde financeira como ordinal invertido (4 = HEALTHY). */
    FINANCIAL_HEALTH_LEVEL(higherIsBetter = true),

    /** Minutos de jogadores da base/sub-20 no profissional na temporada. */
    YOUTH_MINUTES(higherIsBetter = true),

    /** Jovens promovidos ao elenco profissional na temporada. */
    YOUTH_PROMOTIONS(higherIsBetter = true),

    /** Familiaridade do elenco com o preset vigente, 0..100. */
    PRESET_FAMILIARITY(higherIsBetter = true),

    /** Percentual de jogos da temporada usando o preset declarado, 0..100. */
    PRESET_USAGE_PERCENT(higherIsBetter = true),
}

/** Estado de um objetivo-contrato. */
enum class BoardObjectiveStatus {
    IN_PROGRESS,
    MET,
    EXCEEDED,
    FAILED,
    ;

    val isResolved: Boolean get() = this != IN_PROGRESS
}

/**
 * Consequência declarada do objetivo, conhecida desde a assinatura do
 * contrato: o que acontece com orçamento, paciência e reputação se ele for
 * cumprido, superado ou falhado. Valores de orçamento em euros (negativo =
 * corte). A confiança também reage na resolução, por regra do motor
 * proporcional ao peso — não é campo daqui para o contrato não prometer
 * confiança como moeda.
 */
data class BoardObjectiveConsequence(
    val budgetDeltaEurOnMet: Long = 0L,
    val budgetDeltaEurOnExceeded: Long = 0L,
    val budgetDeltaEurOnFailed: Long = 0L,
    val patienceDeltaOnMet: Int = 0,
    val patienceDeltaOnExceeded: Int = 0,
    val patienceDeltaOnFailed: Int = 0,
    val reputationDeltaOnMet: Int = 0,
    val reputationDeltaOnExceeded: Int = 0,
    val reputationDeltaOnFailed: Int = 0,
) {
    init {
        require(patienceDeltaOnMet in -30..30) { "BoardObjectiveConsequence.patienceDeltaOnMet fora de -30..30" }
        require(patienceDeltaOnExceeded in -30..30) {
            "BoardObjectiveConsequence.patienceDeltaOnExceeded fora de -30..30"
        }
        require(patienceDeltaOnFailed in -30..30) {
            "BoardObjectiveConsequence.patienceDeltaOnFailed fora de -30..30"
        }
        require(reputationDeltaOnMet in -10..10) { "BoardObjectiveConsequence.reputationDeltaOnMet fora de -10..10" }
        require(reputationDeltaOnExceeded in -10..10) {
            "BoardObjectiveConsequence.reputationDeltaOnExceeded fora de -10..10"
        }
        require(reputationDeltaOnFailed in -10..10) {
            "BoardObjectiveConsequence.reputationDeltaOnFailed fora de -10..10"
        }
    }

    /** Delta de orçamento declarado para um desfecho resolvido. */
    fun budgetDeltaEurFor(status: BoardObjectiveStatus): Long = when (status) {
        BoardObjectiveStatus.MET -> budgetDeltaEurOnMet
        BoardObjectiveStatus.EXCEEDED -> budgetDeltaEurOnExceeded
        BoardObjectiveStatus.FAILED -> budgetDeltaEurOnFailed
        BoardObjectiveStatus.IN_PROGRESS -> 0L
    }

    /** Delta de paciência declarado para um desfecho resolvido. */
    fun patienceDeltaFor(status: BoardObjectiveStatus): Int = when (status) {
        BoardObjectiveStatus.MET -> patienceDeltaOnMet
        BoardObjectiveStatus.EXCEEDED -> patienceDeltaOnExceeded
        BoardObjectiveStatus.FAILED -> patienceDeltaOnFailed
        BoardObjectiveStatus.IN_PROGRESS -> 0
    }

    /** Delta de reputação declarado para um desfecho resolvido. */
    fun reputationDeltaFor(status: BoardObjectiveStatus): Int = when (status) {
        BoardObjectiveStatus.MET -> reputationDeltaOnMet
        BoardObjectiveStatus.EXCEEDED -> reputationDeltaOnExceeded
        BoardObjectiveStatus.FAILED -> reputationDeltaOnFailed
        BoardObjectiveStatus.IN_PROGRESS -> 0
    }
}

/**
 * Objetivo-contrato da temporada.
 *
 * Semântica das metas, conforme [BoardObjectiveMetric.higherIsBetter]:
 * - maior é melhor: valor >= [stretchValue] = superado; >= [targetValue] =
 *   cumprido; abaixo = falhado (no prazo).
 * - menor é melhor (posição/folha): valor <= [stretchValue] = superado;
 *   <= [targetValue] = cumprido; acima = falhado (no prazo).
 *
 * [stretchValue] pode igualar [targetValue] (ex.: "título ou nada" prometido
 * na entrevista): nesse caso o valor exato conta como superado e não há
 * faixa de apenas cumprido.
 */
data class BoardObjective(
    /** ID estável e único no clube (ex.: "board-obj:7:2027:league_position"). */
    val id: String,
    val kind: BoardObjectiveKind,
    val metric: BoardObjectiveMetric,
    /** Competição do objetivo, quando ele é de uma competição específica. */
    val competitionId: CompetitionId? = null,
    /** Título legível para a UI (ex.: "Terminar entre os 4 primeiros"). */
    val title: String,
    /** Explicação legível de como a meta nasceu (força, reputação, pares). */
    val description: String = "",
    /** Meta numérica de cumprimento, na unidade da métrica. */
    val targetValue: Long,
    /** Meta numérica de superação, na unidade da métrica. */
    val stretchValue: Long,
    /** Peso relativo do objetivo na avaliação, 1..100. */
    val weight: Int,
    /** Ano em que a temporada do objetivo termina (ex.: 2027 = 2026/27). */
    val seasonYear: Int,
    val createdEpochDay: Long,
    /** Prazo de resolução (epochDay): estadual resolve antes da liga. */
    val deadlineEpochDay: Long,
    val status: BoardObjectiveStatus = BoardObjectiveStatus.IN_PROGRESS,
    val consequence: BoardObjectiveConsequence = BoardObjectiveConsequence(),
    /** Valor final apurado na resolução; `null` enquanto em curso. */
    val finalValue: Long? = null,
    /** Dia da resolução; `null` enquanto em curso. */
    val resolvedEpochDay: Long? = null,
) {
    init {
        require(id.isNotBlank()) { "BoardObjective.id vazio" }
        require(title.isNotBlank()) { "BoardObjective.title vazio (id=$id)" }
        require(weight in 1..100) { "BoardObjective.weight fora de 1..100: $weight (id=$id)" }
        require(seasonYear in 2000..2100) { "BoardObjective.seasonYear fora de 2000..2100: $seasonYear (id=$id)" }
        require(deadlineEpochDay >= createdEpochDay) {
            "BoardObjective.deadlineEpochDay antes da criação (id=$id)"
        }
        if (metric.higherIsBetter) {
            require(stretchValue >= targetValue) {
                "BoardObjective: stretch menor que target em métrica 'maior é melhor' (id=$id)"
            }
        } else {
            require(stretchValue <= targetValue) {
                "BoardObjective: stretch maior que target em métrica 'menor é melhor' (id=$id)"
            }
        }
        if (status.isResolved) {
            require(finalValue != null && resolvedEpochDay != null) {
                "BoardObjective resolvido sem valor final/dia de resolução (id=$id)"
            }
        } else {
            require(finalValue == null && resolvedEpochDay == null) {
                "BoardObjective em curso com valor final/dia de resolução (id=$id)"
            }
        }
    }
}

/** Causa registrada de uma mudança (ou manutenção auditada) de confiança. */
enum class BoardConfidenceCause {
    /** Respostas da entrevista com o presidente. */
    INTERVIEW,

    /** Resultados contra o esperado pela força do elenco. */
    MATCH_RESULTS,

    OBJECTIVE_MET,
    OBJECTIVE_EXCEEDED,
    OBJECTIVE_FAILED,

    /** Transição de saúde financeira / caixa. */
    FINANCES,

    /** Moral do vestiário e humor da torcida. */
    MORALE_FANS,

    /** Memória: confiança tende de volta ao nível neutro com o tempo. */
    MEMORY_DECAY,

    /** Avaliação periódica sem sinal novo além dos demais eventos. */
    PERIODIC_REVIEW,

    /** Avaliação de fim de temporada. */
    SEASON_REVIEW,

    /** Escalada da escada de consequência (aviso/ultimato/restrição). */
    PRESSURE_ESCALATION,

    /** Alívio da escada de consequência por recuperação. */
    PRESSURE_RELIEF,
}

/**
 * Evento do histórico da diretoria. A confiança **só** muda através de um
 * destes, com causa legível ([description]) e chave de origem ([sourceKey],
 * ex.: a chave da avaliação que o gerou). [key] é única no clube e é a
 * trava de idempotência do evento.
 */
data class BoardConfidenceEvent(
    val key: String,
    /** Chave de origem: avaliação, objetivo ou entrevista que gerou o evento. */
    val sourceKey: String,
    val epochDay: Long,
    val cause: BoardConfidenceCause,
    /** Causa legível para mensagens/notícias (PT-BR). */
    val description: String,
    val confidenceBefore: Int,
    val confidenceAfter: Int,
    val patienceDelta: Int = 0,
    val fanSupportDelta: Int = 0,
) {
    init {
        require(key.isNotBlank()) { "BoardConfidenceEvent.key vazia" }
        require(sourceKey.isNotBlank()) { "BoardConfidenceEvent.sourceKey vazia (key=$key)" }
        require(description.isNotBlank()) { "BoardConfidenceEvent.description vazia (key=$key)" }
        require(confidenceBefore in 0..100) {
            "BoardConfidenceEvent.confidenceBefore fora de 0..100: $confidenceBefore (key=$key)"
        }
        require(confidenceAfter in 0..100) {
            "BoardConfidenceEvent.confidenceAfter fora de 0..100: $confidenceAfter (key=$key)"
        }
        require(patienceDelta in -30..30) { "BoardConfidenceEvent.patienceDelta fora de -30..30 (key=$key)" }
        require(fanSupportDelta in -30..30) { "BoardConfidenceEvent.fanSupportDelta fora de -30..30 (key=$key)" }
    }

    /** Variação de confiança do evento (pode ser 0 em evento só de pressão). */
    val confidenceDelta: Int get() = confidenceAfter - confidenceBefore
}

/** Degrau da escada de consequência gradual da diretoria. */
enum class BoardPressureLevel {
    /** Sem pressão formal. */
    STABLE,

    /** Aviso formal: resultados precisam melhorar. */
    WARNING,

    /** Ultimato com prazo e meta mínima de confiança. */
    ULTIMATUM,

    /** Autonomia/orçamento reduzidos; treinador sob intervenção. */
    RESTRICTED_AUTONOMY,

    /** Diretoria recomenda a demissão; quem executa é o coordenador. */
    DISMISSAL_RECOMMENDED,
}

/**
 * Pressão vigente sobre o treinador. A escada sobe/desce **um degrau por
 * avaliação** — nunca salta de estável para demissão numa avaliação só.
 */
data class BoardPressureState(
    val level: BoardPressureLevel = BoardPressureLevel.STABLE,
    /** Dia em que o degrau atual começou (epochDay); -1 = desde a criação. */
    val sinceEpochDay: Long = -1L,
    /** Prazo do ultimato (epochDay); só no degrau [BoardPressureLevel.ULTIMATUM]. */
    val ultimatumDeadlineEpochDay: Long? = null,
    /** Confiança mínima a recuperar até o prazo do ultimato, 0..100. */
    val ultimatumMinConfidence: Int? = null,
    /** Corte percentual de orçamento vigente sob restrição, 0..50. */
    val budgetRestrictionPercent: Int = 0,
    /** Motivo legível do degrau atual. */
    val reason: String = "",
) {
    init {
        require(budgetRestrictionPercent in 0..50) {
            "BoardPressureState.budgetRestrictionPercent fora de 0..50: $budgetRestrictionPercent"
        }
        if (level == BoardPressureLevel.ULTIMATUM) {
            require(ultimatumDeadlineEpochDay != null && ultimatumMinConfidence != null) {
                "BoardPressureState: ultimato sem prazo/meta"
            }
            require(ultimatumMinConfidence in 0..100) {
                "BoardPressureState.ultimatumMinConfidence fora de 0..100: $ultimatumMinConfidence"
            }
        } else {
            require(ultimatumDeadlineEpochDay == null && ultimatumMinConfidence == null) {
                "BoardPressureState: prazo/meta de ultimato fora do degrau ULTIMATUM"
            }
        }
        if (budgetRestrictionPercent > 0) {
            require(
                level == BoardPressureLevel.RESTRICTED_AUTONOMY ||
                    level == BoardPressureLevel.DISMISSAL_RECOMMENDED,
            ) { "BoardPressureState: restrição de orçamento fora dos degraus de restrição" }
        }
    }
}

/** Contexto da entrevista: mesmo modelo serve à chegada e à contratação. */
enum class BoardInterviewContext {
    /** Entrevista inicial, ao assumir o clube no começo da carreira. */
    INITIAL,

    /** Entrevista de contratação, ao trocar de clube no meio da carreira. */
    HIRING,
}

enum class BoardInterviewStatus {
    PENDING,
    COMPLETED,
}

/** Resposta registrada de uma pergunta da entrevista. */
data class BoardInterviewAnswer(
    val questionId: String,
    val optionId: String,
) {
    init {
        require(questionId.isNotBlank()) { "BoardInterviewAnswer.questionId vazio" }
        require(optionId.isNotBlank()) { "BoardInterviewAnswer.optionId vazio (pergunta=$questionId)" }
    }
}

/**
 * Entrevista com o presidente deste clube: pendente ou respondida (uma vez
 * só). A variação brasileira é marcada por [stateCompetitionId]: o
 * presidente apresenta o estadual e a expectativa sobre ele vira objetivo.
 */
data class BoardInterviewState(
    val status: BoardInterviewStatus = BoardInterviewStatus.PENDING,
    val context: BoardInterviewContext = BoardInterviewContext.INITIAL,
    val answers: List<BoardInterviewAnswer> = emptyList(),
    val completedEpochDay: Long? = null,
    /** Estadual apresentado na entrevista (clube brasileiro); `null` = sem variação. */
    val stateCompetitionId: CompetitionId? = null,
) {
    init {
        require(answers.map { it.questionId }.distinct().size == answers.size) {
            "BoardInterviewState.answers com pergunta duplicada"
        }
        if (status == BoardInterviewStatus.COMPLETED) {
            require(answers.isNotEmpty()) { "BoardInterviewState concluída sem respostas" }
            require(completedEpochDay != null) { "BoardInterviewState concluída sem dia" }
        } else {
            require(answers.isEmpty()) { "BoardInterviewState pendente com respostas" }
            require(completedEpochDay == null) { "BoardInterviewState pendente com dia de conclusão" }
        }
    }
}

/** Tema de uma pergunta da entrevista com o presidente. */
enum class BoardInterviewTopic {
    AMBITION,
    PLAYING_STYLE,
    YOUTH,
    FINANCES,
    SQUAD_MARKET,
    FANS,
    PRESSURE,
    STAFF_STRUCTURE,
    LONG_TERM,
    DISCIPLINE,

    /** Variação brasileira: expectativa sobre o campeonato estadual. */
    STATE_CHAMPIONSHIP,
}

/**
 * Efeitos determinísticos de uma opção da entrevista. Orçamento é declarado
 * em **semanas de receita** do clube para a mesma resposta valer num clube
 * rico e num pobre; o motor converte para euros com a receita informada.
 */
data class BoardInterviewEffects(
    val confidenceDelta: Int = 0,
    val patienceDelta: Int = 0,
    val ambitionDelta: Int = 0,
    val budgetDeltaWeeksOfRevenue: Int = 0,
    val fanSupportDelta: Int = 0,
    val moraleDelta: Int = 0,
) {
    init {
        require(confidenceDelta in -20..20) { "BoardInterviewEffects.confidenceDelta fora de -20..20" }
        require(patienceDelta in -20..20) { "BoardInterviewEffects.patienceDelta fora de -20..20" }
        require(ambitionDelta in -20..20) { "BoardInterviewEffects.ambitionDelta fora de -20..20" }
        require(budgetDeltaWeeksOfRevenue in -8..8) {
            "BoardInterviewEffects.budgetDeltaWeeksOfRevenue fora de -8..8"
        }
        require(fanSupportDelta in -20..20) { "BoardInterviewEffects.fanSupportDelta fora de -20..20" }
        require(moraleDelta in -20..20) { "BoardInterviewEffects.moraleDelta fora de -20..20" }
    }
}

/** Opção de resposta de uma pergunta da entrevista, com efeitos reais. */
data class BoardInterviewOption(
    val id: String,
    /** Texto da resposta do treinador, legível para a UI. */
    val label: String,
    val effects: BoardInterviewEffects = BoardInterviewEffects(),
    /**
     * Só na pergunta do estadual: posição-alvo prometida (1 = campeão).
     * Gera/substitui o objetivo estadual coerente com a promessa.
     */
    val stateChampionshipTargetPosition: Int? = null,
) {
    init {
        require(id.isNotBlank()) { "BoardInterviewOption.id vazio" }
        require(label.isNotBlank()) { "BoardInterviewOption.label vazio (id=$id)" }
        if (stateChampionshipTargetPosition != null) {
            require(stateChampionshipTargetPosition >= 1) {
                "BoardInterviewOption.stateChampionshipTargetPosition deve ser >= 1 (id=$id)"
            }
        }
    }
}

/** Pergunta da entrevista como dado: enunciado do presidente + opções. */
data class BoardInterviewQuestion(
    val id: String,
    val topic: BoardInterviewTopic,
    /** Enunciado do presidente, legível para a UI (conversa). */
    val prompt: String,
    val options: List<BoardInterviewOption>,
) {
    init {
        require(id.isNotBlank()) { "BoardInterviewQuestion.id vazio" }
        require(prompt.isNotBlank()) { "BoardInterviewQuestion.prompt vazio (id=$id)" }
        require(options.size >= 2) { "BoardInterviewQuestion com menos de 2 opções (id=$id)" }
        require(options.map { it.id }.distinct().size == options.size) {
            "BoardInterviewQuestion.options com id duplicado (id=$id)"
        }
    }
}

/**
 * Efeitos estruturados e auditáveis devolvidos pelo motor para o
 * coordenador aplicar fora da diretoria: orçamento e folha nas finanças
 * (ledger com [ledgerKey]), moral em [ClubCareerState.morale], reputação
 * onde a reputação dinâmica viver. Confiança/paciência/torcida já vêm
 * aplicadas no [BoardState] devolvido; os deltas aqui são o recibo.
 */
data class BoardEffects(
    /** Chave única de ledger/evento para lançamento idempotente. */
    val ledgerKey: String,
    /** Descrição legível do efeito (PT-BR). */
    val description: String,
    val budgetDeltaEur: Long = 0L,
    val wageBudgetDeltaWeeklyEur: Long = 0L,
    val confidenceDelta: Int = 0,
    val patienceDelta: Int = 0,
    val ambitionDelta: Int = 0,
    val reputationDelta: Int = 0,
    val fanSupportDelta: Int = 0,
    val moraleDelta: Int = 0,
) {
    init {
        require(ledgerKey.isNotBlank()) { "BoardEffects.ledgerKey vazia" }
        require(description.isNotBlank()) { "BoardEffects.description vazia (key=$ledgerKey)" }
    }
}

/**
 * Estado da diretoria de um clube: confiança, paciência, ambição, apoio da
 * torcida, objetivos da temporada, histórico de eventos, entrevista,
 * pressão gradual e marcas de avaliação processada (idempotência).
 *
 * [confidence] é a fonte da verdade da confiança neste sistema; o
 * coordenador espelha em [ClubCareerState.boardConfidence] ao integrar.
 */
data class BoardState(
    val clubId: ClubId,
    /** Confiança da diretoria no treinador, 0..100. Só muda por evento. */
    val confidence: Int = 55,
    /** Paciência da diretoria, 0..100: amortece queda e adia a escada. */
    val patience: Int = 55,
    /** Ambição da diretoria, 0..100: clube grande cobra mais cedo. */
    val ambition: Int = 50,
    /** Apoio da torcida ao treinador/projeto, 0..100. */
    val fanSupport: Int = 55,
    /** Ano em que a temporada vigente termina (ex.: 2027 = 2026/27). */
    val seasonYear: Int,
    /** Objetivos-contrato da temporada (resolvidos ficam para auditoria). */
    val objectives: List<BoardObjective> = emptyList(),
    /** Histórico de eventos de confiança/pressão, em ordem cronológica. */
    val confidenceHistory: List<BoardConfidenceEvent> = emptyList(),
    val interview: BoardInterviewState = BoardInterviewState(),
    val pressure: BoardPressureState = BoardPressureState(),
    /**
     * Chaves de avaliação já processadas, em ordem. Reprocessar a mesma
     * chave é no-op auditado (idempotência), nunca efeito dobrado.
     */
    val processedEvaluationKeys: List<String> = emptyList(),
    /** Dia da última avaliação processada; -1 = nenhuma. */
    val lastEvaluationEpochDay: Long = -1L,
    /** Última saúde financeira vista, para detectar transição de escada. */
    val lastFinancialHealth: FinancialHealth? = null,
) {
    init {
        require(confidence in 0..100) { "BoardState.confidence fora de 0..100: $confidence (id=${clubId.value})" }
        require(patience in 0..100) { "BoardState.patience fora de 0..100: $patience (id=${clubId.value})" }
        require(ambition in 0..100) { "BoardState.ambition fora de 0..100: $ambition (id=${clubId.value})" }
        require(fanSupport in 0..100) { "BoardState.fanSupport fora de 0..100: $fanSupport (id=${clubId.value})" }
        require(seasonYear in 2000..2100) { "BoardState.seasonYear fora de 2000..2100: $seasonYear" }
        requireDistinctBy(
            objectives,
            { "BoardState.objectives com id duplicado (id=${clubId.value})" },
        ) { it.id }
        historyCache.check(confidenceHistory, confidenceHistory.size) {
            requireDistinctBy(
                confidenceHistory,
                {
                    "BoardState.confidenceHistory com chave duplicada " +
                        "(id=${clubId.value})"
                },
            ) { it.key }
        }
        processedKeysCache.check(
            processedEvaluationKeys, processedEvaluationKeys.size,
        ) {
            requireDistinctBy(
                processedEvaluationKeys,
                {
                    "BoardState.processedEvaluationKeys com chave duplicada " +
                        "(id=${clubId.value})"
                },
            ) { it }
            require(processedEvaluationKeys.none { it.isBlank() }) {
                "BoardState.processedEvaluationKeys com chave vazia (id=${clubId.value})"
            }
        }
    }

    private companion object {
        // Uma diretoria por clube: anel cobre as cópias intercaladas.
        val historyCache = ValidationCache(capacity = 32)
        val processedKeysCache = ValidationCache(capacity = 32)
    }

    /** Objetivo vigente/resolvido por ID, se existir. */
    fun objective(id: String): BoardObjective? = objectives.firstOrNull { it.id == id }

    /** Objetivos ainda em curso. */
    val openObjectives: List<BoardObjective>
        get() = objectives.filter { it.status == BoardObjectiveStatus.IN_PROGRESS }
}
