package com.kaiser.promanager.core.save

import com.kaiser.promanager.core.market.TestWorld
import com.kaiser.promanager.core.model.AcademyIntakeRecord
import com.kaiser.promanager.core.model.AcademyState
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.DevelopmentState
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.IndividualTrainingFocus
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
import com.kaiser.promanager.core.model.TrainingFocus
import com.kaiser.promanager.core.model.TrainingIntensity
import com.kaiser.promanager.core.model.TrainingReportEntry
import com.kaiser.promanager.core.model.TrainingReportFlag
import com.kaiser.promanager.core.model.WeeklyTrainingPlan
import com.kaiser.promanager.core.model.WeeklyTrainingReport
import com.kaiser.promanager.core.model.YouthOrigin
import com.kaiser.promanager.core.model.YouthPlayerState
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.rng.RngStateSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevelopmentSaveCodecTest {

    private fun stateWithDevelopment(): CareerState {
        val (club, _) = TestWorld.club(10L)
        val generatedId = PlayerId(9_000_000_001L)
        val generatedBase = TestWorld.playerBase(
            id = generatedId.value,
            clubId = 10L,
            overall = 58,
            potential = 82,
            age = 17,
            position = Position.CM,
        )
        val generatedState = TestWorld.playerState(
            id = generatedId.value,
            clubId = 10L,
            overall = 58,
            potential = 82,
        ).copy(
            currentAttributes = TestWorld.attributes(Position.CM, 59),
            acuteLoadMilli = 12_345,
            chronicLoadMilli = 10_000,
            developmentProgressMilli = 250,
            lastTrainingEpochDay = 20_000L,
        )
        val knowledge = PlayerKnowledgeState(
            clubId = ClubId(10L),
            playerId = PlayerId(99L),
            knowledgeMilli = 640,
            observations = 4,
            lastObservedEpochDay = 20_010L,
            estimatedPotential = EstimateRange(78, 86),
            estimatedAttributes = mapOf("passing" to EstimateRange(70, 79)),
            confidence = 68,
            presetFit = 81,
        )
        val shortlist = ShortlistEntryState(
            clubId = ClubId(10L),
            playerId = PlayerId(99L),
            addedEpochDay = 20_011L,
            priority = 5,
            note = "encaixa no preset",
        )
        return CareerState(
            careerId = "dev",
            managerName = "Kaiser",
            currentClubId = ClubId(10L),
            seasonYear = 2027,
            currentDayIndex = 0,
            players = mapOf(generatedId to generatedState),
            clubs = mapOf(club.clubId to club),
            rng = RngStateSnapshot(seed = 7L),
            development = DevelopmentState(
                trainingPlans = mapOf(
                    ClubId(10L) to WeeklyTrainingPlan(
                        clubId = ClubId(10L),
                        weekStartEpochDay = 20_000L,
                        collectiveFocus = TrainingFocus.TACTICAL_PRESET,
                        intensity = TrainingIntensity.HIGH,
                        presetId = "pressao_alta",
                        individualFocuses = listOf(
                            IndividualTrainingFocus(generatedId, TrainingFocus.TECHNICAL, 1),
                        ),
                        preparedByAssistant = false,
                    ),
                ),
                trainingReports = listOf(
                    WeeklyTrainingReport(
                        clubId = ClubId(10L),
                        weekStartEpochDay = 19_993L,
                        entries = listOf(
                            TrainingReportEntry(
                                playerId = generatedId,
                                overallBefore = 57,
                                overallAfter = 58,
                                fatigueBefore = 30,
                                fatigueAfter = 44,
                                loadPoints = 85,
                                flags = setOf(TrainingReportFlag.EVOLVED),
                                reason = "foco técnico",
                            ),
                        ),
                        summary = "semana boa",
                    ),
                ),
                clubs = mapOf(
                    ClubId(10L) to ClubDevelopmentState(
                        clubId = ClubId(10L),
                        academyLevel = 4,
                        trainingFacilitiesLevel = 4,
                        assistantQuality = 78,
                        youthCoachQuality = 82,
                        fitnessCoachQuality = 74,
                        academyInvestmentWeeklyEur = 55_000L,
                        lastAcademyIntakeSeasonYear = 2027,
                    ),
                ),
                academy = AcademyState(
                    youth = mapOf(
                        generatedId to YouthPlayerState(
                            playerId = generatedId,
                            academyClubId = ClubId(10L),
                            intakeSeasonYear = 2027,
                            origin = YouthOrigin.GENERATED,
                            status = YouthStatus.ACADEMY,
                            estimatedPotentialLow = 72,
                            estimatedPotentialHigh = 88,
                            careerExpectation = 65,
                            professionalMinutes = 120,
                            developmentScoreMilli = 610,
                        ),
                    ),
                    intakes = listOf(
                        AcademyIntakeRecord(
                            clubId = ClubId(10L),
                            seasonYear = 2027,
                            playerIds = listOf(generatedId),
                            generatedCount = 1,
                        ),
                    ),
                    nextGeneratedSequence = 2L,
                ),
                scouting = ScoutingState(
                    scouts = mapOf(
                        "scout-1" to ScoutState(
                            scoutId = "scout-1",
                            clubId = ClubId(10L),
                            name = "Olheira Um",
                            level = 4,
                            specialty = ScoutSpecialty.YOUTH,
                            regionCode = "BRA",
                            weeklyWageEur = 18_000L,
                            contractUntilSeasonYear = 2029,
                        ),
                    ),
                    missions = mapOf(
                        "mission-1" to ScoutMissionState(
                            missionId = "mission-1",
                            clubId = ClubId(10L),
                            scoutId = "scout-1",
                            regionCode = "BRA",
                            position = Position.CM,
                            specialty = ScoutSpecialty.YOUTH,
                            startedEpochDay = 20_000L,
                            endsEpochDay = 20_021L,
                            targetPlayerIds = listOf(PlayerId(99L)),
                        ),
                    ),
                    knowledge = mapOf(knowledge.key to knowledge),
                    reports = listOf(
                        ScoutReportState(
                            reportId = "report-1",
                            clubId = ClubId(10L),
                            playerId = PlayerId(99L),
                            scoutId = "scout-1",
                            createdEpochDay = 20_010L,
                            overall = 74,
                            estimatedPotential = EstimateRange(78, 86),
                            estimatedAttributes = mapOf("passing" to EstimateRange(70, 79)),
                            confidence = 68,
                            presetFit = 81,
                            recommendation = ScoutRecommendation.SHORTLIST,
                            summary = "vale acompanhar",
                        ),
                    ),
                    shortlist = mapOf(shortlist.key to shortlist),
                    nextScoutSequence = 2L,
                    nextMissionSequence = 2L,
                    nextReportSequence = 2L,
                ),
                processedTrainingWeeks = setOf("10:19993"),
                processedAcademyIntakes = setOf("10:2027"),
                lastProcessedEpochDay = 20_011L,
                currentWeekStartEpochDay = 20_007L,
                currentWeekMinutes = mapOf(generatedId to 73),
                recentWeekMinutes = listOf(
                    mapOf(generatedId to 90),
                    mapOf(generatedId to 45),
                ),
            ),
            generatedPlayers = mapOf(generatedId to generatedBase),
        )
    }

    private fun decodeSuccess(text: String): SaveDecodeResult.Success =
        when (val result = SaveCodec.decode(text)) {
            is SaveDecodeResult.Success -> result
            is SaveDecodeResult.Failure ->
                throw AssertionError("decode deveria funcionar, erro: ${result.error}")
        }

    @Test
    fun `round trip atual preserva base treino scout e jogador gerado`() {
        val state = stateWithDevelopment()
        val encoded = SaveCodec.encode(state)
        assertTrue(encoded.contains("schemaVersion=10"))
        val decoded = decodeSuccess(encoded)
        assertEquals(state, decoded.state)
        assertNull(decoded.migratedFromSchemaVersion)
    }

    @Test
    fun `save v3 migra sem fabricar desenvolvimento`() {
        val encoded = SaveCodec.encode(stateWithDevelopment())
        val lines = encoded.lines()
        // Payload v3 de verdade: sem tudo que v4..v10 acrescentaram
        // (desenvolvimento/gerados, gestão, avatar/tema, táticas,
        // aposentadoria e resíduo de moral), não só sem desenvolvimento.
        val payload = SaveCodec.expandCompactPayload(lines.drop(6))
            .filterNot { line ->
            line.startsWith("development.") ||
                line.startsWith("generatedPlayer.") ||
                line.startsWith("management.") ||
                line.startsWith("tactics.") ||
                line.startsWith("retirement.") ||
                line.startsWith("career.managerAvatar=") ||
                line.startsWith("career.managerThemeId=") ||
                line.contains(".currentAttributes=") ||
                line.contains(".acuteLoadMilli=") ||
                line.contains(".chronicLoadMilli=") ||
                line.contains(".developmentProgressMilli=") ||
                line.contains(".lastTrainingEpochDay=") ||
                line.contains(".moraleProgressMilli=")
        }.joinToString("\n")
        val header = listOf(
            "PM-SAVE",
            "schemaVersion=3",
            "contentVersion=1",
            "engineVersion=3",
            "rngVersion=1",
            "checksum=${SaveCodec.checksumHex(payload)}",
        ).joinToString("\n")
        val decoded = decodeSuccess(header + "\n" + payload)
        assertEquals(3, decoded.migratedFromSchemaVersion)
        assertEquals(DevelopmentState(), decoded.state.development)
        assertTrue(decoded.state.generatedPlayers.isEmpty())
        assertNull(decoded.state.players.values.single().currentAttributes)
        assertEquals(0, decoded.state.players.values.single().acuteLoadMilli)
        assertEquals(0, decoded.state.players.values.single().moraleProgressMilli)
        assertTrue(decoded.state.management.boards.isEmpty())
        assertTrue(decoded.state.tactics.isEmpty())
        assertTrue(decoded.state.retirement.announcements.isEmpty())
        assertNull(decoded.state.managerAvatar)
        assertNull(decoded.state.managerThemeId)
    }
}
