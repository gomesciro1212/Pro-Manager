package com.kaiser.promanager.core.academy

import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.model.YouthOrigin
import com.kaiser.promanager.core.model.YouthPlayerState
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.rng.RngStream
import kotlin.math.roundToInt

/**
 * Geração determinística de um jovem de fornada.
 *
 * Tudo sai do stream "academy" do RNG da carreira, na ordem fixa deste
 * arquivo: mudar a ordem ou a quantidade de sorteios muda os jovens de
 * saves futuros (não quebra saves existentes, que guardam o jogador já
 * gerado em `CareerState.generatedPlayers`).
 *
 * Distribuição de potencial (conservadora, na calibração do documento-
 * mestre: 88+ raro, 90+ quase nunca):
 *
 * - Média por nível de academia: 67,5 / 70 / 72,5 / 75 / 77,5, ajustada
 *   por reputação (±0,9), investimento semanal (até +0,8) e qualidade do
 *   treinador de base (±0,8), com o ajuste total limitado a ±1,5.
 * - Dispersão Irwin–Hall (média de 3 uniformes) com amplitude 22:
 *   desvio-padrão ≈ 3,7 e cauda curta — academia média praticamente não
 *   produz 88+ pela curva base.
 * - "Talento geracional": com probabilidade 0,7%..2,3% (cresce com o
 *   nível), soma 5..10 ao potencial. É essa cauda que permite um 88+
 *   ocasional fora da elite, sem inflar a média.
 * - Teto duro de 92 e piso de 55 no potencial gerado.
 *
 * Resultado esperado (réplica analítica da distribuição): academia de
 * elite (nível 5, reputação alta, investimento alto) gera ≈1,6% de
 * potencial 88+ e ≈0,5% de 90+; academia média (nível 3) gera ≈0,05% e
 * ≈0,01%. No mundo inteiro, 88+ fica abaixo de 1% das fornadas.
 *
 * Overall de entrada é baixo de propósito: potencial menos uma distância
 * por idade (15 anos: 18..26; 16: 15..23; 17: 12..20), limitado a
 * 42..72 e sempre pelo menos 5 abaixo do potencial. Quem fecha essa
 * distância é treino + minutos, não a fornada.
 */
internal object YouthFactory {

    /** Jovem gerado completo, pronto para o motor inserir no estado. */
    internal data class GeneratedYouth(
        val base: PlayerBase,
        val careerState: PlayerCareerState,
        val youthState: YouthPlayerState,
        val age: Int,
    )

    private val positionWeights: List<Pair<Position, Int>> = listOf(
        Position.GK to 8,
        Position.RB to 7, Position.CB to 12, Position.LB to 7,
        Position.RWB to 4, Position.LWB to 4,
        Position.DM to 8, Position.CM to 10, Position.AM to 7,
        Position.RM to 5, Position.LM to 5,
        Position.RW to 7, Position.LW to 7, Position.CF to 4, Position.ST to 7,
    )

    private val secondaryOptions: Map<Position, List<Position>> = mapOf(
        Position.GK to emptyList(),
        Position.RB to listOf(Position.RWB, Position.CB),
        Position.CB to listOf(Position.DM, Position.RB, Position.LB),
        Position.LB to listOf(Position.LWB, Position.CB),
        Position.RWB to listOf(Position.RB, Position.RM),
        Position.LWB to listOf(Position.LB, Position.LM),
        Position.DM to listOf(Position.CM, Position.CB),
        Position.CM to listOf(Position.DM, Position.AM),
        Position.AM to listOf(Position.CM, Position.CF, Position.RW, Position.LW),
        Position.RM to listOf(Position.RW, Position.RWB),
        Position.LM to listOf(Position.LW, Position.LWB),
        Position.RW to listOf(Position.RM, Position.ST),
        Position.LW to listOf(Position.LM, Position.ST),
        Position.CF to listOf(Position.ST, Position.AM),
        Position.ST to listOf(Position.CF, Position.RW, Position.LW),
    )

    /** Países vizinhos para o jovem estrangeiro ocasional da fornada. */
    private val foreignPool: List<String> = listOf(
        "BRA", "ARG", "ENG", "ESP", "POR", "FRA", "GER", "ITA", "NED", "USA",
    )

    fun generate(
        stream: RngStream,
        playerId: PlayerId,
        clubId: ClubId,
        countryCode: String,
        reputation: Int,
        development: ClubDevelopmentState,
        seasonYear: Int,
    ): GeneratedYouth {
        val age = when (stream.nextInt(100)) {
            in 0 until 25 -> 15
            in 25 until 70 -> 16
            else -> 17
        }
        val position = pickPosition(stream)
        val potential = rollPotential(stream, reputation, development)
        val overall = rollOverall(stream, age, potential)
        val attributes = rollAttributes(stream, position, overall)
        val secondary = rollSecondary(stream, position)
        val nationality = if (stream.nextInt(100) < 80) {
            countryCode
        } else {
            stream.pick(foreignPool)
        }
        val name = rollName(stream, nationality)
        // Faixa estimada larga (12..21 de largura) contendo a verdade:
        // a base conhece o jovem, mas ninguém sabe o teto exato aos 16.
        val estimatedLow = (potential - (8 + stream.nextInt(6))).coerceIn(40, 83)
        val estimatedHigh = (potential + (4 + stream.nextInt(5)))
            .coerceIn(estimatedLow + 12, 95)
        val weeklyWage = youthWageEur(overall, development.academyLevel)
        val marketValue = youthMarketValueEur(overall, potential)

        val base = PlayerBase(
            id = playerId,
            name = name,
            age = age,
            nationalityCode = nationality,
            clubId = clubId,
            primaryPosition = position,
            secondaryPositions = secondary,
            overall = overall,
            potential = potential,
            marketValueEur = marketValue,
            weeklyWageEur = weeklyWage,
            attributes = attributes,
        )
        val careerState = PlayerCareerState(
            playerId = playerId,
            clubId = clubId,
            currentOverall = overall,
            currentPotential = potential,
            fitness = 100,
            morale = 55,
            form = 50,
            contract = ContractState(
                // Contrato de base de 3 temporadas, incluindo a corrente
                // (seasonYear é o ano em que a temporada termina).
                untilSeasonYear = seasonYear + 2,
                weeklyWageEur = weeklyWage,
            ),
            squadRole = SquadRole.YOUTH,
            // Formado no estilo do clube desde a base (documento-mestre 3.2).
            tacticalFamiliarity = 60,
            currentAttributes = attributes,
        )
        val youthState = YouthPlayerState(
            playerId = playerId,
            academyClubId = clubId,
            intakeSeasonYear = seasonYear,
            origin = YouthOrigin.GENERATED,
            status = YouthStatus.ACADEMY,
            estimatedPotentialLow = estimatedLow,
            estimatedPotentialHigh = estimatedHigh,
            careerExpectation = (35 + (potential - 65)).coerceIn(20, 85),
            professionalMinutes = 0,
            developmentScoreMilli = (450 + (potential - 70) * 5).coerceIn(300, 700),
        )
        return GeneratedYouth(base, careerState, youthState, age)
    }

    /**
     * Potencial interno de um jovem. Exposto ao motor/testes para a
     * distribuição ser cobrável em amostra grande sem montar carreira.
     */
    internal fun rollPotential(
        stream: RngStream,
        reputation: Int,
        development: ClubDevelopmentState,
    ): Int {
        val meanByLevel = when (development.academyLevel) {
            1 -> 67.5
            2 -> 70.0
            3 -> 72.5
            4 -> 75.0
            else -> 77.5
        }
        val reputationAdj = ((reputation - 60) * 0.03).coerceIn(-0.9, 0.9)
        val investmentAdj = when {
            development.academyInvestmentWeeklyEur >= 40_000L -> 0.8
            development.academyInvestmentWeeklyEur >= 20_000L -> 0.5
            development.academyInvestmentWeeklyEur >= 8_000L -> 0.25
            development.academyInvestmentWeeklyEur < 2_000L -> -0.4
            else -> 0.0
        }
        val coachAdj = ((development.youthCoachQuality - 60) * 0.02).coerceIn(-0.8, 0.8)
        val adjustment = (reputationAdj + investmentAdj + coachAdj).coerceIn(-1.5, 1.5)
        val irwinHall = (stream.nextDouble() + stream.nextDouble() + stream.nextDouble()) / 3.0
        var potential = (meanByLevel + adjustment + (irwinHall - 0.5) * 22.0).roundToInt()
        val generationalChance = 0.003 + 0.004 * development.academyLevel
        if (stream.nextChance(generationalChance)) {
            potential += 5 + stream.nextInt(6)
        }
        return potential.coerceIn(55, 92)
    }

    private fun rollOverall(stream: RngStream, age: Int, potential: Int): Int {
        val gap = when (age) {
            15 -> 18 + stream.nextInt(9)
            16 -> 15 + stream.nextInt(9)
            else -> 12 + stream.nextInt(9)
        }
        return (potential - gap).coerceIn(42, 72).coerceAtMost(potential - 5)
    }

    private fun pickPosition(stream: RngStream): Position {
        val total = positionWeights.sumOf { it.second }
        var roll = stream.nextInt(total)
        for ((position, weight) in positionWeights) {
            if (roll < weight) return position
            roll -= weight
        }
        return Position.CM
    }

    private fun rollSecondary(stream: RngStream, position: Position): Set<Position> {
        val options = secondaryOptions.getValue(position)
        if (options.isEmpty() || stream.nextInt(100) >= 40) return emptySet()
        return setOf(stream.pick(options))
    }

    /** Salário de base: centenas de euros, nunca salário de profissional. */
    internal fun youthWageEur(overall: Int, academyLevel: Int): Long =
        (300L + (overall - 40).coerceAtLeast(0) * 40L + academyLevel * 100L)
            .coerceIn(250L, 4_000L)

    /** Valor de mercado inicial modesto; quem precifica é o mercado. */
    internal fun youthMarketValueEur(overall: Int, potential: Int): Long {
        val overallPart = (overall - 40).coerceAtLeast(0).toLong()
        val potentialPart = (potential - 70).coerceAtLeast(0).toLong()
        return maxOf(10_000L, overallPart * overallPart * 800L +
            potentialPart * potentialPart * 15_000L)
    }

    private enum class Attr {
        FINISHING, PASSING, DRIBBLING, TACKLING, HEADING, CROSSING, TECHNIQUE,
        PACE, STAMINA, STRENGTH, AGILITY, JUMPING,
        VISION, POSITIONING, COMPOSURE, WORK_RATE, LEADERSHIP, DECISION_MAKING,
        REFLEXES, HANDLING, AERIAL_REACH, ONE_ON_ONE, DISTRIBUTION,
    }

    /** Deslocamento do atributo em relação ao overall, por linha/posição. */
    private fun offset(position: Position, attr: Attr): Int {
        val line = position.line
        return when (attr) {
            Attr.FINISHING -> when (line) {
                PositionLine.ATTACK -> 6
                PositionLine.MIDFIELD -> -4
                PositionLine.DEFENCE -> -14
                PositionLine.GOALKEEPER -> -30
            }
            Attr.PASSING -> when (line) {
                PositionLine.MIDFIELD -> 6
                PositionLine.DEFENCE -> 0
                PositionLine.ATTACK -> -2
                PositionLine.GOALKEEPER -> -12
            }
            Attr.DRIBBLING -> when (line) {
                PositionLine.ATTACK -> 6
                PositionLine.MIDFIELD -> 3
                PositionLine.DEFENCE -> -8
                PositionLine.GOALKEEPER -> -25
            }
            Attr.TACKLING -> when (line) {
                PositionLine.DEFENCE -> 7
                PositionLine.MIDFIELD -> 0
                PositionLine.ATTACK -> -14
                PositionLine.GOALKEEPER -> -25
            }
            Attr.HEADING -> when (position) {
                Position.CB, Position.CF, Position.ST -> 5
                Position.GK -> -20
                else -> -2
            }
            Attr.CROSSING -> when (position) {
                Position.RB, Position.LB, Position.RWB, Position.LWB,
                Position.RM, Position.LM, Position.RW, Position.LW -> 5
                Position.GK -> -25
                else -> -6
            }
            Attr.TECHNIQUE -> when (line) {
                PositionLine.MIDFIELD, PositionLine.ATTACK -> 4
                PositionLine.DEFENCE -> -3
                PositionLine.GOALKEEPER -> -15
            }
            Attr.PACE -> when (line) {
                PositionLine.ATTACK -> 6
                PositionLine.DEFENCE -> 2
                PositionLine.MIDFIELD -> 1
                PositionLine.GOALKEEPER -> -18
            }
            Attr.STAMINA -> when (line) {
                PositionLine.MIDFIELD -> 4
                PositionLine.GOALKEEPER -> -15
                else -> 0
            }
            // Jovem ainda sem corpo de profissional: força e impulsão abaixo.
            Attr.STRENGTH -> when (line) {
                PositionLine.DEFENCE -> 0
                PositionLine.GOALKEEPER -> -4
                else -> -6
            }
            Attr.AGILITY -> when (line) {
                PositionLine.ATTACK, PositionLine.GOALKEEPER -> 4
                else -> 0
            }
            Attr.JUMPING -> when (position) {
                Position.CB, Position.GK -> 2
                else -> -5
            }
            Attr.VISION -> when (position) {
                Position.AM, Position.CM, Position.DM -> 6
                Position.GK -> -10
                else -> -3
            }
            Attr.POSITIONING -> when (line) {
                PositionLine.DEFENCE -> 5
                PositionLine.GOALKEEPER -> 2
                else -> 0
            }
            Attr.COMPOSURE -> -4
            Attr.WORK_RATE -> 2
            Attr.LEADERSHIP -> -12
            Attr.DECISION_MAKING -> -6
            Attr.REFLEXES, Attr.HANDLING, Attr.AERIAL_REACH,
            Attr.ONE_ON_ONE, Attr.DISTRIBUTION -> 2
        }
    }

    private fun rollAttributes(
        stream: RngStream,
        position: Position,
        overall: Int,
    ): PlayerAttributes {
        fun attr(kind: Attr): Int =
            (overall + offset(position, kind) + stream.nextInt(13) - 6).coerceIn(20, 88)
        return PlayerAttributes(
            technical = TechnicalAttributes(
                finishing = attr(Attr.FINISHING),
                passing = attr(Attr.PASSING),
                dribbling = attr(Attr.DRIBBLING),
                tackling = attr(Attr.TACKLING),
                heading = attr(Attr.HEADING),
                crossing = attr(Attr.CROSSING),
                technique = attr(Attr.TECHNIQUE),
            ),
            physical = PhysicalAttributes(
                pace = attr(Attr.PACE),
                stamina = attr(Attr.STAMINA),
                strength = attr(Attr.STRENGTH),
                agility = attr(Attr.AGILITY),
                jumping = attr(Attr.JUMPING),
            ),
            mental = MentalAttributes(
                vision = attr(Attr.VISION),
                positioning = attr(Attr.POSITIONING),
                composure = attr(Attr.COMPOSURE),
                workRate = attr(Attr.WORK_RATE),
                leadership = attr(Attr.LEADERSHIP),
                decisionMaking = attr(Attr.DECISION_MAKING),
            ),
            goalkeeper = if (position == Position.GK) {
                GoalkeeperAttributes(
                    reflexes = attr(Attr.REFLEXES),
                    handling = attr(Attr.HANDLING),
                    aerialReach = attr(Attr.AERIAL_REACH),
                    oneOnOne = attr(Attr.ONE_ON_ONE),
                    distribution = attr(Attr.DISTRIBUTION),
                )
            } else {
                null
            },
        )
    }

    private fun rollName(stream: RngStream, nationalityCode: String): String {
        val (firstNames, lastNames) = namePool(nationalityCode)
        return stream.pick(firstNames) + " " + stream.pick(lastNames)
    }

    /** Nomes plausíveis por país do clube; país fora da tabela usa o genérico. */
    private fun namePool(countryCode: String): Pair<List<String>, List<String>> =
        when (countryCode) {
            "BRA" -> listOf(
                "Gabriel", "Lucas", "Matheus", "Pedro", "Rafael", "Thiago",
                "Vinícius", "Bruno", "Caio", "Diego", "Enzo", "Felipe",
                "Guilherme", "Henrique", "Igor", "João", "Kaique", "Leonardo",
                "Murilo", "Nathan", "Otávio", "Ruan", "Samuel", "Victor",
            ) to listOf(
                "Silva", "Santos", "Oliveira", "Souza", "Costa", "Pereira",
                "Almeida", "Ferreira", "Rodrigues", "Gomes", "Martins", "Araújo",
                "Barbosa", "Cardoso", "Dias", "Freitas", "Lima", "Melo",
                "Nascimento", "Pinto", "Ribeiro", "Rocha", "Teixeira", "Vieira",
            )
            "ENG" -> listOf(
                "Jack", "Harry", "Oliver", "George", "Leo", "Charlie",
                "Alfie", "Freddie", "Archie", "Henry", "Theo", "Arthur",
                "Finley", "Louie", "Jude", "Reuben", "Mason", "Logan",
                "Ethan", "Noah", "Lucas", "James", "Benjamin", "Elijah",
            ) to listOf(
                "Smith", "Jones", "Taylor", "Brown", "Williams", "Wilson",
                "Johnson", "Davies", "Robinson", "Wright", "Thompson", "White",
                "Hughes", "Edwards", "Green", "Hall", "Wood", "Harris",
                "Martin", "Clarke", "Lewis", "Walker", "Turner", "Hill",
            )
            "ESP" -> listOf(
                "Hugo", "Mateo", "Martín", "Lucas", "Leo", "Manuel",
                "Alejandro", "Pablo", "Álvaro", "Adrián", "Enzo", "Mario",
                "Diego", "Marcos", "Izan", "Javier", "Marco", "Álex",
                "Bruno", "Oliver", "Miguel", "Thiago", "Antonio", "Gonzalo",
            ) to listOf(
                "García", "Rodríguez", "González", "Fernández", "López", "Martínez",
                "Sánchez", "Pérez", "Gómez", "Martín", "Jiménez", "Ruiz",
                "Hernández", "Díaz", "Moreno", "Muñoz", "Álvarez", "Romero",
                "Alonso", "Gutiérrez", "Navarro", "Torres", "Domínguez", "Vázquez",
            )
            "GER" -> listOf(
                "Noah", "Matteo", "Elias", "Finn", "Leon", "Paul",
                "Luca", "Emil", "Felix", "Jonas", "Lukas", "Maximilian",
                "Ben", "Fynn", "Henry", "Milan", "Theo", "Anton",
                "David", "Simon", "Julian", "Moritz", "Tim", "Jan",
            ) to listOf(
                "Müller", "Schmidt", "Schneider", "Fischer", "Weber", "Meyer",
                "Wagner", "Becker", "Hoffmann", "Schulz", "Koch", "Bauer",
                "Richter", "Klein", "Wolf", "Neumann", "Schwarz", "Zimmermann",
                "Krüger", "Braun", "Hofmann", "Lange", "Werner", "Krause",
            )
            "ITA" -> listOf(
                "Leonardo", "Francesco", "Alessandro", "Lorenzo", "Mattia", "Andrea",
                "Gabriele", "Tommaso", "Riccardo", "Edoardo", "Federico", "Marco",
                "Luca", "Giovanni", "Matteo", "Simone", "Davide", "Stefano",
                "Antonio", "Giuseppe", "Paolo", "Roberto", "Nicola", "Fabio",
            ) to listOf(
                "Rossi", "Russo", "Ferrari", "Greco", "Marino", "Moretti",
                "Conti", "Bruno", "Mancini", "Costa", "Giordano", "Rizzo",
                "Lombardi", "Bianchi", "Barbieri", "Fontana", "Santoro", "Mariani",
                "Rinaldi", "Caruso", "Ferrara", "Gallo", "Martini", "Leone",
            )
            "FRA" -> listOf(
                "Gabriel", "Léo", "Raphaël", "Louis", "Maël", "Noah",
                "Jules", "Adam", "Arthur", "Lucas", "Hugo", "Marius",
                "Paul", "Antoine", "Ethan", "Nathan", "Théo", "Maxime",
                "Alexandre", "Clément", "Romain", "Quentin", "Kylian", "Enzo",
            ) to listOf(
                "Martin", "Bernard", "Dubois", "Thomas", "Robert", "Richard",
                "Petit", "Durand", "Leroy", "Moreau", "Simon", "Laurent",
                "Lefèvre", "Michel", "Garcia", "David", "Bertrand", "Roux",
                "Vincent", "Fournier", "Morel", "Girard", "André", "Lefebvre",
            )
            "POR" -> listOf(
                "João", "Martim", "Tomás", "Duarte", "Francisco", "Afonso",
                "Santiago", "Rodrigo", "Miguel", "Gabriel", "Rafael", "Diogo",
                "Tiago", "André", "Bruno", "Gonçalo", "Pedro", "Luís",
                "Henrique", "Vicente", "Salvador", "Lourenço", "Guilherme", "Mateus",
            ) to listOf(
                "Silva", "Santos", "Ferreira", "Pereira", "Oliveira", "Costa",
                "Rodrigues", "Martins", "Jesus", "Sousa", "Fernandes", "Gonçalves",
                "Gomes", "Lopes", "Marques", "Alves", "Almeida", "Ribeiro",
                "Pinto", "Carvalho", "Teixeira", "Moreira", "Correia", "Cardoso",
            )
            "NED" -> listOf(
                "Noah", "Sem", "Lucas", "Daan", "Finn", "Levi",
                "Luuk", "Milan", "Bram", "Jesse", "Thomas", "Thijs",
                "Sven", "Ties", "Stijn", "Ruben", "Tim", "Bas",
                "Koen", "Niels", "Joris", "Wouter", "Sander", "Pim",
            ) to listOf(
                "de Jong", "Jansen", "de Vries", "van den Berg", "van Dijk", "Bakker",
                "Janssen", "Visser", "Smit", "Meijer", "de Boer", "Mulder",
                "de Groot", "Bos", "Vos", "Peters", "Hendriks", "van Leeuwen",
                "Dekker", "Brouwer", "de Wit", "Dijkstra", "Smits", "de Graaf",
            )
            "ARG" -> listOf(
                "Mateo", "Benjamín", "Thiago", "Santino", "Bautista", "Lautaro",
                "Joaquín", "Valentino", "Felipe", "Lorenzo", "Dante", "Ian",
                "Bruno", "Alejo", "Gael", "Simón", "Tomás", "Facundo",
                "Agustín", "Ignacio", "Santiago", "Matías", "Franco", "Enzo",
            ) to listOf(
                "González", "Rodríguez", "Gómez", "Fernández", "López", "Díaz",
                "Martínez", "Pérez", "García", "Sánchez", "Romero", "Sosa",
                "Torres", "Álvarez", "Ruiz", "Ramírez", "Flores", "Acosta",
                "Benítez", "Medina", "Herrera", "Suárez", "Aguirre", "Pereyra",
            )
            "USA" -> listOf(
                "Liam", "Noah", "Oliver", "Elijah", "James", "William",
                "Benjamin", "Lucas", "Henry", "Theodore", "Jack", "Levi",
                "Alexander", "Jackson", "Mateo", "Daniel", "Michael", "Ethan",
                "Mason", "Logan", "Owen", "Caleb", "Isaac", "Ryan",
            ) to listOf(
                "Smith", "Johnson", "Williams", "Brown", "Jones", "Garcia",
                "Miller", "Davis", "Rodriguez", "Martinez", "Hernandez", "Lopez",
                "Gonzalez", "Wilson", "Anderson", "Thomas", "Taylor", "Moore",
                "Jackson", "Martin", "Lee", "Perez", "Thompson", "White",
            )
            else -> listOf(
                "Alex", "Daniel", "David", "Elias", "Gabriel", "Hugo",
                "Ivan", "Jonas", "Lucas", "Marco", "Mateo", "Niklas",
                "Oliver", "Paul", "Rafael", "Samuel", "Theo", "Victor",
                "Adam", "Bruno", "Felix", "Leon", "Martin", "Simon",
            ) to listOf(
                "Silva", "Novak", "Kovac", "Horvat", "Nagy", "Popov",
                "Ivanov", "Petrov", "Kowalski", "Nowak", "Svoboda", "Dvorak",
                "Fischer", "Weber", "Costa", "Santos", "Meyer", "Wagner",
                "Koch", "Bauer", "Richter", "Klein", "Wolf", "Neumann",
            )
        }
}
