package com.kaiser.promanager.core.tactics

import com.kaiser.promanager.core.match.MatchEngine
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.Formation
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.RoleInstruction
import com.kaiser.promanager.core.model.SetPieceDuty
import com.kaiser.promanager.core.model.SuspensionState
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.rng.DeterministicRng
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TacticsEngineTest {

    private val clubA = ClubId(1L)
    private val clubB = ClubId(2L)
    private val competition = CompetitionId(10L)

    private val squadPositions = listOf(
        Position.GK, Position.GK, Position.GK,
        Position.RB, Position.RB, Position.CB, Position.CB, Position.CB,
        Position.CB, Position.LB, Position.LB,
        Position.DM, Position.DM, Position.CM, Position.CM, Position.CM,
        Position.AM, Position.RM, Position.LM,
        Position.RW, Position.RW, Position.LW, Position.LW,
        Position.ST, Position.ST, Position.CF,
    )

    private fun base(clubId: ClubId, index: Int, position: Position): PlayerBase {
        val id = PlayerId(clubId.value * 100L + index + 1L)
        val level = 70 + (index % 9)
        return PlayerBase(
            id = id,
            name = "Jogador ${id.value}",
            age = 24,
            nationalityCode = "BRA",
            clubId = clubId,
            primaryPosition = position,
            secondaryPositions = when (position) {
                Position.RB -> setOf(Position.RWB)
                Position.LB -> setOf(Position.LWB)
                Position.CM -> setOf(Position.DM)
                Position.RW -> setOf(Position.RM)
                Position.LW -> setOf(Position.LM)
                else -> emptySet()
            },
            overall = level,
            potential = level + 3,
            marketValueEur = 5_000_000L,
            weeklyWageEur = 20_000L,
            attributes = PlayerAttributes(
                technical = TechnicalAttributes(
                    finishing = level, passing = level, dribbling = level,
                    tackling = level, heading = level, crossing = level,
                    technique = level,
                ),
                physical = PhysicalAttributes(
                    pace = level, stamina = level, strength = level,
                    agility = level, jumping = level,
                ),
                mental = MentalAttributes(
                    vision = level, positioning = level, composure = level,
                    workRate = level, leadership = level,
                    decisionMaking = level,
                ),
                goalkeeper = if (position == Position.GK) {
                    GoalkeeperAttributes(level, level, level, level, level)
                } else {
                    null
                },
            ),
        )
    }

    private fun career(
        mutate: (PlayerId, PlayerCareerState) -> PlayerCareerState = { _, s -> s },
    ): Pair<CareerState, Map<PlayerId, PlayerBase>> {
        val bases = mutableMapOf<PlayerId, PlayerBase>()
        val players = mutableMapOf<PlayerId, PlayerCareerState>()
        for (clubId in listOf(clubA, clubB)) {
            squadPositions.forEachIndexed { index, position ->
                val playerBase = base(clubId, index, position)
                bases[playerBase.id] = playerBase
                val state = PlayerCareerState(
                    playerId = playerBase.id,
                    clubId = clubId,
                    currentOverall = playerBase.overall,
                    currentPotential = playerBase.potential,
                    fitness = 92,
                    morale = 60,
                    form = 60,
                )
                players[playerBase.id] = mutate(playerBase.id, state)
            }
        }
        val career = CareerState(
            careerId = "teste-taticas",
            managerName = "Treinador",
            currentClubId = clubA,
            seasonYear = 2027,
            currentDayIndex = 0,
            players = players,
            clubs = mapOf(
                clubA to ClubCareerState(
                    clubId = clubA,
                    balanceEur = 10_000_000L,
                    tacticalPresetId = TacticalPresets.HIGH_PRESS.id,
                    cohesion = 60,
                    presetFamiliarity = mapOf(
                        TacticalPresets.HIGH_PRESS.id to 80,
                        TacticalPresets.POSSESSION.id to 45,
                    ),
                ),
                clubB to ClubCareerState(
                    clubId = clubB,
                    balanceEur = 10_000_000L,
                ),
            ),
            rng = DeterministicRng(42L).snapshot(),
        )
        return career to bases
    }

    private fun success(result: TacticsResult): TacticsResult.Success {
        assertTrue("esperava sucesso, veio $result", result is TacticsResult.Success)
        return result as TacticsResult.Success
    }

    private fun failure(result: TacticsResult): TacticsError {
        assertTrue("esperava falha, veio $result", result is TacticsResult.Failure)
        return (result as TacticsResult.Failure).error
    }

    private fun delegated(
        career: CareerState,
        bases: Map<PlayerId, PlayerBase>,
        clubId: ClubId = clubA,
    ): CareerState = success(
        TacticsEngine.apply(
            career, bases,
            TacticsCommand.DelegateToAssistant(clubId),
            competition,
        ),
    ).career

    @Test
    fun auxiliarMontaXiCompletoComCapitaoCobradoresEBancoComGoleiro() {
        val (career, bases) = career()
        val result = success(
            TacticsEngine.apply(
                career, bases,
                TacticsCommand.DelegateToAssistant(clubA),
                competition,
            ),
        )
        val tactics = result.career.tactics.getValue(clubA)
        assertEquals(11, tactics.starters.size)
        assertEquals(Formation.F_4_3_3, tactics.formation)
        assertEquals(9, tactics.bench.size)
        assertTrue(tactics.assistantManaged)
        assertNotNull(tactics.captainId)
        assertTrue(tactics.starters.any { it.playerId == tactics.captainId })
        assertEquals(3, tactics.setPieceTakers.size)
        assertTrue(
            tactics.setPieceTakers.values.all { taker ->
                tactics.starters.any { it.playerId == taker }
            },
        )
        assertTrue(
            tactics.bench.any { bases.getValue(it).primaryPosition == Position.GK },
        )
        assertTrue(result.explanations.isNotEmpty())
    }

    @Test
    fun auxiliarNuncaEscalaLesionadoNemSuspensoNaCompeticao() {
        val starId = PlayerId(124L) // ST do clube A
        val keeperId = PlayerId(101L)
        val (career, bases) = career { playerId, state ->
            when (playerId) {
                starId -> state.copy(
                    currentOverall = 92,
                    injury = InjuryState("lesão muscular", daysRemaining = 14),
                )
                keeperId -> state.copy(
                    currentOverall = 92,
                    suspensions = listOf(
                        SuspensionState(competition, 1, 0, "expulsão"),
                    ),
                )
                else -> state
            }
        }
        val tactics = delegated(career, bases).tactics.getValue(clubA)
        val related = tactics.starters.map { it.playerId } + tactics.bench
        assertTrue(starId !in related)
        assertTrue(keeperId !in related)
    }

    @Test
    fun comandoInvalidoNaoMutaCarreira() {
        val (career, bases) = career()
        val withLineup = delegated(career, bases)
        val tactics = withLineup.tactics.getValue(clubA)
        val duplicated = tactics.starters.mapIndexed { index, slot ->
            if (index == 1) slot.copy(playerId = tactics.starters[0].playerId) else slot
        }
        val error = failure(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetLineup(clubA, duplicated, tactics.bench),
                competition,
            ),
        )
        assertTrue(error is TacticsError.DuplicatePlayer)
        // A carreira original segue intacta (comando não muta em falha).
        assertEquals(tactics, withLineup.tactics.getValue(clubA))
    }

    @Test
    fun lesionadoESuspensoBloqueiamComCompeticaoEAvisamSemEla() {
        val injuredId = PlayerId(124L)
        val (career, bases) = career { playerId, state ->
            if (playerId == injuredId) {
                state.copy(injury = InjuryState("torção", daysRemaining = 7))
            } else {
                state
            }
        }
        val withLineup = delegated(career, bases)
        val tactics = withLineup.tactics.getValue(clubA)
        val starters = tactics.starters.map { slot ->
            if (slot.position == Position.ST) slot.copy(playerId = injuredId) else slot
        }
        val bench = tactics.bench.filter { it != injuredId }
        val error = failure(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetLineup(clubA, starters, bench),
                competition,
            ),
        )
        assertTrue(error is TacticsError.InjuredPlayer)
        val planning = success(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetLineup(clubA, starters, bench),
                competitionId = null,
            ),
        )
        assertTrue(planning.warnings.any { it.contains("lesionado") })
    }

    @Test
    fun bancoAcimaDoLimiteCapitaoForaDoXiEPosicaoImpossivelSaoErros() {
        val (career, bases) = career()
        val withLineup = delegated(career, bases)
        val tactics = withLineup.tactics.getValue(clubA)
        val extra = career.players.values
            .filter { it.clubId == clubA }
            .map { it.playerId }
            .filter { id ->
                tactics.starters.none { it.playerId == id } && id !in tactics.bench
            }
        val benchError = failure(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetBench(clubA, tactics.bench + extra.first()),
                competition,
            ),
        )
        assertTrue(benchError is TacticsError.BenchTooLarge)

        val captainError = failure(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetCaptain(clubA, tactics.bench.first()),
                competition,
            ),
        )
        assertTrue(captainError is TacticsError.NotInStartingXi)

        val keeperInAttack = tactics.starters.map { slot ->
            if (slot.position == Position.ST) {
                slot.copy(playerId = tactics.bench.first {
                    bases.getValue(it).primaryPosition == Position.GK
                })
            } else {
                slot
            }
        }
        val positionError = failure(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetLineup(
                    clubA, keeperInAttack,
                    tactics.bench.filter { id ->
                        keeperInAttack.none { it.playerId == id }
                    },
                ),
                competition,
            ),
        )
        assertTrue(positionError is TacticsError.ImpossiblePosition)
    }

    @Test
    fun instrucaoNaoSuportadaPeloPresetOuFuncaoEhErroTipado() {
        val (career, bases) = career()
        // Clube B está no preset equilibrado (pressão neutra): PRESS_MORE
        // exige preset de pressão.
        val withLineup = delegated(career, bases, clubB)
        val tactics = withLineup.tactics.getValue(clubB)
        val striker = tactics.starters.first { it.position == Position.ST }
        val error = failure(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetInstruction(
                    clubB, striker.playerId, RoleInstruction.PRESS_MORE,
                ),
                competition,
            ),
        )
        assertTrue(error is TacticsError.UnsupportedInstruction)
        val ok = success(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetInstruction(
                    clubB, striker.playerId, RoleInstruction.ROAM,
                ),
                competition,
            ),
        )
        assertEquals(
            RoleInstruction.ROAM,
            ok.career.tactics.getValue(clubB).slotOf(striker.playerId)?.instruction,
        )
    }

    @Test
    fun trocaDePresetReaproveitaFamiliaridadeELimpaInstrucaoIncompativel() {
        val (career, bases) = career()
        var current = delegated(career, bases)
        val tactics = current.tactics.getValue(clubA)
        val winger = tactics.starters.first {
            it.position == Position.RW || it.position == Position.LW
        }
        current = success(
            TacticsEngine.apply(
                current, bases,
                TacticsCommand.SetInstruction(
                    clubA, winger.playerId, RoleInstruction.PRESS_MORE,
                ),
                competition,
            ),
        ).career
        val result = success(
            TacticsEngine.apply(
                current, bases,
                TacticsCommand.SetPreset(clubA, TacticalPresets.LOW_BLOCK.id),
                competition,
            ),
        )
        assertEquals(
            TacticalPresets.LOW_BLOCK.id,
            result.career.clubs.getValue(clubA).tacticalPresetId,
        )
        assertEquals(
            RoleInstruction.DEFAULT,
            result.career.tactics.getValue(clubA)
                .slotOf(winger.playerId)?.instruction,
        )
        assertTrue(result.warnings.any { it.contains("instrução") })
        assertTrue(
            result.explanations.any { it.contains("familiaridade") },
        )
    }

    @Test
    fun trocaDeFormacaoReencaixaMesmosJogadores() {
        val (career, bases) = career()
        val withLineup = delegated(career, bases)
        val before = withLineup.tactics.getValue(clubA)
        val result = success(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetFormation(clubA, Formation.F_5_3_2),
                competition,
            ),
        )
        val after = result.career.tactics.getValue(clubA)
        assertEquals(Formation.F_5_3_2, after.formation)
        assertEquals(11, after.starters.size)
        assertEquals(
            before.starters.map { it.playerId }.toSet(),
            after.starters.map { it.playerId }.toSet(),
        )
        assertEquals(
            Formation.F_5_3_2.slots.groupingBy { it }.eachCount(),
            after.starters.map { it.position }.groupingBy { it }.eachCount(),
        )
    }

    @Test
    fun partidaRespeitaEscolhaManualValidaEReparaLesaoDeUltimaHora() {
        val (career, bases) = career()
        var current = delegated(career, bases)
        val tactics = current.tactics.getValue(clubA)
        // Torna manual sem mudar ninguém.
        current = success(
            TacticsEngine.apply(
                current, bases,
                TacticsCommand.SetLineup(clubA, tactics.starters, tactics.bench),
                competition,
            ),
        ).career
        val respected = TacticsEngine.ensureForMatch(
            current, bases, clubA, competition,
        )
        assertTrue(respected is MatchLineupResult.Success)
        val respectedLineup = (respected as MatchLineupResult.Success).lineup
        assertEquals(false, respectedLineup.repaired)
        assertEquals(
            tactics.starters.map { it.playerId },
            respectedLineup.team.starters.map { it.playerId },
        )
        assertEquals(tactics.captainId, respectedLineup.team.captainId)
        assertEquals(tactics.setPieceTakers, respectedLineup.team.setPieceTakers)

        // Lesão de última hora num titular: repara só o necessário.
        val injuredStarter = tactics.starters.first { it.position == Position.ST }
        val hurt = current.copy(
            players = current.players + (
                injuredStarter.playerId to current.players
                    .getValue(injuredStarter.playerId)
                    .copy(injury = InjuryState("muscular", daysRemaining = 10))
                ),
        )
        val repaired = TacticsEngine.ensureForMatch(
            hurt, bases, clubA, competition,
        )
        assertTrue(repaired is MatchLineupResult.Success)
        val repairedLineup = (repaired as MatchLineupResult.Success).lineup
        assertTrue(repairedLineup.repaired)
        assertEquals(11, repairedLineup.team.starters.size)
        assertTrue(
            repairedLineup.team.starters.none {
                it.playerId == injuredStarter.playerId
            },
        )
        val kept = tactics.starters.map { it.playerId }
            .filter { it != injuredStarter.playerId }
        assertTrue(
            kept.all { id ->
                repairedLineup.team.starters.any { it.playerId == id }
            },
        )
        // O reparo fica gravado na carreira devolvida.
        assertTrue(
            repairedLineup.career.tactics.getValue(clubA).starters
                .none { it.playerId == injuredStarter.playerId },
        )
    }

    @Test
    fun semOnzeDisponiveisFalhaSemInventarJogador() {
        val (career, bases) = career { playerId, state ->
            if (state.clubId == clubA && playerId.value % 2L == 0L) {
                state.copy(injury = InjuryState("muscular", daysRemaining = 5))
            } else {
                state
            }
        }
        // Metade do elenco fora ainda deixa 13; derruba mais alguns.
        val worse = career.copy(
            players = career.players.mapValues { (playerId, state) ->
                if (state.clubId == clubA && playerId.value > 110L) {
                    state.copy(injury = InjuryState("muscular", daysRemaining = 5))
                } else {
                    state
                }
            },
        )
        val result = TacticsEngine.ensureForMatch(
            worse, bases, clubA, competition,
        )
        assertTrue(result is MatchLineupResult.Failure)
        assertTrue(
            (result as MatchLineupResult.Failure).error
                is TacticsError.InsufficientPlayers,
        )
    }

    @Test
    fun leituraEmAbasEPerfilRespeitaInformacaoPermitida() {
        val (career, bases) = career()
        val withLineup = delegated(career, bases)
        val screen = TacticsReadModel.tacticsScreen(
            withLineup, bases, emptyMap(), clubA, competition,
        )
        assertNotNull(screen)
        assertEquals(TacticsTab.values().toList(), screen!!.tabs)
        assertEquals(11, screen.starters.size)
        assertEquals(80, screen.presetFamiliarity)
        assertTrue(screen.isReadyForMatch)

        val squad = TacticsReadModel.squadScreen(
            withLineup, bases, emptyMap(), clubA,
            selectedPlayerId = PlayerId(124L),
            competitionId = competition,
        )
        assertEquals(squadPositions.size, squad.rows.size)
        val ownProfile = squad.selectedProfile
        assertNotNull(ownProfile)
        assertTrue(ownProfile!!.ownClub)
        assertNotNull(ownProfile.potential)
        assertNotNull(ownProfile.attributes)
        assertNull(ownProfile.estimatedPotential)

        // Jogador do clube B visto do clube A: overall exato, resto faixa.
        val otherProfile = TacticsReadModel.profile(
            withLineup, bases, emptyMap(), clubA, PlayerId(224L),
        )
        assertNotNull(otherProfile)
        assertEquals(
            withLineup.players.getValue(PlayerId(224L)).currentOverall,
            otherProfile!!.overall,
        )
        assertNull(otherProfile.potential)
        assertNull(otherProfile.attributes)
        assertNull(otherProfile.morale)
        assertNotNull(otherProfile.estimatedPotential)
        assertNotNull(otherProfile.estimatedAttributes)

        val comparison = TacticsReadModel.compare(
            withLineup, bases, emptyMap(), clubA,
            PlayerId(124L), PlayerId(224L),
        )
        assertNotNull(comparison)
        assertNotNull(comparison!!.left.potential)
        assertNull(comparison.right.potential)
    }

    @Test
    fun capitaoInstrucaoECobradorPesamNaForcaDoMotor() {
        val (career, bases) = career()
        val withLineup = delegated(career, bases)
        val lineup = (
            TacticsEngine.ensureForMatch(withLineup, bases, clubA, competition)
                as MatchLineupResult.Success
            ).lineup
        val plain = lineup.team.copy(
            captainId = null,
            setPieceTakers = emptyMap(),
            roleInstructions = emptyMap(),
        )
        val instructed = lineup.team.copy(
            roleInstructions = lineup.team.starters
                .filter { it.assignedPosition.line.name == "ATTACK" }
                .associate { it.playerId to RoleInstruction.ATTACKING },
        )
        val plainStrength = MatchEngine.strengthOf(plain)
        val instructedStrength = MatchEngine.strengthOf(instructed)
        assertTrue(instructedStrength.attack > plainStrength.attack)
        assertTrue(instructedStrength.defence < plainStrength.defence)
        // Cobrador designado entra na entrada do motor.
        assertEquals(
            lineup.team.setPieceTakers[SetPieceDuty.PENALTY],
            withLineup.tactics.getValue(clubA)
                .setPieceTakers[SetPieceDuty.PENALTY],
        )
    }

    @Test
    fun saveV7PreservaTaticas() {
        val (career, bases) = career()
        val withLineup = delegated(career, bases)
        val encoded = SaveCodec.encode(withLineup)
        assertTrue(encoded.contains("schemaVersion=10"))
        val decoded = SaveCodec.decode(encoded)
        assertTrue(decoded is SaveDecodeResult.Success)
        val state = (decoded as SaveDecodeResult.Success).state
        assertEquals(withLineup.tactics, state.tactics)
        assertEquals(withLineup, state)
    }

    @Test
    fun linhaManualIncompletaEhCompletadaNaPartida() {
        val (career, bases) = career()
        val withLineup = delegated(career, bases)
        val tactics = withLineup.tactics.getValue(clubA)
        val partial = success(
            TacticsEngine.apply(
                withLineup, bases,
                TacticsCommand.SetLineup(
                    clubA, tactics.starters.take(9), tactics.bench,
                ),
                competition,
            ),
        )
        assertTrue(partial.warnings.any { it.contains("incompleto") })
        val lineup = TacticsEngine.ensureForMatch(
            partial.career, bases, clubA, competition,
        )
        assertTrue(lineup is MatchLineupResult.Success)
        assertEquals(
            11,
            (lineup as MatchLineupResult.Success).lineup.team.starters.size,
        )
    }
}
