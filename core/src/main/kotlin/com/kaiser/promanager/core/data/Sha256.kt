package com.kaiser.promanager.core.data

/**
 * SHA-256 (FIPS 180-4) em Kotlin puro.
 *
 * O núcleo não usa `java.security`: o checksum do pacote de dados precisa
 * ser idêntico em qualquer ambiente que rode o core, e a implementação
 * própria é determinística e testável por vetor conhecido. Entrada é o
 * JSON canônico em UTF-8; saída é hex minúsculo de 64 caracteres.
 */
internal object Sha256 {
    private val INITIAL_STATE: IntArray = intArrayOf(
        0x6a09e667, 0xbb67ae85.toInt(), 0x3c6ef372, 0xa54ff53a.toInt(),
        0x510e527f, 0x9b05688c.toInt(), 0x1f83d9ab, 0x5be0cd19,
    )

    private val ROUND_CONSTANTS: IntArray = intArrayOf(
        0x428a2f98, 0x71374491, 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(),
        0x3956c25b, 0x59f111f1, 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
        0xd807aa98.toInt(), 0x12835b01, 0x243185be, 0x550c7dc3,
        0x72be5d74, 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
        0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6, 0x240ca1cc,
        0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(),
        0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
        0x650a7354, 0x766a0abb, 0x81c2c92e.toInt(), 0x92722c85.toInt(),
        0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(),
        0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5,
        0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814.toInt(), 0x8cc70208.toInt(),
        0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt(),
    )

    fun hexDigestUtf8(text: String): String = hexDigest(text.encodeToByteArray())

    fun hexDigest(bytes: ByteArray): String {
        val state = INITIAL_STATE.copyOf()
        val bitLength = bytes.size.toLong() * 8L
        // Padding: 0x80, zeros até sobrarem 8 bytes, comprimento em bits
        // big-endian de 64 bits. Total múltiplo de 64.
        val paddedSize = ((bytes.size + 9 + 63) / 64) * 64
        val padded = ByteArray(paddedSize)
        bytes.copyInto(padded)
        padded[bytes.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[paddedSize - 1 - i] = (bitLength ushr (8 * i)).toByte()
        }

        val words = IntArray(64)
        var blockStart = 0
        while (blockStart < paddedSize) {
            for (i in 0 until 16) {
                val offset = blockStart + i * 4
                words[i] = ((padded[offset].toInt() and 0xFF) shl 24) or
                    ((padded[offset + 1].toInt() and 0xFF) shl 16) or
                    ((padded[offset + 2].toInt() and 0xFF) shl 8) or
                    (padded[offset + 3].toInt() and 0xFF)
            }
            for (i in 16 until 64) {
                val s0 = rotateRight(words[i - 15], 7) xor
                    rotateRight(words[i - 15], 18) xor (words[i - 15] ushr 3)
                val s1 = rotateRight(words[i - 2], 17) xor
                    rotateRight(words[i - 2], 19) xor (words[i - 2] ushr 10)
                words[i] = words[i - 16] + s0 + words[i - 7] + s1
            }

            var a = state[0]
            var b = state[1]
            var c = state[2]
            var d = state[3]
            var e = state[4]
            var f = state[5]
            var g = state[6]
            var h = state[7]
            for (i in 0 until 64) {
                val sum1 = rotateRight(e, 6) xor rotateRight(e, 11) xor rotateRight(e, 25)
                val choose = (e and f) xor (e.inv() and g)
                val temp1 = h + sum1 + choose + ROUND_CONSTANTS[i] + words[i]
                val sum0 = rotateRight(a, 2) xor rotateRight(a, 13) xor rotateRight(a, 22)
                val majority = (a and b) xor (a and c) xor (b and c)
                val temp2 = sum0 + majority
                h = g
                g = f
                f = e
                e = d + temp1
                d = c
                c = b
                b = a
                a = temp1 + temp2
            }
            state[0] += a
            state[1] += b
            state[2] += c
            state[3] += d
            state[4] += e
            state[5] += f
            state[6] += g
            state[7] += h
            blockStart += 64
        }

        val out = StringBuilder(64)
        for (word in state) {
            out.append(word.toUInt().toString(16).padStart(8, '0'))
        }
        return out.toString()
    }

    private fun rotateRight(value: Int, bits: Int): Int =
        (value ushr bits) or (value shl (32 - bits))
}
