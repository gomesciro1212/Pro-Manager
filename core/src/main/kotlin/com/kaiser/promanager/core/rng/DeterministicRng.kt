package com.kaiser.promanager.core.rng

/**
 * RNG próprio, versionado e serializável — a única fonte de aleatoriedade
 * persistida do jogo.
 *
 * PROIBIDO usar `kotlin.random.Random(seed)` para qualquer determinismo que
 * precise sobreviver a save/versão: a sequência dele não é contrato entre
 * versões do Kotlin. Aqui a sequência É contrato, travada por
 * [DeterministicRng.RNG_VERSION] e por testes de vetor conhecido.
 *
 * Construção:
 * - [SplitMix64] deriva estado a partir de seed (e dos nomes de stream).
 * - Cada stream é um [Xoshiro256StarStar] independente.
 * - Streams são derivados por nome ("match", "market", "youth", ...):
 *   consumir de um stream nunca altera a sequência de outro, então adicionar
 *   um sorteio num subsistema não embaralha os demais.
 * - O estado completo (seed + estado de cada stream já aberto) é exportável
 *   via [DeterministicRng.snapshot] e restaurável via
 *   [DeterministicRng.fromSnapshot]; restaurar e continuar produz exatamente
 *   a mesma sequência que não ter parado.
 *
 * Não é criptográfico e não é thread-safe: cada sistema usa o seu stream,
 * na thread da simulação.
 */

/**
 * SplitMix64: gerador de 64 bits usado para semear e derivar streams.
 * Vetor conhecido: seed 0 -> primeiro valor 0xE220A8397B1DCDAF.
 */
class SplitMix64(seed: Long) {
    private var state: Long = seed

    fun nextLong(): Long {
        state += GOLDEN_GAMMA
        var z = state
        z = (z xor (z ushr 30)) * MIX_MULTIPLIER_1
        z = (z xor (z ushr 27)) * MIX_MULTIPLIER_2
        return z xor (z ushr 31)
    }

    /** Estado atual (para serialização/teste). */
    fun currentState(): Long = state

    companion object {
        // Constantes canônicas do SplitMix64 (Steele, Lea & Flood, 2014).
        private val GOLDEN_GAMMA: Long = 0x9E3779B97F4A7C15UL.toLong()
        private val MIX_MULTIPLIER_1: Long = 0xBF58476D1CE4E5B9UL.toLong()
        private val MIX_MULTIPLIER_2: Long = 0x94D049BB133111EBUL.toLong()
    }
}

/**
 * xoshiro256** (Blackman & Vigna): gerador principal de cada stream.
 * Estado = 4 x 64 bits, nunca todos zero (estado absorvente proibido).
 */
class Xoshiro256StarStar(state: LongArray) {
    private val s: LongArray

    init {
        require(state.size == STATE_SIZE) { "Xoshiro256StarStar: estado deve ter $STATE_SIZE longs" }
        require(state.any { it != 0L }) { "Xoshiro256StarStar: estado todo zero é proibido" }
        s = state.copyOf()
    }

    fun nextLong(): Long {
        val result = rotateLeft(s[1] * 5L, 7) * 9L
        val t = s[1] shl 17
        s[2] = s[2] xor s[0]
        s[3] = s[3] xor s[1]
        s[1] = s[1] xor s[2]
        s[0] = s[0] xor s[3]
        s[2] = s[2] xor t
        s[3] = rotateLeft(s[3], 45)
        return result
    }

    /** Cópia do estado atual, para serialização. */
    fun exportState(): LongArray = s.copyOf()

    companion object {
        const val STATE_SIZE: Int = 4

        private fun rotateLeft(value: Long, bits: Int): Long =
            (value shl bits) or (value ushr (64 - bits))
    }
}

/**
 * Snapshot serializável do RNG inteiro: seed original + estado de cada
 * stream já aberto, por nome. É isto que o save grava.
 */
data class RngStateSnapshot(
    val seed: Long,
    val streams: Map<String, List<Long>> = emptyMap(),
) {
    init {
        for ((name, state) in streams) {
            require(name.isNotBlank()) { "RngStateSnapshot: nome de stream vazio" }
            require(state.size == Xoshiro256StarStar.STATE_SIZE) {
                "RngStateSnapshot: stream '$name' com estado de tamanho ${state.size}"
            }
            require(state.any { it != 0L }) {
                "RngStateSnapshot: stream '$name' com estado todo zero"
            }
        }
    }
}

/** Um stream independente de sorteios, identificado por nome. */
class RngStream internal constructor(
    val name: String,
    private val generator: Xoshiro256StarStar,
) {
    fun nextLong(): Long = generator.nextLong()

    /**
     * Inteiro em `0 until bound`, sem viés de módulo (rejeição por máscara).
     */
    fun nextInt(bound: Int): Int {
        require(bound > 0) { "nextInt: bound deve ser positivo: $bound" }
        if (bound == 1) return 0
        var mask = bound - 1
        mask = mask or (mask ushr 1)
        mask = mask or (mask ushr 2)
        mask = mask or (mask ushr 4)
        mask = mask or (mask ushr 8)
        mask = mask or (mask ushr 16)
        while (true) {
            val candidate = (generator.nextLong() ushr 32).toInt() and mask
            if (candidate < bound) return candidate
        }
    }

    /** Inteiro em `from until untilExclusive`. */
    fun nextIntInRange(from: Int, untilExclusive: Int): Int {
        require(untilExclusive > from) {
            "nextIntInRange: intervalo vazio [$from, $untilExclusive)"
        }
        return from + nextInt(untilExclusive - from)
    }

    /** Double em [0.0, 1.0), com 53 bits de precisão. */
    fun nextDouble(): Double =
        (generator.nextLong() ushr 11).toDouble() * DOUBLE_UNIT

    /** Double em [from, until). */
    fun nextDoubleInRange(from: Double, until: Double): Double {
        require(until > from) { "nextDoubleInRange: intervalo vazio [$from, $until)" }
        return from + nextDouble() * (until - from)
    }

    fun nextBoolean(): Boolean = (generator.nextLong() ushr 63) != 0L

    /** Verdadeiro com probabilidade [probability] (0.0..1.0). */
    fun nextChance(probability: Double): Boolean {
        require(probability in 0.0..1.0) { "nextChance: probabilidade fora de 0..1: $probability" }
        if (probability == 0.0) return false
        if (probability == 1.0) return true
        return nextDouble() < probability
    }

    /** Elemento sorteado; lista vazia é erro de programação, não sorteio. */
    fun <T> pick(items: List<T>): T {
        require(items.isNotEmpty()) { "pick: lista vazia" }
        return items[nextInt(items.size)]
    }

    /** Cópia embaralhada (Fisher-Yates); a lista original não muda. */
    fun <T> shuffled(items: List<T>): List<T> {
        val copy = items.toMutableList()
        for (i in copy.lastIndex downTo 1) {
            val j = nextInt(i + 1)
            val tmp = copy[i]
            copy[i] = copy[j]
            copy[j] = tmp
        }
        return copy
    }

    internal fun exportState(): LongArray = generator.exportState()

    /**
     * Estado serializável deste stream isolado. Restaurar com [restore]
     * e continuar produz exatamente a mesma sequência — é o snapshot que
     * a partida assistida guarda no apito inicial para re-simular com
     * comandos acumulados sem reescrever o passado.
     */
    fun snapshotState(): List<Long> = generator.exportState().toList()

    companion object {
        /** Recria um stream a partir de [snapshotState], sem avançar nada. */
        fun restore(name: String, state: List<Long>): RngStream {
            require(name.isNotBlank()) { "RngStream.restore: nome vazio" }
            return RngStream(name, Xoshiro256StarStar(state.toLongArray()))
        }

        // 2^-53
        private const val DOUBLE_UNIT: Double = 1.0 / 9007199254740992.0
    }
}

/**
 * Raiz do RNG de uma carreira. Crie com a seed da carreira, peça streams por
 * nome de subsistema e grave [snapshot] no save.
 */
class DeterministicRng private constructor(
    val seed: Long,
    private val streams: MutableMap<String, RngStream>,
) {
    constructor(seed: Long) : this(seed, mutableMapOf())

    /**
     * Stream do subsistema [name], criado na primeira chamada por derivação
     * determinística da seed + nome. Chamadas seguintes devolvem o mesmo
     * stream (a sequência continua, não recomeça).
     */
    fun stream(name: String): RngStream {
        require(name.isNotBlank()) { "stream: nome vazio" }
        return streams.getOrPut(name) { deriveStream(name) }
    }

    /** Nomes dos streams já abertos, em ordem estável (alfabética). */
    fun openStreamNames(): List<String> = streams.keys.sorted()

    /** Estado completo serializável, com streams em ordem alfabética. */
    fun snapshot(): RngStateSnapshot {
        val exported = LinkedHashMap<String, List<Long>>()
        for (name in streams.keys.sorted()) {
            exported[name] = streams.getValue(name).exportState().toList()
        }
        return RngStateSnapshot(seed = seed, streams = exported)
    }

    private fun deriveStream(name: String): RngStream {
        // Derivação: SplitMix64 semeado com seed xor hash estável do nome
        // gera os 4 longs do estado xoshiro. O hash é FNV-1a 64 sobre os
        // bytes UTF-8 do nome — estável entre versões, ao contrário de
        // String.hashCode() combinado com qualquer coisa dependente de JVM.
        val mixer = SplitMix64(seed xor fnv1a64(name))
        val state = LongArray(Xoshiro256StarStar.STATE_SIZE) { mixer.nextLong() }
        if (state.all { it == 0L }) {
            // Praticamente impossível, mas estado zero é proibido: corrige
            // de forma determinística em vez de quebrar.
            state[0] = seed
            if (state[0] == 0L) state[0] = 1L
        }
        return RngStream(name, Xoshiro256StarStar(state))
    }

    companion object {
        /**
         * Versão do algoritmo/derivação. Gravada no save; mudar qualquer
         * constante ou derivação acima exige incrementar esta versão e
         * tratar a antiga na migração.
         */
        const val RNG_VERSION: Int = 1

        /** Restaura um RNG a partir do snapshot gravado no save. */
        fun fromSnapshot(snapshot: RngStateSnapshot): DeterministicRng {
            val restored = mutableMapOf<String, RngStream>()
            for ((name, state) in snapshot.streams) {
                restored[name] = RngStream(name, Xoshiro256StarStar(state.toLongArray()))
            }
            return DeterministicRng(snapshot.seed, restored)
        }

        /** FNV-1a 64 bits sobre UTF-8. Também usado no checksum do save. */
        internal fun fnv1a64(text: String): Long = fnv1a64(text as CharSequence)

        /**
         * Mesmo FNV-1a sobre UTF-8, sem materializar o array de bytes:
         * payload de save de mundo completo tem dezenas de MB e a cópia
         * em bytes somava ao pico de memória do encode.
         */
        internal fun fnv1a64(text: CharSequence): Long =
            fnv1a64Continue(FNV_OFFSET_BASIS, text)

        /** Continua um FNV-1a já iniciado sobre mais texto UTF-8. */
        internal fun fnv1a64Continue(initial: Long, text: CharSequence): Long {
            // Mix expandido no lugar: a função local capturando `hash`
            // alocava a cada chamada (checksum chama por linha do save).
            var hash = initial
            var i = 0
            while (i < text.length) {
                val c = text[i].code
                when {
                    c < 0x80 -> hash = (hash xor c.toLong()) * FNV_PRIME
                    c < 0x800 -> {
                        hash = (hash xor (0xC0 or (c shr 6)).toLong()) * FNV_PRIME
                        hash = (hash xor (0x80 or (c and 0x3F)).toLong()) * FNV_PRIME
                    }
                    c in 0xD800..0xDBFF && i + 1 < text.length &&
                        text[i + 1].code in 0xDC00..0xDFFF -> {
                        val cp = 0x10000 +
                            ((c - 0xD800) shl 10) +
                            (text[i + 1].code - 0xDC00)
                        hash = (hash xor (0xF0 or (cp shr 18)).toLong()) * FNV_PRIME
                        hash = (hash xor (0x80 or ((cp shr 12) and 0x3F)).toLong()) *
                            FNV_PRIME
                        hash = (hash xor (0x80 or ((cp shr 6) and 0x3F)).toLong()) *
                            FNV_PRIME
                        hash = (hash xor (0x80 or (cp and 0x3F)).toLong()) * FNV_PRIME
                        i++
                    }
                    c in 0xD800..0xDFFF -> hash = (hash xor 0x3FL) * FNV_PRIME
                    else -> {
                        hash = (hash xor (0xE0 or (c shr 12)).toLong()) * FNV_PRIME
                        hash = (hash xor (0x80 or ((c shr 6) and 0x3F)).toLong()) *
                            FNV_PRIME
                        hash = (hash xor (0x80 or (c and 0x3F)).toLong()) * FNV_PRIME
                    }
                }
                i++
            }
            return hash
        }

        /** Continua um FNV-1a sobre um caractere (separador de linhas). */
        internal fun fnv1a64Continue(initial: Long, ch: Char): Long {
            val c = ch.code
            var hash = initial
            when {
                c < 0x80 -> hash = (hash xor c.toLong()) * FNV_PRIME
                c < 0x800 -> {
                    hash = (hash xor (0xC0 or (c shr 6)).toLong()) * FNV_PRIME
                    hash = (hash xor (0x80 or (c and 0x3F)).toLong()) * FNV_PRIME
                }
                c in 0xD800..0xDFFF -> hash = (hash xor 0x3FL) * FNV_PRIME
                else -> {
                    hash = (hash xor (0xE0 or (c shr 12)).toLong()) * FNV_PRIME
                    hash = (hash xor (0x80 or ((c shr 6) and 0x3F)).toLong()) *
                        FNV_PRIME
                    hash = (hash xor (0x80 or (c and 0x3F)).toLong()) * FNV_PRIME
                }
            }
            return hash
        }

        internal fun fnv1a64(bytes: ByteArray): Long {
            var hash = FNV_OFFSET_BASIS
            for (byte in bytes) {
                hash = hash xor (byte.toLong() and 0xFFL)
                hash *= FNV_PRIME
            }
            return hash
        }

        private val FNV_OFFSET_BASIS: Long = 0xCBF29CE484222325UL.toLong()
        private val FNV_PRIME: Long = 0x100000001B3UL.toLong()
    }
}
