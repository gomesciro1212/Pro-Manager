package com.kaiser.promanager.core.people

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.match.MatchExpectation
import com.kaiser.promanager.core.match.MatchResultDetail
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.match.PlayerMatchOutcome
import com.kaiser.promanager.core.match.TeamExpectation
import com.kaiser.promanager.core.match.TeamMatchStats
import com.kaiser.promanager.core.match.TeamStrengthBreakdown
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.SuspensionState
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.rng.RngStateSnapshot
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PeopleEngineTest {

    private val homeClubId = ClubId(1L)
    private val awayClubId = ClubId(2L)
    private val competitionId = CompetitionId(10L)
    private val otherCompetitionId = CompetitionId(20L)
    private val matchDate = GameDate(2026, 8, 15)

    // -------------------------------------------------------------- fixtures

    private fun base(
        id: Long,
        clubId: ClubId = homeClubId,
        position: Position = Position.CM,
        overall: Int = 75,
        age: Int = 24,
        stamina: Int = 75,
        wageEur: Long = 50_000L,
    ): PlayerBase = PlayerBase(
        id = PlayerId(id),
        name = "Jogador $id",
        age = age,
        nationalityCode = "BRA",
        clubId = clubId,
        primaryPosition = position,
        overall = overall,
        potential = overall + 5,
        marketValueEur = 10_000_000L,
        weeklyWageEur = wageEur,
        attributes = PlayerAttributes(
            technical = TechnicalAttributes(70, 72, 68, 60, 65, 66, 71),
            physical = PhysicalAttributes(80, stamina, 70, 78, 66),
            mental = MentalAttributes(74, 73, 70, 82, 60, 72),
            goalkeeper = if (position == Position.GK) {
                GoalkeeperAttributes(80, 78, 75, 79, 70)
            } else {
                null
            },
        ),
    )

    private fun state(
        id: Long,
        clubId: ClubId? = homeClubId,
        overall: Int = 75,
        fitness: Int = 100,
        morale: Int = 50,
        form: Int = 50,
        fatigue: Int = 0,
        role: SquadRole = SquadRole.ROTATION,
        promisedMinutes: Int? = null,
        promiseDebt: Int = 0,
        wageEur: Long? = 50_000L,
        injury: InjuryState? = null,
        suspensions: List<SuspensionState> = emptyList(),
        familiarity: Int = 50,
    ): PlayerCareerState = PlayerCareerState(
        playerId = PlayerId(id),
        clubId = clubId,
        currentOverall = overall,
        currentPotential = overall + 5,
        fitness = fitness,
        morale = morale,
        form = form,
        injury = injury,
        contract = wageEur?.let { ContractState(untilSeasonYear = 2028, weeklyWageEur = it) },
        accumulatedFatigue = fatigue,
        suspensions = suspensions,
        squadRole = role,
        promisedMinutesPerMatch = promisedMinutes,
        promiseDebtMinutes = promiseDebt,
        tacticalFamiliarity = familiarity,
    )

    private fun club(
        id: ClubId,
        morale: Int = 50,
        cohesion: Int = 50,
        presetId: String = TacticalPresets.BALANCED.id,
        presetFamiliarity: Map<String, Int> = emptyMap(),
        lastStartingXi: List<PlayerId> = emptyList(),
    ): ClubCareerState = ClubCareerState(
        clubId = id,
        balanceEur = 0L,
        morale = morale,
        cohesion = cohesion,
        tacticalPresetId = presetId,
        presetFamiliarity = presetFamiliarity,
        lastStartingXi = lastStartingXi,
    )

    private fun career(
        players: List<PlayerCareerState>,
        home: ClubCareerState = club(homeClubId),
        away: ClubCareerState = club(awayClubId),
    ): CareerState = CareerState(
        careerId = "teste",
        managerName = "Treinador",
        currentClubId = homeClubId,
        seasonYear = 2027,
        currentDayIndex = 0,
        players = players.associateBy { it.playerId },
        clubs = mapOf(home.clubId to home, away.clubId to away),
        rng = RngStateSnapshot(seed = 1L),
    )

    private fun outcome(
        id: Long,
        side: MatchSide = MatchSide.HOME,
        started: Boolean = true,
        position: Position = Position.CM,
        minutes: Int = 90,
        goals: Int = 0,
        assists: Int = 0,
        yellowCards: Int = 0,
        redCard: Boolean = false,
        rating: Double = 6.5,
        fitnessAfter: Int = 70,
        fatigueLoad: Int = 60,
        injuryType: String? = null,
        injuryWeeksOut: Int = 0,
        injuryCause: String = "",
        suspensionMatches: Int = 0,
    ): PlayerMatchOutcome = PlayerMatchOutcome(
        playerId = PlayerId(id),
        side = side,
        started = started,
        assignedPosition = position,
        minutesPlayed = minutes,
        goals = goals,
        assists = assists,
        shots = 0,
        xg = 0.0,
        saves = 0,
        yellowCards = yellowCards,
        redCard = redCard,
        rating = rating,
        fitnessAfter = fitnessAfter,
        fatigueLoad = fatigueLoad,
        injuryType = injuryType,
        injuryWeeksOut = injuryWeeksOut,
        injuryCause = injuryCause,
        suspensionMatches = suspensionMatches,
    )

    private fun strength(value: Double): TeamStrengthBreakdown = TeamStrengthBreakdown(
        attack = value,
        creation = value,
        midfield = value,
        defence = value,
        goalkeeping = value,
        pressing = value,
        transition = value,
        setPiece = value,
        overall = value,
        explanation = emptyList(),
    )

    private fun detail(
        homeGoals: Int,
        awayGoals: Int,
        outcomes: List<PlayerMatchOutcome>,
        homeStrength: Double = 72.0,
        awayStrength: Double = 72.0,
    ): MatchResultDetail {
        fun stats(goals: Int) = TeamMatchStats(
            goals = goals,
            xg = 1.0,
            shots = 10,
            shotsOnTarget = 4,
            possessionPercent = 50.0,
            passes = 400,
            passAccuracyPercent = 80.0,
            corners = 5,
            fouls = 10,
            yellowCards = 0,
            redCards = 0,
            saves = 3,
        )
        return MatchResultDetail(
            homeGoals = homeGoals,
            awayGoals = awayGoals,
            homeStats = stats(homeGoals),
            awayStats = stats(awayGoals),
            expectation = MatchExpectation(
                home = TeamExpectation(1.4, 12.0, 50.0, strength(homeStrength)),
                away = TeamExpectation(1.4, 12.0, 50.0, strength(awayStrength)),
            ),
            playerOutcomes = outcomes,
            events = emptyList(),
            homePresetId = TacticalPresets.BALANCED.id,
            awayPresetId = TacticalPresets.BALANCED.id,
        )
    }

    private fun match(
        competition: CompetitionId = competitionId,
        date: GameDate = matchDate,
    ): ScheduledMatch = ScheduledMatch(
        id = "jogo-teste",
        competitionId = competition,
        seasonYear = 2027,
        stage = MatchStage.LEAGUE,
        round = 1,
        date = date,
        homeClubId = homeClubId,
        awayClubId = awayClubId,
    )

    private fun apply(
        career: CareerState,
        detail: MatchResultDetail,
        bases: Map<PlayerId, PlayerBase> = emptyMap(),
        homePreset: TacticalPreset = TacticalPresets.BALANCED,
        awayPreset: TacticalPreset = TacticalPresets.BALANCED,
        match: ScheduledMatch = match(),
    ): CareerState = PeopleEngine.applyMatch(career, match, detail, bases, homePreset, awayPreset)

    private fun player(career: CareerState, id: Long): PlayerCareerState =
        career.players.getValue(PlayerId(id))

    private fun assertRejected(block: () -> Unit) {
        try {
            block()
            fail("deveria ter rejeitado")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }

    // ---------------------------------------------------------------- testes

    @Test
    fun `stats nota e clean sheet sao aplicados`() {
        val career = career(
            listOf(
                state(1L),
                state(2L),
                state(3L),
                state(11L, clubId = awayClubId),
            ),
        )
        val result = apply(
            career,
            detail(
                homeGoals = 2,
                awayGoals = 0,
                outcomes = listOf(
                    outcome(1L, position = Position.GK, rating = 7.0),
                    outcome(
                        2L,
                        position = Position.CB,
                        goals = 1,
                        assists = 1,
                        yellowCards = 1,
                        rating = 7.5,
                    ),
                    outcome(3L, started = false, minutes = 10, rating = 9.0),
                    outcome(11L, side = MatchSide.AWAY, position = Position.CB, rating = 6.0),
                ),
            ),
        )

        val defender = player(result, 2L)
        assertEquals(1, defender.stats.appearances)
        assertEquals(1, defender.stats.starts)
        assertEquals(1, defender.stats.goals)
        assertEquals(1, defender.stats.assists)
        assertEquals(90, defender.stats.minutesPlayed)
        assertEquals(1, defender.stats.yellowCards)
        assertEquals(1, defender.stats.cleanSheets)
        assertEquals(7500, defender.stats.ratingMilliTotal)
        assertEquals(1, defender.stats.ratedAppearances)
        assertEquals(7.5, defender.stats.averageRating, 0.001)

        assertEquals(1, player(result, 1L).stats.cleanSheets)
        assertEquals(0, player(result, 11L).stats.cleanSheets)

        // Entrada curta: conta aparição, mas a nota não entra na média nem move a forma.
        val substitute = player(result, 3L)
        assertEquals(1, substitute.stats.appearances)
        assertEquals(0, substitute.stats.starts)
        assertEquals(0, substitute.stats.ratedAppearances)
        assertEquals(0, substitute.stats.ratingMilliTotal)
        assertEquals(50, substitute.form)
    }

    @Test
    fun `clean sheet exige 60 minutos`() {
        val career = career(listOf(state(1L), state(2L)))
        val result = apply(
            career,
            detail(
                1,
                0,
                listOf(
                    outcome(1L, position = Position.CB, minutes = 59),
                    outcome(2L, position = Position.CB, started = false, minutes = 60),
                ),
            ),
        )
        assertEquals(0, player(result, 1L).stats.cleanSheets)
        assertEquals(1, player(result, 2L).stats.cleanSheets)
    }

    @Test
    fun `forma sobe acima do esperado e cai abaixo`() {
        val career = career(listOf(state(1L), state(2L)))
        val result = apply(
            career,
            detail(
                1,
                1,
                listOf(
                    outcome(1L, rating = 8.5),
                    outcome(2L, rating = 5.0),
                ),
            ),
        )
        assertTrue(player(result, 1L).form > 50)
        assertTrue(player(result, 2L).form < 50)
    }

    @Test
    fun `mesma nota vale mais forma contra adversario forte`() {
        val career = career(listOf(state(1L)))
        val outcomes = listOf(outcome(1L, rating = 7.0))
        val againstStrong = apply(
            career,
            detail(1, 1, outcomes, homeStrength = 60.0, awayStrength = 85.0),
        )
        val againstWeak = apply(
            career,
            detail(1, 1, outcomes, homeStrength = 85.0, awayStrength = 60.0),
        )
        assertTrue(player(againstStrong, 1L).form > player(againstWeak, 1L).form)
    }

    @Test
    fun `moral cai com promessa quebrada e divida sobe e desce`() {
        val career = career(
            listOf(
                state(1L, promisedMinutes = 80),
                state(2L, promisedMinutes = 30, promiseDebt = 50),
                state(3L, role = SquadRole.KEY_PLAYER, promisedMinutes = 70),
            ),
        )
        val result = apply(
            career,
            detail(
                0,
                0,
                listOf(
                    outcome(1L, started = false, minutes = 10, rating = 6.2),
                    outcome(2L, minutes = 90, rating = 6.2),
                ),
            ),
        )

        val broken = player(result, 1L)
        assertEquals(70, broken.promiseDebtMinutes)
        assertTrue(broken.morale < 50)

        val repaid = player(result, 2L)
        assertEquals(0, repaid.promiseDebtMinutes)
        assertTrue(repaid.morale > 50)

        // Quem não jogou também reage: minutos zero contra promessa/papel.
        val benched = player(result, 3L)
        assertEquals(70, benched.promiseDebtMinutes)
        assertTrue(benched.morale < 50)
    }

    @Test
    fun `salario abaixo da mediana pesa na moral`() {
        val career = career(
            listOf(
                state(1L, wageEur = 12_500L),
                state(2L, wageEur = 200_000L),
                state(3L),
                state(4L),
                state(5L),
            ),
        )
        val result = apply(
            career,
            detail(
                0,
                0,
                listOf(
                    outcome(1L, minutes = 42, rating = 6.18),
                    outcome(2L, minutes = 42, rating = 6.18),
                ),
            ),
        )
        assertTrue(player(result, 1L).morale < player(result, 2L).morale)
    }

    @Test
    fun `residuo fracionario acumula salario e papel sem saturar`() {
        // Réplica de moral/forma: arredondar o delta a cada jogo apagava
        // salário/papel (delta < 0,5 virava zero) e o desvio de minutos
        // virava degrau semanal. Com resíduo, estrela mal paga e bem
        // paga se separam gradualmente em empates repetidos.
        var career = career(
            listOf(
                state(1L, role = SquadRole.KEY_PLAYER, wageEur = 12_500L),
                state(2L, role = SquadRole.KEY_PLAYER, wageEur = 200_000L),
                state(3L), state(4L), state(5L),
            ),
        )
        repeat(20) {
            career = apply(
                career,
                detail(
                    0, 0,
                    listOf(
                        outcome(1L, minutes = 90, rating = 6.16),
                        outcome(2L, minutes = 90, rating = 6.16),
                    ),
                ),
            )
        }
        val underpaid = player(career, 1L)
        val wellPaid = player(career, 2L)
        assertTrue(underpaid.moraleProgressMilli in 0..999)
        assertTrue(wellPaid.morale - underpaid.morale >= 5)
        assertTrue(underpaid.morale in 40..55)
        assertTrue(wellPaid.morale in 55..70)
    }

    @Test
    fun `rotacao sem minutos cai gradual sem saturar em zero`() {
        var career = career(listOf(state(1L, role = SquadRole.ROTATION)))
        repeat(38) {
            career = apply(career, detail(0, 0, emptyList()))
        }
        val morale = player(career, 1L).morale
        assertTrue(morale in 30..45)
    }

    @Test
    fun `promessa quebrada tem custo gradual e crescente`() {
        var career = career(
            listOf(state(1L, role = SquadRole.FIRST_TEAM, promisedMinutes = 68)),
        )
        repeat(10) {
            career = apply(
                career,
                detail(0, 0, listOf(outcome(1L, minutes = 20, rating = 6.16))),
            )
        }
        val after10 = player(career, 1L)
        assertEquals(480, after10.promiseDebtMinutes)
        assertTrue(after10.morale in 25..40)
        repeat(28) {
            career = apply(
                career,
                detail(0, 0, listOf(outcome(1L, minutes = 20, rating = 6.16))),
            )
        }
        assertTrue(player(career, 1L).morale < after10.morale)
    }

    @Test
    fun `fadiga sobe no jogo, preset intenso cobra mais e fitness nao sobe`() {
        val career = career(listOf(state(1L, fitness = 90, fatigue = 10)))
        val outcomes = listOf(outcome(1L, fitnessAfter = 95, fatigueLoad = 80))

        val balanced = apply(career, detail(1, 0, outcomes))
        assertEquals(90, player(balanced, 1L).fitness)
        assertEquals(30, player(balanced, 1L).accumulatedFatigue)

        val highPress = apply(
            career,
            detail(1, 0, outcomes),
            homePreset = TacticalPresets.HIGH_PRESS,
        )
        assertTrue(
            player(highPress, 1L).accumulatedFatigue >
                player(balanced, 1L).accumulatedFatigue,
        )

        val tired = apply(
            career,
            detail(1, 0, listOf(outcome(1L, fitnessAfter = 60, fatigueLoad = 80))),
        )
        assertEquals(60, player(tired, 1L).fitness)
    }

    @Test
    fun `recupera em dias sem jogo e congestionado recupera menos`() {
        val bases = mapOf(PlayerId(1L) to base(1L, age = 24, stamina = 75))
        val career = career(listOf(state(1L, fitness = 60, fatigue = 40)))

        val oneDay = PeopleEngine.processDay(career, matchDate.plusDays(1), bases)
        var fourDays = career
        for (day in 1..4) {
            fourDays = PeopleEngine.processDay(fourDays, matchDate.plusDays(day), bases)
        }

        assertTrue(player(oneDay, 1L).fitness > 60)
        assertTrue(player(oneDay, 1L).accumulatedFatigue < 40)
        assertTrue(player(fourDays, 1L).fitness > player(oneDay, 1L).fitness)
        assertTrue(player(fourDays, 1L).accumulatedFatigue < player(oneDay, 1L).accumulatedFatigue)
    }

    @Test
    fun `recuperacao depende de idade e stamina e sem base usa regra generica`() {
        val bases = mapOf(
            PlayerId(1L) to base(1L, age = 20, stamina = 90),
            PlayerId(2L) to base(2L, age = 34, stamina = 55),
        )
        val career = career(
            listOf(
                state(1L, fitness = 60, fatigue = 40),
                state(2L, fitness = 60, fatigue = 40),
                state(3L, fitness = 60, fatigue = 40),
            ),
        )
        val result = PeopleEngine.processDay(career, matchDate.plusDays(1), bases)

        assertTrue(player(result, 1L).fitness > player(result, 2L).fitness)
        assertTrue(player(result, 1L).accumulatedFatigue < player(result, 2L).accumulatedFatigue)
        // Sem base: idade 27/stamina 70 => fitness +8, fadiga -5.
        assertEquals(68, player(result, 3L).fitness)
        assertEquals(35, player(result, 3L).accumulatedFatigue)
    }

    @Test
    fun `lesao bloqueia, guarda causa e data, e expira por dias`() {
        val career = career(listOf(state(1L)))
        val injured = apply(
            career,
            detail(
                1,
                0,
                listOf(
                    outcome(
                        1L,
                        minutes = 30,
                        injuryType = "lesão muscular",
                        injuryWeeksOut = 3,
                        injuryCause = "carga acumulada",
                    ),
                ),
            ),
        )
        val injury = player(injured, 1L).injury
        assertEquals("lesão muscular", injury?.type)
        assertEquals(21, injury?.daysRemaining)
        assertEquals("carga acumulada", injury?.cause)
        assertEquals(matchDate.epochDay, injury?.occurredEpochDay)
        assertFalse(player(injured, 1L).isAvailableFor(competitionId))

        // Expiração: 2 dias restantes, fitness volta reduzida, nunca 100.
        val returning = career(
            listOf(
                state(
                    1L,
                    fitness = 95,
                    injury = InjuryState(
                        type = "lesão muscular",
                        daysRemaining = 2,
                        cause = "carga acumulada",
                        occurredEpochDay = GameDate(2026, 8, 10).epochDay,
                    ),
                ),
            ),
        )
        val afterOneDay = PeopleEngine.processDay(returning, matchDate, emptyMap())
        assertEquals(1, player(afterOneDay, 1L).injury?.daysRemaining)
        val afterTwoDays = PeopleEngine.processDay(afterOneDay, matchDate.plusDays(1), emptyMap())
        assertNull(player(afterTwoDays, 1L).injury)
        assertTrue(player(afterTwoDays, 1L).fitness < 100)
        assertEquals(85, player(afterTwoDays, 1L).fitness)
    }

    @Test
    fun `jogador ja lesionado nao e curado por jogar`() {
        val career = career(
            listOf(
                state(
                    1L,
                    injury = InjuryState(type = "lesão no joelho", daysRemaining = 20),
                ),
            ),
        )
        val played = apply(career, detail(1, 0, listOf(outcome(1L))))
        assertEquals(20, player(played, 1L).injury?.daysRemaining)

        val lighterNewInjury = apply(
            career,
            detail(
                1,
                0,
                listOf(outcome(1L, injuryType = "pancada", injuryWeeksOut = 1)),
            ),
        )
        assertEquals(20, player(lighterNewInjury, 1L).injury?.daysRemaining)

        val worseNewInjury = apply(
            career,
            detail(
                1,
                0,
                listOf(outcome(1L, injuryType = "lesão grave", injuryWeeksOut = 5)),
            ),
        )
        assertEquals(35, player(worseNewInjury, 1L).injury?.daysRemaining)
    }

    @Test
    fun `suspensao cumpre so na competicao certa e expira`() {
        val career = career(
            listOf(
                state(
                    1L,
                    suspensions = listOf(
                        SuspensionState(competitionId, matchesRemaining = 1, accumulatedYellowCards = 2),
                        SuspensionState(otherCompetitionId, matchesRemaining = 2, accumulatedYellowCards = 1),
                    ),
                ),
            ),
        )

        // Jogo da outra competição: cumpre nela, a primeira fica intacta.
        val afterOther = apply(
            career,
            detail(0, 0, emptyList()),
            match = match(competition = otherCompetitionId),
        )
        val suspensions = player(afterOther, 1L).suspensions.associateBy { it.competitionId }
        assertEquals(1, suspensions.getValue(competitionId).matchesRemaining)
        assertEquals(2, suspensions.getValue(competitionId).accumulatedYellowCards)
        assertEquals(1, suspensions.getValue(otherCompetitionId).matchesRemaining)
        assertTrue(player(afterOther, 1L).isSuspendedFor(competitionId))

        // Jogo da competição da suspensão: cumpre e libera.
        val afterOwn = apply(afterOther, detail(0, 0, emptyList()))
        assertFalse(player(afterOwn, 1L).isSuspendedFor(competitionId))
        assertTrue(player(afterOwn, 1L).isSuspendedFor(otherCompetitionId))
    }

    @Test
    fun `cinco amarelos suspendem e expulsao zera o acumulo`() {
        val career = career(
            listOf(
                state(
                    1L,
                    suspensions = listOf(
                        SuspensionState(competitionId, accumulatedYellowCards = 4),
                        SuspensionState(otherCompetitionId, accumulatedYellowCards = 4),
                    ),
                ),
                state(
                    2L,
                    suspensions = listOf(
                        SuspensionState(competitionId, accumulatedYellowCards = 3),
                    ),
                ),
            ),
        )
        val result = apply(
            career,
            detail(
                1,
                1,
                listOf(
                    outcome(1L, yellowCards = 1),
                    outcome(
                        2L,
                        minutes = 60,
                        yellowCards = 2,
                        redCard = true,
                        suspensionMatches = 2,
                    ),
                ),
            ),
        )

        val accumulated = player(result, 1L).suspensions.associateBy { it.competitionId }
        assertEquals(1, accumulated.getValue(competitionId).matchesRemaining)
        assertEquals(0, accumulated.getValue(competitionId).accumulatedYellowCards)
        // Outra competição não é afetada pelos cartões deste jogo.
        assertEquals(4, accumulated.getValue(otherCompetitionId).accumulatedYellowCards)
        assertEquals(0, accumulated.getValue(otherCompetitionId).matchesRemaining)

        val sentOff = player(result, 2L)
        assertEquals(1, sentOff.stats.redCards)
        val sentOffSuspension = sentOff.suspensions.first { it.competitionId == competitionId }
        assertEquals(2, sentOffSuspension.matchesRemaining)
        assertEquals(0, sentOffSuspension.accumulatedYellowCards)
    }

    @Test
    fun `entrosamento sobe com XI repetido no mesmo preset`() {
        val starters = listOf(PlayerId(1L), PlayerId(2L), PlayerId(3L))
        val career = career(
            players = listOf(state(1L), state(2L), state(3L)),
            home = club(
                homeClubId,
                cohesion = 50,
                presetFamiliarity = mapOf(TacticalPresets.BALANCED.id to 60),
                lastStartingXi = starters,
            ),
        )
        val result = apply(
            career,
            detail(1, 1, listOf(outcome(1L), outcome(2L), outcome(3L))),
        )

        val home = result.clubs.getValue(homeClubId)
        assertTrue(home.cohesion > 50)
        assertEquals(starters, home.lastStartingXi)
        assertTrue(home.presetFamiliarity.getValue(TacticalPresets.BALANCED.id) > 60)
        assertTrue(player(result, 1L).tacticalFamiliarity > 50)
    }

    @Test
    fun `entrosamento cai com troca de preset e com troca de XI`() {
        val starters = listOf(PlayerId(1L), PlayerId(2L), PlayerId(3L))
        val players = listOf(state(1L), state(2L), state(3L))
        val outcomes = listOf(outcome(1L), outcome(2L), outcome(3L))

        val presetChange = apply(
            career(
                players = players,
                home = club(
                    homeClubId,
                    cohesion = 50,
                    presetFamiliarity = mapOf(TacticalPresets.BALANCED.id to 60),
                    lastStartingXi = starters,
                ),
            ),
            detail(1, 1, outcomes),
            homePreset = TacticalPresets.HIGH_PRESS,
        )
        val changedClub = presetChange.clubs.getValue(homeClubId)
        assertTrue(changedClub.cohesion < 50)
        assertEquals(TacticalPresets.HIGH_PRESS.id, changedClub.tacticalPresetId)
        assertTrue(player(presetChange, 1L).tacticalFamiliarity < 50)

        val xiChange = apply(
            career(
                players = players,
                home = club(
                    homeClubId,
                    cohesion = 50,
                    presetFamiliarity = mapOf(TacticalPresets.BALANCED.id to 60),
                    lastStartingXi = listOf(PlayerId(7L), PlayerId(8L), PlayerId(9L)),
                ),
            ),
            detail(1, 1, outcomes),
        )
        assertTrue(xiChange.clubs.getValue(homeClubId).cohesion < 50)
    }

    @Test
    fun `moral do clube reage ao resultado dos dois lados`() {
        val career = career(listOf(state(1L), state(11L, clubId = awayClubId)))
        val result = apply(
            career,
            detail(
                2,
                0,
                listOf(
                    outcome(1L, rating = 7.5),
                    outcome(11L, side = MatchSide.AWAY, rating = 6.0),
                ),
            ),
        )
        assertTrue(result.clubs.getValue(homeClubId).morale > 50)
        assertTrue(result.clubs.getValue(awayClubId).morale < 50)
        // CPU pelas mesmas regras: forma e moral do visitante também se movem.
        assertTrue(player(result, 11L).form < 50)
        assertTrue(player(result, 11L).morale < 50)
    }

    @Test
    fun `outcome de jogador fora do clube do jogo e rejeitado`() {
        val career = career(
            listOf(
                state(1L),
                state(2L, clubId = ClubId(99L)),
            ),
        )
        assertRejected {
            apply(career, detail(1, 0, listOf(outcome(2L))))
        }
        assertRejected {
            apply(career, detail(1, 0, listOf(outcome(999L))))
        }
        assertRejected {
            apply(career, detail(1, 0, listOf(outcome(1L), outcome(1L))))
        }
    }

    @Test
    fun `mesma entrada produz o mesmo estado`() {
        val career = career(
            listOf(
                state(1L, promisedMinutes = 80),
                state(2L),
                state(11L, clubId = awayClubId),
            ),
        )
        val matchDetail = detail(
            2,
            1,
            listOf(
                outcome(1L, goals = 1, rating = 8.0),
                outcome(11L, side = MatchSide.AWAY, yellowCards = 1, rating = 6.0),
            ),
        )
        assertEquals(apply(career, matchDetail), apply(career, matchDetail))
    }
}
