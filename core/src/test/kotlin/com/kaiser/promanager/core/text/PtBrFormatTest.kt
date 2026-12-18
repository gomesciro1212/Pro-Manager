package com.kaiser.promanager.core.text

import com.kaiser.promanager.core.competition.GameDate
import org.junit.Assert.assertEquals
import org.junit.Test

class PtBrFormatTest {

    @Test
    fun `moeda e inteiro usam milhar com ponto`() {
        assertEquals("€ 12.500.000", PtBrFormat.eur(12_500_000L))
        assertEquals("-€ 900.000", PtBrFormat.eur(-900_000L))
        assertEquals("€ 0", PtBrFormat.eur(0L))
        assertEquals("1.234.567", PtBrFormat.integer(1_234_567L))
        assertEquals("-42", PtBrFormat.integer(-42L))
    }

    @Test
    fun `milhoes e decimais usam virgula`() {
        assertEquals("€ 12,3 mi", PtBrFormat.eurMillions(12_300_000.0))
        assertEquals("€ 0,3 mi", PtBrFormat.eurMillions(250_000.0))
        assertEquals("2,65", PtBrFormat.decimal2(2.654))
        assertEquals("3", PtBrFormat.decimal2(3.0))
        assertEquals("65,4%", PtBrFormat.percentPermille(654))
        assertEquals("0,0", PtBrFormat.decimal1(-0.04))
    }

    @Test
    fun `data e plural em portugues`() {
        assertEquals("31/12/2026", PtBrFormat.date(GameDate(2026, 12, 31)))
        assertEquals("03/08/2026", PtBrFormat.date(GameDate(2026, 8, 3)))
        assertEquals(
            "1 temporada",
            PtBrFormat.plural(1, "temporada", "temporadas"),
        )
        assertEquals(
            "3 temporadas",
            PtBrFormat.plural(3, "temporada", "temporadas"),
        )
    }
}
