package com.kaiser.promanager.core.competition

/**
 * Datas das rodadas de cada competição, derivadas da janela declarativa
 * ([CalendarWindow]) e do ano da temporada.
 *
 * Semântica de `seasonYear`:
 * - Europa e MLS: ano em que a temporada termina (2027 = 2026/27).
 * - Brasileirão e Estaduais: ano civil da temporada (2027 = jan-dez/2027).
 *
 * Regras do documento-mestre refletidas aqui:
 * - Europa ago-mai; Brasileirão jan-dez; Estaduais no início do ano.
 * - MLS jul-mai com pausa de inverno: nenhum jogo em janeiro, rodadas de
 *   divisão uma por mês de julho a novembro e as cinco últimas rodadas da
 *   temporada regular só com jogos de divisão.
 */
object CalendarPlanner {

    /** Data de abertura da janela da competição na temporada [seasonYear]. */
    fun windowStart(definition: CompetitionDefinition, seasonYear: Int): GameDate =
        when (definition.calendarWindow) {
            CalendarWindow.AUGUST_TO_MAY -> GameDate(seasonYear - 1, 8, 1)
            CalendarWindow.JULY_TO_MAY_WINTER_BREAK -> GameDate(seasonYear - 1, 7, 1)
            CalendarWindow.JANUARY_TO_DECEMBER -> GameDate(seasonYear, 1, 1)
            CalendarWindow.EARLY_YEAR -> GameDate(seasonYear, 1, 1)
        }

    /**
     * Datas das [roundCount] rodadas da fase de pontos corridos, em ordem
     * cronológica, uma data por rodada (todos os jogos da rodada no mesmo
     * dia nesta fundação; espalhar por fim de semana é refinamento de
     * calendário, não muda a progressão).
     */
    fun leagueRoundDates(
        definition: CompetitionDefinition,
        seasonYear: Int,
        roundCount: Int,
    ): List<GameDate> {
        require(roundCount >= 1) { "CalendarPlanner: roundCount < 1" }
        return when (definition.calendarWindow) {
            CalendarWindow.AUGUST_TO_MAY -> distribute(
                start = GameDate.firstWeekdayOnOrAfter(GameDate(seasonYear - 1, 8, 8), 6),
                end = GameDate.lastWeekdayOnOrBefore(GameDate(seasonYear, 5, 15), 6),
                count = roundCount,
            )

            CalendarWindow.JANUARY_TO_DECEMBER -> distribute(
                start = GameDate.firstWeekdayOnOrAfter(GameDate(seasonYear, 2, 1), 0),
                end = GameDate.lastWeekdayOnOrBefore(GameDate(seasonYear, 12, 13), 0),
                count = roundCount,
            )

            CalendarWindow.EARLY_YEAR -> {
                // Estaduais: quartas-feiras semanais a partir de meados de
                // janeiro, antes de o Brasileirão engrenar.
                val first = GameDate.firstWeekdayOnOrAfter(GameDate(seasonYear, 1, 14), 3)
                (0 until roundCount).map { first.plusDays(it * 7) }
            }

            CalendarWindow.JULY_TO_MAY_WINTER_BREAK -> {
                require(roundCount == MLS_REGULAR_ROUNDS) {
                    "CalendarPlanner: MLS tem $MLS_REGULAR_ROUNDS rodadas, veio $roundCount"
                }
                mlsRoundDates(seasonYear)
            }
        }
    }

    /**
     * Datas de cada fase de playoff, na ordem de [PlayoffFormat.rounds];
     * cada fase tem 1 data (jogo único) ou 2 (ida e volta).
     */
    fun playoffRoundDates(
        definition: CompetitionDefinition,
        seasonYear: Int,
        leagueEndDate: GameDate,
    ): List<List<GameDate>> {
        val playoff = definition.playoffFormat ?: return emptyList()
        if (definition.calendarWindow == CalendarWindow.JULY_TO_MAY_WINTER_BREAK) {
            return mlsPlayoffDates(seasonYear, playoff)
        }
        val result = mutableListOf<List<GameDate>>()
        var cursor = leagueEndDate
        for (round in playoff.rounds) {
            when (round.format.legs) {
                KnockoutLegs.SINGLE_MATCH -> {
                    cursor = cursor.plusDays(7)
                    result += listOf(cursor)
                }

                KnockoutLegs.TWO_LEGS -> {
                    val firstLeg = cursor.plusDays(4)
                    val secondLeg = cursor.plusDays(7)
                    result += listOf(firstLeg, secondLeg)
                    cursor = secondLeg
                }
            }
        }
        return result
    }

    const val MLS_REGULAR_ROUNDS: Int = 34

    /**
     * As 34 datas da temporada regular da MLS: sábados semanais de fins de
     * julho a meados de dezembro (22 rodadas), pausa de inverno sem nenhum
     * jogo em janeiro, retomada no primeiro sábado de fevereiro e mais 12
     * sábados até fins de abril. As cinco últimas datas são rodadas de
     * divisão; entre as 22 primeiras, a última data de cada mês de julho a
     * novembro também é rodada de divisão (ver [mlsDivisionRoundIndexes]).
     */
    fun mlsRoundDates(seasonYear: Int): List<GameDate> {
        val firstSaturday = GameDate.lastWeekdayOnOrBefore(GameDate(seasonYear - 1, 7, 25), 6)
        val beforeBreak = (0 until 22).map { firstSaturday.plusDays(it * 7) }
        val resumeSaturday = GameDate.firstWeekdayOnOrAfter(GameDate(seasonYear, 2, 1), 6)
        val afterBreak = (0 until 12).map { resumeSaturday.plusDays(it * 7) }
        val dates = beforeBreak + afterBreak
        require(dates.size == MLS_REGULAR_ROUNDS)
        require(dates.none { it.month == 1 }) { "MLS: jogo em janeiro" }
        require(dates.zipWithNext().all { (a, b) -> a < b }) { "MLS: datas fora de ordem" }
        return dates
    }

    /**
     * Índices 0-based das 10 rodadas de divisão dentro das 34: a última
     * rodada de cada mês de julho a novembro, mais as cinco últimas da
     * temporada regular.
     */
    fun mlsDivisionRoundIndexes(seasonYear: Int): Set<Int> {
        val dates = mlsRoundDates(seasonYear)
        val indexes = sortedSetOf<Int>()
        for (month in 7..11) {
            val lastIndexInMonth = dates.indices.lastOrNull { dates[it].month == month }
            require(lastIndexInMonth != null) { "MLS: sem rodada no mês $month" }
            indexes += lastIndexInMonth
        }
        indexes += (MLS_REGULAR_ROUNDS - 5 until MLS_REGULAR_ROUNDS).toList()
        require(indexes.size == 10) { "MLS: esperadas 10 rodadas de divisão, veio ${indexes.size}" }
        return indexes
    }

    private fun mlsPlayoffDates(
        seasonYear: Int,
        playoff: PlayoffFormat,
    ): List<List<GameDate>> {
        // Playoffs em maio: fases de ida/volta sábado-quarta, semifinal e
        // final em sábados seguintes.
        var saturday = GameDate.firstWeekdayOnOrAfter(GameDate(seasonYear, 5, 1), 6)
        val result = mutableListOf<List<GameDate>>()
        for (round in playoff.rounds) {
            when (round.format.legs) {
                KnockoutLegs.SINGLE_MATCH -> {
                    result += listOf(saturday)
                    saturday = saturday.plusDays(7)
                }

                KnockoutLegs.TWO_LEGS -> {
                    result += listOf(saturday, saturday.plusDays(4))
                    saturday = saturday.plusDays(7)
                }
            }
        }
        return result
    }

    /** [count] datas igualmente espaçadas entre [start] e [end], inclusive. */
    private fun distribute(start: GameDate, end: GameDate, count: Int): List<GameDate> {
        require(end >= start) { "CalendarPlanner: fim antes do início" }
        if (count == 1) return listOf(start)
        val span = start.daysUntil(end)
        require(span >= (count - 1) * 3L) {
            "CalendarPlanner: janela curta demais para $count rodadas"
        }
        return (0 until count).map { index ->
            val offset = (span * index + (count - 1) / 2) / (count - 1)
            start.plusDays(offset.toInt())
        }
    }
}
