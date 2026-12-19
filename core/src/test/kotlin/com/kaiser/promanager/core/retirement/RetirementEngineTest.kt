package com.kaiser.promanager.core.retirement

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.market.TestWorld
import com.kaiser.promanager.core.model.AcademyState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ClubTacticsState
import com.kaiser.promanager.core.model.DevelopmentState
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.Formation
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.LineupSlot
import com.kaiser.promanager.core.model.MarketState
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.OfferRecord
import com.kaiser.promanager.core.model.PlayerExitReason
import com.kaiser.promanager.core.model.PlayerKnowledgeState

import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.RetirementAnnouncement
import com.kaiser.promanager.core.model.RetirementState
import com.kaiser.promanager.core.model.RoleInstruction
import com.kaiser.promanager.core.model.ScoutingState
import com.kaiser.promanager.core.model.SeasonStats
import com.kaiser.promanager.core.model.ShortlistEntryState
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.YouthOrigin
import com.kaiser.promanager.core.model.YouthPlayerState
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetirementEngineTest {

    @Test
    fun `probabilidade cresce com idade e goleiro aposenta mais tarde`() {
        fun prob(age: Int, position: Position = Position.ST) =
            RetirementEngine.retirementProbabilityMilli(
                age = age,
                position = position,
                minutesThisSeason = 1200,
                injuryDaysRemaining = 0,
                overall = 72,
                contractYearsLeft = 1,
            )

        assertEquals(0, prob(28))
        assertTrue(prob(33) > prob(31))
        assertTrue(prob(36) > prob(33))
        // Mesma idade, goleiro bem menos propenso que jogador de linha.
        assertTrue(prob(36, Position.GK) < prob(36, Position.ST))
        assertEquals(prob(33, Position.ST), prob(36, Position.GK))
        assertEquals(1000, prob(RetirementEngine.HARD_RETIREMENT_AGE))
    }

    @Test
    fun `minutos lesao overall e contrato movem a probabilidade`() {
        fun prob(
            minutes: Int = 1200,
            injuryDays: Int = 0,
            overall: Int = 72,
            contractYearsLeft: Int? = 1,
        ) = RetirementEngine.retirementProbabilityMilli(
            age = 34,
            position = Position.ST,
            minutesThisSeason = minutes,
            injuryDaysRemaining = injuryDays,
            overall = overall,
            contractYearsLeft = contractYearsLeft,
        )

        assertTrue(prob(minutes = 100) > prob())
        assertTrue(prob(minutes = 3000) < prob())
        assertTrue(prob(injuryDays = 120) > prob())
        assertTrue(prob(overall = 85) < prob())
        assertTrue(prob(overall = 60) > prob())
        assertTrue(prob(contractYearsLeft = null) > prob())
        assertTrue(prob(contractYearsLeft = 4) < prob())
    }

    @Test
    fun `anuncio de referencia do usuario gera mensagem e mexe no vestiario`() {
        val (clubState, _) = TestWorld.club(1L)
        val veteran = TestWorld.playerState(
            id = 10L, clubId = 1L, overall = 80, role = SquadRole.KEY_PLAYER,
            stats = SeasonStats(appearances = 20, starts = 18, minutesPlayed = 1500),
        )
        val teammate = TestWorld.playerState(id = 11L, clubId = 1L, morale = 50)
        val career = TestWorld.career(
            clubs = listOf(clubState),
            players = mapOf(
                veteran.playerId to veteran,
                teammate.playerId to teammate,
            ),
            currentClubId = 1L,
        )
        val bases = mapOf(
            veteran.playerId to TestWorld.playerBase(
                id = 10L, clubId = 1L, overall = 80, age = 45,
            ),
            teammate.playerId to TestWorld.playerBase(id = 11L, clubId = 1L),
        )
        val ages = mapOf(veteran.playerId to 45, teammate.playerId to 25)

        val result = RetirementEngine.announceRetirements(
            career = career,
            playerBases = bases,
            playerAges = ages,
            date = GameDate(2027, 2, 1),
            effectiveSeasonYear = 2027,
            cohortKey = RetirementEngine.COHORT_EUROPE,
            cohortClubIds = setOf(ClubId(1L)),
        )

        assertEquals(listOf(veteran.playerId), result.announcedPlayerIds)
        // Anunciar não tira de campo: continua no elenco até a virada.
        assertTrue(result.career.players.containsKey(veteran.playerId))
        val inbox = result.career.management.inbox
        assertEquals(1, inbox.messages.size)
        assertTrue(inbox.messages.single().body.contains("aposentadoria"))
        assertTrue(
            result.career.players.getValue(teammate.playerId).morale > 50,
        )
        assertTrue(result.career.clubs.getValue(ClubId(1L)).morale > 50)

        // Idempotente: mesma temporada/coorte não sorteia de novo.
        val again = RetirementEngine.announceRetirements(
            career = result.career,
            playerBases = bases,
            playerAges = ages,
            date = GameDate(2027, 2, 1),
            effectiveSeasonYear = 2027,
            cohortKey = RetirementEngine.COHORT_EUROPE,
            cohortClubIds = setOf(ClubId(1L)),
        )
        assertTrue(again.alreadyProcessed)
        assertEquals(result.career, again.career)
    }

    @Test
    fun `saida efetivada limpa o mundo vivo e arquiva a historia`() {
        val (clubState, _) = TestWorld.club(1L)
        val (buyerState, _) = TestWorld.club(2L)
        val veteran = TestWorld.playerState(
            id = 10L, clubId = 1L, overall = 78, role = SquadRole.FIRST_TEAM,
            stats = SeasonStats(
                appearances = 30, starts = 25, goals = 8, assists = 5,
                minutesPlayed = 2100,
            ),
        )
        val negotiation = NegotiationState(
            id = 1L,
            kind = NegotiationKind.TRANSFER,
            playerId = veteran.playerId,
            buyerClubId = ClubId(2L),
            sellerClubId = ClubId(1L),
            status = NegotiationStatus.OPEN,
            terms = NegotiationTerms(
                feeEur = 1_000_000L, upfrontEur = 1_000_000L,
                weeklyWageEur = 30_000L, contractYears = 2,
            ),
            openedEpochDay = GameDate(2027, 6, 1).epochDay,
            expiresEpochDay = GameDate(2027, 6, 15).epochDay,
            lastOfferFromClubId = ClubId(2L),
            history = listOf(
                OfferRecord(
                    GameDate(2027, 6, 1).epochDay, ClubId(2L),
                    NegotiationTerms(
                        feeEur = 1_000_000L, upfrontEur = 1_000_000L,
                        weeklyWageEur = 30_000L, contractYears = 2,
                    ),
                    "proposta aberta",
                ),
            ),
        )
        val career = TestWorld.career(
            clubs = listOf(clubState, buyerState),
            players = mapOf(veteran.playerId to veteran),
            currentClubId = 1L,
        ).copy(
            market = MarketState(
                negotiations = listOf(negotiation),
                nextNegotiationId = 2L,
            ),
            tactics = mapOf(
                ClubId(1L) to ClubTacticsState(
                    formation = Formation.F_4_4_2,
                    starters = listOf(
                        LineupSlot(
                            Position.ST, veteran.playerId,
                            RoleInstruction.DEFAULT,
                        ),
                    ),
                    captainId = veteran.playerId,
                    assistantManaged = false,
                ),
            ),
            development = DevelopmentState(
                scouting = ScoutingState(
                    knowledge = mapOf(
                        "2:10" to PlayerKnowledgeState(
                            clubId = ClubId(2L),
                            playerId = veteran.playerId,
                            estimatedPotential = EstimateRange(70, 80),
                        ),
                    ),
                    shortlist = mapOf(
                        "2:10" to ShortlistEntryState(
                            clubId = ClubId(2L),
                            playerId = veteran.playerId,
                            addedEpochDay = 0L,
                        ),
                    ),
                ),
            ),
            retirement = RetirementState(
                announcements = mapOf(
                    veteran.playerId to RetirementAnnouncement(
                        playerId = veteran.playerId,
                        clubId = ClubId(1L),
                        announcedEpochDay = GameDate(2027, 2, 1).epochDay,
                        effectiveSeasonYear = 2027,
                        probabilityMilli = 600,
                        reason = "Anunciou a aposentadoria aos 37 anos.",
                    ),
                ),
            ),
        )
        val bases = mapOf(
            veteran.playerId to TestWorld.playerBase(
                id = 10L, clubId = 1L, overall = 78, age = 37,
            ),
        )

        val result = RetirementEngine.executeExits(
            career = career,
            playerBases = bases,
            playerAges = mapOf(veteran.playerId to 37),
            date = GameDate(2027, 7, 1),
            seasonYear = 2027,
            cohortKey = RetirementEngine.COHORT_EUROPE,
            cohortClubIds = setOf(ClubId(1L), ClubId(2L)),
        )

        assertEquals(1, result.exits.size)
        val record = result.exits.single()
        assertEquals(PlayerExitReason.RETIREMENT, record.reason)
        assertEquals(8, record.finalSeasonStats.goals)
        val after = result.career
        assertFalse(after.players.containsKey(veteran.playerId))
        assertTrue(after.retirement.announcements.isEmpty())
        assertEquals(listOf(record), after.retirement.exits)
        // Negociação ativa cancelada, olheiro esquece, tática desfalcada
        // volta para o auxiliar.
        assertEquals(
            NegotiationStatus.WITHDRAWN,
            after.market.negotiations.single().status,
        )
        assertTrue(after.development.scouting.knowledge.isEmpty())
        assertTrue(after.development.scouting.shortlist.isEmpty())
        val tactics = after.tactics.getValue(ClubId(1L))
        assertTrue(tactics.starters.isEmpty())
        assertEquals(null, tactics.captainId)
        assertTrue(tactics.assistantManaged)
        // Despedida de relevante do usuário vira mensagem.
        assertTrue(
            after.management.inbox.messages.any {
                it.sourceKey.startsWith("retirement:exit:")
            },
        )

        val again = RetirementEngine.executeExits(
            career = after,
            playerBases = bases,
            playerAges = emptyMap(),
            date = GameDate(2027, 7, 1),
            seasonYear = 2027,
            cohortKey = RetirementEngine.COHORT_EUROPE,
            cohortClubIds = setOf(ClubId(1L), ClubId(2L)),
        )
        assertTrue(again.alreadyProcessed)
        assertEquals(after, again.career)
    }

    @Test
    fun `agente livre vencido e jovem dispensado saem quem evoluiu fica`() {
        val (clubState, _) = TestWorld.club(1L)
        val oldFree = TestWorld.playerState(
            id = 20L, clubId = null, overall = 64, withContract = false,
        )
        val youngFreeGood = TestWorld.playerState(
            id = 21L, clubId = null, overall = 74, withContract = false,
        )
        val releasedYouth = TestWorld.playerState(
            id = 22L, clubId = null, overall = 60, withContract = false,
            role = SquadRole.YOUTH,
        )
        val exitDate = GameDate(2027, 7, 1)
        val career = TestWorld.career(
            clubs = listOf(clubState),
            players = listOf(oldFree, youngFreeGood, releasedYouth)
                .associateBy { it.playerId },
        ).copy(
            development = DevelopmentState(
                academy = AcademyState(
                    youth = mapOf(
                        releasedYouth.playerId to YouthPlayerState(
                            playerId = releasedYouth.playerId,
                            academyClubId = ClubId(1L),
                            intakeSeasonYear = 2024,
                            origin = YouthOrigin.GENERATED,
                            status = YouthStatus.RELEASED,
                            estimatedPotentialLow = 55,
                            estimatedPotentialHigh = 70,
                            professionalMinutes = 120,
                        ),
                    ),
                ),
            ),
            retirement = RetirementState(
                freeAgentSinceEpochDay = mapOf(
                    oldFree.playerId to exitDate.epochDay - 800L,
                    youngFreeGood.playerId to exitDate.epochDay - 800L,
                    releasedYouth.playerId to exitDate.epochDay - 400L,
                ),
            ),
        )
        val bases = listOf(oldFree, youngFreeGood, releasedYouth).associate {
            it.playerId to TestWorld.playerBase(
                id = it.playerId.value, clubId = null,
                overall = it.currentOverall,
            )
        }
        val ages = mapOf(
            oldFree.playerId to 31,
            youngFreeGood.playerId to 24,
            releasedYouth.playerId to 21,
        )

        val result = RetirementEngine.executeExits(
            career = career,
            playerBases = bases,
            playerAges = ages,
            date = exitDate,
            seasonYear = 2027,
            cohortKey = RetirementEngine.COHORT_EUROPE,
            cohortClubIds = setOf(ClubId(1L)),
            includeFreeAgents = true,
        )

        val reasons = result.exits.associate { it.playerId to it.reason }
        assertEquals(
            PlayerExitReason.LONG_TERM_FREE_AGENT, reasons[oldFree.playerId],
        )
        assertEquals(
            PlayerExitReason.RELEASED_YOUTH_NO_PROGRESS,
            reasons[releasedYouth.playerId],
        )
        // Overall 74 espera mais: 800 dias ainda não vencem o prazo dele.
        assertTrue(result.career.players.containsKey(youngFreeGood.playerId))
        // Registro da base fica como história do jovem que saiu.
        assertTrue(
            result.career.development.academy.youth
                .containsKey(releasedYouth.playerId),
        )
    }

    @Test
    fun `cpu abaixo do piso repoe com base e agente livre`() {
        val (clubState, clubBase) = TestWorld.club(1L)
        val (states, bases) = TestWorld.squad(
            clubId = 1L, firstId = 100L, count = 14, overall = 70,
        )
        val youth = TestWorld.playerState(
            id = 200L, clubId = 1L, overall = 66, role = SquadRole.YOUTH,
        )
        val freeAgents = (300L..306L).map { id ->
            TestWorld.playerState(
                id = id, clubId = null, overall = 68, withContract = false,
            )
        }
        val allStates = states + (youth.playerId to youth) +
            freeAgents.associateBy { it.playerId }
        val allBases = bases + (youth.playerId to TestWorld.playerBase(
            id = 200L, clubId = 1L, overall = 66, age = 19,
        )) + freeAgents.associate {
            it.playerId to TestWorld.playerBase(
                id = it.playerId.value, clubId = null, overall = 68, age = 26,
                weeklyWageEur = 10_000L,
            )
        }
        val career = TestWorld.career(
            clubs = listOf(clubState),
            players = allStates,
            currentClubId = 999L,
        ).copy(
            development = DevelopmentState(
                academy = AcademyState(
                    youth = mapOf(
                        youth.playerId to YouthPlayerState(
                            playerId = youth.playerId,
                            academyClubId = ClubId(1L),
                            intakeSeasonYear = 2026,
                            origin = YouthOrigin.GENERATED,
                            status = YouthStatus.ACADEMY,
                            estimatedPotentialLow = 62,
                            estimatedPotentialHigh = 78,
                        ),
                    ),
                ),
            ),
        )
        val ages = allStates.keys.associateWith { id ->
            when (id) {
                youth.playerId -> 19
                else -> if (id.value >= 300L) 26 else 25
            }
        }

        val after = RetirementEngine.replenishCpuSquads(
            career = career,
            playerBases = allBases,
            clubBases = mapOf(ClubId(1L) to clubBase),
            playerAges = ages,
            date = GameDate(2027, 7, 1),
            seasonYear = 2028,
        )

        assertTrue(
            RetirementEngine.squadSize(after, ClubId(1L)) >= 18,
        )
        assertEquals(
            YouthStatus.PROMOTED,
            after.development.academy.youth.getValue(youth.playerId).status,
        )
    }

    @Test
    fun `save atual grava aposentadoria e v7 migra vazio`() {
        val (clubState, _) = TestWorld.club(1L)
        val player = TestWorld.playerState(id = 10L, clubId = 1L)
        val career = TestWorld.career(
            clubs = listOf(clubState),
            players = mapOf(player.playerId to player),
            currentClubId = 1L,
        ).copy(
            retirement = RetirementState(
                announcements = mapOf(
                    player.playerId to RetirementAnnouncement(
                        playerId = player.playerId,
                        clubId = ClubId(1L),
                        announcedEpochDay = 20_000L,
                        effectiveSeasonYear = 2027,
                        probabilityMilli = 420,
                        reason = "Anunciou a aposentadoria aos 35 anos.",
                    ),
                ),
                processedAnnouncementKeys = setOf("2027:europe-mls"),
                processedExitKeys = setOf("2026:europe-mls"),
            ),
        )

        val encoded = SaveCodec.encode(career)
        assertTrue(encoded.contains("schemaVersion=10"))
        val decoded = SaveCodec.decode(encoded)
        assertTrue(decoded is SaveDecodeResult.Success)
        decoded as SaveDecodeResult.Success
        assertEquals(career.retirement, decoded.state.retirement)
        assertEquals(null, decoded.migratedFromSchemaVersion)

        // Save v7: sem aposentadoria (v8) nem resíduo de moral (v9),
        // migra com aposentadoria vazia e resíduo zero.
        val payload = SaveCodec.expandCompactPayload(encoded.lines().drop(6))
            .filterNot { line ->
                line.startsWith("retirement.") ||
                    line.contains(".moraleProgressMilli=")
            }
            .joinToString("\n")
        val header = listOf(
            "PM-SAVE",
            "schemaVersion=7",
            "contentVersion=1",
            "engineVersion=5",
            "rngVersion=1",
            "checksum=${SaveCodec.checksumHex(payload)}",
        ).joinToString("\n")
        val migrated = SaveCodec.decode(header + "\n" + payload)
        assertTrue(migrated is SaveDecodeResult.Success)
        migrated as SaveDecodeResult.Success
        assertEquals(7, migrated.migratedFromSchemaVersion)
        assertEquals(RetirementState(), migrated.state.retirement)
        assertEquals(
            0,
            migrated.state.players.values.single().moraleProgressMilli,
        )
    }

    @Test
    fun `lesao longa antecipa anuncio no motivo`() {
        val (clubState, _) = TestWorld.club(1L)
        val veteran = TestWorld.playerState(
            id = 10L, clubId = 1L, overall = 70,
        ).copy(
            injury = InjuryState(
                type = "lesão no joelho", daysRemaining = 120,
                cause = "carga acumulada",
            ),
        )
        val career = TestWorld.career(
            clubs = listOf(clubState),
            players = mapOf(veteran.playerId to veteran),
        )
        val result = RetirementEngine.announceRetirements(
            career = career,
            playerBases = mapOf(
                veteran.playerId to TestWorld.playerBase(
                    id = 10L, clubId = 1L, overall = 70, age = 45,
                ),
            ),
            playerAges = mapOf(veteran.playerId to 45),
            date = GameDate(2027, 2, 1),
            effectiveSeasonYear = 2027,
            cohortKey = RetirementEngine.COHORT_EUROPE,
            cohortClubIds = setOf(ClubId(1L)),
        )
        val announcement = result.career.retirement.announcements
            .getValue(veteran.playerId)
        assertTrue(announcement.reason.contains("lesão longa"))
    }
}
