package com.kaiser.promanager.core.academy

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.market.TestWorld
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.LoanState
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.YouthOrigin
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.rng.DeterministicRng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AcademyEngineTest {

    private val league = LeagueBase(
        id = LeagueId(1L),
        name = "Liga Teste",
        countryCode = "BRA",
        tier = 1,
    )

    /** Mundo com [clubCount] clubes, elenco profissional de [seniorPerClub]. */
    private fun world(
        clubCount: Int = 2,
        seniorPerClub: Int = 25,
        reputation: Int = 70,
    ): Triple<CareerState, Map<ClubId, ClubBase>, Map<PlayerId, PlayerBase>> {
        val clubStates = mutableListOf<ClubCareerState>()
        val clubBases = mutableMapOf<ClubId, ClubBase>()
        var players = emptyMap<PlayerId, PlayerCareerState>()
        var bases = emptyMap<PlayerId, PlayerBase>()
        for (index in 1..clubCount) {
            val (state, base) = TestWorld.club(index.toLong(), reputation = reputation)
            clubStates += state
            clubBases[ClubId(index.toLong())] = base
            val (squad, squadBases) = TestWorld.squad(
                clubId = index.toLong(),
                firstId = index * 1000L,
                count = seniorPerClub,
            )
            players = players + squad
            bases = bases + squadBases
        }
        val career = TestWorld.career(clubStates, players, currentClubId = 1L)
        return Triple(career, clubBases, bases)
    }

    private fun intake(
        career: CareerState,
        clubBases: Map<ClubId, ClubBase>,
        seasonYear: Int = 2027,
    ): AcademyEngine.IntakeResult = AcademyEngine.runAnnualIntake(
        career, clubBases, mapOf(LeagueId(1L) to league), seasonYear,
    )

    @Test
    fun `inicializacao deriva da reputacao e nao sobrescreve configurado`() {
        val (career, clubBases, _) = world(clubCount = 2)
        val bases = clubBases + (ClubId(2L) to clubBases.getValue(ClubId(2L))
            .copy(reputation = 92))
        val initialized = AcademyEngine.initializeDevelopment(career, bases)
        val small = initialized.development.clubs.getValue(ClubId(1L))
        val elite = initialized.development.clubs.getValue(ClubId(2L))
        assertEquals(3, small.academyLevel)
        assertEquals(5, elite.academyLevel)
        assertTrue(elite.youthCoachQuality > small.youthCoachQuality)
        assertTrue(elite.academyInvestmentWeeklyEur > small.academyInvestmentWeeklyEur)

        // Clube já configurado pelo usuário nunca é sobrescrito.
        val custom = small.copy(academyLevel = 1, academyInvestmentWeeklyEur = 999L)
        val withCustom = initialized.copy(
            development = initialized.development.copy(
                clubs = initialized.development.clubs + (ClubId(1L) to custom),
            ),
        )
        val again = AcademyEngine.initializeDevelopment(withCustom, bases)
        assertEquals(custom, again.development.clubs.getValue(ClubId(1L)))
    }

    @Test
    fun `jovem real registra sem duplicar identidade nem criar base`() {
        val (career, _, bases) = world(clubCount = 1, seniorPerClub = 25)
        val youngId = PlayerId(1000L)
        val ages = career.players.keys.associateWith { 25 } + (youngId to 18)
        val registered = AcademyEngine.registerRealYouth(career, bases, ages, 2027)
        val youth = registered.development.academy.youth
        assertEquals(1, youth.size)
        assertEquals(YouthOrigin.REAL_DATABASE, youth.getValue(youngId).origin)
        assertEquals(ClubId(1L), youth.getValue(youngId).academyClubId)
        // Nenhum PlayerBase novo, nenhum jogador novo.
        assertTrue(registered.generatedPlayers.isEmpty())
        assertEquals(career.players.size, registered.players.size)
        // Registrar de novo é no-op exato.
        val again = AcademyEngine.registerRealYouth(registered, bases, ages, 2027)
        assertEquals(registered, again)
    }

    @Test
    fun `fornada gera jovem completo, idempotente e dentro do teto`() {
        val (career, clubBases, _) = world(clubCount = 2, seniorPerClub = 25)
        val result = intake(career, clubBases)
        assertTrue(result.generatedIds.isNotEmpty())
        for (clubId in listOf(ClubId(1L), ClubId(2L))) {
            assertTrue(
                AcademyEngine.youthSquadCount(result.career, clubId) <=
                    AcademyEngine.MAX_YOUTH_SQUAD,
            )
        }
        for (playerId in result.generatedIds) {
            assertTrue(playerId.value > AcademyEngine.GENERATED_ID_BASE)
            val base = result.career.generatedPlayers.getValue(playerId)
            val state = result.career.players.getValue(playerId)
            val youth = result.career.development.academy.youth.getValue(playerId)
            assertEquals(YouthOrigin.GENERATED, youth.origin)
            assertEquals(SquadRole.YOUTH, state.squadRole)
            assertTrue(base.age in 15..17)
            assertEquals(base.age, result.generatedAges.getValue(playerId))
            assertTrue(base.overall in 42..72)
            assertTrue(base.potential in 55..92)
            assertTrue(base.overall <= base.potential - 5)
            // Faixa estimada larga contendo a verdade interna.
            assertTrue(youth.estimatedPotentialHigh - youth.estimatedPotentialLow >= 12)
            assertTrue(base.potential in youth.estimatedPotentialLow..youth.estimatedPotentialHigh)
            // Contrato e salário de base, nunca de profissional.
            val contract = state.contract
            assertTrue(contract != null && contract.weeklyWageEur in 250L..4_000L)
            assertEquals(2029, contract!!.untilSeasonYear)
            assertTrue(base.nationalityCode.isNotBlank())
        }
        // Repetir a fornada da mesma temporada não gera ninguém de novo.
        val repeated = intake(result.career, clubBases)
        assertTrue(repeated.alreadyProcessed)
        assertTrue(repeated.generatedIds.isEmpty())
        assertEquals(result.career, repeated.career)
        // Determinismo: mesma carreira inicial, mesma fornada.
        val rerun = intake(career, clubBases)
        assertEquals(result.career, rerun.career)
    }

    @Test
    fun `fornada respeita espaco do sub-20 e encolhe com mundo cheio`() {
        // Mundo cheio: 52 contratados por clube -> fornada zerada.
        val (fullCareer, fullBases, _) = world(clubCount = 2, seniorPerClub = 52)
        val full = intake(fullCareer, fullBases)
        assertTrue(full.generatedIds.isEmpty())

        // Sub-20 cheio: fornadas seguidas nunca passam do teto.
        var (career, clubBases, _) = world(clubCount = 1, seniorPerClub = 25)
        var ages = career.players.keys.associateWith { 25 }
        for (season in 2027..2034) {
            val rollover = AcademyEngine.processSeasonRollover(career, ages, 0L)
            career = rollover.career
            val result = intake(career, clubBases, season)
            career = result.career
            ages = ages + result.generatedAges
            assertTrue(
                AcademyEngine.youthSquadCount(career, ClubId(1L)) <=
                    AcademyEngine.MAX_YOUTH_SQUAD,
            )
            ages = ages.mapValues { it.value + 1 }
        }
    }

    @Test
    fun `distribuicao de potencial e conservadora em amostra grande`() {
        val stream = DeterministicRng(12345L).stream("academy-test")
        val average = ClubDevelopmentState(
            clubId = ClubId(1L), academyLevel = 3, youthCoachQuality = 60,
            academyInvestmentWeeklyEur = 12_000L,
        )
        val sample = List(6_000) { YouthFactory.rollPotential(stream, 60, average) }
        val share88 = sample.count { it >= 88 }.toDouble() / sample.size
        val share90 = sample.count { it >= 90 }.toDouble() / sample.size
        assertTrue("88+ deveria ser raro: $share88", share88 <= 0.01)
        assertTrue("90+ deveria ser quase nunca: $share90", share90 <= 0.003)
        assertTrue(sample.all { it in 55..92 })
    }

    @Test
    fun `academia melhor gera potencial medio maior no agregado`() {
        val weakStream = DeterministicRng(777L).stream("academy-weak")
        val eliteStream = DeterministicRng(777L).stream("academy-elite")
        val weak = ClubDevelopmentState(
            clubId = ClubId(1L), academyLevel = 1, youthCoachQuality = 40,
            academyInvestmentWeeklyEur = 1_500L,
        )
        val elite = ClubDevelopmentState(
            clubId = ClubId(2L), academyLevel = 5, youthCoachQuality = 90,
            academyInvestmentWeeklyEur = 80_000L,
        )
        val weakMean = List(4_000) { YouthFactory.rollPotential(weakStream, 35, weak) }
            .average()
        val eliteMean = List(4_000) { YouthFactory.rollPotential(eliteStream, 92, elite) }
            .average()
        assertTrue(
            "elite $eliteMean deveria superar fraca $weakMean com folga",
            eliteMean > weakMean + 8.0,
        )
    }

    @Test
    fun `promocao e dispensa validas e invalidas nao mutam`() {
        val (career, clubBases, _) = world(clubCount = 2, seniorPerClub = 25)
        val withYouth = intake(career, clubBases).career
        val youthId = withYouth.development.academy.youth.keys
            .first { withYouth.development.academy.youth.getValue(it).academyClubId == ClubId(1L) }

        // Promoção válida: papel profissional, contrato com piso, status.
        val promoted = AcademyEngine.promote(withYouth, youthId, epochDay = 100L)
        assertTrue(promoted is AcademyEngine.AcademyResult.Success)
        val promotedCareer = (promoted as AcademyEngine.AcademyResult.Success).career
        assertEquals(
            YouthStatus.PROMOTED,
            promotedCareer.development.academy.youth.getValue(youthId).status,
        )
        assertEquals(SquadRole.BACKUP, promotedCareer.players.getValue(youthId).squadRole)
        assertEquals(
            100L,
            promotedCareer.development.academy.youth.getValue(youthId).promotedEpochDay,
        )
        // Promover de novo e dispensar promovido são inválidos.
        assertTrue(
            AcademyEngine.promote(promotedCareer, youthId, 101L)
                is AcademyEngine.AcademyResult.Failure,
        )
        assertTrue(
            AcademyEngine.release(promotedCareer, youthId)
                is AcademyEngine.AcademyResult.Failure,
        )
        // Jogador desconhecido / não acompanhado.
        assertTrue(
            AcademyEngine.promote(withYouth, PlayerId(1000L), 100L)
                is AcademyEngine.AcademyResult.Failure,
        )

        // Dispensa válida: agente livre sem contrato; repetir é inválido.
        val released = AcademyEngine.release(withYouth, youthId)
        assertTrue(released is AcademyEngine.AcademyResult.Success)
        val releasedCareer = (released as AcademyEngine.AcademyResult.Success).career
        assertEquals(null, releasedCareer.players.getValue(youthId).clubId)
        assertEquals(null, releasedCareer.players.getValue(youthId).contract)
        assertEquals(
            YouthStatus.RELEASED,
            releasedCareer.development.academy.youth.getValue(youthId).status,
        )
        assertTrue(
            AcademyEngine.release(releasedCareer, youthId)
                is AcademyEngine.AcademyResult.Failure,
        )
        assertTrue(
            AcademyEngine.promote(releasedCareer, youthId, 100L)
                is AcademyEngine.AcademyResult.Failure,
        )
        // Saídas registradas na fornada de origem.
        val record = releasedCareer.development.academy.intakes
            .first { it.clubId == ClubId(1L) && it.seasonYear == 2027 }
        assertEquals(1, record.releasedCount)
    }

    @Test
    fun `promocao invalida com elenco profissional cheio e emprestado`() {
        val (career, clubBases, _) = world(clubCount = 2, seniorPerClub = 28)
        val withYouth = intake(career, clubBases).career
        val youthId = withYouth.development.academy.youth.keys
            .first { withYouth.development.academy.youth.getValue(it).academyClubId == ClubId(1L) }
        assertTrue(
            AcademyEngine.promote(withYouth, youthId, 100L)
                is AcademyEngine.AcademyResult.Failure,
        )

        // Emprestado: status reflete sem apagar o formador; promover falha.
        val loanedPlayer = withYouth.players.getValue(youthId).copy(
            clubId = ClubId(2L),
            loan = LoanState(parentClubId = ClubId(1L), untilSeasonYear = 2028),
        )
        val loanedCareer = AcademyEngine.syncLoanStatus(
            withYouth.copy(players = withYouth.players + (youthId to loanedPlayer)),
        )
        val youthState = loanedCareer.development.academy.youth.getValue(youthId)
        assertEquals(YouthStatus.LOANED, youthState.status)
        assertEquals(ClubId(1L), youthState.academyClubId)
        assertTrue(
            AcademyEngine.promote(loanedCareer, youthId, 100L)
                is AcademyEngine.AcademyResult.Failure,
        )
        assertTrue(
            AcademyEngine.release(loanedCareer, youthId)
                is AcademyEngine.AcademyResult.Failure,
        )
    }

    @Test
    fun `semana com minutos desenvolve e sem minutos estagna`() {
        val (career, clubBases, _) = world(clubCount = 1, seniorPerClub = 25)
        val intakeResult = intake(career, clubBases)
        val withYouth = intakeResult.career
        val ids = intakeResult.generatedIds
        assertTrue(ids.size >= 2)
        val playing = ids[0]
        val idle = ids[1]
        val ages = withYouth.players.keys.associateWith { 25 } +
            intakeResult.generatedAges.mapValues { 18 }
        var result = withYouth
        repeat(10) {
            result = AcademyEngine.processYouthWeek(
                result, ages, mapOf(playing to 90, idle to 0),
            )
        }
        val playingState = result.development.academy.youth.getValue(playing)
        val idleState = result.development.academy.youth.getValue(idle)
        assertEquals(900, playingState.professionalMinutes)
        assertTrue(playingState.developmentScoreMilli > idleState.developmentScoreMilli)
        assertTrue(playingState.careerExpectation > idleState.careerExpectation)
        assertTrue(
            result.players.getValue(playing).morale >
                result.players.getValue(idle).morale,
        )
    }

    @Test
    fun `saida aos 21 dispensa sem minutos e gradua com minutos`() {
        val (career, clubBases, _) = world(clubCount = 1, seniorPerClub = 25)
        val intakeResult = intake(career, clubBases)
        val ids = intakeResult.generatedIds
        val ages = intakeResult.career.players.keys.associateWith { 25 } +
            ids.associateWith { 21 }
        // Um deles já jogou o suficiente para graduar.
        var withMinutes = intakeResult.career
        val youth = withMinutes.development.academy.youth
        withMinutes = withMinutes.copy(
            development = withMinutes.development.copy(
                academy = withMinutes.development.academy.copy(
                    youth = youth + (ids[0] to youth.getValue(ids[0]).copy(
                        professionalMinutes = AcademyEngine.GRADUATION_MINUTES,
                    )),
                ),
            ),
        )
        val rollover = AcademyEngine.processSeasonRollover(withMinutes, ages, epochDay = 500L)
        assertTrue(ids[0] in rollover.promotedIds)
        assertTrue(ids.drop(1).all { it in rollover.releasedIds })
        for (releasedId in rollover.releasedIds) {
            assertEquals(null, rollover.career.players.getValue(releasedId).clubId)
            assertEquals(
                YouthStatus.RELEASED,
                rollover.career.development.academy.youth.getValue(releasedId).status,
            )
        }
    }

    @Test
    fun `custo semanal da base entra uma vez no ledger`() {
        val (career, clubBases, _) = world(clubCount = 2, seniorPerClub = 25)
        val monday = GameDate(2026, 8, 3)
        val wednesday = GameDate(2026, 8, 5)
        val nextMonday = GameDate(2026, 8, 10)
        var result = AcademyEngine.processWeeklyAcademyCosts(career, clubBases, monday)
        val opening = career.clubs.getValue(ClubId(1L)).balanceEur
        val entries = result.financeLedger.filter {
            it.type == FinanceEntryType.ACADEMY_COSTS && it.clubId == ClubId(1L)
        }
        assertEquals(1, entries.size)
        assertTrue(entries[0].amountEur < 0L)
        assertEquals(opening + entries[0].amountEur, entries[0].balanceAfterEur)
        assertEquals(
            entries[0].balanceAfterEur,
            result.clubs.getValue(ClubId(1L)).balanceEur,
        )
        // Mesma semana, outro dia: não cobra de novo.
        result = AcademyEngine.processWeeklyAcademyCosts(result, clubBases, wednesday)
        assertEquals(
            1,
            result.financeLedger.count {
                it.type == FinanceEntryType.ACADEMY_COSTS && it.clubId == ClubId(1L)
            },
        )
        // Semana seguinte cobra de novo.
        result = AcademyEngine.processWeeklyAcademyCosts(result, clubBases, nextMonday)
        assertEquals(
            2,
            result.financeLedger.count {
                it.type == FinanceEntryType.ACADEMY_COSTS && it.clubId == ClubId(1L)
            },
        )
    }

    @Test
    fun `mundo nao infla em varios anos de fornadas`() {
        val clubCount = 6
        var (career, clubBases, _) = world(clubCount = clubCount, seniorPerClub = 25)
        var ages = career.players.keys.associateWith { 25 }
        val firstYear = intake(career, clubBases, 2027)
        career = firstYear.career
        ages = ages + firstYear.generatedAges
        var lastYearGenerated = firstYear.generatedIds.size
        for (season in 2028..2039) {
            ages = ages.mapValues { it.value + 1 }
            career = AcademyEngine.processSeasonRollover(career, ages, 0L).career
            val result = intake(career, clubBases, season)
            career = result.career
            ages = ages + result.generatedAges
            lastYearGenerated = result.generatedIds.size
            val contracted = career.players.values.count { it.clubId != null }
            // Teto estrutural: profissional inicial + sub-20 cheio.
            assertTrue(
                "contratados $contracted acima do teto na temporada $season",
                contracted <= clubCount * (25 + AcademyEngine.MAX_YOUTH_SQUAD),
            )
            for (club in 1..clubCount) {
                assertTrue(
                    AcademyEngine.youthSquadCount(career, ClubId(club.toLong())) <=
                        AcademyEngine.MAX_YOUTH_SQUAD,
                )
            }
        }
        // Com o mundo cheio, a fornada de reposição é menor que a inicial.
        assertTrue(lastYearGenerated < firstYear.generatedIds.size)
    }
}
