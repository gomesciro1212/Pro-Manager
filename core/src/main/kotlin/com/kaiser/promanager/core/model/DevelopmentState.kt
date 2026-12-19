package com.kaiser.promanager.core.model

/**
 * Estado persistido de treino, categoria de base e scout.
 *
 * Estes sistemas compartilham o mesmo estado de carreira e o mesmo save:
 * o scout estima potencial/atributos sem revelar a verdade interna, a base
 * forma jovens no preset do clube e o treino desenvolve atributos atuais
 * separados da base imutável. Overall continua exato em
 * [PlayerCareerState.currentOverall]; incerteza existe só nas estimativas.
 */

enum class TrainingFocus {
    BALANCED,
    TACTICAL_PRESET,
    TECHNICAL,
    PHYSICAL,
    MENTAL,
    FINISHING,
    DEFENDING,
    GOALKEEPING,
    RECOVERY,
}

enum class TrainingIntensity(val loadPoints: Int) {
    LOW(35),
    MODERATE(60),
    HIGH(85),
    VERY_HIGH(110),
}

data class IndividualTrainingFocus(
    val playerId: PlayerId,
    val focus: TrainingFocus,
    /** Ajuste individual de intensidade, -2..2 degraus sobre o coletivo. */
    val intensityOffset: Int = 0,
) {
    init {
        require(intensityOffset in -2..2) {
            "IndividualTrainingFocus.intensityOffset fora de -2..2: $intensityOffset"
        }
    }
}

data class WeeklyTrainingPlan(
    val clubId: ClubId,
    /** Segunda-feira da semana, em epochDay. */
    val weekStartEpochDay: Long,
    val collectiveFocus: TrainingFocus = TrainingFocus.TACTICAL_PRESET,
    val intensity: TrainingIntensity = TrainingIntensity.MODERATE,
    /** Preset que o plano treina; normalmente o preset vigente do clube. */
    val presetId: String,
    val individualFocuses: List<IndividualTrainingFocus> = emptyList(),
    /** Verdadeiro quando o auxiliar preparou e o usuário não alterou. */
    val preparedByAssistant: Boolean = true,
) {
    init {
        require(presetId.isNotBlank()) { "WeeklyTrainingPlan.presetId vazio" }
        require(individualFocuses.map { it.playerId }.distinct().size == individualFocuses.size) {
            "WeeklyTrainingPlan com foco individual duplicado"
        }
    }
}

enum class TrainingReportFlag {
    EVOLVED,
    DECLINED,
    AT_PHYSICAL_LIMIT,
    INJURY_RISK,
    STAGNATED_NO_MINUTES,
    RECOVERED,
    TACTICAL_FAMILIARITY_UP,
}

data class TrainingReportEntry(
    val playerId: PlayerId,
    val overallBefore: Int,
    val overallAfter: Int,
    val fatigueBefore: Int,
    val fatigueAfter: Int,
    val loadPoints: Int,
    val flags: Set<TrainingReportFlag> = emptySet(),
    val reason: String = "",
) {
    init {
        require(overallBefore in 1..99 && overallAfter in 1..99) {
            "TrainingReportEntry overall fora de 1..99"
        }
        require(fatigueBefore in 0..100 && fatigueAfter in 0..100) {
            "TrainingReportEntry fadiga fora de 0..100"
        }
        require(loadPoints >= 0) { "TrainingReportEntry.loadPoints negativo" }
    }
}

data class WeeklyTrainingReport(
    val clubId: ClubId,
    val weekStartEpochDay: Long,
    val entries: List<TrainingReportEntry> = emptyList(),
    val summary: String = "",
) {
    init {
        require(entries.map { it.playerId }.distinct().size == entries.size) {
            "WeeklyTrainingReport com jogador duplicado"
        }
    }
}

/**
 * Estrutura e comissão que afetam treino/base. Qualidades são 1..100;
 * níveis de instalação são 1..5. Custos semanais entram no ledger.
 */
data class ClubDevelopmentState(
    val clubId: ClubId,
    val academyLevel: Int = 3,
    val trainingFacilitiesLevel: Int = 3,
    val assistantQuality: Int = 60,
    val youthCoachQuality: Int = 60,
    val fitnessCoachQuality: Int = 60,
    val academyInvestmentWeeklyEur: Long = 0L,
    val lastAcademyIntakeSeasonYear: Int = 0,
) {
    init {
        require(academyLevel in 1..5) { "ClubDevelopmentState.academyLevel fora de 1..5" }
        require(trainingFacilitiesLevel in 1..5) {
            "ClubDevelopmentState.trainingFacilitiesLevel fora de 1..5"
        }
        require(assistantQuality in 1..100) { "assistantQuality fora de 1..100" }
        require(youthCoachQuality in 1..100) { "youthCoachQuality fora de 1..100" }
        require(fitnessCoachQuality in 1..100) { "fitnessCoachQuality fora de 1..100" }
        require(academyInvestmentWeeklyEur >= 0L) {
            "academyInvestmentWeeklyEur negativo"
        }
        require(lastAcademyIntakeSeasonYear == 0 || lastAcademyIntakeSeasonYear in 2000..2100) {
            "lastAcademyIntakeSeasonYear inválido"
        }
    }
}

enum class YouthOrigin { GENERATED, REAL_DATABASE }

enum class YouthStatus { ACADEMY, PROMOTED, LOANED, RELEASED }

data class YouthPlayerState(
    val playerId: PlayerId,
    /** Clube formador/dono; empréstimo não apaga a origem. */
    val academyClubId: ClubId,
    val intakeSeasonYear: Int,
    val origin: YouthOrigin,
    val status: YouthStatus = YouthStatus.ACADEMY,
    /** Faixa de potencial mostrada ao usuário; verdade interna fica no estado. */
    val estimatedPotentialLow: Int,
    val estimatedPotentialHigh: Int,
    /** Expectativa de carreira 0..100: minutos/papel que o jovem espera. */
    val careerExpectation: Int = 50,
    /** Minutos profissionais acumulados na carreira, incluindo empréstimo. */
    val professionalMinutes: Int = 0,
    /** Score interno de desenvolvimento, 0..1000. */
    val developmentScoreMilli: Int = 500,
    val promotedEpochDay: Long = -1L,
) {
    init {
        require(intakeSeasonYear in 2000..2100) { "YouthPlayerState.intakeSeasonYear inválido" }
        require(estimatedPotentialLow in 1..99 && estimatedPotentialHigh in estimatedPotentialLow..99) {
            "YouthPlayerState faixa de potencial inválida"
        }
        require(careerExpectation in 0..100) { "careerExpectation fora de 0..100" }
        require(professionalMinutes >= 0) { "professionalMinutes negativo" }
        require(developmentScoreMilli in 0..1000) { "developmentScoreMilli fora de 0..1000" }
    }
}

data class AcademyIntakeRecord(
    val clubId: ClubId,
    val seasonYear: Int,
    val playerIds: List<PlayerId>,
    val generatedCount: Int,
    val promotedCount: Int = 0,
    val releasedCount: Int = 0,
) {
    init {
        require(seasonYear in 2000..2100) { "AcademyIntakeRecord.seasonYear inválido" }
        require(playerIds.distinct().size == playerIds.size) {
            "AcademyIntakeRecord com jogador duplicado"
        }
        require(generatedCount >= 0 && promotedCount >= 0 && releasedCount >= 0) {
            "AcademyIntakeRecord contagem negativa"
        }
    }
}

data class AcademyState(
    val youth: Map<PlayerId, YouthPlayerState> = emptyMap(),
    val intakes: List<AcademyIntakeRecord> = emptyList(),
    /** Sequência monotônica dos IDs gerados; nunca reutiliza ID. */
    val nextGeneratedSequence: Long = 1L,
) {
    init {
        require(nextGeneratedSequence >= 1L) { "AcademyState.nextGeneratedSequence inválida" }
        youthCache.check(youth, youth.size) {
            for ((key, value) in youth) {
                require(key == value.playerId) {
                    "AcademyState.youth chave ${key.value} != playerId ${value.playerId.value}"
                }
            }
        }
    }

    private companion object {
        val youthCache = ValidationCache()
    }
}

enum class ScoutSpecialty {
    GENERAL,
    YOUTH,
    GOALKEEPERS,
    DEFENDERS,
    MIDFIELDERS,
    ATTACKERS,
    TACTICAL_FIT,
}

data class ScoutState(
    val scoutId: String,
    val clubId: ClubId,
    val name: String,
    /** Nível 1..5; influencia velocidade e precisão das estimativas. */
    val level: Int,
    val specialty: ScoutSpecialty = ScoutSpecialty.GENERAL,
    /** Região principal de atuação, código livre do pacote de dados. */
    val regionCode: String = "WORLD",
    val weeklyWageEur: Long,
    val contractUntilSeasonYear: Int,
) {
    init {
        require(scoutId.isNotBlank()) { "ScoutState.scoutId vazio" }
        require(name.isNotBlank()) { "ScoutState.name vazio" }
        require(level in 1..5) { "ScoutState.level fora de 1..5: $level" }
        require(regionCode.isNotBlank()) { "ScoutState.regionCode vazio" }
        require(weeklyWageEur >= 0L) { "ScoutState.weeklyWageEur negativo" }
        require(contractUntilSeasonYear in 2000..2100) {
            "ScoutState.contractUntilSeasonYear inválido"
        }
    }
}

data class ScoutMissionState(
    val missionId: String,
    val clubId: ClubId,
    val scoutId: String,
    val regionCode: String = "WORLD",
    val position: Position? = null,
    val specialty: ScoutSpecialty = ScoutSpecialty.GENERAL,
    val startedEpochDay: Long,
    val endsEpochDay: Long,
    val targetPlayerIds: List<PlayerId> = emptyList(),
    val completed: Boolean = false,
) {
    init {
        require(missionId.isNotBlank() && scoutId.isNotBlank()) { "ScoutMissionState id vazio" }
        require(regionCode.isNotBlank()) { "ScoutMissionState.regionCode vazio" }
        require(endsEpochDay >= startedEpochDay) { "ScoutMissionState termina antes de começar" }
        require(targetPlayerIds.distinct().size == targetPlayerIds.size) {
            "ScoutMissionState alvo duplicado"
        }
    }
}

data class EstimateRange(
    val low: Int,
    val high: Int,
) {
    init {
        require(low in 1..99 && high in low..99) { "EstimateRange inválida: $low..$high" }
    }

    val width: Int get() = high - low
    val midpoint: Double get() = (low + high) / 2.0
}

/**
 * Conhecimento que um clube tem de um jogador. A estimativa é derivada
 * deste conhecimento; sem observação ela é larga e nunca expõe a verdade.
 */
data class PlayerKnowledgeState(
    val clubId: ClubId,
    val playerId: PlayerId,
    /** Conhecimento acumulado, 0..1000. Decai com o tempo sem observar. */
    val knowledgeMilli: Int = 0,
    val observations: Int = 0,
    val lastObservedEpochDay: Long = -1L,
    val estimatedPotential: EstimateRange,
    /** Estimativas por nome estável de atributo, ex.: "finishing". */
    val estimatedAttributes: Map<String, EstimateRange> = emptyMap(),
    /** Confiança do relatório, 0..100. */
    val confidence: Int = 0,
    /** Encaixe estimado no preset do clube, 0..100; null = sem leitura. */
    val presetFit: Int? = null,
) {
    init {
        require(knowledgeMilli in 0..1000) { "knowledgeMilli fora de 0..1000" }
        require(observations >= 0) { "observations negativo" }
        require(confidence in 0..100) { "confidence fora de 0..100" }
        if (presetFit != null) require(presetFit in 0..100) { "presetFit fora de 0..100" }
        require(estimatedAttributes.keys.all { it.isNotBlank() }) {
            "estimatedAttributes com chave vazia"
        }
    }

    /** Chave estável, computada uma vez (validação de cópia lê sempre). */
    val key: String = "${clubId.value}:${playerId.value}"
}

enum class ScoutRecommendation { MONITOR, SHORTLIST, SIGN, AVOID }

data class ScoutReportState(
    val reportId: String,
    val clubId: ClubId,
    val playerId: PlayerId,
    val scoutId: String,
    val createdEpochDay: Long,
    /** Overall exato no momento do relatório, sempre visível. */
    val overall: Int,
    val estimatedPotential: EstimateRange,
    val estimatedAttributes: Map<String, EstimateRange> = emptyMap(),
    val confidence: Int,
    val presetFit: Int,
    val recommendation: ScoutRecommendation,
    val summary: String = "",
) {
    init {
        require(reportId.isNotBlank() && scoutId.isNotBlank()) { "ScoutReportState id vazio" }
        require(overall in 1..99) { "ScoutReportState.overall fora de 1..99" }
        require(confidence in 0..100 && presetFit in 0..100) {
            "ScoutReportState confiança/encaixe fora de 0..100"
        }
    }
}

data class ShortlistEntryState(
    val clubId: ClubId,
    val playerId: PlayerId,
    val addedEpochDay: Long,
    /** Prioridade 1..5, maior é mais urgente. */
    val priority: Int = 3,
    val note: String = "",
) {
    init {
        require(priority in 1..5) { "ShortlistEntryState.priority fora de 1..5" }
    }

    /** Chave estável, computada uma vez (validação de cópia lê sempre). */
    val key: String = "${clubId.value}:${playerId.value}"
}

data class ScoutingState(
    val scouts: Map<String, ScoutState> = emptyMap(),
    val missions: Map<String, ScoutMissionState> = emptyMap(),
    /** Chave "clubId:playerId". */
    val knowledge: Map<String, PlayerKnowledgeState> = emptyMap(),
    val reports: List<ScoutReportState> = emptyList(),
    val shortlist: Map<String, ShortlistEntryState> = emptyMap(),
    val nextScoutSequence: Long = 1L,
    val nextMissionSequence: Long = 1L,
    val nextReportSequence: Long = 1L,
) {
    init {
        require(nextScoutSequence >= 1L && nextMissionSequence >= 1L && nextReportSequence >= 1L) {
            "ScoutingState sequência inválida"
        }
        scoutsCache.check(scouts, scouts.size) {
            for ((key, value) in scouts) {
                require(key == value.scoutId) { "scouts chave divergente" }
            }
        }
        missionsCache.check(missions, missions.size) {
            for ((key, value) in missions) {
                require(key == value.missionId) { "missions chave divergente" }
            }
        }
        knowledgeCache.check(knowledge, knowledge.size) {
            for ((key, value) in knowledge) {
                require(key == value.key) { "knowledge chave divergente" }
            }
        }
        shortlistCache.check(shortlist, shortlist.size) {
            for ((key, value) in shortlist) {
                require(key == value.key) { "shortlist chave divergente" }
            }
        }
        reportsCache.checkDistinct(
            reports,
            { "ScoutingState relatório duplicado" },
        ) { it.reportId }
    }

    internal companion object {
        private val scoutsCache = ValidationCache()
        private val missionsCache = ValidationCache()
        private val knowledgeCache = ValidationCache()
        private val shortlistCache = ValidationCache()
        private val reportsCache = ValidationCache()

        /**
         * Marca o conhecimento como já validado (chave = `value.key`)
         * sem varrer o mapa de novo. Só para mapa derivado de um já
         * validado substituindo/podando entradas cuja chave continua
         * sendo a do valor — invariante preservada por construção.
         */
        internal fun markKnowledgeValidated(
            knowledge: Map<String, PlayerKnowledgeState>,
        ) {
            knowledgeCache.markValidated(knowledge, knowledge.size)
        }

        /** Idem para missões: substituição/poda em mapa já validado. */
        internal fun markMissionsValidated(
            missions: Map<String, ScoutMissionState>,
        ) {
            missionsCache.markValidated(missions, missions.size)
        }
    }
}

data class DevelopmentState(
    val trainingPlans: Map<ClubId, WeeklyTrainingPlan> = emptyMap(),
    val trainingReports: List<WeeklyTrainingReport> = emptyList(),
    val clubs: Map<ClubId, ClubDevelopmentState> = emptyMap(),
    val academy: AcademyState = AcademyState(),
    val scouting: ScoutingState = ScoutingState(),
    /** Semanas já processadas, chave "clubId:weekStartEpochDay". */
    val processedTrainingWeeks: Set<String> = emptySet(),
    /** Fornadas já processadas, chave "clubId:seasonYear". */
    val processedAcademyIntakes: Set<String> = emptySet(),
    /** Último dia em que custos/conhecimento foram processados. */
    val lastProcessedEpochDay: Long = -1L,
    /** Segunda-feira da semana de minutos em curso; -1 = nenhuma. */
    val currentWeekStartEpochDay: Long = -1L,
    /** Minutos profissionais da semana em curso, por jogador. */
    val currentWeekMinutes: Map<PlayerId, Int> = emptyMap(),
    /** Minutos das últimas semanas fechadas (mais recente primeiro, máx. 3). */
    val recentWeekMinutes: List<Map<PlayerId, Int>> = emptyList(),
) {
    init {
        plansCache.check(trainingPlans, trainingPlans.size) {
            for ((key, value) in trainingPlans) {
                require(key == value.clubId) { "trainingPlans chave divergente" }
            }
        }
        clubsCache.check(clubs, clubs.size) {
            for ((key, value) in clubs) {
                require(key == value.clubId) { "DevelopmentState.clubs chave divergente" }
            }
        }
        reportsCache.checkDistinct(
            trainingReports,
            { "DevelopmentState relatório de treino duplicado" },
        ) { "${it.clubId.value}:${it.weekStartEpochDay}" }
        require(recentWeekMinutes.size <= 3) {
            "DevelopmentState.recentWeekMinutes acima de 3 semanas"
        }
        minutesCache.check2(
            currentWeekMinutes, currentWeekMinutes.size,
            recentWeekMinutes, recentWeekMinutes.size,
        ) {
            for (minutes in listOf(currentWeekMinutes) + recentWeekMinutes) {
                require(minutes.values.all { it in 0..600 }) {
                    "DevelopmentState minutos semanais fora de 0..600"
                }
            }
        }
    }

    private companion object {
        val plansCache = ValidationCache()
        val clubsCache = ValidationCache()
        val reportsCache = ValidationCache()
        val minutesCache = ValidationCache()
    }
}
