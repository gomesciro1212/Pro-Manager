package com.kaiser.promanager.core.presentation.match

import com.kaiser.promanager.core.match.ChanceOutcome
import com.kaiser.promanager.core.match.ChanceZone
import com.kaiser.promanager.core.match.MatchEvent
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.match.PlayerMatchInput
import com.kaiser.promanager.core.match.opponent
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.PlayingStyle
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.model.TacticalPresets
import kotlin.math.max
import kotlin.math.min

/**
 * Linha do tempo determinística da apresentação.
 *
 * Cada evento do motor (minuto inteiro) ganha um instante de início de
 * coreografia e um instante de culminação dentro daquele minuto. Placar,
 * relógio, escalação e preset exibidos derivam do estado após o último
 * evento culminado — nunca de simulação acumulada —, portanto saltar para
 * um evento ou voltar no tempo reproduz exatamente o mesmo estado.
 *
 * Entre eventos, a encenação ambiente é feita de ondas de posse: quem fica
 * com a bola entre dois lances registrados não é fato do motor (ele só
 * registra chances e paralisações), então a posse ambiente é encenação
 * declarada, derivada dos presets (posse longa para estilo de posse, troca
 * rápida contra pressão alta etc.) e nunca vira estatística nem comentário.
 * A posse ambiente recomeça de forma coerente a cada evento real: após gol,
 * sai jogando quem sofreu; após defesa/para fora, sai o time que defendia;
 * após bloqueio/trave, o rebote fica com quem atacava; após cartão, a falta
 * é do adversário do advertido.
 */
internal class SlotState(
    val playerId: PlayerId,
    val assignedPosition: Position,
    val status: AgentStatus,
)

internal class PresentationState(
    val homeGoals: Int,
    val awayGoals: Int,
    val homeShootoutGoals: Int?,
    val awayShootoutGoals: Int?,
    val slots: Array<SlotState>,
    val homePreset: TacticalPreset,
    val awayPreset: TacticalPreset,
    val possessionSide: MatchSide?,
    val period: MatchPeriod,
) {
    /** Índice da vaga entre vagas da mesma função e time (espalhamento). */
    val duplicateIndex: IntArray = IntArray(PresentationBudget.AGENT_COUNT)
    val duplicateCount: IntArray = IntArray(PresentationBudget.AGENT_COUNT)

    init {
        for (slot in slots.indices) {
            var index = 0
            var count = 0
            for (other in slots.indices) {
                if (sideOf(other) == sideOf(slot) &&
                    slots[other].assignedPosition == slots[slot].assignedPosition
                ) {
                    if (other < slot) index++
                    count++
                }
            }
            duplicateIndex[slot] = index
            duplicateCount[slot] = count
        }
    }

    fun presetOf(side: MatchSide): TacticalPreset =
        if (side == MatchSide.HOME) homePreset else awayPreset

    fun slotOf(side: MatchSide, playerId: PlayerId): Int {
        for (slot in slots.indices) {
            if (sideOf(slot) == side && slots[slot].playerId == playerId) return slot
        }
        return -1
    }

    companion object {
        fun sideOf(slot: Int): MatchSide =
            if (slot < 11) MatchSide.HOME else MatchSide.AWAY
    }
}

/** Onda de posse ambiente entre eventos reais. */
internal class PossessionWave(
    val startMinute: Double,
    val endMinute: Double,
    val holder: MatchSide,
    val startX: Double,
    val startY: Double,
    val midX: Double,
    val midY: Double,
    val endX: Double,
    val endY: Double,
    /** Peso de posse do detentor no início (transição suave de bloco). */
    val holderWeightAtStart: Double,
    /** A onda começou com recuperação de bola (fase de transição). */
    val startedWithTurnover: Boolean,
    /** Sinal do balanço lateral da trajetória da bola. */
    val swaySign: Double,
)

/** Trecho ambiente aberto pela culminação de um evento (ou pelo início). */
internal class AmbientEpoch(
    val startMinute: Double,
    /** Índice do estado vigente no trecho (0 = antes de qualquer evento). */
    val stateIndex: Int,
    val waves: List<PossessionWave>,
    /** Fase forçada no começo do trecho (saída de bola, bola parada). */
    val phaseHint: MatchPhase?,
    val phaseHintUntil: Double,
) {
    fun waveAt(timeMinute: Double): PossessionWave {
        var current = waves[0]
        for (wave in waves) {
            if (timeMinute >= wave.startMinute) current = wave else break
        }
        return current
    }
}

internal class EventTiming(
    val startMinute: Double,
    val culminationMinute: Double,
    val recoveryEndMinute: Double,
    val kind: EventMarkerKind,
    val declaredReset: Boolean,
)

internal class MatchTimeline(private val input: MatchPresentationInput) {

    /** Semente visual derivada só da identidade da partida (clubes/escalação). */
    val seed: Long

    val timings: List<EventTiming>
    val markers: List<EventMarker>

    /** states[i] é o estado antes do evento i; o último é após o fim. */
    val states: List<PresentationState>

    /** epochs[i] é o trecho ambiente do estado i. */
    val epochs: List<AmbientEpoch>

    val durationMinute: Double

    private val benchBySide: Map<MatchSide, Map<PlayerId, PlayerMatchInput>>

    init {
        val match = input.match
        var seedAcc = match.home.clubId.value * 1000003L + match.away.clubId.value
        for (player in match.home.starters) seedAcc = seedAcc * 31L + player.playerId.value
        for (player in match.away.starters) seedAcc = seedAcc * 31L + player.playerId.value
        seed = seedAcc

        benchBySide = mapOf(
            MatchSide.HOME to (match.home.starters + match.home.bench)
                .associateBy { it.playerId },
            MatchSide.AWAY to (match.away.starters + match.away.bench)
                .associateBy { it.playerId },
        )

        validateEvents()
        timings = buildTimings()
        markers = input.events.mapIndexed { index, event ->
            EventMarker(
                eventIndex = index,
                minute = event.minute,
                startMinute = timings[index].startMinute,
                culminationMinute = timings[index].culminationMinute,
                kind = timings[index].kind,
            )
        }
        states = buildStates()
        durationMinute = if (timings.isEmpty()) {
            0.0
        } else {
            max(timings.last().recoveryEndMinute, timings.last().culminationMinute)
        }
        epochs = buildEpochs()
    }

    private fun validateEvents() {
        var previousMinute = -1
        for ((index, event) in input.events.withIndex()) {
            require(event.minute in 0..120) {
                "MatchTimeline: evento $index com minuto fora de 0..120: ${event.minute}"
            }
            require(event.minute >= previousMinute) {
                "MatchTimeline: eventos fora de ordem cronológica no índice $index"
            }
            previousMinute = event.minute
            when (event) {
                is MatchEvent.Chance -> {
                    require(event.xg in 0.0..1.0) {
                        "MatchTimeline: chance $index com xG fora de 0..1: ${event.xg}"
                    }
                    requirePlayer(event.side, event.shooterId, index)
                    event.assistId?.let { requirePlayer(event.side, it, index) }
                }
                is MatchEvent.YellowCard -> requirePlayer(event.side, event.playerId, index)
                is MatchEvent.RedCard -> requirePlayer(event.side, event.playerId, index)
                is MatchEvent.Injury -> requirePlayer(event.side, event.playerId, index)
                is MatchEvent.SubstitutionMade -> {
                    requirePlayer(event.side, event.playerOffId, index)
                    requirePlayer(event.side, event.playerOnId, index)
                }
                else -> Unit
            }
        }
    }

    private fun requirePlayer(side: MatchSide, playerId: PlayerId, eventIndex: Int) {
        require(benchBySide.getValue(side).containsKey(playerId)) {
            "MatchTimeline: evento $eventIndex cita jogador ${playerId.value} " +
                "que não está na escalação/banco do time $side"
        }
    }

    private fun buildTimings(): List<EventTiming> {
        val hasShootout = input.events.any { it is MatchEvent.PenaltyShootout }
        val rankInMinute = HashMap<Int, Int>()
        val result = ArrayList<EventTiming>(input.events.size)
        for (event in input.events) {
            val timing = when (event) {
                is MatchEvent.KickOff -> EventTiming(
                    startMinute = 0.0,
                    culminationMinute = 0.0,
                    recoveryEndMinute = 0.35,
                    kind = EventMarkerKind.KICK_OFF,
                    declaredReset = true,
                )
                is MatchEvent.HalfTime -> EventTiming(
                    startMinute = 45.0,
                    culminationMinute = 45.35,
                    recoveryEndMinute = 45.9,
                    kind = EventMarkerKind.HALF_TIME,
                    declaredReset = true,
                )
                is MatchEvent.PenaltyShootout -> EventTiming(
                    startMinute = event.minute + 0.25,
                    culminationMinute = event.minute + 1.15,
                    recoveryEndMinute = event.minute + 1.45,
                    kind = EventMarkerKind.PENALTY_SHOOTOUT,
                    declaredReset = true,
                )
                is MatchEvent.FullTime -> {
                    val start = if (hasShootout) event.minute + 1.55 else event.minute.toDouble()
                    EventTiming(
                        startMinute = start,
                        culminationMinute = start + 0.3,
                        recoveryEndMinute = start + 0.7,
                        kind = EventMarkerKind.FULL_TIME,
                        declaredReset = false,
                    )
                }
                else -> {
                    // Instante dentro do minuto depende só da ordem entre os
                    // eventos daquele minuto: acrescentar eventos futuros não
                    // move a coreografia dos já existentes.
                    val rank = rankInMinute[event.minute] ?: 0
                    rankInMinute[event.minute] = rank + 1
                    val start = event.minute + 0.08 + 0.11 * min(rank, 6)
                    val window: Double
                    val recovery: Double
                    val kind: EventMarkerKind
                    var reset = false
                    when (event) {
                        is MatchEvent.Chance -> {
                            if (event.zone == ChanceZone.SET_PIECE) {
                                window = 0.30
                                recovery = 0.30
                                reset = true
                            } else {
                                window = PresentationBudget.EVENT_WINDOW_MINUTES
                                recovery = if (event.outcome == ChanceOutcome.GOAL) {
                                    0.55
                                } else {
                                    PresentationBudget.EVENT_RECOVERY_MINUTES
                                }
                            }
                            kind = if (event.outcome == ChanceOutcome.GOAL) {
                                EventMarkerKind.GOAL
                            } else {
                                EventMarkerKind.CHANCE
                            }
                        }
                        is MatchEvent.YellowCard -> {
                            window = 0.16
                            recovery = 0.18
                            kind = EventMarkerKind.YELLOW_CARD
                        }
                        is MatchEvent.RedCard -> {
                            // Sair até a lateral atravessando o campo
                            // pede janela maior que a do lance comum.
                            window = 0.40
                            recovery = 0.25
                            kind = EventMarkerKind.RED_CARD
                        }
                        is MatchEvent.Injury -> {
                            window = 0.30
                            recovery = 0.25
                            kind = EventMarkerKind.INJURY
                        }
                        is MatchEvent.SubstitutionMade -> {
                            // Idem: quem sai do flanco oposto caminha
                            // até a lateral; 0,30 virava salto.
                            window = 0.40
                            recovery = 0.25
                            kind = EventMarkerKind.SUBSTITUTION
                        }
                        is MatchEvent.PresetChanged -> {
                            window = 0.35
                            recovery = 0.0
                            kind = EventMarkerKind.PRESET_CHANGE
                        }
                        else -> {
                            window = PresentationBudget.EVENT_WINDOW_MINUTES
                            recovery = PresentationBudget.EVENT_RECOVERY_MINUTES
                            kind = EventMarkerKind.CHANCE
                        }
                    }
                    EventTiming(
                        startMinute = start,
                        culminationMinute = start + window,
                        recoveryEndMinute = start + window + recovery,
                        kind = kind,
                        declaredReset = reset,
                    )
                }
            }
            result.add(timing)
        }
        // Culminações em ordem de evento: o estado exibido é o prefixo de
        // eventos culminados, sem inversão entre coreografias vizinhas.
        var previousCulmination = -0.01
        return result.map { timing ->
            val culmination = max(timing.culminationMinute, previousCulmination + 0.01)
            previousCulmination = culmination
            if (culmination == timing.culminationMinute) {
                timing
            } else {
                EventTiming(
                    startMinute = timing.startMinute,
                    culminationMinute = culmination,
                    recoveryEndMinute = max(
                        timing.recoveryEndMinute,
                        culmination + (timing.recoveryEndMinute - timing.culminationMinute),
                    ),
                    kind = timing.kind,
                    declaredReset = timing.declaredReset,
                )
            }
        }
    }

    private fun initialState(): PresentationState {
        val slots = arrayOfNulls<SlotState>(PresentationBudget.AGENT_COUNT)
        input.match.home.starters.forEachIndexed { index, player ->
            slots[index] = SlotState(player.playerId, player.assignedPosition, AgentStatus.ON_PITCH)
        }
        input.match.away.starters.forEachIndexed { index, player ->
            slots[11 + index] =
                SlotState(player.playerId, player.assignedPosition, AgentStatus.ON_PITCH)
        }
        @Suppress("UNCHECKED_CAST")
        val filled = slots as Array<SlotState>
        return PresentationState(
            homeGoals = 0,
            awayGoals = 0,
            homeShootoutGoals = null,
            awayShootoutGoals = null,
            slots = filled,
            homePreset = input.match.home.preset,
            awayPreset = input.match.away.preset,
            possessionSide = MatchSide.HOME,
            period = MatchPeriod.FIRST_HALF,
        )
    }

    private fun buildStates(): List<PresentationState> {
        val result = ArrayList<PresentationState>(input.events.size + 1)
        var current = initialState()
        result.add(current)
        for (event in input.events) {
            current = advance(current, event)
            result.add(current)
        }
        return result
    }

    private fun advance(state: PresentationState, event: MatchEvent): PresentationState {
        var homeGoals = state.homeGoals
        var awayGoals = state.awayGoals
        var homeShootout = state.homeShootoutGoals
        var awayShootout = state.awayShootoutGoals
        var slots = state.slots
        var homePreset = state.homePreset
        var awayPreset = state.awayPreset
        var possession = state.possessionSide
        var period = state.period

        fun replaceSlot(slot: Int, replacement: SlotState) {
            if (slots === state.slots) slots = state.slots.copyOf()
            slots[slot] = replacement
        }

        when (event) {
            is MatchEvent.KickOff -> possession = MatchSide.HOME
            is MatchEvent.HalfTime -> {
                homeGoals = event.homeGoals
                awayGoals = event.awayGoals
                // Convenção de encenação: visitante sai jogando no 2º tempo.
                possession = MatchSide.AWAY
                period = MatchPeriod.SECOND_HALF
            }
            is MatchEvent.FullTime -> {
                homeGoals = event.homeGoals
                awayGoals = event.awayGoals
                possession = null
                period = MatchPeriod.FULL_TIME
            }
            is MatchEvent.Chance -> {
                homeGoals = event.homeGoalsAfter
                awayGoals = event.awayGoalsAfter
                possession = when (event.outcome) {
                    ChanceOutcome.GOAL -> event.side.opponent()
                    ChanceOutcome.SAVED, ChanceOutcome.OFF_TARGET -> event.side.opponent()
                    ChanceOutcome.BLOCKED, ChanceOutcome.WOODWORK -> event.side
                }
            }
            is MatchEvent.YellowCard -> possession = event.side.opponent()
            is MatchEvent.RedCard -> {
                possession = event.side.opponent()
                val slot = state.slotOf(event.side, event.playerId)
                if (slot >= 0) {
                    val old = state.slots[slot]
                    replaceSlot(
                        slot,
                        SlotState(old.playerId, old.assignedPosition, AgentStatus.SENT_OFF),
                    )
                }
            }
            is MatchEvent.Injury -> {
                val slot = state.slotOf(event.side, event.playerId)
                if (slot >= 0) {
                    val old = state.slots[slot]
                    replaceSlot(
                        slot,
                        SlotState(old.playerId, old.assignedPosition, AgentStatus.INJURED_OFF),
                    )
                }
            }
            is MatchEvent.SubstitutionMade -> {
                val slot = state.slotOf(event.side, event.playerOffId)
                val incoming = benchBySide.getValue(event.side)[event.playerOnId]
                if (slot >= 0 && incoming != null) {
                    replaceSlot(
                        slot,
                        SlotState(
                            playerId = event.playerOnId,
                            assignedPosition = incoming.assignedPosition,
                            status = AgentStatus.ON_PITCH,
                        ),
                    )
                }
            }
            is MatchEvent.PresetChanged -> {
                // O evento só carrega o ID. Preset customizado desconhecido
                // mantém os parâmetros vigentes na encenação (limitação
                // declarada: o motor não expõe o preset inteiro no evento).
                val preset = TacticalPresets.byId(event.newPresetId)
                if (preset != null) {
                    if (event.side == MatchSide.HOME) homePreset = preset else awayPreset = preset
                }
            }
            is MatchEvent.PenaltyShootout -> {
                homeShootout = event.homeScored
                awayShootout = event.awayScored
                possession = null
                period = MatchPeriod.PENALTY_SHOOTOUT
            }
        }

        // Evento a partir dos 90 (sem ser apito/disputa) é prorrogação.
        if (event.minute >= 90 && period == MatchPeriod.SECOND_HALF) {
            period = MatchPeriod.EXTRA_TIME
        }

        return PresentationState(
            homeGoals = homeGoals,
            awayGoals = awayGoals,
            homeShootoutGoals = homeShootout,
            awayShootoutGoals = awayShootout,
            slots = slots,
            homePreset = homePreset,
            awayPreset = awayPreset,
            possessionSide = possession,
            period = period,
        )
    }

    private fun buildEpochs(): List<AmbientEpoch> {
        val result = ArrayList<AmbientEpoch>(states.size)
        for (stateIndex in states.indices) {
            val start = if (stateIndex == 0) {
                0.0
            } else {
                timings[stateIndex - 1].culminationMinute
            }
            val end = if (stateIndex < timings.size) {
                // Margem para a base ambiente continuar válida durante a
                // coreografia do próximo evento.
                timings[stateIndex].recoveryEndMinute + 0.5
            } else {
                max(durationMinute, start) + 0.5
            }
            val ballStart = epochBallStart(stateIndex, result)
            val hint = epochPhaseHint(stateIndex, start)
            result.add(
                AmbientEpoch(
                    startMinute = start,
                    stateIndex = stateIndex,
                    waves = buildWaves(stateIndex, start, end, ballStart),
                    phaseHint = hint?.first,
                    phaseHintUntil = hint?.second ?: start,
                ),
            )
        }
        return result
    }

    private fun epochPhaseHint(stateIndex: Int, start: Double): Pair<MatchPhase, Double>? {
        if (stateIndex == 0) return MatchPhase.KICKOFF to start + 0.35
        return when (val event = input.events[stateIndex - 1]) {
            is MatchEvent.KickOff -> MatchPhase.KICKOFF to start + 0.35
            is MatchEvent.HalfTime -> MatchPhase.KICKOFF to start + 0.8
            is MatchEvent.Chance ->
                if (event.outcome == ChanceOutcome.GOAL) {
                    MatchPhase.KICKOFF to start + 0.55
                } else {
                    null
                }
            is MatchEvent.YellowCard, is MatchEvent.RedCard ->
                MatchPhase.SET_PIECE to start + 0.45
            else -> null
        }
    }

    private fun epochBallStart(stateIndex: Int, previousEpochs: List<AmbientEpoch>): PitchPoint {
        if (stateIndex == 0) return PitchPoint.CENTER
        val event = input.events[stateIndex - 1]
        return when (event) {
            is MatchEvent.KickOff, is MatchEvent.HalfTime, is MatchEvent.FullTime ->
                PitchPoint.CENTER
            is MatchEvent.PenaltyShootout -> MatchStaging.PENALTY_SPOT
            is MatchEvent.Chance -> {
                if (event.outcome == ChanceOutcome.GOAL) {
                    PitchPoint.CENTER
                } else {
                    val shotSpot = MatchStaging.shotSpotRelative(event, seed, stateIndex - 1)
                    val end = MatchStaging.shotEndRelative(event, shotSpot, seed, stateIndex - 1)
                    MatchStaging.relativeToPitch(event.side, end)
                }
            }
            else -> {
                // Paralisação: a bola ambiente continua de onde estava no
                // trecho anterior no instante da culminação.
                val previous = previousEpochs.lastOrNull() ?: return PitchPoint.CENTER
                val at = timings[stateIndex - 1].culminationMinute
                ambientBallPoint(previous, at)
            }
        }
    }

    /** Ponto da bola ambiente de um trecho, sem agentes (para encadear). */
    internal fun ambientBallPoint(epoch: AmbientEpoch, timeMinute: Double): PitchPoint {
        val wave = epoch.waveAt(timeMinute)
        val out = DoubleArray(3)
        waveBallInto(wave, timeMinute, out)
        return PitchPoint(
            FormationLayout.clamp01(out[0]),
            FormationLayout.clamp01(out[1]),
        )
    }

    internal fun waveBallInto(wave: PossessionWave, timeMinute: Double, out: DoubleArray) {
        val span = max(0.0001, wave.endMinute - wave.startMinute)
        val rawU = ((timeMinute - wave.startMinute) / span).coerceIn(0.0, 1.0)
        val u = smoothstep(rawU)
        val inv = 1.0 - u
        var x = inv * inv * wave.startX + 2.0 * inv * u * wave.midX + u * u * wave.endX
        var y = inv * inv * wave.startY + 2.0 * inv * u * wave.midY + u * u * wave.endY
        // Balanço lateral que nasce e morre nas pontas da onda: posição
        // contínua também na troca de onda.
        val sway = kotlin.math.sin(rawU * kotlin.math.PI) * 0.018 * wave.swaySign
        x += sway * 0.4
        y += sway
        out[0] = FormationLayout.clamp01(x)
        out[1] = FormationLayout.clamp01(y)
        out[2] = kotlin.math.sin(rawU * kotlin.math.PI) * 0.05
    }

    private fun buildWaves(
        stateIndex: Int,
        start: Double,
        end: Double,
        ballStart: PitchPoint,
    ): List<PossessionWave> {
        val state = states[stateIndex]
        val waves = ArrayList<PossessionWave>()
        var holder = state.possessionSide ?: MatchSide.HOME
        var waveStart = start
        var startX = ballStart.x
        var startY = ballStart.y
        var holderWeightAtStart = 1.0
        var startedWithTurnover = false
        var waveIndex = 0
        // Teto de segurança: onda mínima de 1,1 min cobre qualquer trecho.
        while (waveStart < end && waveIndex < 120) {
            val holderPreset = state.presetOf(holder)
            val opponentPreset = state.presetOf(holder.opponent())
            val hashDuration = PresentationHash.unit(
                seed, stateIndex.toLong(), waveIndex.toLong(), 41L,
            )
            var duration = 1.7 + hashDuration * 1.8
            duration *= 1.15 - holderPreset.parameters.tempo / 100.0 * 0.5
            duration *= when (holderPreset.style) {
                PlayingStyle.POSSESSION -> 1.3
                PlayingStyle.DIRECT,
                PlayingStyle.COUNTER_ATTACK,
                -> 0.8
                else -> 1.0
            }
            duration = duration.coerceIn(1.1, 4.5)

            val turnoverProbability = turnoverProbability(holderPreset, opponentPreset)
            val hashTurnover = PresentationHash.unit(
                seed, stateIndex.toLong(), waveIndex.toLong(), 42L,
            )
            val turnoverAtEnd = hashTurnover < turnoverProbability
            val hashEndX = PresentationHash.unit(
                seed, stateIndex.toLong(), waveIndex.toLong(), 43L,
            )
            val hashEndY = PresentationHash.unit(
                seed, stateIndex.toLong(), waveIndex.toLong(), 44L,
            )
            val hashMidY = PresentationHash.unit(
                seed, stateIndex.toLong(), waveIndex.toLong(), 45L,
            )
            val endRelX = if (turnoverAtEnd) {
                0.58 + hashEndX * 0.28
            } else {
                0.38 + hashEndX * 0.20
            }
            val widthFactor = 0.55 + holderPreset.parameters.width / 100.0 * 0.45
            val endRelY = 0.5 + (hashEndY - 0.5) * widthFactor
            val endPoint = FormationLayout.toPitch(holder, endRelX, endRelY)
            val startRel = FormationLayout.toRelative(holder, startX, startY)
            val midRelX = (startRel.x + endRelX) / 2.0
            val midRelY = (startRel.y + endRelY) / 2.0 + (hashMidY - 0.5) * 0.22
            val midPoint = FormationLayout.toPitch(
                holder,
                FormationLayout.clamp01(midRelX),
                FormationLayout.clamp01(midRelY),
            )
            val swaySign = if (
                PresentationHash.unit(seed, stateIndex.toLong(), waveIndex.toLong(), 46L) < 0.5
            ) {
                -1.0
            } else {
                1.0
            }
            waves.add(
                PossessionWave(
                    startMinute = waveStart,
                    endMinute = waveStart + duration,
                    holder = holder,
                    startX = startX,
                    startY = startY,
                    midX = midPoint.x,
                    midY = midPoint.y,
                    endX = endPoint.x,
                    endY = endPoint.y,
                    holderWeightAtStart = holderWeightAtStart,
                    startedWithTurnover = startedWithTurnover,
                    swaySign = swaySign,
                ),
            )

            val weightAtEnd = holderWeightAtStart +
                (1.0 - holderWeightAtStart) * smoothstep(min(1.0, duration / 0.6))
            waveStart += duration
            startX = endPoint.x
            startY = endPoint.y
            if (turnoverAtEnd) {
                holder = holder.opponent()
                holderWeightAtStart = 1.0 - weightAtEnd
                startedWithTurnover = true
            } else {
                holderWeightAtStart = weightAtEnd
                startedWithTurnover = false
            }
            waveIndex++
        }
        if (waves.isEmpty()) {
            waves.add(
                PossessionWave(
                    startMinute = start,
                    endMinute = start + 1.0,
                    holder = holder,
                    startX = ballStart.x,
                    startY = ballStart.y,
                    midX = ballStart.x,
                    midY = ballStart.y,
                    endX = ballStart.x,
                    endY = ballStart.y,
                    holderWeightAtStart = 1.0,
                    startedWithTurnover = false,
                    swaySign = 1.0,
                ),
            )
        }
        return waves
    }

    private fun turnoverProbability(
        holderPreset: TacticalPreset,
        opponentPreset: TacticalPreset,
    ): Double {
        var probability = when (holderPreset.style) {
            PlayingStyle.POSSESSION -> 0.42
            PlayingStyle.DIRECT -> 0.82
            PlayingStyle.COUNTER_ATTACK -> 0.80
            PlayingStyle.LOW_BLOCK -> 0.78
            else -> 0.68
        }
        if (opponentPreset.style ==
            PlayingStyle.HIGH_PRESS
        ) {
            probability += 0.12
        }
        probability += (opponentPreset.parameters.pressingIntensity - 50) / 100.0 * 0.10
        probability -= (holderPreset.parameters.riskTaking - 50) / 100.0 * 0.06
        return probability.coerceIn(0.30, 0.90)
    }

    companion object {
        internal fun smoothstep(value: Double): Double {
            val t = value.coerceIn(0.0, 1.0)
            return t * t * (3.0 - 2.0 * t)
        }
    }
}
