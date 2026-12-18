package com.kaiser.promanager.core.competition

import com.kaiser.promanager.core.model.ClubId

/** Resultado de um jogo já disputado, entrada da classificação. */
data class MatchResult(
    val homeClubId: ClubId,
    val awayClubId: ClubId,
    val homeGoals: Int,
    val awayGoals: Int,
    val homeYellowCards: Int = 0,
    val homeRedCards: Int = 0,
    val awayYellowCards: Int = 0,
    val awayRedCards: Int = 0,
) {
    init {
        require(homeClubId != awayClubId) { "MatchResult: clube contra si mesmo" }
        require(homeGoals >= 0 && awayGoals >= 0) { "MatchResult: gols negativos" }
        require(
            homeYellowCards >= 0 && homeRedCards >= 0 &&
                awayYellowCards >= 0 && awayRedCards >= 0,
        ) { "MatchResult: cartões negativos" }
    }
}

/** Linha da classificação. [position] é 1-based e nunca compartilhada. */
data class StandingRow(
    val position: Int,
    val clubId: ClubId,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val points: Int,
    /** Amarelo = 1, vermelho = 3. Menor é melhor. */
    val fairPlayPoints: Int,
) {
    val goalDifference: Int get() = goalsFor - goalsAgainst
}

/**
 * Classificação com desempates configuráveis ([LeagueFormat.tiebreakers]).
 *
 * Algoritmo: refinamento por grupos. Começa com todos os clubes num grupo e
 * aplica um critério por vez, quebrando cada grupo empatado em subgrupos
 * ordenados por aquele critério. Isso trata o confronto direto corretamente
 * (mini-tabela só entre os empatados daquele grupo), coisa que um
 * `Comparator` par a par não faz (pode ser não-transitivo).
 *
 * Empate que sobrevive a todos os critérios é resolvido por ID crescente do
 * clube — determinístico e auditável. Sorteio, se um dia for regra, entra
 * como critério explícito com RNG do calendário, nunca escondido aqui.
 */
object Standings {

    fun compute(
        clubIds: List<ClubId>,
        results: List<MatchResult>,
        format: LeagueFormat,
    ): List<StandingRow> {
        require(clubIds.isNotEmpty()) { "Standings: nenhum clube" }
        require(clubIds.size == clubIds.distinct().size) { "Standings: clubes duplicados" }
        val known = clubIds.toSet()
        for (result in results) {
            require(result.homeClubId in known && result.awayClubId in known) {
                "Standings: resultado com clube fora da competição " +
                    "(${result.homeClubId.value} x ${result.awayClubId.value})"
            }
        }

        val stats = clubIds.associateWith { MutableStats() }
        for (result in results) {
            val home = stats.getValue(result.homeClubId)
            val away = stats.getValue(result.awayClubId)
            home.played++
            away.played++
            home.goalsFor += result.homeGoals
            home.goalsAgainst += result.awayGoals
            away.goalsFor += result.awayGoals
            away.goalsAgainst += result.homeGoals
            home.fairPlayPoints += result.homeYellowCards + 3 * result.homeRedCards
            away.fairPlayPoints += result.awayYellowCards + 3 * result.awayRedCards
            when {
                result.homeGoals > result.awayGoals -> {
                    home.won++
                    away.lost++
                }

                result.homeGoals < result.awayGoals -> {
                    away.won++
                    home.lost++
                }

                else -> {
                    home.drawn++
                    away.drawn++
                }
            }
        }

        fun pointsOf(clubId: ClubId): Int {
            val s = stats.getValue(clubId)
            return s.won * format.pointsForWin + s.drawn * format.pointsForDraw
        }

        // Valor do critério para um clube dentro do grupo empatado atual.
        // Confronto direto olha só os jogos entre membros do grupo.
        fun criterionValue(tiebreaker: Tiebreaker, clubId: ClubId, group: List<ClubId>): Int =
            when (tiebreaker) {
                Tiebreaker.POINTS -> pointsOf(clubId)
                Tiebreaker.WINS -> stats.getValue(clubId).won
                Tiebreaker.GOAL_DIFFERENCE ->
                    stats.getValue(clubId).goalsFor - stats.getValue(clubId).goalsAgainst

                Tiebreaker.GOALS_FOR -> stats.getValue(clubId).goalsFor
                Tiebreaker.FAIR_PLAY -> stats.getValue(clubId).fairPlayPoints
                Tiebreaker.HEAD_TO_HEAD_POINTS,
                Tiebreaker.HEAD_TO_HEAD_GOAL_DIFFERENCE,
                Tiebreaker.HEAD_TO_HEAD_GOALS_FOR,
                -> headToHeadValue(tiebreaker, clubId, group.toSet(), results, format)
            }

        var groups: List<List<ClubId>> = listOf(clubIds)
        for (tiebreaker in format.tiebreakers) {
            val ascending = tiebreaker == Tiebreaker.FAIR_PLAY
            groups = groups.flatMap { group ->
                if (group.size == 1) {
                    listOf(group)
                } else {
                    val byValue = group.groupBy { clubId ->
                        criterionValue(tiebreaker, clubId, group)
                    }
                    val sortedKeys = if (ascending) {
                        byValue.keys.sorted()
                    } else {
                        byValue.keys.sortedDescending()
                    }
                    sortedKeys.map { key -> byValue.getValue(key) }
                }
            }
        }

        val ordered = groups.flatMap { group -> group.sortedBy { it.value } }
        return ordered.mapIndexed { index, clubId ->
            val s = stats.getValue(clubId)
            StandingRow(
                position = index + 1,
                clubId = clubId,
                played = s.played,
                won = s.won,
                drawn = s.drawn,
                lost = s.lost,
                goalsFor = s.goalsFor,
                goalsAgainst = s.goalsAgainst,
                points = pointsOf(clubId),
                fairPlayPoints = s.fairPlayPoints,
            )
        }
    }

    private fun headToHeadValue(
        tiebreaker: Tiebreaker,
        clubId: ClubId,
        group: Set<ClubId>,
        results: List<MatchResult>,
        format: LeagueFormat,
    ): Int {
        var points = 0
        var goalsFor = 0
        var goalsAgainst = 0
        for (result in results) {
            if (result.homeClubId !in group || result.awayClubId !in group) continue
            when (clubId) {
                result.homeClubId -> {
                    goalsFor += result.homeGoals
                    goalsAgainst += result.awayGoals
                    points += when {
                        result.homeGoals > result.awayGoals -> format.pointsForWin
                        result.homeGoals == result.awayGoals -> format.pointsForDraw
                        else -> 0
                    }
                }

                result.awayClubId -> {
                    goalsFor += result.awayGoals
                    goalsAgainst += result.homeGoals
                    points += when {
                        result.awayGoals > result.homeGoals -> format.pointsForWin
                        result.awayGoals == result.homeGoals -> format.pointsForDraw
                        else -> 0
                    }
                }

                else -> Unit
            }
        }
        return when (tiebreaker) {
            Tiebreaker.HEAD_TO_HEAD_POINTS -> points
            Tiebreaker.HEAD_TO_HEAD_GOAL_DIFFERENCE -> goalsFor - goalsAgainst
            Tiebreaker.HEAD_TO_HEAD_GOALS_FOR -> goalsFor
            else -> throw IllegalArgumentException("Não é critério de confronto direto: $tiebreaker")
        }
    }

    private class MutableStats {
        var played: Int = 0
        var won: Int = 0
        var drawn: Int = 0
        var lost: Int = 0
        var goalsFor: Int = 0
        var goalsAgainst: Int = 0
        var fairPlayPoints: Int = 0
    }
}
