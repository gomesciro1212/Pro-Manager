package com.kaiser.promanager.core.training

import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.DevelopmentState
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.IndividualTrainingFocus
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.model.TrainingFocus
import com.kaiser.promanager.core.model.TrainingIntensity
import com.kaiser.promanager.core.model.TrainingReportFlag
import com.kaiser.promanager.core.model.WeeklyTrainingPlan
import com.kaiser.promanager.core.rng.RngStateSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingEngineTest {

    private val clubA = ClubId(1L)
    private val clubB = ClubId(2L)
    private val clubEmpty = ClubId(3L)

    /** Segunda-feira, 17 ago 2026. */
    private val weekStart = 20682L

    // -------------------------------------------------------------- fixtures

    private fun uniformAttributes(value: Int, goalkeeper: Boolean = false): PlayerAttributes =
        PlayerAttributes(
            technical = TechnicalAttributes(value, value, value, value, value, value, value),
            physical = PhysicalAttributes(value, value, value, value, value),
            mental = MentalAttributes(value, value, value, value, value, value),
            goalkeeper = if (goalkeeper) {
                GoalkeeperAttributes(value, value, value, value, value)
            } else {
                null
            },
        )

    private fun base(
        id: Long,
        clubId: ClubId = clubA,
        position: Position = Position.CM,
        overall: Int = 70,
        potential: Int = overall + 5,
        age: Int = 24,
    ): PlayerBase = PlayerBase(
        id = PlayerId(id),
        name = "Jogador $id",
        age = age,
        nationalityCode = "BRA",
        clubId = clubId,
        primaryPosition = position,
        overall = overall,
        potential = potential,
        marketValueEur = 5_000_000L,
        weeklyWageEur = 20_000L,
        attributes = uniformAttributes(overall, position == Position.GK),
    )

    private fun state(
        id: Long,
        clubId: ClubId? = clubA,
        overall: Int = 70,
        potential: Int = overall + 5,
        fatigue: Int = 0,
        fitness: Int = 100,
        familiarity: Int = 50,
        role: SquadRole = SquadRole.ROTATION,
        injury: InjuryState? = null,
    ): PlayerCareerState = PlayerCareerState(
        playerId = PlayerId(id),
        clubId = clubId,
        currentOverall = overall,
        currentPotential = potential,
        fitness = fitness,
        accumulatedFatigue = fatigue,
        tacticalFamiliarity = familiarity,
        squadRole = role,
        injury = injury,
    )

    private fun club(
        id: ClubId,
        presetId: String = TacticalPresets.BALANCED.id,
        cohesion: Int = 50,
    ): ClubCareerState = ClubCareerState(
        clubId = id,
        balanceEur = 0L,
        tacticalPresetId = presetId,
        cohesion = cohesion,
    )

    private fun career(
        players: List<PlayerCareerState>,
        clubs: List<ClubCareerState> = listOf(club(clubA), club(clubB)),
        currentClubId: ClubId? = clubA,
        seed: Long = 42L,
        development: DevelopmentState = DevelopmentState(),
    ): CareerState = CareerState(
        careerId = "teste-treino",
        managerName = "Treinador",
        currentClubId = currentClubId,
        seasonYear = 2027,
        currentDayIndex = 0,
        players = players.associateBy { it.playerId },
        clubs = clubs.associateBy { it.clubId },
        rng = RngStateSnapshot(seed = seed),
        development = development,
    )

    private fun developmentWithStaff(
        clubIds: List<ClubId>,
        assistantQuality: Int = 60,
        youthCoachQuality: Int = 60,
        fitnessCoachQuality: Int = 60,
        facilitiesLevel: Int = 3,
    ): DevelopmentState = DevelopmentState(
        clubs = clubIds.associateWith { clubId ->
            ClubDevelopmentState(
                clubId = clubId,
                trainingFacilitiesLevel = facilitiesLevel,
                assistantQuality = assistantQuality,
                youthCoachQuality = youthCoachQuality,
                fitnessCoachQuality = fitnessCoachQuality,
            )
        },
    )

    private fun attributeSum(player: PlayerCareerState): Int {
        val attributes = player.currentAttributes ?: return 0
        return TrainingAttribute.values()
            .filter { !it.isGoalkeeperAttribute || attributes.goalkeeper != null }
            .sumOf { TrainingAttributes.value(attributes, it) }
    }

    /**
     * Avança uma semana: plano manual (ou auxiliar), processamento semanal,
     * 7 dias de recuperação e contagem de lesão. A contagem de lesão é do
     * PeopleEngine na integração; aqui é um substituto mínimo de teste.
     */
    private fun advanceWeek(
        career: CareerState,
        start: Long,
        bases: Map<PlayerId, PlayerBase>,
        recentMinutes: Map<PlayerId, Int> = emptyMap(),
        manualIntensity: TrainingIntensity? = null,
        manualFocus: TrainingFocus = TrainingFocus.TACTICAL_PRESET,
        clubIds: List<ClubId> = listOf(clubA),
    ): CareerState {
        var current = career
        if (manualIntensity != null) {
            for (clubId in clubIds) {
                val presetId = current.clubs.getValue(clubId).tacticalPresetId
                val result = TrainingEngine.setManualPlan(
                    current,
                    TrainingEngine.SetTrainingPlanCommand(
                        clubId = clubId,
                        weekStartEpochDay = start,
                        collectiveFocus = manualFocus,
                        intensity = manualIntensity,
                        presetId = presetId,
                    ),
                    currentEpochDay = start,
                )
                current = (result as TrainingEngine.TrainingCommandResult.Success).career
            }
        }
        current = TrainingEngine.processWeekAllClubs(
            current, start, bases, recentMinutes,
        ).career
        repeat(7) { day ->
            current = TrainingEngine.processDay(current, start + day, bases)
            current = decrementInjuries(current)
        }
        return current
    }

    private fun decrementInjuries(career: CareerState): CareerState =
        career.copy(
            players = career.players.mapValues { (_, player) ->
                val injury = player.injury ?: return@mapValues player
                val remaining = injury.daysRemaining - 1
                if (remaining <= 0) {
                    player.copy(injury = null)
                } else {
                    player.copy(injury = injury.copy(daysRemaining = remaining))
                }
            },
        )

    // --------------------------------------------------------------- auxiliar

    @Test
    fun `auxiliar prepara plano valido para todo clube com elenco`() {
        val players = mutableListOf<PlayerCareerState>()
        val bases = mutableMapOf<PlayerId, PlayerBase>()
        // Clube A: jovem, lesionado, fatigado, baixa familiaridade.
        players += state(1L, role = SquadRole.YOUTH)
        bases[PlayerId(1L)] = base(1L, age = 18, position = Position.ST)
        players += state(
            2L,
            injury = InjuryState("lesão muscular", daysRemaining = 10, cause = "jogo"),
        )
        bases[PlayerId(2L)] = base(2L, age = 26)
        players += state(3L, fatigue = 82)
        bases[PlayerId(3L)] = base(3L, age = 28)
        players += state(4L, familiarity = 25)
        bases[PlayerId(4L)] = base(4L, age = 25)
        // Clube B: elenco normal.
        for (id in 11L..15L) {
            players += state(id, clubId = clubB)
            bases[PlayerId(id)] = base(id, clubId = clubB, age = 24)
        }
        val career = career(
            players,
            clubs = listOf(
                club(clubA, TacticalPresets.HIGH_PRESS.id),
                club(clubB, TacticalPresets.POSSESSION.id),
                club(clubEmpty),
            ),
        )

        val prepared = TrainingEngine.prepareAssistantPlans(career, weekStart, bases)
        val plans = prepared.development.trainingPlans

        // Clube sem elenco não ganha plano; os outros dois ganham.
        assertEquals(setOf(clubA, clubB), plans.keys)
        for ((clubId, plan) in plans) {
            assertEquals(weekStart, plan.weekStartEpochDay)
            assertTrue(plan.preparedByAssistant)
            assertTrue(plan.intensity != TrainingIntensity.VERY_HIGH)
            // Preset do plano é o preset vigente do clube.
            assertEquals(
                prepared.clubs.getValue(clubId).tacticalPresetId,
                plan.presetId,
            )
            // Todo foco individual é de jogador do próprio clube, sem duplicar.
            val squadIds = prepared.players.values
                .filter { it.clubId == clubId }.map { it.playerId }.toSet()
            assertTrue(plan.individualFocuses.all { it.playerId in squadIds })
            assertEquals(
                plan.individualFocuses.size,
                plan.individualFocuses.map { it.playerId }.distinct().size,
            )
        }
        val focusesA = plans.getValue(clubA).individualFocuses.associateBy { it.playerId }
        // Jovem atacante ganha foco de finalização; lesionado e fatigado, recuperação.
        assertEquals(TrainingFocus.FINISHING, focusesA[PlayerId(1L)]?.focus)
        assertEquals(TrainingFocus.RECOVERY, focusesA[PlayerId(2L)]?.focus)
        assertEquals(TrainingFocus.RECOVERY, focusesA[PlayerId(3L)]?.focus)
        assertEquals(TrainingFocus.TACTICAL_PRESET, focusesA[PlayerId(4L)]?.focus)
    }


    @Test
    fun `auxiliar dosa intensidade por congestionamento fadiga e semana livre`() {
        val players = (1L..10L).map { state(it) }
        val bases = (1L..10L).associate { PlayerId(it) to base(it) }
        val career = career(players)

        val congested = TrainingEngine.assistantPlan(
            career, clubA, weekStart, bases,
            TrainingEngine.ClubWeekContext(matchesScheduled = 2),
        )
        assertEquals(TrainingIntensity.LOW, congested?.intensity)

        val freeWeek = TrainingEngine.assistantPlan(
            career, clubA, weekStart, bases,
            TrainingEngine.ClubWeekContext(matchesScheduled = 0),
        )
        assertEquals(TrainingIntensity.HIGH, freeWeek?.intensity)

        val tiredCareer = career((1L..10L).map { state(it, fatigue = 85) })
        val tired = TrainingEngine.assistantPlan(
            tiredCareer, clubA, weekStart, bases,
            TrainingEngine.ClubWeekContext(matchesScheduled = 1),
        )
        assertEquals(TrainingIntensity.LOW, tired?.intensity)
        assertEquals(TrainingFocus.RECOVERY, tired?.collectiveFocus)
    }

    @Test
    fun `preparar planos respeita manual valido e substitui manual invalido`() {
        val players = (1L..5L).map { state(it) } + state(11L, clubId = clubB)
        val bases = players.associate {
            it.playerId to base(it.playerId.value, clubId = it.clubId ?: clubA)
        }
        val manual = WeeklyTrainingPlan(
            clubId = clubA,
            weekStartEpochDay = weekStart,
            collectiveFocus = TrainingFocus.PHYSICAL,
            intensity = TrainingIntensity.HIGH,
            presetId = TacticalPresets.BALANCED.id,
            individualFocuses = listOf(
                IndividualTrainingFocus(PlayerId(1L), TrainingFocus.FINISHING),
            ),
            preparedByAssistant = false,
        )
        val withManual = career(
            players,
            development = DevelopmentState(trainingPlans = mapOf(clubA to manual)),
        )
        val prepared = TrainingEngine.prepareAssistantPlans(withManual, weekStart, bases)
        assertEquals(manual, prepared.development.trainingPlans[clubA])

        // Manual apontando para jogador de outro clube: auxiliar substitui.
        val invalidManual = manual.copy(
            individualFocuses = listOf(
                IndividualTrainingFocus(PlayerId(11L), TrainingFocus.FINISHING),
            ),
        )
        val withInvalid = career(
            players,
            development = DevelopmentState(trainingPlans = mapOf(clubA to invalidManual)),
        )
        val replaced = TrainingEngine.prepareAssistantPlans(withInvalid, weekStart, bases)
        val planA = replaced.development.trainingPlans.getValue(clubA)
        assertTrue(planA.preparedByAssistant)
        assertTrue(planA.individualFocuses.none { it.playerId == PlayerId(11L) })

        // Manual de semana vencida também é substituído.
        val staleManual = manual.copy(weekStartEpochDay = weekStart - 7)
        val withStale = career(
            players,
            development = DevelopmentState(trainingPlans = mapOf(clubA to staleManual)),
        )
        val refreshed = TrainingEngine.prepareAssistantPlans(withStale, weekStart, bases)
        assertEquals(
            weekStart,
            refreshed.development.trainingPlans.getValue(clubA).weekStartEpochDay,
        )
    }

    // ----------------------------------------------------------------- manual

    @Test
    fun `comando manual valido grava plano e invalido nao muta estado`() {
        val players = (1L..5L).map { state(it) } + state(11L, clubId = clubB)
        val original = career(players)

        fun command(
            clubId: ClubId = clubA,
            start: Long = weekStart,
            presetId: String = TacticalPresets.BALANCED.id,
            focuses: List<TrainingEngine.IndividualFocusCommand> = emptyList(),
        ) = TrainingEngine.SetTrainingPlanCommand(
            clubId = clubId,
            weekStartEpochDay = start,
            collectiveFocus = TrainingFocus.TACTICAL_PRESET,
            intensity = TrainingIntensity.HIGH,
            presetId = presetId,
            individualFocuses = focuses,
        )

        val success = TrainingEngine.setManualPlan(
            original,
            command(
                focuses = listOf(
                    TrainingEngine.IndividualFocusCommand(
                        PlayerId(1L), TrainingFocus.FINISHING, intensityOffset = 1,
                    ),
                ),
            ),
            currentEpochDay = weekStart,
        )
        assertTrue(success is TrainingEngine.TrainingCommandResult.Success)
        val successCareer = (success as TrainingEngine.TrainingCommandResult.Success).career
        val stored = successCareer.development.trainingPlans.getValue(clubA)
        assertEquals(false, stored.preparedByAssistant)
        assertEquals(TrainingIntensity.HIGH, stored.intensity)

        val invalidCases: List<Pair<TrainingEngine.SetTrainingPlanCommand, Class<*>>> = listOf(
            command(clubId = ClubId(99L)) to
                TrainingEngine.TrainingCommandError.ClubNotFound::class.java,
            command(start = weekStart + 1) to
                TrainingEngine.TrainingCommandError.WeekNotMonday::class.java,
            command(start = weekStart - 7) to
                TrainingEngine.TrainingCommandError.PastWeek::class.java,
            command(presetId = "preset_inexistente") to
                TrainingEngine.TrainingCommandError.UnknownPreset::class.java,
            command(
                focuses = listOf(
                    TrainingEngine.IndividualFocusCommand(PlayerId(1L), TrainingFocus.PHYSICAL),
                    TrainingEngine.IndividualFocusCommand(PlayerId(1L), TrainingFocus.MENTAL),
                ),
            ) to TrainingEngine.TrainingCommandError.DuplicateIndividualFocus::class.java,
            command(
                focuses = listOf(
                    TrainingEngine.IndividualFocusCommand(
                        PlayerId(1L), TrainingFocus.PHYSICAL, intensityOffset = 3,
                    ),
                ),
            ) to TrainingEngine.TrainingCommandError.InvalidIntensityOffset::class.java,
            command(
                focuses = listOf(
                    TrainingEngine.IndividualFocusCommand(PlayerId(77L), TrainingFocus.PHYSICAL),
                ),
            ) to TrainingEngine.TrainingCommandError.PlayerNotFound::class.java,
            command(
                focuses = listOf(
                    TrainingEngine.IndividualFocusCommand(PlayerId(11L), TrainingFocus.PHYSICAL),
                ),
            ) to TrainingEngine.TrainingCommandError.PlayerNotInClub::class.java,
        )
        for ((invalidCommand, errorClass) in invalidCases) {
            val result = TrainingEngine.setManualPlan(
                original, invalidCommand, currentEpochDay = weekStart,
            )
            assertTrue(
                "esperava falha para $errorClass",
                result is TrainingEngine.TrainingCommandResult.Failure,
            )
            val error = (result as TrainingEngine.TrainingCommandResult.Failure).error
            assertEquals(errorClass, error::class.java)
        }
        // Nenhum erro mutou o estado original.
        assertEquals(emptyMap<ClubId, WeeklyTrainingPlan>(), original.development.trainingPlans)

        // Semana já processada não aceita plano novo.
        val processed = original.copy(
            development = DevelopmentState(
                processedTrainingWeeks = setOf("${clubA.value}:$weekStart"),
            ),
        )
        val lateResult = TrainingEngine.setManualPlan(
            processed, command(), currentEpochDay = weekStart,
        )
        assertTrue(lateResult is TrainingEngine.TrainingCommandResult.Failure)
        assertEquals(
            TrainingEngine.TrainingCommandError.WeekAlreadyProcessed::class.java,
            (lateResult as TrainingEngine.TrainingCommandResult.Failure).error::class.java,
        )
    }

    // ------------------------------------------------------------- carga/risco

    @Test
    fun `carga de partida alimenta aguda e cronica e dia recupera`() {
        val players = listOf(state(1L, fatigue = 40))
        var current = career(players)

        current = TrainingEngine.recordMatchLoad(
            current, PlayerId(1L), minutes = 90, preset = TacticalPresets.HIGH_PRESS,
        )
        val afterMatch = current.players.getValue(PlayerId(1L))
        val expectedPoints = TrainingEngine.matchLoadPoints(
            90, TrainingEngine.intensityPercentForPreset(TacticalPresets.HIGH_PRESS),
        )
        assertEquals(expectedPoints * 1000, afterMatch.acuteLoadMilli)
        assertTrue(afterMatch.chronicLoadMilli > 0)
        // Pressão alta cobra mais carga que bloco baixo, mesmos minutos.
        assertTrue(
            TrainingEngine.intensityPercentForPreset(TacticalPresets.HIGH_PRESS) >
                TrainingEngine.intensityPercentForPreset(TacticalPresets.LOW_BLOCK),
        )
        // Carga de partida não mexe em fadiga (PeopleEngine já cobrou).
        assertEquals(40, afterMatch.accumulatedFatigue)

        val afterDay = TrainingEngine.processDay(current, weekStart)
        val recovered = afterDay.players.getValue(PlayerId(1L))
        assertTrue(recovered.acuteLoadMilli < afterMatch.acuteLoadMilli)
        assertTrue(recovered.chronicLoadMilli < afterMatch.chronicLoadMilli)
        assertTrue(recovered.accumulatedFatigue < 40)
    }

    @Test
    fun `carga excessiva cobra fadiga e lesao no agregado deterministico`() {
        fun simulate(
            intensity: TrainingIntensity,
            matchesPerWeek: Int,
        ): Triple<Int, Double, List<InjuryState>> {
            val players = (1L..20L).map { state(it, overall = 72, potential = 76) }
            val bases = (1L..20L).associate {
                PlayerId(it) to base(it, overall = 72, potential = 76, age = 24)
            }
            var current = career(players, clubs = listOf(club(clubA)))
            val recent = (1L..20L).associate { PlayerId(it) to 270 }
            var injuries = 0
            val injuryStates = mutableListOf<InjuryState>()
            var start = weekStart
            repeat(16) {
                // Partidas da semana entram como carga antes do fechamento.
                repeat(matchesPerWeek) {
                    val loads = current.players.values
                        .filter { it.injury == null }
                        .map {
                            TrainingEngine.MatchLoad(it.playerId, minutes = 90)
                        }
                    current = TrainingEngine.recordMatchLoads(current, loads)
                }
                current = advanceWeek(
                    current, start, bases, recent,
                    manualIntensity = intensity, clubIds = listOf(clubA),
                )
                val newInjuries = current.players.values
                    .mapNotNull { it.injury }
                // Conta lesões novas pelo relatório da semana (causa legível).
                val report = current.development.trainingReports
                    .lastOrNull { it.weekStartEpochDay == start }
                val injuredInReport = report?.entries?.count {
                    it.reason.contains("lesionou no treino")
                } ?: 0
                injuries += injuredInReport
                injuryStates += newInjuries
                start += 7
            }
            val avgFatigue = current.players.values
                .map { it.accumulatedFatigue }.average()
            return Triple(injuries, avgFatigue, injuryStates)
        }

        val (controlInjuries, controlFatigue, _) =
            simulate(TrainingIntensity.MODERATE, matchesPerWeek = 1)
        val (overloadInjuries, overloadFatigue, overloadInjuryStates) =
            simulate(TrainingIntensity.VERY_HIGH, matchesPerWeek = 2)

        assertTrue(
            "overload deveria lesionar muito mais: $overloadInjuries vs $controlInjuries",
            overloadInjuries >= 6 && overloadInjuries > controlInjuries * 3,
        )
        assertTrue(
            "fadiga do overload deveria ficar alta: $overloadFatigue vs $controlFatigue",
            overloadFatigue > controlFatigue + 20.0,
        )
        // Lesão de treino tem causa legível e duração saneada.
        for (injury in overloadInjuryStates) {
            assertTrue(injury.cause.isNotBlank())
            assertTrue(injury.daysRemaining in 1..49)
            assertTrue(injury.occurredEpochDay >= weekStart)
        }
    }

    @Test
    fun `risco de lesao cresce com razao intensidade e fadiga`() {
        val calm = TrainingEngine.weeklyInjuryRiskMilli(
            ratio = 1.0, intensity = TrainingIntensity.MODERATE,
            fatigue = 30, fitness = 95, age = 24,
        )
        val spiked = TrainingEngine.weeklyInjuryRiskMilli(
            ratio = 1.6, intensity = TrainingIntensity.MODERATE,
            fatigue = 30, fitness = 95, age = 24,
        )
        val fried = TrainingEngine.weeklyInjuryRiskMilli(
            ratio = 1.6, intensity = TrainingIntensity.VERY_HIGH,
            fatigue = 90, fitness = 55, age = 33,
        )
        assertTrue(spiked > calm)
        assertTrue(fried > spiked)
        assertTrue(fried >= TrainingCalibration.INJURY_RISK_FLAG_MILLI)
    }

    @Test
    fun `intensidade alta do auxiliar nao inverte o sinal da comissao`() {
        // Réplica de disponibilidade: HIGH custava +6‰ e o auxiliar elite
        // dobrava as lesões de treino. HIGH soma +2‰ e o preparador elite
        // (qualidade 85) compensa o incremento inteiro.
        val moderateNeutral = TrainingEngine.weeklyInjuryRiskMilli(
            ratio = 1.0, intensity = TrainingIntensity.MODERATE,
            fatigue = 30, fitness = 95, age = 24, fitnessCoachQuality = 60,
        )
        val highNeutral = TrainingEngine.weeklyInjuryRiskMilli(
            ratio = 1.0, intensity = TrainingIntensity.HIGH,
            fatigue = 30, fitness = 95, age = 24, fitnessCoachQuality = 60,
        )
        val highEliteCoach = TrainingEngine.weeklyInjuryRiskMilli(
            ratio = 1.0, intensity = TrainingIntensity.HIGH,
            fatigue = 30, fitness = 95, age = 24, fitnessCoachQuality = 85,
        )
        assertTrue(highNeutral - moderateNeutral in 1..3)
        assertTrue(highEliteCoach <= moderateNeutral)
    }

    // ---------------------------------------------------------- desenvolvimento

    @Test
    fun `jovem com minutos evolui mais que jovem sem minutos`() {
        val players = listOf(
            state(1L, overall = 65, potential = 85, role = SquadRole.FIRST_TEAM),
            state(2L, overall = 65, potential = 85, role = SquadRole.YOUTH),
        )
        val bases = mapOf(
            PlayerId(1L) to base(1L, overall = 65, potential = 85, age = 19),
            PlayerId(2L) to base(2L, overall = 65, potential = 85, age = 19),
        )
        var current = career(players, clubs = listOf(club(clubA)))
        val recent = mapOf(PlayerId(1L) to 270, PlayerId(2L) to 0)
        var start = weekStart
        var stagnatedFlagSeen = false
        repeat(40) {
            current = advanceWeek(
                current, start, bases, recent,
                manualIntensity = TrainingIntensity.MODERATE,
                clubIds = listOf(clubA),
            )
            val report = current.development.trainingReports
                .lastOrNull { it.weekStartEpochDay == start }
            val entryNoMinutes = report?.entries?.firstOrNull { it.playerId == PlayerId(2L) }
            if (entryNoMinutes != null &&
                TrainingReportFlag.STAGNATED_NO_MINUTES in entryNoMinutes.flags
            ) {
                stagnatedFlagSeen = true
            }
            start += 7
        }
        val withMinutes = current.players.getValue(PlayerId(1L))
        val withoutMinutes = current.players.getValue(PlayerId(2L))

        assertTrue(withMinutes.currentOverall >= 67)
        assertTrue(withoutMinutes.currentOverall <= 66)
        assertTrue(withMinutes.currentOverall > withoutMinutes.currentOverall)
        assertTrue(attributeSum(withMinutes) > attributeSum(withoutMinutes))
        assertTrue("relatório deveria marcar estagnação sem minutos", stagnatedFlagSeen)
        // Sem explosão: teto suave do potencial respeitado com folga.
        assertTrue(withMinutes.currentOverall <= 85)
    }

    @Test
    fun `veterano declina e prime estabiliza`() {
        val players = listOf(
            state(1L, overall = 78, potential = 75, role = SquadRole.FIRST_TEAM),
            state(2L, overall = 80, potential = 82, role = SquadRole.FIRST_TEAM),
        )
        val bases = mapOf(
            PlayerId(1L) to base(1L, overall = 78, potential = 75, age = 34),
            PlayerId(2L) to base(2L, overall = 80, potential = 82, age = 27),
        )
        var current = career(players, clubs = listOf(club(clubA)))
        val recent = mapOf(PlayerId(1L) to 270, PlayerId(2L) to 270)
        var start = weekStart
        repeat(40) {
            current = advanceWeek(
                current, start, bases, recent,
                manualIntensity = TrainingIntensity.MODERATE,
                clubIds = listOf(clubA),
            )
            start += 7
        }
        val veteran = current.players.getValue(PlayerId(1L))
        val prime = current.players.getValue(PlayerId(2L))

        assertTrue(
            "veterano deveria declinar: ${veteran.currentOverall}",
            veteran.currentOverall < 78,
        )
        // Declínio corrói atributo (físico primeiro), não só o overall.
        assertTrue(attributeSum(veteran) < 18 * 78)
        val veteranAttributes = veteran.currentAttributes
        assertNotNull(veteranAttributes)
        assertTrue(
            TrainingAttributes.value(veteranAttributes!!, TrainingAttribute.PACE) < 78,
        )
        // Prime perto do potencial fica estável (no máximo +1 na temporada).
        assertTrue(prime.currentOverall in 80..81)
    }

    @Test
    fun `calibracao da replica - sem minutos estagna e declinio nao despenca`() {
        // Réplica analítica (tools/replica_desenvolvimento_treino.py):
        // piso de minutos de 25% dava +1,1 overall/ano sem jogar e a
        // curva antiga derrubava veterano 31+ em -6,9 em 3 anos.
        fun milli(age: Int, overall: Int, potential: Int, minutes: Int) =
            TrainingEngine.developmentMilli(
                age = age, overall = overall, potential = potential,
                recentMinutes = minutes,
                intensity = TrainingIntensity.MODERATE, injured = false,
                fatigue = 30, fitness = 90, morale = 50,
                staffQuality = 60, facilitiesLevel = 3,
            )
        val youngStarter = milli(19, 65, 85, 270)
        val youngNoMinutes = milli(19, 65, 85, 0)
        assertTrue(youngStarter in 60..95)
        assertTrue(
            "sem minutos deveria ficar perto de 10% do ritmo: $youngNoMinutes/$youngStarter",
            youngNoMinutes * 10 <= youngStarter * 2,
        )
        val veteranDecline = milli(34, 78, 75, 270)
        assertTrue(
            "declínio semanal de veterano titular fora da faixa: $veteranDecline",
            veteranDecline in -35..-15,
        )
    }

    @Test
    fun `foco treina atributo coerente e preset treina atributo do estilo`() {
        // Foco individual FINISHING: finalização sobe, desarme não.
        val striker = state(1L, overall = 65, potential = 85, role = SquadRole.FIRST_TEAM)
        val strikerBase = base(
            1L, overall = 65, potential = 85, age = 19, position = Position.ST,
        )
        var current = career(listOf(striker), clubs = listOf(club(clubA)))
        val planResult = TrainingEngine.setManualPlan(
            current,
            TrainingEngine.SetTrainingPlanCommand(
                clubId = clubA,
                weekStartEpochDay = weekStart,
                collectiveFocus = TrainingFocus.BALANCED,
                intensity = TrainingIntensity.MODERATE,
                presetId = TacticalPresets.BALANCED.id,
                individualFocuses = listOf(
                    TrainingEngine.IndividualFocusCommand(
                        PlayerId(1L), TrainingFocus.FINISHING,
                    ),
                ),
            ),
            currentEpochDay = weekStart,
        )
        current = (planResult as TrainingEngine.TrainingCommandResult.Success).career
        var start = weekStart
        repeat(20) {
            // Reaplica o mesmo plano manual a cada semana.
            val result = TrainingEngine.setManualPlan(
                current,
                TrainingEngine.SetTrainingPlanCommand(
                    clubId = clubA,
                    weekStartEpochDay = start,
                    collectiveFocus = TrainingFocus.BALANCED,
                    intensity = TrainingIntensity.MODERATE,
                    presetId = TacticalPresets.BALANCED.id,
                    individualFocuses = listOf(
                        TrainingEngine.IndividualFocusCommand(
                            PlayerId(1L), TrainingFocus.FINISHING,
                        ),
                    ),
                ),
                currentEpochDay = start,
            )
            current = (result as TrainingEngine.TrainingCommandResult.Success).career
            current = TrainingEngine.processWeekAllClubs(
                current, start, mapOf(PlayerId(1L) to strikerBase),
                mapOf(PlayerId(1L) to 270),
            ).career
            repeat(7) { day ->
                current = TrainingEngine.processDay(
                    current, start + day, mapOf(PlayerId(1L) to strikerBase),
                )
                current = decrementInjuries(current)
            }
            start += 7
        }
        val trained = current.players.getValue(PlayerId(1L)).currentAttributes
        assertNotNull(trained)
        val finishing = TrainingAttributes.value(trained!!, TrainingAttribute.FINISHING)
        val tackling = TrainingAttributes.value(trained, TrainingAttribute.TACKLING)
        assertTrue("finalização deveria subir: $finishing", finishing > 65)
        assertTrue(
            "desarme não é foco: $tackling vs finalização $finishing",
            tackling - 65 < finishing - 65,
        )

        // Preset: pressão alta treina intensidade; posse treina passe.
        fun trainWithPreset(presetId: String): PlayerAttributes {
            val player = state(1L, overall = 65, potential = 85)
            val playerBase = base(1L, overall = 65, potential = 85, age = 20)
            var stateCareer = career(
                listOf(player),
                clubs = listOf(club(clubA, presetId)),
            )
            var week = weekStart
            repeat(20) {
                stateCareer = advanceWeek(
                    stateCareer, week, mapOf(PlayerId(1L) to playerBase),
                    mapOf(PlayerId(1L) to 270),
                    manualIntensity = TrainingIntensity.MODERATE,
                    manualFocus = TrainingFocus.TACTICAL_PRESET,
                    clubIds = listOf(clubA),
                )
                week += 7
            }
            return stateCareer.players.getValue(PlayerId(1L)).currentAttributes!!
        }
        val pressAttributes = trainWithPreset(TacticalPresets.HIGH_PRESS.id)
        val possessionAttributes = trainWithPreset(TacticalPresets.POSSESSION.id)
        assertTrue(
            TrainingAttributes.value(pressAttributes, TrainingAttribute.WORK_RATE) >
                TrainingAttributes.value(possessionAttributes, TrainingAttribute.WORK_RATE),
        )
        assertTrue(
            TrainingAttributes.value(possessionAttributes, TrainingAttribute.PASSING) >
                TrainingAttributes.value(pressAttributes, TrainingAttribute.PASSING),
        )
    }

    @Test
    fun `overall derivado coerente com atributos e posicao`() {
        // Atributos uniformes: score ponderado é o próprio valor, qualquer posição.
        for (position in Position.values()) {
            val attributes = uniformAttributes(73, position == Position.GK)
            assertEquals(
                73,
                TrainingAttributes.overallFromAttributes(position, attributes),
            )
        }
        // Finalização alta vale mais para centroavante que para zagueiro.
        val finisher = uniformAttributes(60).let {
            TrainingAttributes.withValue(it, TrainingAttribute.FINISHING, 95)
        }
        assertTrue(
            TrainingAttributes.overallFromAttributes(Position.ST, finisher) >
                TrainingAttributes.overallFromAttributes(Position.CB, finisher),
        )

        // Materialização: primeira semana cria atributos atuais sem salto de overall.
        val player = state(1L, overall = 65, potential = 85)
        val playerBase = base(1L, overall = 65, potential = 85, age = 19)
        assertNull(player.currentAttributes)
        var current = career(listOf(player), clubs = listOf(club(clubA)))
        current = advanceWeek(
            current, weekStart, mapOf(PlayerId(1L) to playerBase),
            mapOf(PlayerId(1L) to 270),
            manualIntensity = TrainingIntensity.MODERATE,
            clubIds = listOf(clubA),
        )
        val afterFirstWeek = current.players.getValue(PlayerId(1L))
        assertNotNull(afterFirstWeek.currentAttributes)
        assertEquals(65, afterFirstWeek.currentOverall)

        // Ao longo da evolução, score ponderado e overall andam juntos.
        var start = weekStart + 7
        repeat(39) {
            current = advanceWeek(
                current, start, mapOf(PlayerId(1L) to playerBase),
                mapOf(PlayerId(1L) to 270),
                manualIntensity = TrainingIntensity.MODERATE,
                clubIds = listOf(clubA),
            )
            start += 7
        }
        val evolved = current.players.getValue(PlayerId(1L))
        val score = TrainingAttributes.weightedScore(
            Position.CM, evolved.currentAttributes!!,
        )
        assertTrue(evolved.currentOverall > 65)
        assertTrue(
            "score $score deveria acompanhar overall ${evolved.currentOverall}",
            score > 65.5 && score < evolved.currentOverall + 1.5,
        )
    }

    // ------------------------------------------------------- semana e paridade

    @Test
    fun `processamento semanal e idempotente`() {
        val players = (1L..8L).map { state(it) }
        val bases = (1L..8L).associate { PlayerId(it) to base(it) }
        val original = career(players, clubs = listOf(club(clubA)))

        val first = TrainingEngine.processWeekAllClubs(original, weekStart, bases)
        assertEquals(1, first.reports.size)
        assertEquals(8, first.reports.single().entries.size)
        assertTrue(first.reports.single().summary.isNotBlank())

        val second = TrainingEngine.processWeekAllClubs(first.career, weekStart, bases)
        assertEquals(first.career, second.career)
        assertTrue(second.reports.isEmpty())
        assertEquals(listOf(clubA), second.alreadyProcessedClubIds)
        assertEquals(1, second.career.development.trainingReports.size)
    }

    @Test
    fun `paridade cpu e usuario mesmas regras`() {
        fun buildCareer(currentClubId: ClubId): Pair<CareerState, Map<PlayerId, PlayerBase>> {
            val players = mutableListOf<PlayerCareerState>()
            val bases = mutableMapOf<PlayerId, PlayerBase>()
            for ((clubId, offset) in listOf(clubA to 0L, clubB to 100L)) {
                for (i in 1L..12L) {
                    val id = offset + i
                    players += state(
                        id, clubId = clubId, overall = 70, potential = 78,
                        fatigue = (i * 3).toInt(),
                    )
                    bases[PlayerId(id)] = base(
                        id, clubId = clubId, overall = 70, potential = 78,
                        age = 20 + (i % 10).toInt(),
                    )
                }
            }
            val built = career(
                players,
                clubs = listOf(
                    club(clubA, TacticalPresets.HIGH_PRESS.id),
                    club(clubB, TacticalPresets.HIGH_PRESS.id),
                ),
                currentClubId = currentClubId,
            )
            return built to bases
        }

        val (careerUserA, bases) = buildCareer(clubA)
        val (careerUserB, _) = buildCareer(clubB)
        val recent = bases.keys.associateWith { 200 }

        var resultA = careerUserA
        var resultB = careerUserB
        var start = weekStart
        repeat(6) {
            resultA = TrainingEngine.processWeekAllClubs(
                resultA, start, bases, recent,
            ).career
            resultB = TrainingEngine.processWeekAllClubs(
                resultB, start, bases, recent,
            ).career
            repeat(7) { day ->
                resultA = decrementInjuries(
                    TrainingEngine.processDay(resultA, start + day, bases),
                )
                resultB = decrementInjuries(
                    TrainingEngine.processDay(resultB, start + day, bases),
                )
            }
            start += 7
        }

        // Trocar quem é o clube do usuário não muda nenhum jogador/clube.
        assertEquals(resultA.players, resultB.players)
        assertEquals(resultA.clubs, resultB.clubs)
        assertEquals(resultA.development, resultB.development)
        assertEquals(resultA.rng, resultB.rng)
    }

    @Test
    fun `relatorio semanal retencao limitada e familiaridade sobe`() {
        val players = (1L..6L).map { state(it, familiarity = 30) }
        val bases = (1L..6L).associate { PlayerId(it) to base(it, age = 24) }
        var current = career(
            players,
            clubs = listOf(club(clubA, TacticalPresets.HIGH_PRESS.id)),
        )
        var start = weekStart
        repeat(12) {
            current = advanceWeek(
                current, start, bases,
                (1L..6L).associate { PlayerId(it) to 200 },
                manualIntensity = TrainingIntensity.MODERATE,
                clubIds = listOf(clubA),
            )
            start += 7
        }
        val reports = current.development.trainingReports
            .filter { it.clubId == clubA }
        assertEquals(TrainingCalibration.REPORT_RETENTION_PER_CLUB, reports.size)
        assertEquals(start - 7, reports.maxOf { it.weekStartEpochDay })

        // Familiaridade com o preset e coesão sobem treinando o preset.
        val avgFamiliarity = current.players.values
            .map { it.tacticalFamiliarity }.average()
        assertTrue(avgFamiliarity > 30.0)
        assertTrue(current.clubs.getValue(clubA).cohesion > 50)
        assertTrue(
            (current.clubs.getValue(clubA)
                .presetFamiliarity[TacticalPresets.HIGH_PRESS.id] ?: 0) > 30,
        )
    }

    @Test
    fun `semana sem plano guardado usa auxiliar e nao quebra`() {
        val players = (1L..5L).map { state(it) }
        val bases = (1L..5L).associate { PlayerId(it) to base(it) }
        val original = career(players, clubs = listOf(club(clubA)))
        assertTrue(original.development.trainingPlans.isEmpty())

        val result = TrainingEngine.processWeek(original, clubA, weekStart, bases)
        assertEquals(1, result.reports.size)
        val storedPlan = result.career.development.trainingPlans.getValue(clubA)
        assertTrue(storedPlan.preparedByAssistant)
        assertEquals(weekStart, storedPlan.weekStartEpochDay)
    }

    @Test
    fun `comissao e instalacoes melhores desenvolvem mais`() {
        fun simulate(development: DevelopmentState): Int {
            val player = state(1L, overall = 65, potential = 85)
            val playerBase = base(1L, overall = 65, potential = 85, age = 19)
            var current = career(
                listOf(player),
                clubs = listOf(club(clubA)),
                development = development,
            )
            var start = weekStart
            repeat(30) {
                current = advanceWeek(
                    current, start, mapOf(PlayerId(1L) to playerBase),
                    mapOf(PlayerId(1L) to 270),
                    manualIntensity = TrainingIntensity.MODERATE,
                    clubIds = listOf(clubA),
                )
                start += 7
            }
            val evolved = current.players.getValue(PlayerId(1L))
            return evolved.currentOverall * 1000 + evolved.developmentProgressMilli
        }

        val weakStaff = simulate(
            developmentWithStaff(
                listOf(clubA), assistantQuality = 35, youthCoachQuality = 35,
                fitnessCoachQuality = 35, facilitiesLevel = 1,
            ),
        )
        val strongStaff = simulate(
            developmentWithStaff(
                listOf(clubA), assistantQuality = 90, youthCoachQuality = 90,
                fitnessCoachQuality = 90, facilitiesLevel = 5,
            ),
        )
        assertTrue(
            "comissão forte deveria desenvolver mais: $strongStaff vs $weakStaff",
            strongStaff > weakStaff,
        )
    }
}
