package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.match.PlayerMatchInput
import com.kaiser.promanager.core.match.TeamMatchInput
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.SeasonStats
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.rng.RngStateSnapshot
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonProgressionTest {

    /** Mundo sintético completo: 8 ligas + 8 Estaduais, 1 jogador por clube de liga. */
    private class SyntheticWorld(
        val world: SeasonWorldState,
        val ratings: Map<ClubId, Int>,
        val leagueClubs: Map<CompetitionId, List<ClubId>>,
    )

    private fun syntheticWorld(startDate: GameDate = GameDate(2026, 7, 1)): SyntheticWorld {
        var nextClubId = 1L
        val leagueClubs = LinkedHashMap<CompetitionId, List<ClubId>>()
        val ratings = mutableMapOf<ClubId, Int>()
        for (definition in CompetitionDefinitions.LEAGUES) {
            val clubs = (0 until definition.expectedClubCount).map { index ->
                val clubId = ClubId(nextClubId++)
                // Força decrescente dentro da liga: campeão tende a ser o
                // primeiro, mas o harness ainda decide no campo.
                ratings[clubId] = 88 - index
                clubId
            }
            leagueClubs[definition.id] = clubs
        }
        val brazilianClubs = leagueClubs.getValue(CompetitionDefinitions.BRASILEIRAO.id)
        val lowerClubs = (0 until 28).map {
            val clubId = ClubId(nextClubId++)
            ratings[clubId] = 62
            clubId
        }
        // Cada Estadual: clubes do Brasileirão distribuídos + clubes menores.
        val estadualClubs = LinkedHashMap<CompetitionId, List<ClubId>>()
        var lowerCursor = 0
        for ((estadualIndex, definition) in CompetitionDefinitions.ESTADUAIS.withIndex()) {
            val fromBrasileirao = brazilianClubs.filterIndexed { index, _ ->
                index % CompetitionDefinitions.ESTADUAIS.size == estadualIndex
            }
            val needed = definition.expectedClubCount - fromBrasileirao.size
            val fromLower = lowerClubs.subList(lowerCursor, lowerCursor + needed)
            lowerCursor += needed
            estadualClubs[definition.id] = fromBrasileirao + fromLower
        }
        assertEquals(28, lowerCursor)

        val mlsClubs = leagueClubs.getValue(CompetitionDefinitions.MLS.id)
        val mlsDivisions = mlsClubs.chunked(6)

        val allClubs = (leagueClubs.values.flatten() + lowerClubs).distinct()
        val players = LinkedHashMap<PlayerId, PlayerCareerState>()
        val ages = LinkedHashMap<PlayerId, Int>()
        var nextPlayerId = 1L
        for (clubId in leagueClubs.values.flatten()) {
            val playerId = PlayerId(nextPlayerId++)
            players[playerId] = PlayerCareerState(
                playerId = playerId,
                clubId = clubId,
                currentOverall = 75,
                currentPotential = 80,
                // Metade com contrato vencendo em 2027, metade em 2029.
                contract = ContractState(
                    untilSeasonYear = if (playerId.value % 2L == 0L) 2027 else 2029,
                    weeklyWageEur = 10_000L,
                ),
                stats = SeasonStats(appearances = 10, goals = 3),
            )
            ages[playerId] = 25
        }
        val career = CareerState(
            careerId = "teste",
            managerName = "Kaiser",
            currentClubId = leagueClubs.getValue(CompetitionDefinitions.CHAMPIONSHIP.id)[7],
            seasonYear = 2027,
            currentDayIndex = 0,
            players = players,
            clubs = allClubs.associateWith { clubId ->
                ClubCareerState(clubId = clubId, balanceEur = 10_000_000L)
            },
            rng = RngStateSnapshot(seed = 20261217L),
        )
        val prizePolicies = CompetitionDefinitions.ALL.associate { definition ->
            definition.id to CompetitionPrizePolicy(
                basePrizeEur = 1_000_000L,
                positionStepEur = 100_000L,
                championBonusEur = 5_000_000L,
            )
        }
        val world = SeasonProgression.createWorld(
            career = career,
            currentDate = startDate,
            leagueMemberships = leagueClubs,
            estadualMemberships = estadualClubs,
            mlsDivisionClubIds = mlsDivisions,
            playerAges = ages,
            prizePolicies = prizePolicies,
        )
        return SyntheticWorld(world, ratings, leagueClubs)
    }

    private fun provider(synthetic: SyntheticWorld): MatchEngineResultProvider =
        MatchEngineResultProvider(
            synthetic.ratings.mapValues { (clubId, rating) ->
                syntheticTeam(clubId, rating)
            },
        )

    /** Time sintético completo para o motor: 11 titulares + banco. */
    private fun syntheticTeam(clubId: ClubId, rating: Int): TeamMatchInput {
        val slots = listOf(
            Position.GK,
            Position.RB, Position.CB, Position.CB, Position.LB,
            Position.CM, Position.CM, Position.CM,
            Position.RW, Position.ST, Position.LW,
            Position.GK, Position.CB, Position.CM, Position.ST,
        )
        val players = slots.mapIndexed { index, position ->
            val playerId = PlayerId(clubId.value * 100L + index + 1L)
            val level = (rating + (index % 5) - 2).coerceIn(45, 95)
            PlayerMatchInput(
                base = PlayerBase(
                    id = playerId,
                    name = "Jogador ${playerId.value}",
                    age = 24 + index % 8,
                    nationalityCode = "BRA",
                    clubId = clubId,
                    primaryPosition = position,
                    overall = level,
                    potential = level,
                    marketValueEur = 1_000_000L,
                    weeklyWageEur = 10_000L,
                    attributes = PlayerAttributes(
                        technical = TechnicalAttributes(
                            finishing = level, passing = level,
                            dribbling = level, tackling = level,
                            heading = level, crossing = level,
                            technique = level,
                        ),
                        physical = PhysicalAttributes(
                            pace = level, stamina = level,
                            strength = level, agility = level,
                            jumping = level,
                        ),
                        mental = MentalAttributes(
                            vision = level, positioning = level,
                            composure = level, workRate = level,
                            leadership = level, decisionMaking = level,
                        ),
                        goalkeeper = if (position == Position.GK) {
                            GoalkeeperAttributes(
                                reflexes = level, handling = level,
                                aerialReach = level, oneOnOne = level,
                                distribution = level,
                            )
                        } else {
                            null
                        },
                    ),
                ),
                state = PlayerCareerState(
                    playerId = playerId,
                    clubId = clubId,
                    currentOverall = level,
                    currentPotential = level,
                    fitness = 92,
                    morale = 55,
                    form = 55,
                ),
                assignedPosition = position,
            )
        }
        return TeamMatchInput(
            clubId = clubId,
            preset = TacticalPresets.ALL[(clubId.value % TacticalPresets.ALL.size).toInt()],
            starters = players.take(11),
            bench = players.drop(11),
            cohesion = 55,
        )
    }

    @Test
    fun `criacao agenda europa mls e brasil na proxima ocorrencia`() {
        val synthetic = syntheticWorld()
        val world = synthetic.world
        // Começando em julho/2026: Europa e MLS 2026/27, Brasil só em 2027
        // (trava de espelho da primeira temporada).
        for (definition in CompetitionDefinitions.LEAGUES) {
            val state = world.competitions.getValue(definition.id)
            val expectedYear = if (definition.id == CompetitionDefinitions.BRASILEIRAO.id) {
                2027
            } else {
                2027
            }
            assertEquals(definition.name, expectedYear, state.seasonYear)
            assertEquals(
                definition.name,
                definition.expectedClubCount *
                    definition.leagueMatchesPerClub() / 2,
                state.leagueMatches.size,
            )
        }
        for (definition in CompetitionDefinitions.ESTADUAIS) {
            val state = world.competitions.getValue(definition.id)
            assertEquals(2027, state.seasonYear)
            assertEquals(15, state.leagueMatches.size)
        }
        val mls = world.competitions.getValue(CompetitionDefinitions.MLS.id)
        assertEquals(510, mls.leagueMatches.size)
        assertTrue(mls.leagueMatches.none { it.date.month == 1 })
    }

    @Test
    fun `ligas avancam em paralelo e fim de temporada dispara uma vez`() {
        val synthetic = syntheticWorld()
        val provider = provider(synthetic)
        val advanced = SeasonProgression.advanceTo(
            synthetic.world,
            GameDate(2027, 6, 30),
            provider,
        ).world

        // Europa e MLS encerradas com campeão; Brasileirão 2027 em curso;
        // Estaduais 2027 encerrados.
        for (definition in CompetitionDefinitions.LEAGUES) {
            val state = advanced.competitions.getValue(definition.id)
            if (definition.id == CompetitionDefinitions.BRASILEIRAO.id) {
                assertEquals(CompetitionPhase.LEAGUE, state.phase)
                assertTrue(state.leagueMatches.any { it.isPlayed })
                assertTrue(state.leagueMatches.any { !it.isPlayed })
            } else {
                assertEquals(definition.name, CompetitionPhase.COMPLETED, state.phase)
                assertNotNull(definition.name, state.championClubId)
                assertTrue(state.endProcessed)
                assertTrue(state.totalPrizePaidEur > 0L)
            }
        }
        for (definition in CompetitionDefinitions.ESTADUAIS) {
            val state = advanced.competitions.getValue(definition.id)
            assertEquals(CompetitionPhase.COMPLETED, state.phase)
            assertNotNull(state.championClubId)
            // Semifinal ida + final: 3 jogos de playoff.
            assertEquals(3, state.playoffMatches.size)
        }

        // Chaves de fim de temporada e prêmio únicas no ledger.
        val completedKeys = advanced.eventLedger
            .filter { it.key.startsWith("season-completed:") }
            .map { it.key }
        assertEquals(completedKeys.size, completedKeys.distinct().size)
        val prizeKeys = advanced.eventLedger
            .filter { it.type == SeasonEventType.PRIZE_PAID }
            .map { it.key }
        assertEquals(prizeKeys.size, prizeKeys.distinct().size)

        // Avançar de novo até a mesma data não paga prêmio outra vez.
        val balancesBefore = advanced.career.clubs.mapValues { it.value.balanceEur }
        val again = SeasonProgression.advanceTo(advanced, GameDate(2027, 6, 30), provider).world
        assertEquals(advanced.eventLedger.size, again.eventLedger.size)
        // Além, até 15/07, o rollover de 1º/07 paga o adiantamento de
        // prêmio da temporada seguinte (e do Brasileirão em curso):
        // saldo sobe exatamente o adiantamento, sem prêmio duplicado.
        val later = SeasonProgression.advanceTo(advanced, GameDate(2027, 7, 15), provider).world
        val prizeKeysLater = later.eventLedger
            .filter { it.type == SeasonEventType.PRIZE_PAID }
            .map { it.key }
        assertEquals(prizeKeys.toSet(), prizeKeysLater.toSet())
        val advancesByClub = later.career.financeLedger
            .filter { it.key.startsWith("prize-advance:") }
            .groupBy { it.clubId }
            .mapValues { (_, entries) -> entries.sumOf { it.amountEur } }
        assertTrue(advancesByClub.isNotEmpty())
        for ((clubId, balance) in balancesBefore) {
            assertEquals(
                "saldo do clube ${clubId.value} só com adiantamento de julho",
                balance + (advancesByClub[clubId] ?: 0L),
                later.career.clubs.getValue(clubId).balanceEur,
            )
        }
    }

    @Test
    fun `adiantamento de julho paga metade da base e total da temporada nao muda`() {
        val synthetic = syntheticWorld()
        val provider = provider(synthetic)
        // Política sintética: base 1M, passo 100 mil, campeão +5M.
        // Rollover de 1º/07/2027: Europa/MLS adiantam pela temporada
        // 2028 que começa, Brasileirão pela 2027 em curso (meio do
        // campeonato), Estadual encerrado não adianta nada.
        val rolled = SeasonProgression.advanceTo(
            synthetic.world, GameDate(2027, 7, 1), provider,
        ).world
        val advances = rolled.career.financeLedger
            .filter { it.key.startsWith("prize-advance:") }
        assertTrue(advances.isNotEmpty())
        assertTrue(advances.all { it.amountEur == 500_000L })
        assertEquals(
            advances.size,
            advances.map { it.key }.distinct().size,
        )
        for (definition in CompetitionDefinitions.LEAGUES) {
            val expectedYear =
                if (definition.id == CompetitionDefinitions.BRASILEIRAO.id) {
                    2027
                } else {
                    2028
                }
            val ofCompetition = advances.filter {
                it.key.startsWith(
                    "prize-advance:${definition.id.value}:$expectedYear:",
                )
            }
            assertEquals(
                definition.name,
                definition.expectedClubCount,
                ofCompetition.size,
            )
            // Clubes adiantados são os da competição agendada/em curso
            // (promovido entra na divisão nova, rebaixado na dele).
            assertEquals(
                definition.name,
                rolled.competitions.getValue(definition.id).clubIds.toSet(),
                ofCompetition.map { it.clubId }.toSet(),
            )
        }
        for (definition in CompetitionDefinitions.ESTADUAIS) {
            assertTrue(
                definition.name,
                advances.none {
                    it.key.startsWith("prize-advance:${definition.id.value}:")
                },
            )
        }

        // Replay do rollover não adianta de novo: mesma data e dias
        // seguintes mantêm chaves e saldos.
        val replayed = SeasonProgression.advanceTo(
            rolled, GameDate(2027, 7, 15), provider,
        ).world
        assertEquals(
            advances.map { it.key }.toSet(),
            replayed.career.financeLedger
                .filter { it.key.startsWith("prize-advance:") }
                .map { it.key }.toSet(),
        )
        for ((clubId, club) in rolled.career.clubs) {
            assertEquals(
                club.balanceEur,
                replayed.career.clubs.getValue(clubId).balanceEur,
            )
        }

        // Fim da temporada seguinte: adiantamento + restante = prêmio
        // integral da posição, e o total arquivado é o integral.
        val finished = SeasonProgression.advanceTo(
            rolled, GameDate(2028, 6, 30), provider,
        ).world
        val policy = CompetitionPrizePolicy(
            basePrizeEur = 1_000_000L,
            positionStepEur = 100_000L,
            championBonusEur = 5_000_000L,
        )
        fun assertTotalPreserved(
            definition: com.kaiser.promanager.core.competition.CompetitionDefinition,
            seasonYear: Int,
        ) {
            val entries = finished.career.financeLedger.filter {
                it.key.startsWith(
                    "prize-advance:${definition.id.value}:$seasonYear:",
                ) || it.key.startsWith(
                    "prize-ledger:${definition.id.value}:$seasonYear:",
                )
            }
            val expectedTotal = (1..definition.expectedClubCount).sumOf {
                policy.prizeFor(it, definition.expectedClubCount, it == 1)
            }
            assertEquals(
                definition.name,
                expectedTotal,
                entries.sumOf { it.amountEur },
            )
            val summary = finished.completedSeasons.single {
                it.competitionId == definition.id &&
                    it.seasonYear == seasonYear
            }
            assertEquals(definition.name, expectedTotal, summary.totalPrizePaidEur)
            // Cada clube recebeu adiantamento + restante da posição dele.
            val standings = finished.completedSeasons.single {
                it.competitionId == definition.id &&
                    it.seasonYear == seasonYear
            }.finalStandings
            for ((index, clubId) in standings.withIndex()) {
                val clubTotal = entries
                    .filter { it.clubId == clubId }
                    .sumOf { it.amountEur }
                assertEquals(
                    "${definition.name} posição ${index + 1}",
                    policy.prizeFor(
                        index + 1,
                        definition.expectedClubCount,
                        clubId == summary.championClubId,
                    ),
                    clubTotal,
                )
            }
        }
        assertTotalPreserved(CompetitionDefinitions.PREMIER_LEAGUE, 2028)
        assertTotalPreserved(CompetitionDefinitions.BRASILEIRAO, 2027)
        // Estadual sem adiantamento: prêmio inteiro no fim, total igual.
        assertTotalPreserved(CompetitionDefinitions.ESTADUAIS.first(), 2028)
    }

    @Test
    fun `playoffs mls championship e acesso rebaixamento`() {
        val synthetic = syntheticWorld()
        val advanced = SeasonProgression.advanceTo(
            synthetic.world,
            GameDate(2027, 6, 30),
            provider(synthetic),
        ).world

        val mls = advanced.competitions.getValue(CompetitionDefinitions.MLS.id)
        assertEquals(16, mls.playoffEntrants.size)
        // 16+8+2+1 = 27 jogos de playoff.
        assertEquals(27, mls.playoffMatches.size)
        assertTrue(mls.playoffMatches.all { it.isPlayed && it.date.month == 5 })
        val divisionWinners = SeasonProgression.divisionStandingsOf(mls)
            .map { it.first().clubId }
        assertTrue(mls.playoffEntrants.containsAll(divisionWinners))
        assertEquals(mls.playoffWinnerClubId, mls.championClubId)

        val championship = advanced.competitions.getValue(
            CompetitionDefinitions.CHAMPIONSHIP.id,
        )
        // Semifinais ida/volta (4 jogos) + final (1).
        assertEquals(5, championship.playoffMatches.size)
        assertNotNull(championship.playoffWinnerClubId)
        assertEquals(
            SeasonProgression.standingsOf(championship).first().clubId,
            championship.championClubId,
        )

        // Acesso/rebaixamento aplicado uma vez para a temporada seguinte.
        val movementEvents = advanced.eventLedger.filter {
            it.type == SeasonEventType.PROMOTION_RELEGATION
        }
        assertEquals(1, movementEvents.size)
        val nextPremier = advanced.nextLeagueMemberships
            .getValue(CompetitionDefinitions.PREMIER_LEAGUE.id)
        val nextChampionship = advanced.nextLeagueMemberships
            .getValue(CompetitionDefinitions.CHAMPIONSHIP.id)
        assertEquals(20, nextPremier.size)
        assertEquals(24, nextChampionship.size)
        assertTrue(nextPremier.intersect(nextChampionship.toSet()).isEmpty())
        val championshipStandings = SeasonProgression.standingsOf(championship)
        val promoted = championshipStandings.take(2).map { it.clubId } +
            requireNotNull(championship.playoffWinnerClubId)
        assertTrue(nextPremier.containsAll(promoted))
        val premierStandings = SeasonProgression.standingsOf(
            advanced.competitions.getValue(CompetitionDefinitions.PREMIER_LEAGUE.id),
        )
        val relegated = premierStandings.takeLast(3).map { it.clubId }
        assertTrue(nextChampionship.containsAll(relegated))
        assertTrue(nextPremier.none { it in relegated })
    }

    @Test
    fun `rollover anual envelhece expira contratos e comeca temporada limpa`() {
        val synthetic = syntheticWorld()
        val provider = provider(synthetic)
        val beforeRollover = SeasonProgression.advanceTo(
            synthetic.world,
            GameDate(2027, 6, 30),
            provider,
        ).world
        assertTrue(beforeRollover.playerAges.values.all { it == 25 })

        val afterRollover = SeasonProgression.advanceTo(
            beforeRollover,
            GameDate(2027, 7, 1),
            provider,
        ).world
        assertTrue(afterRollover.playerAges.values.all { it == 26 })
        // Contratos até 2027 expiraram: agente livre, sem contrato.
        for ((playerId, player) in afterRollover.career.players) {
            if (playerId.value % 2L == 0L) {
                assertNull("jogador ${playerId.value} deveria estar livre", player.clubId)
                assertNull(player.contract)
            } else {
                assertNotNull(player.clubId)
                assertNotNull(player.contract)
            }
            assertEquals(100, player.fitness)
            assertEquals(50, player.form)
        }
        // Estatísticas das ligas europeias/MLS zeradas no fim da temporada.
        val europeanClubIds = CompetitionDefinitions.LEAGUES
            .filter { it.id != CompetitionDefinitions.BRASILEIRAO.id }
            .flatMap { synthetic.leagueClubs.getValue(it.id) }
            .toSet()
        for (player in afterRollover.career.players.values) {
            val originalClub = synthetic.world.career.players
                .getValue(player.playerId).clubId
            if (originalClub in europeanClubIds) {
                assertEquals(SeasonStats(), player.stats)
            }
        }
        // Temporada seguinte agendada limpa, sem resultado nem resíduo.
        for (definition in CompetitionDefinitions.LEAGUES) {
            if (definition.id == CompetitionDefinitions.BRASILEIRAO.id) continue
            val state = afterRollover.competitions.getValue(definition.id)
            assertEquals(definition.name, 2028, state.seasonYear)
            assertEquals(CompetitionPhase.LEAGUE, state.phase)
            assertTrue(state.matches.none { it.isPlayed })
            assertNull(state.championClubId)
            assertTrue(!state.endProcessed)
        }
        // Composição movimentada virou vigente.
        assertEquals(
            afterRollover.nextLeagueMemberships.getValue(
                CompetitionDefinitions.PREMIER_LEAGUE.id,
            ),
            afterRollover.leagueMemberships.getValue(
                CompetitionDefinitions.PREMIER_LEAGUE.id,
            ),
        )
        // Rollover não repete ao avançar mais.
        val later = SeasonProgression.advanceTo(
            afterRollover,
            GameDate(2027, 8, 1),
            provider,
        ).world
        assertTrue(later.playerAges.values.all { it == 26 })
        assertEquals(
            1,
            later.eventLedger.count { it.key == "annual-rollover:2027" },
        )
    }

    @Test
    fun `brasileirao encerra em dezembro e janeiro agenda a seguinte`() {
        val synthetic = syntheticWorld()
        val advanced = SeasonProgression.advanceTo(
            synthetic.world,
            GameDate(2028, 1, 15),
            provider(synthetic),
        ).world
        val brasileiraoSummary = advanced.completedSeasons.single {
            it.competitionId == CompetitionDefinitions.BRASILEIRAO.id &&
                it.seasonYear == 2027
        }
        assertNotNull(brasileiraoSummary.championClubId)
        assertEquals(20, brasileiraoSummary.finalStandings.size)
        val brasileirao = advanced.competitions.getValue(
            CompetitionDefinitions.BRASILEIRAO.id,
        )
        assertEquals(2028, brasileirao.seasonYear)
        assertTrue(brasileirao.leagueMatches.none { it.isPlayed })
        for (definition in CompetitionDefinitions.ESTADUAIS) {
            val state = advanced.competitions.getValue(definition.id)
            assertEquals(2028, state.seasonYear)
        }
        // Nenhum fim de temporada duplicado em quase dois anos de mundo.
        val completedKeys = advanced.eventLedger
            .filter { it.key.startsWith("season-completed:") }
            .map { it.key }
        assertEquals(completedKeys.size, completedKeys.distinct().size)
    }

    @Test
    fun `deterministico com a mesma seed`() {
        val first = syntheticWorld()
        val second = syntheticWorld()
        val a = SeasonProgression.advanceTo(
            first.world,
            GameDate(2026, 12, 31),
            provider(first),
        ).world
        val b = SeasonProgression.advanceTo(
            second.world,
            GameDate(2026, 12, 31),
            provider(second),
        ).world
        assertEquals(a.eventLedger, b.eventLedger)
        assertEquals(
            a.competitions.values.flatMap { it.matches },
            b.competitions.values.flatMap { it.matches },
        )
    }

    @Test
    fun `save no meio da temporada recarrega e continua identico`() {
        val synthetic = syntheticWorld()
        val provider = provider(synthetic)
        val midSeason = SeasonProgression.advanceTo(
            synthetic.world,
            GameDate(2026, 11, 30),
            provider,
        ).world

        val decoded = when (val result = SaveCodec.decode(SaveCodec.encodeWorld(midSeason))) {
            is SaveDecodeResult.Success -> result
            is SaveDecodeResult.Failure ->
                throw AssertionError("save do mundo falhou: ${result.error}")
        }
        assertEquals(midSeason, decoded.world)
        assertEquals(midSeason.career, decoded.state)

        val uninterrupted = SeasonProgression.advanceTo(
            midSeason,
            GameDate(2027, 6, 30),
            provider,
        ).world
        val resumed = SeasonProgression.advanceTo(
            requireNotNull(decoded.world),
            GameDate(2027, 6, 30),
            provider,
        ).world
        assertEquals(uninterrupted, resumed)
        assertEquals(
            uninterrupted.competitions.values.flatMap { it.matches },
            resumed.competitions.values.flatMap { it.matches },
        )
        assertEquals(uninterrupted.eventLedger, resumed.eventLedger)
    }

    @Test
    fun `harness duas temporadas sem duplicidade nem jogo fora da janela`() {
        val synthetic = syntheticWorld()
        val report = SeasonHarness.simulate(
            synthetic.world,
            until = GameDate(2028, 7, 1),
            provider = provider(synthetic),
        )
        assertTrue(report.matchesPlayed > 6_000)
        assertTrue(report.outOfWindowMatches.isEmpty())
        assertTrue(report.duplicateProblems.isEmpty())
        assertTrue(report.matchesPerMatchGoals in 1.8..3.6)
        assertTrue(report.xgPerMatch in 1.8..3.6)
        assertEquals(
            report.matchesPlayed,
            report.homeWins + report.draws + report.awayWins,
        )
        assertTrue(report.homeWinPercent in 30.0..60.0)
        assertTrue(report.drawPercent in 12.0..40.0)
        // Campeões de todas as ligas ao menos uma vez em dois anos.
        val championCompetitions = report.champions.map { it.competitionId }.toSet()
        for (definition in CompetitionDefinitions.ALL) {
            assertTrue(
                "${definition.name} sem campeão no harness",
                definition.id in championCompetitions,
            )
        }
        assertEquals(2, report.promotionRelegationEvents.size)
        assertTrue(report.renderText().contains("Campeões:"))
    }
}
