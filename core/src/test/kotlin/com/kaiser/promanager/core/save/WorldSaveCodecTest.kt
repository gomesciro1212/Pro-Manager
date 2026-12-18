package com.kaiser.promanager.core.save

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.SeasonStats
import com.kaiser.promanager.core.rng.DeterministicRng
import com.kaiser.promanager.core.season.CompetitionPhase
import com.kaiser.promanager.core.season.CompetitionPrizePolicy
import com.kaiser.promanager.core.season.CompetitionSeasonState
import com.kaiser.promanager.core.season.CompetitionSeasonSummary
import com.kaiser.promanager.core.season.MatchOutcome
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.season.SeasonEvent
import com.kaiser.promanager.core.season.SeasonEventType
import com.kaiser.promanager.core.season.SeasonWorldState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Save v2 do mundo completo ([SeasonWorldState]): round-trip rico,
 * determinismo, migração v1 (carreira apenas) e rejeições tipadas.
 * IDs de competição são os reais de [CompetitionDefinitions] (MLS = 8,
 * Brasileirão = 7, Premier League = 1, Estaduais = 101/102).
 */
class WorldSaveCodecTest {

    private fun club(id: Long): ClubId = ClubId(id)

    private fun sampleWorld(): SeasonWorldState {
        val rng = DeterministicRng(987654321L)
        repeat(17) { rng.stream("match").nextLong() }
        repeat(5) { rng.stream("market").nextInt(1000) }

        val career = CareerState(
            careerId = "slot-mundo",
            managerName = "Kaiser Çãõ",
            currentClubId = club(801L),
            seasonYear = 2027,
            currentDayIndex = 300,
            players = mapOf(
                PlayerId(1L) to PlayerCareerState(
                    playerId = PlayerId(1L),
                    clubId = club(801L),
                    currentOverall = 84,
                    currentPotential = 88,
                    fitness = 92,
                    morale = 71,
                    form = 66,
                    injury = InjuryState(type = "lesão muscular", daysRemaining = 21),
                    contract = ContractState(
                        untilSeasonYear = 2029,
                        weeklyWageEur = 120_000L,
                        releaseClauseEur = 60_000_000L,
                    ),
                    stats = SeasonStats(
                        appearances = 20, goals = 11, assists = 5,
                        minutesPlayed = 1650, yellowCards = 3, redCards = 0,
                        cleanSheets = 0,
                    ),
                ),
                PlayerId(2L) to PlayerCareerState(
                    playerId = PlayerId(2L),
                    clubId = club(701L),
                    currentOverall = 78,
                    currentPotential = 80,
                ),
                PlayerId(3L) to PlayerCareerState(
                    playerId = PlayerId(3L),
                    clubId = null, // agente livre
                    currentOverall = 70,
                    currentPotential = 74,
                ),
            ),
            clubs = (listOf(701L, 702L, 703L, 704L, 801L, 802L, 803L, 804L, 805L, 806L))
                .associate { id ->
                    club(id) to ClubCareerState(
                        clubId = club(id),
                        balanceEur = id * 1_000_000L - 750_000_000L,
                        morale = 40 + (id % 50L).toInt(),
                        boardConfidence = 50 + (id % 40L).toInt(),
                        tacticalPresetId = if (id % 2L == 0L) "pressao_alta" else "equilibrado",
                    )
                },
            rng = rng.snapshot(),
        )

        val mlsId = CompetitionDefinitions.MLS.id
        val mlsClubs = listOf(801L, 802L, 803L, 804L, 805L, 806L).map { club(it) }
        val mlsDivisions = listOf(
            listOf(club(801L), club(802L), club(803L)),
            listOf(club(804L), club(805L), club(806L)),
        )
        val mls = CompetitionSeasonState(
            competitionId = mlsId,
            seasonYear = 2027,
            clubIds = mlsClubs,
            divisionClubIds = mlsDivisions,
            phase = CompetitionPhase.PLAYOFFS,
            matches = listOf(
                ScheduledMatch(
                    id = "8:2027:league:1:801-804",
                    competitionId = mlsId,
                    seasonYear = 2027,
                    stage = MatchStage.LEAGUE,
                    round = 1,
                    date = GameDate(2026, 7, 18),
                    homeClubId = club(801L),
                    awayClubId = club(804L),
                    outcome = MatchOutcome(
                        homeGoals = 2, awayGoals = 1,
                        homeYellowCards = 1, homeRedCards = 0,
                        awayYellowCards = 2, awayRedCards = 1,
                        homeXgMilli = 1450, awayXgMilli = 980,
                        homeShots = 12, awayShots = 9,
                        homeShotsOnTarget = 5, awayShotsOnTarget = 3,
                        homePossessionTenths = 523,
                    ),
                ),
                ScheduledMatch(
                    id = "8:2027:league:1:805-802",
                    competitionId = mlsId,
                    seasonYear = 2027,
                    stage = MatchStage.LEAGUE,
                    round = 1,
                    date = GameDate(2026, 7, 18),
                    homeClubId = club(805L),
                    awayClubId = club(802L),
                    outcome = MatchOutcome(
                        homeGoals = 0, awayGoals = 0,
                        homeYellowCards = 3, awayYellowCards = 1,
                        homeXgMilli = 700, awayXgMilli = 760,
                        homeShots = 8, awayShots = 10,
                        homeShotsOnTarget = 2, awayShotsOnTarget = 4,
                        homePossessionTenths = 471,
                    ),
                ),
                ScheduledMatch(
                    id = "8:2027:league:15:804-801",
                    competitionId = mlsId,
                    seasonYear = 2027,
                    stage = MatchStage.LEAGUE,
                    round = 15,
                    date = GameDate(2026, 11, 7),
                    homeClubId = club(804L),
                    awayClubId = club(801L),
                    // Resultado só com gols: estatísticas nos defaults.
                    outcome = MatchOutcome(homeGoals = 1, awayGoals = 1),
                ),
                ScheduledMatch(
                    id = "8:2027:league:30:803-806",
                    competitionId = mlsId,
                    seasonYear = 2027,
                    stage = MatchStage.LEAGUE,
                    round = 30,
                    date = GameDate(2027, 4, 10),
                    homeClubId = club(803L),
                    awayClubId = club(806L),
                    outcome = null, // jogo futuro
                ),
                ScheduledMatch(
                    id = "8:2027:playoff:1:805-801:leg1",
                    competitionId = mlsId,
                    seasonYear = 2027,
                    stage = MatchStage.PLAYOFF,
                    round = 1,
                    date = GameDate(2027, 5, 8),
                    homeClubId = club(805L),
                    awayClubId = club(801L),
                    leg = 1,
                    tieId = "mls-qf-1",
                    homeSeed = 4,
                    awaySeed = 1,
                    outcome = MatchOutcome(
                        homeGoals = 1, awayGoals = 2,
                        homeYellowCards = 2, awayYellowCards = 1,
                        homeXgMilli = 1100, awayXgMilli = 1900,
                        homeShots = 9, awayShots = 15,
                        homeShotsOnTarget = 4, awayShotsOnTarget = 7,
                        homePossessionTenths = 438,
                    ),
                ),
                ScheduledMatch(
                    id = "8:2027:playoff:1:801-805:leg2",
                    competitionId = mlsId,
                    seasonYear = 2027,
                    stage = MatchStage.PLAYOFF,
                    round = 1,
                    date = GameDate(2027, 5, 15),
                    homeClubId = club(801L),
                    awayClubId = club(805L),
                    leg = 2,
                    tieId = "mls-qf-1",
                    homeSeed = 1,
                    awaySeed = 4,
                    outcome = null, // volta ainda não jogada
                ),
                ScheduledMatch(
                    id = "8:2027:playoff:2:802-804",
                    competitionId = mlsId,
                    seasonYear = 2027,
                    stage = MatchStage.PLAYOFF,
                    round = 2,
                    date = GameDate(2027, 5, 9),
                    homeClubId = club(802L),
                    awayClubId = club(804L),
                    leg = 1,
                    tieId = "mls-semi-1",
                    homeSeed = 3,
                    awaySeed = 2,
                    outcome = MatchOutcome(
                        homeGoals = 1, awayGoals = 1,
                        homeYellowCards = 1, awayYellowCards = 4,
                        penaltyWinnerClubId = club(804L),
                        homeXgMilli = 1250, awayXgMilli = 1180,
                        homeShots = 11, awayShots = 10,
                        homeShotsOnTarget = 4, awayShotsOnTarget = 5,
                        homePossessionTenths = 502,
                    ),
                ),
            ),
            playoffEntrants = listOf(club(801L), club(804L), club(802L), club(805L)),
            regularSeasonChampionClubId = club(801L),
            playoffWinnerClubId = null,
            championClubId = null,
            endProcessed = false,
            totalPrizePaidEur = 0L,
        )

        val brasileiraoId = CompetitionDefinitions.BRASILEIRAO.id
        fun brasileiraoMatch(
            round: Int,
            date: GameDate,
            home: Long,
            away: Long,
            outcome: MatchOutcome,
        ): ScheduledMatch = ScheduledMatch(
            id = "7:2026:league:$round:$home-$away",
            competitionId = brasileiraoId,
            seasonYear = 2026,
            stage = MatchStage.LEAGUE,
            round = round,
            date = date,
            homeClubId = club(home),
            awayClubId = club(away),
            outcome = outcome,
        )
        val brasileirao = CompetitionSeasonState(
            competitionId = brasileiraoId,
            seasonYear = 2026,
            clubIds = listOf(701L, 702L, 703L, 704L).map { club(it) },
            phase = CompetitionPhase.COMPLETED,
            matches = listOf(
                brasileiraoMatch(
                    1, GameDate(2026, 1, 24), 701L, 702L,
                    MatchOutcome(
                        homeGoals = 3, awayGoals = 0,
                        awayYellowCards = 2, awayRedCards = 1,
                        homeXgMilli = 2400, awayXgMilli = 450,
                        homeShots = 16, awayShots = 5,
                        homeShotsOnTarget = 8, awayShotsOnTarget = 1,
                        homePossessionTenths = 641,
                    ),
                ),
                brasileiraoMatch(
                    1, GameDate(2026, 1, 25), 703L, 704L,
                    MatchOutcome(homeGoals = 1, awayGoals = 1, homeYellowCards = 2),
                ),
                brasileiraoMatch(
                    2, GameDate(2026, 2, 1), 702L, 703L,
                    MatchOutcome(homeGoals = 2, awayGoals = 1, awayYellowCards = 3),
                ),
                brasileiraoMatch(
                    2, GameDate(2026, 2, 1), 704L, 701L,
                    MatchOutcome(homeGoals = 0, awayGoals = 2, homeYellowCards = 1),
                ),
                brasileiraoMatch(
                    3, GameDate(2026, 12, 5), 701L, 703L,
                    MatchOutcome(homeGoals = 1, awayGoals = 0),
                ),
                brasileiraoMatch(
                    3, GameDate(2026, 12, 6), 702L, 704L,
                    MatchOutcome(
                        homeGoals = 2, awayGoals = 2,
                        homeYellowCards = 1, awayYellowCards = 1,
                    ),
                ),
            ),
            playoffEntrants = emptyList(),
            regularSeasonChampionClubId = club(701L),
            playoffWinnerClubId = null,
            championClubId = club(701L),
            endProcessed = true,
            totalPrizePaidEur = 123_456_789L,
        )

        val eventLedger = listOf(
            SeasonEvent(
                key = "scheduled:8:2027",
                date = GameDate(2026, 7, 1),
                type = SeasonEventType.COMPETITION_SCHEDULED,
                competitionId = mlsId,
                detail = "MLS 2026/27 agendada",
            ),
            SeasonEvent(
                key = "match:8:2027:league:1:801-804",
                date = GameDate(2026, 7, 18),
                type = SeasonEventType.MATCH_PLAYED,
                competitionId = mlsId,
                clubId = club(801L),
                detail = "2 a 1",
            ),
            SeasonEvent(
                key = "prize:7:2026:701",
                date = GameDate(2026, 12, 6),
                type = SeasonEventType.PRIZE_PAID,
                competitionId = brasileiraoId,
                clubId = club(701L),
                amountEur = 5_000_000L,
                detail = "prêmio de campeão Ç",
            ),
            SeasonEvent(
                key = "rollover:2026",
                date = GameDate(2026, 7, 1),
                type = SeasonEventType.ANNUAL_ROLLOVER,
            ),
            SeasonEvent(
                key = "contract-expired:3",
                date = GameDate(2026, 7, 1),
                type = SeasonEventType.CONTRACT_EXPIRED,
                detail = "jogador 3 virou agente livre",
            ),
        )

        return SeasonWorldState(
            career = career,
            currentDate = GameDate(2027, 5, 10),
            competitions = mapOf(mlsId to mls, brasileiraoId to brasileirao),
            leagueMemberships = mapOf(
                CompetitionDefinitions.PREMIER_LEAGUE.id to listOf(club(101L), club(102L)),
                brasileiraoId to listOf(701L, 702L, 703L, 704L).map { club(it) },
                mlsId to mlsClubs,
            ),
            nextLeagueMemberships = mapOf(
                // Acesso/rebaixamento já aplicado para a temporada seguinte.
                CompetitionDefinitions.PREMIER_LEAGUE.id to listOf(club(101L), club(103L)),
                brasileiraoId to listOf(701L, 702L, 703L, 704L).map { club(it) },
                mlsId to mlsClubs,
            ),
            estadualMemberships = mapOf(
                CompetitionId(101L) to listOf(club(701L), club(705L), club(706L)),
                CompetitionId(102L) to listOf(club(707L), club(708L)),
            ),
            mlsDivisionClubIds = mlsDivisions,
            playerAges = mapOf(PlayerId(1L) to 24, PlayerId(2L) to 31, PlayerId(3L) to 19),
            prizePolicies = mapOf(
                brasileiraoId to CompetitionPrizePolicy(
                    basePrizeEur = 1_000_000L,
                    positionStepEur = 50_000L,
                    championBonusEur = 2_000_000L,
                ),
                mlsId to CompetitionPrizePolicy(
                    basePrizeEur = 500_000L,
                    positionStepEur = 25_000L,
                    championBonusEur = 1_000_000L,
                ),
            ),
            completedSeasons = listOf(
                CompetitionSeasonSummary(
                    competitionId = brasileiraoId,
                    seasonYear = 2025,
                    championClubId = club(702L),
                    regularSeasonChampionClubId = club(702L),
                    playoffWinnerClubId = null,
                    finalStandings = listOf(702L, 701L, 704L, 703L).map { club(it) },
                    totalPrizePaidEur = 98_000_000L,
                    completedOn = GameDate(2025, 12, 7),
                ),
                CompetitionSeasonSummary(
                    competitionId = mlsId,
                    seasonYear = 2026,
                    championClubId = club(804L),
                    regularSeasonChampionClubId = club(801L),
                    playoffWinnerClubId = club(804L),
                    finalStandings = listOf(801L, 804L, 802L, 805L, 803L, 806L)
                        .map { club(it) },
                    totalPrizePaidEur = 45_000_000L,
                    completedOn = GameDate(2026, 5, 30),
                ),
            ),
            eventLedger = eventLedger,
            // Duas chaves processadas SEM evento no ledger: travas que
            // precisam sobreviver ao save mesmo assim.
            processedEventKeys = eventLedger.map { it.key }.toSet() +
                setOf("end:7:2026", "movement:2026"),
            annualRolloverYears = setOf(2025, 2026),
            movementSeasonYears = setOf(2025, 2026),
        )
    }

    private fun decodeSuccess(text: String): SaveDecodeResult.Success =
        when (val result = SaveCodec.decode(text)) {
            is SaveDecodeResult.Success -> result
            is SaveDecodeResult.Failure ->
                throw AssertionError("decode deveria funcionar, erro: ${result.error}")
        }

    private fun decodeFailure(text: String): SaveError =
        when (val result = SaveCodec.decode(text)) {
            is SaveDecodeResult.Success ->
                throw AssertionError("decode deveria falhar, mas leu: ${result.state}")
            is SaveDecodeResult.Failure -> result.error
        }

    /**
     * Recalcula o checksum depois de adulterar o payload lógico (save
     * "válido" por fora): expande a camada compacta v10, adultera as
     * linhas lógicas e recompacta.
     */
    private fun withPayload(original: String, transform: (String) -> String): String {
        val headerLines = original.lines().take(5)
        val logical = SaveCodec.expandCompactPayload(original.lines().drop(6))
        val newPayload = SaveCodec.compactLogicalPayload(
            transform(logical.joinToString("\n")).split("\n"),
        ).joinToString("\n")
        return (headerLines + "checksum=${SaveCodec.checksumHex(newPayload)}")
            .joinToString("\n") + "\n" + newPayload
    }

    @Test
    fun `round trip preserva o mundo completo`() {
        val world = sampleWorld()
        val encoded = SaveCodec.encodeWorld(world)
        assertTrue(encoded.contains("schemaVersion=10"))
        assertTrue(encoded.contains("engineVersion=5"))
        assertTrue(encoded.contains("save.kind=world"))

        val decoded = decodeSuccess(encoded)
        assertNull(decoded.migratedFromSchemaVersion)
        assertEquals(10, decoded.versions.schemaVersion)
        assertEquals(5, decoded.versions.engineVersion)
        assertEquals(world.career, decoded.state)
        assertEquals(world, decoded.world)

        // Estatísticas completas do resultado sobrevivem (não só os gols).
        val mls = decoded.world!!.competitions.getValue(CompetitionDefinitions.MLS.id)
        val firstOutcome = mls.matches[0].outcome!!
        assertEquals(1450, firstOutcome.homeXgMilli)
        assertEquals(980, firstOutcome.awayXgMilli)
        assertEquals(12, firstOutcome.homeShots)
        assertEquals(5, firstOutcome.homeShotsOnTarget)
        assertEquals(3, firstOutcome.awayShotsOnTarget)
        assertEquals(523, firstOutcome.homePossessionTenths)
        val penaltyOutcome = mls.matches[6].outcome!!
        assertEquals(club(804L), penaltyOutcome.penaltyWinnerClubId)
        // Chaves processadas sem evento continuam lá.
        assertTrue("end:7:2026" in decoded.world!!.processedEventKeys)
        assertTrue("movement:2026" in decoded.world!!.processedEventKeys)
    }

    @Test
    fun `encode do mundo e deterministico independente da ordem dos mapas`() {
        val world = sampleWorld()
        fun <K, V> Map<K, V>.reversedMap(): Map<K, V> =
            entries.reversed().associate { it.key to it.value }

        val reordered = world.copy(
            career = world.career.copy(
                players = world.career.players.reversedMap(),
                clubs = world.career.clubs.reversedMap(),
            ),
            competitions = world.competitions.reversedMap(),
            leagueMemberships = world.leagueMemberships.reversedMap(),
            nextLeagueMemberships = world.nextLeagueMemberships.reversedMap(),
            estadualMemberships = world.estadualMemberships.reversedMap(),
            playerAges = world.playerAges.reversedMap(),
            prizePolicies = world.prizePolicies.reversedMap(),
            processedEventKeys = world.processedEventKeys.reversed().toSet(),
            annualRolloverYears = world.annualRolloverYears.reversed().toSet(),
            movementSeasonYears = world.movementSeasonYears.reversed().toSet(),
        )
        assertEquals(SaveCodec.encodeWorld(world), SaveCodec.encodeWorld(reordered))
        assertEquals(SaveCodec.encodeWorld(world), SaveCodec.encodeWorld(world))
    }

    @Test
    fun `migracao v1 carreira apenas decodifica sem mundo`() {
        fun hex(text: String): String =
            text.encodeToByteArray().joinToString("") { byte ->
                (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
            }

        // Payload v1: carreira completa (moral/forma/confiança e streams),
        // sem save.kind e sem mundo.
        val payload = listOf(
            "career.id=${hex("slot-v1")}",
            "career.managerName=${hex("Kaiser")}",
            "career.currentClubId=10",
            "career.seasonYear=2027",
            "career.currentDayIndex=40",
            "rng.seed=555",
            "rng.stream.${hex("match")}=11,-22,33,-44",
            "player.count=1",
            "player.7.clubId=10",
            "player.7.currentOverall=78",
            "player.7.currentPotential=85",
            "player.7.fitness=88",
            "player.7.morale=63",
            "player.7.form=57",
            "player.7.injuryType=-",
            "player.7.injuryWeeks=0",
            "player.7.contractUntil=2028",
            "player.7.contractWage=90000",
            "player.7.releaseClause=-1",
            "player.7.stats=10,4,2,800,1,0,0",
            "club.count=1",
            "club.10.balanceEur=1000000",
            "club.10.morale=55",
            "club.10.boardConfidence=71",
            "club.10.tacticalPresetId=${hex("equilibrado")}",
        ).joinToString("\n")
        val v1Text = listOf(
            "PM-SAVE",
            "schemaVersion=1",
            "contentVersion=1",
            "engineVersion=1",
            "rngVersion=${DeterministicRng.RNG_VERSION}",
            "checksum=${SaveCodec.checksumHex(payload)}",
            payload,
        ).joinToString("\n")

        val decoded = decodeSuccess(v1Text)
        assertEquals(1, decoded.migratedFromSchemaVersion)
        assertNull(decoded.world)
        assertEquals(SaveCodec.CURRENT_SCHEMA_VERSION, decoded.versions.schemaVersion)
        assertEquals(1, decoded.versions.engineVersion)
        val player = decoded.state.players.getValue(PlayerId(7L))
        assertEquals(63, player.morale)
        assertEquals(57, player.form)
        assertEquals(71, decoded.state.clubs.getValue(club(10L)).boardConfidence)
        assertEquals(listOf(11L, -22L, 33L, -44L), decoded.state.rng.streams["match"])

        // Depois de migrado, salvar de novo já é o schema atual e faz round-trip sem mundo.
        val reEncoded = SaveCodec.encode(decoded.state)
        assertTrue(reEncoded.contains("schemaVersion=10"))
        val roundTrip = decodeSuccess(reEncoded)
        assertNull(roundTrip.migratedFromSchemaVersion)
        assertNull(roundTrip.world)
        assertEquals(decoded.state, roundTrip.state)
    }

    @Test
    fun `save atual de carreira apenas decodifica sem mundo`() {
        val world = sampleWorld()
        val decoded = decodeSuccess(SaveCodec.encode(world.career))
        assertNull(decoded.migratedFromSchemaVersion)
        assertNull(decoded.world)
        assertEquals(world.career, decoded.state)
    }

    @Test
    fun `checksum corrompido no mundo e rejeitado`() {
        val encoded = SaveCodec.encodeWorld(sampleWorld())
        val corrupted = encoded.replace(
            "world.currentDate=2027-05-10",
            "world.currentDate=2027-05-11",
        )
        assertTrue(corrupted != encoded)
        val error = decodeFailure(corrupted)
        assertTrue("erro=$error", error is SaveError.CorruptedChecksum)
    }

    @Test
    fun `tabela adulterada com checksum recalculado e rejeitada`() {
        val encoded = SaveCodec.encodeWorld(sampleWorld())
        val tampered = withPayload(encoded) { payload ->
            payload.lines().joinToString("\n") { line ->
                if (line.startsWith("world.competition.7.standings.0=")) {
                    val value = line.substringAfter('=')
                    val parts = value.split(",").toMutableList()
                    // Pontos do líder +3: tabela deixa de ser a derivada.
                    parts[8] = (parts[8].toInt() + 3).toString()
                    "world.competition.7.standings.0=" + parts.joinToString(",")
                } else {
                    line
                }
            }
        }
        assertTrue(tampered != encoded)
        val error = decodeFailure(tampered)
        assertTrue("erro=$error", error is SaveError.Malformed)
        assertTrue((error as SaveError.Malformed).detail.contains("tabela"))
    }

    @Test
    fun `chave desconhecida no mundo com checksum valido e rejeitada`() {
        val encoded = SaveCodec.encodeWorld(sampleWorld())
        val tampered = withPayload(encoded) { payload -> payload + "\nworld.inventado=1" }
        assertTrue(decodeFailure(tampered) is SaveError.Malformed)
    }

    @Test
    fun `plano de escrita atomica do mundo nomeia arquivos e grava o mundo`() {
        val world = sampleWorld()
        val plan = SaveCodec.planAtomicWrite("carreira-mundo", world)
        assertEquals("carreira-mundo.pmsave", plan.finalFileName)
        assertEquals("carreira-mundo.pmsave.tmp", plan.tempFileName)
        assertEquals("carreira-mundo.pmsave.bak", plan.backupFileName)
        assertEquals(
            listOf(
                AtomicWriteStep.WRITE_TEMP_FILE,
                AtomicWriteStep.FSYNC_TEMP_FILE,
                AtomicWriteStep.ROTATE_CURRENT_TO_BACKUP,
                AtomicWriteStep.RENAME_TEMP_TO_FINAL,
                AtomicWriteStep.FSYNC_DIRECTORY,
            ),
            plan.steps,
        )
        assertEquals(world, decodeSuccess(plan.content).world)
        assertTrue(plan.content.contains("checksum=${plan.checksum}"))
    }
}
