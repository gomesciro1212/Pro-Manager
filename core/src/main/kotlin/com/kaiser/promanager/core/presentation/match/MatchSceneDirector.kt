package com.kaiser.promanager.core.presentation.match

import com.kaiser.promanager.core.match.ChanceOutcome
import com.kaiser.promanager.core.match.ChanceZone
import com.kaiser.promanager.core.match.MatchEvent
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.match.opponent
import com.kaiser.promanager.core.model.PlayingStyle
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Diretor da cena 2D: transforma eventos já decididos pelo motor em
 * movimento contínuo e determinístico dos 22 agentes e da bola.
 *
 * Como a cena é montada em um instante `t`:
 * 1. O estado exibido (placar, relógio, escalação, presets, período) é o
 *    prefixo de eventos culminados até `t`. Nada é acumulado entre quadros.
 * 2. A base é a encenação ambiente do trecho vigente: formação e funções das
 *    vagas moduladas pelo preset (linha, largura, pressão, diretividade,
 *    estilo), bloco que sobe/desce com a onda de posse ambiente e balanço
 *    individual determinístico.
 * 3. Eventos em coreografia (começaram, ainda não acomodaram) entram como
 *    sobreposição com easing: a pose sai da base, atinge a encenação do
 *    lance na culminação (chute no ponto da zona/xG, bola no desfecho
 *    registrado, substituído na lateral, expulso saindo) e acomoda de volta
 *    ao ambiente do novo estado. Posição é contínua em todo instante; nem
 *    reposição declarada (bola parada, pênaltis, saída de bola) teleporta —
 *    os agentes caminham interpolados até a nova formação.
 *
 * A disputa de pênaltis do motor é um evento agregado (vencedor e placar da
 * disputa, sem cobrança a cobrança): a encenação mostra a preparação na
 * marca do pênalti e o placar da disputa, sem inventar cobranças, defesas
 * ou erros que o evento não contém.
 */
class MatchSceneDirector(input: MatchPresentationInput) {

    private val events: List<MatchEvent> = input.events
    private val timeline: MatchTimeline = MatchTimeline(input)

    /** Marcos de evento para salto direto e lista de lances. */
    val markers: List<EventMarker> get() = timeline.markers

    /** Fim da linha do tempo de apresentação, em minutos de jogo. */
    val durationMinute: Double get() = timeline.durationMinute

    private val eventStartAgentX: MutableList<DoubleArray> = ArrayList()
    private val eventStartAgentY: MutableList<DoubleArray> = ArrayList()
    private val eventStartBall: MutableList<DoubleArray> = ArrayList()

    init {
        // Pose de partida de cada coreografia, pré-calculada uma vez fora do
        // caminho de desenho (cartão/lesão/substituição partem dela).
        val buffer = SceneBuffer()
        for (index in events.indices) {
            evaluate(timeline.timings[index].startMinute, buffer)
            eventStartAgentX.add(buffer.scratchAgentX.copyOf())
            eventStartAgentY.add(buffer.scratchAgentY.copyOf())
            eventStartBall.add(buffer.ballScratch.copyOf())
        }
    }

    /** Instante de salto para um evento: sua culminação (placar já reflete). */
    fun seekTimeForEvent(eventIndex: Int): Double {
        require(eventIndex in events.indices) {
            "MatchSceneDirector: índice de evento fora da lista: $eventIndex"
        }
        return timeline.timings[eventIndex].culminationMinute
    }

    fun createPlaybackClock(): MatchPlaybackClock = MatchPlaybackClock(
        durationMinute = durationMinute,
        eventCulminationMinutes = markers.map { it.culminationMinute },
    )

    /**
     * Cena imutável em [timeMinute] (limitado à linha do tempo). Aloca
     * objetos; para desenho por quadro use [fillBuffer].
     */
    fun sceneAt(timeMinute: Double): SceneSnapshot {
        val buffer = SceneBuffer()
        evaluate(timeMinute, buffer)
        val state = timeline.states[buffer.stateIndex]
        val agents = ArrayList<AgentSnapshot>(PresentationBudget.AGENT_COUNT)
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            val slotState = state.slots[slot]
            agents.add(
                AgentSnapshot(
                    slotIndex = slot,
                    side = PresentationState.sideOf(slot),
                    playerId = slotState.playerId,
                    assignedPosition = slotState.assignedPosition,
                    position = PitchPoint(
                        buffer.agentX[slot].toDouble().coerceIn(0.0, 1.0),
                        buffer.agentY[slot].toDouble().coerceIn(0.0, 1.0),
                    ),
                    status = slotState.status,
                    hasBall = slot == buffer.ballOwnerSlot,
                    isDown = slot == buffer.downSlot,
                ),
            )
        }
        val ownerSlot = buffer.ballOwnerSlot
        return SceneSnapshot(
            timeMinute = buffer.timeMinute,
            clockMinute = buffer.clockMinute,
            period = buffer.period,
            phase = buffer.phase,
            homeGoals = buffer.homeGoals,
            awayGoals = buffer.awayGoals,
            homeShootoutGoals = state.homeShootoutGoals,
            awayShootoutGoals = state.awayShootoutGoals,
            possessionSide = buffer.possessionSide,
            agents = agents,
            ball = BallSnapshot(
                position = PitchPoint(
                    buffer.ballX.toDouble().coerceIn(0.0, 1.0),
                    buffer.ballY.toDouble().coerceIn(0.0, 1.0),
                ),
                height = buffer.ballHeight.toDouble().coerceIn(0.0, 1.0),
                ownerSide = if (ownerSlot >= 0) {
                    PresentationState.sideOf(ownerSlot)
                } else {
                    buffer.possessionSide
                },
                ownerPlayerId = if (ownerSlot >= 0) {
                    state.slots[ownerSlot].playerId
                } else {
                    null
                },
                inFlight = buffer.ballInFlight,
            ),
            activeEventIndex = buffer.activeEventIndex,
            declaredReset = buffer.declaredReset,
        )
    }

    /**
     * Preenche [buffer] com a cena em [timeMinute] sem alocar objetos novos:
     * caminho de desenho por quadro no Redmi 12.
     */
    fun fillBuffer(timeMinute: Double, buffer: SceneBuffer) {
        evaluate(timeMinute, buffer)
    }

    // ------------------------------------------------------------------
    // Avaliação da cena
    // ------------------------------------------------------------------

    private fun evaluate(rawTime: Double, buffer: SceneBuffer) {
        val time = rawTime.coerceIn(0.0, max(0.0, timeline.durationMinute))
        var culminated = 0
        for (timing in timeline.timings) {
            if (timing.culminationMinute <= time) culminated++ else break
        }
        val state = timeline.states[culminated]

        var firstActive = -1
        var lastActive = -1
        for (index in events.indices) {
            val timing = timeline.timings[index]
            if (time >= timing.startMinute && time < timing.recoveryEndMinute) {
                if (firstActive < 0) firstActive = index
                lastActive = index
            }
        }

        val baseEpoch = if (firstActive >= 0) {
            timeline.epochs[firstActive]
        } else {
            timeline.epochs[culminated]
        }
        var possession = ambientInto(
            baseEpoch, time, buffer,
            buffer.scratchAgentX, buffer.scratchAgentY, buffer.ballScratch,
        )
        var phase = ambientPhase(baseEpoch, time)
        var declaredReset = baseEpoch.phaseHint != null && time < baseEpoch.phaseHintUntil
        var downSlot = -1

        if (firstActive >= 0) {
            for (index in firstActive..lastActive) {
                val timing = timeline.timings[index]
                if (time < timing.startMinute || time >= timing.recoveryEndMinute) continue
                applyOverlay(index, time, buffer)
                if (events[index] is MatchEvent.Injury &&
                    time < timing.culminationMinute + 0.1
                ) {
                    val injury = events[index] as MatchEvent.Injury
                    downSlot = timeline.states[index].slotOf(injury.side, injury.playerId)
                }
            }
            phase = overlayPhase(lastActive, time, phase)
            possession = overlayPossession(lastActive, time, possession)
            declaredReset = timeline.timings[lastActive].declaredReset ||
                (phase == MatchPhase.KICKOFF && lastActive >= 0)
        }

        var period = state.period
        if (lastActive >= 0) {
            period = when (events[lastActive]) {
                is MatchEvent.HalfTime -> MatchPeriod.HALF_TIME
                is MatchEvent.PenaltyShootout -> MatchPeriod.PENALTY_SHOOTOUT
                is MatchEvent.FullTime -> MatchPeriod.FULL_TIME
                else -> period
            }
        }

        val ballInFlight = lastActive >= 0 && isShotInFlight(lastActive, time)
        var ownerSlot = -1
        if (!ballInFlight) {
            var bestDistance = 0.04 * 0.04
            for (slot in 0 until PresentationBudget.AGENT_COUNT) {
                if (state.slots[slot].status != AgentStatus.ON_PITCH) continue
                val dx = buffer.scratchAgentX[slot] - buffer.ballScratch[0]
                val dy = buffer.scratchAgentY[slot] - buffer.ballScratch[1]
                val distance = dx * dx + dy * dy
                if (distance < bestDistance) {
                    bestDistance = distance
                    ownerSlot = slot
                }
            }
        }

        buffer.timeMinute = time
        buffer.clockMinute = when (period) {
            // Apito/disputa mostram o minuto final real (90 ou 120).
            MatchPeriod.PENALTY_SHOOTOUT, MatchPeriod.FULL_TIME ->
                if (lastActive >= 0) events[lastActive].minute else 90
            MatchPeriod.HALF_TIME -> 45
            else -> floor(time).toInt().coerceIn(0, 120)
        }
        buffer.period = period
        buffer.phase = phase
        buffer.homeGoals = state.homeGoals
        buffer.awayGoals = state.awayGoals
        buffer.possessionSide = possession
        buffer.activeEventIndex = if (lastActive >= 0) lastActive else null
        buffer.declaredReset = declaredReset
        buffer.ballInFlight = ballInFlight
        buffer.ballOwnerSlot = ownerSlot
        buffer.stateIndex = culminated
        buffer.downSlot = downSlot
        buffer.ballX = buffer.ballScratch[0].toFloat()
        buffer.ballY = buffer.ballScratch[1].toFloat()
        buffer.ballHeight = buffer.ballScratch[2].toFloat()
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            buffer.agentX[slot] = buffer.scratchAgentX[slot].toFloat()
            buffer.agentY[slot] = buffer.scratchAgentY[slot].toFloat()
            buffer.agentOnPitch[slot] =
                if (state.slots[slot].status == AgentStatus.ON_PITCH) 1 else 0
            buffer.agentDown[slot] = if (slot == downSlot) 1 else 0
        }
    }

    private fun isShotInFlight(eventIndex: Int, time: Double): Boolean {
        val event = events[eventIndex] as? MatchEvent.Chance ?: return false
        val timing = timeline.timings[eventIndex]
        if (time >= timing.culminationMinute) return false
        val progress = progressOf(timing, time)
        return progress >= 0.68 && event.outcome != ChanceOutcome.BLOCKED
    }

    private fun progressOf(timing: EventTiming, time: Double): Double {
        val span = timing.culminationMinute - timing.startMinute
        if (span <= 0.0) return 1.0
        return ((time - timing.startMinute) / span).coerceIn(0.0, 1.0)
    }

    private fun overlayPhase(eventIndex: Int, time: Double, fallback: MatchPhase): MatchPhase {
        val timing = timeline.timings[eventIndex]
        return when (val event = events[eventIndex]) {
            is MatchEvent.KickOff -> MatchPhase.KICKOFF
            is MatchEvent.HalfTime -> MatchPhase.HALF_TIME
            is MatchEvent.FullTime -> MatchPhase.FULL_TIME
            is MatchEvent.PenaltyShootout -> MatchPhase.PENALTY_SHOOTOUT
            is MatchEvent.Chance -> when {
                time < timing.culminationMinute ->
                    if (event.zone == ChanceZone.SET_PIECE && progressOf(timing, time) < 0.55) {
                        MatchPhase.SET_PIECE
                    } else {
                        MatchPhase.CHANCE
                    }
                event.outcome == ChanceOutcome.GOAL -> {
                    val recoverySpan = timing.recoveryEndMinute - timing.culminationMinute
                    val r = if (recoverySpan > 0.0) {
                        (time - timing.culminationMinute) / recoverySpan
                    } else {
                        1.0
                    }
                    if (r < 0.45) MatchPhase.GOAL_CELEBRATION else MatchPhase.KICKOFF
                }
                else -> fallback
            }
            is MatchEvent.YellowCard, is MatchEvent.RedCard,
            is MatchEvent.Injury, is MatchEvent.SubstitutionMade,
            -> MatchPhase.STOPPAGE
            is MatchEvent.PresetChanged -> fallback
        }
    }

    private fun overlayPossession(
        eventIndex: Int,
        time: Double,
        fallback: MatchSide?,
    ): MatchSide? {
        val timing = timeline.timings[eventIndex]
        if (time >= timing.culminationMinute) {
            return timeline.states[eventIndex + 1].possessionSide ?: fallback
        }
        return when (val event = events[eventIndex]) {
            is MatchEvent.Chance -> event.side
            is MatchEvent.YellowCard -> event.side.opponent()
            is MatchEvent.RedCard -> event.side.opponent()
            is MatchEvent.HalfTime, is MatchEvent.FullTime,
            is MatchEvent.PenaltyShootout,
            -> null
            else -> fallback
        }
    }

    // ------------------------------------------------------------------
    // Encenação ambiente
    // ------------------------------------------------------------------

    private fun ambientPhase(epoch: AmbientEpoch, time: Double): MatchPhase {
        val state = timeline.states[epoch.stateIndex]
        when (state.period) {
            MatchPeriod.PENALTY_SHOOTOUT -> return MatchPhase.PENALTY_SHOOTOUT
            MatchPeriod.FULL_TIME -> return MatchPhase.FULL_TIME
            else -> Unit
        }
        val hint = epoch.phaseHint
        if (hint != null && time < epoch.phaseHintUntil) return hint
        val wave = epoch.waveAt(time)
        val elapsed = time - wave.startMinute
        val holderStyle = state.presetOf(wave.holder).style
        if (wave.startedWithTurnover && elapsed < 0.45) return MatchPhase.TRANSITION
        if ((holderStyle == PlayingStyle.COUNTER_ATTACK ||
                holderStyle == PlayingStyle.DIRECT) && elapsed < 0.7
        ) {
            return MatchPhase.TRANSITION
        }
        val span = max(0.0001, wave.endMinute - wave.startMinute)
        val progress = ((time - wave.startMinute) / span).coerceIn(0.0, 1.0)
        return if (progress < 0.32) MatchPhase.BUILD_UP else MatchPhase.POSITIONAL_ATTACK
    }

    /**
     * Pose ambiente do trecho em [time], escrita nos arrays dados.
     * Devolve o time com a posse ambiente (ou `null` em encenação parada).
     */
    private fun ambientInto(
        epoch: AmbientEpoch,
        time: Double,
        buffer: SceneBuffer,
        outX: DoubleArray,
        outY: DoubleArray,
        ballOut: DoubleArray,
    ): MatchSide? {
        val state = timeline.states[epoch.stateIndex]
        when (state.period) {
            MatchPeriod.PENALTY_SHOOTOUT -> {
                shootoutStagingInto(state, time, outX, outY)
                ballOut[0] = MatchStaging.PENALTY_SPOT.x
                ballOut[1] = MatchStaging.PENALTY_SPOT.y
                ballOut[2] = 0.0
                return null
            }
            MatchPeriod.FULL_TIME -> {
                fullTimeStagingInto(state, time, outX, outY)
                ballOut[0] = 0.5
                ballOut[1] = 0.5
                ballOut[2] = 0.0
                return null
            }
            else -> Unit
        }

        val wave = epoch.waveAt(time)
        timeline.waveBallInto(wave, time, ballOut)
        val holderWeight = wave.holderWeightAtStart +
            (1.0 - wave.holderWeightAtStart) *
            MatchTimeline.smoothstep(min(1.0, max(0.0, time - wave.startMinute) / 0.6))

        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            val side = PresentationState.sideOf(slot)
            val slotState = state.slots[slot]
            if (slotState.status != AgentStatus.ON_PITCH) {
                benchPointInto(slot, side, outX, outY)
                continue
            }
            val preset = state.presetOf(side)
            val parameters = preset.parameters
            FormationLayout.baseRelativeInto(
                slotState.assignedPosition,
                state.duplicateIndex[slot],
                state.duplicateCount[slot],
                preset,
                buffer.relScratch,
            )
            var relX = buffer.relScratch[0]
            var relY = buffer.relScratch[1]
            val possessionWeight = if (side == wave.holder) holderWeight else 1.0 - holderWeight
            val ballRelY = if (side == MatchSide.HOME) ballOut[1] else 1.0 - ballOut[1]
            val line = slotState.assignedPosition.line

            val widthFactor = lerp(
                0.82,
                0.72 + parameters.width / 100.0 * 0.55,
                possessionWeight,
            )
            relY = 0.5 + (relY - 0.5) * widthFactor

            val lineShift = (parameters.defensiveLineHeight - 50) / 50.0 * 0.06 *
                (1.0 - 0.45 * possessionWeight)
            relX += when (line) {
                PositionLine.DEFENCE -> lineShift
                PositionLine.MIDFIELD -> lineShift * 0.55
                PositionLine.ATTACK -> lineShift * 0.25
                PositionLine.GOALKEEPER -> lineShift * 0.3
            }

            val lineFactor = when (line) {
                PositionLine.DEFENCE -> 0.7
                PositionLine.MIDFIELD -> 1.0
                PositionLine.ATTACK -> 0.85
                PositionLine.GOALKEEPER -> 0.25
            }
            // Deslocamento do bloco como função contínua do peso de posse
            // do próprio time: interpolar entre o bloco sem bola (peso 0)
            // e o bloco com bola (peso 1). Ramificar por detentor da onda
            // teleportava o bloco na troca de posse ambiente, porque as
            // duas fórmulas não coincidiam nos extremos do peso.
            val ownAttackProgress = if (side == MatchSide.HOME) {
                ballOut[0]
            } else {
                1.0 - ballOut[0]
            }
            val ownShift = (0.02 + 0.13 * ownAttackProgress) * lineFactor
            val pressFactor = parameters.pressingIntensity / 100.0 *
                (0.4 + parameters.counterPressing / 100.0 * 0.6)
            var opponentShift =
                -(0.015 + 0.075 * (1.0 - ownAttackProgress)) * lineFactor
            if (line == PositionLine.ATTACK) {
                opponentShift += pressFactor * 0.09
            } else if (line == PositionLine.MIDFIELD) {
                opponentShift += pressFactor * 0.05
            }
            if ((preset.style == PlayingStyle.COUNTER_ATTACK ||
                    preset.style == PlayingStyle.LOW_BLOCK) &&
                line == PositionLine.ATTACK
            ) {
                // Referência isolada esperando a transição.
                opponentShift += 0.07
            }
            relX += lerp(opponentShift, ownShift, possessionWeight)

            when (slotState.assignedPosition) {
                Position.RB, Position.LB, Position.RWB, Position.LWB ->
                    relX += possessionWeight * (0.04 + parameters.width / 100.0 * 0.06)
                Position.RW, Position.LW -> relX += possessionWeight * 0.04
                Position.ST, Position.CF -> relX += possessionWeight * 0.035
                else -> Unit
            }

            if (line == PositionLine.GOALKEEPER) {
                relX = 0.035 + lineShift * 0.3 + possessionWeight * 0.02
                relY = lerp(relY, ballRelY, 0.38)
            } else {
                val compact = lerp(0.20, 0.06, possessionWeight)
                relY += (ballRelY - relY) * compact
            }

            val swayPhase = PresentationHash.unit(
                timeline.seed, slotState.playerId.value, 77L, epoch.stateIndex.toLong(),
            ) * 6.283185307179586
            val swayFrequency = 1.6 + parameters.tempo / 100.0 * 1.4
            relX += sin(time * swayFrequency + swayPhase) * 0.006
            relY += cos(time * swayFrequency * 0.9 + swayPhase) * 0.007

            relX = relX.coerceIn(0.018, 0.982)
            relY = relY.coerceIn(0.025, 0.975)
            writePitch(side, relX, relY, slot, outX, outY)
        }
        return wave.holder
    }

    // ------------------------------------------------------------------
    // Sobreposição de evento
    // ------------------------------------------------------------------

    private fun applyOverlay(eventIndex: Int, time: Double, buffer: SceneBuffer) {
        val timing = timeline.timings[eventIndex]
        val event = events[eventIndex]
        if (time < timing.culminationMinute) {
            val progress = progressOf(timing, time)
            val weight = MatchTimeline.smoothstep(progress)
            if (weight <= 0.0) return
            overlayTargetInto(eventIndex, progress, time, buffer)
            blendAgents(buffer, weight)
            blendBall(buffer, weight)
            return
        }
        val recoverySpan = timing.recoveryEndMinute - timing.culminationMinute
        if (recoverySpan <= 0.0) return
        val recovery = ((time - timing.culminationMinute) / recoverySpan).coerceIn(0.0, 1.0)
        overlayTargetInto(eventIndex, 1.0, time, buffer)
        ambientInto(
            timeline.epochs[eventIndex + 1], time, buffer,
            buffer.ambientAgentX, buffer.ambientAgentY, buffer.ballAmbient,
        )
        if (event is MatchEvent.Injury) {
            // Com substituição sobreposta a caminho, o lesionado fica
            // caído: quem o leva à lateral é a coreografia da troca.
            // Acomodar para o ponto do banco somava as duas velocidades
            // e o agente atravessava o campo num salto.
            val slot = timeline.states[eventIndex].slotOf(event.side, event.playerId)
            val substitutionFollows = slot >= 0 && events.indices.any { index ->
                index > eventIndex &&
                    timeline.timings[index].startMinute < timing.recoveryEndMinute &&
                    (events[index] as? MatchEvent.SubstitutionMade)?.let {
                        it.side == event.side && it.playerOffId == event.playerId
                    } == true
            }
            if (substitutionFollows) {
                buffer.ambientAgentX[slot] = buffer.targetAgentX[slot]
                buffer.ambientAgentY[slot] = buffer.targetAgentY[slot]
            }
        }
        val isGoal = event is MatchEvent.Chance && event.outcome == ChanceOutcome.GOAL
        if (isGoal) {
            applyGoalRecovery(eventIndex, event as MatchEvent.Chance, recovery, buffer)
            return
        }
        val weight = MatchTimeline.smoothstep(recovery)
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            buffer.scratchAgentX[slot] = lerp(
                buffer.targetAgentX[slot], buffer.ambientAgentX[slot], weight,
            )
            buffer.scratchAgentY[slot] = lerp(
                buffer.targetAgentY[slot], buffer.ambientAgentY[slot], weight,
            )
        }
        for (axis in 0..2) {
            buffer.ballScratch[axis] = lerp(
                buffer.ballTarget[axis], buffer.ballAmbient[axis], weight,
            )
        }
    }

    private fun applyGoalRecovery(
        eventIndex: Int,
        event: MatchEvent.Chance,
        recovery: Double,
        buffer: SceneBuffer,
    ) {
        val stateBefore = timeline.states[eventIndex]
        val scorerSlot = stateBefore.slotOf(event.side, event.shooterId)
        if (recovery < 0.45) {
            val weight = MatchTimeline.smoothstep(recovery / 0.45)
            for (slot in 0 until PresentationBudget.AGENT_COUNT) {
                celebrationPointInto(slot, event, scorerSlot, buffer, buffer.celebScratch)
                buffer.scratchAgentX[slot] = lerp(
                    buffer.targetAgentX[slot], buffer.celebScratch[0], weight,
                )
                buffer.scratchAgentY[slot] = lerp(
                    buffer.targetAgentY[slot], buffer.celebScratch[1], weight,
                )
            }
            buffer.ballScratch[0] = buffer.ballTarget[0]
            buffer.ballScratch[1] = buffer.ballTarget[1]
            buffer.ballScratch[2] = 0.0
        } else {
            val weight = MatchTimeline.smoothstep((recovery - 0.45) / 0.55)
            for (slot in 0 until PresentationBudget.AGENT_COUNT) {
                celebrationPointInto(slot, event, scorerSlot, buffer, buffer.celebScratch)
                buffer.scratchAgentX[slot] = lerp(
                    buffer.celebScratch[0], buffer.ambientAgentX[slot], weight,
                )
                buffer.scratchAgentY[slot] = lerp(
                    buffer.celebScratch[1], buffer.ambientAgentY[slot], weight,
                )
            }
            for (axis in 0..2) {
                buffer.ballScratch[axis] = lerp(
                    buffer.ballTarget[axis], buffer.ballAmbient[axis], weight,
                )
            }
        }
    }

    private fun celebrationPointInto(
        slot: Int,
        event: MatchEvent.Chance,
        scorerSlot: Int,
        buffer: SceneBuffer,
        out: DoubleArray,
    ) {
        val targetX = buffer.targetAgentX[slot]
        val targetY = buffer.targetAgentY[slot]
        if (scorerSlot < 0) {
            out[0] = targetX
            out[1] = targetY
            return
        }
        val cornerX = if (event.side == MatchSide.HOME) 0.965 else 0.035
        val cornerY = if (buffer.targetAgentY[scorerSlot] < 0.5) 0.09 else 0.91
        val side = PresentationState.sideOf(slot)
        when {
            slot == scorerSlot -> {
                out[0] = cornerX
                out[1] = cornerY
            }
            side == event.side -> {
                val converge = 0.4 + PresentationHash.unit(
                    timeline.seed, slot.toLong(), 55L, scorerSlot.toLong(),
                ) * 0.25
                out[0] = lerp(targetX, cornerX, converge)
                out[1] = lerp(targetY, cornerY, converge)
            }
            else -> {
                out[0] = lerp(targetX, 0.5, 0.22)
                out[1] = lerp(targetY, 0.5, 0.22)
            }
        }
    }

    private fun blendAgents(buffer: SceneBuffer, weight: Double) {
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            buffer.scratchAgentX[slot] = lerp(
                buffer.scratchAgentX[slot], buffer.targetAgentX[slot], weight,
            )
            buffer.scratchAgentY[slot] = lerp(
                buffer.scratchAgentY[slot], buffer.targetAgentY[slot], weight,
            )
        }
    }

    private fun blendBall(buffer: SceneBuffer, weight: Double) {
        for (axis in 0..2) {
            buffer.ballScratch[axis] = lerp(
                buffer.ballScratch[axis], buffer.ballTarget[axis], weight,
            )
        }
    }

    /** Pose-alvo da coreografia do evento, nos arrays de alvo do buffer. */
    private fun overlayTargetInto(
        eventIndex: Int,
        progress: Double,
        time: Double,
        buffer: SceneBuffer,
    ) {
        val event = events[eventIndex]
        val stateBefore = timeline.states[eventIndex]
        val stateAfter = timeline.states[eventIndex + 1]
        val timing = timeline.timings[eventIndex]
        when (event) {
            is MatchEvent.KickOff -> {
                kickoffStagingInto(stateAfter, buffer, buffer.targetAgentX, buffer.targetAgentY)
                setBallTarget(buffer, 0.5, 0.5, 0.0)
            }
            is MatchEvent.HalfTime -> {
                tunnelStagingInto(stateBefore, buffer.targetAgentX, buffer.targetAgentY)
                setBallTarget(buffer, 0.5, 0.5, 0.0)
            }
            is MatchEvent.FullTime -> {
                fullTimeStagingInto(
                    stateAfter, timing.culminationMinute,
                    buffer.targetAgentX, buffer.targetAgentY,
                )
                setBallTarget(buffer, 0.5, 0.5, 0.0)
            }
            is MatchEvent.PenaltyShootout -> {
                shootoutStagingInto(
                    stateAfter, timing.culminationMinute,
                    buffer.targetAgentX, buffer.targetAgentY,
                )
                setBallTarget(
                    buffer,
                    MatchStaging.PENALTY_SPOT.x,
                    MatchStaging.PENALTY_SPOT.y,
                    0.0,
                )
            }
            is MatchEvent.PresetChanged -> {
                // Alvo móvel: o bloco desliza para a nova formação/preset.
                ambientInto(
                    timeline.epochs[eventIndex + 1], time, buffer,
                    buffer.targetAgentX, buffer.targetAgentY, buffer.ballTarget,
                )
            }
            is MatchEvent.SubstitutionMade -> {
                ambientInto(
                    timeline.epochs[eventIndex + 1], timing.culminationMinute, buffer,
                    buffer.targetAgentX, buffer.targetAgentY, buffer.ballAmbient,
                )
                val slot = stateBefore.slotOf(event.side, event.playerOffId)
                if (slot >= 0) {
                    buffer.targetAgentX[slot] = MatchStaging.TOUCHLINE_POINT.x
                    buffer.targetAgentY[slot] = MatchStaging.TOUCHLINE_POINT.y
                }
                copyStartBall(eventIndex, buffer)
            }
            is MatchEvent.YellowCard -> {
                ambientInto(
                    timeline.epochs[eventIndex + 1], timing.culminationMinute, buffer,
                    buffer.targetAgentX, buffer.targetAgentY, buffer.ballAmbient,
                )
                val slot = stateBefore.slotOf(event.side, event.playerId)
                if (slot >= 0 && eventIndex < eventStartBall.size) {
                    buffer.targetAgentX[slot] = lerp(
                        eventStartBall[eventIndex][0], 0.5, 0.06,
                    )
                    buffer.targetAgentY[slot] = lerp(
                        eventStartBall[eventIndex][1], 0.5, 0.06,
                    )
                }
                copyStartBall(eventIndex, buffer)
            }
            is MatchEvent.RedCard -> {
                ambientInto(
                    timeline.epochs[eventIndex + 1], timing.culminationMinute, buffer,
                    buffer.targetAgentX, buffer.targetAgentY, buffer.ballAmbient,
                )
                val slot = stateBefore.slotOf(event.side, event.playerId)
                if (slot >= 0) {
                    buffer.targetAgentX[slot] =
                        0.44 + (slot % 11) * 0.012
                    buffer.targetAgentY[slot] = MatchStaging.TOUCHLINE_POINT.y
                }
                copyStartBall(eventIndex, buffer)
            }
            is MatchEvent.Injury -> {
                ambientInto(
                    timeline.epochs[eventIndex + 1], timing.culminationMinute, buffer,
                    buffer.targetAgentX, buffer.targetAgentY, buffer.ballAmbient,
                )
                val slot = stateBefore.slotOf(event.side, event.playerId)
                if (slot >= 0 && eventIndex < eventStartAgentX.size) {
                    val downX = eventStartAgentX[eventIndex][slot]
                    val downY = eventStartAgentY[eventIndex][slot]
                    buffer.targetAgentX[slot] = downX
                    buffer.targetAgentY[slot] = downY
                    // Companheiros mais próximos cercam o jogador caído.
                    for (other in 0 until PresentationBudget.AGENT_COUNT) {
                        if (other == slot) continue
                        if (PresentationState.sideOf(other) != event.side) continue
                        val dx = eventStartAgentX[eventIndex][other] - downX
                        val dy = eventStartAgentY[eventIndex][other] - downY
                        if (dx * dx + dy * dy < 0.045) {
                            buffer.targetAgentX[other] = lerp(
                                buffer.targetAgentX[other], downX, 0.45,
                            )
                            buffer.targetAgentY[other] = lerp(
                                buffer.targetAgentY[other], downY, 0.45,
                            )
                        }
                    }
                    setBallTarget(buffer, downX, downY, 0.0)
                } else {
                    copyStartBall(eventIndex, buffer)
                }
            }
            is MatchEvent.Chance -> {
                chanceStagingInto(event, eventIndex, stateBefore, buffer)
                chanceBallInto(event, eventIndex, progress, buffer)
            }
        }
    }

    private fun setBallTarget(buffer: SceneBuffer, x: Double, y: Double, height: Double) {
        buffer.ballTarget[0] = x
        buffer.ballTarget[1] = y
        buffer.ballTarget[2] = height
    }

    private fun copyStartBall(eventIndex: Int, buffer: SceneBuffer) {
        if (eventIndex < eventStartBall.size) {
            buffer.ballTarget[0] = eventStartBall[eventIndex][0]
            buffer.ballTarget[1] = eventStartBall[eventIndex][1]
            buffer.ballTarget[2] = 0.0
        } else {
            setBallTarget(buffer, 0.5, 0.5, 0.0)
        }
    }

    private fun chanceStagingInto(
        event: MatchEvent.Chance,
        eventIndex: Int,
        stateBefore: PresentationState,
        buffer: SceneBuffer,
    ) {
        // spotScratch: [0,1] chute relativo, [2,3] assistência no campo.
        MatchStaging.shotSpotRelativeInto(event, timeline.seed, eventIndex, buffer.spotScratch, 0)
        val shotRelX = buffer.spotScratch[0]
        val shotRelY = buffer.spotScratch[1]
        val shotPitchX = if (event.side == MatchSide.HOME) shotRelX else 1.0 - shotRelX
        val shotPitchY = if (event.side == MatchSide.HOME) shotRelY else 1.0 - shotRelY
        val hasAssist = event.assistId != null
        if (hasAssist) {
            MatchStaging.assistSpotRelativeInto(
                event, shotRelX, shotRelY, timeline.seed, eventIndex, buffer.spotScratch, 2,
            )
            if (event.side != MatchSide.HOME) {
                buffer.spotScratch[2] = 1.0 - buffer.spotScratch[2]
                buffer.spotScratch[3] = 1.0 - buffer.spotScratch[3]
            }
        }
        val defendingSide = event.side.opponent()

        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            val side = PresentationState.sideOf(slot)
            val slotState = stateBefore.slots[slot]
            if (slotState.status != AgentStatus.ON_PITCH) {
                benchPointInto(slot, side, buffer.targetAgentX, buffer.targetAgentY)
                continue
            }
            val preset = stateBefore.presetOf(side)
            FormationLayout.baseRelativeInto(
                slotState.assignedPosition,
                stateBefore.duplicateIndex[slot],
                stateBefore.duplicateCount[slot],
                preset,
                buffer.relScratch,
            )
            var relX = buffer.relScratch[0]
            var relY = buffer.relScratch[1]
            val line = slotState.assignedPosition.line
            if (side == event.side) {
                val push = when (event.zone) {
                    ChanceZone.SET_PIECE -> when (line) {
                        PositionLine.DEFENCE -> 0.24
                        PositionLine.MIDFIELD -> 0.22
                        PositionLine.ATTACK -> 0.13
                        PositionLine.GOALKEEPER -> 0.06
                    }
                    ChanceZone.COUNTER -> when (line) {
                        PositionLine.DEFENCE -> 0.07
                        PositionLine.MIDFIELD -> 0.16
                        PositionLine.ATTACK -> 0.12
                        PositionLine.GOALKEEPER -> 0.03
                    }
                    else -> when (line) {
                        PositionLine.DEFENCE -> 0.17
                        PositionLine.MIDFIELD -> 0.21
                        PositionLine.ATTACK -> 0.13
                        PositionLine.GOALKEEPER -> 0.05
                    }
                }
                relX += push
                val compact = if (event.zone == ChanceZone.SET_PIECE) 0.4 else 0.25
                relY += (shotRelY - relY) * compact
            } else {
                val depthScale = when (event.zone) {
                    ChanceZone.SET_PIECE -> 0.5
                    ChanceZone.COUNTER -> 0.85
                    ChanceZone.HIGH_TURNOVER -> 0.78
                    else -> 0.62
                }
                relX *= depthScale
                val defendingShotY = 1.0 - shotRelY
                relY += (defendingShotY - relY) * 0.35
                if (line == PositionLine.GOALKEEPER) {
                    relX = 0.028
                    relY = 0.5 + (defendingShotY - 0.5) * 0.45
                }
            }
            relX = relX.coerceIn(0.018, 0.982)
            relY = relY.coerceIn(0.025, 0.975)
            writePitch(side, relX, relY, slot, buffer.targetAgentX, buffer.targetAgentY)
        }

        val shooterSlot = stateBefore.slotOf(event.side, event.shooterId)
        if (shooterSlot >= 0) {
            buffer.targetAgentX[shooterSlot] = shotPitchX
            buffer.targetAgentY[shooterSlot] = shotPitchY
        }
        if (event.assistId != null && hasAssist) {
            val assistSlot = stateBefore.slotOf(event.side, event.assistId)
            if (assistSlot >= 0) {
                buffer.targetAgentX[assistSlot] = buffer.spotScratch[2]
                buffer.targetAgentY[assistSlot] = buffer.spotScratch[3]
            }
        }
        // Defensor mais próximo fecha o chute (é quem bloqueia, se bloqueado).
        var nearestDefender = -1
        var nearestDistance = Double.MAX_VALUE
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            if (PresentationState.sideOf(slot) != defendingSide) continue
            val slotState = stateBefore.slots[slot]
            if (slotState.status != AgentStatus.ON_PITCH) continue
            if (slotState.assignedPosition.line == PositionLine.GOALKEEPER) continue
            val dx = buffer.targetAgentX[slot] - shotPitchX
            val dy = buffer.targetAgentY[slot] - shotPitchY
            val distance = dx * dx + dy * dy
            if (distance < nearestDistance) {
                nearestDistance = distance
                nearestDefender = slot
            }
        }
        if (nearestDefender >= 0) {
            val goalX = if (event.side == MatchSide.HOME) 1.0 else 0.0
            val closeFactor = if (event.outcome == ChanceOutcome.BLOCKED) 0.16 else 0.3
            buffer.targetAgentX[nearestDefender] = lerp(
                shotPitchX, goalX, closeFactor,
            )
            buffer.targetAgentY[nearestDefender] = lerp(
                shotPitchY, 0.5, closeFactor * 0.6,
            )
        }
    }

    private fun chanceBallInto(
        event: MatchEvent.Chance,
        eventIndex: Int,
        progress: Double,
        buffer: SceneBuffer,
    ) {
        // spotScratch: [0,1] chute no campo, [2,3] assistência, [4,5] fim.
        MatchStaging.shotSpotRelativeInto(event, timeline.seed, eventIndex, buffer.spotScratch, 0)
        val shotRelX = buffer.spotScratch[0]
        val shotRelY = buffer.spotScratch[1]
        MatchStaging.shotEndRelativeInto(
            event, shotRelX, shotRelY, timeline.seed, eventIndex, buffer.spotScratch, 4,
        )
        if (event.side != MatchSide.HOME) {
            buffer.spotScratch[0] = 1.0 - buffer.spotScratch[0]
            buffer.spotScratch[1] = 1.0 - buffer.spotScratch[1]
            buffer.spotScratch[4] = 1.0 - buffer.spotScratch[4]
            buffer.spotScratch[5] = 1.0 - buffer.spotScratch[5]
        }
        val shotPitchX = buffer.spotScratch[0]
        val shotPitchY = buffer.spotScratch[1]
        val endPitchX = buffer.spotScratch[4]
        val endPitchY = buffer.spotScratch[5]
        val startX = if (eventIndex < eventStartBall.size) {
            eventStartBall[eventIndex][0]
        } else {
            0.5
        }
        val startY = if (eventIndex < eventStartBall.size) {
            eventStartBall[eventIndex][1]
        } else {
            0.5
        }
        val hasAssist = event.assistId != null
        if (hasAssist) {
            MatchStaging.assistSpotRelativeInto(
                event, shotRelX, shotRelY, timeline.seed, eventIndex, buffer.spotScratch, 2,
            )
            if (event.side != MatchSide.HOME) {
                buffer.spotScratch[2] = 1.0 - buffer.spotScratch[2]
                buffer.spotScratch[3] = 1.0 - buffer.spotScratch[3]
            }
        }
        val assistPitchX = buffer.spotScratch[2]
        val assistPitchY = buffer.spotScratch[3]

        when {
            hasAssist && progress < 0.42 -> {
                val u = MatchTimeline.smoothstep(progress / 0.42)
                setBallTarget(
                    buffer,
                    lerp(startX, assistPitchX, u),
                    lerp(startY, assistPitchY, u),
                    sin(u * Math.PI) * 0.04,
                )
            }
            hasAssist && progress < 0.68 -> {
                val u = MatchTimeline.smoothstep((progress - 0.42) / 0.26)
                setBallTarget(
                    buffer,
                    lerp(assistPitchX, shotPitchX, u),
                    lerp(assistPitchY, shotPitchY, u),
                    sin(u * Math.PI) * 0.05,
                )
            }
            progress < 0.68 -> {
                val u = MatchTimeline.smoothstep(progress / 0.68)
                setBallTarget(
                    buffer,
                    lerp(startX, shotPitchX, u),
                    lerp(startY, shotPitchY, u),
                    0.0,
                )
            }
            else -> {
                val u = MatchTimeline.smoothstep((progress - 0.68) / 0.32)
                val arc = when (event.outcome) {
                    ChanceOutcome.BLOCKED -> 0.05
                    ChanceOutcome.OFF_TARGET -> 0.3
                    else -> 0.22
                }
                setBallTarget(
                    buffer,
                    lerp(shotPitchX, endPitchX, u),
                    lerp(shotPitchY, endPitchY, u),
                    sin(u * Math.PI) * arc,
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // Encenações paradas (saída, intervalo, pênaltis, fim)
    // ------------------------------------------------------------------

    private fun kickoffStagingInto(
        state: PresentationState,
        buffer: SceneBuffer,
        outX: DoubleArray,
        outY: DoubleArray,
    ) {
        val holder = state.possessionSide ?: MatchSide.HOME
        var holderAtCenter = -1
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            val side = PresentationState.sideOf(slot)
            val slotState = state.slots[slot]
            if (slotState.status != AgentStatus.ON_PITCH) {
                benchPointInto(slot, side, outX, outY)
                continue
            }
            val preset = state.presetOf(side)
            FormationLayout.baseRelativeInto(
                slotState.assignedPosition,
                state.duplicateIndex[slot],
                state.duplicateCount[slot],
                preset,
                buffer.relScratch,
            )
            var relX = min(buffer.relScratch[0], 0.47)
            var relY = buffer.relScratch[1]
            if (slotState.assignedPosition.line == PositionLine.ATTACK) {
                relX = 0.485
                relY = 0.5 + (relY - 0.5) * 0.35
            }
            if (side == holder && holderAtCenter < 0 &&
                slotState.assignedPosition.line == PositionLine.ATTACK
            ) {
                holderAtCenter = slot
            }
            writePitch(side, relX, relY, slot, outX, outY)
        }
        if (holderAtCenter >= 0) {
            outX[holderAtCenter] = 0.495
            outY[holderAtCenter] = 0.5
        }
    }

    private fun tunnelStagingInto(
        state: PresentationState,
        outX: DoubleArray,
        outY: DoubleArray,
    ) {
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            val side = PresentationState.sideOf(slot)
            if (state.slots[slot].status != AgentStatus.ON_PITCH) {
                benchPointInto(slot, side, outX, outY)
                continue
            }
            outX[slot] = 0.36 + (slot % 11) * 0.028
            outY[slot] = if (side == MatchSide.HOME) 0.03 else 0.07
        }
    }

    private fun shootoutStagingInto(
        state: PresentationState,
        time: Double,
        outX: DoubleArray,
        outY: DoubleArray,
    ) {
        var shooterSlot = -1
        var goalkeeperSlot = -1
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            val side = PresentationState.sideOf(slot)
            val slotState = state.slots[slot]
            if (slotState.status != AgentStatus.ON_PITCH) continue
            if (side == MatchSide.HOME && shooterSlot < 0 &&
                slotState.assignedPosition.line == PositionLine.ATTACK
            ) {
                shooterSlot = slot
            }
            if (side == MatchSide.AWAY &&
                slotState.assignedPosition.line == PositionLine.GOALKEEPER
            ) {
                goalkeeperSlot = slot
            }
        }
        var groupIndex = 0
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            val side = PresentationState.sideOf(slot)
            val slotState = state.slots[slot]
            when {
                slotState.status != AgentStatus.ON_PITCH ->
                    benchPointInto(slot, side, outX, outY)
                slot == shooterSlot -> {
                    outX[slot] = 0.855
                    outY[slot] = 0.5 + sin(time * 2.0) * 0.004
                }
                slot == goalkeeperSlot -> {
                    outX[slot] = 0.972
                    outY[slot] = 0.5 + sin(time * 3.1) * 0.012
                }
                else -> {
                    outX[slot] = 0.5
                    outY[slot] = 0.08 + groupIndex * 0.042
                    groupIndex++
                }
            }
        }
    }

    private fun fullTimeStagingInto(
        state: PresentationState,
        time: Double,
        outX: DoubleArray,
        outY: DoubleArray,
    ) {
        for (slot in 0 until PresentationBudget.AGENT_COUNT) {
            val side = PresentationState.sideOf(slot)
            if (state.slots[slot].status != AgentStatus.ON_PITCH) {
                benchPointInto(slot, side, outX, outY)
                continue
            }
            val angle = slot * 2.399963229728653
            val sway = sin(time * 1.8 + slot.toDouble()) * 0.004
            outX[slot] = (0.5 + cos(angle) * 0.15 + sway).coerceIn(0.02, 0.98)
            outY[slot] = (0.5 + sin(angle) * 0.26).coerceIn(0.03, 0.97)
        }
    }

    private fun benchPointInto(
        slot: Int,
        side: MatchSide,
        outX: DoubleArray,
        outY: DoubleArray,
    ) {
        outX[slot] = if (side == MatchSide.HOME) {
            0.36 + (slot % 11) * 0.012
        } else {
            0.52 + (slot % 11) * 0.012
        }
        outY[slot] = 0.018
    }

    private fun writePitch(
        side: MatchSide,
        relX: Double,
        relY: Double,
        slot: Int,
        outX: DoubleArray,
        outY: DoubleArray,
    ) {
        if (side == MatchSide.HOME) {
            outX[slot] = relX
            outY[slot] = relY
        } else {
            outX[slot] = 1.0 - relX
            outY[slot] = 1.0 - relY
        }
    }

    private fun lerp(from: Double, to: Double, weight: Double): Double =
        from + (to - from) * weight
}
