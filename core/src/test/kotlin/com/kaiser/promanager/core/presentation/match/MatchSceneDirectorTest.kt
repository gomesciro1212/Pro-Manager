package com.kaiser.promanager.core.presentation.match

import com.kaiser.promanager.core.match.MatchEvent
import com.kaiser.promanager.core.model.PlayerId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Cena 2D determinística, contínua e sincronizada com os eventos. */
class MatchSceneDirectorTest {

    private fun director(events: List<MatchEvent> = PresentationFixtures.richEvents()) =
        MatchSceneDirector(
            MatchPresentationInput(PresentationFixtures.matchInput(), events),
        )

    @Test
    fun `mesma entrada gera exatamente a mesma cena`() {
        val a = director()
        val b = director()
        for (time in listOf(0.0, 11.95, 12.1, 44.9, 63.0, 76.2, 89.5)) {
            assertEquals(a.sceneAt(time), b.sceneAt(time))
        }
    }

    @Test
    fun `cena sempre tem 22 agentes e bola dentro do campo`() {
        val director = director()
        var time = 0.0
        while (time <= director.durationMinute) {
            val scene = director.sceneAt(time)
            assertEquals(22, scene.agents.size)
            assertEquals((0..21).toList(), scene.agents.map { it.slotIndex })
            for (agent in scene.agents) {
                assertTrue(agent.position.x in 0.0..1.0)
                assertTrue(agent.position.y in 0.0..1.0)
            }
            assertTrue(scene.ball.position.x in 0.0..1.0)
            assertTrue(scene.ball.position.y in 0.0..1.0)
            assertTrue(scene.ball.height in 0.0..1.0)
            time += 0.37
        }
    }

    @Test
    fun `salto para o gol mostra placar do evento sem adiantar o proximo`() {
        val director = director()
        val goalIndex = 1
        val before = director.sceneAt(director.markers[goalIndex].startMinute)
        assertEquals(0, before.homeGoals)
        val atGoal = director.sceneAt(director.seekTimeForEvent(goalIndex))
        assertEquals(1, atGoal.homeGoals)
        assertEquals(0, atGoal.awayGoals)
        assertEquals(12, atGoal.clockMinute)
    }

    @Test
    fun `movimento e continuo sem teleporte entre quadros proximos`() {
        val director = director()
        var previous = director.sceneAt(0.0)
        var time = 0.02
        while (time <= director.durationMinute) {
            val scene = director.sceneAt(time)
            for (slot in 0..21) {
                val dx = abs(scene.agents[slot].position.x - previous.agents[slot].position.x)
                val dy = abs(scene.agents[slot].position.y - previous.agents[slot].position.y)
                assertTrue("salto no slot $slot em $time", dx < 0.08 && dy < 0.08)
            }
            previous = scene
            time += 0.02
        }
    }

    @Test
    fun `substituicao e expulsao aparecem na vaga certa apos culminar`() {
        val director = director()
        val afterSub = director.sceneAt(director.seekTimeForEvent(7))
        assertTrue(afterSub.agents.any { it.playerId == PlayerId(115L) })
        assertTrue(afterSub.agents.none { it.playerId == PlayerId(106L) })
        val afterRed = director.sceneAt(director.seekTimeForEvent(12))
        val sentOff = afterRed.agents.single { it.playerId == PlayerId(103L) }
        assertEquals(AgentStatus.SENT_OFF, sentOff.status)
        assertEquals(21, afterRed.agents.count { it.isOnPitch })
    }

    @Test
    fun `intervalo e fim refletem periodo e placar dos eventos`() {
        val director = director()
        val half = director.sceneAt(director.seekTimeForEvent(5))
        assertEquals(MatchPeriod.HALF_TIME, half.period)
        assertEquals(1, half.homeGoals)
        val full = director.sceneAt(director.durationMinute)
        assertEquals(MatchPeriod.FULL_TIME, full.period)
        assertEquals(2, full.homeGoals)
        assertEquals(1, full.awayGoals)
    }

    @Test
    fun `disputa de penaltis mostra placar agregado sem inventar cobrancas`() {
        val director = director(PresentationFixtures.shootoutEvents())
        val scene = director.sceneAt(director.durationMinute)
        assertEquals(4, scene.homeShootoutGoals)
        assertEquals(3, scene.awayShootoutGoals)
        assertEquals(1, scene.homeGoals)
        assertEquals(1, scene.awayGoals)
    }

    @Test
    fun `buffer de desenho concorda com a cena imutavel`() {
        val director = director()
        val buffer = SceneBuffer()
        director.fillBuffer(52.1, buffer)
        val scene = director.sceneAt(52.1)
        assertEquals(scene.homeGoals, buffer.homeGoals)
        assertEquals(scene.awayGoals, buffer.awayGoals)
        assertEquals(scene.phase, buffer.phase)
        for (slot in 0..21) {
            assertEquals(scene.agents[slot].position.x, buffer.agentX[slot].toDouble(), 0.001)
            assertEquals(scene.agents[slot].position.y, buffer.agentY[slot].toDouble(), 0.001)
        }
    }

    @Test
    fun `relogio respeita velocidade pausa e salto para evento`() {
        val director = director()
        val clock = director.createPlaybackClock()
        clock.advance(10.0)
        assertEquals(0.0, clock.timeMinute, 0.0)
        clock.play()
        clock.advance(10.0)
        assertEquals(5.0, clock.timeMinute, 0.0)
        clock.speed = PlaybackSpeed.TURBO
        clock.advance(1.0)
        assertEquals(9.0, clock.timeMinute, 0.0)
        clock.pause()
        clock.advance(10.0)
        assertEquals(9.0, clock.timeMinute, 0.0)
        clock.seekToEvent(1)
        assertEquals(director.seekTimeForEvent(1), clock.timeMinute, 0.0)
        assertEquals(1, director.sceneAt(clock.timeMinute).homeGoals)
    }

    @Test
    fun `marcadores cobrem todos os eventos em ordem`() {
        val events = PresentationFixtures.richEvents()
        val director = director(events)
        assertEquals(events.size, director.markers.size)
        assertEquals(events.indices.toList(), director.markers.map { it.eventIndex })
        assertTrue(director.markers.zipWithNext().all { (a, b) ->
            a.culminationMinute <= b.culminationMinute
        })
        assertEquals(EventMarkerKind.GOAL, director.markers[1].kind)
        assertEquals(EventMarkerKind.RED_CARD, director.markers[12].kind)
    }
}
