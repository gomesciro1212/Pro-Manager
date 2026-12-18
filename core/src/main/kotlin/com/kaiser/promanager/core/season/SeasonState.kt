package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.PlayerId

/**
 * Estado da progressão de temporadas: calendário, competições em curso,
 * playoffs, fim de temporada e ledger de eventos.
 *
 * Este estado envolve o [CareerState] (jogadores/clubes/RNG) sem duplicar
 * o que já vive nele. Idades vivem aqui ([SeasonWorldState.playerAges])
 * porque a base do jogador é imutável e o estado de carreira ainda não tem
 * campo de idade; quando o save passar a gravar o mundo inteiro, é este
 * estado que entra no codec (pendência registrada no relatório).
 *
 * Invariante central, lição do jogo atual: fim de temporada dispara
 * EXATAMENTE UMA VEZ por competição/temporada. Isso é garantido por três
 * travas juntas: fase [CompetitionPhase.COMPLETED], flag
 * [CompetitionSeasonState.endProcessed] e chave única no ledger de eventos
 * ([SeasonWorldState.processedEventKeys]). Avançar a data de novo, ou
 * avançar além e voltar a chamar, nunca paga prêmio duas vezes.
 */

enum class CompetitionPhase {
    /** Fase de pontos corridos em andamento (ou agendada). */
    LEAGUE,

    /** Pontos corridos encerrados; mata-mata em andamento. */
    PLAYOFFS,

    /** Temporada encerrada e fim de temporada já processado. */
    COMPLETED,
}

enum class MatchStage { LEAGUE, PLAYOFF }

/**
 * Resultado de um jogo. [penaltyWinnerClubId] só é exigido quando um
 * mata-mata termina empatado e o formato resolve nos pênaltis; quem
 * produz o resultado (motor de partida ou harness) decide o vencedor.
 */
data class MatchOutcome(
    val homeGoals: Int,
    val awayGoals: Int,
    val homeYellowCards: Int = 0,
    val homeRedCards: Int = 0,
    val awayYellowCards: Int = 0,
    val awayRedCards: Int = 0,
    val penaltyWinnerClubId: ClubId? = null,
    /** xG em milésimos (1450 = 1.45), inteiro para save determinístico. */
    val homeXgMilli: Int = 0,
    val awayXgMilli: Int = 0,
    val homeShots: Int = 0,
    val awayShots: Int = 0,
    val homeShotsOnTarget: Int = 0,
    val awayShotsOnTarget: Int = 0,
    /** Posse do mandante em décimos de por cento (523 = 52.3%). */
    val homePossessionTenths: Int = 500,
) {
    init {
        require(homeGoals >= 0 && awayGoals >= 0) { "MatchOutcome: gols negativos" }
        require(
            homeYellowCards >= 0 && homeRedCards >= 0 &&
                awayYellowCards >= 0 && awayRedCards >= 0,
        ) { "MatchOutcome: cartões negativos" }
        require(homeXgMilli >= 0 && awayXgMilli >= 0) { "MatchOutcome: xG negativo" }
        require(homeShots >= 0 && awayShots >= 0) { "MatchOutcome: chutes negativos" }
        require(homeShotsOnTarget in 0..homeShots) {
            "MatchOutcome: chutes no alvo do mandante fora de 0..chutes"
        }
        require(awayShotsOnTarget in 0..awayShots) {
            "MatchOutcome: chutes no alvo do visitante fora de 0..chutes"
        }
        require(homePossessionTenths in 0..1000) {
            "MatchOutcome: posse do mandante fora de 0..1000"
        }
    }
}

/** Um jogo agendado (com ou sem resultado) dentro de uma competição. */
data class ScheduledMatch(
    /** ID determinístico e único no mundo (competição:temporada:fase:rodada:clubes). */
    val id: String,
    val competitionId: CompetitionId,
    /** Ano da temporada na semântica da competição (ver CalendarPlanner). */
    val seasonYear: Int,
    val stage: MatchStage,
    /** Rodada 1-based dentro da fase (pontos corridos ou fase de playoff). */
    val round: Int,
    val date: GameDate,
    val homeClubId: ClubId,
    val awayClubId: ClubId,
    /** 1 = jogo único ou ida; 2 = volta. */
    val leg: Int = 1,
    /** Agrupa ida e volta do mesmo confronto de playoff. */
    val tieId: String? = null,
    val homeSeed: Int? = null,
    val awaySeed: Int? = null,
    val outcome: MatchOutcome? = null,
) {
    init {
        require(id.isNotBlank()) { "ScheduledMatch.id vazio" }
        require(round >= 1) { "ScheduledMatch.round deve ser >= 1: $round" }
        require(homeClubId != awayClubId) { "ScheduledMatch: clube contra si mesmo" }
        require(leg in 1..2) { "ScheduledMatch.leg fora de 1..2: $leg" }
        if (outcome?.penaltyWinnerClubId != null) {
            require(
                outcome.penaltyWinnerClubId == homeClubId ||
                    outcome.penaltyWinnerClubId == awayClubId,
            ) { "ScheduledMatch: vencedor nos pênaltis fora do jogo" }
        }
    }

    val isPlayed: Boolean get() = outcome != null
}

/**
 * Política de premiação injetada por competição. Os valores finais são da
 * frente de finanças; aqui a progressão só garante pagamento único e
 * auditável no ledger. Prêmio de um clube =
 * [basePrizeEur] + (nº de clubes - posição) * [positionStepEur]
 * + [championBonusEur] se campeão.
 */
data class CompetitionPrizePolicy(
    val basePrizeEur: Long = 0L,
    val positionStepEur: Long = 0L,
    val championBonusEur: Long = 0L,
) {
    init {
        require(basePrizeEur >= 0L && positionStepEur >= 0L && championBonusEur >= 0L) {
            "CompetitionPrizePolicy: valores negativos"
        }
    }

    fun prizeFor(position: Int, clubCount: Int, isChampion: Boolean): Long {
        require(position in 1..clubCount) { "prizeFor: posição fora da tabela" }
        return basePrizeEur +
            (clubCount - position).toLong() * positionStepEur +
            if (isChampion) championBonusEur else 0L
    }
}

/** Estado de uma temporada de uma competição. */
data class CompetitionSeasonState(
    val competitionId: CompetitionId,
    val seasonYear: Int,
    val clubIds: List<ClubId>,
    /** Divisões geográficas (MLS); vazio nas demais. */
    val divisionClubIds: List<List<ClubId>> = emptyList(),
    val phase: CompetitionPhase = CompetitionPhase.LEAGUE,
    val matches: List<ScheduledMatch> = emptyList(),
    /** Classificados ao playoff em ordem de seed (1º da lista = seed 1). */
    val playoffEntrants: List<ClubId> = emptyList(),
    val regularSeasonChampionClubId: ClubId? = null,
    val playoffWinnerClubId: ClubId? = null,
    val championClubId: ClubId? = null,
    /** Trava do fim de temporada: true = já processado, nunca de novo. */
    val endProcessed: Boolean = false,
    val totalPrizePaidEur: Long = 0L,
) {
    init {
        require(clubIds.size == clubIds.distinct().size) {
            "CompetitionSeasonState: clubes duplicados (competição ${competitionId.value})"
        }
        require(matches.all { it.competitionId == competitionId && it.seasonYear == seasonYear }) {
            "CompetitionSeasonState: jogo de outra competição/temporada"
        }
        require(matches.map { it.id }.distinct().size == matches.size) {
            "CompetitionSeasonState: IDs de jogo duplicados"
        }
        if (divisionClubIds.isNotEmpty()) {
            require(divisionClubIds.flatten().toSet() == clubIds.toSet()) {
                "CompetitionSeasonState: divisões não fecham os clubes da competição"
            }
        }
        require(totalPrizePaidEur >= 0L) { "CompetitionSeasonState: prêmio negativo" }
    }

    /** Chave única da temporada: "<competitionId>:<seasonYear>". */
    val seasonKey: String get() = "${competitionId.value}:$seasonYear"

    val leagueMatches: List<ScheduledMatch> get() = matches.filter { it.stage == MatchStage.LEAGUE }
    val playoffMatches: List<ScheduledMatch> get() = matches.filter { it.stage == MatchStage.PLAYOFF }
    val isCompleted: Boolean get() = phase == CompetitionPhase.COMPLETED
}

/** Resumo arquivado de uma temporada encerrada (histórico auditável). */
data class CompetitionSeasonSummary(
    val competitionId: CompetitionId,
    val seasonYear: Int,
    val championClubId: ClubId?,
    val regularSeasonChampionClubId: ClubId?,
    val playoffWinnerClubId: ClubId?,
    /** Classificação final da fase de pontos corridos, 1º primeiro. */
    val finalStandings: List<ClubId>,
    val totalPrizePaidEur: Long,
    val completedOn: GameDate,
)

enum class SeasonEventType {
    MATCH_PLAYED,
    PLAYOFFS_STARTED,
    SEASON_COMPLETED,
    PRIZE_PAID,
    PROMOTION_RELEGATION,
    ANNUAL_ROLLOVER,
    CONTRACT_EXPIRED,
    COMPETITION_SCHEDULED,
}

/**
 * Evento do ledger do mundo. O mundo muda por eventos; recibo lê o ledger,
 * nada de relato inventado. [key] é única e é a trava de idempotência.
 */
data class SeasonEvent(
    val key: String,
    val date: GameDate,
    val type: SeasonEventType,
    val competitionId: CompetitionId? = null,
    val clubId: ClubId? = null,
    val amountEur: Long = 0L,
    val detail: String = "",
) {
    init {
        require(key.isNotBlank()) { "SeasonEvent.key vazia" }
    }
}

/**
 * O mundo inteiro em progressão: carreira + calendário + competições.
 *
 * [leagueMemberships] é a composição vigente das 8 ligas;
 * [nextLeagueMemberships] recebe o resultado do acesso/rebaixamento e só
 * vira vigente quando a temporada seguinte da liga é agendada.
 */
data class SeasonWorldState(
    val career: CareerState,
    val currentDate: GameDate,
    val competitions: Map<CompetitionId, CompetitionSeasonState>,
    val leagueMemberships: Map<CompetitionId, List<ClubId>>,
    val nextLeagueMemberships: Map<CompetitionId, List<ClubId>> = leagueMemberships,
    val estadualMemberships: Map<CompetitionId, List<ClubId>> = emptyMap(),
    val mlsDivisionClubIds: List<List<ClubId>> = emptyList(),
    val playerAges: Map<PlayerId, Int> = emptyMap(),
    val prizePolicies: Map<CompetitionId, CompetitionPrizePolicy> = emptyMap(),
    val completedSeasons: List<CompetitionSeasonSummary> = emptyList(),
    val eventLedger: List<SeasonEvent> = emptyList(),
    val processedEventKeys: Set<String> = emptySet(),
    /** Anos civis cujo rollover anual (1º de julho) já foi processado. */
    val annualRolloverYears: Set<Int> = emptySet(),
    /** Temporadas (ano de término) com acesso/rebaixamento já aplicado. */
    val movementSeasonYears: Set<Int> = emptySet(),
) {
    init {
        for ((key, value) in competitions) {
            require(key == value.competitionId) {
                "SeasonWorldState.competitions: chave != competitionId"
            }
        }
        require(eventLedger.map { it.key }.distinct().size == eventLedger.size) {
            "SeasonWorldState: chaves de evento duplicadas no ledger"
        }
        require(processedEventKeys.containsAll(eventLedger.map { it.key })) {
            "SeasonWorldState: ledger com evento fora de processedEventKeys"
        }
        for ((playerId, age) in playerAges) {
            require(age in 14..70) {
                "SeasonWorldState.playerAges fora de 14..70: $age (id=${playerId.value})"
            }
        }
    }
}

/** Resultado de um avanço de calendário: mundo novo + eventos gerados. */
data class SeasonAdvanceResult(
    val world: SeasonWorldState,
    val eventsAdded: List<SeasonEvent>,
)
