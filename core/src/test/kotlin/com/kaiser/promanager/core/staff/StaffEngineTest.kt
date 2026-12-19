package com.kaiser.promanager.core.staff

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ScoutQualityBands
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.ScoutState
import com.kaiser.promanager.core.model.StaffMember
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.StaffSpecialty
import com.kaiser.promanager.core.model.StaffState
import com.kaiser.promanager.core.scouting.ScoutingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StaffEngineTest {

    private val club = ClubId(1L)
    private val otherClub = ClubId(2L)
    private val seasonYear = 2027
    private val epochDay = GameDate(2026, 8, 3).epochDay

    private fun budget(
        availableEur: Long = 10_000_000L,
        marginWeeklyEur: Long = 1_000_000L,
        clubId: ClubId = club,
    ) = StaffBudgetInput(clubId, availableEur, marginWeeklyEur)

    private fun candidate(
        role: StaffRole = StaffRole.ASSISTANT,
        quality: Int = 70,
        id: String = "cand-1",
        specialty: StaffSpecialty = StaffSpecialty.GENERAL,
        wageEur: Long = StaffEngine.referenceWeeklyWageEur(
            role, quality, specialty,
            scoutLevel = if (role.isScout) {
                ScoutQualityBands.levelForQuality(quality)
            } else {
                null
            },
            regionCode = if (role.isScout) "BRA" else null,
        ),
    ) = StaffCandidate(
        candidateId = id,
        role = role,
        name = "Candidato $id",
        quality = quality,
        specialty = specialty,
        weeklyWageEur = wageEur,
        scoutLevel = if (role.isScout) {
            ScoutQualityBands.levelForQuality(quality)
        } else {
            null
        },
        regionCode = if (role.isScout) "BRA" else null,
    )

    private fun member(
        id: String,
        role: StaffRole,
        quality: Int = 70,
        clubId: ClubId = club,
        wageEur: Long = 1_000L,
        untilSeasonYear: Int = 2030,
        hiredEpochDay: Long = epochDay - 200L,
        specialty: StaffSpecialty = StaffSpecialty.GENERAL,
    ) = StaffMember(
        id = id,
        clubId = clubId,
        role = role,
        name = "Staff $id",
        quality = quality,
        specialty = specialty,
        weeklyWageEur = wageEur,
        // Contrato já vencido (until < temporada corrente) começou no
        // máximo na temporada final dele — início depois do fim é
        // estado impossível que StaffMember rejeita.
        contractStartSeasonYear = minOf(seasonYear, untilSeasonYear),
        contractUntilSeasonYear = untilSeasonYear,
        hiredEpochDay = hiredEpochDay,
        scoutLevel = if (role.isScout) {
            ScoutQualityBands.levelForQuality(quality)
        } else {
            null
        },
        regionCode = if (role.isScout) "BRA" else null,
    )

    private fun success(result: StaffCommandResult): StaffCommandResult.Success {
        assertTrue("esperava sucesso, veio $result", result is StaffCommandResult.Success)
        return result as StaffCommandResult.Success
    }

    private fun failure(result: StaffCommandResult): StaffError {
        assertTrue("esperava falha, veio $result", result is StaffCommandResult.Failure)
        return (result as StaffCommandResult.Failure).error
    }

    private fun hireCommand(
        candidate: StaffCandidate,
        seasons: Int = 3,
        budgetInput: StaffBudgetInput = budget(),
    ) = HireStaffCommand(club, candidate, seasons, seasonYear, epochDay, budgetInput)

    // ------------------------------------------------------------------
    // Inicialização e mercado
    // ------------------------------------------------------------------

    @Test
    fun `inicializacao coerente com reputacao sem estrela em clube pequeno`() {
        val small = StaffEngine.initializeClubStaff(
            StaffState(), club, reputation = 30, seasonYear, epochDay, seed = 42L,
        )
        val elite = StaffEngine.initializeClubStaff(
            StaffState(), otherClub, reputation = 90, seasonYear, epochDay, seed = 42L,
        )
        assertTrue(!small.alreadyInitialized && !elite.alreadyInitialized)
        // Cinco papéis únicos completos nos dois clubes.
        for (role in StaffRole.values().filter { !it.isScout }) {
            assertTrue(small.state.memberInRole(club, role) != null)
            assertTrue(elite.state.memberInRole(otherClub, role) != null)
        }
        // Clube pequeno: ninguém acima do teto da reputação, 1 olheiro nível 1.
        assertTrue(small.created.all { it.quality <= 51 })
        assertEquals(1, small.state.scoutsOf(club).size)
        assertEquals(1, small.state.scoutsOf(club).first().scoutLevel)
        // Elite: comissão forte, 4 olheiros com chefe nível 4, folha maior.
        assertTrue(elite.created.filter { !it.role.isScout }.all { it.quality >= 70 })
        assertEquals(4, elite.state.scoutsOf(otherClub).size)
        assertEquals(4, elite.state.scoutsOf(otherClub).maxOf { it.scoutLevel ?: 0 })
        assertTrue(
            StaffEngine.weeklyCostEur(elite.state, otherClub) >
                StaffEngine.weeklyCostEur(small.state, club),
        )
        // Salário de olheiro inicial é o do scout existente, sem divergir.
        for (scout in elite.state.scoutsOf(otherClub)) {
            val mirrored = scout.toScoutState()!!
            assertEquals(
                ScoutingEngine.weeklyWageEur(
                    mirrored.level, mirrored.specialty, mirrored.regionCode,
                ),
                scout.weeklyWageEur,
            )
        }
    }

    @Test
    fun `inicializacao deterministica e nao sobrescreve comissao existente`() {
        val first = StaffEngine.initializeClubStaff(
            StaffState(), club, reputation = 65, seasonYear, epochDay, seed = 7L,
        )
        val again = StaffEngine.initializeClubStaff(
            StaffState(), club, reputation = 65, seasonYear, epochDay, seed = 7L,
        )
        assertEquals(first.state, again.state)
        assertEquals(first.created, again.created)

        val second = StaffEngine.initializeClubStaff(
            first.state, club, reputation = 95, seasonYear, epochDay, seed = 99L,
        )
        assertTrue(second.alreadyInitialized)
        assertTrue(second.created.isEmpty())
        assertEquals(first.state, second.state)
    }

    @Test
    fun `inicializacao herda qualidades de desenvolvimento existentes`() {
        val development = ClubDevelopmentState(
            clubId = club,
            assistantQuality = 77,
            youthCoachQuality = 66,
            fitnessCoachQuality = 71,
        )
        val result = StaffEngine.initializeClubStaff(
            StaffState(), club, reputation = 60, seasonYear, epochDay,
            seed = 3L, development = development,
        )
        val qualities = StaffEngine.developmentQualities(result.state, club)
        assertEquals(77, qualities.assistantQuality)
        assertEquals(66, qualities.youthCoachQuality)
        assertEquals(71, qualities.fitnessCoachQuality)
    }

    @Test
    fun `mercado deterministico ordenado e melhor custa mais`() {
        val market = StaffEngine.candidateMarket(
            seed = 11L, clubId = club, role = StaffRole.ASSISTANT,
            seasonYear = seasonYear, reputation = 60,
        )
        val repeated = StaffEngine.candidateMarket(
            seed = 11L, clubId = club, role = StaffRole.ASSISTANT,
            seasonYear = seasonYear, reputation = 60,
        )
        assertEquals(market, repeated)
        assertEquals(8, market.size)
        assertEquals(market.sortedByDescending { it.quality }, market)
        assertTrue(market.first().quality > market.last().quality)
        assertTrue(market.first().weeklyWageEur > market.last().weeklyWageEur)
        // Seed ou clube diferente muda a lista.
        assertNotEquals(
            market,
            StaffEngine.candidateMarket(12L, club, StaffRole.ASSISTANT, seasonYear, 60),
        )
        assertNotEquals(
            market.map { it.name },
            StaffEngine.candidateMarket(11L, otherClub, StaffRole.ASSISTANT, seasonYear, 60)
                .map { it.name },
        )
        // Clube pequeno não vê estrela: topo da lista limitado pela reputação.
        val smallMarket = StaffEngine.candidateMarket(
            11L, club, StaffRole.ASSISTANT, seasonYear, reputation = 30,
        )
        assertTrue(smallMarket.all { it.quality <= 75 })
    }

    @Test
    fun `mercado de olheiro respeita faixa de nivel e regiao`() {
        val market = StaffEngine.candidateMarket(
            seed = 5L, clubId = club, role = StaffRole.SCOUT,
            seasonYear = seasonYear, reputation = 80, regionCode = "BRA",
        )
        for (candidate in market) {
            val level = candidate.scoutLevel!!
            assertTrue(ScoutQualityBands.isQualityInBand(level, candidate.quality))
            assertTrue(!candidate.regionCode.isNullOrBlank())
            assertEquals(
                ScoutingEngine.weeklyWageEur(
                    level,
                    candidate.specialty.let {
                        when (it) {
                            StaffSpecialty.GENERAL -> ScoutSpecialty.GENERAL
                            StaffSpecialty.YOUTH -> ScoutSpecialty.YOUTH
                            StaffSpecialty.GOALKEEPERS -> ScoutSpecialty.GOALKEEPERS
                            StaffSpecialty.DEFENDERS -> ScoutSpecialty.DEFENDERS
                            StaffSpecialty.MIDFIELDERS -> ScoutSpecialty.MIDFIELDERS
                            StaffSpecialty.ATTACKERS -> ScoutSpecialty.ATTACKERS
                            else -> ScoutSpecialty.TACTICAL_FIT
                        }
                    },
                    candidate.regionCode!!,
                ),
                candidate.weeklyWageEur,
            )
        }
    }

    @Test
    fun `salario de referencia cresce com qualidade e especialidade tem premio`() {
        var previous = 0L
        for (quality in listOf(30, 45, 60, 75, 90)) {
            val wage = StaffEngine.referenceWeeklyWageEur(StaffRole.ASSISTANT, quality)
            assertTrue("qualidade $quality deveria custar mais", wage > previous)
            previous = wage
        }
        assertTrue(
            StaffEngine.referenceWeeklyWageEur(
                StaffRole.ASSISTANT, 70, StaffSpecialty.TACTICAL,
            ) > StaffEngine.referenceWeeklyWageEur(StaffRole.ASSISTANT, 70),
        )
        // Olheiro: salário é o do scout existente.
        assertEquals(
            ScoutingEngine.weeklyWageEur(4, ScoutSpecialty.YOUTH, "BRA"),
            StaffEngine.referenceWeeklyWageEur(
                StaffRole.SCOUT, 77, StaffSpecialty.YOUTH,
                scoutLevel = 4, regionCode = "BRA",
            ),
        )
    }

    // ------------------------------------------------------------------
    // Contratar / demitir / renovar
    // ------------------------------------------------------------------

    @Test
    fun `contratar valido cobra luvas e mostra custo total do contrato`() {
        val candidate = candidate(quality = 80)
        val result = success(StaffEngine.hire(StaffState(), hireCommand(candidate)))
        val hired = result.member!!
        assertEquals(candidate.candidateId, hired.id)
        assertEquals(seasonYear + 2, hired.contractUntilSeasonYear)
        assertEquals(
            candidate.weeklyWageEur * 52L * 3L,
            hired.totalContractCostEur,
        )
        assertEquals(
            candidate.weeklyWageEur * 52L * 3L,
            hired.remainingContractCostEur(seasonYear),
        )
        assertEquals(1, result.effects.size)
        val effect = result.effects.first()
        assertEquals(StaffLedgerEffectKind.SIGNING_BONUS, effect.kind)
        assertEquals(-candidate.weeklyWageEur * 2L, effect.amountEur)
        assertTrue(effect.suggestedKey.contains(hired.id))
        assertEquals(candidate.weeklyWageEur, StaffEngine.weeklyCostEur(result.state, club))
    }

    @Test
    fun `contratar invalido nao muta e devolve erro tipado`() {
        val incumbent = member("inc-1", StaffRole.ASSISTANT, quality = 65)
        val state = StaffState(members = mapOf(incumbent.id to incumbent))

        val occupied = failure(
            StaffEngine.hire(state, hireCommand(candidate(id = "cand-2"))),
        )
        assertTrue(occupied is StaffError.RoleOccupied)

        for (seasons in listOf(0, 6)) {
            val error = failure(
                StaffEngine.hire(
                    StaffState(),
                    hireCommand(candidate(role = StaffRole.MEDICAL), seasons = seasons),
                ),
            )
            assertTrue(error is StaffError.InvalidContractSeasons)
        }

        val noBudget = failure(
            StaffEngine.hire(
                StaffState(),
                hireCommand(
                    candidate(role = StaffRole.MEDICAL),
                    budgetInput = budget(availableEur = 100L),
                ),
            ),
        )
        assertTrue(noBudget is StaffError.InsufficientBudget)

        val noMargin = failure(
            StaffEngine.hire(
                StaffState(),
                hireCommand(
                    candidate(role = StaffRole.MEDICAL),
                    budgetInput = budget(marginWeeklyEur = 100L),
                ),
            ),
        )
        assertTrue(noMargin is StaffError.InsufficientWageMargin)

        val cheapStar = failure(
            StaffEngine.hire(
                StaffState(),
                hireCommand(candidate(quality = 95, wageEur = 500L)),
            ),
        )
        assertTrue(cheapStar is StaffError.WageBelowMarket)

        val wrongSpecialty = failure(
            StaffEngine.hire(
                StaffState(),
                hireCommand(
                    candidate(
                        role = StaffRole.MEDICAL,
                        specialty = StaffSpecialty.TACTICAL,
                        wageEur = 5_000L,
                    ),
                ),
            ),
        )
        assertTrue(wrongSpecialty is StaffError.InvalidSpecialty)

        val scoutOutOfBand = failure(
            StaffEngine.hire(
                StaffState(),
                hireCommand(
                    candidate(role = StaffRole.SCOUT, quality = 60).copy(scoutLevel = 5),
                ),
            ),
        )
        assertTrue(scoutOutOfBand is StaffError.ScoutQualityOutOfBand)

        // Nada mutou: estado original continua com um membro só.
        assertEquals(1, state.members.size)
        assertEquals(incumbent, state.members.getValue("inc-1"))
    }

    @Test
    fun `vaga unica por papel e teto de oito olheiros`() {
        var state = StaffState()
        for (index in 1..8) {
            val scout = candidate(
                role = StaffRole.SCOUT, quality = 60, id = "scout-cand-$index",
            )
            state = success(StaffEngine.hire(state, hireCommand(scout))).state
        }
        assertEquals(8, state.scoutsOf(club).size)
        val ninth = failure(
            StaffEngine.hire(
                state,
                hireCommand(candidate(role = StaffRole.SCOUT, quality = 60, id = "scout-9")),
            ),
        )
        assertTrue(ninth is StaffError.ScoutCapReached)
        assertEquals(8, state.scoutsOf(club).size)
    }

    @Test
    fun `contratar gera id estavel e candidato empregado e rejeitado`() {
        val anonymous = candidate(id = "")
        val first = success(StaffEngine.hire(StaffState(), hireCommand(anonymous)))
        assertEquals("staff-1", first.member!!.id)
        assertEquals(2L, first.state.nextStaffSequence)

        val duplicate = failure(
            StaffEngine.hire(
                first.state,
                hireCommand(candidate(role = StaffRole.MEDICAL, id = "staff-1")),
            ),
        )
        assertTrue(duplicate is StaffError.AlreadyEmployed)
    }

    @Test
    fun `demitir calcula indenizacao e abre a vaga`() {
        val assistant = member(
            "a-1", StaffRole.ASSISTANT, wageEur = 1_000L, untilSeasonYear = 2027,
        )
        val state = StaffState(members = mapOf(assistant.id to assistant))
        // 03/08/2026 -> 30/06/2027 = 331 dias = 48 semanas; metade = 24.
        assertEquals(24_000L, StaffEngine.severanceEur(assistant, epochDay))

        val result = success(
            StaffEngine.fire(
                state, FireStaffCommand(club, "a-1", seasonYear, epochDay),
            ),
        )
        assertEquals(24_000L, result.severanceEur)
        assertEquals(-24_000L, result.effects.first().amountEur)
        assertEquals(StaffLedgerEffectKind.SEVERANCE, result.effects.first().kind)
        assertNull(result.state.memberInRole(club, StaffRole.ASSISTANT))
        // Vaga aberta sincroniza qualidade de interino, não neutro.
        assertEquals(
            StaffEngine.VACANT_QUALITY,
            StaffEngine.developmentQualities(result.state, club).assistantQuality,
        )

        // Contrato longo: indenização trava no teto de 26 semanas.
        val longContract = member(
            "a-2", StaffRole.ASSISTANT, wageEur = 1_000L, untilSeasonYear = 2031,
        )
        assertEquals(26_000L, StaffEngine.severanceEur(longContract, epochDay))
        // Contrato já vencido na data: sem indenização.
        val expired = member(
            "a-3", StaffRole.ASSISTANT, wageEur = 1_000L, untilSeasonYear = 2026,
        )
        assertEquals(0L, StaffEngine.severanceEur(expired, epochDay))

        val notFound = failure(
            StaffEngine.fire(state, FireStaffCommand(club, "ninguem", seasonYear, epochDay)),
        )
        assertTrue(notFound is StaffError.StaffNotFound)
        val wrongClub = failure(
            StaffEngine.fire(
                state, FireStaffCommand(otherClub, "a-1", seasonYear, epochDay),
            ),
        )
        assertTrue(wrongClub is StaffError.StaffNotInClub)
        assertEquals(1, state.members.size)
    }

    @Test
    fun `renovar estende contrato e valida salario margem e vencimento`() {
        val assistant = member(
            "a-1", StaffRole.ASSISTANT, quality = 70,
            wageEur = StaffEngine.referenceWeeklyWageEur(StaffRole.ASSISTANT, 70),
            untilSeasonYear = 2028,
        )
        val state = StaffState(members = mapOf(assistant.id to assistant))
        val newWage = assistant.weeklyWageEur + 500L
        val result = success(
            StaffEngine.renew(
                state,
                RenewStaffCommand(club, "a-1", 2, newWage, seasonYear, epochDay, budget()),
            ),
        )
        assertEquals(2030, result.member!!.contractUntilSeasonYear)
        assertEquals(newWage, result.member.weeklyWageEur)
        assertEquals(-newWage, result.effects.first().amountEur)
        assertEquals(StaffLedgerEffectKind.RENEWAL_BONUS, result.effects.first().kind)

        val payCut = failure(
            StaffEngine.renew(
                state,
                RenewStaffCommand(
                    club, "a-1", 1, assistant.weeklyWageEur - 100L,
                    seasonYear, epochDay, budget(),
                ),
            ),
        )
        assertTrue(payCut is StaffError.WageDecreaseNotAllowed)

        val noMargin = failure(
            StaffEngine.renew(
                state,
                RenewStaffCommand(
                    club, "a-1", 1, newWage, seasonYear, epochDay,
                    budget(marginWeeklyEur = 100L),
                ),
            ),
        )
        assertTrue(noMargin is StaffError.InsufficientWageMargin)

        val expiredMember = member(
            "a-9", StaffRole.ASSISTANT, quality = 70, untilSeasonYear = 2026,
        )
        val expiredState = StaffState(members = mapOf(expiredMember.id to expiredMember))
        val expired = failure(
            StaffEngine.renew(
                expiredState,
                RenewStaffCommand(
                    club, "a-9", 1, 5_000L, seasonYear, epochDay, budget(),
                ),
            ),
        )
        assertTrue(expired is StaffError.ContractAlreadyExpired)
        assertEquals(2028, state.members.getValue("a-1").contractUntilSeasonYear)
    }

    @Test
    fun `custo semanal total e por papel fecha com a folha`() {
        val members = listOf(
            member("a-1", StaffRole.ASSISTANT, wageEur = 4_000L),
            member("f-1", StaffRole.FITNESS_COACH, wageEur = 2_500L),
            member("s-1", StaffRole.SCOUT, quality = 60, wageEur = 2_200L),
            member("s-2", StaffRole.SCOUT, quality = 77, wageEur = 3_600L),
            member("x-1", StaffRole.ASSISTANT, clubId = otherClub, wageEur = 9_000L),
        )
        val state = StaffState(members = members.associateBy { it.id })
        assertEquals(12_300L, StaffEngine.weeklyCostEur(state, club))
        val byRole = StaffEngine.weeklyCostByRoleEur(state, club)
        assertEquals(12_300L, byRole.values.sum())
        assertEquals(5_800L, byRole.getValue(StaffRole.SCOUT))
        assertEquals(0L, byRole.getValue(StaffRole.MEDICAL))

        val effect = StaffEngine.weeklyWageLedgerEffect(state, club, epochDay)!!
        assertEquals(-12_300L, effect.amountEur)
        assertEquals("staff-wages:${club.value}:$epochDay", effect.suggestedKey)
        assertNull(StaffEngine.weeklyWageLedgerEffect(StaffState(), club, epochDay))
    }

    @Test
    fun `espelho de olheiro ida e volta sem perda`() {
        val scout = member(
            "scout-7", StaffRole.SCOUT, quality = 77, wageEur = 3_960L,
            untilSeasonYear = 2029, specialty = StaffSpecialty.YOUTH,
        )
        val mirrored = scout.toScoutState()!!
        assertEquals("scout-7", mirrored.scoutId)
        assertEquals(4, mirrored.level)
        assertEquals(ScoutSpecialty.YOUTH, mirrored.specialty)
        assertEquals("BRA", mirrored.regionCode)
        assertEquals(3_960L, mirrored.weeklyWageEur)
        assertEquals(2029, mirrored.contractUntilSeasonYear)

        val imported = StaffMember.fromScoutState(
            ScoutState(
                scoutId = "scout-3", clubId = club, name = "Olheiro Antigo",
                level = 3, specialty = ScoutSpecialty.DEFENDERS,
                regionCode = "ENG", weeklyWageEur = 2_530L,
                contractUntilSeasonYear = 2028,
            ),
            currentSeasonYear = seasonYear,
        )
        assertEquals("scout-3", imported.id)
        assertEquals(3, imported.scoutLevel)
        assertEquals(StaffSpecialty.DEFENDERS, imported.specialty)
        assertEquals("ENG", imported.regionCode)
        assertTrue(ScoutQualityBands.isQualityInBand(3, imported.quality))
        assertEquals(2_530L, imported.toScoutState()!!.weeklyWageEur)
    }

    // ------------------------------------------------------------------
    // Efeitos em agregado: staff melhor melhora o sistema ligado
    // ------------------------------------------------------------------

    private fun seasonSum(baseMilli: Int, multiplierMilli: Int, weeks: Int = 52): Int =
        (1..weeks).sumOf { StaffEngine.adjustedDevelopmentMilli(baseMilli, multiplierMilli) }

    @Test
    fun `auxiliar melhor melhora plano familiaridade e coesao na temporada`() {
        for (multiplier in listOf(
            StaffEngine::assistantPlanQualityMilli,
            StaffEngine::assistantFamiliarityGainMilli,
            StaffEngine::assistantCohesionGainMilli,
        )) {
            assertEquals(1000, multiplier(60))
            val elite = seasonSum(100, multiplier(90))
            val neutral = seasonSum(100, multiplier(60))
            val vacant = seasonSum(100, multiplier(StaffEngine.VACANT_QUALITY))
            assertTrue(elite > neutral)
            assertTrue(neutral > vacant)
        }
        // Declínio de veterano encolhe com auxiliar melhor, não cresce.
        val declineElite = StaffEngine.adjustedDevelopmentMilli(
            -100, StaffEngine.assistantPlanQualityMilli(90),
        )
        val declineWeak = StaffEngine.adjustedDevelopmentMilli(
            -100, StaffEngine.assistantPlanQualityMilli(40),
        )
        assertTrue(declineElite > declineWeak)
    }

    @Test
    fun `preparador melhor reduz fadiga e risco de lesao de treino no elenco`() {
        // 25 jogadores x 52 semanas com risco-base de 30 milésimos/semana.
        fun expectedInjuriesMilli(fitnessQuality: Int): Int =
            StaffEngine.adjustedTrainingInjuryRiskMilli(30, fitnessQuality) * 25 * 52
        assertTrue(expectedInjuriesMilli(90) < expectedInjuriesMilli(60))
        assertTrue(expectedInjuriesMilli(60) < expectedInjuriesMilli(35))
        assertTrue(
            StaffEngine.fitnessFatigueDeltaMilli(90) <
                StaffEngine.fitnessFatigueDeltaMilli(60),
        )
        assertTrue(
            StaffEngine.fitnessLoadToleranceMilli(90) >
                StaffEngine.fitnessLoadToleranceMilli(60),
        )
        assertTrue(StaffEngine.fitnessDailyRecoveryBonusMilli(90) > 0)
        assertTrue(StaffEngine.fitnessDailyRecoveryBonusMilli(35) < 0)
        assertEquals(0, StaffEngine.fitnessDailyRecoveryBonusMilli(60))
    }

    @Test
    fun `medico melhor encurta lesao acelera recuperacao e melhora retorno`() {
        assertEquals(60, StaffEngine.adjustedInjuryDays(60, 60))
        assertTrue(StaffEngine.adjustedInjuryDays(60, 90) < 60)
        assertTrue(StaffEngine.adjustedInjuryDays(60, 35) > 60)
        // Depois de 20 dias de tratamento de uma lesão de 60 dias.
        val elite = StaffEngine.injuryDaysRemainingAfter(60, 20, 90)
        val neutral = StaffEngine.injuryDaysRemainingAfter(60, 20, 60)
        val vacant = StaffEngine.injuryDaysRemainingAfter(60, 20, 35)
        assertEquals(40, neutral)
        assertTrue(elite < neutral)
        assertTrue(neutral < vacant)
        assertTrue(StaffEngine.medicalReturnFitnessBonus(90) > 0)
        assertEquals(0, StaffEngine.medicalReturnFitnessBonus(60))
        assertTrue(StaffEngine.medicalReturnFitnessBonus(35) < 0)
    }

    @Test
    fun `treinador de goleiros e diretor de base melhores desenvolvem mais`() {
        assertTrue(
            seasonSum(80, StaffEngine.goalkeeperDevelopmentMilli(90)) >
                seasonSum(80, StaffEngine.goalkeeperDevelopmentMilli(60)),
        )
        assertTrue(
            seasonSum(80, StaffEngine.goalkeeperDevelopmentMilli(60)) >
                seasonSum(80, StaffEngine.goalkeeperDevelopmentMilli(35)),
        )
        assertTrue(
            seasonSum(90, StaffEngine.academyYouthDevelopmentMilli(90)) >
                seasonSum(90, StaffEngine.academyYouthDevelopmentMilli(60)),
        )
        assertTrue(
            StaffEngine.academyPotentialRealizationMilli(90) >
                StaffEngine.academyPotentialRealizationMilli(60),
        )
        // Fornada: média de potencial sobe com diretor bom, cai com vaga aberta.
        assertEquals(1800, StaffEngine.academyIntakePotentialDeltaMilli(90))
        assertEquals(0, StaffEngine.academyIntakePotentialDeltaMilli(60))
        assertTrue(StaffEngine.academyIntakePotentialDeltaMilli(35) < 0)
    }

    @Test
    fun `olheiro melhor observa mais rapido e com mais precisao`() {
        val level5 = StaffEngine.scoutDaysToKnowledge(5)
        val level3 = StaffEngine.scoutDaysToKnowledge(3)
        val level1 = StaffEngine.scoutDaysToKnowledge(1)
        assertTrue(level5 < level3)
        assertTrue(level3 < level1)
        assertTrue(
            StaffEngine.scoutDailyKnowledgeGain(
                3, ScoutSpecialty.ATTACKERS,
                specialtyMatchesTarget = true, regionMatchesMission = true,
                scoutRegionIsWorld = false,
            ) > StaffEngine.scoutDailyKnowledgeGain(
                3, ScoutSpecialty.GENERAL,
                specialtyMatchesTarget = false, regionMatchesMission = true,
                scoutRegionIsWorld = false,
            ),
        )
        assertTrue(
            StaffEngine.scoutDailyObservationCapacity(5) >
                StaffEngine.scoutDailyObservationCapacity(1),
        )
    }

    @Test
    fun `efeitos do clube somam especialidade e cobram vaga aberta`() {
        fun clubState(assistantSpecialty: StaffSpecialty): StaffState {
            val members = listOf(
                member("a-1", StaffRole.ASSISTANT, quality = 80, specialty = assistantSpecialty),
                member("f-1", StaffRole.FITNESS_COACH, quality = 80),
                member("m-1", StaffRole.MEDICAL, quality = 80),
                member("g-1", StaffRole.GOALKEEPER_COACH, quality = 80),
                member("d-1", StaffRole.ACADEMY_DIRECTOR, quality = 80),
                member("s-1", StaffRole.SCOUT, quality = 77),
            )
            return StaffState(members = members.associateBy { it.id })
        }
        val tactical = StaffEngine.effectsFor(clubState(StaffSpecialty.TACTICAL), club)
        val manager = StaffEngine.effectsFor(clubState(StaffSpecialty.MAN_MANAGEMENT), club)
        val general = StaffEngine.effectsFor(clubState(StaffSpecialty.GENERAL), club)
        assertTrue(tactical.assistantFamiliarityGainMilli > general.assistantFamiliarityGainMilli)
        assertTrue(general.assistantFamiliarityGainMilli > manager.assistantFamiliarityGainMilli)
        assertTrue(manager.assistantCohesionGainMilli > general.assistantCohesionGainMilli)
        assertEquals(1, tactical.scoutCount)
        assertEquals(4, tactical.bestScoutLevel)
        assertEquals(6, tactical.scoutDailyObservationCapacity)

        val vacant = StaffEngine.effectsFor(StaffState(), club)
        assertEquals(StaffEngine.VACANT_QUALITY, vacant.assistantQuality)
        assertTrue(vacant.assistantPlanQualityMilli < 1000)
        assertTrue(vacant.medicalRecoverySpeedMilli < 1000)
        assertTrue(vacant.fitnessTrainingInjuryRiskMilli > 1000)
        assertEquals(0, vacant.scoutCount)
        assertEquals(0, vacant.bestScoutLevel)
    }

    @Test
    fun `comissao elite vence comissao fraca em todos os canais`() {
        fun fullStaff(clubId: ClubId, quality: Int): List<StaffMember> = listOf(
            member("a-${clubId.value}", StaffRole.ASSISTANT, quality, clubId),
            member("f-${clubId.value}", StaffRole.FITNESS_COACH, quality, clubId),
            member("m-${clubId.value}", StaffRole.MEDICAL, quality, clubId),
            member("g-${clubId.value}", StaffRole.GOALKEEPER_COACH, quality, clubId),
            member("d-${clubId.value}", StaffRole.ACADEMY_DIRECTOR, quality, clubId),
        )
        val state = StaffState(
            members = (fullStaff(club, 90) + fullStaff(otherClub, 45))
                .associateBy { it.id },
        )
        val elite = StaffEngine.effectsFor(state, club)
        val weak = StaffEngine.effectsFor(state, otherClub)
        assertTrue(elite.assistantPlanQualityMilli > weak.assistantPlanQualityMilli)
        assertTrue(elite.assistantFamiliarityGainMilli > weak.assistantFamiliarityGainMilli)
        assertTrue(elite.assistantCohesionGainMilli > weak.assistantCohesionGainMilli)
        assertTrue(elite.fitnessLoadToleranceMilli > weak.fitnessLoadToleranceMilli)
        assertTrue(elite.fitnessFatigueDeltaMilli < weak.fitnessFatigueDeltaMilli)
        assertTrue(
            elite.fitnessDailyRecoveryBonusMilli > weak.fitnessDailyRecoveryBonusMilli,
        )
        assertTrue(
            elite.fitnessTrainingInjuryRiskMilli < weak.fitnessTrainingInjuryRiskMilli,
        )
        assertTrue(elite.medicalRecoverySpeedMilli > weak.medicalRecoverySpeedMilli)
        assertTrue(elite.medicalInjuryDaysMilli < weak.medicalInjuryDaysMilli)
        assertTrue(elite.medicalReturnFitnessBonus > weak.medicalReturnFitnessBonus)
        assertTrue(elite.goalkeeperDevelopmentMilli > weak.goalkeeperDevelopmentMilli)
        assertTrue(
            elite.academyYouthDevelopmentMilli > weak.academyYouthDevelopmentMilli,
        )
        assertTrue(
            elite.academyPotentialRealizationMilli >
                weak.academyPotentialRealizationMilli,
        )
        assertTrue(
            elite.academyIntakePotentialDeltaMilli >
                weak.academyIntakePotentialDeltaMilli,
        )
    }

    // ------------------------------------------------------------------
    // Expiração
    // ------------------------------------------------------------------

    @Test
    fun `expiracao remove vencidos com evento e e idempotente`() {
        val members = listOf(
            member("old-1", StaffRole.ASSISTANT, wageEur = 3_000L, untilSeasonYear = 2026),
            member("cur-1", StaffRole.MEDICAL, wageEur = 2_000L, untilSeasonYear = 2027),
            member("new-1", StaffRole.FITNESS_COACH, wageEur = 2_500L, untilSeasonYear = 2029),
        )
        val state = StaffState(members = members.associateBy { it.id })
        assertEquals(
            listOf("cur-1"),
            StaffEngine.contractsExpiringIn(state, 2027).map { it.id },
        )

        val result = StaffEngine.expireContracts(state, seasonYear, epochDay)
        assertEquals(1, result.events.size)
        val event = result.events.first()
        assertEquals("old-1", event.staffId)
        assertEquals(StaffRole.ASSISTANT, event.role)
        assertEquals(2026, event.contractUntilSeasonYear)
        assertEquals(2027, event.expiredInSeasonYear)
        assertEquals(3_000L, result.weeklyCostRemovedEur)
        assertNull(result.state.memberInRole(club, StaffRole.ASSISTANT))
        assertTrue(result.state.memberInRole(club, StaffRole.MEDICAL) != null)

        val repeated = StaffEngine.expireContracts(result.state, seasonYear, epochDay)
        assertTrue(repeated.events.isEmpty())
        assertEquals(result.state, repeated.state)
    }

    // ------------------------------------------------------------------
    // CPU
    // ------------------------------------------------------------------

    private fun cpuContext(
        atEpochDay: Long = epochDay,
        reputation: Int = 70,
        budgetInput: StaffBudgetInput = budget(),
    ) = StaffEngine.CpuStaffContext(
        clubId = club,
        reputation = reputation,
        seasonYear = seasonYear,
        epochDay = atEpochDay,
        seed = 123L,
        budget = budgetInput,
        regionCode = "BRA",
    )

    private fun fullStaffState(
        assistantQuality: Int = 75,
        fitnessQuality: Int = 75,
        assistantUntil: Int = 2030,
    ): StaffState {
        fun paid(id: String, role: StaffRole, quality: Int, until: Int = 2030) = member(
            id, role, quality = quality, untilSeasonYear = until,
            wageEur = StaffEngine.referenceWeeklyWageEur(
                role, quality,
                scoutLevel = if (role.isScout) {
                    ScoutQualityBands.levelForQuality(quality)
                } else {
                    null
                },
                regionCode = if (role.isScout) "BRA" else null,
            ),
        )
        val members = listOf(
            paid("a-1", StaffRole.ASSISTANT, assistantQuality, assistantUntil),
            paid("f-1", StaffRole.FITNESS_COACH, fitnessQuality),
            paid("m-1", StaffRole.MEDICAL, 75),
            paid("g-1", StaffRole.GOALKEEPER_COACH, 75),
            paid("d-1", StaffRole.ACADEMY_DIRECTOR, 75),
            paid("s-1", StaffRole.SCOUT, 60),
            paid("s-2", StaffRole.SCOUT, 60),
            paid("s-3", StaffRole.SCOUT, 60),
        )
        return StaffState(members = members.associateBy { it.id })
    }

    @Test
    fun `cpu preenche vaga sem furar orcamento nem margem`() {
        val context = cpuContext(
            budgetInput = budget(availableEur = 60_000L, marginWeeklyEur = 30_000L),
        )
        val plan = StaffEngine.planCpuStaff(StaffState(), context)
        assertTrue(plan.actions.isNotEmpty())
        assertTrue(plan.actions.size <= 2)
        assertTrue(plan.projectedBudgetSpendEur <= 60_000L)
        assertTrue(plan.projectedWeeklyCostEur <= 30_000L)

        val applied = success(StaffEngine.applyCpuStaffPlan(StaffState(), plan, context))
        assertEquals(plan.actions.size, applied.state.membersOf(club).size)
        assertEquals(
            plan.projectedWeeklyCostEur,
            StaffEngine.weeklyCostEur(applied.state, club),
        )
        assertEquals(
            epochDay,
            applied.state.clubMemory.getValue(club).lastCpuReviewEpochDay,
        )
    }

    @Test
    fun `cpu sem dinheiro nao contrata e plano vazio aplica sem mutar membros`() {
        val context = cpuContext(
            budgetInput = budget(availableEur = 0L, marginWeeklyEur = 100L),
        )
        val plan = StaffEngine.planCpuStaff(StaffState(), context)
        assertTrue(plan.actions.isEmpty())
        assertEquals(0L, plan.projectedBudgetSpendEur)
        val applied = success(StaffEngine.applyCpuStaffPlan(StaffState(), plan, context))
        assertTrue(applied.state.members.isEmpty())
        assertTrue(applied.effects.isEmpty())
    }

    @Test
    fun `cpu nao troca staff toda semana cooldown de revisao e de troca`() {
        // Auxiliar e preparador fracos para a reputação 70 (alvo 73).
        var state = fullStaffState(assistantQuality = 40, fitnessQuality = 45)

        val firstPlan = StaffEngine.planCpuStaff(state, cpuContext())
        assertEquals(2, firstPlan.actions.size)
        assertTrue(firstPlan.actions.first() is StaffEngine.CpuStaffAction.Fire)
        assertTrue(firstPlan.actions.last() is StaffEngine.CpuStaffAction.Hire)
        state = success(
            StaffEngine.applyCpuStaffPlan(state, firstPlan, cpuContext()),
        ).state
        val newAssistant = state.memberInRole(club, StaffRole.ASSISTANT)!!
        assertTrue(newAssistant.quality >= 50)
        assertEquals(1, state.clubMemory.getValue(club).cpuChangesInSeason)

        // Semanas seguintes: cooldown de revisão segura qualquer troca,
        // mesmo com o preparador ainda fraco.
        for (days in listOf(7L, 14L, 21L)) {
            val context = cpuContext(atEpochDay = epochDay + days)
            val plan = StaffEngine.planCpuStaff(state, context)
            assertTrue("dia +$days deveria ser cooldown", plan.actions.isEmpty())
            state = success(StaffEngine.applyCpuStaffPlan(state, plan, context)).state
        }
        // Revisão liberada aos 28 dias, mas troca só depois de 56.
        val day35 = cpuContext(atEpochDay = epochDay + 35L)
        val plan35 = StaffEngine.planCpuStaff(state, day35)
        assertTrue(plan35.actions.isEmpty())
        state = success(StaffEngine.applyCpuStaffPlan(state, plan35, day35)).state

        val day63 = cpuContext(atEpochDay = epochDay + 63L)
        val plan63 = StaffEngine.planCpuStaff(state, day63)
        assertEquals(2, plan63.actions.size)
        state = success(StaffEngine.applyCpuStaffPlan(state, plan63, day63)).state
        assertTrue(state.memberInRole(club, StaffRole.FITNESS_COACH)!!.quality >= 55)
        assertEquals(2, state.clubMemory.getValue(club).cpuChangesInSeason)
    }

    @Test
    fun `cpu renova quem esta na ultima temporada e segue no nivel`() {
        val state = fullStaffState(assistantQuality = 78, assistantUntil = seasonYear)
        val plan = StaffEngine.planCpuStaff(state, cpuContext())
        assertEquals(1, plan.actions.size)
        val renew = plan.actions.first() as StaffEngine.CpuStaffAction.Renew
        assertEquals("a-1", renew.staffId)

        val applied = success(StaffEngine.applyCpuStaffPlan(state, plan, cpuContext()))
        assertEquals(
            seasonYear + 2,
            applied.state.memberInRole(club, StaffRole.ASSISTANT)!!
                .contractUntilSeasonYear,
        )
        // Renovação não conta como troca no teto anti-churn.
        assertEquals(0, applied.state.clubMemory.getValue(club).cpuChangesInSeason)
    }

    @Test
    fun `cpu com comissao no nivel nao mexe em nada`() {
        val state = fullStaffState(assistantQuality = 80, fitnessQuality = 80)
        val plan = StaffEngine.planCpuStaff(state, cpuContext())
        assertTrue(plan.actions.isEmpty())
        assertEquals(
            StaffEngine.weeklyCostEur(state, club),
            plan.projectedWeeklyCostEur,
        )
    }

    @Test
    fun `plano da cpu aplicado com orcamento menor falha sem mutar`() {
        val richContext = cpuContext()
        val plan = StaffEngine.planCpuStaff(StaffState(), richContext)
        assertTrue(plan.actions.isNotEmpty())
        val poorContext = cpuContext(
            budgetInput = budget(availableEur = 0L, marginWeeklyEur = 0L),
        )
        val error = failure(
            StaffEngine.applyCpuStaffPlan(StaffState(), plan, poorContext),
        )
        assertTrue(
            error is StaffError.InsufficientBudget ||
                error is StaffError.InsufficientWageMargin,
        )
    }
}
