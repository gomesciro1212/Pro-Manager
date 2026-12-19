package com.kaiser.promanager.core.competition

/**
 * Data de calendário do jogo, sem depender de `java.time` (o núcleo é
 * Kotlin puro e precisa rodar igual em JVM, Android e testes).
 *
 * Conversão civil <-> dias desde a época pelo algoritmo de Howard Hinnant
 * (days_from_civil / civil_from_days), exato para anos bissextos e
 * determinístico. Dia da semana: 0 = domingo .. 6 = sábado
 * (1970-01-01 foi quinta-feira, daí o deslocamento +4).
 */
data class GameDate(
    val year: Int,
    val month: Int,
    val day: Int,
) : Comparable<GameDate> {

    init {
        require(year in 1900..2200) { "GameDate.year fora de 1900..2200: $year" }
        require(month in 1..12) { "GameDate.month fora de 1..12: $month" }
        require(day in 1..daysInMonth(year, month)) {
            "GameDate.day inválido: $year-$month-$day"
        }
    }

    /** Dias desde 1970-01-01 (negativo antes). */
    val epochDay: Long get() = daysFromCivil(year, month, day)

    /** 0 = domingo, 1 = segunda, ..., 6 = sábado. */
    val dayOfWeek: Int get() = Math.floorMod(epochDay + 4L, 7L).toInt()

    val isSaturday: Boolean get() = dayOfWeek == 6
    val isSunday: Boolean get() = dayOfWeek == 0
    val isWednesday: Boolean get() = dayOfWeek == 3

    fun plusDays(days: Int): GameDate = fromEpochDay(epochDay + days.toLong())

    /** Dias de [this] até [other] (negativo se [other] é antes). */
    fun daysUntil(other: GameDate): Long = other.epochDay - epochDay

    override fun compareTo(other: GameDate): Int = epochDay.compareTo(other.epochDay)

    override fun toString(): String =
        year.toString().padStart(4, '0') + "-" +
            month.toString().padStart(2, '0') + "-" +
            day.toString().padStart(2, '0')

    companion object {
        fun isLeapYear(year: Int): Boolean =
            (year % 4 == 0 && year % 100 != 0) || year % 400 == 0

        fun daysInMonth(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeapYear(year)) 29 else 28
            else -> throw IllegalArgumentException("mês fora de 1..12: $month")
        }

        fun fromEpochDay(epochDay: Long): GameDate {
            // civil_from_days (Hinnant), com era de 400 anos.
            val z = epochDay + 719_468L
            val era = Math.floorDiv(z, 146_097L)
            val doe = z - era * 146_097L // [0, 146096]
            val yoe = (doe - doe / 1_460L + doe / 36_524L - doe / 146_096L) / 365L // [0, 399]
            val y = yoe + era * 400L
            val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L) // [0, 365]
            val mp = (5L * doy + 2L) / 153L // [0, 11]
            val d = doy - (153L * mp + 2L) / 5L + 1L // [1, 31]
            val m = if (mp < 10L) mp + 3L else mp - 9L // [1, 12]
            val year = if (m <= 2L) y + 1L else y
            return GameDate(year.toInt(), m.toInt(), d.toInt())
        }

        /** Primeiro dia da semana [dayOfWeek] (0=domingo) em ou após [date]. */
        fun firstWeekdayOnOrAfter(date: GameDate, dayOfWeek: Int): GameDate {
            require(dayOfWeek in 0..6) { "dayOfWeek fora de 0..6: $dayOfWeek" }
            val delta = Math.floorMod(dayOfWeek - date.dayOfWeek, 7)
            return date.plusDays(delta)
        }

        /** Último dia da semana [dayOfWeek] (0=domingo) em ou antes de [date]. */
        fun lastWeekdayOnOrBefore(date: GameDate, dayOfWeek: Int): GameDate {
            require(dayOfWeek in 0..6) { "dayOfWeek fora de 0..6: $dayOfWeek" }
            val delta = Math.floorMod(date.dayOfWeek - dayOfWeek, 7)
            return date.plusDays(-delta)
        }

        private fun daysFromCivil(yearIn: Int, month: Int, day: Int): Long {
            val year = if (month <= 2) yearIn - 1 else yearIn
            val era = Math.floorDiv(year, 400)
            val yoe = year - era * 400 // [0, 399]
            val mp = if (month > 2) month - 3 else month + 9 // [0, 11]
            val doy = (153 * mp + 2) / 5 + day - 1 // [0, 365]
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era.toLong() * 146_097L + doe.toLong() - 719_468L
        }
    }
}
