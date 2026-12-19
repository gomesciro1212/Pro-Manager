package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.rng.RngStateSnapshot
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Integração base + treino + scout no mundo completo: fornada na criação,
 * plano do auxiliar toda semana, carga de partida no modelo único,
 * olheiros da CPU em missão, custos no ledger, harness medindo
 * desenvolvimento e save v5 preservando tudo.
 */
class DevelopmentIntegrationTest {

    private class FullWorld(
        val world: SeasonWorldState,
        val playerBases: Map<PlayerId, PlayerBase>,
        val clubBases: Map<ClubId, ClubBase>,
        val leagueBases: Map<LeagueId, LeagueBase>,
    )

    private fun fullWorld(): FullWorld {
        var nextClubId = 1L
        val leagueClubs = LinkedHashMap<CompetitionId, List<ClubId>>()
        val clubStrength = mutableMapOf<ClubId, Int>()
        val leagueStrength = mapOf(
            CompetitionDefinitions.PREMIER_LEAGUE.id to 80,
            CompetitionDefinitions.CHAMPIONSHIP.id to 72,
            CompetitionDefinitions.LA_LIGA.id to 79,
            CompetitionDefinitions.BUNDESLIGA.id to 78,
            CompetitionDefinitions.SERIE_A.id to 78,
            CompetitionDefinitions.LIGUE_1.id to 76,
            CompetitionDefinitions.BRASILEIRAO.id to 74,
            CompetitionDefinitions.MLS.id to 72,
        )
        for (definition in CompetitionDefinitions.LEAGUES) {
            val clubs = (0 until definition.expectedClubCount).map { index ->
                val clubId = ClubId(nextClubId++)
                clubStrength[clubId] =
                    leagueStrength.getValue(definition.id) + (index % 5) - 2
                clubId
            }
            leagueClubs[definition.id] = clubs
        }
        val brazilianClubs = leagueClubs.getValue(CompetitionDefinitions.BRASILEIRAO.id)
        val lowerClubs = (0 until 28).map {
            val clubId = ClubId(nextClubId++)
            clubStrength[clubId] = 64
            clubId
        }
        val estadualClubs = LinkedHashMap<CompetitionId, List<ClubId>>()
        var lowerCursor = 0
        for ((estadualIndex, definition) in CompetitionDefinitions.ESTADUAIS.withIndex()) {
            val fromBrasileirao = brazilianClubs.filterIndexed { index, _ ->
                index % CompetitionDefinitions.ESTADUAIS.size == estadualIndex
            }
            val needed = definition.expectedClubCount - fromBrasileirao.size
            estadualClubs[definition.id] =
                fromBrasileirao + lowerClubs.subList(lowerCursor, lowerCursor + needed)
            lowerCursor += needed
        }
        val allClubs = (leagueClubs.values.flatten() + lowerClubs).distinct()

        val positions = listOf(
            Position.GK, Position.GK, Position.GK,
            Position.RB, Position.RB, Position.CB, Position.CB,
            Position.CB, Position.CB, Position.LB, Position.LB,
            Position.DM, Position.DM, Position.CM, Position.CM,
            Position.CM, Position.CM, Position.AM, Position.AM,
            Position.RW, Position.RW, Position.LW, Position.LW,
            Position.ST, Position.ST,
        )
        val players = LinkedHashMap<PlayerId, PlayerCareerState>()
        val playerBases = LinkedHashMap<PlayerId, PlayerBase>()
        val ages = LinkedHashMap<PlayerId, Int>()
        var nextPlayerId = 1L
        for (clubId in allClubs) {
            val strength = clubStrength.getValue(clubId)
            for ((index, position) in positions.withIndex()) {
                val playerId = PlayerId(nextPlayerId++)
                val overall = (strength + (index % 7) - 3).coerceIn(50, 92)
                val age = 19 + (index * 3 + clubId.value.toInt()) % 17
                val wage = (overall - 50).toLong() * (overall - 50) * 60L
                val potential = minOf(92, overall + if (age <= 23) 5 else 1)
                playerBases[playerId] = PlayerBase(
                    id = playerId,
                    name = "Jogador ${playerId.value}",
                    age = age,
                    nationalityCode = "BRA",
                    clubId = clubId,
                    primaryPosition = position,
                    overall = overall,
                    potential = potential,
                    marketValueEur = (overall - 50).toLong() *
                        (overall - 50) * 20_000L,
                    weeklyWageEur = wage,
                    attributes = PlayerAttributes(
                        technical = TechnicalAttributes(
                            finishing = overall, passing = overall,
                            dribbling = overall, tackling = overall,
                            heading = overall, crossing = overall,
                            technique = overall,
                        ),
                        physical = PhysicalAttributes(
                            pace = overall, stamina = overall,
                            strength = overall, agility = overall,
                            jumping = overall,
                        ),
                        mental = MentalAttributes(
                            vision = overall, positioning = overall,
                            composure = overall, workRate = overall,
                            leadership = overall, decisionMaking = overall,
                        ),
                        goalkeeper = if (position == Position.GK) {
                            GoalkeeperAttributes(
                                reflexes = overall, handling = overall,
                                aerialReach = overall, oneOnOne = overall,
                                distribution = overall,
                            )
                        } else {
                            null
                        },
                    ),
                )
                players[playerId] = PlayerCareerState(
                    playerId = playerId,
                    clubId = clubId,
                    currentOverall = overall,
                    currentPotential = potential,
                    contract = ContractState(
                        untilSeasonYear = 2028 + index % 3,
                        weeklyWageEur = wage,
                    ),
                    squadRole = when {
                        index < 3 -> SquadRole.KEY_PLAYER
                        index < 14 -> SquadRole.FIRST_TEAM
                        index < 20 -> SquadRole.ROTATION
                        age <= 21 -> SquadRole.YOUTH
                        else -> SquadRole.BACKUP
                    },
                )
                ages[playerId] = age
            }
        }
        val countryByLeague = mapOf(
            CompetitionDefinitions.PREMIER_LEAGUE.id to "ENG",
            CompetitionDefinitions.CHAMPIONSHIP.id to "ENG",
            CompetitionDefinitions.LA_LIGA.id to "ESP",
            CompetitionDefinitions.BUNDESLIGA.id to "GER",
            CompetitionDefinitions.SERIE_A.id to "ITA",
            CompetitionDefinitions.LIGUE_1.id to "FRA",
            CompetitionDefinitions.BRASILEIRAO.id to "BRA",
            CompetitionDefinitions.MLS.id to "USA",
        )
        val leagueBases = CompetitionDefinitions.LEAGUES.associate { definition ->
            val leagueId = LeagueId(definition.id.value)
            leagueId to LeagueBase(
                id = leagueId,
                name = definition.name,
                countryCode = countryByLeague.getValue(definition.id),
                tier = if (definition.id == CompetitionDefinitions.CHAMPIONSHIP.id) 2 else 1,
                clubIds = leagueClubs.getValue(definition.id),
            )
        }
        val clubBases = allClubs.associateWith { clubId ->
            ClubBase(
                id = clubId,
                name = "Clube ${clubId.value}",
                shortName = "C${clubId.value}",
                leagueId = LeagueId(
                    leagueClubs.entries
                        .firstOrNull { clubId in it.value }?.key?.value
                        ?: CompetitionDefinitions.BRASILEIRAO.id.value,
                ),
                reputation = clubStrength.getValue(clubId),
                primaryColorArgb = 0xFF204060.toInt(),
                secondaryColorArgb = 0xFFFFFFFF.toInt(),
                stadiumCapacity = 30_000,
            )
        }
        val career = CareerState(
            careerId = "desenvolvimento",
            managerName = "Kaiser",
            currentClubId = leagueClubs
                .getValue(CompetitionDefinitions.CHAMPIONSHIP.id)[7],
            seasonYear = 2027,
            currentDayIndex = 0,
            players = players,
            clubs = allClubs.associateWith { clubId ->
                ClubCareerState(clubId = clubId, balanceEur = 80_000_000L)
            },
            rng = RngStateSnapshot(seed = 20261217L),
        )
        val world = SeasonProgression.createWorld(
            career = career,
            currentDate = GameDate(2026, 7, 1),
            leagueMemberships = leagueClubs,
            estadualMemberships = estadualClubs,
            mlsDivisionClubIds = leagueClubs
                .getValue(CompetitionDefinitions.MLS.id).chunked(6),
            playerAges = ages,
            clubBases = clubBases,
            playerBases = playerBases,
            leagueBases = leagueBases,
            developmentEnabled = true,
        )
        return FullWorld(world, playerBases, clubBases, leagueBases)
    }

    @Test
    fun `mundo com base treino e scout avanca mede e salva`() {
        val full = fullWorld()

        // Fornada já na criação: jovens gerados com base própria e idade.
        val initial = full.world.career
        assertTrue(
            "gerados na criação: ${initial.generatedPlayers.size}",
            initial.generatedPlayers.size > 400,
        )
        assertTrue(
            initial.generatedPlayers.keys.all { it in full.world.playerAges },
        )
        assertEquals(
            initial.clubs.size,
            initial.development.clubs.size,
        )

        val report = SeasonHarness.simulate(
            full.world,
            GameDate(2026, 9, 15),
            WorldMatchEngineResultProvider(full.playerBases),
            AdvanceOptions(
                playerBases = full.playerBases,
                clubBases = full.clubBases,
                leagueBases = full.leagueBases,
                peopleEnabled = true,
                financeEnabled = true,
                marketEnabled = true,
                aiMarketEnabled = true,
                developmentEnabled = true,
                aiScoutingEnabled = true,
            ),
        )
        val career = report.world.career
        val development = career.development

        // Treino: auxiliar nunca deixa clube sem plano; relatórios existem.
        assertEquals(career.clubs.size, development.trainingPlans.size)
        assertTrue(
            "relatórios de treino: ${development.trainingReports.size}",
            development.trainingReports.size > 500,
        )
        assertTrue(
            career.players.values.count { it.currentAttributes != null } > 1_000,
        )
        assertTrue(
            "carga de partida/treino registrada",
            career.players.values.any { it.acuteLoadMilli > 0 },
        )

        // Base: sub-20 dentro do teto e elenco profissional sem inchar.
        for (clubId in career.clubs.keys) {
            val youth = development.academy.youth.values.count {
                it.academyClubId == clubId &&
                    (it.status == YouthStatus.ACADEMY ||
                        it.status == YouthStatus.LOANED)
            }
            assertTrue("sub-20 do clube ${clubId.value}: $youth", youth <= 24)
            val senior = career.players.values.count {
                it.clubId == clubId && it.squadRole != SquadRole.YOUTH
            }
            assertTrue(
                "profissional do clube ${clubId.value}: $senior",
                senior in 15..28,
            )
        }

        // Scout da CPU: olheiros contratados, conhecimento e relatórios.
        assertTrue(
            "olheiros: ${development.scouting.scouts.size}",
            development.scouting.scouts.size > 100,
        )
        assertTrue(
            "conhecimento: ${development.scouting.knowledge.size}",
            development.scouting.knowledge.size > 500,
        )
        assertTrue(development.scouting.reports.isNotEmpty())
        // Estimativa nunca mais precisa que o conhecimento permite.
        for (knowledge in development.scouting.knowledge.values) {
            val minWidth = 2 + 22 * (1000 - knowledge.knowledgeMilli) / 1000
            assertTrue(
                "faixa ${knowledge.estimatedPotential.width} < mínima $minWidth",
                knowledge.estimatedPotential.width >= minWidth,
            )
            assertTrue(
                knowledge.confidence <=
                    5 + 90 * knowledge.knowledgeMilli / 1000,
            )
        }

        // Custos no ledger único.
        val types = career.financeLedger.map { it.type }.toSet()
        assertTrue(FinanceEntryType.ACADEMY_COSTS in types)
        assertTrue(FinanceEntryType.SCOUT_WAGES in types)

        // Harness mede desenvolvimento e reposição do mundo.
        assertTrue(report.development.generatedYouth > 400)
        assertTrue(report.development.averageOverallChangeByAgeBand.isNotEmpty())
        assertTrue(report.development.scoutReports > 0)
        assertTrue(report.development.academyCostsEur > 0L)
        assertTrue(report.development.scoutWagesEur > 0L)
        assertTrue(report.renderText().contains("Desenvolvimento:"))

        // A faixa estimada dos gerados é de potencial, não de overall
        // (overall é exato e visível): o ponto médio fica perto do
        // potencial médio e longe do overall médio dos jovens.
        val potentialGap = kotlin.math.abs(
            report.development.generatedAveragePotential -
                report.development.generatedAverageEstimatedPotentialMidpoint,
        )
        val overallGap = kotlin.math.abs(
            report.development.generatedAverageOverall -
                report.development.generatedAverageEstimatedPotentialMidpoint,
        )
        assertTrue(
            "gap potencial $potentialGap vs gap overall $overallGap",
            potentialGap <= 8.0 && potentialGap < overallGap,
        )
        assertTrue(
            report.renderText().contains("faixa estimada de potencial"),
        )

        // Save v5 preserva base/treino/scout e o mundo inteiro.
        val encoded = SaveCodec.encodeWorld(report.world)
        assertTrue(encoded.contains("schemaVersion=10"))
        val decoded = SaveCodec.decode(encoded)
        assertTrue(decoded is SaveDecodeResult.Success)
        decoded as SaveDecodeResult.Success
        // Diagnóstico por componente: se o round trip perder algo, a
        // falha nomeia a seção em vez de só dizer "carreiras diferem".
        val restored = decoded.state
        val differingPlayer = career.players.entries.firstOrNull { (id, player) ->
            restored.players[id] != player
        }
        assertTrue(
            "players diferem em ${differingPlayer?.key}: " +
                "antes=${differingPlayer?.value} " +
                "depois=${differingPlayer?.let { restored.players[it.key] }} " +
                "tamanhos=${career.players.size}/${restored.players.size}",
            differingPlayer == null && career.players.size == restored.players.size,
        )
        assertEquals("clubs", career.clubs, restored.clubs)
        assertEquals("rng", career.rng, restored.rng)
        assertEquals("market", career.market, restored.market)
        assertEquals("financeLedger", career.financeLedger, restored.financeLedger)
        assertEquals(
            "generatedPlayers",
            career.generatedPlayers,
            restored.generatedPlayers,
        )
        assertEquals("management", career.management, restored.management)
        assertEquals("tactics", career.tactics, restored.tactics)
        assertEquals("retirement", career.retirement, restored.retirement)
        val restoredDevelopment = restored.development
        assertEquals(
            "trainingPlans",
            development.trainingPlans,
            restoredDevelopment.trainingPlans,
        )
        assertEquals(
            "trainingReports",
            development.trainingReports,
            restoredDevelopment.trainingReports,
        )
        assertEquals(
            "developmentClubs",
            development.clubs,
            restoredDevelopment.clubs,
        )
        assertEquals("academy", development.academy, restoredDevelopment.academy)
        assertEquals(
            "scouting",
            development.scouting,
            restoredDevelopment.scouting,
        )
        assertEquals(career, restored)
        assertEquals(report.world, decoded.world)
    }
}
