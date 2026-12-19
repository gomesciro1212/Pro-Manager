package com.kaiser.promanager.core.competition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompetitionDefinitionsTest {

    @Test
    fun `oito ligas e oito estaduais com ids unicos`() {
        assertEquals(8, CompetitionDefinitions.LEAGUES.size)
        assertEquals(8, CompetitionDefinitions.ESTADUAIS.size)
        val ids = CompetitionDefinitions.ALL.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }

    @Test
    fun `tamanhos e jogos por clube das ligas`() {
        assertEquals(20, CompetitionDefinitions.PREMIER_LEAGUE.expectedClubCount)
        assertEquals(38, CompetitionDefinitions.PREMIER_LEAGUE.leagueMatchesPerClub())
        assertEquals(24, CompetitionDefinitions.CHAMPIONSHIP.expectedClubCount)
        assertEquals(46, CompetitionDefinitions.CHAMPIONSHIP.leagueMatchesPerClub())
        assertEquals(20, CompetitionDefinitions.LA_LIGA.expectedClubCount)
        assertEquals(18, CompetitionDefinitions.BUNDESLIGA.expectedClubCount)
        assertEquals(34, CompetitionDefinitions.BUNDESLIGA.leagueMatchesPerClub())
        assertEquals(20, CompetitionDefinitions.SERIE_A.expectedClubCount)
        assertEquals(18, CompetitionDefinitions.LIGUE_1.expectedClubCount)
        assertEquals(20, CompetitionDefinitions.BRASILEIRAO.expectedClubCount)
        assertEquals(38, CompetitionDefinitions.BRASILEIRAO.leagueMatchesPerClub())
        assertEquals(
            CalendarWindow.JANUARY_TO_DECEMBER,
            CompetitionDefinitions.BRASILEIRAO.calendarWindow,
        )
    }

    @Test
    fun `acesso e rebaixamento so entre premier league e championship`() {
        assertEquals(3, CompetitionDefinitions.PREMIER_LEAGUE.relegationSlots)
        assertEquals(2, CompetitionDefinitions.CHAMPIONSHIP.directPromotionSlots)
        assertEquals(1, CompetitionDefinitions.CHAMPIONSHIP.playoffPromotionSlots)
        for (league in CompetitionDefinitions.LEAGUES) {
            if (league != CompetitionDefinitions.PREMIER_LEAGUE) {
                assertEquals("${league.name} sem rebaixamento", 0, league.relegationSlots)
            }
            if (league != CompetitionDefinitions.CHAMPIONSHIP) {
                assertEquals("${league.name} sem acesso direto", 0, league.directPromotionSlots)
                assertEquals("${league.name} sem acesso via playoff", 0, league.playoffPromotionSlots)
            }
        }
    }

    @Test
    fun `playoff do championship semifinal ida e volta final jogo unico`() {
        val playoff = CompetitionDefinitions.CHAMPIONSHIP.playoffFormat!!
        assertEquals(4, playoff.playoffSpots)
        assertEquals(2, playoff.rounds.size)
        assertEquals(KnockoutLegs.TWO_LEGS, playoff.rounds[0].format.legs)
        assertEquals(KnockoutLegs.SINGLE_MATCH, playoff.rounds[1].format.legs)
    }

    @Test
    fun `mls novo formato cinco divisoes de seis tabela unica 34 jogos`() {
        val mls = CompetitionDefinitions.MLS
        assertEquals(30, mls.expectedClubCount)
        assertEquals(5, mls.divisions.size)
        assertTrue(mls.divisions.all { it.clubCount == 6 })
        assertEquals(30, mls.divisions.sumOf { it.clubCount })
        // 10 de divisão (ida/volta) + 24 contra o resto = 34.
        assertEquals(34, mls.leagueMatchesPerClub())
        assertEquals(CalendarWindow.JULY_TO_MAY_WINTER_BREAK, mls.calendarWindow)
        assertEquals(0, mls.relegationSlots)
    }

    @Test
    fun `mls playoffs de 16 com vencedores de divisao garantidos`() {
        val playoff = CompetitionDefinitions.MLS.playoffFormat!!
        assertEquals(16, playoff.playoffSpots)
        assertEquals(5, playoff.divisionWinnersGuaranteedSpots)
        assertEquals(listOf(16, 8, 4, 2), playoff.rounds.map { it.entrants })
        // Primeiras fases ida/volta; semifinal e final em jogo único.
        assertEquals(KnockoutLegs.TWO_LEGS, playoff.rounds[0].format.legs)
        assertEquals(KnockoutLegs.TWO_LEGS, playoff.rounds[1].format.legs)
        assertEquals(KnockoutLegs.SINGLE_MATCH, playoff.rounds[2].format.legs)
        assertEquals(KnockoutLegs.SINGLE_MATCH, playoff.rounds[3].format.legs)
        // Fechamentos até a regra oficial: pênaltis diretos e melhor seed
        // decidindo a volta em casa.
        for (round in playoff.rounds.take(2)) {
            assertEquals(TiedTieResolution.PENALTIES, round.format.tiedResolution)
            assertTrue(round.format.higherSeedHostsSecondLeg)
        }
    }

    @Test
    fun `estaduais seis clubes semifinal e final em jogo unico`() {
        for (estadual in CompetitionDefinitions.ESTADUAIS) {
            assertEquals(6, estadual.expectedClubCount)
            assertEquals(5, estadual.leagueMatchesPerClub())
            assertEquals(CalendarWindow.EARLY_YEAR, estadual.calendarWindow)
            val playoff = estadual.playoffFormat!!
            assertEquals(4, playoff.playoffSpots)
            assertTrue(playoff.rounds.all { it.format.legs == KnockoutLegs.SINGLE_MATCH })
        }
    }

    @Test
    fun `busca por id`() {
        assertEquals(
            CompetitionDefinitions.MLS,
            CompetitionDefinitions.byId(CompetitionDefinitions.MLS.id),
        )
        assertNull(
            CompetitionDefinitions.byId(
                com.kaiser.promanager.core.model.CompetitionId(999L),
            ),
        )
    }
}
