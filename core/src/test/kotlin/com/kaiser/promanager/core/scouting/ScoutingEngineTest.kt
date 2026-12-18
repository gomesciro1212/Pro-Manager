package com.kaiser.promanager.core.scouting

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.PlayerKnowledgeState
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.ScoutMissionState
import com.kaiser.promanager.core.model.ScoutRecommendation
import com.kaiser.promanager.core.model.ScoutReportState
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.ScoutState
import com.kaiser.promanager.core.model.ScoutingState
import com.kaiser.promanager.core.model.ShortlistEntryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ScoutingEngineTest {

    private val monday = ScoutingTestWorld.MONDAY

    private fun hire(
        career: CareerState,
        clubId: Long = 1L,
        level: Int = 3,
        specialty: ScoutSpecialty = ScoutSpecialty.GENERAL,
        region: String = "BRA",
        years: Int = 2,
        date: GameDate = monday,
        name: String = "Olheiro Teste",
    ): Pair<CareerState, String> {
        val result = ScoutingTestWorld.success(
            ScoutingEngine.hireScout(
                career, date, ClubId(clubId), name, level, specialty, region, years,
            ),
        )
        return result.career to requireNotNull(result.scoutId)
    }

    private fun target(
        id: Long,
        clubId: Long? = 3L,
        overall: Int = 80,
        potential: Int = 88,
        age: Int = 22,
        position: Position = Position.ST,
        nationality: String = "BRA",
    ) = ScoutingTestWorld.playerState(id, clubId, overall, potential) to
        ScoutingTestWorld.playerBase(
            id, clubId, overall, potential, age, position, nationality,
        )

    // ------------------------------------------------------------------
    // Contratação, teto, demissão
    // ------------------------------------------------------------------

    @Test
    fun `salario por nivel especialidade e regiao`() {
        assertEquals(
            2_530L,
            ScoutingEngine.weeklyWageEur(3, ScoutSpecialty.ATTACKERS, "BRA"),
        )
        assertEquals(
            7_562L,
            ScoutingEngine.weeklyWageEur(5, ScoutSpecialty.TACTICAL_FIT, "WORLD"),
        )
        assertEquals(600L, ScoutingEngine.weeklyWageEur(1, ScoutSpecialty.GENERAL, "BRA"))
    }

    @Test
    fun `contratar valido e comandos invalidos nao mutam`() {
        val world = ScoutingTestWorld.world()
        val (career, scoutId) = hire(world.career, level = 4, specialty = ScoutSpecialty.YOUTH)
        val scout = career.development.scouting.scouts.getValue(scoutId)
        assertEquals(4, scout.level)
        assertEquals(ScoutingTestWorld.SEASON_YEAR + 1, scout.contractUntilSeasonYear)
        assertEquals(
            ScoutingEngine.weeklyWageEur(4, ScoutSpecialty.YOUTH, "BRA"),
            scout.weeklyWageEur,
        )

        val invalid = listOf(
            ScoutingEngine.hireScout(
                career, monday, ClubId(99L), "X", 3, ScoutSpecialty.GENERAL, "BRA", 2,
            ),
            ScoutingEngine.hireScout(
                career, monday, ClubId(1L), "X", 0, ScoutSpecialty.GENERAL, "BRA", 2,
            ),
            ScoutingEngine.hireScout(
                career, monday, ClubId(1L), "X", 6, ScoutSpecialty.GENERAL, "BRA", 2,
            ),
            ScoutingEngine.hireScout(
                career, monday, ClubId(1L), " ", 3, ScoutSpecialty.GENERAL, "BRA", 2,
            ),
            ScoutingEngine.hireScout(
                career, monday, ClubId(1L), "X", 3, ScoutSpecialty.GENERAL, "!!", 2,
            ),
            ScoutingEngine.hireScout(
                career, monday, ClubId(1L), "X", 3, ScoutSpecialty.GENERAL, "BRA", 0,
            ),
            ScoutingEngine.hireScout(
                career, monday, ClubId(1L), "X", 3, ScoutSpecialty.GENERAL, "BRA", 6,
            ),
        )
        for (result in invalid) {
            assertTrue(result is ScoutingResult.Failure)
        }
        assertEquals(1, career.development.scouting.scouts.size)
    }

    @Test
    fun `teto de olheiros vale para jogador e CPU`() {
        val world = ScoutingTestWorld.world()
        var career = world.career
        repeat(ScoutingEngine.MAX_SCOUTS_PER_CLUB) { index ->
            career = hire(career, clubId = 2L, name = "CPU $index").first
        }
        val ninth = ScoutingEngine.hireScout(
            career, monday, ClubId(2L), "Extra", 3, ScoutSpecialty.GENERAL, "BRA", 2,
        )
        assertTrue(ninth is ScoutingResult.Failure)
        assertEquals(
            ScoutingEngine.MAX_SCOUTS_PER_CLUB,
            career.development.scouting.scouts.values.count { it.clubId == ClubId(2L) },
        )
    }

    @Test
    fun `demitir exige missao cancelada e clube certo`() {
        val world = ScoutingTestWorld.world()
        val (career, scoutId) = hire(world.career)
        val started = ScoutingTestWorld.success(
            ScoutingEngine.startMission(
                career, monday, ClubId(1L), scoutId, "BRA",
                Position.ST, ScoutSpecialty.ATTACKERS, 14,
            ),
        )
        val busy = ScoutingEngine.fireScout(started.career, ClubId(1L), scoutId)
        assertTrue(
            (busy as ScoutingResult.Failure).error is ScoutingError.ScoutBusy,
        )
        val wrongClub = ScoutingEngine.fireScout(started.career, ClubId(2L), scoutId)
        assertTrue(
            (wrongClub as ScoutingResult.Failure).error is ScoutingError.ScoutNotInClub,
        )
        val cancelled = ScoutingTestWorld.success(
            ScoutingEngine.cancelMission(
                started.career, ClubId(1L), requireNotNull(started.missionId),
            ),
        )
        val fired = ScoutingTestWorld.success(
            ScoutingEngine.fireScout(cancelled.career, ClubId(1L), scoutId),
        )
        assertTrue(fired.career.development.scouting.scouts.isEmpty())
    }

    @Test
    fun `custo semanal no ledger uma vez por semana`() {
        val world = ScoutingTestWorld.world()
        val (career, scoutId) = hire(world.career, level = 3)
        val wage = career.development.scouting.scouts.getValue(scoutId).weeklyWageEur
        val balanceBefore = career.clubs.getValue(ClubId(1L)).balanceEur

        var result = ScoutingEngine.processDay(
            career, monday, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        val entries = result.financeLedger.filter { it.type == FinanceEntryType.SCOUT_WAGES }
        assertEquals(1, entries.size)
        assertEquals(-wage, entries.single().amountEur)
        assertEquals(
            balanceBefore - wage,
            result.clubs.getValue(ClubId(1L)).balanceEur,
        )

        // Mesma data de novo: idempotente, carreira idêntica.
        val repeated = ScoutingEngine.processDay(
            result, monday, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        assertEquals(result, repeated)

        // Segunda seguinte cobra de novo, uma vez.
        result = ScoutingEngine.processDay(
            result, monday.plusDays(7), world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        assertEquals(
            2,
            result.financeLedger.count { it.type == FinanceEntryType.SCOUT_WAGES },
        )
        assertEquals(
            balanceBefore - 2 * wage,
            result.clubs.getValue(ClubId(1L)).balanceEur,
        )
    }

    @Test
    fun `contrato vencido remove olheiro`() {
        val world = ScoutingTestWorld.world()
        val (career, _) = hire(world.career, years = 1)
        var result = ScoutingEngine.processDay(
            career, monday, world.playerBases, world.clubBases,
        )
        result = ScoutingEngine.processDay(
            result, GameDate(2027, 7, 1), world.playerBases, world.clubBases,
        )
        assertTrue(result.development.scouting.scouts.isEmpty())
    }

    // ------------------------------------------------------------------
    // Busca pública e estimativas sem observação
    // ------------------------------------------------------------------

    @Test
    fun `busca publica expoe so informacao publica e overall exato`() {
        val star = ScoutingTestWorld.playerState(901L, 3L, overall = 78, potential = 95) to
            ScoutingTestWorld.playerBase(
                901L, 3L, overall = 70, potential = 95, age = 21,
                position = Position.ST, nationality = "BRA", attributeLevel = 95,
                name = "Estrela Oculta",
            )
        val world = ScoutingTestWorld.world(extraPlayers = listOf(star))
        val results = ScoutingEngine.publicSearch(
            world.career, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
            PublicSearchFilter(
                position = Position.ST, regionCode = "BRA",
                excludeClubId = ClubId(1L), nameQuery = "estrela",
            ),
        )
        assertEquals(1, results.size)
        assertEquals(78, results.single().overall)
        assertEquals(ClubId(3L), results.single().clubId)

        val fieldNames = PublicPlayerView::class.java.declaredFields.map { it.name }
        assertFalse("potential" in fieldNames)
        assertFalse(fieldNames.any { it.contains("attribute", ignoreCase = true) })
        assertFalse(fieldNames.any { it.contains("estimated", ignoreCase = true) })
    }

    @Test
    fun `busca por regiao usa pais da liga do clube`() {
        val foreigner = target(
            902L, clubId = 3L, nationality = "FRA", position = Position.CM,
        )
        val world = ScoutingTestWorld.world(extraPlayers = listOf(foreigner))
        val clubBases = world.clubBases + (
            ClubId(3L) to ScoutingTestWorld.clubBase(3L, leagueId = 2L)
            )
        val inEngland = ScoutingEngine.publicSearch(
            world.career, world.playerBases, clubBases,
            ScoutingTestWorld.leagueBases,
            PublicSearchFilter(regionCode = "ENG"),
        )
        assertTrue(inEngland.any { it.playerId == PlayerId(902L) })
        val inBrazil = ScoutingEngine.publicSearch(
            world.career, world.playerBases, clubBases,
            ScoutingTestWorld.leagueBases,
            PublicSearchFilter(regionCode = "BRA", nameQuery = "Jogador 902"),
        )
        assertTrue(inBrazil.isEmpty())
    }

    @Test
    fun `estimativa sem observacao e larga e nao revela verdade`() {
        val world = ScoutingTestWorld.world(extraPlayers = listOf(target(901L)))
        val estimate = ScoutingEngine.estimateFor(
            world.career, ClubId(1L), PlayerId(901L), world.playerBases,
        )
        assertNotNull(estimate)
        requireNotNull(estimate)
        assertEquals(80, estimate.overall)
        assertEquals(0, estimate.knowledgeMilli)
        assertTrue(
            estimate.estimatedPotential.width >= ScoutingEngine.minPotentialWidth(0),
        )
        assertEquals(24, ScoutingEngine.minPotentialWidth(0))
        assertTrue(estimate.confidence <= ScoutingEngine.maxConfidence(0))
        assertTrue(
            estimate.estimatedAttributes.values.all {
                it.width >= ScoutingEngine.minAttributeWidth(0)
            },
        )
        assertNull(
            ScoutingEngine.estimateFor(
                world.career, ClubId(99L), PlayerId(901L), world.playerBases,
            ),
        )
    }

    @Test
    fun `prior publico de potencial segue a media medida da base por idade`() {
        // Réplica analítica sobre a base v1 (tools/replica_olheiro.py):
        // potencial-overall médio por faixa etária é
        // 13,8/11,3/9,0/6,5/3,6/1,0/0,1; o centro sem observação deve
        // ficar nessa média (viés determinístico zera no agregado).
        val ages = listOf(18 to 14, 20 to 11, 22 to 9, 24 to 6, 27 to 4, 30 to 1, 33 to 0)
        var nextId = 2000L
        val extras = ages.flatMap { (age, _) ->
            (0 until 60).map {
                target(nextId++, overall = 70, potential = 70, age = age)
            }
        }
        val world = ScoutingTestWorld.world(extraPlayers = extras)
        var id = 2000L
        for ((age, bonus) in ages) {
            var sum = 0.0
            repeat(60) {
                val estimate = requireNotNull(
                    ScoutingEngine.estimateFor(
                        world.career, ClubId(1L), PlayerId(id++), world.playerBases,
                    ),
                )
                sum += (estimate.estimatedPotential.low +
                    estimate.estimatedPotential.high) / 2.0
            }
            val meanCenter = sum / 60
            assertTrue(
                "idade $age: centro médio $meanCenter, esperado ~${70 + bonus}",
                abs(meanCenter - (70 + bonus)) <= 1.5,
            )
        }
    }

    @Test
    fun `prior de atributo por posicao segue a regressao medida sem vazar verdade`() {
        // Réplica analítica sobre a base v1 (tools/replica_olheiro.py,
        // n=4.431): prior = regressão por grupo de posição sobre o
        // overall exato, 75% primária + 25% secundárias públicas. Com
        // overall 80 os centros esperados abaixo são os priors medidos;
        // o viés determinístico zera no agregado de 60 ids por caso.
        // A verdade sintética é 20 para metade e 95 para a outra metade:
        // sem observação, as faixas têm de ser idênticas par a par.
        data class Case(
            val position: Position,
            val secondary: Set<Position>,
            val attribute: String,
            val expectedPrior: Int,
        )
        val cases = listOf(
            Case(Position.CB, emptySet(), "finishing", 43),
            Case(Position.ST, emptySet(), "finishing", 84),
            Case(Position.ST, setOf(Position.LW), "finishing", 83),
            Case(Position.GK, emptySet(), "finishing", 13),
            Case(Position.GK, emptySet(), "reflexes", 81),
            Case(Position.RB, emptySet(), "pace", 84),
            Case(Position.RW, emptySet(), "tackling", 41),
            Case(Position.AM, emptySet(), "vision", 87),
        )
        var nextId = 3000L
        val extras = cases.flatMap { case ->
            (0 until 60).map { index ->
                val id = nextId++
                val truth = if (index % 2 == 0) 20 else 95
                ScoutingTestWorld.playerState(
                    id, clubId = 3L, overall = 80, potential = 80,
                ) to ScoutingTestWorld.playerBase(
                    id, clubId = 3L, overall = 80, potential = 80,
                    position = case.position, attributeLevel = truth,
                ).copy(secondaryPositions = case.secondary)
            }
        }
        val world = ScoutingTestWorld.world(extraPlayers = extras)
        var id = 3000L
        for (case in cases) {
            var sum = 0.0
            var previousRange: EstimateRange? = null
            repeat(60) { index ->
                val estimate = requireNotNull(
                    ScoutingEngine.estimateFor(
                        world.career, ClubId(1L), PlayerId(id++),
                        world.playerBases,
                    ),
                )
                assertEquals(80, estimate.overall)
                assertEquals(0, estimate.knowledgeMilli)
                val range = estimate.estimatedAttributes.getValue(case.attribute)
                if (index % 2 == 1) {
                    // Mesmo id público muda só a verdade sintética entre
                    // ids vizinhos; a igualdade cobrada é do centro no
                    // agregado, e a faixa larga nunca colapsa no prior.
                    assertTrue(range.width >= ScoutingEngine.minAttributeWidth(0))
                }
                previousRange = range
                sum += (range.low + range.high) / 2.0
            }
            assertNotNull(previousRange)
            val meanCenter = sum / 60
            assertTrue(
                "${case.position}/${case.attribute}: centro médio " +
                    "$meanCenter, esperado ~${case.expectedPrior}",
                abs(meanCenter - case.expectedPrior) <= 1.5,
            )
        }

        // Sem observação, verdade diferente com o mesmo overall e as
        // mesmas posições públicas produz a mesma faixa para o mesmo id
        // de jogador em dois mundos: o prior não lê atributo verdadeiro.
        fun estimateWithTruth(truth: Int): Map<String, EstimateRange> {
            val player = ScoutingTestWorld.playerState(
                3999L, clubId = 3L, overall = 80, potential = 80,
            ) to ScoutingTestWorld.playerBase(
                3999L, clubId = 3L, overall = 80, potential = 80,
                position = Position.CB, attributeLevel = truth,
            )
            val truthWorld = ScoutingTestWorld.world(extraPlayers = listOf(player))
            return requireNotNull(
                ScoutingEngine.estimateFor(
                    truthWorld.career, ClubId(1L), PlayerId(3999L),
                    truthWorld.playerBases,
                ),
            ).estimatedAttributes
        }
        assertEquals(estimateWithTruth(20), estimateWithTruth(95))
    }

    // ------------------------------------------------------------------
    // Precisão: largura mínima, olheiro melhor, especialidade, decaimento
    // ------------------------------------------------------------------

    @Test
    fun `faixa nunca abaixo da largura minima nem confianca acima do teto`() {
        val world = ScoutingTestWorld.world(extraPlayers = listOf(target(901L)))
        var (career, scoutId) = hire(world.career, level = 4)
        var previousK = -1
        for (day in 0 until 20) {
            career = ScoutingTestWorld.success(
                ScoutingEngine.observePlayer(
                    career, monday.plusDays(day), ClubId(1L), scoutId,
                    PlayerId(901L), world.playerBases,
                ),
            ).career
            val estimate = requireNotNull(
                ScoutingEngine.estimateFor(
                    career, ClubId(1L), PlayerId(901L), world.playerBases,
                ),
            )
            assertTrue(estimate.knowledgeMilli > previousK)
            previousK = estimate.knowledgeMilli
            assertTrue(
                estimate.estimatedPotential.width >=
                    ScoutingEngine.minPotentialWidth(estimate.knowledgeMilli),
            )
            assertTrue(
                estimate.estimatedAttributes.values.all {
                    it.width >= ScoutingEngine.minAttributeWidth(estimate.knowledgeMilli)
                },
            )
            assertTrue(
                estimate.confidence <=
                    ScoutingEngine.maxConfidence(estimate.knowledgeMilli),
            )
        }
    }

    @Test
    fun `olheiro melhor erra menos no agregado deterministico`() {
        val targets = (0 until 40).map { index ->
            val id = 1000L + index
            val potential = 68 + (index * 7) % 28
            target(id, overall = 70, potential = potential, age = 20)
        }
        val world = ScoutingTestWorld.world(extraPlayers = targets)
        var career = world.career
        val (afterWeak, weakScout) = hire(
            career, clubId = 1L, level = 1, region = "WORLD", name = "Fraco",
        )
        career = afterWeak
        val (afterStrong, strongScout) = hire(
            career, clubId = 2L, level = 5, region = "WORLD", name = "Forte",
        )
        career = afterStrong
        for (day in 0 until 10) {
            for ((state, _) in targets) {
                career = ScoutingTestWorld.success(
                    ScoutingEngine.observePlayer(
                        career, monday.plusDays(day), ClubId(1L), weakScout,
                        state.playerId, world.playerBases,
                    ),
                ).career
                career = ScoutingTestWorld.success(
                    ScoutingEngine.observePlayer(
                        career, monday.plusDays(day), ClubId(2L), strongScout,
                        state.playerId, world.playerBases,
                    ),
                ).career
            }
        }
        fun totalError(clubId: Long): Double = targets.sumOf { (state, _) ->
            val estimate = requireNotNull(
                ScoutingEngine.estimateFor(
                    career, ClubId(clubId), state.playerId, world.playerBases,
                ),
            )
            abs(estimate.estimatedPotential.midpoint - state.currentPotential)
        }
        val weakError = totalError(1L)
        val strongError = totalError(2L)
        assertTrue(
            "forte=$strongError fraco=$weakError",
            strongError < weakError * 0.8,
        )
    }

    @Test
    fun `especialidade compativel acumula conhecimento mais rapido`() {
        val young = target(901L, age = 20)
        val world = ScoutingTestWorld.world(extraPlayers = listOf(young))
        var career = world.career
        val (afterYouth, youthScout) = hire(
            career, clubId = 1L, level = 3, specialty = ScoutSpecialty.YOUTH,
        )
        career = afterYouth
        val (afterGeneral, generalScout) = hire(
            career, clubId = 2L, level = 3, specialty = ScoutSpecialty.GENERAL,
        )
        career = afterGeneral
        career = ScoutingTestWorld.success(
            ScoutingEngine.observePlayer(
                career, monday, ClubId(1L), youthScout, PlayerId(901L),
                world.playerBases,
            ),
        ).career
        career = ScoutingTestWorld.success(
            ScoutingEngine.observePlayer(
                career, monday, ClubId(2L), generalScout, PlayerId(901L),
                world.playerBases,
            ),
        ).career
        val youthK = requireNotNull(
            ScoutingEngine.estimateFor(career, ClubId(1L), PlayerId(901L), world.playerBases),
        ).knowledgeMilli
        val generalK = requireNotNull(
            ScoutingEngine.estimateFor(career, ClubId(2L), PlayerId(901L), world.playerBases),
        ).knowledgeMilli
        assertTrue("youth=$youthK general=$generalK", youthK > generalK)
    }

    @Test
    fun `decaimento sem observar alarga a faixa e derruba confianca`() {
        val world = ScoutingTestWorld.world(extraPlayers = listOf(target(901L)))
        var (career, scoutId) = hire(world.career, level = 5)
        for (day in 0 until 14) {
            career = ScoutingTestWorld.success(
                ScoutingEngine.observePlayer(
                    career, monday.plusDays(day), ClubId(1L), scoutId,
                    PlayerId(901L), world.playerBases,
                ),
            ).career
        }
        val before = requireNotNull(
            ScoutingEngine.estimateFor(career, ClubId(1L), PlayerId(901L), world.playerBases),
        )
        var result = ScoutingEngine.processDay(
            career, monday.plusDays(13), world.playerBases, world.clubBases,
        )
        result = ScoutingEngine.processDay(
            result, monday.plusDays(13 + 90), world.playerBases, world.clubBases,
        )
        val after = requireNotNull(
            ScoutingEngine.estimateFor(result, ClubId(1L), PlayerId(901L), world.playerBases),
        )
        assertTrue(after.knowledgeMilli < before.knowledgeMilli)
        assertTrue(
            "antes=${before.estimatedPotential.width} depois=${after.estimatedPotential.width}",
            after.estimatedPotential.width > before.estimatedPotential.width,
        )
        assertTrue(after.confidence < before.confidence)
        assertTrue(
            after.estimatedPotential.width >=
                ScoutingEngine.minPotentialWidth(after.knowledgeMilli),
        )
    }

    @Test
    fun `observacao longa converge e faixa contem a verdade`() {
        val world = ScoutingTestWorld.world(
            extraPlayers = listOf(target(555L, overall = 70, potential = 88, age = 20)),
        )
        var (career, scoutId) = hire(world.career, level = 5)
        for (day in 0 until 60) {
            career = ScoutingTestWorld.success(
                ScoutingEngine.observePlayer(
                    career, monday.plusDays(day), ClubId(1L), scoutId,
                    PlayerId(555L), world.playerBases,
                ),
            ).career
        }
        val estimate = requireNotNull(
            ScoutingEngine.estimateFor(career, ClubId(1L), PlayerId(555L), world.playerBases),
        )
        assertTrue(estimate.estimatedPotential.width <= 4)
        assertTrue(88 in estimate.estimatedPotential.low..estimate.estimatedPotential.high)
        assertTrue(estimate.confidence >= 90)
    }

    @Test
    fun `observar invalido nao muta`() {
        val world = ScoutingTestWorld.world(extraPlayers = listOf(target(901L)))
        val (career, scoutId) = hire(world.career)
        val ownPlayer = world.career.players.values.first { it.clubId == ClubId(1L) }
        val results = listOf(
            ScoutingEngine.observePlayer(
                career, monday, ClubId(1L), scoutId, ownPlayer.playerId,
                world.playerBases,
            ),
            ScoutingEngine.observePlayer(
                career, monday, ClubId(1L), scoutId, PlayerId(424242L),
                world.playerBases,
            ),
            ScoutingEngine.observePlayer(
                career, monday, ClubId(2L), scoutId, PlayerId(901L),
                world.playerBases,
            ),
        )
        for (result in results) assertTrue(result is ScoutingResult.Failure)
        assertTrue(career.development.scouting.knowledge.isEmpty())

        val observed = ScoutingTestWorld.success(
            ScoutingEngine.observePlayer(
                career, monday, ClubId(1L), scoutId, PlayerId(901L),
                world.playerBases,
            ),
        ).career
        val again = ScoutingEngine.observePlayer(
            observed, monday, ClubId(1L), scoutId, PlayerId(901L), world.playerBases,
        )
        assertTrue(
            (again as ScoutingResult.Failure).error is ScoutingError.AlreadyObservedToday,
        )
    }

    // ------------------------------------------------------------------
    // Missões e relatórios
    // ------------------------------------------------------------------

    @Test
    fun `missao descobre so alvo coerente e conclui com relatorios`() {
        val extras = listOf(
            target(901L, overall = 85, potential = 90, age = 22),
            target(902L, position = Position.CB),
            target(903L, clubId = null, nationality = "ENG"),
            target(904L, clubId = 1L),
        )
        val world = ScoutingTestWorld.world(extraPlayers = extras)
        val (career, scoutId) = hire(
            world.career, level = 3, specialty = ScoutSpecialty.ATTACKERS,
        )
        val started = ScoutingTestWorld.success(
            ScoutingEngine.startMission(
                career, monday, ClubId(1L), scoutId, "BRA",
                Position.ST, ScoutSpecialty.ATTACKERS, 14,
            ),
        )
        var result = ScoutingEngine.processDay(
            started.career, monday, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        result = ScoutingEngine.processDay(
            result, monday.plusDays(13), world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        val mission = result.development.scouting.missions
            .getValue(requireNotNull(started.missionId))
        assertTrue(mission.completed)
        assertTrue(PlayerId(901L) in mission.targetPlayerIds)
        assertFalse(PlayerId(902L) in mission.targetPlayerIds)
        assertFalse(PlayerId(903L) in mission.targetPlayerIds)
        assertFalse(PlayerId(904L) in mission.targetPlayerIds)
        for (targetId in mission.targetPlayerIds) {
            val base = world.playerBases.getValue(targetId)
            val state = result.players.getValue(targetId)
            assertTrue(state.clubId != ClubId(1L))
            assertEquals(Position.ST, base.primaryPosition)
        }
        val reports = result.development.scouting.reports
            .filter { it.clubId == ClubId(1L) }
        assertTrue(reports.isNotEmpty())
        val starReport = reports.first { it.playerId == PlayerId(901L) }
        assertEquals(85, starReport.overall)
        assertTrue(starReport.confidence > 0)
        assertTrue(starReport.presetFit in 0..100)
        assertTrue(starReport.summary.contains("potencial estimado"))
        assertTrue(
            starReport.estimatedPotential.width >=
                ScoutingEngine.minPotentialWidth(
                    requireNotNull(
                        ScoutingEngine.estimateFor(
                            result, ClubId(1L), PlayerId(901L), world.playerBases,
                        ),
                    ).knowledgeMilli,
                ),
        )
    }

    @Test
    fun `missao invalida nao muta`() {
        val world = ScoutingTestWorld.world()
        val (career, scoutId) = hire(world.career)
        val started = ScoutingTestWorld.success(
            ScoutingEngine.startMission(
                career, monday, ClubId(1L), scoutId, "BRA", null,
                ScoutSpecialty.GENERAL, 14,
            ),
        )
        val results = listOf(
            ScoutingEngine.startMission(
                started.career, monday, ClubId(1L), scoutId, "BRA", null,
                ScoutSpecialty.GENERAL, 14,
            ),
            ScoutingEngine.startMission(
                career, monday, ClubId(1L), "scout-999", "BRA", null,
                ScoutSpecialty.GENERAL, 14,
            ),
            ScoutingEngine.startMission(
                career, monday, ClubId(99L), scoutId, "BRA", null,
                ScoutSpecialty.GENERAL, 14,
            ),
            ScoutingEngine.startMission(
                career, monday, ClubId(1L), scoutId, "BRA", null,
                ScoutSpecialty.GENERAL, 3,
            ),
            ScoutingEngine.startMission(
                career, monday, ClubId(1L), scoutId, "!!", null,
                ScoutSpecialty.GENERAL, 14,
            ),
        )
        for (result in results) assertTrue(result is ScoutingResult.Failure)
        assertEquals(1, started.career.development.scouting.missions.size)
        assertTrue(career.development.scouting.missions.isEmpty())
    }

    @Test
    fun `relatorio exige observacao previa`() {
        val world = ScoutingTestWorld.world(extraPlayers = listOf(target(901L)))
        val (career, scoutId) = hire(world.career, level = 5)
        val without = ScoutingEngine.requestReport(
            career, monday, ClubId(1L), scoutId, PlayerId(901L), world.playerBases,
        )
        assertTrue(
            (without as ScoutingResult.Failure).error is ScoutingError.NoKnowledge,
        )
        var observed = career
        for (day in 0 until 10) {
            observed = ScoutingTestWorld.success(
                ScoutingEngine.observePlayer(
                    observed, monday.plusDays(day), ClubId(1L), scoutId,
                    PlayerId(901L), world.playerBases,
                ),
            ).career
        }
        val report = ScoutingTestWorld.success(
            ScoutingEngine.requestReport(
                observed, monday.plusDays(10), ClubId(1L), scoutId,
                PlayerId(901L), world.playerBases,
            ),
        )
        val stored = report.career.development.scouting.reports.single()
        assertEquals(80, stored.overall)
        assertTrue(stored.summary.isNotBlank())
    }

    @Test
    fun `processDay em lote igual a passo diario`() {
        val world = ScoutingTestWorld.world(extraPlayers = listOf(target(901L)))
        val (career, scoutId) = hire(world.career, level = 3)
        val started = ScoutingTestWorld.success(
            ScoutingEngine.startMission(
                career, monday, ClubId(1L), scoutId, "BRA",
                Position.ST, ScoutSpecialty.ATTACKERS, 14,
            ),
        ).career

        var batch = ScoutingEngine.processDay(
            started, monday, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        batch = ScoutingEngine.processDay(
            batch, monday.plusDays(14), world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        var daily = started
        for (day in 0..14) {
            daily = ScoutingEngine.processDay(
                daily, monday.plusDays(day), world.playerBases, world.clubBases,
                ScoutingTestWorld.leagueBases,
            )
        }
        assertEquals(batch, daily)
    }

    // ------------------------------------------------------------------
    // Shortlist e comparação
    // ------------------------------------------------------------------

    @Test
    fun `shortlist adicionar remover prioridade e invalidos`() {
        val extras = listOf(target(901L), target(902L, position = Position.CM))
        val world = ScoutingTestWorld.world(extraPlayers = extras)
        var career = world.career
        career = ScoutingTestWorld.success(
            ScoutingEngine.addToShortlist(career, monday, ClubId(1L), PlayerId(901L), 5),
        ).career
        career = ScoutingTestWorld.success(
            ScoutingEngine.addToShortlist(career, monday, ClubId(1L), PlayerId(902L), 2),
        ).career
        val rows = ScoutingEngine.shortlistRows(career, ClubId(1L), world.playerBases)
        assertEquals(listOf(PlayerId(901L), PlayerId(902L)), rows.map { it.playerId })
        assertEquals(5, rows.first().shortlistPriority)

        val ownPlayer = career.players.values.first { it.clubId == ClubId(1L) }
        val invalid = listOf(
            ScoutingEngine.addToShortlist(career, monday, ClubId(1L), PlayerId(901L), 3),
            ScoutingEngine.addToShortlist(career, monday, ClubId(1L), PlayerId(903L), 3),
            ScoutingEngine.addToShortlist(
                career, monday, ClubId(1L), ownPlayer.playerId, 3,
            ),
            ScoutingEngine.setShortlistPriority(career, ClubId(1L), PlayerId(901L), 0),
            ScoutingEngine.setShortlistPriority(career, ClubId(1L), PlayerId(901L), 6),
            ScoutingEngine.removeFromShortlist(career, ClubId(1L), PlayerId(903L)),
        )
        for (result in invalid) assertTrue(result is ScoutingResult.Failure)
        assertEquals(2, career.development.scouting.shortlist.size)

        career = ScoutingTestWorld.success(
            ScoutingEngine.setShortlistPriority(career, ClubId(1L), PlayerId(902L), 5),
        ).career
        career = ScoutingTestWorld.success(
            ScoutingEngine.removeFromShortlist(career, ClubId(1L), PlayerId(901L)),
        ).career
        assertEquals(1, career.development.scouting.shortlist.size)
    }

    @Test
    fun `comparacao usa so estimativas`() {
        val extras = listOf(
            target(901L, overall = 80, potential = 84),
            target(902L, overall = 70, potential = 95, age = 19),
        )
        val world = ScoutingTestWorld.world(extraPlayers = extras)
        var (career, scoutId) = hire(world.career, level = 5)
        for (day in 0 until 14) {
            career = ScoutingTestWorld.success(
                ScoutingEngine.observePlayer(
                    career, monday.plusDays(day), ClubId(1L), scoutId,
                    PlayerId(901L), world.playerBases,
                ),
            ).career
        }
        val rows = ScoutingEngine.compare(
            career, ClubId(1L), listOf(PlayerId(902L), PlayerId(901L)),
            world.playerBases,
        )
        assertEquals(2, rows.size)
        assertEquals(rows.sortedByDescending { it.score }.map { it.playerId },
            rows.map { it.playerId })
        for (row in rows) {
            val potentialMidMilli =
                (row.estimatedPotential.low + row.estimatedPotential.high) * 500
            val potentialScore = ((potentialMidMilli - 45_000) / 500).coerceIn(0, 100)
            val expectedScore =
                (potentialScore * 45 + row.presetFit * 35 + row.confidence * 20) / 100
            assertEquals(expectedScore, row.score)
            assertTrue(
                row.estimatedPotential.width >=
                    ScoutingEngine.minPotentialWidth(row.knowledgeMilli),
            )
        }
        // O não observado entra com faixa larga, mesmo com potencial real 95.
        val unobserved = rows.first { it.playerId == PlayerId(902L) }
        assertEquals(0, unobserved.observations)
        assertTrue(unobserved.estimatedPotential.width >= 24)

        val fieldNames = ComparisonRow::class.java.declaredFields.map { it.name }
        assertFalse("potential" in fieldNames)
        assertFalse(fieldNames.any { it.contains("attribute", ignoreCase = true) })
    }

    // ------------------------------------------------------------------
    // IA: planejamento, conhecimento próprio, interesse, mesmo mercado
    // ------------------------------------------------------------------

    @Test
    fun `IA planeja contrata e acumula conhecimento proprio`() {
        val world = ScoutingTestWorld.world(
            reputations = mapOf(2L to 90, 3L to 40),
        )
        // Planejamento é diário e cada clube/olheiro age no slot
        // semanal dele: em 14 dias os dois clubes da CPU contratam
        // (clube 2, alvo 4, pode contratar na segunda semana também)
        // e os olheiros entram em missão no slot deles.
        fun planTwoWeeks(): CareerState {
            var planned = world.career
            for (day in 0 until 14) {
                planned = ScoutingEngine.planAiScouting(
                    planned, monday.plusDays(day), world.playerBases,
                    world.clubBases, ScoutingTestWorld.leagueBases,
                )
            }
            return planned
        }
        val planned = planTwoWeeks()
        val scouts = planned.development.scouting.scouts.values
        assertTrue(scouts.count { it.clubId == ClubId(2L) } >= 1)
        assertEquals(1, scouts.count { it.clubId == ClubId(3L) })
        assertEquals(0, scouts.count { it.clubId == ClubId(1L) })
        assertTrue(planned.development.scouting.missions.isNotEmpty())

        // Determinístico: planejar de novo do mesmo estado dá o mesmo mundo.
        assertEquals(planned, planTwoWeeks())

        var result = ScoutingEngine.processDay(
            planned, monday, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        result = ScoutingEngine.processDay(
            result, monday.plusDays(27), world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        val knowledge = result.development.scouting.knowledge.values
        assertTrue(knowledge.any { it.clubId == ClubId(2L) && it.observations > 0 })
        assertTrue(knowledge.any { it.clubId == ClubId(3L) && it.observations > 0 })
        // Salário dos olheiros da CPU também sai pelo ledger.
        assertTrue(
            result.financeLedger.any {
                it.type == FinanceEntryType.SCOUT_WAGES && it.clubId == ClubId(2L)
            },
        )
    }

    @Test
    fun `interesse da IA nasce do conhecimento e negocia pelo mesmo mercado`() {
        val star = target(901L, overall = 84, potential = 90, age = 23)
        val world = ScoutingTestWorld.world(extraPlayers = listOf(star))
        val julyMonday = GameDate(2026, 7, 6)
        val (career, scoutId) = hire(
            world.career, clubId = 2L, level = 5,
            specialty = ScoutSpecialty.ATTACKERS, date = julyMonday,
        )
        val started = ScoutingTestWorld.success(
            ScoutingEngine.startMission(
                career, julyMonday, ClubId(2L), scoutId, "BRA",
                Position.ST, ScoutSpecialty.ATTACKERS, 21,
            ),
        )
        var result = ScoutingEngine.processDay(
            started.career, julyMonday, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        result = ScoutingEngine.processDay(
            result, julyMonday.plusDays(20), world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        val interests = ScoutingEngine.clubInterests(result, world.playerBases)
        val interest = interests.firstOrNull {
            it.clubId == ClubId(2L) && it.playerId == PlayerId(901L)
        }
        assertNotNull("interesses=$interests", interest)
        requireNotNull(interest)
        assertEquals(84, interest.overall)
        assertTrue(interest.confidence >= 30)
        assertTrue(interest.need in 0..100)
        assertTrue(interest.reason.isNotBlank())
        // Clube dono não disputa o próprio jogador.
        assertFalse(
            interests.any { it.clubId == ClubId(3L) && it.playerId == PlayerId(901L) },
        )

        val negotiation = ScoutingEngine.openNegotiationForInterest(
            career = result,
            date = GameDate(2026, 7, 27),
            seasonYear = ScoutingTestWorld.SEASON_YEAR,
            interest = interest,
            terms = NegotiationTerms(
                feeEur = 5_000_000L,
                upfrontEur = 5_000_000L,
                weeklyWageEur = 30_000L,
                contractYears = 3,
            ),
            playerBases = world.playerBases,
            clubBases = world.clubBases,
        )
        assertTrue(
            "negociação deveria abrir pelo MarketEngine: $negotiation",
            negotiation is MarketEngine.MarketResult.Success,
        )
        val success = negotiation as MarketEngine.MarketResult.Success
        assertTrue(
            success.career.market.negotiations.any {
                it.buyerClubId == ClubId(2L) && it.playerId == PlayerId(901L)
            },
        )
    }

    @Test
    fun `teto de knowledge por clube despeja menor conhecimento e protege shortlist e missao`() {
        val world = ScoutingTestWorld.world()
        val cap = ScoutingEngine.MAX_KNOWLEDGE_PER_CLUB
        // Clube 1 com cap+20 entradas: conhecimento cresce com o índice,
        // então os 20 menores sairiam sem proteção. O menor de todos está
        // na shortlist e o segundo menor é alvo de missão ativa (futura):
        // os dois ficam, e o despejo pega os próximos menores.
        val knowledge = (1..cap + 20).associate { index ->
            val entry = PlayerKnowledgeState(
                clubId = ClubId(1L),
                playerId = PlayerId(1_000L + index),
                knowledgeMilli = index * 5,
                observations = 1,
                lastObservedEpochDay = monday.epochDay,
                estimatedPotential = EstimateRange(70, 90),
                confidence = 50,
            )
            entry.key to entry
        }
        val mission = ScoutMissionState(
            missionId = "mission-futura",
            clubId = ClubId(1L),
            scoutId = "scout-1",
            startedEpochDay = monday.epochDay + 7,
            endsEpochDay = monday.epochDay + 21,
            targetPlayerIds = listOf(PlayerId(1_002L)),
        )
        val shortlistEntry = ShortlistEntryState(
            clubId = ClubId(1L),
            playerId = PlayerId(1_001L),
            addedEpochDay = monday.epochDay,
        )
        val career = world.career.copy(
            development = world.career.development.copy(
                scouting = ScoutingState(
                    missions = mapOf(mission.missionId to mission),
                    knowledge = knowledge,
                    shortlist = mapOf(shortlistEntry.key to shortlistEntry),
                ),
            ),
        )
        val result = ScoutingEngine.processDay(
            career, monday, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        val retained = result.development.scouting.knowledge.values
            .filter { it.clubId == ClubId(1L) }
        assertEquals(cap, retained.size)
        val retainedIds = retained.map { it.playerId.value }.toSet()
        // Protegidos ficam mesmo com o menor conhecimento.
        assertTrue(1_001L in retainedIds)
        assertTrue(1_002L in retainedIds)
        // Despejados: índices 3..22 (os 20 menores sem proteção).
        for (index in 3..22) {
            assertFalse("${1_000L + index} deveria sair", 1_000L + index in retainedIds)
        }
        // Retidos sem proteção: do índice 23 ao fim.
        for (index in 23..cap + 20) {
            assertTrue("${1_000L + index} deveria ficar", 1_000L + index in retainedIds)
        }
        // Determinístico: processar de novo do mesmo estado dá o mesmo conjunto.
        val again = ScoutingEngine.processDay(
            career, monday, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        assertEquals(
            retainedIds,
            again.development.scouting.knowledge.values
                .map { it.playerId.value }.toSet(),
        )
    }

    // ------------------------------------------------------------------
    // Distribuição semanal da IA: slot, fila, teto diário, retenção
    // ------------------------------------------------------------------

    /** Mundo com [cpuClubs] clubes da CPU (IDs 2..), sem elenco. */
    private fun manyClubCareer(cpuClubs: Int): Pair<CareerState, Map<ClubId, com.kaiser.promanager.core.model.ClubBase>> {
        val clubIds = (1L..cpuClubs + 1L).toList()
        val career = ScoutingTestWorld.career(
            clubIds.map { ScoutingTestWorld.clubState(it) },
            emptyMap(),
        )
        val clubBases = clubIds.associate {
            ClubId(it) to ScoutingTestWorld.clubBase(it, reputation = 40)
        }
        return career to clubBases
    }

    private fun cpuScout(clubId: Long, scoutId: String) = ScoutState(
        scoutId = scoutId,
        clubId = ClubId(clubId),
        name = "Olheiro $scoutId",
        level = 2,
        specialty = ScoutSpecialty.ATTACKERS,
        regionCode = "BRA",
        weeklyWageEur = 1_000L,
        contractUntilSeasonYear = 2030,
    )

    private fun withScouting(
        career: CareerState,
        scouts: List<ScoutState> = emptyList(),
        missions: List<ScoutMissionState> = emptyList(),
        reports: List<ScoutReportState> = emptyList(),
    ): CareerState = career.copy(
        development = career.development.copy(
            scouting = career.development.scouting.copy(
                scouts = scouts.associateBy { it.scoutId },
                missions = missions.associateBy { it.missionId },
                reports = reports,
            ),
        ),
    )

    @Test
    fun `slots e duracao da IA distribuem pela semana entre 12 e 16 dias`() {
        val slotDays = (2L..171L).map {
            ScoutingEngine.aiScoutSlotDay(ClubId(it), "scout-$it")
        }
        assertEquals((0..6).toSet(), slotDays.toSet())
        val clubSlotDays = (2L..171L).map {
            ScoutingEngine.aiClubSlotDay(ClubId(it))
        }
        assertEquals((0..6).toSet(), clubSlotDays.toSet())

        val durations = mutableSetOf<Int>()
        for (club in 2L..171L) {
            for (week in 0 until 8) {
                val duration = ScoutingEngine.aiMissionDurationDays(
                    ClubId(club), "scout-$club", monday.plusDays(week * 7),
                )
                assertTrue("duração $duration fora de 12..16", duration in 12..16)
                durations += duration
            }
        }
        assertEquals((12..16).toSet(), durations)
        // Determinístico: mesma entrada, mesma duração/slot.
        assertEquals(
            ScoutingEngine.aiMissionDurationDays(ClubId(50L), "scout-50", monday),
            ScoutingEngine.aiMissionDurationDays(ClubId(50L), "scout-50", monday),
        )
    }

    @Test
    fun `IA contrata e inicia missao so no slot e espalha pela semana`() {
        val (baseCareer, clubBases) = manyClubCareer(cpuClubs = 60)

        // Contratação: clube novo só aparece no dia do slot do clube.
        var hiring = baseCareer
        for (day in 0 until 7) {
            val date = monday.plusDays(day)
            val before = hiring.development.scouting.scouts.keys
            hiring = ScoutingEngine.planAiScouting(
                hiring, date, emptyMap(), clubBases,
                ScoutingTestWorld.leagueBases,
            )
            val hiredToday = hiring.development.scouting.scouts.values
                .filter { it.scoutId !in before }
            for (scout in hiredToday) {
                assertEquals(
                    "clube ${scout.clubId.value} contratou fora do slot",
                    date.dayOfWeek,
                    ScoutingEngine.aiClubSlotDay(scout.clubId),
                )
            }
        }
        // Alvo 1 por clube (reputação 40): todos contrataram na semana.
        assertEquals(
            60,
            hiring.development.scouting.scouts.values
                .map { it.clubId }.distinct().size,
        )

        // Missão: 60 olheiros livres, um por clube, começam no slot
        // deles ao longo da semana — não todos na segunda.
        val scouts = (2L..61L).map { cpuScout(it, "scout-$it") }
        var planning = withScouting(baseCareer, scouts = scouts)
        for (day in 0 until 7) {
            planning = ScoutingEngine.planAiScouting(
                planning, monday.plusDays(day), emptyMap(), clubBases,
                ScoutingTestWorld.leagueBases,
            )
        }
        val missions = planning.development.scouting.missions.values.toList()
        assertEquals(60, missions.size)
        for (mission in missions) {
            assertEquals(
                "missão de ${mission.scoutId} fora do slot",
                ScoutingEngine.aiScoutSlotDay(mission.clubId, mission.scoutId),
                GameDate.fromEpochDay(mission.startedEpochDay).dayOfWeek,
            )
            val duration = mission.endsEpochDay - mission.startedEpochDay + 1L
            assertTrue("duração $duration fora de 12..16", duration in 12L..16L)
        }
        val startWeekdays = missions
            .map { GameDate.fromEpochDay(it.startedEpochDay).dayOfWeek }
            .toSet()
        assertTrue(
            "inícios concentrados: $startWeekdays",
            startWeekdays.size >= 5,
        )
    }

    @Test
    fun `fila por espera nao deixa clube de ID alto faminto atras do teto diario`() {
        val (baseCareer, clubBases) = manyClubCareer(cpuClubs = 60)
        // Todos os olheiros caem no slot de segunda: 60 candidatos para
        // o teto de 29 ações do dia. O clube de maior ID espera há
        // muito mais (última missão acabou 40 dias atrás); os demais
        // acabaram ontem. Pela fila de espera ele é atendido no dia —
        // pela iteração antiga por ClubId crescente, nunca.
        fun mondayScoutId(clubId: Long): String {
            var suffix = 0
            while (true) {
                val scoutId = "scout-$clubId-$suffix"
                if (ScoutingEngine.aiScoutSlotDay(ClubId(clubId), scoutId) ==
                    monday.dayOfWeek
                ) {
                    return scoutId
                }
                suffix++
            }
        }
        val scouts = (2L..61L).map { cpuScout(it, mondayScoutId(it)) }
        val completed = scouts.map { scout ->
            val ends = if (scout.clubId == ClubId(61L)) {
                monday.epochDay - 40L
            } else {
                monday.epochDay - 1L
            }
            ScoutMissionState(
                missionId = "old-${scout.scoutId}",
                clubId = scout.clubId,
                scoutId = scout.scoutId,
                startedEpochDay = ends - 13L,
                endsEpochDay = ends,
                completed = true,
            )
        }
        var planning = withScouting(
            baseCareer, scouts = scouts, missions = completed,
        )
        planning = ScoutingEngine.planAiScouting(
            planning, monday, emptyMap(), clubBases,
            ScoutingTestWorld.leagueBases,
        )
        val startedMonday = planning.development.scouting.missions.values
            .filter { !it.completed }
        assertEquals(
            ScoutingEngine.MAX_AI_SCOUTING_ACTIONS_PER_DAY,
            startedMonday.size,
        )
        assertTrue(
            "clube 61 (maior ID, maior espera) ficou faminto",
            startedMonday.any { it.clubId == ClubId(61L) },
        )

        // Quem ficou atrás do teto volta nas segundas seguintes com a
        // espera antiga: em mais duas semanas todos foram atendidos.
        for (week in 1..2) {
            planning = ScoutingEngine.planAiScouting(
                planning, monday.plusDays(week * 7), emptyMap(), clubBases,
                ScoutingTestWorld.leagueBases,
            )
        }
        val servedClubs = planning.development.scouting.missions.values
            .filter { !it.completed }
            .map { it.clubId }
            .toSet()
        assertEquals((2L..61L).map { ClubId(it) }.toSet(), servedClubs)
    }

    @Test
    fun `retencao de relatorios e por clube com historico maior do treinador`() {
        fun oldReport(index: Int, clubId: Long) = ScoutReportState(
            reportId = "old-$index",
            clubId = ClubId(clubId),
            playerId = PlayerId(901L),
            scoutId = "scout-old",
            createdEpochDay = monday.epochDay,
            overall = 80,
            estimatedPotential = EstimateRange(80, 90),
            confidence = 50,
            presetFit = 50,
            recommendation = ScoutRecommendation.MONITOR,
        )
        // Intercalados na ordem global: 150 do treinador (clube 1),
        // 20 de cada clube da CPU.
        val oldReports = mutableListOf<ScoutReportState>()
        var index = 0
        repeat(150) { oldReports += oldReport(index++, 1L) }
        repeat(20) {
            oldReports += oldReport(index++, 2L)
            oldReports += oldReport(index++, 3L)
        }

        // Ponto de poda 1: relatório sob demanda.
        val world = ScoutingTestWorld.world(extraPlayers = listOf(target(901L)))
        val (career, scoutId) = hire(world.career, level = 5)
        var observed = career
        for (day in 0 until 3) {
            observed = ScoutingTestWorld.success(
                ScoutingEngine.observePlayer(
                    observed, monday.plusDays(day), ClubId(1L), scoutId,
                    PlayerId(901L), world.playerBases,
                ),
            ).career
        }
        val loaded = withScouting(
            observed,
            scouts = observed.development.scouting.scouts.values.toList(),
            reports = oldReports,
        )
        val reported = ScoutingTestWorld.success(
            ScoutingEngine.requestReport(
                loaded, monday.plusDays(3), ClubId(1L), scoutId,
                PlayerId(901L), world.playerBases,
            ),
        ).career
        val retained = reported.development.scouting.reports
        assertEquals(
            ScoutingEngine.MAX_REPORTS_USER_CLUB,
            retained.count { it.clubId == ClubId(1L) },
        )
        assertEquals(
            ScoutingEngine.MAX_REPORTS_PER_CLUB,
            retained.count { it.clubId == ClubId(2L) },
        )
        assertEquals(
            ScoutingEngine.MAX_REPORTS_PER_CLUB,
            retained.count { it.clubId == ClubId(3L) },
        )
        // Ficam os mais recentes de cada clube, na ordem global.
        val retainedOldIds = retained.mapNotNull {
            it.reportId.removePrefix("old-").toIntOrNull()
        }
        assertEquals(retainedOldIds.sorted(), retainedOldIds)
        assertEquals(
            (150 - (ScoutingEngine.MAX_REPORTS_USER_CLUB - 1) until 150).toList(),
            retainedOldIds.filter { it < 150 },
        )
        assertTrue(retained.last().clubId == ClubId(1L))

        // Ponto de poda 2: conclusão de missão em lote.
        val (missionCareer, missionScoutId) = hire(
            world.career, level = 3, specialty = ScoutSpecialty.ATTACKERS,
        )
        val started = ScoutingTestWorld.success(
            ScoutingEngine.startMission(
                missionCareer, monday, ClubId(1L), missionScoutId, "BRA",
                Position.ST, ScoutSpecialty.ATTACKERS, 7,
            ),
        ).career
        val loadedMission = withScouting(
            started,
            scouts = started.development.scouting.scouts.values.toList(),
            missions = started.development.scouting.missions.values.toList(),
            reports = oldReports,
        )
        var processed = ScoutingEngine.processDay(
            loadedMission, monday, world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        processed = ScoutingEngine.processDay(
            processed, monday.plusDays(6), world.playerBases, world.clubBases,
            ScoutingTestWorld.leagueBases,
        )
        val afterMission = processed.development.scouting.reports
        assertEquals(
            ScoutingEngine.MAX_REPORTS_PER_CLUB,
            afterMission.count { it.clubId == ClubId(2L) },
        )
        assertEquals(
            ScoutingEngine.MAX_REPORTS_PER_CLUB,
            afterMission.count { it.clubId == ClubId(3L) },
        )
        assertTrue(
            afterMission.count { it.clubId == ClubId(1L) } <=
                ScoutingEngine.MAX_REPORTS_USER_CLUB,
        )
    }
}
