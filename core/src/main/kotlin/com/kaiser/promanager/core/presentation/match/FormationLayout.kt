package com.kaiser.promanager.core.presentation.match

import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.TacticalPreset

/**
 * Posições-base das vagas a partir da função exercida, da formação do preset
 * e dos parâmetros táticos.
 *
 * A verdade estrutural é a função de cada vaga ([Position] da escalação): a
 * formação escrita do preset ("4-3-3", "5-3-2"...) modula profundidade e
 * largura das linhas, e os parâmetros (linha defensiva, largura, pressão,
 * diretividade) deslocam o bloco de forma contínua. Assim um preset
 * customizado, fora dos de fábrica, também encena de forma legível — o
 * impacto do estilo aparece no campo, não só no resultado.
 *
 * Coordenadas relativas ao time: `relX` 0 no próprio gol, 1 no gol adversário;
 * `relY` 0 no flanco esquerdo do time, 1 no direito. A conversão para o
 * campo espelha o visitante (ver [toPitch]).
 */
object FormationLayout {

    /** Profundidade canônica da função, antes de formação e preset. */
    fun canonicalDepth(position: Position): Double = when (position) {
        Position.GK -> 0.045
        Position.CB -> 0.165
        Position.RB, Position.LB -> 0.215
        Position.RWB, Position.LWB -> 0.295
        Position.DM -> 0.375
        Position.CM -> 0.455
        Position.RM, Position.LM -> 0.475
        Position.AM -> 0.575
        Position.RW, Position.LW -> 0.675
        Position.CF -> 0.715
        Position.ST -> 0.755
    }

    /** Flanco canônico da função (0 = esquerda do time, 1 = direita). */
    fun canonicalFlank(position: Position): Double = when (position) {
        Position.GK -> 0.50
        Position.LB, Position.LWB -> 0.13
        Position.RB, Position.RWB -> 0.87
        Position.CB -> 0.50
        Position.DM -> 0.50
        Position.CM -> 0.50
        Position.LM -> 0.16
        Position.RM -> 0.84
        Position.AM -> 0.50
        Position.LW -> 0.14
        Position.RW -> 0.86
        Position.CF, Position.ST -> 0.50
    }

    /**
     * Linhas da formação escrita, ex.: "4-2-3-1" -> [4, 2, 3, 1]. Formação
     * ilegível devolve lista vazia e a encenação usa só as funções das vagas
     * (nunca quebra por dado de exibição).
     */
    fun parseFormation(formation: String): List<Int> {
        val parts = formation.split("-")
        if (parts.size < 2 || parts.size > 5) return emptyList()
        val lines = ArrayList<Int>(parts.size)
        var total = 0
        for (part in parts) {
            val value = part.trim().toIntOrNull() ?: return emptyList()
            if (value < 1 || value > 6) return emptyList()
            lines.add(value)
            total += value
        }
        return if (total == 10) lines else emptyList()
    }

    /**
     * Posição-base relativa de uma vaga.
     *
     * [duplicateIndex]/[duplicateCount] distinguem vagas da mesma função
     * (dois zagueiros, três meias centrais, dupla de ataque): o espalhamento
     * lateral é determinístico pela ordem da vaga na escalação.
     */
    fun baseRelative(
        position: Position,
        duplicateIndex: Int,
        duplicateCount: Int,
        preset: TacticalPreset,
    ): PitchPoint {
        val out = DoubleArray(2)
        baseRelativeInto(position, duplicateIndex, duplicateCount, preset, out)
        return PitchPoint(out[0], out[1])
    }

    /** Versão sem alocação de [baseRelative], para o caminho de desenho. */
    fun baseRelativeInto(
        position: Position,
        duplicateIndex: Int,
        duplicateCount: Int,
        preset: TacticalPreset,
        out: DoubleArray,
    ) {
        var relX = canonicalDepth(position)
        var relY = canonicalFlank(position)

        if (duplicateCount > 1) {
            val spacing = when (position.line) {
                PositionLine.DEFENCE -> 0.24
                PositionLine.MIDFIELD -> 0.26
                PositionLine.ATTACK -> 0.20
                PositionLine.GOALKEEPER -> 0.0
            }
            val offset = (duplicateIndex - (duplicateCount - 1) / 2.0) * spacing
            // Funções centrais espalham em torno do centro; funções de flanco
            // repetidas (raro) espalham em torno do próprio flanco.
            relY = if (relY in 0.35..0.65) 0.5 + offset else relY + offset * 0.4
            // Zagueiro central de linha de três joga um pouco mais fundo.
            if (position == Position.CB && duplicateCount >= 3 && duplicateIndex == 1) {
                relX -= 0.025
            }
        }

        val lines = parseFormation(preset.formation)
        if (lines.isNotEmpty()) {
            val backLine = lines.first()
            val frontLine = lines.last()
            when (position) {
                Position.RWB, Position.LWB -> if (backLine >= 5) relX += 0.045
                Position.RB, Position.LB -> if (backLine >= 5) relX += 0.07
                Position.CB -> if (backLine >= 5) relY = 0.5 + (relY - 0.5) * 1.18
                Position.ST, Position.CF -> if (frontLine >= 2) {
                    relX -= 0.02
                    relY = 0.5 + (relY - 0.5) * 0.8
                }
                Position.RM, Position.LM -> if (lines.size >= 4) relX += 0.03
                else -> Unit
            }
        }

        out[0] = clamp01(relX)
        out[1] = clamp01(relY)
    }

    /**
     * Converte coordenada relativa do time para o campo. Mandante ataca para
     * a direita; visitante é espelhado nos dois eixos para os flancos se
     * enfrentarem corretamente (lateral-esquerdo visitante embaixo na tela).
     */
    fun toPitch(side: MatchSide, relX: Double, relY: Double): PitchPoint =
        if (side == MatchSide.HOME) {
            PitchPoint(clamp01(relX), clamp01(relY))
        } else {
            PitchPoint(clamp01(1.0 - relX), clamp01(1.0 - relY))
        }

    /** Inverso de [toPitch]: coordenada do campo na leitura do time. */
    fun toRelative(side: MatchSide, pitchX: Double, pitchY: Double): PitchPoint =
        if (side == MatchSide.HOME) {
            PitchPoint(clamp01(pitchX), clamp01(pitchY))
        } else {
            PitchPoint(clamp01(1.0 - pitchX), clamp01(1.0 - pitchY))
        }

    internal fun clamp01(value: Double): Double = when {
        value < 0.0 -> 0.0
        value > 1.0 -> 1.0
        else -> value
    }
}
