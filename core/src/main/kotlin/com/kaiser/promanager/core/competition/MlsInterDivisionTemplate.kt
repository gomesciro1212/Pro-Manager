package com.kaiser.promanager.core.competition

/**
 * Template verificado das 24 rodadas interdivisão da MLS novo formato.
 *
 * Clube codificado como `divisão * 6 + posição` (divisões 0..4,
 * posições 0..5). Cada rodada é um emparelhamento perfeito dos 30
 * clubes sem nenhum confronto intradivisão; as 24 rodadas cobrem os
 * 360 confrontos interdivisão exatamente uma vez. O primeiro clube de
 * cada par é o mandante: a orientação é euleriana no grafo
 * 24-regular interdivisão, logo cada clube manda exatamente 12 dos
 * 24 jogos. Tudo isso é cobrado em teste (MlsFixtureGeneratorTest),
 * não apenas afirmado aqui.
 *
 * O template é dado de construção: quem chama permuta divisões e
 * posições com a seed da carreira, então a tabela real não é esta
 * ordem crua. Mandos interdivisão invertem a cada temporada.
 */
internal object MlsInterDivisionTemplate {

    /** 24 rodadas x 15 pares (mandante, visitante) codificados. */
    val ROUNDS: List<List<Pair<Int, Int>>> = listOf(
        listOf(12 to 0, 1 to 8, 2 to 27, 25 to 3, 18 to 4, 11 to 5, 26 to 6, 7 to 22, 19 to 9, 10 to 23, 29 to 13, 14 to 21, 15 to 28, 20 to 16, 17 to 24),
        listOf(6 to 0, 1 to 12, 10 to 2, 3 to 14, 4 to 17, 5 to 20, 7 to 16, 8 to 29, 27 to 9, 13 to 11, 21 to 15, 18 to 25, 19 to 28, 24 to 22, 23 to 26),
        listOf(0 to 29, 7 to 1, 2 to 25, 3 to 8, 4 to 19, 5 to 14, 22 to 6, 13 to 9, 28 to 10, 11 to 18, 26 to 12, 27 to 15, 16 to 23, 21 to 17, 24 to 20),
        listOf(0 to 13, 25 to 1, 18 to 2, 15 to 3, 8 to 4, 7 to 5, 6 to 29, 23 to 9, 26 to 10, 17 to 11, 22 to 12, 20 to 14, 28 to 16, 19 to 24, 27 to 21),
        listOf(0 to 17, 1 to 22, 2 to 15, 3 to 18, 4 to 23, 5 to 28, 6 to 27, 7 to 26, 8 to 19, 9 to 14, 10 to 13, 29 to 11, 20 to 12, 16 to 25, 21 to 24),
        listOf(0 to 15, 1 to 26, 2 to 19, 3 to 22, 14 to 4, 5 to 6, 29 to 7, 16 to 8, 21 to 9, 12 to 10, 23 to 11, 13 to 24, 27 to 17, 28 to 18, 20 to 25),
        listOf(0 to 27, 1 to 14, 20 to 2, 3 to 10, 4 to 7, 5 to 24, 6 to 25, 8 to 21, 17 to 9, 11 to 16, 18 to 12, 13 to 28, 23 to 15, 19 to 26, 22 to 29),
        listOf(16 to 0, 1 to 18, 2 to 17, 29 to 3, 22 to 4, 19 to 5, 6 to 21, 25 to 7, 12 to 8, 9 to 24, 20 to 10, 11 to 28, 23 to 13, 14 to 27, 15 to 26),
        listOf(0 to 23, 1 to 6, 12 to 2, 9 to 3, 4 to 25, 29 to 5, 7 to 24, 22 to 8, 10 to 15, 21 to 11, 19 to 13, 26 to 14, 16 to 27, 17 to 18, 28 to 20),
        listOf(14 to 0, 29 to 1, 24 to 2, 23 to 3, 4 to 15, 5 to 18, 16 to 6, 21 to 7, 8 to 27, 9 to 28, 10 to 17, 25 to 11, 12 to 19, 13 to 20, 26 to 22),
        listOf(18 to 0, 1 to 16, 28 to 2, 3 to 26, 12 to 4, 9 to 5, 6 to 23, 19 to 7, 14 to 8, 24 to 10, 11 to 22, 21 to 13, 25 to 15, 29 to 17, 20 to 27),
        listOf(8 to 0, 23 to 1, 16 to 2, 3 to 12, 24 to 4, 15 to 5, 6 to 19, 13 to 7, 9 to 18, 10 to 21, 27 to 11, 14 to 25, 17 to 26, 20 to 29, 28 to 22),
        listOf(0 to 7, 13 to 1, 2 to 21, 3 to 28, 6 to 4, 27 to 5, 8 to 15, 9 to 12, 10 to 25, 11 to 14, 16 to 19, 17 to 22, 24 to 18, 26 to 20, 29 to 23),
        listOf(28 to 0, 17 to 1, 26 to 2, 3 to 20, 10 to 4, 21 to 5, 6 to 13, 7 to 14, 24 to 8, 9 to 22, 19 to 11, 12 to 27, 15 to 18, 16 to 29, 25 to 23),
        listOf(0 to 9, 1 to 20, 2 to 11, 27 to 3, 4 to 13, 25 to 5, 18 to 6, 17 to 7, 28 to 8, 22 to 10, 12 to 29, 14 to 23, 19 to 15, 24 to 16, 21 to 26),
        listOf(22 to 0, 11 to 1, 14 to 2, 7 to 3, 26 to 4, 13 to 5, 28 to 6, 8 to 23, 15 to 9, 10 to 27, 24 to 12, 16 to 21, 17 to 20, 18 to 29, 25 to 19),
        listOf(0 to 25, 21 to 1, 22 to 2, 3 to 24, 4 to 11, 5 to 8, 20 to 6, 27 to 7, 9 to 16, 10 to 19, 28 to 12, 13 to 26, 18 to 14, 29 to 15, 23 to 17),
        listOf(26 to 0, 19 to 1, 2 to 9, 21 to 3, 4 to 27, 5 to 16, 6 to 15, 7 to 20, 8 to 13, 18 to 10, 11 to 12, 14 to 29, 17 to 28, 22 to 25, 23 to 24),
        listOf(10 to 0, 15 to 1, 6 to 2, 19 to 3, 4 to 9, 5 to 22, 7 to 28, 18 to 8, 11 to 20, 12 to 23, 27 to 13, 24 to 14, 26 to 16, 25 to 17, 29 to 21),
        listOf(24 to 0, 9 to 1, 2 to 7, 17 to 3, 4 to 29, 23 to 5, 12 to 6, 8 to 25, 14 to 10, 11 to 26, 13 to 22, 15 to 20, 18 to 16, 27 to 19, 21 to 28),
        listOf(0 to 21, 1 to 28, 2 to 13, 3 to 16, 20 to 4, 5 to 10, 24 to 6, 7 to 18, 26 to 8, 29 to 9, 15 to 11, 12 to 25, 22 to 14, 19 to 17, 27 to 23),
        listOf(0 to 19, 27 to 1, 2 to 29, 13 to 3, 28 to 4, 17 to 5, 14 to 6, 23 to 7, 20 to 8, 25 to 9, 16 to 10, 11 to 24, 12 to 21, 15 to 22, 26 to 18),
        listOf(0 to 11, 1 to 10, 2 to 23, 3 to 6, 4 to 21, 5 to 26, 7 to 12, 8 to 17, 9 to 20, 25 to 13, 28 to 14, 15 to 24, 22 to 16, 18 to 27, 29 to 19),
        listOf(20 to 0, 1 to 24, 8 to 2, 11 to 3, 16 to 4, 5 to 12, 6 to 17, 15 to 7, 9 to 26, 10 to 29, 13 to 18, 14 to 19, 25 to 21, 22 to 27, 23 to 28),
    )
}
