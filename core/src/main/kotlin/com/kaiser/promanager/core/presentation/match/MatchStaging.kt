package com.kaiser.promanager.core.presentation.match

import com.kaiser.promanager.core.match.ChanceOutcome
import com.kaiser.promanager.core.match.ChanceZone
import com.kaiser.promanager.core.match.MatchEvent
import com.kaiser.promanager.core.match.MatchSide

/**
 * Hash determinístico próprio da apresentação (SplitMix64).
 *
 * Variação visual (ponto exato do chute, balanço dos agentes, duração de uma
 * onda de posse) nasce daqui, nunca do RNG do mundo: encenar a partida não
 * pode alterar nenhum sorteio do jogo, e a mesma entrada encena igual em
 * qualquer aparelho.
 */
internal object PresentationHash {

    fun mix(seed: Long, a: Long, b: Long, c: Long): Long {
        var z = seed + a * -7046029254386353131L
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = z xor (b * -7723592293110705685L)
        z = (z xor (z ushr 27)) * -7723592293110705685L
        z = z xor (c * -7046029254386353131L)
        z = (z xor (z ushr 31))
        return z
    }

    /** Valor determinístico em 0..1 a partir das chaves dadas. */
    fun unit(seed: Long, a: Long, b: Long, c: Long): Double {
        val mixed = mix(seed, a, b, c)
        // 53 bits altos -> Double em [0, 1).
        return (mixed ushr 11).toDouble() / 9007199254740992.0
    }

    fun range(seed: Long, a: Long, b: Long, c: Long, min: Double, max: Double): Double =
        min + unit(seed, a, b, c) * (max - min)
}

/**
 * Pontos de encenação derivados dos fatos do evento (zona, xG, desfecho).
 *
 * Nada aqui inventa fato novo: o ponto do chute é leitura visual da zona e
 * da qualidade da chance que o motor registrou; o ponto final da bola é o
 * desfecho registrado (rede, goleiro, para fora, bloqueio, trave).
 * Coordenadas relativas ao time que ataca: relX 1 é o gol atacado.
 */
internal object MatchStaging {

    /** Ponto do chute, relativo ao time da chance. */
    fun shotSpotRelative(event: MatchEvent.Chance, seed: Long, eventIndex: Int): PitchPoint {
        val out = DoubleArray(2)
        shotSpotRelativeInto(event, seed, eventIndex, out, 0)
        return PitchPoint(out[0], out[1])
    }

    /** Versão sem alocação de [shotSpotRelative], para o caminho de desenho. */
    fun shotSpotRelativeInto(
        event: MatchEvent.Chance,
        seed: Long,
        eventIndex: Int,
        out: DoubleArray,
        offset: Int,
    ) {
        val hashA = PresentationHash.unit(seed, eventIndex.toLong(), 11L, event.shooterId.value)
        val hashB = PresentationHash.unit(seed, eventIndex.toLong(), 12L, event.shooterId.value)
        val relX: Double
        val relY: Double
        when (event.zone) {
            ChanceZone.SET_PIECE -> {
                if (event.assistId != null) {
                    // Cobrador na bola parada, finalizador dentro da área.
                    relX = 0.86 + event.xg * 0.08
                    relY = 0.38 + hashA * 0.24
                } else {
                    // Falta direta da entrada da área.
                    relX = 0.79 + hashA * 0.05
                    relY = 0.40 + hashB * 0.20
                }
            }
            ChanceZone.COUNTER -> {
                relX = 0.82 + event.xg * 0.12
                relY = 0.42 + hashA * 0.16
            }
            ChanceZone.HIGH_TURNOVER -> {
                relX = 0.80 + event.xg * 0.13
                relY = 0.35 + hashA * 0.30
            }
            ChanceZone.CENTRAL -> {
                relX = 0.80 + event.xg * 0.15
                relY = 0.44 + hashA * 0.12
            }
            ChanceZone.LEFT -> {
                relX = 0.79 + event.xg * 0.13
                relY = 0.24 + hashA * 0.12
            }
            ChanceZone.RIGHT -> {
                relX = 0.79 + event.xg * 0.13
                relY = 0.64 + hashA * 0.12
            }
        }
        out[offset] = FormationLayout.clamp01(relX)
        out[offset + 1] = FormationLayout.clamp01(relY)
    }

    /** Ponto de quem deu o passe, relativo ao time da chance. */
    fun assistSpotRelative(
        event: MatchEvent.Chance,
        shotSpot: PitchPoint,
        seed: Long,
        eventIndex: Int,
    ): PitchPoint {
        val out = DoubleArray(2)
        assistSpotRelativeInto(event, shotSpot.x, shotSpot.y, seed, eventIndex, out, 0)
        return PitchPoint(out[0], out[1])
    }

    /** Versão sem alocação de [assistSpotRelative]. */
    fun assistSpotRelativeInto(
        event: MatchEvent.Chance,
        shotRelX: Double,
        shotRelY: Double,
        seed: Long,
        eventIndex: Int,
        out: DoubleArray,
        offset: Int,
    ) {
        val hashA = PresentationHash.unit(seed, eventIndex.toLong(), 21L, event.shooterId.value)
        val hashB = PresentationHash.unit(seed, eventIndex.toLong(), 22L, event.shooterId.value)
        if (event.zone == ChanceZone.SET_PIECE) {
            // Escanteio ou falta lateral: cobrador perto da bandeira/linha.
            val cornerY = if (hashA < 0.5) 0.035 else 0.965
            if (hashB < 0.55) {
                out[offset] = 0.985
                out[offset + 1] = cornerY
            } else {
                out[offset] = 0.80 + hashA * 0.04
                out[offset + 1] = if (hashA < 0.5) 0.18 else 0.82
            }
            return
        }
        val sideSign = if (hashA < 0.5) -1.0 else 1.0
        val relX = shotRelX - 0.07 - hashB * 0.07
        val relY = shotRelY + sideSign * (0.13 + hashA * 0.12)
        out[offset] = FormationLayout.clamp01(relX)
        out[offset + 1] = FormationLayout.clamp01(relY)
    }

    /** Ponto onde a bola termina após o chute, relativo ao time da chance. */
    fun shotEndRelative(
        event: MatchEvent.Chance,
        shotSpot: PitchPoint,
        seed: Long,
        eventIndex: Int,
    ): PitchPoint {
        val out = DoubleArray(2)
        shotEndRelativeInto(event, shotSpot.x, shotSpot.y, seed, eventIndex, out, 0)
        return PitchPoint(out[0], out[1])
    }

    /** Versão sem alocação de [shotEndRelative]. */
    fun shotEndRelativeInto(
        event: MatchEvent.Chance,
        shotRelX: Double,
        shotRelY: Double,
        seed: Long,
        eventIndex: Int,
        out: DoubleArray,
        offset: Int,
    ) {
        val hashA = PresentationHash.unit(seed, eventIndex.toLong(), 31L, event.shooterId.value)
        val hashB = PresentationHash.unit(seed, eventIndex.toLong(), 32L, event.shooterId.value)
        when (event.outcome) {
            ChanceOutcome.GOAL -> {
                out[offset] = 0.995
                out[offset + 1] = 0.445 + hashA * 0.11
            }
            ChanceOutcome.SAVED -> {
                out[offset] = 0.962
                out[offset + 1] = FormationLayout.clamp01(
                    0.44 + (shotRelY - 0.5) * 0.35 + (hashA - 0.5) * 0.03,
                )
            }
            ChanceOutcome.OFF_TARGET -> {
                out[offset] = 0.995
                out[offset + 1] =
                    if (shotRelY < 0.5) 0.34 + hashA * 0.07 else 0.59 + hashA * 0.07
            }
            ChanceOutcome.BLOCKED -> {
                out[offset] = FormationLayout.clamp01(shotRelX + 0.028 + hashA * 0.015)
                out[offset + 1] = FormationLayout.clamp01(shotRelY + (hashB - 0.5) * 0.05)
            }
            ChanceOutcome.WOODWORK -> {
                out[offset] = 0.99
                out[offset + 1] = if (hashA < 0.5) 0.446 else 0.554
            }
        }
    }

    /** Marca do pênalti no gol da direita, onde a disputa é encenada. */
    val PENALTY_SPOT: PitchPoint = PitchPoint(0.895, 0.5)

    /** Ponto junto à lateral onde a substituição se efetiva. */
    val TOUCHLINE_POINT: PitchPoint = PitchPoint(0.5, 0.02)

    fun relativeToPitch(side: MatchSide, relative: PitchPoint): PitchPoint =
        FormationLayout.toPitch(side, relative.x, relative.y)
}
