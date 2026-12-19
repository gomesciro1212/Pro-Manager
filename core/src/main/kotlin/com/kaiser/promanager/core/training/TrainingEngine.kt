package com.kaiser.promanager.core.training

import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.DevelopmentState
import com.kaiser.promanager.core.model.IndividualTrainingFocus
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.PlayingStyle
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.model.TrainingFocus
import com.kaiser.promanager.core.model.TrainingIntensity
import com.kaiser.promanager.core.model.TrainingReportEntry
import com.kaiser.promanager.core.model.TrainingReportFlag
import com.kaiser.promanager.core.model.WeeklyTrainingPlan
import com.kaiser.promanager.core.model.WeeklyTrainingReport
import com.kaiser.promanager.core.rng.DeterministicRng
import com.kaiser.promanager.core.staff.StaffEngine
import com.kaiser.promanager.core.text.PtBrFormat
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Treino semanal, carga única (treino + partida) e desenvolvimento.
 *
 * Contrato com o integrador:
 * - [prepareAssistantPlans] no início da semana deixa plano válido para
 *   todo clube com elenco (auxiliar competente por padrão; plano manual
 *   válido da mesma semana é respeitado). Controle manual é comando
 *   validado ([setManualPlan]) com erro tipado e sem mutar estado em erro.
 * - [recordMatchLoad] é chamado após cada partida com minutos/intensidade
 *   de quem jogou: alimenta a mesma carga aguda/crônica do treino. Fadiga e
 *   fitness da partida continuam sendo escritos pelo PeopleEngine; aqui a
 *   partida entra só como carga, para não cobrar duas vezes.
 * - [processDay] uma vez por dia: decaimento da carga e recuperação da
 *   frente de treino (o PeopleEngine recupera a parte dele e conta os dias
 *   de lesão; este motor nunca decrementa lesão).
 * - [processWeek]/[processWeekAllClubs] uma vez quando a semana fecha,
 *   idempotente por `processedTrainingWeeks`: repetir a mesma semana é
 *   no-op e devolve o estado intacto.
 * - Jogador e CPU pelas mesmas regras: nada aqui lê `currentClubId`.
 *   Ordem de processamento estável (clube, depois jogador, por ID) e
 *   sorteio de lesão pelo stream "training" do RNG da carreira, gravado de
 *   volta no snapshot — determinístico e reproduzível após save/load.
 *
 * Comissão técnica (só com `management.isInitialized`; sem gestão, o
 * comportamento é exatamente o anterior — um canal, um caminho):
 * - **Treinador de goleiros** é canal novo e entra aqui: multiplica o
 *   desenvolvimento semanal de quem é goleiro
 *   (`goalkeeperDevelopmentMilli`) e a especialidade redistribui os
 *   pesos de atributo (defesa de chute × distribuição) sem mudar a
 *   magnitude total — ver [processPlayerWeek].
 * - **Preparador físico**: a tolerância a carga
 *   (`fitnessLoadToleranceMilli`) entra só no limiar de fadiga que
 *   penaliza o desenvolvimento. Recuperação diária ([processDay]),
 *   mitigação da fadiga de treino e risco de lesão já respondem à
 *   qualidade sincronizada em `ClubDevelopmentState.fitnessCoachQuality`
 *   — multiplicador de staff nesses canais duplicaria a mesma qualidade.
 *   A fadiga gerada pela partida é canal do preparador no PeopleEngine.
 * - **Auxiliar e diretor de base** não ganham multiplicador aqui: plano
 *   do auxiliar, familiaridade e desenvolvimento de jovem (idade ≤22)
 *   já são dirigidos pelas qualidades sincronizadas
 *   (`assistantQuality`/`youthCoachQuality`). O canal próprio do diretor
 *   de base é a semana do jovem no AcademyEngine; a coesão do auxiliar é
 *   pós-partida, no PeopleEngine.
 *
 * Idade: [PlayerBase.age] é a idade da base; quem envelhece a carreira
 * passa `ages` com a idade corrente. Sem base e sem idade, vale 27
 * (regra genérica documentada, igual à do PeopleEngine). Minutos recentes:
 * `recentMinutes` é minutos nas últimas ~4 semanas; sem o mapa, deriva das
 * estatísticas da temporada (média por aparição × até 4 aparições).
 */
object TrainingEngine {

    // ---------------------------------------------------------------- tipos

    /** Contexto da semana de um clube, para o auxiliar dosar intensidade. */
    data class ClubWeekContext(
        /** Jogos do clube na semana do plano (0..4). */
        val matchesScheduled: Int = 1,
        /** Dias de descanso antes da semana começar (0..14). */
        val restDaysBeforeWeek: Int = 7,
    ) {
        init {
            require(matchesScheduled in 0..4) {
                "ClubWeekContext.matchesScheduled fora de 0..4: $matchesScheduled"
            }
            require(restDaysBeforeWeek in 0..14) {
                "ClubWeekContext.restDaysBeforeWeek fora de 0..14: $restDaysBeforeWeek"
            }
        }
    }

    /** Foco individual como comando (pode vir duplicado/fora da faixa: valida). */
    data class IndividualFocusCommand(
        val playerId: PlayerId,
        val focus: TrainingFocus,
        val intensityOffset: Int = 0,
    )

    /** Comando manual de plano semanal. Nada é aplicado sem validar tudo. */
    data class SetTrainingPlanCommand(
        val clubId: ClubId,
        /** Segunda-feira da semana, em epochDay. */
        val weekStartEpochDay: Long,
        val collectiveFocus: TrainingFocus,
        val intensity: TrainingIntensity,
        val presetId: String,
        val individualFocuses: List<IndividualFocusCommand> = emptyList(),
    )

    sealed class TrainingCommandError {
        data class ClubNotFound(val clubId: ClubId) : TrainingCommandError()
        data class ClubWithoutSquad(val clubId: ClubId) : TrainingCommandError()
        data class PlayerNotFound(val playerId: PlayerId) : TrainingCommandError()
        data class PlayerNotInClub(val playerId: PlayerId, val clubId: ClubId) :
            TrainingCommandError()

        data class WeekNotMonday(val weekStartEpochDay: Long) : TrainingCommandError()
        data class PastWeek(val weekStartEpochDay: Long, val currentWeekStartEpochDay: Long) :
            TrainingCommandError()

        data class WeekAlreadyProcessed(val clubId: ClubId, val weekStartEpochDay: Long) :
            TrainingCommandError()

        data class DuplicateIndividualFocus(val playerId: PlayerId) : TrainingCommandError()
        data class InvalidIntensityOffset(val playerId: PlayerId, val intensityOffset: Int) :
            TrainingCommandError()

        data class UnknownPreset(val presetId: String) : TrainingCommandError()
    }

    sealed class TrainingCommandResult {
        data class Success(val career: CareerState, val plan: WeeklyTrainingPlan) :
            TrainingCommandResult()

        data class Failure(val error: TrainingCommandError) : TrainingCommandResult()
    }

    /** Carga de partida de um jogador: minutos × intensidade do jogo. */
    data class MatchLoad(
        val playerId: PlayerId,
        val minutes: Int,
        /** 100 = jogo neutro; preset de pressão alta ~110, bloco baixo ~88. */
        val intensityPercent: Int = 100,
    )

    data class TrainingProcessResult(
        val career: CareerState,
        /** Relatórios gerados nesta chamada (vazio se tudo já processado). */
        val reports: List<WeeklyTrainingReport>,
        /** Clubes cuja semana já estava processada (no-op idempotente). */
        val alreadyProcessedClubIds: List<ClubId> = emptyList(),
    )

    // ------------------------------------------------------------- calendário

    /** Segunda-feira da semana que contém [epochDay]. */
    fun mondayOf(epochDay: Long): Long {
        // epochDay 0 = quinta-feira; segunda-feira tem floorMod(epochDay,7)==4.
        val mod = Math.floorMod(epochDay, 7L)
        val daysSinceMonday = Math.floorMod(mod - 4L, 7L)
        return epochDay - daysSinceMonday
    }

    fun isMonday(epochDay: Long): Boolean = Math.floorMod(epochDay, 7L) == 4L

    // --------------------------------------------------------------- auxiliar

    /**
     * Plano que o auxiliar prepara para o clube: foco coletivo ligado ao
     * preset vigente, intensidade dosada por congestionamento, fadiga média
     * e lesões, focos individuais para quem precisa (retorno de lesão,
     * limite físico, jovem em formação, baixa familiaridade, veterano).
     * Nunca usa VERY_HIGH: auxiliar competente não frita o elenco sozinho.
     * `null` se o clube não existe ou não tem elenco.
     */
    fun assistantPlan(
        career: CareerState,
        clubId: ClubId,
        weekStartEpochDay: Long,
        playerBases: Map<PlayerId, PlayerBase> = emptyMap(),
        context: ClubWeekContext = ClubWeekContext(),
        ages: Map<PlayerId, Int> = emptyMap(),
    ): WeeklyTrainingPlan? {
        val club = career.clubs[clubId] ?: return null
        val squad = squadOf(career, clubId)
        if (squad.isEmpty()) return null
        return assistantPlanFor(
            club, squad, developmentOf(career, clubId), clubId,
            weekStartEpochDay, playerBases, context, ages,
        )
    }

    /** Núcleo de [assistantPlan] com elenco já resolvido (lote semanal). */
    private fun assistantPlanFor(
        club: ClubCareerState,
        squad: List<PlayerCareerState>,
        development: ClubDevelopmentState,
        clubId: ClubId,
        weekStartEpochDay: Long,
        playerBases: Map<PlayerId, PlayerBase>,
        context: ClubWeekContext,
        ages: Map<PlayerId, Int>,
    ): WeeklyTrainingPlan {

        val avgFatigue = squad.map { it.accumulatedFatigue }.average()
        val injuredShare = squad.count { it.injury != null }.toDouble() / squad.size
        val avgFamiliarity = squad.map { it.tacticalFamiliarity }.average()

        var intensity = TrainingIntensity.MODERATE
        if (context.matchesScheduled == 0 && avgFatigue < 55.0 &&
            development.assistantQuality >= 45
        ) {
            intensity = TrainingIntensity.HIGH
        }
        if (avgFatigue <= 35.0 && context.matchesScheduled <= 1 &&
            development.assistantQuality >= 75 && injuredShare < 0.15
        ) {
            intensity = TrainingIntensity.HIGH
        }
        if (context.matchesScheduled >= 2 || context.restDaysBeforeWeek <= 3 ||
            avgFatigue >= 65.0 || injuredShare >= 0.35
        ) {
            intensity = TrainingIntensity.LOW
        }

        val collectiveFocus = when {
            avgFatigue >= 78.0 || injuredShare >= 0.4 -> {
                intensity = TrainingIntensity.LOW
                TrainingFocus.RECOVERY
            }
            avgFamiliarity < 70.0 -> TrainingFocus.TACTICAL_PRESET
            else -> when (Math.floorMod(weekStartEpochDay / 7L, 3L)) {
                0L -> TrainingFocus.TACTICAL_PRESET
                1L -> TrainingFocus.BALANCED
                else -> TrainingFocus.TECHNICAL
            }
        }

        val individualFocuses = assistantIndividualFocuses(squad, playerBases, ages)

        return WeeklyTrainingPlan(
            clubId = clubId,
            weekStartEpochDay = weekStartEpochDay,
            collectiveFocus = collectiveFocus,
            intensity = intensity,
            presetId = club.tacticalPresetId,
            individualFocuses = individualFocuses,
            preparedByAssistant = true,
        )
    }

    private fun assistantIndividualFocuses(
        squad: List<PlayerCareerState>,
        playerBases: Map<PlayerId, PlayerBase>,
        ages: Map<PlayerId, Int>,
    ): List<IndividualTrainingFocus> {
        // Prioridade: retorno de lesão > limite físico > jovem > familiaridade > veterano.
        val candidates = mutableListOf<Pair<Int, IndividualTrainingFocus>>()
        for (player in squad) {
            val age = ageOf(player, playerBases, ages)
            val base = playerBases[player.playerId]
            val injury = player.injury
            when {
                injury != null -> candidates += 0 to IndividualTrainingFocus(
                    player.playerId, TrainingFocus.RECOVERY, intensityOffset = -2,
                )
                player.accumulatedFatigue >= 75 || player.fitness <= 55 ->
                    candidates += 1 to IndividualTrainingFocus(
                        player.playerId, TrainingFocus.RECOVERY, intensityOffset = -2,
                    )
                age <= 21 || player.squadRole == SquadRole.YOUTH -> {
                    val focus = when (base?.primaryPosition?.line) {
                        PositionLine.GOALKEEPER -> TrainingFocus.GOALKEEPING
                        PositionLine.DEFENCE -> TrainingFocus.DEFENDING
                        PositionLine.MIDFIELD -> TrainingFocus.TECHNICAL
                        PositionLine.ATTACK -> TrainingFocus.FINISHING
                        null -> TrainingFocus.BALANCED
                    }
                    val offset = when {
                        player.accumulatedFatigue >= 60 -> -1
                        player.stats.appearances == 0 -> 1
                        else -> 0
                    }
                    candidates += 2 to IndividualTrainingFocus(player.playerId, focus, offset)
                }
                player.tacticalFamiliarity < 40 -> candidates += 3 to IndividualTrainingFocus(
                    player.playerId, TrainingFocus.TACTICAL_PRESET, intensityOffset = 0,
                )
                age >= 33 -> candidates += 4 to IndividualTrainingFocus(
                    player.playerId, TrainingFocus.PHYSICAL, intensityOffset = -1,
                )
                else -> Unit
            }
        }
        return candidates
            .sortedWith(compareBy({ it.first }, { it.second.playerId.value }))
            .take(TrainingCalibration.ASSISTANT_MAX_INDIVIDUAL_FOCUSES)
            .map { it.second }
            .sortedBy { it.playerId.value }
    }

    /**
     * Deixa plano válido para todo clube com elenco na semana: mantém plano
     * manual válido da mesma semana, substitui plano vencido/inválido pelo
     * do auxiliar e remove plano de clube sem elenco. Nunca deixa clube com
     * elenco sem plano, nem plano apontando para jogador que saiu.
     */
    fun prepareAssistantPlans(
        career: CareerState,
        weekStartEpochDay: Long,
        playerBases: Map<PlayerId, PlayerBase> = emptyMap(),
        contexts: Map<ClubId, ClubWeekContext> = emptyMap(),
        ages: Map<PlayerId, Int> = emptyMap(),
        knownPresetIds: Set<String> = TacticalPresets.ALL.map { it.id }.toSet(),
    ): CareerState {
        require(isMonday(weekStartEpochDay)) {
            "prepareAssistantPlans: weekStart não é segunda-feira: $weekStartEpochDay"
        }
        val plans = LinkedHashMap<ClubId, WeeklyTrainingPlan>()
        // Elencos agrupados uma vez: squadOf varria o mundo por clube
        // (e de novo dentro de assistantPlan).
        val squads = squadsByClub(career)
        for (clubId in career.clubs.keys.sortedBy { it.value }) {
            val squad = squads[clubId] ?: continue
            if (squad.isEmpty()) continue
            val existing = career.development.trainingPlans[clubId]
            // Semana já processada é história: não regenera plano dela
            // (preserva a idempotência de processWeekAllClubs).
            if (processedKey(clubId, weekStartEpochDay) in
                career.development.processedTrainingWeeks
            ) {
                if (existing != null) plans[clubId] = existing
                continue
            }
            val club = career.clubs.getValue(clubId)
            val keepManual = existing != null &&
                existing.weekStartEpochDay == weekStartEpochDay &&
                !existing.preparedByAssistant &&
                isPlanStillValid(existing, career, knownPresetIds + club.tacticalPresetId)
            plans[clubId] = if (keepManual && existing != null) {
                existing
            } else {
                assistantPlanFor(
                    club, squad, developmentOf(career, clubId), clubId,
                    weekStartEpochDay, playerBases,
                    contexts[clubId] ?: ClubWeekContext(), ages,
                )
            }
        }
        return career.copy(
            development = career.development.copy(trainingPlans = plans),
        )
    }

    private fun isPlanStillValid(
        plan: WeeklyTrainingPlan,
        career: CareerState,
        knownPresetIds: Set<String>,
    ): Boolean {
        if (plan.presetId !in knownPresetIds) return false
        return plan.individualFocuses.all { focus ->
            career.players[focus.playerId]?.clubId == plan.clubId
        }
    }

    // ---------------------------------------------------------------- manual

    /**
     * Aplica plano manual validado. Erro tipado não muta estado nenhum.
     * Preset válido: [knownPresetIds] (padrão: presets de fábrica) mais o
     * preset vigente do clube — preset customizado do usuário entra via
     * [knownPresetIds] quando o integrador o conhece.
     */
    fun setManualPlan(
        career: CareerState,
        command: SetTrainingPlanCommand,
        currentEpochDay: Long,
        knownPresetIds: Set<String> = TacticalPresets.ALL.map { it.id }.toSet(),
    ): TrainingCommandResult {
        val club = career.clubs[command.clubId]
            ?: return failure(TrainingCommandError.ClubNotFound(command.clubId))
        if (!isMonday(command.weekStartEpochDay)) {
            return failure(TrainingCommandError.WeekNotMonday(command.weekStartEpochDay))
        }
        val currentWeekStart = mondayOf(currentEpochDay)
        if (command.weekStartEpochDay < currentWeekStart) {
            return failure(
                TrainingCommandError.PastWeek(command.weekStartEpochDay, currentWeekStart),
            )
        }
        if (processedKey(command.clubId, command.weekStartEpochDay) in
            career.development.processedTrainingWeeks
        ) {
            return failure(
                TrainingCommandError.WeekAlreadyProcessed(
                    command.clubId, command.weekStartEpochDay,
                ),
            )
        }
        if (command.presetId !in knownPresetIds && command.presetId != club.tacticalPresetId) {
            return failure(TrainingCommandError.UnknownPreset(command.presetId))
        }
        val seen = HashSet<PlayerId>()
        for (focus in command.individualFocuses) {
            if (!seen.add(focus.playerId)) {
                return failure(TrainingCommandError.DuplicateIndividualFocus(focus.playerId))
            }
            if (focus.intensityOffset !in -2..2) {
                return failure(
                    TrainingCommandError.InvalidIntensityOffset(
                        focus.playerId, focus.intensityOffset,
                    ),
                )
            }
            val player = career.players[focus.playerId]
                ?: return failure(TrainingCommandError.PlayerNotFound(focus.playerId))
            if (player.clubId != command.clubId) {
                return failure(
                    TrainingCommandError.PlayerNotInClub(focus.playerId, command.clubId),
                )
            }
        }

        val plan = WeeklyTrainingPlan(
            clubId = command.clubId,
            weekStartEpochDay = command.weekStartEpochDay,
            collectiveFocus = command.collectiveFocus,
            intensity = command.intensity,
            presetId = command.presetId,
            individualFocuses = command.individualFocuses.map { focus ->
                IndividualTrainingFocus(focus.playerId, focus.focus, focus.intensityOffset)
            },
            preparedByAssistant = false,
        )
        val plans = career.development.trainingPlans + (command.clubId to plan)
        return TrainingCommandResult.Success(
            career = career.copy(
                development = career.development.copy(trainingPlans = plans),
            ),
            plan = plan,
        )
    }

    /** Volta o clube para o plano do auxiliar na semana (desfaz o manual). */
    fun useAssistantPlan(
        career: CareerState,
        clubId: ClubId,
        weekStartEpochDay: Long,
        currentEpochDay: Long,
        playerBases: Map<PlayerId, PlayerBase> = emptyMap(),
        context: ClubWeekContext = ClubWeekContext(),
        ages: Map<PlayerId, Int> = emptyMap(),
    ): TrainingCommandResult {
        if (clubId !in career.clubs) {
            return failure(TrainingCommandError.ClubNotFound(clubId))
        }
        if (!isMonday(weekStartEpochDay)) {
            return failure(TrainingCommandError.WeekNotMonday(weekStartEpochDay))
        }
        val currentWeekStart = mondayOf(currentEpochDay)
        if (weekStartEpochDay < currentWeekStart) {
            return failure(TrainingCommandError.PastWeek(weekStartEpochDay, currentWeekStart))
        }
        if (processedKey(clubId, weekStartEpochDay) in
            career.development.processedTrainingWeeks
        ) {
            return failure(
                TrainingCommandError.WeekAlreadyProcessed(clubId, weekStartEpochDay),
            )
        }
        val plan = assistantPlan(career, clubId, weekStartEpochDay, playerBases, context, ages)
            ?: return failure(TrainingCommandError.ClubWithoutSquad(clubId))
        val plans = career.development.trainingPlans + (clubId to plan)
        return TrainingCommandResult.Success(
            career = career.copy(
                development = career.development.copy(trainingPlans = plans),
            ),
            plan = plan,
        )
    }

    private fun failure(error: TrainingCommandError): TrainingCommandResult =
        TrainingCommandResult.Failure(error)

    // ---------------------------------------------------------- carga de jogo

    /** Pontos de carga de uma partida: 90 min a 100% = 90 pontos. */
    fun matchLoadPoints(minutes: Int, intensityPercent: Int): Int {
        require(minutes in 0..130) { "matchLoadPoints: minutos fora de 0..130: $minutes" }
        require(intensityPercent in 50..160) {
            "matchLoadPoints: intensidade fora de 50..160: $intensityPercent"
        }
        return (minutes * intensityPercent / 100.0).roundToInt()
    }

    /** Intensidade de jogo derivada do preset (pressão/contrapressão/ritmo). */
    fun intensityPercentForPreset(preset: TacticalPreset): Int {
        val parameters = preset.parameters
        val average = (parameters.pressingIntensity + parameters.counterPressing +
            parameters.tempo) / 3.0
        return (80.0 + average * 0.35).roundToInt().coerceIn(80, 120)
    }

    /**
     * Registra a carga de partida na carga aguda/crônica — o mesmo modelo
     * que o treino alimenta. Não mexe em fadiga/fitness (PeopleEngine já
     * cobrou a partida) nem em lesão (lesão de jogo vem do motor de partida).
     */
    fun recordMatchLoad(career: CareerState, load: MatchLoad): CareerState =
        recordMatchLoads(career, listOf(load))

    fun recordMatchLoads(career: CareerState, loads: List<MatchLoad>): CareerState {
        // Valida tudo antes de aplicar qualquer carga.
        for (load in loads) {
            require(load.playerId in career.players) {
                "TrainingEngine.recordMatchLoads: jogador desconhecido ${load.playerId.value}"
            }
            matchLoadPoints(load.minutes, load.intensityPercent)
        }
        if (loads.isEmpty()) return career
        val players = career.players.toMutableMap()
        for (load in loads) {
            val state = players.getValue(load.playerId)
            val points = matchLoadPoints(load.minutes, load.intensityPercent)
            players[load.playerId] = addLoad(state, points)
        }
        CareerState.markPlayersValidated(players)
        CareerState.markGeneratedSubsetValidated(career.generatedPlayers, players)
        return career.copy(players = players)
    }

    /** Atalho: carga de partida com intensidade derivada do preset usado. */
    fun recordMatchLoad(
        career: CareerState,
        playerId: PlayerId,
        minutes: Int,
        preset: TacticalPreset,
    ): CareerState = recordMatchLoad(
        career,
        MatchLoad(playerId, minutes, intensityPercentForPreset(preset)),
    )

    private fun addLoad(state: PlayerCareerState, loadPoints: Int): PlayerCareerState =
        state.copy(
            acuteLoadMilli = state.acuteLoadMilli + loadPoints * 1000,
            chronicLoadMilli = state.chronicLoadMilli +
                loadPoints * TrainingCalibration.CHRONIC_LOAD_SHARE_MILLI,
        )

    /** Razão aguda/crônica (1,0 = semana normal; >1,15 = pico de carga). */
    fun acuteChronicRatio(state: PlayerCareerState): Double =
        state.acuteLoadMilli.toDouble() /
            max(state.chronicLoadMilli, TrainingCalibration.CHRONIC_FLOOR_MILLI)

    // ------------------------------------------------------------------- dia

    /**
     * Um dia de recuperação da frente de treino para todos os jogadores:
     * carga aguda/crônica decai, fadiga recupera conforme comissão de
     * preparação física/instalações/idade/stamina e fitness sobe até o teto
     * que a fadiga restante permite. Lesionado não ganha fitness aqui
     * (reabilitação é do PeopleEngine) e lesão nunca decrementa aqui.
     * A recuperação já responde a `fitnessCoachQuality` sincronizado:
     * o bônus diário de staff não entra por cima (duplicaria a qualidade).
     */
    @Suppress("UNUSED_PARAMETER") // epochDay: simetria com PeopleEngine.processDay
    fun processDay(
        career: CareerState,
        epochDay: Long,
        playerBases: Map<PlayerId, PlayerBase> = emptyMap(),
        ages: Map<PlayerId, Int> = emptyMap(),
    ): CareerState {
        // Cópia preguiçosa, como na recuperação de pessoas: sem
        // mudança em ninguém, a carreira volta como está.
        var updated: MutableMap<PlayerId, PlayerCareerState>? = null
        for ((playerId, state) in career.players) {
            val development = state.clubId?.let { developmentOf(career, it) }
            val base = playerBases[state.playerId]
            val age = ageOf(state, playerBases, ages)
            val stamina = base?.attributes?.physical?.stamina ?: GENERIC_STAMINA

            var recovery = TrainingCalibration.DAILY_FATIGUE_RECOVERY_BASE.toDouble()
            if (development != null) {
                recovery += (development.fitnessCoachQuality - 60) * 0.02
                recovery += (development.trainingFacilitiesLevel - 3) * 0.3
            }
            if (age < 23 || stamina >= 85) recovery += 0.5
            if (age > 32) recovery -= 0.5
            val fatigueAfter = max(
                0,
                state.accumulatedFatigue - recovery.roundToInt().coerceIn(1, 5),
            )

            val fitnessAfter = if (state.injury != null) {
                state.fitness
            } else {
                val cap = 100 - fatigueAfter / 3
                if (state.fitness >= cap) {
                    state.fitness
                } else {
                    min(cap, state.fitness + if (fatigueAfter < 60) 2 else 1)
                }
            }

            val acuteAfter = state.acuteLoadMilli *
                TrainingCalibration.ACUTE_DAILY_RETENTION_MILLI / 1000
            val chronicAfter = state.chronicLoadMilli *
                TrainingCalibration.CHRONIC_DAILY_RETENTION_MILLI / 1000
            if (fitnessAfter != state.fitness ||
                fatigueAfter != state.accumulatedFatigue ||
                acuteAfter != state.acuteLoadMilli ||
                chronicAfter != state.chronicLoadMilli
            ) {
                val target = updated
                    ?: career.players.toMutableMap().also { updated = it }
                target[playerId] = state.copy(
                    fitness = fitnessAfter,
                    accumulatedFatigue = fatigueAfter,
                    acuteLoadMilli = acuteAfter,
                    chronicLoadMilli = chronicAfter,
                )
            }
        }
        val changed = updated ?: return career
        return career.copy(players = changed)
    }

    // ---------------------------------------------------------------- semana

    /**
     * Processa a semana de treino de todos os clubes com elenco, na mesma
     * regra para usuário e CPU. Prepara plano do auxiliar onde falta (ou
     * onde o plano guardado é de outra semana) e respeita plano manual
     * válido da semana.
     */
    fun processWeekAllClubs(
        career: CareerState,
        weekStartEpochDay: Long,
        playerBases: Map<PlayerId, PlayerBase> = emptyMap(),
        recentMinutes: Map<PlayerId, Int> = emptyMap(),
        ages: Map<PlayerId, Int> = emptyMap(),
        contexts: Map<ClubId, ClubWeekContext> = emptyMap(),
    ): TrainingProcessResult {
        val current = prepareAssistantPlans(
            career, weekStartEpochDay, playerBases, contexts, ages,
        )
        // Lote com estruturas compartilhadas: processar clube a clube
        // via processWeek copiava o mapa de jogadores (~5 mil), o de
        // clubes, planos, relatórios retidos e chaves processadas a
        // cada clube. A semana de um clube só lê o próprio elenco/
        // clube/plano e a gestão (inalterada aqui), e o stream de RNG
        // consome na mesma ordem (clube, jogador) — logo o resultado
        // é o mesmo da sequência de processWeek, montado uma vez no
        // fim. Retenção de relatórios uma vez no fim equivale à de
        // cada passo: é por clube (últimos N por semana, ordenação
        // estável) e cada clube entra com no máximo um relatório novo.
        val squads = squadsByClub(current)
        val updatedPlayers = LinkedHashMap(current.players)
        val updatedClubs = LinkedHashMap(current.clubs)
        val plans = LinkedHashMap(current.development.trainingPlans)
        val processed = LinkedHashSet(current.development.processedTrainingWeeks)
        val reports = mutableListOf<WeeklyTrainingReport>()
        val alreadyProcessed = mutableListOf<ClubId>()
        var rng: DeterministicRng? = null
        var stream: com.kaiser.promanager.core.rng.RngStream? = null
        for (clubId in current.clubs.keys.sortedBy { it.value }) {
            val squad = squads[clubId]
            if (squad.isNullOrEmpty()) continue
            val key = processedKey(clubId, weekStartEpochDay)
            if (key in processed) {
                alreadyProcessed += clubId
                continue
            }
            val club = current.clubs.getValue(clubId)
            val development = developmentOf(current, clubId)
            val plan = selectPlan(
                plans[clubId], club, squad, development, clubId,
                weekStartEpochDay, playerBases,
                contexts[clubId] ?: ClubWeekContext(), ages,
            )
            if (rng == null) {
                rng = DeterministicRng.fromSnapshot(current.rng)
                stream = rng.stream(RNG_STREAM_NAME)
            }
            val (report, updatedClub) = processClubWeek(
                club, squad, development, plan, clubId, weekStartEpochDay,
                playerBases, recentMinutes, ages,
                staffEffectsOrNull(current, clubId),
                stream!!, updatedPlayers,
            )
            plans[clubId] = plan
            processed += key
            updatedClubs[clubId] = updatedClub
            reports += report
        }
        if (reports.isEmpty()) {
            return TrainingProcessResult(current, reports, alreadyProcessed)
        }
        val updatedDevelopment: DevelopmentState = current.development.copy(
            trainingPlans = plans,
            trainingReports = retainReports(
                current.development.trainingReports + reports,
            ),
            processedTrainingWeeks = processed,
        )
        return TrainingProcessResult(
            career = current.copy(
                players = updatedPlayers,
                clubs = updatedClubs,
                development = updatedDevelopment,
                rng = rng!!.snapshot(),
            ),
            reports = reports,
            alreadyProcessedClubIds = alreadyProcessed,
        )
    }

    /**
     * Processa a semana de um clube. Idempotente: semana já processada
     * devolve o estado intacto. Sem plano da semana (ou com plano de outra
     * semana), o auxiliar prepara um na hora — processar nunca quebra por
     * falta de plano, e foco de jogador que saiu do clube é descartado na
     * leitura em vez de derrubar a semana.
     */
    fun processWeek(
        career: CareerState,
        clubId: ClubId,
        weekStartEpochDay: Long,
        playerBases: Map<PlayerId, PlayerBase> = emptyMap(),
        recentMinutes: Map<PlayerId, Int> = emptyMap(),
        ages: Map<PlayerId, Int> = emptyMap(),
        context: ClubWeekContext = ClubWeekContext(),
    ): TrainingProcessResult {
        require(clubId in career.clubs) {
            "TrainingEngine.processWeek: clube desconhecido ${clubId.value}"
        }
        require(isMonday(weekStartEpochDay)) {
            "TrainingEngine.processWeek: weekStart não é segunda-feira: $weekStartEpochDay"
        }
        val key = processedKey(clubId, weekStartEpochDay)
        if (key in career.development.processedTrainingWeeks) {
            return TrainingProcessResult(career, emptyList(), listOf(clubId))
        }
        val club = career.clubs.getValue(clubId)
        val squad = squadOf(career, clubId)
        val development = developmentOf(career, clubId)
        val plan = selectPlan(
            career.development.trainingPlans[clubId], club, squad,
            development, clubId, weekStartEpochDay, playerBases, context,
            ages,
        )
        val rng = DeterministicRng.fromSnapshot(career.rng)
        val stream = rng.stream(RNG_STREAM_NAME)
        val updatedPlayers = career.players.toMutableMap()
        val (report, updatedClub) = processClubWeek(
            club, squad, development, plan, clubId, weekStartEpochDay,
            playerBases, recentMinutes, ages,
            staffEffectsOrNull(career, clubId), stream, updatedPlayers,
        )
        val plans = career.development.trainingPlans + (clubId to plan)
        val reports = retainReports(career.development.trainingReports + report)
        val updatedDevelopment: DevelopmentState = career.development.copy(
            trainingPlans = plans,
            trainingReports = reports,
            processedTrainingWeeks = career.development.processedTrainingWeeks + key,
        )
        return TrainingProcessResult(
            career = career.copy(
                players = updatedPlayers,
                clubs = career.clubs + (clubId to updatedClub),
                development = updatedDevelopment,
                rng = rng.snapshot(),
            ),
            reports = listOf(report),
        )
    }

    /** Plano da semana: o guardado, se é desta semana; senão o do auxiliar. */
    private fun selectPlan(
        storedPlan: WeeklyTrainingPlan?,
        club: ClubCareerState,
        squad: List<PlayerCareerState>,
        development: ClubDevelopmentState,
        clubId: ClubId,
        weekStartEpochDay: Long,
        playerBases: Map<PlayerId, PlayerBase>,
        context: ClubWeekContext,
        ages: Map<PlayerId, Int>,
    ): WeeklyTrainingPlan =
        if (storedPlan != null &&
            storedPlan.weekStartEpochDay == weekStartEpochDay
        ) {
            storedPlan
        } else if (squad.isEmpty()) {
            WeeklyTrainingPlan(
                clubId = clubId,
                weekStartEpochDay = weekStartEpochDay,
                presetId = club.tacticalPresetId,
            )
        } else {
            assistantPlanFor(
                club, squad, development, clubId, weekStartEpochDay,
                playerBases, context, ages,
            )
        }

    /**
     * Semana de um clube sobre estruturas já resolvidas: escreve os
     * jogadores atualizados em [updatedPlayers] e devolve relatório e
     * clube atualizado. Mesma ordem de sorteio de sempre.
     */
    private fun processClubWeek(
        club: ClubCareerState,
        squad: List<PlayerCareerState>,
        development: ClubDevelopmentState,
        plan: WeeklyTrainingPlan,
        clubId: ClubId,
        weekStartEpochDay: Long,
        playerBases: Map<PlayerId, PlayerBase>,
        recentMinutes: Map<PlayerId, Int>,
        ages: Map<PlayerId, Int>,
        staffEffects: StaffEngine.StaffEffects?,
        stream: com.kaiser.promanager.core.rng.RngStream,
        updatedPlayers: MutableMap<PlayerId, PlayerCareerState>,
    ): Pair<WeeklyTrainingReport, ClubCareerState> {
        val style = TacticalPresets.byId(plan.presetId)?.style
            ?: PlayingStyle.BALANCED
        val squadIds = squad.mapTo(HashSet()) { it.playerId }
        val individualByPlayer = plan.individualFocuses
            .filter { focus -> focus.playerId in squadIds }
            .associateBy { it.playerId }
        val entries = mutableListOf<TrainingReportEntry>()
        var familiarityGainTotal = 0
        for (player in squad) {
            val outcome = processPlayerWeek(
                player = player,
                club = club,
                plan = plan,
                style = style,
                individual = individualByPlayer[player.playerId],
                development = development,
                base = playerBases[player.playerId],
                age = ageOf(player, playerBases, ages),
                recentMinutes = recentMinutesOf(player, recentMinutes),
                weekStartEpochDay = weekStartEpochDay,
                staffEffects = staffEffects,
                injuryDraw = { stream.nextDouble() },
                injuryDurationDraw = { stream.nextIntInRange(0, 38) },
            )
            updatedPlayers[player.playerId] = outcome.state
            entries += outcome.entry
            familiarityGainTotal += outcome.familiarityGain
        }
        val report = WeeklyTrainingReport(
            clubId = clubId,
            weekStartEpochDay = weekStartEpochDay,
            entries = entries,
            summary = reportSummary(entries, familiarityGainTotal),
        )
        return report to clubAfterWeek(club, plan, entries)
    }

    private data class PlayerWeekOutcome(
        val state: PlayerCareerState,
        val entry: TrainingReportEntry,
        val familiarityGain: Int,
    )

    private fun processPlayerWeek(
        player: PlayerCareerState,
        club: ClubCareerState,
        plan: WeeklyTrainingPlan,
        style: PlayingStyle,
        individual: IndividualTrainingFocus?,
        development: ClubDevelopmentState,
        base: PlayerBase?,
        age: Int,
        recentMinutes: Int,
        weekStartEpochDay: Long,
        staffEffects: StaffEngine.StaffEffects?,
        injuryDraw: () -> Double,
        injuryDurationDraw: () -> Int,
    ): PlayerWeekOutcome {
        val injured = player.injury != null
        val effectiveIntensity = shiftIntensity(
            plan.intensity, individual?.intensityOffset ?: 0,
        )
        val effectiveFocus = individual?.focus ?: plan.collectiveFocus
        val position = base?.primaryPosition ?: Position.CM

        // ---- carga da semana
        val loadPoints = if (injured) {
            TrainingCalibration.REHAB_WEEKLY_LOAD_POINTS
        } else {
            val collectiveFactor = focusLoadFactor(plan.collectiveFocus)
            val factor = if (individual != null) {
                0.6 * collectiveFactor + 0.4 * focusLoadFactor(individual.focus)
            } else {
                collectiveFactor
            }
            (effectiveIntensity.loadPoints * factor).roundToInt().coerceAtLeast(0)
        }
        val loaded = addLoad(player, loadPoints)
        val ratio = acuteChronicRatio(loaded)

        // ---- fadiga / fitness
        val fatigueAfter = if (injured) {
            max(0, player.accumulatedFatigue - 8)
        } else {
            val coachMitigation = 1.0 - (development.fitnessCoachQuality - 60) * 0.002
            var delta = (loadPoints *
                TrainingCalibration.FATIGUE_PER_LOAD_POINT_MILLI / 1000.0 *
                coachMitigation).roundToInt()
            if (effectiveFocus == TrainingFocus.RECOVERY) delta -= 6
            (player.accumulatedFatigue + delta).coerceIn(0, 100)
        }
        var fitnessAfter = when {
            injured -> player.fitness
            effectiveFocus == TrainingFocus.RECOVERY ->
                min(100, player.fitness + 5)
            fatigueAfter >= 80 -> max(20, player.fitness - 5)
            fatigueAfter >= 65 -> max(20, player.fitness - 2)
            loadPoints in 30..90 -> min(100, player.fitness + 3)
            else -> player.fitness
        }

        // ---- desenvolvimento (atributos atuais + overall derivado por delta)
        val staffQuality = if (age <= 22) {
            (development.youthCoachQuality + development.assistantQuality) / 2
        } else {
            development.assistantQuality
        }
        // Tolerância a carga do preparador (gestão inicializada): a
        // fadiga que penaliza o desenvolvimento é a fadiga dividida pela
        // tolerância — preparador forte faz o mesmo nível de fadiga
        // custar menos evolução; vaga aberta cobra antes. É o único
        // consumo da tolerância: risco de lesão e recuperação diária já
        // respondem à qualidade sincronizada e não são multiplicados.
        val fatigueForDevelopment = if (staffEffects == null) {
            fatigueAfter
        } else {
            fatigueAfter * 1000 / staffEffects.fitnessLoadToleranceMilli
        }
        var devMilli = developmentMilli(
            age = age,
            overall = player.currentOverall,
            potential = player.currentPotential,
            recentMinutes = recentMinutes,
            intensity = effectiveIntensity,
            injured = injured,
            fatigue = fatigueForDevelopment,
            fitness = fitnessAfter,
            morale = player.morale,
            staffQuality = staffQuality,
            facilitiesLevel = development.trainingFacilitiesLevel,
        )
        if (effectiveFocus == TrainingFocus.RECOVERY && devMilli > 0) {
            devMilli = (devMilli * 0.1).roundToInt()
        }
        // Treinador de goleiros (gestão inicializada): canal novo, sem
        // qualidade sincronizada por trás. Multiplica o desenvolvimento
        // semanal do goleiro — evolução cresce, declínio de veterano
        // encolhe (adjustedDevelopmentMilli trata o sinal). Jogador de
        // linha não é afetado; a especialidade entra só na distribuição
        // dos pontos de atributo, abaixo.
        val isGoalkeeper = position.line == PositionLine.GOALKEEPER
        if (staffEffects != null && isGoalkeeper) {
            devMilli = StaffEngine.adjustedDevelopmentMilli(
                devMilli, staffEffects.goalkeeperDevelopmentMilli,
            )
        }

        val materializedAttributes = player.currentAttributes ?: base?.attributes
        var overallAfter = player.currentOverall
        var progressAfter = player.developmentProgressMilli
        var attributesAfter = materializedAttributes
        var attributePointsApplied = 0
        if (materializedAttributes != null && base != null) {
            val rawProgress = player.developmentProgressMilli + devMilli
            val wholeOverall = rawProgress / 1000
            val attributePoints =
                rawProgress * TrainingCalibration.ATTRIBUTE_POINTS_PER_OVERALL / 1000 -
                    player.developmentProgressMilli *
                    TrainingCalibration.ATTRIBUTE_POINTS_PER_OVERALL / 1000
            val focusWeights = goalkeeperSpecialtyWeights(
                combinedFocusWeights(plan, individual, position, style),
                isGoalkeeper,
                staffEffects,
            )
            val (newAttributes, applied) = TrainingAttributes.applyAttributePoints(
                attributes = materializedAttributes,
                position = position,
                points = attributePoints,
                focusWeights = focusWeights,
                currentOverall = player.currentOverall,
                currentPotential = player.currentPotential,
            )
            attributesAfter = newAttributes
            attributePointsApplied = applied
            if (wholeOverall != 0 && applied == 0 && attributePoints != 0) {
                // Atributos no teto/piso: overall não anda sem atributo andar.
                progressAfter = 0
            } else {
                overallAfter = (player.currentOverall + wholeOverall).coerceIn(1, 99)
                progressAfter = rawProgress - wholeOverall * 1000
            }
        }

        // ---- familiaridade com o preset
        val trainingCurrentPreset = plan.presetId == club.tacticalPresetId
        val familiarityGain = when {
            !trainingCurrentPreset -> 0
            injured -> if (plan.collectiveFocus == TrainingFocus.TACTICAL_PRESET) 1 else 0
            else -> {
                var gain = when (plan.collectiveFocus) {
                    TrainingFocus.TACTICAL_PRESET -> 4
                    TrainingFocus.BALANCED -> 2
                    else -> 1
                }
                if (individual?.focus == TrainingFocus.TACTICAL_PRESET) gain += 1
                if (player.tacticalFamiliarity < 40) gain += 1
                (gain * (0.7 + development.assistantQuality / 200.0)).roundToInt()
            }
        }
        val familiarityAfter = (player.tacticalFamiliarity + familiarityGain).coerceIn(0, 100)

        // ---- forma e moral
        var formAfter = player.form + driftToward50(player.form, maxStep = 2)
        if (!injured && loadPoints in 30..90 && fatigueAfter < 65 &&
            familiarityGain >= 3
        ) {
            formAfter += 1
        }
        if (fatigueAfter >= 80) formAfter -= 3
        formAfter = formAfter.coerceIn(0, 100)

        // Sem drift semanal para 50: a atração para a linha de base do
        // motor de pessoas já equilibra a moral; o drift duplicado
        // apagava salário/papel abaixo de 50 e punia titular contente
        // acima dela (réplica de moral/forma).
        var moraleDelta = 0
        if (fatigueAfter >= 85) moraleDelta -= 3
        if (effectiveIntensity == TrainingIntensity.VERY_HIGH && fatigueAfter >= 65) {
            moraleDelta -= 2
        }
        if (effectiveFocus == TrainingFocus.RECOVERY &&
            player.accumulatedFatigue >= 60
        ) {
            moraleDelta += 2
        }
        if (individual != null && age <= 21 && !injured) moraleDelta += 1
        val moraleAfter = (player.morale + moraleDelta.coerceIn(-4, 3)).coerceIn(0, 100)

        // ---- risco e lesão de treino (sorteio determinístico do stream)
        val riskMilli = if (injured) {
            0
        } else {
            weeklyInjuryRiskMilli(
                ratio = ratio,
                intensity = effectiveIntensity,
                fatigue = fatigueAfter,
                fitness = fitnessAfter,
                age = age,
                fitnessCoachQuality = development.fitnessCoachQuality,
                facilitiesLevel = development.trainingFacilitiesLevel,
            )
        }
        var injuryAfter = player.injury
        var newInjuryCause: String? = null
        if (!injured && injuryDraw() * 1000.0 < riskMilli) {
            val severity = (riskMilli / 50.0).coerceIn(0.7, 1.6)
            val days = ((5 + injuryDurationDraw()) * severity).roundToInt()
                .coerceIn(4, 49)
            newInjuryCause = injuryCause(ratio, effectiveIntensity, fatigueAfter)
            injuryAfter = InjuryState(
                type = "lesão muscular",
                daysRemaining = days,
                cause = newInjuryCause,
                occurredEpochDay = weekStartEpochDay + 3,
            )
            fitnessAfter = min(fitnessAfter, 60)
        }

        val stateAfter = loaded.copy(
            currentOverall = overallAfter,
            fitness = fitnessAfter,
            morale = moraleAfter,
            form = formAfter,
            injury = injuryAfter,
            accumulatedFatigue = fatigueAfter,
            tacticalFamiliarity = familiarityAfter,
            currentAttributes = attributesAfter,
            developmentProgressMilli = progressAfter,
            lastTrainingEpochDay = weekStartEpochDay + 6,
        )

        val flags = mutableSetOf<TrainingReportFlag>()
        if (overallAfter > player.currentOverall) flags += TrainingReportFlag.EVOLVED
        if (overallAfter < player.currentOverall) flags += TrainingReportFlag.DECLINED
        if (fatigueAfter >= 85 || fitnessAfter <= 45) {
            flags += TrainingReportFlag.AT_PHYSICAL_LIMIT
        }
        if (riskMilli >= TrainingCalibration.INJURY_RISK_FLAG_MILLI ||
            newInjuryCause != null
        ) {
            flags += TrainingReportFlag.INJURY_RISK
        }
        if (recentMinutes == 0 && age <= 24 && !injured && devMilli in 0..40) {
            flags += TrainingReportFlag.STAGNATED_NO_MINUTES
        }
        if (player.accumulatedFatigue - fatigueAfter >= 10 ||
            (effectiveFocus == TrainingFocus.RECOVERY &&
                fatigueAfter < player.accumulatedFatigue)
        ) {
            flags += TrainingReportFlag.RECOVERED
        }
        if (familiarityGain >= 3) flags += TrainingReportFlag.TACTICAL_FAMILIARITY_UP

        val entry = TrainingReportEntry(
            playerId = player.playerId,
            overallBefore = player.currentOverall,
            overallAfter = overallAfter,
            fatigueBefore = player.accumulatedFatigue,
            fatigueAfter = fatigueAfter,
            loadPoints = loadPoints,
            flags = flags,
            reason = playerReason(
                devMilli = devMilli,
                attributePointsApplied = attributePointsApplied,
                overallBefore = player.currentOverall,
                overallAfter = overallAfter,
                recentMinutes = recentMinutes,
                age = age,
                injured = injured,
                newInjuryCause = newInjuryCause,
                riskMilli = riskMilli,
                fatigueAfter = fatigueAfter,
                familiarityGain = familiarityGain,
            ),
        )
        return PlayerWeekOutcome(stateAfter, entry, familiarityGain)
    }

    /**
     * Coesão da semana de treino, sem multiplicador do auxiliar: o canal
     * de coesão da comissão é o pós-partida no PeopleEngine (um canal,
     * um caminho); aqui quem move é foco e fadiga média.
     */
    private fun clubAfterWeek(
        club: ClubCareerState,
        plan: WeeklyTrainingPlan,
        entries: List<TrainingReportEntry>,
    ): ClubCareerState {
        if (entries.isEmpty()) return club
        val avgFatigueAfter = entries.map { it.fatigueAfter }.average()
        var cohesionDelta = when (plan.collectiveFocus) {
            TrainingFocus.TACTICAL_PRESET -> 2
            TrainingFocus.BALANCED -> 1
            TrainingFocus.RECOVERY -> 0
            else -> 1
        }
        if (avgFatigueAfter >= 75.0) cohesionDelta -= 2
        if (plan.presetId != club.tacticalPresetId) cohesionDelta -= 1

        val familiarityGain = if (plan.collectiveFocus == TrainingFocus.TACTICAL_PRESET) 3 else 2
        val currentFamiliarity = club.presetFamiliarity[plan.presetId] ?: 30
        val updatedFamiliarity = club.presetFamiliarity +
            (plan.presetId to (currentFamiliarity + familiarityGain).coerceIn(0, 100))

        return club.copy(
            cohesion = (club.cohesion + cohesionDelta.coerceIn(-3, 3)).coerceIn(0, 100),
            presetFamiliarity = updatedFamiliarity,
        )
    }

    private fun retainReports(
        reports: List<WeeklyTrainingReport>,
    ): List<WeeklyTrainingReport> {
        val byClub = reports.groupBy { it.clubId }
        val retained = byClub.values.flatMap { clubReports ->
            clubReports
                .sortedBy { it.weekStartEpochDay }
                .takeLast(TrainingCalibration.REPORT_RETENTION_PER_CLUB)
        }
        return retained.sortedWith(
            compareBy({ it.weekStartEpochDay }, { it.clubId.value }),
        )
    }

    // ---------------------------------------------------------- desenvolvimento

    /**
     * Progresso semanal em milésimos de overall (positivo = evolução).
     * Curva por idade, teto suave do potencial, minutos recentes mandando
     * (sem minutos o jovem estagna: 10% do ritmo; réplica
     * analítica de 17 dez 2026 mediu +1,1 overall/ano sem minutos com
     * piso de 25% e declínio veterano de -6,9 em 3 anos — curva jovem
     * e de declínio suavizadas e piso baixado, ver relatório), comissão/instalações,
     * intensidade com retorno decrescente e fadiga cobrando. Veterano
     * declina; minutos e boa comissão seguram o declínio, não revertem.
     */
    internal fun developmentMilli(
        age: Int,
        overall: Int,
        potential: Int,
        recentMinutes: Int,
        intensity: TrainingIntensity,
        injured: Boolean,
        fatigue: Int,
        fitness: Int,
        morale: Int,
        staffQuality: Int,
        facilitiesLevel: Int,
    ): Int {
        if (injured) return -10
        // Calibração 18 dez 2026 (deriva de liga): renovações da CPU
        // removeram o atrito de expiração e a deriva média do mundo subiu
        // a +0,13/temporada (máxima de liga 0,54, teto 0,50). Compensação
        // na curva, não nas renovações: jovem evolui ~22% mais devagar,
        // 25-27 perde o resíduo represado e 28-30 entra em declínio leve.
        // Simulação sobre o save do harness: média -> ~+0,03, Bundesliga
        // 0,535 -> ~0,43. Faixa <=18 intacta (fornada/academia).
        val ageBase = when {
            age <= 18 -> 78.0
            age <= 21 -> 56.0
            age <= 24 -> 40.0
            age <= 27 -> 18.0
            age <= 30 -> -6.0
            age <= 32 -> -12.0
            age <= 34 -> -28.0
            else -> -45.0
        }
        val minutesShare = min(1.0, recentMinutes / 270.0)
        return if (ageBase > 0.0) {
            val headroomFactor = when {
                overall >= potential + 3 -> 0.05
                overall >= potential -> 0.18
                else -> (0.25 + (potential - overall) * 0.075).coerceIn(0.25, 1.12)
            }
            val minutesFactor = 0.10 + 0.90 * minutesShare
            // Comissão 60 e instalações 3 são o neutro (fator 1,0).
            val staffFactor = (1.0 + (staffQuality - 60) * 0.003 +
                (facilitiesLevel - 3) * 0.04).coerceIn(0.7, 1.3)
            val intensityFactor = when (intensity) {
                TrainingIntensity.LOW -> 0.7
                TrainingIntensity.MODERATE -> 1.0
                TrainingIntensity.HIGH -> 1.12
                TrainingIntensity.VERY_HIGH -> 1.18
            }
            var fatigueFactor = when {
                fatigue >= 80 -> 0.45
                fatigue >= 65 -> 0.7
                else -> 1.0
            }
            if (fitness < 55) fatigueFactor *= 0.7
            val moraleFactor = 1.0 + (morale - 50) * 0.001
            (ageBase * headroomFactor * minutesFactor * staffFactor *
                intensityFactor * fatigueFactor * moraleFactor).roundToInt()
        } else {
            val minutesProtection = 1.18 - 0.33 * minutesShare
            val overPotentialFactor = if (overall > potential) {
                min(1.3, 1.0 + (overall - potential) * 0.04)
            } else {
                1.0
            }
            val staffFactor = (1.05 - (staffQuality - 60) * 0.0015 -
                (facilitiesLevel - 3) * 0.02).coerceIn(0.85, 1.15)
            val intensityFactor = when (intensity) {
                TrainingIntensity.LOW -> 0.9
                TrainingIntensity.MODERATE -> 1.0
                TrainingIntensity.HIGH -> 1.05
                TrainingIntensity.VERY_HIGH -> 1.1
            }
            (ageBase * minutesProtection * overPotentialFactor * staffFactor *
                intensityFactor).roundToInt()
        }
    }

    private fun combinedFocusWeights(
        plan: WeeklyTrainingPlan,
        individual: IndividualTrainingFocus?,
        position: Position,
        style: PlayingStyle,
    ): Map<TrainingAttribute, Double> {
        val collective = TrainingAttributes.focusWeights(
            plan.collectiveFocus, position, style,
        )
        if (individual == null || individual.focus == plan.collectiveFocus) {
            return collective
        }
        val individualWeights = TrainingAttributes.focusWeights(
            individual.focus, position, style,
        )
        if (collective.isEmpty()) return individualWeights
        if (individualWeights.isEmpty()) return collective
        val combined = LinkedHashMap<TrainingAttribute, Double>()
        for ((attribute, weight) in collective) {
            combined[attribute] = (combined[attribute] ?: 0.0) + weight * 0.6
        }
        for ((attribute, weight) in individualWeights) {
            combined[attribute] = (combined[attribute] ?: 0.0) + weight * 0.4
        }
        return combined
    }

    /** Efeitos de staff do clube, ou `null` sem gestão inicializada. */
    private fun staffEffectsOrNull(
        career: CareerState,
        clubId: ClubId,
    ): StaffEngine.StaffEffects? =
        if (career.management.isInitialized) {
            StaffEngine.effectsFor(career.management.staff, clubId)
        } else {
            null
        }

    /**
     * Especialidade do treinador de goleiros redistribuindo os pontos de
     * atributo do goleiro, sem mudar a magnitude do desenvolvimento (que
     * já foi multiplicada pelo canal geral): atributos de defesa de
     * chute (reflexo, encaixe, aéreo, um contra um) são pesados pela
     * razão `goalkeeperShotStoppingMilli/goalkeeperDevelopmentMilli` e
     * distribuição pela razão equivalente. Especialista em defesa de
     * chute puxa os pontos para o gesto de defender; especialista em
     * distribuição, para a saída com os pés; geral mantém a proporção do
     * foco. Sem gestão ou sem ser goleiro, pesos intactos.
     */
    private fun goalkeeperSpecialtyWeights(
        weights: Map<TrainingAttribute, Double>,
        isGoalkeeper: Boolean,
        staffEffects: StaffEngine.StaffEffects?,
    ): Map<TrainingAttribute, Double> {
        if (!isGoalkeeper || staffEffects == null || weights.isEmpty()) return weights
        val generalMilli = staffEffects.goalkeeperDevelopmentMilli.toDouble()
        if (generalMilli <= 0.0) return weights
        val shotStoppingFactor = staffEffects.goalkeeperShotStoppingMilli / generalMilli
        val distributionFactor = staffEffects.goalkeeperDistributionMilli / generalMilli
        if (shotStoppingFactor == 1.0 && distributionFactor == 1.0) return weights
        return weights.mapValues { (attribute, weight) ->
            when (attribute) {
                TrainingAttribute.REFLEXES, TrainingAttribute.HANDLING,
                TrainingAttribute.AERIAL_REACH, TrainingAttribute.ONE_ON_ONE ->
                    weight * shotStoppingFactor
                TrainingAttribute.DISTRIBUTION -> weight * distributionFactor
                else -> weight
            }
        }
    }

    private fun focusLoadFactor(focus: TrainingFocus): Double = when (focus) {
        TrainingFocus.BALANCED -> 1.0
        TrainingFocus.TACTICAL_PRESET -> 1.05
        TrainingFocus.TECHNICAL -> 0.9
        TrainingFocus.PHYSICAL -> 1.15
        TrainingFocus.MENTAL -> 0.8
        TrainingFocus.FINISHING -> 0.95
        TrainingFocus.DEFENDING -> 1.0
        TrainingFocus.GOALKEEPING -> 0.85
        TrainingFocus.RECOVERY -> 0.35
    }

    private fun shiftIntensity(
        intensity: TrainingIntensity,
        offset: Int,
    ): TrainingIntensity {
        val values = TrainingIntensity.values()
        val index = (intensity.ordinal + offset).coerceIn(0, values.lastIndex)
        return values[index]
    }

    // ------------------------------------------------------------------ risco

    /**
     * Probabilidade semanal de lesão de treino, em milésimos (30 = 3%).
     * Cresce com razão aguda/crônica acima de 1,15, intensidade, fadiga,
     * fitness baixo e idade; comissão de preparação física e instalações
     * protegem. Público para a UI mostrar risco legível antes da semana.
     */
    fun weeklyInjuryRiskMilli(
        ratio: Double,
        intensity: TrainingIntensity,
        fatigue: Int,
        fitness: Int,
        age: Int,
        fitnessCoachQuality: Int = 60,
        facilitiesLevel: Int = 3,
    ): Int {
        var risk = TrainingCalibration.INJURY_BASE_RISK_MILLI.toDouble()
        val ratioExcess = ratio - TrainingCalibration.INJURY_RATIO_THRESHOLD_MILLI / 1000.0
        if (ratioExcess > 0.0) risk += ratioExcess * 45.0
        // Recalibração por réplica de disponibilidade (tools/
        // replica_disponibilidade.py): HIGH +6‰ fazia o auxiliar elite,
        // que dosa HIGH com fadiga baixa, dobrar as lesões de treino
        // (4,2 -> 9,9/clube/temporada) por +12% de desenvolvimento —
        // auxiliar competente fritando o elenco. HIGH +2‰ e VERY_HIGH
        // +8‰ mantêm custo crescente sem inverter o sinal da comissão;
        // o custo sustentado segue vindo de fadiga/carga.
        risk += when (intensity) {
            TrainingIntensity.LOW -> -2.0
            TrainingIntensity.MODERATE -> 0.0
            TrainingIntensity.HIGH -> 2.0
            TrainingIntensity.VERY_HIGH -> 8.0
        }
        if (fatigue > 60) risk += (fatigue - 60) * 0.9
        if (fitness < 70) risk += (70 - fitness) * 0.6
        if (age > 30) risk += (age - 30) * 1.2
        if (age < 18) risk += 2.0
        risk -= (fitnessCoachQuality - 60) * 0.08
        risk -= (facilitiesLevel - 3) * 1.0
        return risk.roundToInt().coerceIn(
            1, TrainingCalibration.INJURY_MAX_RISK_MILLI,
        )
    }

    private fun injuryCause(
        ratio: Double,
        intensity: TrainingIntensity,
        fatigue: Int,
    ): String {
        val parts = mutableListOf<String>()
        if (ratio > TrainingCalibration.INJURY_RATIO_THRESHOLD_MILLI / 1000.0) {
            val ratioPercent = (ratio * 100).roundToInt()
            parts += "carga aguda em $ratioPercent% da crônica"
        }
        if (fatigue >= 70) parts += "fadiga acumulada em $fatigue"
        if (intensity == TrainingIntensity.VERY_HIGH ||
            intensity == TrainingIntensity.HIGH
        ) {
            parts += "intensidade de treino alta"
        }
        if (parts.isEmpty()) parts += "sobrecarga de treino"
        return parts.joinToString(", ")
    }

    // -------------------------------------------------------------- relatórios

    private fun playerReason(
        devMilli: Int,
        attributePointsApplied: Int,
        overallBefore: Int,
        overallAfter: Int,
        recentMinutes: Int,
        age: Int,
        injured: Boolean,
        newInjuryCause: String?,
        riskMilli: Int,
        fatigueAfter: Int,
        familiarityGain: Int,
    ): String {
        val parts = mutableListOf<String>()
        when {
            newInjuryCause != null -> parts += "lesionou no treino: $newInjuryCause"
            injured -> parts += "semana de reabilitação"
            overallAfter > overallBefore ->
                parts += "overall subiu de $overallBefore para $overallAfter"
            overallAfter < overallBefore ->
                parts += "overall caiu de $overallBefore para $overallAfter"
            devMilli >= 50 -> parts += "evoluindo (progresso acumulado)"
            devMilli <= -25 -> parts += "em declínio (progresso acumulado)"
            recentMinutes == 0 && age <= 24 ->
                parts += "estagnado sem minutos recentes"
            else -> parts += "semana estável"
        }
        if (attributePointsApplied > 0 && overallAfter == overallBefore) {
            parts += "+$attributePointsApplied em atributos do foco"
        }
        if (attributePointsApplied < 0 && overallAfter == overallBefore) {
            parts += "$attributePointsApplied em atributos físicos"
        }
        if (newInjuryCause == null &&
            riskMilli >= TrainingCalibration.INJURY_RISK_FLAG_MILLI
        ) {
            parts += "risco de lesão elevado (${PtBrFormat.percentPermille(riskMilli)} na semana)"
        }
        if (fatigueAfter >= 85) parts += "no limite físico (fadiga $fatigueAfter)"
        if (familiarityGain >= 3) parts += "familiaridade com o preset subiu"
        return parts.joinToString("; ")
    }

    private fun reportSummary(
        entries: List<TrainingReportEntry>,
        familiarityGainTotal: Int,
    ): String {
        if (entries.isEmpty()) return "Semana sem elenco para treinar."
        val evolved = entries.count { TrainingReportFlag.EVOLVED in it.flags }
        val declined = entries.count { TrainingReportFlag.DECLINED in it.flags }
        val atRisk = entries.count { TrainingReportFlag.INJURY_RISK in it.flags }
        val stagnated = entries.count {
            TrainingReportFlag.STAGNATED_NO_MINUTES in it.flags
        }
        val avgFamiliarityGain = familiarityGainTotal.toDouble() / entries.size
        val familiarityTenths = (avgFamiliarityGain * 10).roundToInt()
        val familiarityText = "${familiarityTenths / 10},${familiarityTenths % 10}"
        return "Treino da semana: $evolved evoluíram, $declined declinaram, " +
            "$atRisk em risco de lesão, $stagnated estagnados sem minutos; " +
            "familiaridade média com o preset +$familiarityText."
    }

    // ----------------------------------------------------------------- apoio

    private fun squadOf(career: CareerState, clubId: ClubId): List<PlayerCareerState> =
        career.players.values
            .filter { it.clubId == clubId }
            .sortedBy { it.playerId.value }

    /** Elencos de todos os clubes numa passada, cada um por playerId. */
    private fun squadsByClub(
        career: CareerState,
    ): Map<ClubId, List<PlayerCareerState>> {
        val byClub = HashMap<ClubId, MutableList<PlayerCareerState>>()
        for (player in career.players.values) {
            val clubId = player.clubId ?: continue
            byClub.getOrPut(clubId) { mutableListOf() } += player
        }
        for (squad in byClub.values) {
            squad.sortBy { it.playerId.value }
        }
        return byClub
    }

    private fun developmentOf(
        career: CareerState,
        clubId: ClubId,
    ): ClubDevelopmentState =
        career.development.clubs[clubId] ?: ClubDevelopmentState(clubId = clubId)

    private fun ageOf(
        player: PlayerCareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        ages: Map<PlayerId, Int>,
    ): Int = ages[player.playerId] ?: playerBases[player.playerId]?.age ?: GENERIC_AGE

    private fun recentMinutesOf(
        player: PlayerCareerState,
        recentMinutes: Map<PlayerId, Int>,
    ): Int {
        val explicit = recentMinutes[player.playerId]
        if (explicit != null) return explicit.coerceAtLeast(0)
        val stats = player.stats
        if (stats.appearances == 0) return 0
        val perAppearance = stats.minutesPlayed / stats.appearances
        return perAppearance * min(stats.appearances, 4)
    }

    private fun driftToward50(value: Int, maxStep: Int): Int {
        val distance = 50 - value
        if (abs(distance) < 10) return 0
        return (distance / 10).coerceIn(-maxStep, maxStep)
    }

    private fun processedKey(clubId: ClubId, weekStartEpochDay: Long): String =
        "${clubId.value}:$weekStartEpochDay"

    private const val GENERIC_AGE: Int = 27
    private const val GENERIC_STAMINA: Int = 70
    private const val RNG_STREAM_NAME: String = "training"
}
