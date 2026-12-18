package com.kaiser.promanager.core.training

import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayingStyle
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.TrainingFocus
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Atributos endereçáveis pelo treino, com leitura/escrita imutável sobre
 * [PlayerAttributes] e pesos por posição.
 *
 * Overall derivado: [weightedScore] é a média dos atributos ponderada pela
 * posição. Medido sobre a base convertida atual, esse score fica a ~2–2,5
 * pontos de desvio do overall da base nos jogadores de linha (goleiro pior,
 * porque a base convertida ainda não traz o bloco de goleiro completo).
 * Por isso o motor NÃO substitui `currentOverall` pelo score: ele move o
 * overall pelo delta do score que o próprio treino causou (ver
 * TrainingEngine), de modo que overall e atributos evoluem juntos sem um
 * salto silencioso na primeira semana. [overallFromAttributes] é a leitura
 * pura do score, para exibição/auditoria e para jogadores gerados.
 */
enum class TrainingAttribute {
    FINISHING,
    PASSING,
    DRIBBLING,
    TACKLING,
    HEADING,
    CROSSING,
    TECHNIQUE,
    PACE,
    STAMINA,
    STRENGTH,
    AGILITY,
    JUMPING,
    VISION,
    POSITIONING,
    COMPOSURE,
    WORK_RATE,
    LEADERSHIP,
    DECISION_MAKING,
    REFLEXES,
    HANDLING,
    AERIAL_REACH,
    ONE_ON_ONE,
    DISTRIBUTION,
    ;

    val isGoalkeeperAttribute: Boolean
        get() = when (this) {
            REFLEXES, HANDLING, AERIAL_REACH, ONE_ON_ONE, DISTRIBUTION -> true
            FINISHING, PASSING, DRIBBLING, TACKLING, HEADING, CROSSING, TECHNIQUE,
            PACE, STAMINA, STRENGTH, AGILITY, JUMPING, VISION, POSITIONING,
            COMPOSURE, WORK_RATE, LEADERSHIP, DECISION_MAKING -> false
        }

    val isPhysical: Boolean
        get() = when (this) {
            PACE, STAMINA, STRENGTH, AGILITY, JUMPING -> true
            FINISHING, PASSING, DRIBBLING, TACKLING, HEADING, CROSSING, TECHNIQUE,
            VISION, POSITIONING, COMPOSURE, WORK_RATE, LEADERSHIP, DECISION_MAKING,
            REFLEXES, HANDLING, AERIAL_REACH, ONE_ON_ONE, DISTRIBUTION -> false
        }
}

object TrainingAttributes {

    /** Valor atual do atributo; atributo de goleiro em jogador de linha lê 1. */
    fun value(attributes: PlayerAttributes, attribute: TrainingAttribute): Int =
        when (attribute) {
            TrainingAttribute.FINISHING -> attributes.technical.finishing
            TrainingAttribute.PASSING -> attributes.technical.passing
            TrainingAttribute.DRIBBLING -> attributes.technical.dribbling
            TrainingAttribute.TACKLING -> attributes.technical.tackling
            TrainingAttribute.HEADING -> attributes.technical.heading
            TrainingAttribute.CROSSING -> attributes.technical.crossing
            TrainingAttribute.TECHNIQUE -> attributes.technical.technique
            TrainingAttribute.PACE -> attributes.physical.pace
            TrainingAttribute.STAMINA -> attributes.physical.stamina
            TrainingAttribute.STRENGTH -> attributes.physical.strength
            TrainingAttribute.AGILITY -> attributes.physical.agility
            TrainingAttribute.JUMPING -> attributes.physical.jumping
            TrainingAttribute.VISION -> attributes.mental.vision
            TrainingAttribute.POSITIONING -> attributes.mental.positioning
            TrainingAttribute.COMPOSURE -> attributes.mental.composure
            TrainingAttribute.WORK_RATE -> attributes.mental.workRate
            TrainingAttribute.LEADERSHIP -> attributes.mental.leadership
            TrainingAttribute.DECISION_MAKING -> attributes.mental.decisionMaking
            TrainingAttribute.REFLEXES -> attributes.goalkeeper?.reflexes ?: 1
            TrainingAttribute.HANDLING -> attributes.goalkeeper?.handling ?: 1
            TrainingAttribute.AERIAL_REACH -> attributes.goalkeeper?.aerialReach ?: 1
            TrainingAttribute.ONE_ON_ONE -> attributes.goalkeeper?.oneOnOne ?: 1
            TrainingAttribute.DISTRIBUTION -> attributes.goalkeeper?.distribution ?: 1
        }

    /**
     * Cópia com o atributo no valor dado (clampado em 1..99). Atributo de
     * goleiro em jogador de linha é ignorado: nunca cria bloco de goleiro
     * para quem não é goleiro (invariante do modelo).
     */
    fun withValue(
        attributes: PlayerAttributes,
        attribute: TrainingAttribute,
        newValue: Int,
    ): PlayerAttributes {
        val clamped = newValue.coerceIn(1, 99)
        val technical = attributes.technical
        val physical = attributes.physical
        val mental = attributes.mental
        val goalkeeper = attributes.goalkeeper
        return when (attribute) {
            TrainingAttribute.FINISHING ->
                attributes.copy(technical = technical.copy(finishing = clamped))
            TrainingAttribute.PASSING ->
                attributes.copy(technical = technical.copy(passing = clamped))
            TrainingAttribute.DRIBBLING ->
                attributes.copy(technical = technical.copy(dribbling = clamped))
            TrainingAttribute.TACKLING ->
                attributes.copy(technical = technical.copy(tackling = clamped))
            TrainingAttribute.HEADING ->
                attributes.copy(technical = technical.copy(heading = clamped))
            TrainingAttribute.CROSSING ->
                attributes.copy(technical = technical.copy(crossing = clamped))
            TrainingAttribute.TECHNIQUE ->
                attributes.copy(technical = technical.copy(technique = clamped))
            TrainingAttribute.PACE ->
                attributes.copy(physical = physical.copy(pace = clamped))
            TrainingAttribute.STAMINA ->
                attributes.copy(physical = physical.copy(stamina = clamped))
            TrainingAttribute.STRENGTH ->
                attributes.copy(physical = physical.copy(strength = clamped))
            TrainingAttribute.AGILITY ->
                attributes.copy(physical = physical.copy(agility = clamped))
            TrainingAttribute.JUMPING ->
                attributes.copy(physical = physical.copy(jumping = clamped))
            TrainingAttribute.VISION ->
                attributes.copy(mental = mental.copy(vision = clamped))
            TrainingAttribute.POSITIONING ->
                attributes.copy(mental = mental.copy(positioning = clamped))
            TrainingAttribute.COMPOSURE ->
                attributes.copy(mental = mental.copy(composure = clamped))
            TrainingAttribute.WORK_RATE ->
                attributes.copy(mental = mental.copy(workRate = clamped))
            TrainingAttribute.LEADERSHIP ->
                attributes.copy(mental = mental.copy(leadership = clamped))
            TrainingAttribute.DECISION_MAKING ->
                attributes.copy(mental = mental.copy(decisionMaking = clamped))
            TrainingAttribute.REFLEXES ->
                if (goalkeeper == null) attributes
                else attributes.copy(goalkeeper = goalkeeper.copy(reflexes = clamped))
            TrainingAttribute.HANDLING ->
                if (goalkeeper == null) attributes
                else attributes.copy(goalkeeper = goalkeeper.copy(handling = clamped))
            TrainingAttribute.AERIAL_REACH ->
                if (goalkeeper == null) attributes
                else attributes.copy(goalkeeper = goalkeeper.copy(aerialReach = clamped))
            TrainingAttribute.ONE_ON_ONE ->
                if (goalkeeper == null) attributes
                else attributes.copy(goalkeeper = goalkeeper.copy(oneOnOne = clamped))
            TrainingAttribute.DISTRIBUTION ->
                if (goalkeeper == null) attributes
                else attributes.copy(goalkeeper = goalkeeper.copy(distribution = clamped))
        }
    }

    /** Atributos aplicáveis ao jogador (goleiro tem bloco próprio). */
    fun applicableAttributes(isGoalkeeper: Boolean): List<TrainingAttribute> =
        TrainingAttribute.values().filter { attribute ->
            if (isGoalkeeper) true else !attribute.isGoalkeeperAttribute
        }

    /**
     * Peso do atributo para a posição (não normalizado). Linha define a
     * base; posição específica ajusta o que a função cobra (centroavante
     * finaliza, lateral cruza, volante desarma...).
     */
    fun positionWeight(position: Position, attribute: TrainingAttribute): Double {
        val base = when (position.line) {
            PositionLine.GOALKEEPER -> goalkeeperWeight(attribute)
            PositionLine.DEFENCE -> defenceWeight(attribute)
            PositionLine.MIDFIELD -> midfieldWeight(attribute)
            PositionLine.ATTACK -> attackWeight(attribute)
        }
        val tweak = when (position) {
            Position.ST -> when (attribute) {
                TrainingAttribute.FINISHING -> 1.3
                TrainingAttribute.POSITIONING -> 1.15
                else -> 1.0
            }
            Position.CF -> when (attribute) {
                TrainingAttribute.HEADING, TrainingAttribute.STRENGTH -> 1.25
                TrainingAttribute.FINISHING -> 1.15
                else -> 1.0
            }
            Position.CB -> when (attribute) {
                TrainingAttribute.TACKLING, TrainingAttribute.HEADING -> 1.2
                TrainingAttribute.CROSSING -> 0.5
                else -> 1.0
            }
            Position.RB, Position.LB, Position.RWB, Position.LWB -> when (attribute) {
                TrainingAttribute.CROSSING, TrainingAttribute.PACE -> 1.3
                TrainingAttribute.STAMINA -> 1.15
                else -> 1.0
            }
            Position.DM -> when (attribute) {
                TrainingAttribute.TACKLING, TrainingAttribute.POSITIONING -> 1.3
                TrainingAttribute.FINISHING -> 0.6
                else -> 1.0
            }
            Position.AM -> when (attribute) {
                TrainingAttribute.VISION, TrainingAttribute.FINISHING -> 1.25
                TrainingAttribute.TACKLING -> 0.6
                else -> 1.0
            }
            Position.RW, Position.LW -> when (attribute) {
                TrainingAttribute.CROSSING, TrainingAttribute.DRIBBLING -> 1.25
                TrainingAttribute.PACE -> 1.15
                else -> 1.0
            }
            Position.GK, Position.CM, Position.RM, Position.LM -> 1.0
        }
        return base * tweak
    }

    private fun goalkeeperWeight(attribute: TrainingAttribute): Double = when (attribute) {
        TrainingAttribute.REFLEXES -> 3.0
        TrainingAttribute.HANDLING -> 2.5
        TrainingAttribute.ONE_ON_ONE -> 2.0
        TrainingAttribute.AERIAL_REACH -> 1.5
        TrainingAttribute.POSITIONING -> 1.5
        TrainingAttribute.DISTRIBUTION -> 1.2
        TrainingAttribute.COMPOSURE -> 1.2
        TrainingAttribute.AGILITY -> 1.2
        TrainingAttribute.JUMPING -> 1.0
        TrainingAttribute.STRENGTH -> 0.6
        TrainingAttribute.PASSING -> 0.6
        TrainingAttribute.VISION -> 0.5
        TrainingAttribute.DECISION_MAKING -> 0.8
        TrainingAttribute.LEADERSHIP -> 0.6
        TrainingAttribute.STAMINA -> 0.4
        TrainingAttribute.PACE -> 0.3
        TrainingAttribute.HEADING -> 0.2
        TrainingAttribute.TECHNIQUE -> 0.3
        TrainingAttribute.FINISHING, TrainingAttribute.DRIBBLING,
        TrainingAttribute.TACKLING, TrainingAttribute.CROSSING,
        TrainingAttribute.WORK_RATE -> 0.15
    }

    private fun defenceWeight(attribute: TrainingAttribute): Double = when (attribute) {
        TrainingAttribute.TACKLING -> 3.0
        TrainingAttribute.POSITIONING -> 3.0
        TrainingAttribute.HEADING -> 2.0
        TrainingAttribute.STRENGTH -> 2.0
        TrainingAttribute.PACE -> 1.8
        TrainingAttribute.STAMINA -> 1.5
        TrainingAttribute.COMPOSURE -> 1.5
        TrainingAttribute.PASSING -> 1.4
        TrainingAttribute.WORK_RATE -> 1.4
        TrainingAttribute.DECISION_MAKING -> 1.4
        TrainingAttribute.AGILITY -> 1.2
        TrainingAttribute.JUMPING -> 1.2
        TrainingAttribute.CROSSING -> 0.8
        TrainingAttribute.TECHNIQUE -> 0.8
        TrainingAttribute.VISION -> 0.8
        TrainingAttribute.LEADERSHIP -> 0.8
        TrainingAttribute.DRIBBLING -> 0.5
        TrainingAttribute.FINISHING -> 0.3
        TrainingAttribute.REFLEXES, TrainingAttribute.HANDLING,
        TrainingAttribute.AERIAL_REACH, TrainingAttribute.ONE_ON_ONE,
        TrainingAttribute.DISTRIBUTION -> 0.0
    }

    private fun midfieldWeight(attribute: TrainingAttribute): Double = when (attribute) {
        TrainingAttribute.PASSING -> 3.0
        TrainingAttribute.VISION -> 2.6
        TrainingAttribute.TECHNIQUE -> 2.4
        TrainingAttribute.DECISION_MAKING -> 2.2
        TrainingAttribute.DRIBBLING -> 2.0
        TrainingAttribute.STAMINA -> 2.0
        TrainingAttribute.POSITIONING -> 2.0
        TrainingAttribute.WORK_RATE -> 1.8
        TrainingAttribute.COMPOSURE -> 1.6
        TrainingAttribute.TACKLING -> 1.4
        TrainingAttribute.CROSSING -> 1.2
        TrainingAttribute.PACE -> 1.2
        TrainingAttribute.AGILITY -> 1.2
        TrainingAttribute.FINISHING -> 1.0
        TrainingAttribute.STRENGTH -> 1.0
        TrainingAttribute.LEADERSHIP -> 0.8
        TrainingAttribute.HEADING -> 0.7
        TrainingAttribute.JUMPING -> 0.6
        TrainingAttribute.REFLEXES, TrainingAttribute.HANDLING,
        TrainingAttribute.AERIAL_REACH, TrainingAttribute.ONE_ON_ONE,
        TrainingAttribute.DISTRIBUTION -> 0.0
    }

    private fun attackWeight(attribute: TrainingAttribute): Double = when (attribute) {
        TrainingAttribute.FINISHING -> 3.0
        TrainingAttribute.POSITIONING -> 2.6
        TrainingAttribute.PACE -> 2.4
        TrainingAttribute.DRIBBLING -> 2.4
        TrainingAttribute.COMPOSURE -> 2.0
        TrainingAttribute.TECHNIQUE -> 1.8
        TrainingAttribute.AGILITY -> 1.6
        TrainingAttribute.VISION -> 1.4
        TrainingAttribute.DECISION_MAKING -> 1.4
        TrainingAttribute.PASSING -> 1.2
        TrainingAttribute.CROSSING -> 1.2
        TrainingAttribute.HEADING -> 1.2
        TrainingAttribute.STRENGTH -> 1.1
        TrainingAttribute.STAMINA -> 1.1
        TrainingAttribute.WORK_RATE -> 1.0
        TrainingAttribute.JUMPING -> 0.9
        TrainingAttribute.LEADERSHIP -> 0.6
        TrainingAttribute.TACKLING -> 0.3
        TrainingAttribute.REFLEXES, TrainingAttribute.HANDLING,
        TrainingAttribute.AERIAL_REACH, TrainingAttribute.ONE_ON_ONE,
        TrainingAttribute.DISTRIBUTION -> 0.0
    }

    /** Score ponderado por posição, na mesma escala dos atributos (1..99). */
    fun weightedScore(position: Position, attributes: PlayerAttributes): Double {
        var weightedSum = 0.0
        var weightSum = 0.0
        for (attribute in applicableAttributes(position == Position.GK)) {
            val weight = positionWeight(position, attribute)
            if (weight <= 0.0) continue
            weightedSum += value(attributes, attribute) * weight
            weightSum += weight
        }
        return if (weightSum <= 0.0) 50.0 else weightedSum / weightSum
    }

    /** Overall lido só dos atributos e da posição (sem âncora de carreira). */
    fun overallFromAttributes(position: Position, attributes: PlayerAttributes): Int =
        weightedScore(position, attributes).roundToInt().coerceIn(1, 99)

    /**
     * Atributos que um foco treina, com peso relativo dentro do foco.
     * Foco coerente com a função: FINISHING não treina desarme, DEFENDING
     * não treina finalização, GOALKEEPING em jogador de linha cai para
     * agilidade/posicionamento/frieza (o auxiliar nunca atribui isso; o
     * manual pode, e o motor responde de forma legível em vez de quebrar).
     */
    fun focusWeights(
        focus: TrainingFocus,
        position: Position,
        style: PlayingStyle,
    ): Map<TrainingAttribute, Double> {
        val isGoalkeeper = position == Position.GK
        val raw: Map<TrainingAttribute, Double> = when (focus) {
            TrainingFocus.BALANCED -> applicableAttributes(isGoalkeeper)
                .associateWith { positionWeight(position, it) }
            TrainingFocus.TACTICAL_PRESET -> styleWeights(style, position)
            TrainingFocus.TECHNICAL -> if (isGoalkeeper) {
                mapOf(
                    TrainingAttribute.DISTRIBUTION to 2.0,
                    TrainingAttribute.HANDLING to 1.5,
                    TrainingAttribute.PASSING to 1.5,
                    TrainingAttribute.TECHNIQUE to 1.0,
                )
            } else {
                mapOf(
                    TrainingAttribute.PASSING to 2.0,
                    TrainingAttribute.TECHNIQUE to 2.0,
                    TrainingAttribute.DRIBBLING to 1.5,
                    TrainingAttribute.CROSSING to 1.0,
                    TrainingAttribute.FINISHING to 0.8,
                )
            }
            TrainingFocus.PHYSICAL -> mapOf(
                TrainingAttribute.PACE to 2.0,
                TrainingAttribute.STAMINA to 2.0,
                TrainingAttribute.STRENGTH to 1.5,
                TrainingAttribute.AGILITY to 1.5,
                TrainingAttribute.JUMPING to 1.0,
            )
            TrainingFocus.MENTAL -> mapOf(
                TrainingAttribute.POSITIONING to 2.0,
                TrainingAttribute.DECISION_MAKING to 2.0,
                TrainingAttribute.VISION to 1.5,
                TrainingAttribute.COMPOSURE to 1.5,
                TrainingAttribute.WORK_RATE to 1.0,
                TrainingAttribute.LEADERSHIP to 0.6,
            )
            TrainingFocus.FINISHING -> if (isGoalkeeper) {
                mapOf(
                    TrainingAttribute.ONE_ON_ONE to 2.0,
                    TrainingAttribute.REFLEXES to 1.5,
                    TrainingAttribute.POSITIONING to 1.0,
                )
            } else {
                mapOf(
                    TrainingAttribute.FINISHING to 3.0,
                    TrainingAttribute.COMPOSURE to 1.5,
                    TrainingAttribute.POSITIONING to 1.5,
                    TrainingAttribute.HEADING to 1.0,
                    TrainingAttribute.TECHNIQUE to 0.8,
                )
            }
            TrainingFocus.DEFENDING -> if (isGoalkeeper) {
                mapOf(
                    TrainingAttribute.POSITIONING to 2.0,
                    TrainingAttribute.AERIAL_REACH to 1.5,
                    TrainingAttribute.HANDLING to 1.5,
                    TrainingAttribute.COMPOSURE to 1.0,
                )
            } else {
                mapOf(
                    TrainingAttribute.TACKLING to 3.0,
                    TrainingAttribute.POSITIONING to 2.0,
                    TrainingAttribute.STRENGTH to 1.2,
                    TrainingAttribute.HEADING to 1.2,
                    TrainingAttribute.WORK_RATE to 1.0,
                )
            }
            TrainingFocus.GOALKEEPING -> if (isGoalkeeper) {
                mapOf(
                    TrainingAttribute.REFLEXES to 2.5,
                    TrainingAttribute.HANDLING to 2.0,
                    TrainingAttribute.ONE_ON_ONE to 1.8,
                    TrainingAttribute.AERIAL_REACH to 1.5,
                    TrainingAttribute.DISTRIBUTION to 1.2,
                )
            } else {
                mapOf(
                    TrainingAttribute.AGILITY to 1.5,
                    TrainingAttribute.POSITIONING to 1.5,
                    TrainingAttribute.COMPOSURE to 1.0,
                )
            }
            // Recuperação não treina atributo: desenvolvimento ~zero, carga baixa.
            TrainingFocus.RECOVERY -> emptyMap()
        }
        return raw.filterKeys { attribute ->
            isGoalkeeper || !attribute.isGoalkeeperAttribute
        }
    }

    /** Atributos que o estilo do preset cobra — treinar o preset forma a função nele. */
    fun styleWeights(
        style: PlayingStyle,
        position: Position,
    ): Map<TrainingAttribute, Double> {
        if (position == Position.GK) {
            return when (style) {
                PlayingStyle.POSSESSION, PlayingStyle.BALANCED -> mapOf(
                    TrainingAttribute.DISTRIBUTION to 2.0,
                    TrainingAttribute.PASSING to 1.5,
                    TrainingAttribute.COMPOSURE to 1.2,
                    TrainingAttribute.HANDLING to 1.0,
                )
                PlayingStyle.HIGH_PRESS, PlayingStyle.COUNTER_ATTACK -> mapOf(
                    TrainingAttribute.ONE_ON_ONE to 2.0,
                    TrainingAttribute.REFLEXES to 1.5,
                    TrainingAttribute.DISTRIBUTION to 1.2,
                    TrainingAttribute.AGILITY to 1.0,
                )
                PlayingStyle.LOW_BLOCK, PlayingStyle.DIRECT, PlayingStyle.WING_PLAY -> mapOf(
                    TrainingAttribute.AERIAL_REACH to 2.0,
                    TrainingAttribute.HANDLING to 1.8,
                    TrainingAttribute.POSITIONING to 1.5,
                    TrainingAttribute.REFLEXES to 1.2,
                )
            }
        }
        return when (style) {
            PlayingStyle.BALANCED -> applicableAttributes(false)
                .associateWith { positionWeight(position, it) }
            PlayingStyle.POSSESSION -> mapOf(
                TrainingAttribute.PASSING to 2.5,
                TrainingAttribute.TECHNIQUE to 2.0,
                TrainingAttribute.VISION to 1.8,
                TrainingAttribute.DECISION_MAKING to 1.8,
                TrainingAttribute.DRIBBLING to 1.2,
                TrainingAttribute.POSITIONING to 1.2,
            )
            PlayingStyle.HIGH_PRESS -> mapOf(
                TrainingAttribute.WORK_RATE to 2.5,
                TrainingAttribute.STAMINA to 2.0,
                TrainingAttribute.PACE to 1.5,
                TrainingAttribute.TACKLING to 1.5,
                TrainingAttribute.AGILITY to 1.2,
                TrainingAttribute.POSITIONING to 1.0,
            )
            PlayingStyle.COUNTER_ATTACK -> mapOf(
                TrainingAttribute.PACE to 2.5,
                TrainingAttribute.FINISHING to 1.8,
                TrainingAttribute.PASSING to 1.5,
                TrainingAttribute.POSITIONING to 1.5,
                TrainingAttribute.AGILITY to 1.2,
                TrainingAttribute.DRIBBLING to 1.2,
            )
            PlayingStyle.LOW_BLOCK -> mapOf(
                TrainingAttribute.POSITIONING to 2.5,
                TrainingAttribute.TACKLING to 2.0,
                TrainingAttribute.HEADING to 1.5,
                TrainingAttribute.STRENGTH to 1.2,
                TrainingAttribute.COMPOSURE to 1.2,
                TrainingAttribute.WORK_RATE to 1.0,
            )
            PlayingStyle.DIRECT -> mapOf(
                TrainingAttribute.HEADING to 2.0,
                TrainingAttribute.STRENGTH to 1.8,
                TrainingAttribute.PASSING to 1.5,
                TrainingAttribute.FINISHING to 1.5,
                TrainingAttribute.STAMINA to 1.2,
                TrainingAttribute.JUMPING to 1.0,
            )
            PlayingStyle.WING_PLAY -> mapOf(
                TrainingAttribute.CROSSING to 2.5,
                TrainingAttribute.PACE to 2.0,
                TrainingAttribute.DRIBBLING to 1.8,
                TrainingAttribute.STAMINA to 1.2,
                TrainingAttribute.AGILITY to 1.2,
            )
        }
    }

    /**
     * Aplica [points] pontos de atributo (positivo = ganho, negativo =
     * declínio) de forma determinística e devolve atributos + pontos
     * realmente aplicados.
     *
     * Ganho: escolhe repetidamente o atributo do foco com maior
     * pesoPosição × pesoFoco × folga (folga = distância até o teto suave
     * potencial+12), preferindo atributo abaixo do overall — o foco corrige
     * a função, não infla o que já é forte. Declínio: retira primeiro do
     * físico (velocidade/resistência/agilidade caem antes da leitura de
     * jogo), do atributo mais alto do conjunto de declínio, com piso 25.
     */
    fun applyAttributePoints(
        attributes: PlayerAttributes,
        position: Position,
        points: Int,
        focusWeights: Map<TrainingAttribute, Double>,
        currentOverall: Int,
        currentPotential: Int,
    ): Pair<PlayerAttributes, Int> {
        if (points == 0) return attributes to 0
        var current = attributes
        var applied = 0
        if (points > 0) {
            val softCeiling = min(99, currentPotential + 12)
            repeat(points) {
                var best: TrainingAttribute? = null
                var bestScore = 0.0
                for ((attribute, focusWeight) in focusWeights) {
                    val value = value(current, attribute)
                    if (value >= 99 || value >= softCeiling) continue
                    val headroom = ((softCeiling - value) / 20.0).coerceIn(0.05, 1.0)
                    // Corrige o que está abaixo do overall e espalha o ganho:
                    // atributo já acima do overall tem retorno decrescente,
                    // para o foco não inflar um único atributo.
                    val belowOverall = 1.0 + max(0, currentOverall - value) * 0.02
                    val aboveOverall = 1.0 /
                        (1.0 + max(0, value - currentOverall) * 0.35)
                    val score = positionWeight(position, attribute) * focusWeight *
                        headroom * belowOverall * aboveOverall
                    if (score > bestScore + 1e-9) {
                        bestScore = score
                        best = attribute
                    }
                }
                val chosen = best ?: return current to applied
                current = withValue(current, chosen, value(current, chosen) + 1)
                applied++
            }
        } else {
            val declineSet = declineAttributes(position)
            repeat(-points) {
                var best: TrainingAttribute? = null
                var bestScore = 0.0
                for (attribute in declineSet) {
                    val value = value(current, attribute)
                    if (value <= DECLINE_ATTRIBUTE_FLOOR) continue
                    val physicalBias = if (attribute.isPhysical) 1.6 else 1.0
                    val score = value * physicalBias
                    if (score > bestScore + 1e-9) {
                        bestScore = score
                        best = attribute
                    }
                }
                val chosen = best ?: return current to applied
                current = withValue(current, chosen, value(current, chosen) - 1)
                applied--
            }
        }
        return current to applied
    }

    /** Conjunto que o declínio corrói: físico primeiro, depois o gesto da linha. */
    fun declineAttributes(position: Position): List<TrainingAttribute> =
        when (position.line) {
            PositionLine.GOALKEEPER -> listOf(
                TrainingAttribute.AGILITY,
                TrainingAttribute.REFLEXES,
                TrainingAttribute.ONE_ON_ONE,
                TrainingAttribute.JUMPING,
                TrainingAttribute.STAMINA,
                TrainingAttribute.AERIAL_REACH,
            )
            PositionLine.DEFENCE -> listOf(
                TrainingAttribute.PACE,
                TrainingAttribute.STAMINA,
                TrainingAttribute.AGILITY,
                TrainingAttribute.STRENGTH,
                TrainingAttribute.TACKLING,
                TrainingAttribute.JUMPING,
            )
            PositionLine.MIDFIELD -> listOf(
                TrainingAttribute.PACE,
                TrainingAttribute.STAMINA,
                TrainingAttribute.AGILITY,
                TrainingAttribute.WORK_RATE,
                TrainingAttribute.DRIBBLING,
                TrainingAttribute.STRENGTH,
            )
            PositionLine.ATTACK -> listOf(
                TrainingAttribute.PACE,
                TrainingAttribute.AGILITY,
                TrainingAttribute.STAMINA,
                TrainingAttribute.DRIBBLING,
                TrainingAttribute.FINISHING,
                TrainingAttribute.STRENGTH,
            )
        }

    private const val DECLINE_ATTRIBUTE_FLOOR: Int = 25
}
