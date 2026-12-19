package com.kaiser.promanager.core.model

/**
 * Base imutável do jogador: o que vem do pacote de dados (database) e nunca
 * muda durante uma carreira. Tudo o que evolui (overall atual, moral, lesão,
 * contrato, estatísticas) vive em [PlayerCareerState], separado.
 *
 * Faixas válidas são cobradas no `init`: dado fora da faixa é rejeitado na
 * construção, nunca corrigido em silêncio. A calibração de balanceamento
 * (teto 92, potencial 88+ raro etc.) é regra do pacote de dados, não deste
 * modelo — aqui a faixa estrutural é 1..99.
 */

enum class PositionLine { GOALKEEPER, DEFENCE, MIDFIELD, ATTACK }

enum class Position(val line: PositionLine) {
    GK(PositionLine.GOALKEEPER),
    RB(PositionLine.DEFENCE),
    CB(PositionLine.DEFENCE),
    LB(PositionLine.DEFENCE),
    RWB(PositionLine.DEFENCE),
    LWB(PositionLine.DEFENCE),
    DM(PositionLine.MIDFIELD),
    CM(PositionLine.MIDFIELD),
    AM(PositionLine.MIDFIELD),
    RM(PositionLine.MIDFIELD),
    LM(PositionLine.MIDFIELD),
    RW(PositionLine.ATTACK),
    LW(PositionLine.ATTACK),
    CF(PositionLine.ATTACK),
    ST(PositionLine.ATTACK),
    ;

    /** Sigla em PT-BR para texto voltado ao usuário. */
    val labelPt: String
        get() = when (this) {
            GK -> "GOL"
            RB -> "LD"
            CB -> "ZAG"
            LB -> "LE"
            RWB -> "ALD"
            LWB -> "ALE"
            DM -> "VOL"
            CM -> "MC"
            AM -> "MEI"
            RM -> "MD"
            LM -> "ME"
            RW -> "PD"
            LW -> "PE"
            CF -> "SA"
            ST -> "CA"
        }
}

/** Atributos técnicos, 1..99. */
data class TechnicalAttributes(
    val finishing: Int,
    val passing: Int,
    val dribbling: Int,
    val tackling: Int,
    val heading: Int,
    val crossing: Int,
    val technique: Int,
) {
    init {
        requireAllInRange(
            "TechnicalAttributes", 1, 99,
            finishing, passing, dribbling, tackling, heading, crossing, technique,
        )
    }
}

/** Atributos físicos, 1..99. */
data class PhysicalAttributes(
    val pace: Int,
    val stamina: Int,
    val strength: Int,
    val agility: Int,
    val jumping: Int,
) {
    init {
        requireAllInRange("PhysicalAttributes", 1, 99, pace, stamina, strength, agility, jumping)
    }
}

/** Atributos mentais, 1..99. */
data class MentalAttributes(
    val vision: Int,
    val positioning: Int,
    val composure: Int,
    val workRate: Int,
    val leadership: Int,
    val decisionMaking: Int,
) {
    init {
        requireAllInRange(
            "MentalAttributes", 1, 99,
            vision, positioning, composure, workRate, leadership, decisionMaking,
        )
    }
}

/** Atributos de goleiro, 1..99. Só fazem sentido para [Position.GK]. */
data class GoalkeeperAttributes(
    val reflexes: Int,
    val handling: Int,
    val aerialReach: Int,
    val oneOnOne: Int,
    val distribution: Int,
) {
    init {
        requireAllInRange(
            "GoalkeeperAttributes", 1, 99,
            reflexes, handling, aerialReach, oneOnOne, distribution,
        )
    }
}

data class PlayerAttributes(
    val technical: TechnicalAttributes,
    val physical: PhysicalAttributes,
    val mental: MentalAttributes,
    /** Obrigatório para goleiro; deve ser `null` para jogador de linha. */
    val goalkeeper: GoalkeeperAttributes? = null,
)

data class PlayerBase(
    val id: PlayerId,
    val name: String,
    /** Idade no início da base de dados (a carreira envelhece via estado). */
    val age: Int,
    /** Código de nacionalidade (ex.: "BRA", "USA"), como vem do pacote de dados. */
    val nationalityCode: String,
    /** Clube inicial; `null` = agente livre já na base. */
    val clubId: ClubId?,
    val primaryPosition: Position,
    val secondaryPositions: Set<Position> = emptySet(),
    /** Overall da base, 1..99. O overall que evolui é o do estado de carreira. */
    val overall: Int,
    /**
     * Potencial da base, 1..99. Não exigimos potencial >= overall: a base
     * transportada pode trazer veterano com potencial abaixo do overall e
     * isso é dado legítimo, não erro de modelo.
     */
    val potential: Int,
    val marketValueEur: Long,
    val weeklyWageEur: Long,
    val attributes: PlayerAttributes,
) {
    init {
        require(name.isNotBlank()) { "PlayerBase.name vazio (id=${id.value})" }
        require(age in 14..60) { "PlayerBase.age fora de 14..60: $age (id=${id.value})" }
        require(nationalityCode.isNotBlank()) { "PlayerBase.nationalityCode vazio (id=${id.value})" }
        require(overall in 1..99) { "PlayerBase.overall fora de 1..99: $overall (id=${id.value})" }
        require(potential in 1..99) { "PlayerBase.potential fora de 1..99: $potential (id=${id.value})" }
        require(marketValueEur >= 0L) { "PlayerBase.marketValueEur negativo: $marketValueEur (id=${id.value})" }
        require(weeklyWageEur >= 0L) { "PlayerBase.weeklyWageEur negativo: $weeklyWageEur (id=${id.value})" }
        require(primaryPosition !in secondaryPositions) {
            "PlayerBase.secondaryPositions contém a posição primária (id=${id.value})"
        }
        if (primaryPosition == Position.GK) {
            require(attributes.goalkeeper != null) {
                "Goleiro sem GoalkeeperAttributes (id=${id.value})"
            }
        } else {
            require(attributes.goalkeeper == null) {
                "Jogador de linha com GoalkeeperAttributes (id=${id.value})"
            }
        }
    }

    val isGoalkeeper: Boolean get() = primaryPosition == Position.GK
}

internal fun requireAllInRange(owner: String, min: Int, max: Int, vararg values: Int) {
    for (value in values) {
        require(value in min..max) { "$owner: atributo fora de $min..$max: $value" }
    }
}
