package com.kaiser.promanager.core.scouting

import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.Position

/**
 * Prior público de atributo por posição.
 *
 * Regra registrada: para cada grupo de posições equivalentes, o prior é
 * a regressão linear `atributo = intercepto + inclinação * overall`,
 * medida sobre a base v1 na réplica executável
 * `tools/replica_olheiro.py` (n=4.431 jogadores, sem o clube observador
 * da réplica). Os coeficientes abaixo estão em milli e são os mesmos da
 * réplica. A posição primária pesa 75% e a média das posições
 * secundárias públicas pesa 25%; goleiro e jogador de linha nunca se
 * misturam. Grupos juntam perfis equivalentes e posições com amostra
 * pequena ou ausente na base v1: FB = RB/LB/RWB/LWB, WM = RM/LM,
 * WG = RW/LW e ST = CF/ST.
 *
 * Só entram o overall exato e as posições públicas. Nenhum atributo
 * verdadeiro do alvo é lido aqui: sem observação, dois jogadores com o
 * mesmo overall e as mesmas posições recebem exatamente o mesmo prior,
 * tenham os atributos que tiverem. A verdade só entra na mistura do
 * centro conforme o conhecimento acumulado, como antes.
 */
internal object ScoutingAttributePrior {

    private enum class Group { GK, CB, FB, DM, CM, AM, WM, WG, ST }

    private data class Coefficient(
        val interceptMilli: Int,
        val slopeMilli: Int,
    )

    fun prior(base: PlayerBase, overall: Int, attribute: String): Int {
        val primaryGroup = groupOf(base.primaryPosition)
        val primary = priorMilli(primaryGroup, overall, attribute)
            ?: return overall.coerceIn(1, 99)
        val secondary = base.secondaryPositions.mapNotNull { position ->
            val group = groupOf(position)
            if ((primaryGroup == Group.GK) != (group == Group.GK)) {
                null
            } else {
                priorMilli(group, overall, attribute)
            }
        }
        val milli = if (secondary.isEmpty()) {
            primary
        } else {
            // Divisão inteira do Kotlin trunca em direção a zero; a
            // réplica Python reproduz exatamente esta aritmética.
            (3L * primary + secondary.sum() / secondary.size) / 4L
        }
        return Math.floorDiv(milli + 500L, 1000L).toInt().coerceIn(1, 99)
    }

    /**
     * Ordem canônica dos atributos (a mesma de `attributeTruths` no
     * ScoutingEngine): 18 de linha + 5 de goleiro.
     */
    val ATTRIBUTE_ORDER: List<String> = listOf(
        "finishing", "passing", "dribbling", "tackling", "heading",
        "crossing", "technique", "pace", "stamina", "strength",
        "agility", "jumping", "vision", "positioning", "composure",
        "workRate", "leadership", "decisionMaking",
        "reflexes", "handling", "aerialReach", "oneOnOne", "distribution",
    )

    // Coeficientes indexados [grupo][atributo], derivados da tabela:
    // prior() fazia dois gets de mapa por atributo e remontava a
    // lista de grupos secundários a cada chamada (18-23x por jogador
    // no decaimento diário de todo o conhecimento).
    private val coefficientsByGroup: Array<Array<Coefficient?>> by lazy {
        Array(Group.entries.size) { groupOrdinal ->
            val byAttribute = COEFFICIENTS[Group.entries[groupOrdinal]]
            Array(ATTRIBUTE_ORDER.size) { attributeIndex ->
                byAttribute?.get(ATTRIBUTE_ORDER[attributeIndex])
            }
        }
    }

    /**
     * Priors de todos os atributos de [ATTRIBUTE_ORDER] de uma vez,
     * mesma aritmética de [prior] atributo a atributo.
     */
    fun priors(base: PlayerBase, overall: Int): IntArray {
        val primaryGroup = groupOf(base.primaryPosition)
        // Grupos secundários em array primitivo (sem lista por
        // chamada: o decaimento diário pede priors de todo o
        // conhecimento). -1 = posição secundária de outro lado do
        // gol, ignorada como antes.
        val secondaryGroups = IntArray(base.secondaryPositions.size)
        var secondaryIndex = 0
        for (position in base.secondaryPositions) {
            val group = groupOf(position)
            secondaryGroups[secondaryIndex++] =
                if ((primaryGroup == Group.GK) != (group == Group.GK)) {
                    -1
                } else {
                    group.ordinal
                }
        }
        val primaryCoefficients = coefficientsByGroup[primaryGroup.ordinal]
        val result = IntArray(ATTRIBUTE_ORDER.size)
        for (index in ATTRIBUTE_ORDER.indices) {
            val coefficient = primaryCoefficients[index]
            if (coefficient == null) {
                result[index] = overall.coerceIn(1, 99)
                continue
            }
            val primary = coefficient.interceptMilli.toLong() +
                coefficient.slopeMilli.toLong() * overall
            var secondarySum = 0L
            var secondaryCount = 0
            for (groupOrdinal in secondaryGroups) {
                if (groupOrdinal < 0) continue
                val secondaryCoefficient =
                    coefficientsByGroup[groupOrdinal][index] ?: continue
                secondarySum += secondaryCoefficient.interceptMilli.toLong() +
                    secondaryCoefficient.slopeMilli.toLong() * overall
                secondaryCount++
            }
            val milli = if (secondaryCount == 0) {
                primary
            } else {
                (3L * primary + secondarySum / secondaryCount) / 4L
            }
            result[index] = Math.floorDiv(milli + 500L, 1000L).toInt()
                .coerceIn(1, 99)
        }
        return result
    }

    private fun priorMilli(group: Group, overall: Int, attribute: String): Long? {
        val coefficient = COEFFICIENTS[group]?.get(attribute) ?: return null
        return coefficient.interceptMilli.toLong() +
            coefficient.slopeMilli.toLong() * overall
    }

    private fun groupOf(position: Position): Group = when (position) {
        Position.GK -> Group.GK
        Position.CB -> Group.CB
        Position.RB, Position.LB, Position.RWB, Position.LWB -> Group.FB
        Position.DM -> Group.DM
        Position.CM -> Group.CM
        Position.AM -> Group.AM
        Position.RM, Position.LM -> Group.WM
        Position.RW, Position.LW -> Group.WG
        Position.CF, Position.ST -> Group.ST
    }

    private val COEFFICIENTS: Map<Group, Map<String, Coefficient>> = mapOf(
        Group.GK to mapOf(
            "finishing" to Coefficient(-12512, 325), "passing" to Coefficient(-6054, 898), "dribbling" to Coefficient(-17568, 566),
            "tackling" to Coefficient(-11139, 352), "heading" to Coefficient(12245, 855), "crossing" to Coefficient(-12115, 349),
            "technique" to Coefficient(-11095, 722), "pace" to Coefficient(16063, 442), "stamina" to Coefficient(20602, 545),
            "strength" to Coefficient(21157, 728), "agility" to Coefficient(22929, 606), "jumping" to Coefficient(21906, 669),
            "vision" to Coefficient(-1555, 776), "positioning" to Coefficient(3412, 979), "composure" to Coefficient(-9486, 1132),
            "workRate" to Coefficient(8579, 650), "leadership" to Coefficient(-3897, 999), "decisionMaking" to Coefficient(-5363, 952),
            "reflexes" to Coefficient(970, 1002), "handling" to Coefficient(-696, 997), "aerialReach" to Coefficient(21835, 800),
            "oneOnOne" to Coefficient(1552, 980), "distribution" to Coefficient(-6168, 953),
        ),
        Group.CB to mapOf(
            "finishing" to Coefficient(-31965, 932), "passing" to Coefficient(-6503, 994), "dribbling" to Coefficient(-26892, 1123),
            "tackling" to Coefficient(15798, 847), "heading" to Coefficient(23693, 756), "crossing" to Coefficient(-26762, 976),
            "technique" to Coefficient(-16662, 1058), "pace" to Coefficient(17675, 682), "stamina" to Coefficient(34159, 574),
            "strength" to Coefficient(30131, 683), "agility" to Coefficient(20865, 589), "jumping" to Coefficient(25405, 637),
            "vision" to Coefficient(-16429, 1035), "positioning" to Coefficient(17444, 826), "composure" to Coefficient(5068, 955),
            "workRate" to Coefficient(26712, 676), "leadership" to Coefficient(-271, 931), "decisionMaking" to Coefficient(-5647, 995),
        ),
        Group.FB to mapOf(
            "finishing" to Coefficient(-64948, 1526), "passing" to Coefficient(-6479, 1049), "dribbling" to Coefficient(-22657, 1249),
            "tackling" to Coefficient(18339, 732), "heading" to Coefficient(12371, 806), "crossing" to Coefficient(20947, 768),
            "technique" to Coefficient(-14360, 1146), "pace" to Coefficient(45925, 472), "stamina" to Coefficient(29426, 696),
            "strength" to Coefficient(11647, 780), "agility" to Coefficient(45897, 440), "jumping" to Coefficient(28491, 614),
            "vision" to Coefficient(-16111, 1131), "positioning" to Coefficient(13060, 834), "composure" to Coefficient(7769, 893),
            "workRate" to Coefficient(16772, 794), "leadership" to Coefficient(1613, 895), "decisionMaking" to Coefficient(-4181, 1012),
        ),
        Group.DM to mapOf(
            "finishing" to Coefficient(-27326, 1065), "passing" to Coefficient(9154, 908), "dribbling" to Coefficient(640, 899),
            "tackling" to Coefficient(24404, 714), "heading" to Coefficient(26225, 684), "crossing" to Coefficient(-8895, 902),
            "technique" to Coefficient(4554, 907), "pace" to Coefficient(25947, 566), "stamina" to Coefficient(31363, 683),
            "strength" to Coefficient(38852, 501), "agility" to Coefficient(28880, 561), "jumping" to Coefficient(33757, 533),
            "vision" to Coefficient(8786, 890), "positioning" to Coefficient(13758, 864), "composure" to Coefficient(1437, 1014),
            "workRate" to Coefficient(32261, 633), "leadership" to Coefficient(2301, 907), "decisionMaking" to Coefficient(4973, 953),
        ),
        Group.CM to mapOf(
            "finishing" to Coefficient(-38417, 1342), "passing" to Coefficient(15990, 837), "dribbling" to Coefficient(11013, 855),
            "tackling" to Coefficient(2481, 879), "heading" to Coefficient(11948, 828), "crossing" to Coefficient(7786, 822),
            "technique" to Coefficient(13791, 842), "pace" to Coefficient(44164, 374), "stamina" to Coefficient(37421, 588),
            "strength" to Coefficient(10760, 810), "agility" to Coefficient(56787, 264), "jumping" to Coefficient(33651, 539),
            "vision" to Coefficient(18723, 798), "positioning" to Coefficient(13473, 841), "composure" to Coefficient(695, 1015),
            "workRate" to Coefficient(12073, 847), "leadership" to Coefficient(-5049, 986), "decisionMaking" to Coefficient(9705, 907),
        ),
        Group.AM to mapOf(
            "finishing" to Coefficient(-14505, 1125), "passing" to Coefficient(14048, 881), "dribbling" to Coefficient(24504, 754),
            "tackling" to Coefficient(26727, 265), "heading" to Coefficient(15538, 729), "crossing" to Coefficient(27459, 633),
            "technique" to Coefficient(19774, 811), "pace" to Coefficient(60789, 188), "stamina" to Coefficient(34931, 568),
            "strength" to Coefficient(26440, 491), "agility" to Coefficient(51868, 396), "jumping" to Coefficient(39455, 439),
            "vision" to Coefficient(13099, 921), "positioning" to Coefficient(4539, 970), "composure" to Coefficient(-1139, 1048),
            "workRate" to Coefficient(34186, 441), "leadership" to Coefficient(-6451, 1005), "decisionMaking" to Coefficient(6470, 978),
        ),
        Group.WM to mapOf(
            "finishing" to Coefficient(-34566, 1367), "passing" to Coefficient(14461, 794), "dribbling" to Coefficient(5719, 984),
            "tackling" to Coefficient(6976, 568), "heading" to Coefficient(4182, 898), "crossing" to Coefficient(28550, 647),
            "technique" to Coefficient(10805, 878), "pace" to Coefficient(46810, 493), "stamina" to Coefficient(20664, 792),
            "strength" to Coefficient(15552, 697), "agility" to Coefficient(23834, 784), "jumping" to Coefficient(20245, 734),
            "vision" to Coefficient(15732, 778), "positioning" to Coefficient(-7657, 1105), "composure" to Coefficient(6584, 900),
            "workRate" to Coefficient(17656, 719), "leadership" to Coefficient(-8679, 1025), "decisionMaking" to Coefficient(9992, 856),
        ),
        Group.WG to mapOf(
            "finishing" to Coefficient(-16624, 1177), "passing" to Coefficient(7196, 884), "dribbling" to Coefficient(14491, 888),
            "tackling" to Coefficient(15956, 318), "heading" to Coefficient(4352, 872), "crossing" to Coefficient(33310, 573),
            "technique" to Coefficient(13686, 850), "pace" to Coefficient(44655, 529), "stamina" to Coefficient(23651, 726),
            "strength" to Coefficient(9416, 727), "agility" to Coefficient(37397, 623), "jumping" to Coefficient(23508, 673),
            "vision" to Coefficient(3973, 941), "positioning" to Coefficient(-312, 1013), "composure" to Coefficient(-4005, 1044),
            "workRate" to Coefficient(15679, 704), "leadership" to Coefficient(-2858, 930), "decisionMaking" to Coefficient(169, 990),
        ),
        Group.ST to mapOf(
            "finishing" to Coefficient(8157, 951), "passing" to Coefficient(-4083, 938), "dribbling" to Coefficient(28741, 608),
            "tackling" to Coefficient(13485, 285), "heading" to Coefficient(16941, 827), "crossing" to Coefficient(9514, 647),
            "technique" to Coefficient(12717, 768), "pace" to Coefficient(56482, 299), "stamina" to Coefficient(28869, 638),
            "strength" to Coefficient(22027, 729), "agility" to Coefficient(51808, 322), "jumping" to Coefficient(36909, 525),
            "vision" to Coefficient(-8896, 1021), "positioning" to Coefficient(11247, 933), "composure" to Coefficient(4028, 974),
            "workRate" to Coefficient(28609, 577), "leadership" to Coefficient(-5085, 993), "decisionMaking" to Coefficient(-2476, 999),
        ),
    )
}
