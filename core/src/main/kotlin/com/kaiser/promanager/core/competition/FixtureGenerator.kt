package com.kaiser.promanager.core.competition

import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.rng.DeterministicRng

/** Um jogo agendado. [round] é 1-based dentro da fase gerada. */
data class Fixture(
    val round: Int,
    val homeClubId: ClubId,
    val awayClubId: ClubId,
) {
    init {
        require(round >= 1) { "Fixture.round deve ser >= 1: $round" }
        require(homeClubId != awayClubId) { "Fixture: clube contra si mesmo (${homeClubId.value})" }
    }
}

/**
 * Gerador de tabela Berger/círculo (round-robin), próprio e testado.
 *
 * Construção modular equivalente ao método do círculo:
 * - N par: clubes 0..N-2 giram módulo (N-1), clube N-1 é o fixo. Na rodada
 *   r, o fixo enfrenta r e os demais pares são (r+k, r-k) módulo (N-1).
 * - N ímpar: todos giram módulo N; na rodada r, r folga e os pares são
 *   (r+k, r-k) módulo N.
 *
 * Mando: no par (r+k, r-k), quem está em r+k manda quando k é ímpar e quem
 * está em r-k manda quando k é par; o jogo do clube fixo alterna por rodada.
 * Resultado provado em teste para N par e ímpar:
 * - todo par se enfrenta exatamente uma vez por turno;
 * - nenhum clube joga duas vezes na mesma rodada;
 * - mandos equilibrados: diferença de no máximo 1 jogo em casa entre clubes
 *   (0 quando N é ímpar);
 * - no máximo 2 mandos (ou visitas) seguidos por clube num turno.
 *
 * Ida e volta: o segundo turno inverte todos os mandos. Espelhado = mesma
 * ordem de rodadas do primeiro turno; não-espelhado = rodadas rotacionadas
 * de meia volta, para não repetir o confronto da virada de turno.
 *
 * A ordem dos clubes na entrada define a tabela: quem chama pode embaralhar
 * com o stream de RNG do calendário antes, de forma determinística.
 * O padrão ponderado por divisão da MLS ([SchedulePattern.DivisionWeighted])
 * é gerado por [divisionWeighted], sobre esta mesma base Berger para os
 * jogos de divisão e o template verificado interdivisão.
 */

/** Um [Fixture] com a data da rodada no calendário da temporada. */
data class DatedFixture(
    val fixture: Fixture,
    val date: GameDate,
)
object FixtureGenerator {

    /**
     * Turno único (todos contra todos uma vez).
     * Rodadas: N-1 se N par, N se N ímpar (um clube folga por rodada).
     */
    fun singleRoundRobin(clubIds: List<ClubId>): List<Fixture> {
        requireValidClubs(clubIds)
        val n = clubIds.size
        val fixtures = mutableListOf<Fixture>()
        if (n % 2 == 0) {
            val rotating = n - 1
            val fixedIndex = n - 1
            for (round in 0 until rotating) {
                // Jogo do clube fixo: mando alterna por rodada.
                val fixed = clubIds[fixedIndex]
                val opponent = clubIds[round]
                if (round % 2 == 0) {
                    fixtures += Fixture(round + 1, homeClubId = fixed, awayClubId = opponent)
                } else {
                    fixtures += Fixture(round + 1, homeClubId = opponent, awayClubId = fixed)
                }
                for (k in 1 until n / 2) {
                    val a = clubIds[Math.floorMod(round + k, rotating)]
                    val b = clubIds[Math.floorMod(round - k, rotating)]
                    fixtures += oriented(round + 1, a, b, k)
                }
            }
        } else {
            for (round in 0 until n) {
                // Clube `round` folga nesta rodada.
                for (k in 1..n / 2) {
                    val a = clubIds[Math.floorMod(round + k, n)]
                    val b = clubIds[Math.floorMod(round - k, n)]
                    fixtures += oriented(round + 1, a, b, k)
                }
            }
        }
        return fixtures
    }

    /**
     * Ida e volta (todos contra todos duas vezes, uma em cada mando).
     * [mirroredSecondLeg] = segundo turno na mesma ordem de rodadas do
     * primeiro, com mandos invertidos.
     */
    fun doubleRoundRobin(clubIds: List<ClubId>, mirroredSecondLeg: Boolean = true): List<Fixture> {
        val firstLeg = singleRoundRobin(clubIds)
        val roundsInLeg = firstLeg.maxOf { it.round }
        val secondLeg: List<Fixture> = if (mirroredSecondLeg) {
            firstLeg.map { fixture ->
                Fixture(
                    round = fixture.round + roundsInLeg,
                    homeClubId = fixture.awayClubId,
                    awayClubId = fixture.homeClubId,
                )
            }
        } else {
            // Rotaciona as rodadas de meia volta: nenhum confronto se repete
            // na virada de turno e os mandos continuam invertidos.
            val shift = (roundsInLeg / 2).coerceAtLeast(1)
            firstLeg.map { fixture ->
                val rotatedRound = ((fixture.round - 1 + shift) % roundsInLeg) + 1
                Fixture(
                    round = rotatedRound + roundsInLeg,
                    homeClubId = fixture.awayClubId,
                    awayClubId = fixture.homeClubId,
                )
            }.sortedWith(compareBy<Fixture> { it.round }.thenBy { it.homeClubId.value })
        }
        return firstLeg + secondLeg
    }

    /**
     * Gera a tabela de uma fase de pontos corridos segundo o formato.
     * O padrão ponderado por divisão exige a composição das divisões e
     * datas, então tem entrada própria: [divisionWeighted].
     */
    fun forLeagueFormat(clubIds: List<ClubId>, format: LeagueFormat): List<Fixture> =
        when (format.schedule) {
            SchedulePattern.SingleRoundRobin -> singleRoundRobin(clubIds)
            SchedulePattern.DoubleRoundRobin ->
                doubleRoundRobin(clubIds, mirroredSecondLeg = format.mirroredSecondLeg)

            is SchedulePattern.DivisionWeighted -> throw IllegalArgumentException(
                "SchedulePattern.DivisionWeighted (MLS) exige as divisões: " +
                    "use FixtureGenerator.divisionWeighted(divisions, seed, seasonYear).",
            )
        }

    /**
     * Tabela completa da MLS novo formato: 30 clubes, 5 divisões de 6,
     * 34 jogos por clube = 10 de divisão (ida e volta) + 24 contra os
     * demais (uma vez contra cada, 12 em casa e 12 fora). Total: 510 jogos
     * em 34 rodadas, 15 por rodada, ninguém joga duas vezes na rodada.
     *
     * Construção:
     * - Jogos de divisão: Berger ida/volta sincronizado nas 5 divisões
     *   (5 rodadas de turno + 5 de returno espelhado).
     * - Jogos interdivisão: [MlsInterDivisionTemplate], template verificado
     *   de 24 emparelhamentos perfeitos cobrindo os 360 confrontos uma vez,
     *   com orientação euleriana (12 mandos por clube).
     * - Calendário jul-mai com pausa de inverno ([CalendarPlanner]):
     *   rodadas de divisão uma por mês de julho a novembro e as cinco
     *   últimas rodadas da temporada regular; nenhum jogo em janeiro.
     *
     * Determinismo: [seed] permuta divisões e posições dentro das divisões
     * (a mesma permutação em toda temporada, para a alternância de mando
     * valer) e embaralha a ordem das rodadas interdivisão por temporada.
     * Mandos interdivisão invertem a cada temporada (paridade de
     * [seasonYear]): quem mandou o confronto numa temporada visita na
     * seguinte. Sem `kotlin.random` em nenhum ponto.
     */
    fun divisionWeighted(
        divisions: List<List<ClubId>>,
        seed: Long,
        seasonYear: Int,
    ): List<DatedFixture> {
        require(divisions.size == 5) {
            "divisionWeighted: esperadas 5 divisões, veio ${divisions.size}"
        }
        require(divisions.all { it.size == 6 }) {
            "divisionWeighted: cada divisão deve ter 6 clubes"
        }
        val allClubs = divisions.flatten()
        require(allClubs.size == allClubs.distinct().size) {
            "divisionWeighted: clube em mais de uma divisão"
        }

        val rng = DeterministicRng(seed)
        val positionStream = rng.stream("calendar:mls:positions")
        // Permutação estável entre temporadas: divisão do template ->
        // divisão real, posição do template -> posição real dentro dela.
        val divisionPermutation = positionStream.shuffled((0 until 5).toList())
        val positionPermutations = (0 until 5).map {
            positionStream.shuffled((0 until 6).toList())
        }

        fun clubOf(templateCode: Int): ClubId {
            val templateDivision = templateCode / 6
            val templatePosition = templateCode % 6
            val realDivision = divisionPermutation[templateDivision]
            val realPosition = positionPermutations[templateDivision][templatePosition]
            return divisions[realDivision][realPosition]
        }

        // Rodadas de divisão: Berger ida/volta por divisão, sincronizado.
        // A ordem dos clubes de cada divisão segue a mesma permutação de
        // posições do template, para o mando de divisão também ser estável.
        val divisionRounds = mutableListOf<MutableList<Pair<ClubId, ClubId>>>()
        repeat(10) { divisionRounds.add(mutableListOf()) }
        for (templateDivision in 0 until 5) {
            val realDivision = divisionPermutation[templateDivision]
            val orderedClubs = (0 until 6).map { templatePosition ->
                divisions[realDivision][positionPermutations[templateDivision][templatePosition]]
            }
            val fixtures = doubleRoundRobin(orderedClubs, mirroredSecondLeg = true)
            for (fixture in fixtures) {
                divisionRounds[fixture.round - 1] += fixture.homeClubId to fixture.awayClubId
            }
        }
        require(divisionRounds.all { it.size == 15 }) {
            "divisionWeighted: rodada de divisão sem 15 jogos"
        }

        // Rodadas interdivisão: template permutado, ordem embaralhada por
        // temporada, mandos invertidos em temporada ímpar.
        val flipInterHome = seasonYear % 2 != 0
        val interRounds = MlsInterDivisionTemplate.ROUNDS.map { round ->
            round.map { (homeCode, awayCode) ->
                val home = clubOf(homeCode)
                val away = clubOf(awayCode)
                if (flipInterHome) away to home else home to away
            }
        }
        val interOrder = rng.stream("calendar:mls:rounds:$seasonYear")
            .shuffled(interRounds.indices.toList())

        val dates = CalendarPlanner.mlsRoundDates(seasonYear)
        val divisionIndexes = CalendarPlanner.mlsDivisionRoundIndexes(seasonYear)
        val result = mutableListOf<DatedFixture>()
        var divisionRoundCursor = 0
        var interRoundCursor = 0
        for (index in dates.indices) {
            val pairs: List<Pair<ClubId, ClubId>> = if (index in divisionIndexes) {
                divisionRounds[divisionRoundCursor++]
            } else {
                interRounds[interOrder[interRoundCursor++]]
            }
            for ((home, away) in pairs.sortedBy { it.first.value }) {
                result += DatedFixture(
                    fixture = Fixture(round = index + 1, homeClubId = home, awayClubId = away),
                    date = dates[index],
                )
            }
        }
        require(divisionRoundCursor == 10 && interRoundCursor == 24) {
            "divisionWeighted: contagem de rodadas não fechou"
        }
        require(result.size == 510) { "divisionWeighted: esperados 510 jogos" }
        return result
    }

    private fun oriented(round: Int, a: ClubId, b: ClubId, k: Int): Fixture =
        if (k % 2 == 1) {
            Fixture(round, homeClubId = a, awayClubId = b)
        } else {
            Fixture(round, homeClubId = b, awayClubId = a)
        }

    private fun requireValidClubs(clubIds: List<ClubId>) {
        require(clubIds.size >= 2) { "FixtureGenerator: mínimo de 2 clubes, veio ${clubIds.size}" }
        require(clubIds.size == clubIds.distinct().size) { "FixtureGenerator: clubes duplicados" }
    }
}
