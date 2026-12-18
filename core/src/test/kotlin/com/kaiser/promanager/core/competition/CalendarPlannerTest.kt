package com.kaiser.promanager.core.competition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarPlannerTest {

    @Test
    fun `game date bissexto semana e ida e volta`() {
        assertEquals(GameDate(2028, 2, 29), GameDate(2028, 2, 28).plusDays(1))
        assertEquals(GameDate(2027, 3, 1), GameDate(2027, 2, 28).plusDays(1))
        assertEquals(GameDate(2027, 1, 1), GameDate(2026, 12, 31).plusDays(1))
        // 2026-07-25 é sábado; 2027-01-01 é sexta.
        assertTrue(GameDate(2026, 7, 25).isSaturday)
        assertEquals(5, GameDate(2027, 1, 1).dayOfWeek)
        for (date in listOf(
            GameDate(2026, 7, 1),
            GameDate(2028, 2, 29),
            GameDate(2030, 12, 31),
            GameDate(2027, 5, 15),
        )) {
            assertEquals(date, GameDate.fromEpochDay(date.epochDay))
            assertEquals(date, date.plusDays(365).plusDays(-365))
        }
        assertEquals(366L, GameDate(2028, 1, 1).daysUntil(GameDate(2029, 1, 1)))
        assertEquals(365L, GameDate(2027, 1, 1).daysUntil(GameDate(2028, 1, 1)))
    }

    @Test
    fun `europa agosto a maio com rodadas crescentes`() {
        for (definition in CompetitionDefinitions.LEAGUES) {
            if (definition.calendarWindow != CalendarWindow.AUGUST_TO_MAY) continue
            val rounds = definition.leagueMatchesPerClub()
            val dates = CalendarPlanner.leagueRoundDates(definition, 2027, rounds)
            assertEquals(rounds, dates.size)
            assertTrue(dates.zipWithNext().all { (a, b) -> a < b })
            assertTrue(dates.first() >= GameDate(2026, 8, 1))
            assertTrue(dates.last() <= GameDate(2027, 5, 15))
            assertTrue(dates.none { it.month in 6..7 })
        }
    }

    @Test
    fun `brasileirao janeiro a dezembro e estaduais no inicio do ano`() {
        val brasileirao = CalendarPlanner.leagueRoundDates(
            CompetitionDefinitions.BRASILEIRAO,
            seasonYear = 2027,
            roundCount = 38,
        )
        assertEquals(38, brasileirao.size)
        assertTrue(brasileirao.all { it.year == 2027 })
        assertTrue(brasileirao.zipWithNext().all { (a, b) -> a < b })

        for (estadual in CompetitionDefinitions.ESTADUAIS) {
            val dates = CalendarPlanner.leagueRoundDates(estadual, 2027, 5)
            assertEquals(5, dates.size)
            assertTrue(dates.all { it.year == 2027 && it.month in 1..3 && it.isWednesday })
            val playoffs = CalendarPlanner.playoffRoundDates(estadual, 2027, dates.last())
            assertEquals(2, playoffs.size)
            assertTrue(playoffs.flatten().all { it > dates.last() && it.month <= 4 })
        }
    }

    @Test
    fun `mls julho a maio sem janeiro e playoffs em maio`() {
        for (seasonYear in 2027..2032) {
            val dates = CalendarPlanner.mlsRoundDates(seasonYear)
            assertEquals(34, dates.size)
            assertTrue(dates.zipWithNext().all { (a, b) -> a < b })
            assertTrue(dates.none { it.month == 1 || it.month == 6 })
            assertEquals(seasonYear - 1, dates.first().year)
            assertEquals(7, dates.first().month)
            assertEquals(seasonYear, dates.last().year)
            assertEquals(4, dates.last().month)

            val playoffs = CalendarPlanner.playoffRoundDates(
                CompetitionDefinitions.MLS,
                seasonYear,
                dates.last(),
            )
            assertEquals(listOf(2, 2, 1, 1), playoffs.map { it.size })
            assertTrue(playoffs.flatten().all { it.month == 5 && it.year == seasonYear })
            assertTrue(playoffs.flatten().zipWithNext().all { (a, b) -> a < b })
        }
    }

    @Test
    fun `playoff do championship depois do fim da liga`() {
        val leagueDates = CalendarPlanner.leagueRoundDates(
            CompetitionDefinitions.CHAMPIONSHIP,
            seasonYear = 2027,
            roundCount = 46,
        )
        val playoffs = CalendarPlanner.playoffRoundDates(
            CompetitionDefinitions.CHAMPIONSHIP,
            seasonYear = 2027,
            leagueEndDate = leagueDates.last(),
        )
        assertEquals(listOf(2, 1), playoffs.map { it.size })
        assertTrue(playoffs.flatten().all { it > leagueDates.last() })
        assertTrue(playoffs.flatten().last() <= GameDate(2027, 6, 5))
    }
}
