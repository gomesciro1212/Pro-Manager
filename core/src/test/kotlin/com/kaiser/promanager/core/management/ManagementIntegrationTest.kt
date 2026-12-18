package com.kaiser.promanager.core.management

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.BoardInterviewStatus
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubFinanceState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.rng.RngStateSnapshot
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import com.kaiser.promanager.core.season.MatchOutcome
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.staff.StaffEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagementIntegrationTest {

    private data class Fixture(
        val career: CareerState,
        val context: ManagementContext,
        val clubBases: Map<ClubId, ClubBase>,
        val playerBases: Map<PlayerId, PlayerBase>,
    )

    private fun attributes(value: Int, goalkeeper: Boolean): PlayerAttributes =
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

    private fun fixture(
        leagueId: Long = 1L,
        date: GameDate = GameDate(2026, 7, 6),
        estadual: Boolean = false,
    ): Fixture {
        val strengths = listOf(86, 76, 72, 68)
        val reputations = listOf(90, 70, 65, 60)
        val clubs = (1..4).map { ClubId(it.toLong()) }
        val clubBases = clubs.mapIndexed { index, clubId ->
            clubId to ClubBase(
                id = clubId,
                name = "Clube ${clubId.value}",
                shortName = "C${clubId.value}",
                leagueId = LeagueId(leagueId),
                reputation = reputations[index],
                primaryColorArgb = 0,
                secondaryColorArgb = 0,
            )
        }.toMap()
        val playerBases = mutableMapOf<PlayerId, PlayerBase>()
        val players = mutableMapOf<PlayerId, PlayerCareerState>()
        for ((clubIndex, clubId) in clubs.withIndex()) {
            val strength = strengths[clubIndex]
            for (slot in 1..11) {
                val playerId = PlayerId(clubId.value * 100L + slot)
                val goalkeeper = slot == 1
                playerBases[playerId] = PlayerBase(
                    id = playerId,
                    name = "Jogador ${playerId.value}",
                    age = 25,
                    nationalityCode = if (estadual) "BRA" else "ENG",
                    clubId = clubId,
                    primaryPosition = if (goalkeeper) Position.GK else Position.CM,
                    overall = strength,
                    potential = strength,
                    marketValueEur = 1_000_000L,
                    weeklyWageEur = 1_000L,
                    attributes = attributes(strength, goalkeeper),
                )
                players[playerId] = PlayerCareerState(
                    playerId = playerId,
                    clubId = clubId,
                    currentOverall = strength,
                    currentPotential = strength,
                    contract = ContractState(untilSeasonYear = 2029, weeklyWageEur = 1_000L),
                )
            }
        }
        val career = CareerState(
            careerId = "gestao-integracao",
            managerName = "Kaiser",
            currentClubId = clubs.first(),
            seasonYear = 2027,
            currentDayIndex = 0,
            players = players,
            clubs = clubs.associateWith { clubId ->
                ClubCareerState(
                    clubId = clubId,
                    balanceEur = 80_000_000L,
                    finance = ClubFinanceState(
                        transferBudgetEur = 10_000_000L,
                        wageBudgetWeeklyEur = 500_000L,
                        sponsorWeeklyIncomeEur = 500_000L,
                        operatingCostWeeklyEur = 100_000L,
                    ),
                )
            },
            rng = RngStateSnapshot(seed = 20261217L),
        )
        val context = ManagementContext(
            date = date,
            leagueMemberships = mapOf(CompetitionId(leagueId) to clubs),
            estadualMemberships = if (estadual) {
                mapOf(CompetitionId(101L) to clubs)
            } else {
                emptyMap()
            },
            clubBases = clubBases,
            playerBases = playerBases,
            playerAges = playerBases.keys.associateWith { 25 },
            aiStaffEnabled = false,
        )
        return Fixture(career, context, clubBases, playerBases)
    }

    private fun success(result: ManagementCommandResult): CareerState = when (result) {
        is ManagementCommandResult.Success -> result.career
        is ManagementCommandResult.Failure ->
            throw AssertionError("comando de gestão falhou: ${result.error.message}")
    }

    private fun initialized(fixture: Fixture = fixture()): Pair<Fixture, CareerState> =
        fixture to ManagementEngine.initialize(fixture.career, fixture.context)

    @Test
    fun `inicializacao coerente idempotente com objetivos staff e espelhos`() {
        val (fixture, career) = initialized()
        val again = ManagementEngine.initialize(career, fixture.context)

        assertEquals(4, career.management.boards.size)
        assertEquals(career.management.boards, again.management.boards)
        assertEquals(career.management.staff, again.management.staff)
        assertEquals(career.currentClubId, career.management.managerMarket?.userClubId)
        assertNotNull(career.management.managerHistory)
        for (clubId in career.clubs.keys) {
            val board = career.management.boards.getValue(clubId)
            assertEquals(board.confidence, career.clubs.getValue(clubId).boardConfidence)
            val kinds = board.objectives.map { it.kind }.toSet()
            assertTrue(BoardObjectiveKind.LEAGUE_POSITION in kinds)
            assertTrue(BoardObjectiveKind.FINANCE in kinds)
            assertTrue(BoardObjectiveKind.YOUTH_DEVELOPMENT in kinds)
            assertTrue(BoardObjectiveKind.IDENTITY in kinds)
            for (role in StaffRole.values().filter { it != StaffRole.SCOUT }) {
                assertNotNull(career.management.staff.memberInRole(clubId, role))
            }
            assertTrue(career.management.staff.scoutsOf(clubId).isNotEmpty())
            assertTrue(ManagementEngine.weeklyStaffCostEur(career, clubId) > 0L)
        }
        val strongTarget = career.management.boards.getValue(ClubId(1L)).objectives
            .first { it.kind == BoardObjectiveKind.LEAGUE_POSITION }.targetValue
        val weakTarget = career.management.boards.getValue(ClubId(4L)).objectives
            .first { it.kind == BoardObjectiveKind.LEAGUE_POSITION }.targetValue
        assertTrue(strongTarget < weakTarget)
    }

    @Test
    fun `entrevista deterministica muda estado uma unica vez`() {
        val (fixture, career) = initialized()
        val clubId = ClubId(1L)
        val questions = ManagementEngine.interviewQuestions(career, fixture.context, clubId)
        assertEquals(10, questions.size)
        val answers = questions.associate { it.id to it.options.first().id }

        val first = success(
            ManagementEngine.answerInterview(career, fixture.context, clubId, answers),
        )
        val second = success(
            ManagementEngine.answerInterview(career, fixture.context, clubId, answers),
        )
        assertEquals(
            first.management.boards.getValue(clubId),
            second.management.boards.getValue(clubId),
        )
        assertEquals(first.clubs.getValue(clubId), second.clubs.getValue(clubId))
        assertEquals(
            BoardInterviewStatus.COMPLETED,
            first.management.boards.getValue(clubId).interview.status,
        )
        assertTrue(
            ManagementEngine.answerInterview(first, fixture.context, clubId, answers)
                is ManagementCommandResult.Failure,
        )
    }

    @Test
    fun `entrevista brasileira apresenta estadual e cria objetivo`() {
        val fixture = fixture(
            leagueId = 7L,
            date = GameDate(2027, 1, 4),
            estadual = true,
        )
        val career = ManagementEngine.initialize(fixture.career, fixture.context)
        val clubId = ClubId(1L)
        val questions = ManagementEngine.interviewQuestions(career, fixture.context, clubId)
        assertEquals(11, questions.size)
        assertTrue(questions.any { it.id == "state_championship" })

        val answered = success(
            ManagementEngine.answerInterview(
                career,
                fixture.context,
                clubId,
                questions.associate { it.id to it.options.first().id },
            ),
        )
        assertTrue(
            answered.management.boards.getValue(clubId).objectives.any {
                it.kind == BoardObjectiveKind.STATE_CHAMPIONSHIP
            },
        )
    }

    @Test
    fun `folha de staff cobrada uma vez sem salario de scout duplicado`() {
        val (fixture, career) = initialized()
        val monday = ManagementEngine.processMonday(career, fixture.context)
        val repeated = ManagementEngine.processMonday(monday, fixture.context)
        val staffEntries = repeated.financeLedger.filter {
            it.type == FinanceEntryType.STAFF_WAGES
        }
        assertEquals(4, staffEntries.size)
        assertEquals(4, staffEntries.map { it.key }.distinct().size)
        assertTrue(repeated.financeLedger.none { it.type == FinanceEntryType.SCOUT_WAGES })
        val expectedCost = repeated.clubs.keys.sumOf {
            ManagementEngine.weeklyStaffCostEur(repeated, it)
        }
        assertEquals(-expectedCost, staffEntries.sumOf { it.amountEur })
    }

    @Test
    fun `partida gera fonte historico e decisao de imprensa com evento de confianca`() {
        val (fixture, career) = initialized()
        val clubId = ClubId(1L)
        val beforeBoard = career.management.boards.getValue(clubId)
        val beforeMorale = career.clubs.getValue(clubId).morale
        val match = ScheduledMatch(
            id = "gestao-partida-1",
            competitionId = CompetitionId(1L),
            seasonYear = 2027,
            stage = MatchStage.LEAGUE,
            round = 1,
            date = fixture.context.date,
            homeClubId = clubId,
            awayClubId = ClubId(2L),
            outcome = MatchOutcome(homeGoals = 4, awayGoals = 0),
        )
        val played = ManagementEngine.recordMatch(career, fixture.context, match)
        assertNotNull(played.management.inbox.message("match:gestao-partida-1"))
        assertNotNull(played.management.inbox.message("press:gestao-partida-1"))
        assertEquals(1, played.management.managerHistory?.totalMatches)
        assertEquals(1, played.management.managerHistory?.totalWins)

        val decided = success(
            ManagementEngine.decideInbox(
                played,
                fixture.context,
                "press:gestao-partida-1",
                "praise-team",
            ),
        )
        val afterBoard = decided.management.boards.getValue(clubId)
        assertEquals(beforeMorale + 3, decided.clubs.getValue(clubId).morale)
        assertEquals(beforeBoard.confidence + 1, afterBoard.confidence)
        assertEquals(afterBoard.confidence, decided.clubs.getValue(clubId).boardConfidence)
        assertTrue(afterBoard.confidenceHistory.size > beforeBoard.confidenceHistory.size)
        assertTrue(
            afterBoard.confidenceHistory.any {
                // A fonte carrega o clube: a mesma mensagem pode mover a
                // confiança de mais de uma diretoria sem colidir a chave.
                it.sourceKey == "press:gestao-partida-1:board-confidence:1" &&
                    it.confidenceBefore == beforeBoard.confidence &&
                    it.confidenceAfter == afterBoard.confidence
            },
        )
        assertTrue(
            ManagementEngine.decideInbox(
                decided,
                fixture.context,
                "press:gestao-partida-1",
                "praise-team",
            ) is ManagementCommandResult.Failure,
        )
    }

    @Test
    fun `promessa honesta nao coloca jogador para emprestimo`() {
        val (fixture, career) = initialized()
        val playerId = PlayerId(102L)
        val player = career.players.getValue(playerId).copy(
            morale = 40,
            promisedMinutesPerMatch = 60,
            promiseDebtMinutes = 90,
            loanListed = false,
        )
        val indebted = career.copy(players = career.players + (playerId to player))
        val nextContext = fixture.context.copy(date = fixture.context.date.plusDays(1))
        val processed = ManagementEngine.processDay(indebted, nextContext)
        val message = processed.management.inbox.messages.firstOrNull {
            it.sourceKey.startsWith("promise-debt:${playerId.value}:")
        }
        assertNotNull(message)

        val decided = success(
            ManagementEngine.decideInbox(
                processed,
                nextContext,
                message!!.sourceKey,
                "honest-rotation",
            ),
        )
        val after = decided.players.getValue(playerId)
        assertFalse(after.loanListed)
        assertNull(after.promisedMinutesPerMatch)
        assertEquals(0, after.promiseDebtMinutes)
        assertEquals(36, after.morale)
    }

    @Test
    fun `decisao ignorada aplica consequencia uma unica vez`() {
        val (fixture, career) = initialized()
        val clubId = ClubId(1L)
        val match = ScheduledMatch(
            id = "gestao-partida-ignorada",
            competitionId = CompetitionId(1L),
            seasonYear = 2027,
            stage = MatchStage.LEAGUE,
            round = 1,
            date = fixture.context.date,
            homeClubId = clubId,
            awayClubId = ClubId(2L),
            outcome = MatchOutcome(homeGoals = 0, awayGoals = 3),
        )
        val played = ManagementEngine.recordMatch(career, fixture.context, match)
        val moraleBefore = played.clubs.getValue(clubId).morale
        val expiredContext = fixture.context.copy(date = fixture.context.date.plusDays(6))
        val expired = ManagementEngine.processDay(played, expiredContext)
        assertEquals(moraleBefore - 1, expired.clubs.getValue(clubId).morale)

        val nextContext = fixture.context.copy(date = fixture.context.date.plusDays(7))
        val next = ManagementEngine.processDay(expired, nextContext)
        assertEquals(moraleBefore - 1, next.clubs.getValue(clubId).morale)
    }

    @Test
    fun `saida do treinador nao quebra mundo nem duplica treinadores`() {
        val (fixture, career) = initialized()
        val resigned = success(ManagementEngine.resignUser(career, fixture.context))
        assertNull(resigned.currentClubId)
        assertNull(resigned.management.managerMarket?.userClubId)
        assertTrue(
            resigned.management.managerHistory?.tenures?.none { it.isOngoing } == true,
        )

        var current = resigned
        for (offset in 1..60) {
            current = ManagementEngine.processDay(
                current,
                fixture.context.copy(date = fixture.context.date.plusDays(offset)),
            )
        }
        val market = current.management.managerMarket
        assertNotNull(market)
        val managerIds = market!!.clubs.mapNotNull { it.managerId }
        assertEquals(managerIds.size, managerIds.distinct().size)
        assertEquals(4, current.management.boards.size)
        assertTrue(current.management.inbox.messages.all { it.sourceKey.isNotBlank() })
    }

    @Test
    fun `staff melhor melhora canais ligados no agregado`() {
        val (_, career) = initialized()
        val clubId = ClubId(1L)
        fun effectsWithQuality(quality: Int) = StaffEngine.effectsFor(
            career.management.staff.copy(
                members = career.management.staff.members.mapValues { (_, member) ->
                    if (member.clubId == clubId && member.role != StaffRole.SCOUT) {
                        member.copy(quality = quality)
                    } else {
                        member
                    }
                },
            ),
            clubId,
        )
        val weak = effectsWithQuality(35)
        val strong = effectsWithQuality(95)
        assertTrue(strong.assistantCohesionGainMilli > weak.assistantCohesionGainMilli)
        assertTrue(strong.fitnessLoadToleranceMilli > weak.fitnessLoadToleranceMilli)
        assertTrue(strong.medicalRecoverySpeedMilli > weak.medicalRecoverySpeedMilli)
        assertTrue(strong.medicalInjuryDaysMilli < weak.medicalInjuryDaysMilli)
        assertTrue(strong.goalkeeperDevelopmentMilli > weak.goalkeeperDevelopmentMilli)
        assertTrue(strong.academyYouthDevelopmentMilli > weak.academyYouthDevelopmentMilli)
        assertTrue(
            strong.academyPotentialRealizationMilli > weak.academyPotentialRealizationMilli,
        )
    }

    @Test
    fun `save atual round trip preserva gestao integrada`() {
        val (_, career) = initialized()
        val decoded = SaveCodec.decode(SaveCodec.encode(career))
        assertTrue(decoded is SaveDecodeResult.Success)
        decoded as SaveDecodeResult.Success
        assertEquals(10, decoded.versions.schemaVersion)
        assertEquals(career.management, decoded.state.management)
        assertEquals(career.currentClubId, decoded.state.currentClubId)
    }
}
