package com.kaiser.promanager.core.model

/**
 * Base imutável de liga e clube (pacote de dados). O que muda na carreira
 * (saldo, moral, confiança da diretoria, preset em uso) vive em
 * [ClubCareerState].
 */

data class LeagueBase(
    val id: LeagueId,
    val name: String,
    /** Código do país da liga (ex.: "ENG", "BRA", "USA"). */
    val countryCode: String,
    /** 1 = primeira divisão, 2 = segunda (Championship) etc. */
    val tier: Int,
    /** Clubes da liga na base, sem duplicados. Pode vir vazio durante a montagem da base. */
    val clubIds: List<ClubId> = emptyList(),
) {
    init {
        require(name.isNotBlank()) { "LeagueBase.name vazio (id=${id.value})" }
        require(countryCode.isNotBlank()) { "LeagueBase.countryCode vazio (id=${id.value})" }
        require(tier >= 1) { "LeagueBase.tier deve ser >= 1: $tier (id=${id.value})" }
        require(clubIds.size == clubIds.distinct().size) {
            "LeagueBase.clubIds com duplicados (id=${id.value})"
        }
    }
}

data class ClubBase(
    val id: ClubId,
    val name: String,
    /** Sigla curta para tabelas (ex.: "MID"), 1..5 caracteres. */
    val shortName: String,
    val leagueId: LeagueId,
    /** Reputação estrutural do clube, 1..100. Não é a força do elenco. */
    val reputation: Int,
    /** Cor primária ARGB (detalhe visual; a UI decide onde usar). */
    val primaryColorArgb: Int,
    val secondaryColorArgb: Int,
    val stadiumName: String? = null,
    val stadiumCapacity: Int? = null,
) {
    init {
        require(name.isNotBlank()) { "ClubBase.name vazio (id=${id.value})" }
        require(shortName.isNotBlank() && shortName.length <= 5) {
            "ClubBase.shortName deve ter 1..5 caracteres: '$shortName' (id=${id.value})"
        }
        require(reputation in 1..100) { "ClubBase.reputation fora de 1..100: $reputation (id=${id.value})" }
        if (stadiumCapacity != null) {
            require(stadiumCapacity > 0) { "ClubBase.stadiumCapacity deve ser positivo (id=${id.value})" }
        }
    }
}
