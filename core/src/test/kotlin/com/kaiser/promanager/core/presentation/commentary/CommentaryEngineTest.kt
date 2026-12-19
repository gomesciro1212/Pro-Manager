package com.kaiser.promanager.core.presentation.commentary

import com.kaiser.promanager.core.presentation.match.PresentationFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Narração só de evento real, determinística e sem repetição curta. */
class CommentaryEngineTest {

    private fun info(names: Boolean = true): CommentaryMatchInfo {
        val input = PresentationFixtures.matchInput()
        return CommentaryMatchInfo(
            homeClubName = PresentationFixtures.HOME_CLUB_NAME,
            awayClubName = PresentationFixtures.AWAY_CLUB_NAME,
            playerNames = if (names) PresentationFixtures.playerNames(input) else emptyMap(),
            homePresetId = input.home.preset.id,
            awayPresetId = input.away.preset.id,
        )
    }

    @Test
    fun `narracao e deterministica`() {
        val events = PresentationFixtures.richEvents()
        assertEquals(
            CommentaryEngine.generate(info(), events),
            CommentaryEngine.generate(info(), events),
        )
    }

    @Test
    fun `toda frase nasce de um evento real e sem marcador pendente`() {
        val events = PresentationFixtures.richEvents()
        val lines = CommentaryEngine.generate(info(), events)
        assertTrue(lines.isNotEmpty())
        for (line in lines) {
            assertTrue(line.eventIndex in events.indices)
            assertEquals(events[line.eventIndex].minute, line.minute)
            assertTrue(line.text.isNotBlank())
            assertTrue("marcador pendente: ${line.text}", '{' !in line.text && '}' !in line.text)
        }
        assertEquals(lines.map { it.eventIndex }.sorted(), lines.map { it.eventIndex })
    }

    @Test
    fun `abertura intervalo e fim sao narrados`() {
        val lines = CommentaryEngine.generate(info(), PresentationFixtures.richEvents())
        assertEquals(CommentaryKind.OPENING, lines.first().kind)
        assertTrue(lines.any { it.kind == CommentaryKind.HALF_TIME })
        assertEquals(CommentaryKind.FULL_TIME, lines.last().kind)
        assertTrue(lines.first().text.contains(PresentationFixtures.HOME_CLUB_NAME))
    }

    @Test
    fun `gol cita o autor registrado no evento`() {
        val lines = CommentaryEngine.generate(info(), PresentationFixtures.richEvents())
        val firstGoal = lines.first { it.eventIndex == 1 }
        assertEquals(CommentaryKind.GOAL, firstGoal.kind)
        assertTrue(firstGoal.text.contains("Gabriel Santos"))
    }

    @Test
    fun `decisoes e incidentes sao narrados`() {
        val lines = CommentaryEngine.generate(info(), PresentationFixtures.richEvents())
        val kinds = lines.map { it.kind }.toSet()
        assertTrue(CommentaryKind.SUBSTITUTION in kinds)
        assertTrue(CommentaryKind.PRESET_CHANGE in kinds)
        assertTrue(CommentaryKind.INJURY in kinds)
        assertTrue(CommentaryKind.RED_CARD in kinds)
        assertTrue(CommentaryKind.YELLOW_CARD in kinds)
    }

    @Test
    fun `nenhum modelo repete dentro da janela anti repeticao`() {
        val lines = CommentaryEngine.generate(info(), PresentationFixtures.richEvents())
        val window = CommentaryEngine.ANTI_REPETITION_WINDOW
        for (start in lines.indices) {
            val slice = lines.subList(start, minOf(lines.size, start + window))
            assertEquals(
                "repetição a partir de $start",
                slice.size,
                slice.map { it.templateId }.toSet().size,
            )
        }
    }

    @Test
    fun `sem nomes nao inventa frase de jogador`() {
        val lines = CommentaryEngine.generate(info(names = false), PresentationFixtures.richEvents())
        assertTrue(lines.none { it.kind == CommentaryKind.GOAL })
        assertTrue(lines.none { it.text.contains("Gabriel Santos") })
    }

    @Test
    fun `lista vazia e prefixo nao geram fato novo`() {
        assertTrue(CommentaryEngine.generate(info(), emptyList()).isEmpty())
        val events = PresentationFixtures.richEvents()
        val prefix = CommentaryEngine.linesUpTo(info(), events, 1)
        assertTrue(prefix.all { it.eventIndex <= 1 })
        assertEquals(
            prefix.last(),
            CommentaryEngine.lineForEvent(info(), events, 1),
        )
    }

    @Test
    fun `penaltis narram so o agregado registrado`() {
        val lines = CommentaryEngine.generate(info(), PresentationFixtures.shootoutEvents())
        val shootout = lines.single { it.kind == CommentaryKind.SHOOTOUT }
        assertTrue(shootout.text.contains("4"))
        assertTrue(shootout.text.contains("3"))
    }

    @Test
    fun `catalogo usa apenas marcadores permitidos e ids unicos`() {
        val templates = CommentaryCatalog.templates
        assertEquals(templates.size, templates.map { it.id }.toSet().size)
        val placeholder = Regex("\\{(\\w+)}")
        for (template in templates) {
            for (match in placeholder.findAll(template.pattern)) {
                assertTrue(
                    "${template.id}: ${match.groupValues[1]}",
                    match.groupValues[1] in CommentaryCatalog.ALLOWED_PLACEHOLDERS,
                )
            }
        }
        for (kind in CommentaryKind.values()) {
            assertTrue("sem frase para $kind", templates.any { it.kind == kind })
        }
    }
}
