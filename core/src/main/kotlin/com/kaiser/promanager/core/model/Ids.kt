package com.kaiser.promanager.core.model

/**
 * IDs tipados do domínio.
 *
 * Value classes (não typealias): um [PlayerId] nunca pode ser passado onde
 * um [ClubId] é esperado, e o custo em runtime é o de um [Long] puro.
 *
 * Regra de estabilidade: IDs são permanentes. Um ID publicado numa base de
 * dados ou num save nunca é reutilizado para outra entidade, mesmo que a
 * entidade original seja removida — saves antigos dependem disso.
 */

@JvmInline
value class PlayerId(val value: Long) {
    init {
        require(value > 0L) { "PlayerId deve ser positivo: $value" }
    }
}

@JvmInline
value class ClubId(val value: Long) {
    init {
        require(value > 0L) { "ClubId deve ser positivo: $value" }
    }
}

@JvmInline
value class LeagueId(val value: Long) {
    init {
        require(value > 0L) { "LeagueId deve ser positivo: $value" }
    }
}

@JvmInline
value class CompetitionId(val value: Long) {
    init {
        require(value > 0L) { "CompetitionId deve ser positivo: $value" }
    }
}
