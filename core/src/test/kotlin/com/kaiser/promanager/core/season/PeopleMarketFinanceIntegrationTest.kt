package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubCareerState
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
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.rng.RngStateSnapshot
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Integração da frente pessoas + mercado + finanças: mundo completo com
 * elencos reais (25 por clube), motor de partida lendo o estado vivo,
 * mercado da IA girando na janela, finanças no ledger e save v3 com
 * round-trip do mundo inteiro.
 */
class PeopleMarketFinanceIntegrationTest {

    private class FullWorld(
        val world: SeasonWorldState,
        val playerBases: Map<PlayerId, PlayerBase>,
        val clubBases: Map<ClubId, ClubBase>,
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
                playerBases[playerId] = PlayerBase(
                    id = playerId,
                    name = "Jogador ${playerId.value}",
                    age = age,
                    nationalityCode = "BRA",
                    clubId = clubId,
                    primaryPosition = position,
                    overall = overall,
                    potential = minOf(92, overall + if (age <= 23) 5 else 1),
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
                    currentPotential = minOf(92, overall + if (age <= 23) 5 else 1),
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
            careerId = "integracao",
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
        )
        return FullWorld(world, playerBases, clubBases)
    }

    private fun options(full: FullWorld) = AdvanceOptions(
        playerBases = full.playerBases,
        clubBases = full.clubBases,
        peopleEnabled = true,
        financeEnabled = true,
        marketEnabled = true,
        aiMarketEnabled = true,
    )

    @Test
    fun `mundo com mercado financas e pessoas avanca e faz round trip no save v3`() {
        val full = fullWorld()
        val advanced = SeasonProgression.advanceTo(
            full.world,
            GameDate(2026, 9, 15),
            WorldMatchEngineResultProvider(full.playerBases),
            options(full),
        ).world
        val career = advanced.career

        // Pessoas: quem jogou tem minutos/nota registrados no estado.
        val played = career.players.values.filter { it.stats.minutesPlayed > 0 }
        assertTrue("jogadores com minutos: ${played.size}", played.size > 1_000)
        assertTrue(played.any { it.stats.ratedAppearances > 0 })
        assertTrue(career.players.values.any { it.accumulatedFatigue > 0 })

        // Mercado: a janela de verão girou sem o jogador.
        assertTrue(
            "movimentações: ${career.market.history.size}",
            career.market.history.size > 50,
        )
        // Nenhum elenco profissional esvaziou abaixo do mínimo nem
        // passou do teto (jovem YOUTH não ocupa vaga profissional).
        val seniorSizes = MarketEngine.squadSizesByClub(career)
        for (clubId in career.clubs.keys) {
            val senior = seniorSizes[clubId] ?: 0
            val total = career.players.values.count { it.clubId == clubId }
            assertTrue(
                "profissional do clube ${clubId.value}: $senior (total $total)",
                senior in MarketEngine.MIN_SQUAD_SIZE..MarketEngine.MAX_SQUAD_SIZE,
            )
        }

        // Finanças: folha, patrocínio e bilheteria no ledger único, e o
        // saldo fecha com abertura + soma dos lançamentos de cada clube.
        val types = career.financeLedger.map { it.type }.toSet()
        assertTrue(FinanceEntryType.WAGES_PAID in types)
        assertTrue(FinanceEntryType.SPONSOR_INCOME in types)
        assertTrue(FinanceEntryType.TICKET_INCOME in types)
        for ((clubId, club) in career.clubs) {
            val ledgerSum = career.financeLedger
                .filter { it.clubId == clubId }
                .sumOf { it.amountEur }
            assertEquals(
                "saldo do clube ${clubId.value} fecha com o ledger",
                80_000_000L + ledgerSum,
                club.balanceEur,
            )
        }

        // Save v3: mundo inteiro (pessoas, mercado, ledger) round-trip.
        val encoded = SaveCodec.encodeWorld(advanced)
        assertTrue(encoded.contains("schemaVersion=10"))
        val decoded = SaveCodec.decode(encoded)
        assertTrue(decoded is SaveDecodeResult.Success)
        decoded as SaveDecodeResult.Success
        assertNull(decoded.migratedFromSchemaVersion)
        assertEquals(career, decoded.state)
        assertEquals(advanced.competitions, decoded.world?.competitions)
        assertEquals(advanced.currentDate, decoded.world?.currentDate)
    }

    @Test
    fun `harness com mercado ligado reporta janela folha e forca`() {
        val full = fullWorld()
        val report = SeasonHarness.simulate(
            full.world,
            GameDate(2026, 9, 15),
            WorldMatchEngineResultProvider(full.playerBases),
            options(full),
        )
        assertTrue(report.marketWindows.any { it.windowKey.startsWith("SUMMER") })
        assertTrue(report.marketWindows.sumOf { it.movements } > 50)
        assertEquals(full.world.career.clubs.size, report.wageBillByClub.size)
        assertTrue(report.strengthSnapshots.isNotEmpty())
        assertTrue(report.strengthSnapshots.last().clubsMeasured > 100)
        assertTrue(report.renderText().contains("Mercado por janela"))
    }

    @Test
    fun `save v2 migra com mercado e financas neutros`() {
        val full = fullWorld()
        val encoded = SaveCodec.encode(full.world.career)
        val lines = encoded.lines()
        val checksumIndex = lines.indexOfFirst { it.startsWith("checksum=") }
        // Payload v2 de verdade: sem tudo que v3..v10 acrescentaram
        // (pessoas/mercado/finanças, desenvolvimento/gerados, gestão,
        // avatar/tema, táticas, aposentadoria e resíduo de moral).
        val v3OnlyPrefixes = listOf(
            "market.", "finance.", "development.", "generatedPlayer.",
            "management.", "tactics.", "retirement.",
            "career.managerAvatar", "career.managerThemeId",
        )
        val v3OnlySuffixes = listOf(
            ".injuryDays", ".injuryCause", ".injuryOccurredEpochDay",
            ".sellOnPercent", ".sellOnClubId", ".accumulatedFatigue",
            ".squadRole", ".promisedMinutes", ".promiseDebtMinutes",
            ".tacticalFamiliarity", ".transferListed", ".loanListed",
            ".loan=", ".cohesion", ".lastStartingXi", ".finance=",
            ".financialHealth", ".currentAttributes", ".acuteLoadMilli",
            ".chronicLoadMilli", ".developmentProgressMilli",
            ".lastTrainingEpochDay", ".moraleProgressMilli",
        )
        val payload = SaveCodec.expandCompactPayload(
            lines.drop(checksumIndex + 1),
        )
            .filter { line ->
                val key = line.substringBefore("=")
                v3OnlyPrefixes.none { key.startsWith(it) } &&
                    v3OnlySuffixes.none { line.contains(it) } &&
                    ".suspension." !in key &&
                    ".presetFamiliarity." !in key &&
                    !key.endsWith(".suspension.count") &&
                    !key.endsWith(".presetFamiliarity.count")
            }
            .map { line ->
                if (line.contains(".stats=")) {
                    val key = line.substringBefore("=")
                    val values = line.substringAfter("=").split(",")
                    // v2: appearances,goals,assists,minutes,yellow,red,cleanSheets
                    val v2 = listOf(
                        values[0], values[2], values[3], values[4],
                        values[5], values[6], values[7],
                    )
                    "$key=${v2.joinToString(",")}"
                } else {
                    line
                }
            }
            .joinToString("\n")
        val header = lines.take(checksumIndex)
            .map { line ->
                when {
                    line.startsWith("schemaVersion=") -> "schemaVersion=2"
                    line.startsWith("engineVersion=") -> "engineVersion=2"
                    else -> line
                }
            }
            .joinToString("\n")
        val v2Save = header + "\nchecksum=" + SaveCodec.checksumHex(payload) +
            "\n" + payload

        val decoded = SaveCodec.decode(v2Save)
        assertTrue(decoded is SaveDecodeResult.Success)
        decoded as SaveDecodeResult.Success
        assertEquals(2, decoded.migratedFromSchemaVersion)
        assertTrue(decoded.state.market.negotiations.isEmpty())
        assertTrue(decoded.state.financeLedger.isEmpty())
        val player = decoded.state.players.values.first()
        assertEquals(0, player.accumulatedFatigue)
        assertEquals(SquadRole.ROTATION, player.squadRole)
        assertEquals(0L, decoded.state.clubs.values.first().finance.transferBudgetEur)
        assertEquals(0, player.moraleProgressMilli)
        assertTrue(decoded.state.development.clubs.isEmpty())
        assertTrue(decoded.state.generatedPlayers.isEmpty())
        assertTrue(decoded.state.management.boards.isEmpty())
        assertTrue(decoded.state.tactics.isEmpty())
        assertTrue(decoded.state.retirement.announcements.isEmpty())
        assertNull(decoded.state.managerAvatar)
        assertNull(decoded.state.managerThemeId)
        // Folha continua legível depois da migração.
        assertTrue(
            FinanceEngine.wageBillWeeklyEur(
                decoded.state,
                requireNotNull(decoded.state.currentClubId),
            ) > 0L,
        )
    }
}
