package com.kaiser.promanager.core.competition

import com.kaiser.promanager.core.model.CompetitionId

/**
 * Competição como DADO declarativo: formato, vagas, desempates e janela de
 * calendário são valores, não código espalhado. Quem executa (calendário,
 * simulação, tela) lê estes dados; mudar um formato é mudar o dado.
 *
 * As definições concretas das 8 ligas, dos Estaduais e da MLS estão em
 * [CompetitionDefinitions]. Nenhum clube ou jogador é inventado aqui —
 * formato apenas.
 */

enum class CompetitionKind {
    /** Liga de pontos corridos (pode ter playoff de acesso depois). */
    LEAGUE,

    /** Campeonato estadual: fase curta + mata-mata, janela própria. */
    STATE_CHAMPIONSHIP,

    /** Liga com divisões geográficas, tabela única e playoffs (MLS novo formato). */
    DIVISIONAL_LEAGUE,
}

/** Janela de calendário da competição. O calendário anual é restrição, não enfeite. */
enum class CalendarWindow {
    /** Europa: agosto a maio. */
    AUGUST_TO_MAY,

    /** Brasil: janeiro a dezembro (Brasileirão). */
    JANUARY_TO_DECEMBER,

    /** Estaduais: início do ano, antes do Brasileirão engrenar. */
    EARLY_YEAR,

    /** MLS novo formato: julho a maio, com pausa de inverno. */
    JULY_TO_MAY_WINTER_BREAK,
}

/** Critérios de desempate da classificação, aplicados na ordem declarada. */
enum class Tiebreaker {
    POINTS,
    WINS,
    GOAL_DIFFERENCE,
    GOALS_FOR,

    /** Pontos no confronto direto entre os empatados (mini-tabela do grupo). */
    HEAD_TO_HEAD_POINTS,
    HEAD_TO_HEAD_GOAL_DIFFERENCE,
    HEAD_TO_HEAD_GOALS_FOR,

    /** Menos pontos de fair play (amarelo=1, vermelho=3) fica na frente. */
    FAIR_PLAY,
}

/** Como os jogos da fase de pontos corridos são montados. */
sealed interface SchedulePattern {
    /** Jogos que cada clube faz na fase, dado o tamanho da competição/divisão. */
    fun matchesPerClub(clubCount: Int, divisionSize: Int?): Int

    /** Turno único: todos contra todos uma vez. */
    object SingleRoundRobin : SchedulePattern {
        override fun matchesPerClub(clubCount: Int, divisionSize: Int?): Int {
            require(clubCount >= 2) { "SingleRoundRobin: clubCount < 2" }
            return clubCount - 1
        }
    }

    /** Ida e volta: todos contra todos duas vezes. */
    object DoubleRoundRobin : SchedulePattern {
        override fun matchesPerClub(clubCount: Int, divisionSize: Int?): Int {
            require(clubCount >= 2) { "DoubleRoundRobin: clubCount < 2" }
            return 2 * (clubCount - 1)
        }
    }

    /**
     * Ponderado por divisão (MLS novo formato): [divisionRounds] voltas
     * contra os da própria divisão + [otherRounds] contra o resto.
     * MLS: divisão de 6, 2 voltas = 10 jogos; outros 24 clubes, 1 vez = 24;
     * total 34.
     */
    data class DivisionWeighted(
        val divisionRounds: Int,
        val otherRounds: Int,
    ) : SchedulePattern {
        init {
            require(divisionRounds >= 1) { "DivisionWeighted.divisionRounds < 1" }
            require(otherRounds >= 1) { "DivisionWeighted.otherRounds < 1" }
        }

        override fun matchesPerClub(clubCount: Int, divisionSize: Int?): Int {
            require(clubCount >= 2) { "DivisionWeighted: clubCount < 2" }
            val size = requireNotNull(divisionSize) {
                "DivisionWeighted exige divisionSize"
            }
            require(size in 2..clubCount) { "DivisionWeighted: divisionSize fora da faixa: $size" }
            return (size - 1) * divisionRounds + (clubCount - size) * otherRounds
        }
    }
}

/** Formato da fase de pontos corridos. */
data class LeagueFormat(
    val schedule: SchedulePattern,
    val pointsForWin: Int = 3,
    val pointsForDraw: Int = 1,
    /** Desempates na ordem de aplicação; o primeiro costuma ser POINTS. */
    val tiebreakers: List<Tiebreaker> = DEFAULT_TIEBREAKERS,
    /** Segundo turno espelhado (mesma ordem de rodadas, mandos invertidos). */
    val mirroredSecondLeg: Boolean = true,
) {
    init {
        require(pointsForWin > pointsForDraw) { "LeagueFormat: vitória deve valer mais que empate" }
        require(pointsForDraw >= 0) { "LeagueFormat.pointsForDraw negativo" }
        require(tiebreakers.isNotEmpty()) { "LeagueFormat.tiebreakers vazio" }
        require(tiebreakers.size == tiebreakers.distinct().size) {
            "LeagueFormat.tiebreakers com duplicados"
        }
    }

    companion object {
        val DEFAULT_TIEBREAKERS: List<Tiebreaker> = listOf(
            Tiebreaker.POINTS,
            Tiebreaker.GOAL_DIFFERENCE,
            Tiebreaker.GOALS_FOR,
            Tiebreaker.HEAD_TO_HEAD_POINTS,
            Tiebreaker.FAIR_PLAY,
        )

        /** Estilo brasileiro: vitórias antes do saldo. */
        val BRAZILIAN_TIEBREAKERS: List<Tiebreaker> = listOf(
            Tiebreaker.POINTS,
            Tiebreaker.WINS,
            Tiebreaker.GOAL_DIFFERENCE,
            Tiebreaker.GOALS_FOR,
            Tiebreaker.HEAD_TO_HEAD_POINTS,
            Tiebreaker.FAIR_PLAY,
        )
    }
}

enum class KnockoutLegs { SINGLE_MATCH, TWO_LEGS }

enum class TiedTieResolution {
    /** Pênaltis diretos no agregado empatado (fechamento MLS até regra oficial). */
    PENALTIES,

    EXTRA_TIME_THEN_PENALTIES,

    /** Melhor seed avança no empate (vantagem do empate). */
    HIGHER_SEED_ADVANCES,
}

/** Formato de um confronto mata-mata. */
data class KnockoutFormat(
    val legs: KnockoutLegs,
    /** Gol fora de casa como desempate do agregado (só faz sentido em ida/volta). */
    val awayGoalsRule: Boolean = false,
    val tiedResolution: TiedTieResolution = TiedTieResolution.PENALTIES,
    /**
     * Em ida/volta, o melhor seed decide o jogo de volta em casa
     * (fechamento MLS até regra oficial). Em jogo único, o melhor seed é o
     * mandante se [higherSeedHostsSingleMatch].
     */
    val higherSeedHostsSecondLeg: Boolean = true,
    val higherSeedHostsSingleMatch: Boolean = true,
) {
    init {
        require(!awayGoalsRule || legs == KnockoutLegs.TWO_LEGS) {
            "KnockoutFormat: gol fora exige ida e volta"
        }
    }
}

/** Uma fase do playoff (ex.: semifinal com 4 clubes, final com 2). */
data class PlayoffRound(
    val name: String,
    /** Clubes que entram nesta fase. */
    val entrants: Int,
    val format: KnockoutFormat,
) {
    init {
        require(name.isNotBlank()) { "PlayoffRound.name vazio" }
        require(entrants >= 2 && entrants % 2 == 0) {
            "PlayoffRound.entrants deve ser par e >= 2: $entrants"
        }
    }
}

data class PlayoffFormat(
    /** Fases em ordem, da primeira até a final. */
    val rounds: List<PlayoffRound>,
    /** Vagas de playoff vindas da tabela. */
    val playoffSpots: Int,
    /** Vencedores de divisão com vaga garantida (MLS: 5), mesmo fora do corte. */
    val divisionWinnersGuaranteedSpots: Int = 0,
) {
    init {
        require(rounds.isNotEmpty()) { "PlayoffFormat.rounds vazio" }
        require(playoffSpots >= 2) { "PlayoffFormat.playoffSpots < 2" }
        require(rounds.first().entrants == playoffSpots) {
            "PlayoffFormat: primeira fase deve receber exatamente playoffSpots clubes"
        }
        for (i in 1 until rounds.size) {
            require(rounds[i].entrants == rounds[i - 1].entrants / 2) {
                "PlayoffFormat: cada fase recebe metade da anterior"
            }
        }
        require(rounds.last().entrants == 2) { "PlayoffFormat: última fase é a final (2 clubes)" }
        require(divisionWinnersGuaranteedSpots in 0..playoffSpots) {
            "PlayoffFormat.divisionWinnersGuaranteedSpots fora de 0..playoffSpots"
        }
    }
}

/** Divisão geográfica dentro de uma liga de tabela única (MLS). */
data class DivisionDefinition(
    val name: String,
    val clubCount: Int,
) {
    init {
        require(name.isNotBlank()) { "DivisionDefinition.name vazio" }
        require(clubCount >= 2) { "DivisionDefinition.clubCount < 2: $clubCount" }
    }
}

/**
 * Definição declarativa completa de uma competição.
 *
 * Acesso/rebaixamento: só Premier League <-> Championship têm movimento real
 * na entrega completa. As demais ligas têm 0 vagas até as divisões inferiores
 * existirem — nada de clube promovido inventado.
 */
data class CompetitionDefinition(
    val id: CompetitionId,
    val name: String,
    val countryCode: String,
    val kind: CompetitionKind,
    /** Clubes esperados na competição (o pacote de dados precisa entregar isto). */
    val expectedClubCount: Int,
    val calendarWindow: CalendarWindow,
    val leagueFormat: LeagueFormat,
    val playoffFormat: PlayoffFormat? = null,
    /** Divisões geográficas, se houver; a soma precisa fechar [expectedClubCount]. */
    val divisions: List<DivisionDefinition> = emptyList(),
    /** Vagas de acesso direto (sem playoff). */
    val directPromotionSlots: Int = 0,
    /** Vagas de acesso decididas no playoff. */
    val playoffPromotionSlots: Int = 0,
    val relegationSlots: Int = 0,
) {
    init {
        require(name.isNotBlank()) { "CompetitionDefinition.name vazio (id=${id.value})" }
        require(countryCode.isNotBlank()) { "CompetitionDefinition.countryCode vazio (id=${id.value})" }
        require(expectedClubCount >= 2) { "CompetitionDefinition.expectedClubCount < 2 (id=${id.value})" }
        if (divisions.isNotEmpty()) {
            require(divisions.sumOf { it.clubCount } == expectedClubCount) {
                "CompetitionDefinition: soma das divisões != expectedClubCount (id=${id.value})"
            }
        }
        if (playoffFormat != null) {
            require(playoffFormat.playoffSpots <= expectedClubCount) {
                "CompetitionDefinition: playoff maior que a competição (id=${id.value})"
            }
        }
        require(directPromotionSlots >= 0 && playoffPromotionSlots >= 0 && relegationSlots >= 0) {
            "CompetitionDefinition: vagas negativas (id=${id.value})"
        }
        require(directPromotionSlots + playoffPromotionSlots + relegationSlots < expectedClubCount) {
            "CompetitionDefinition: vagas demais para o tamanho da liga (id=${id.value})"
        }
        if (playoffPromotionSlots > 0) {
            require(playoffFormat != null) {
                "CompetitionDefinition: acesso via playoff exige playoffFormat (id=${id.value})"
            }
        }
    }

    /** Jogos da fase de pontos corridos por clube, segundo o formato declarado. */
    fun leagueMatchesPerClub(): Int =
        leagueFormat.schedule.matchesPerClub(
            clubCount = expectedClubCount,
            divisionSize = divisions.firstOrNull()?.clubCount,
        )
}
