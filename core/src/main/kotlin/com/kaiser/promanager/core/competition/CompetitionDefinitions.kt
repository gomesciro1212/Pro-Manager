package com.kaiser.promanager.core.competition

import com.kaiser.promanager.core.model.CompetitionId

/**
 * Definições declarativas das competições da entrega completa:
 * as 8 ligas jogáveis + os 8 Estaduais.
 *
 * Só FORMATO. Nenhum clube/jogador aqui — quem popula é o pacote de dados.
 *
 * IDs estáveis: nunca reutilizar um ID para outra competição.
 * 1..8 = ligas, 101..108 = Estaduais.
 *
 * Decisões do documento-mestre refletidas aqui:
 * - Acesso/rebaixamento real só Premier League (3 caem) <-> Championship
 *   (2 sobem direto + 1 via playoff). Demais ligas: 0 vagas, sem clube
 *   promovido inventado, até as divisões inferiores existirem.
 * - MLS já no formato novo, calendário europeu (jul-mai, pausa de inverno):
 *   5 divisões geográficas de 6, tabela única de 30, 34 jogos
 *   (10 de divisão ida/volta + 24 contra o resto), vencedores de divisão
 *   garantidos nos playoffs de 16, primeiras fases ida/volta e
 *   semifinal/final em jogo único. Fechamentos enquanto não há regra
 *   oficial: pênaltis diretos no agregado empatado e melhor seed decidindo
 *   a volta em casa.
 * - Estaduais: 8 campeonatos de 6 clubes, semifinal e final em jogo único,
 *   28 clubes de divisões inferiores existindo só durante o estadual (isso é
 *   dado de clubes, não de formato). A fase de grupos aqui é turno único
 *   (5 jogos, 4 classificam) — hipótese de formato a confirmar no desenho
 *   do calendário brasileiro; mudar é trocar este dado.
 * - Nomes das divisões da MLS e dos Estaduais são placeholders de formato
 *   ("Divisão 1".."Divisão 5", "Estadual 1".."Estadual 8"): a composição
 *   real vem do pacote de dados/calendário, não é inventada aqui.
 */
object CompetitionDefinitions {

    private fun europeanLeague(
        id: Long,
        name: String,
        countryCode: String,
        clubCount: Int,
        directPromotionSlots: Int = 0,
        playoffPromotionSlots: Int = 0,
        relegationSlots: Int = 0,
        playoffFormat: PlayoffFormat? = null,
    ): CompetitionDefinition = CompetitionDefinition(
        id = CompetitionId(id),
        name = name,
        countryCode = countryCode,
        kind = CompetitionKind.LEAGUE,
        expectedClubCount = clubCount,
        calendarWindow = CalendarWindow.AUGUST_TO_MAY,
        leagueFormat = LeagueFormat(schedule = SchedulePattern.DoubleRoundRobin),
        playoffFormat = playoffFormat,
        directPromotionSlots = directPromotionSlots,
        playoffPromotionSlots = playoffPromotionSlots,
        relegationSlots = relegationSlots,
    )

    val PREMIER_LEAGUE: CompetitionDefinition = europeanLeague(
        id = 1,
        name = "Premier League",
        countryCode = "ENG",
        clubCount = 20,
        relegationSlots = 3,
    )

    val CHAMPIONSHIP: CompetitionDefinition = europeanLeague(
        id = 2,
        name = "Championship",
        countryCode = "ENG",
        clubCount = 24,
        directPromotionSlots = 2,
        playoffPromotionSlots = 1,
        // Sem rebaixamento no jogo: a divisão abaixo ainda não existe.
        relegationSlots = 0,
        playoffFormat = PlayoffFormat(
            rounds = listOf(
                PlayoffRound(
                    name = "Semifinal do playoff",
                    entrants = 4,
                    format = KnockoutFormat(legs = KnockoutLegs.TWO_LEGS),
                ),
                PlayoffRound(
                    name = "Final do playoff",
                    entrants = 2,
                    format = KnockoutFormat(legs = KnockoutLegs.SINGLE_MATCH),
                ),
            ),
            playoffSpots = 4,
        ),
    )

    val LA_LIGA: CompetitionDefinition = europeanLeague(
        id = 3, name = "La Liga", countryCode = "ESP", clubCount = 20,
    )

    val BUNDESLIGA: CompetitionDefinition = europeanLeague(
        id = 4, name = "Bundesliga", countryCode = "GER", clubCount = 18,
    )

    val SERIE_A: CompetitionDefinition = europeanLeague(
        id = 5, name = "Serie A", countryCode = "ITA", clubCount = 20,
    )

    val LIGUE_1: CompetitionDefinition = europeanLeague(
        id = 6, name = "Ligue 1", countryCode = "FRA", clubCount = 18,
    )

    val BRASILEIRAO: CompetitionDefinition = CompetitionDefinition(
        id = CompetitionId(7),
        name = "Brasileirão",
        countryCode = "BRA",
        kind = CompetitionKind.LEAGUE,
        expectedClubCount = 20,
        calendarWindow = CalendarWindow.JANUARY_TO_DECEMBER,
        leagueFormat = LeagueFormat(
            schedule = SchedulePattern.DoubleRoundRobin,
            tiebreakers = LeagueFormat.BRAZILIAN_TIEBREAKERS,
        ),
        // Sem rebaixamento no jogo até a Série B existir.
        relegationSlots = 0,
    )

    val MLS: CompetitionDefinition = CompetitionDefinition(
        id = CompetitionId(8),
        name = "MLS",
        countryCode = "USA",
        kind = CompetitionKind.DIVISIONAL_LEAGUE,
        expectedClubCount = 30,
        calendarWindow = CalendarWindow.JULY_TO_MAY_WINTER_BREAK,
        leagueFormat = LeagueFormat(
            schedule = SchedulePattern.DivisionWeighted(divisionRounds = 2, otherRounds = 1),
            tiebreakers = listOf(
                Tiebreaker.POINTS,
                Tiebreaker.WINS,
                Tiebreaker.GOAL_DIFFERENCE,
                Tiebreaker.GOALS_FOR,
                Tiebreaker.FAIR_PLAY,
            ),
        ),
        divisions = (1..5).map { index ->
            DivisionDefinition(name = "Divisão $index", clubCount = 6)
        },
        playoffFormat = PlayoffFormat(
            rounds = listOf(
                PlayoffRound(
                    name = "Primeira fase dos playoffs",
                    entrants = 16,
                    format = KnockoutFormat(
                        legs = KnockoutLegs.TWO_LEGS,
                        tiedResolution = TiedTieResolution.PENALTIES,
                        higherSeedHostsSecondLeg = true,
                    ),
                ),
                PlayoffRound(
                    name = "Quartas de final dos playoffs",
                    entrants = 8,
                    format = KnockoutFormat(
                        legs = KnockoutLegs.TWO_LEGS,
                        tiedResolution = TiedTieResolution.PENALTIES,
                        higherSeedHostsSecondLeg = true,
                    ),
                ),
                PlayoffRound(
                    name = "Semifinal dos playoffs",
                    entrants = 4,
                    format = KnockoutFormat(legs = KnockoutLegs.SINGLE_MATCH),
                ),
                PlayoffRound(
                    name = "Final dos playoffs",
                    entrants = 2,
                    format = KnockoutFormat(legs = KnockoutLegs.SINGLE_MATCH),
                ),
            ),
            playoffSpots = 16,
            divisionWinnersGuaranteedSpots = 5,
        ),
    )

    /** As 8 ligas jogáveis, na ordem dos IDs. */
    val LEAGUES: List<CompetitionDefinition> = listOf(
        PREMIER_LEAGUE, CHAMPIONSHIP, LA_LIGA, BUNDESLIGA,
        SERIE_A, LIGUE_1, BRASILEIRAO, MLS,
    )

    /**
     * Formato padrão de um Estadual: 6 clubes, turno único, 4 classificam,
     * semifinal e final em jogo único.
     */
    fun estadual(id: Long, name: String): CompetitionDefinition = CompetitionDefinition(
        id = CompetitionId(id),
        name = name,
        countryCode = "BRA",
        kind = CompetitionKind.STATE_CHAMPIONSHIP,
        expectedClubCount = 6,
        calendarWindow = CalendarWindow.EARLY_YEAR,
        leagueFormat = LeagueFormat(
            schedule = SchedulePattern.SingleRoundRobin,
            tiebreakers = LeagueFormat.BRAZILIAN_TIEBREAKERS,
        ),
        playoffFormat = PlayoffFormat(
            rounds = listOf(
                PlayoffRound(
                    name = "Semifinal do estadual",
                    entrants = 4,
                    format = KnockoutFormat(legs = KnockoutLegs.SINGLE_MATCH),
                ),
                PlayoffRound(
                    name = "Final do estadual",
                    entrants = 2,
                    format = KnockoutFormat(legs = KnockoutLegs.SINGLE_MATCH),
                ),
            ),
            playoffSpots = 4,
        ),
    )

    /** Os 8 Estaduais (nomes reais vêm do pacote de dados). */
    val ESTADUAIS: List<CompetitionDefinition> =
        (1..8).map { index -> estadual(id = 100L + index, name = "Estadual $index") }

    val ALL: List<CompetitionDefinition> = LEAGUES + ESTADUAIS

    fun byId(id: CompetitionId): CompetitionDefinition? = ALL.firstOrNull { it.id == id }
}
