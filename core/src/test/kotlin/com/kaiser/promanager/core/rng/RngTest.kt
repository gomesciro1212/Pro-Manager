package com.kaiser.promanager.core.rng

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RngTest {

    @Test
    fun `splitmix64 vetor conhecido seed zero`() {
        val mixer = SplitMix64(0L)
        assertEquals(0xE220A8397B1DCDAFUL.toLong(), mixer.nextLong())
        assertEquals(0x6E789E6AA1B965F4UL.toLong(), mixer.nextLong())
        assertEquals(0x6C45D188009454FUL.toLong(), mixer.nextLong())
    }

    @Test
    fun `mesma seed mesma sequencia`() {
        val a = DeterministicRng(42L).stream("match")
        val b = DeterministicRng(42L).stream("match")
        val sequenceA = List(100) { a.nextLong() }
        val sequenceB = List(100) { b.nextLong() }
        assertEquals(sequenceA, sequenceB)
    }

    @Test
    fun `seed diferente sequencia diferente`() {
        val a = DeterministicRng(42L).stream("match")
        val b = DeterministicRng(43L).stream("match")
        assertNotEquals(List(10) { a.nextLong() }, List(10) { b.nextLong() })
    }

    @Test
    fun `streams independentes nao se afetam`() {
        val rng = DeterministicRng(7L)
        // Consome muito do stream de partida antes de abrir o de mercado.
        val match = rng.stream("match")
        repeat(500) { match.nextLong() }
        val marketAfterMatch = List(20) { rng.stream("market").nextLong() }

        val fresh = DeterministicRng(7L)
        val marketFresh = List(20) { fresh.stream("market").nextLong() }

        assertEquals(marketFresh, marketAfterMatch)
    }

    @Test
    fun `streams com nomes diferentes tem sequencias diferentes`() {
        val rng = DeterministicRng(7L)
        val match = List(10) { rng.stream("match").nextLong() }
        val market = List(10) { rng.stream("market").nextLong() }
        assertNotEquals(match, market)
    }

    @Test
    fun `estado salvo e restaurado continua a mesma sequencia`() {
        val rng = DeterministicRng(99L)
        val match = rng.stream("match")
        repeat(37) { match.nextLong() }
        repeat(11) { rng.stream("youth").nextInt(100) }

        val snapshot = rng.snapshot()
        val expectedMatch = List(50) { match.nextLong() }
        val expectedYouth = List(50) { rng.stream("youth").nextInt(100) }

        val restored = DeterministicRng.fromSnapshot(snapshot)
        assertEquals(expectedMatch, List(50) { restored.stream("match").nextLong() })
        assertEquals(expectedYouth, List(50) { restored.stream("youth").nextInt(100) })
    }

    @Test
    fun `stream aberto depois do restore deriva igual ao original`() {
        val rng = DeterministicRng(123L)
        repeat(5) { rng.stream("match").nextLong() }
        val snapshot = rng.snapshot()

        val expected = List(20) { rng.stream("scout").nextLong() }
        val restored = DeterministicRng.fromSnapshot(snapshot)
        assertEquals(expected, List(20) { restored.stream("scout").nextLong() })
    }

    @Test
    fun `snapshot lista streams em ordem alfabetica`() {
        val rng = DeterministicRng(1L)
        rng.stream("youth")
        rng.stream("match")
        rng.stream("market")
        assertEquals(listOf("market", "match", "youth"), rng.openStreamNames())
        assertEquals(listOf("market", "match", "youth"), rng.snapshot().streams.keys.toList())
    }

    @Test
    fun `nextInt respeita o bound e cobre a faixa`() {
        val stream = DeterministicRng(2026L).stream("test")
        val counts = IntArray(6)
        repeat(60_000) {
            val value = stream.nextInt(6)
            assertTrue(value in 0..5)
            counts[value]++
        }
        // Distribuição grosseiramente uniforme (determinística nesta seed).
        for (count in counts) {
            assertTrue("count=$count", count in 8_000..12_000)
        }
        assertEquals(0, stream.nextInt(1))
    }

    @Test
    fun `nextIntInRange e nextDouble respeitam a faixa`() {
        val stream = DeterministicRng(5L).stream("test")
        repeat(1_000) {
            assertTrue(stream.nextIntInRange(10, 20) in 10..19)
            val d = stream.nextDouble()
            assertTrue(d >= 0.0 && d < 1.0)
            val ranged = stream.nextDoubleInRange(2.5, 3.5)
            assertTrue(ranged >= 2.5 && ranged < 3.5)
        }
    }

    @Test
    fun `nextChance nos extremos e deterministico`() {
        val stream = DeterministicRng(5L).stream("test")
        repeat(100) {
            assertEquals(false, stream.nextChance(0.0))
            assertEquals(true, stream.nextChance(1.0))
        }
    }

    @Test
    fun `shuffled e permutacao deterministica`() {
        val items = (1..20).toList()
        val a = DeterministicRng(8L).stream("draw").shuffled(items)
        val b = DeterministicRng(8L).stream("draw").shuffled(items)
        assertEquals(a, b)
        assertEquals(items, a.sorted())
        assertEquals((1..20).toList(), items) // original intacta
    }

    @Test
    fun `bound invalido e rejeitado`() {
        val stream = DeterministicRng(1L).stream("test")
        try {
            stream.nextInt(0)
            fail("nextInt(0) deveria lançar")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }

    @Test
    fun `snapshot com estado todo zero e rejeitado`() {
        try {
            RngStateSnapshot(seed = 1L, streams = mapOf("match" to listOf(0L, 0L, 0L, 0L)))
            fail("estado todo zero deveria lançar")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }
}
