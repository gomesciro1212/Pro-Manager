package com.kaiser.promanager.core.tactics

import com.kaiser.promanager.core.match.PlayerMatchInput
import com.kaiser.promanager.core.match.TeamMatchInput
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ClubTacticsState
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.Formation
import com.kaiser.promanager.core.model.LineupSlot
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.PlayingStyle
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.RoleInstruction
import com.kaiser.promanager.core.model.SetPieceDuty
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.text.PtBrFormat

/**
 * Táticas e escalação: comandos validados e auxiliar competente.
 *
 * Usuário e CPU passam exatamente pelas mesmas regras ([apply]); a CPU
 * normalmente só delega ao auxiliar ([TacticsCommand.DelegateToAssistant]),
 * que monta XI/banco/capitão/cobradores por overall, forma, moral, fadiga,
 * encaixe no preset e disponibilidade, explicando as escolhas relevantes.
 *
 * Comando inválido devolve erro tipado e **não muta** a carreira. Posição
 * fora da linha é aviso quando é improviso plausível e erro quando é
 * impossível (goleiro na linha, zagueiro de centroavante) sem o treinador
 * reconhecer explicitamente o improviso.
 *
 * Na hora da partida, [ensureForMatch] garante escalação válida: escolha
 * manual válida é respeitada; lesão/suspensão de última hora é reparada
 * pelo auxiliar preservando o resto; clube delegado é remontado com o
 * estado do dia. Trocar de preset não apaga familiaridade: o custo já
 * existente (familiaridade registrada por preset) continua valendo.
 */

sealed interface TacticsCommand {
    val clubId: ClubId

    data class SetPreset(
        override val clubId: ClubId,
        val presetId: String,
    ) : TacticsCommand

    data class SetFormation(
        override val clubId: ClubId,
        val formation: Formation,
    ) : TacticsCommand

    data class SetLineup(
        override val clubId: ClubId,
        val starters: List<LineupSlot>,
        val bench: List<PlayerId>,
        /** Reconhece improviso de posição impossível (ex.: zagueiro no ataque). */
        val acknowledgeOutOfPosition: Boolean = false,
    ) : TacticsCommand

    data class SetBench(
        override val clubId: ClubId,
        val bench: List<PlayerId>,
    ) : TacticsCommand

    data class SetCaptain(
        override val clubId: ClubId,
        val playerId: PlayerId?,
    ) : TacticsCommand

    data class SetSetPieceTaker(
        override val clubId: ClubId,
        val duty: SetPieceDuty,
        val playerId: PlayerId?,
    ) : TacticsCommand

    data class SetInstruction(
        override val clubId: ClubId,
        val playerId: PlayerId,
        val instruction: RoleInstruction,
    ) : TacticsCommand

    /** Entrega a escalação ao auxiliar (padrão da CPU). */
    data class DelegateToAssistant(
        override val clubId: ClubId,
    ) : TacticsCommand
}

sealed interface TacticsError {
    val message: String

    data class ClubNotFound(val clubId: ClubId) : TacticsError {
        override val message: String = "clube fora da carreira: ${clubId.value}"
    }

    data class UnknownPreset(val presetId: String) : TacticsError {
        override val message: String = "preset desconhecido: $presetId"
    }

    data class PlayerNotFound(val playerId: PlayerId) : TacticsError {
        override val message: String = "jogador sem base/estado: ${playerId.value}"
    }

    data class PlayerNotAtClub(val playerId: PlayerId, val clubId: ClubId) : TacticsError {
        override val message: String =
            "jogador ${playerId.value} não pertence ao clube ${clubId.value}"
    }

    data class DuplicatePlayer(val playerId: PlayerId) : TacticsError {
        override val message: String = "jogador duplicado na escalação: ${playerId.value}"
    }

    data class InjuredPlayer(val playerId: PlayerId) : TacticsError {
        override val message: String = "jogador lesionado não pode ser escalado: ${playerId.value}"
    }

    data class SuspendedPlayer(
        val playerId: PlayerId,
        val competitionId: CompetitionId,
    ) : TacticsError {
        override val message: String =
            "jogador suspenso nesta competição: ${playerId.value}"
    }

    data class BenchTooLarge(val size: Int, val limit: Int) : TacticsError {
        override val message: String = "banco com $size jogadores, limite é $limit"
    }

    data class LineupTooLarge(val size: Int) : TacticsError {
        override val message: String = "XI com $size jogadores, limite é 11"
    }

    data class FormationMismatch(val detail: String) : TacticsError {
        override val message: String = "vagas não batem com a formação: $detail"
    }

    data class ImpossiblePosition(
        val playerId: PlayerId,
        val position: Position,
    ) : TacticsError {
        override val message: String =
            "posição impossível sem reconhecer o improviso: ${playerId.value} em ${position.labelPt}"
    }

    data class NotInStartingXi(val playerId: PlayerId, val role: String) : TacticsError {
        override val message: String = "$role precisa estar no XI: ${playerId.value}"
    }

    data class UnsupportedInstruction(
        val playerId: PlayerId,
        val instruction: RoleInstruction,
        val reason: String,
    ) : TacticsError {
        override val message: String = "instrução não suportada: $reason"
    }

    data class InsufficientPlayers(val clubId: ClubId, val available: Int) : TacticsError {
        override val message: String =
            "clube ${clubId.value} com só $available jogadores disponíveis"
    }
}

sealed interface TacticsResult {
    data class Success(
        val career: CareerState,
        /** Avisos não bloqueantes (improviso, banco sem goleiro, XI incompleto). */
        val warnings: List<String> = emptyList(),
        /** Explicações legíveis do que mudou e por quê. */
        val explanations: List<String> = emptyList(),
    ) : TacticsResult

    data class Failure(val error: TacticsError) : TacticsResult
}

/** Encaixe de um jogador numa função, do ideal ao impossível. */
enum class PositionFit { PRIMARY, SECONDARY, SAME_LINE, ADJACENT_LINE, IMPOSSIBLE }

/** Problema encontrado numa escalação salva, para a tela e para o reparo. */
data class TacticsIssue(
    val playerId: PlayerId?,
    val message: String,
    /** `true` = impede jogar assim; `false` = aviso. */
    val blocking: Boolean,
)

/** Escalação pronta para a partida, com a carreira possivelmente reparada. */
data class MatchLineup(
    val career: CareerState,
    val team: TeamMatchInput,
    /** Houve reparo/remontagem do auxiliar nesta chamada. */
    val repaired: Boolean,
    val explanations: List<String>,
)

object TacticsEngine {

    // ------------------------------------------------------------ leitura

    /** Bases efetivas: pacote + gerados, com atributos correntes aplicados. */
    fun effectiveBases(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
    ): Map<PlayerId, PlayerBase> {
        val merged = LinkedHashMap<PlayerId, PlayerBase>()
        merged.putAll(playerBases)
        merged.putAll(career.generatedPlayers)
        for ((playerId, state) in career.players) {
            val attributes = state.currentAttributes ?: continue
            val base = merged[playerId] ?: continue
            merged[playerId] = base.copy(attributes = attributes)
        }
        return merged
    }

    // Anel de cache das bases efetivas por clube, por identidade dos
    // mapas de jogadores/gerados/bases (mesma ressalva do
    // ValidationCache): o caminho da partida pede as bases dos dois
    // clubes duas vezes sobre o mesmo estado (garantia de escalação
    // + provedor), e cada pedido varria os ~5 mil jogadores do
    // mundo para achar ~28. O mapa devolvido é somente leitura.
    private class EffectiveBasesEntry(
        val players: Map<PlayerId, PlayerCareerState>,
        val playersSize: Int,
        val generated: Map<PlayerId, PlayerBase>,
        val generatedSize: Int,
        val bases: Map<PlayerId, PlayerBase>,
        val basesSize: Int,
        val clubId: ClubId,
        val result: Map<PlayerId, PlayerBase>,
    )

    private val effectiveBasesCache = arrayOfNulls<EffectiveBasesEntry>(4)
    private var effectiveBasesNextSlot = 0

    /**
     * Bases efetivas só do elenco de [clubId]: caminho quente da partida
     * não copia o mapa do mundo inteiro (milhares de bases) por clube.
     */
    fun effectiveBases(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
    ): Map<PlayerId, PlayerBase> {
        synchronized(this) {
            for (entry in effectiveBasesCache) {
                if (entry != null &&
                    entry.players === career.players &&
                    entry.playersSize == career.players.size &&
                    entry.generated === career.generatedPlayers &&
                    entry.generatedSize == career.generatedPlayers.size &&
                    entry.bases === playerBases &&
                    entry.basesSize == playerBases.size &&
                    entry.clubId == clubId
                ) {
                    return entry.result
                }
            }
        }
        val merged = LinkedHashMap<PlayerId, PlayerBase>()
        for ((playerId, state) in career.players) {
            if (state.clubId != clubId) continue
            val base = career.generatedPlayers[playerId]
                ?: playerBases[playerId] ?: continue
            val attributes = state.currentAttributes
            merged[playerId] = if (attributes == null) {
                base
            } else {
                base.copy(attributes = attributes)
            }
        }
        synchronized(this) {
            effectiveBasesCache[effectiveBasesNextSlot] = EffectiveBasesEntry(
                players = career.players,
                playersSize = career.players.size,
                generated = career.generatedPlayers,
                generatedSize = career.generatedPlayers.size,
                bases = playerBases,
                basesSize = playerBases.size,
                clubId = clubId,
                result = merged,
            )
            effectiveBasesNextSlot =
                (effectiveBasesNextSlot + 1) % effectiveBasesCache.size
        }
        return merged
    }

    fun presetOf(career: CareerState, clubId: ClubId): TacticalPreset =
        career.clubs[clubId]?.let { TacticalPresets.byId(it.tacticalPresetId) }
            ?: TacticalPresets.BALANCED

    /** Táticas salvas ou o padrão ainda não montado (formação do preset). */
    fun tacticsOf(career: CareerState, clubId: ClubId): ClubTacticsState =
        career.tactics[clubId] ?: ClubTacticsState(
            formation = Formation.fromLabel(presetOf(career, clubId).formation)
                ?: Formation.F_4_4_2,
        )

    fun positionFit(base: PlayerBase, position: Position): PositionFit = when {
        base.primaryPosition == position -> PositionFit.PRIMARY
        position in base.secondaryPositions -> PositionFit.SECONDARY
        base.primaryPosition.line == PositionLine.GOALKEEPER ||
            position.line == PositionLine.GOALKEEPER -> PositionFit.IMPOSSIBLE
        base.primaryPosition.line == position.line -> PositionFit.SAME_LINE
        isAdjacent(base.primaryPosition.line, position.line) ->
            PositionFit.ADJACENT_LINE
        else -> PositionFit.IMPOSSIBLE
    }

    private fun isAdjacent(a: PositionLine, b: PositionLine): Boolean =
        // Ordinais: GOALKEEPER 0, DEFENCE 1, MIDFIELD 2, ATTACK 3.
        a != PositionLine.GOALKEEPER && b != PositionLine.GOALKEEPER &&
            kotlin.math.abs(a.ordinal - b.ordinal) == 1

    /** Instrução faz sentido nesta função e neste preset? `null` = sim. */
    fun unsupportedInstructionReason(
        instruction: RoleInstruction,
        position: Position,
        preset: TacticalPreset,
    ): String? {
        val wide = position in setOf(
            Position.RB, Position.LB, Position.RWB, Position.LWB,
            Position.RM, Position.LM, Position.RW, Position.LW,
        )
        val winger = position in setOf(Position.RW, Position.LW, Position.RM, Position.LM)
        return when (instruction) {
            RoleInstruction.DEFAULT -> null
            RoleInstruction.ATTACKING ->
                if (position.line == PositionLine.GOALKEEPER) {
                    "goleiro não recebe instrução de atacar"
                } else {
                    null
                }
            RoleInstruction.DEFENSIVE ->
                if (position.line == PositionLine.GOALKEEPER) {
                    "goleiro não recebe instrução defensiva de linha"
                } else {
                    null
                }
            RoleInstruction.HOLD_POSITION ->
                if (position.line == PositionLine.DEFENCE ||
                    position.line == PositionLine.MIDFIELD
                ) {
                    null
                } else {
                    "segurar posição é instrução de defesa/meio"
                }
            RoleInstruction.ROAM ->
                if (position.line == PositionLine.MIDFIELD ||
                    position.line == PositionLine.ATTACK
                ) {
                    null
                } else {
                    "liberdade para vagar é instrução de meio/ataque"
                }
            RoleInstruction.PRESS_MORE ->
                if (preset.parameters.pressingIntensity >= 55) {
                    null
                } else {
                    "preset ${preset.name} não sustenta pressão extra individual"
                }
            RoleInstruction.PRESS_LESS ->
                if (preset.parameters.pressingIntensity <= 65) {
                    null
                } else {
                    "preset ${preset.name} exige pressão de todos"
                }
            RoleInstruction.CUT_INSIDE ->
                if (winger) null else "cortar para dentro é instrução de ponta/meia aberto"
            RoleInstruction.STAY_WIDE ->
                if (wide) null else "manter largura é instrução de jogador de lado"
        }
    }

    // ------------------------------------------------------------ comandos

    /**
     * Aplica um comando. [competitionId] é a competição da próxima partida:
     * com ela, lesão e suspensão nela bloqueiam; sem ela, lesão vira aviso
     * (planejamento) e suspensão de outra competição não bloqueia.
     */
    fun apply(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        command: TacticsCommand,
        competitionId: CompetitionId? = null,
    ): TacticsResult {
        val club = career.clubs[command.clubId]
            ?: return failure(TacticsError.ClubNotFound(command.clubId))
        val bases = effectiveBases(career, playerBases, command.clubId)
        val current = tacticsOf(career, command.clubId)
        val preset = presetOf(career, command.clubId)

        return when (command) {
            is TacticsCommand.SetPreset -> {
                val newPreset = TacticalPresets.byId(command.presetId)
                    ?: return failure(TacticsError.UnknownPreset(command.presetId))
                val newClub = club.copy(tacticalPresetId = newPreset.id)
                var next = career.copy(
                    clubs = career.clubs + (command.clubId to newClub),
                )
                val warnings = mutableListOf<String>()
                val explanations = mutableListOf<String>()
                val familiarity = club.presetFamiliarity[newPreset.id]
                explanations += if (familiarity == null) {
                    "preset ${newPreset.name}: elenco ainda sem familiaridade " +
                        "registrada nele, o entrosamento cobra até acostumar"
                } else {
                    "preset ${newPreset.name}: familiaridade registrada de " +
                        "$familiarity/100 é reaproveitada"
                }
                if (current.assistantManaged) {
                    val built = buildAssistantLineup(
                        next, bases, command.clubId, competitionId,
                    ) ?: return failure(
                        TacticsError.InsufficientPlayers(
                            command.clubId,
                            availableCount(next, bases, command.clubId, competitionId),
                        ),
                    )
                    next = next.copy(
                        tactics = next.tactics + (command.clubId to built.first),
                    )
                    explanations += built.second
                } else {
                    // Instrução que o novo preset não sustenta volta ao padrão,
                    // com aviso — nunca fica instrução decorativa guardada.
                    val cleaned = current.copy(
                        starters = current.starters.map { slot ->
                            val reason = unsupportedInstructionReason(
                                slot.instruction, slot.position, newPreset,
                            )
                            if (reason == null) {
                                slot
                            } else {
                                warnings += "instrução de ${nameOf(bases, slot.playerId)} " +
                                    "removida: $reason"
                                slot.copy(instruction = RoleInstruction.DEFAULT)
                            }
                        },
                    )
                    next = next.copy(
                        tactics = next.tactics + (command.clubId to cleaned),
                    )
                }
                TacticsResult.Success(next, warnings, explanations)
            }

            is TacticsCommand.SetFormation -> {
                val remapped = remapToFormation(current, command.formation, bases, career)
                val next = career.copy(
                    tactics = career.tactics + (
                        command.clubId to remapped.copy(assistantManaged = false)
                        ),
                )
                TacticsResult.Success(
                    next,
                    explanations = listOf(
                        "formação ${command.formation.label}: XI atual " +
                            "reencaixado nas novas vagas pelo melhor encaixe",
                    ),
                )
            }

            is TacticsCommand.SetLineup -> {
                val error = validateLineup(
                    career, bases, command.clubId, current.formation,
                    command.starters, command.bench, preset, competitionId,
                    command.acknowledgeOutOfPosition,
                )
                if (error != null) return failure(error)
                val keptCaptain = current.captainId?.takeIf { captain ->
                    command.starters.any { it.playerId == captain }
                }
                val keptTakers = current.setPieceTakers.filterValues { taker ->
                    command.starters.any { it.playerId == taker }
                }
                val tactics = current.copy(
                    starters = command.starters,
                    bench = command.bench,
                    captainId = keptCaptain,
                    setPieceTakers = keptTakers,
                    assistantManaged = false,
                )
                TacticsResult.Success(
                    career.copy(
                        tactics = career.tactics + (command.clubId to tactics),
                    ),
                    warnings = lineupWarnings(
                        career, bases, command.starters, command.bench, competitionId,
                    ),
                )
            }

            is TacticsCommand.SetBench -> {
                val error = validateLineup(
                    career, bases, command.clubId, current.formation,
                    current.starters, command.bench, preset, competitionId,
                    acknowledgeOutOfPosition = true,
                )
                if (error != null) return failure(error)
                TacticsResult.Success(
                    career.copy(
                        tactics = career.tactics + (
                            command.clubId to current.copy(
                                bench = command.bench,
                                assistantManaged = false,
                            )
                            ),
                    ),
                    warnings = lineupWarnings(
                        career, bases, current.starters, command.bench, competitionId,
                    ),
                )
            }

            is TacticsCommand.SetCaptain -> {
                if (command.playerId != null &&
                    current.starters.none { it.playerId == command.playerId }
                ) {
                    return failure(
                        TacticsError.NotInStartingXi(command.playerId, "capitão"),
                    )
                }
                TacticsResult.Success(
                    career.copy(
                        tactics = career.tactics + (
                            command.clubId to current.copy(
                                captainId = command.playerId,
                                assistantManaged = false,
                            )
                            ),
                    ),
                )
            }

            is TacticsCommand.SetSetPieceTaker -> {
                if (command.playerId != null &&
                    current.starters.none { it.playerId == command.playerId }
                ) {
                    return failure(
                        TacticsError.NotInStartingXi(
                            command.playerId,
                            "cobrador de ${command.duty}",
                        ),
                    )
                }
                val takers = if (command.playerId == null) {
                    current.setPieceTakers - command.duty
                } else {
                    current.setPieceTakers + (command.duty to command.playerId)
                }
                TacticsResult.Success(
                    career.copy(
                        tactics = career.tactics + (
                            command.clubId to current.copy(
                                setPieceTakers = takers,
                                assistantManaged = false,
                            )
                            ),
                    ),
                )
            }

            is TacticsCommand.SetInstruction -> {
                val slot = current.starters.firstOrNull {
                    it.playerId == command.playerId
                } ?: return failure(
                    TacticsError.NotInStartingXi(command.playerId, "instrução"),
                )
                val reason = unsupportedInstructionReason(
                    command.instruction, slot.position, preset,
                )
                if (reason != null) {
                    return failure(
                        TacticsError.UnsupportedInstruction(
                            command.playerId, command.instruction, reason,
                        ),
                    )
                }
                TacticsResult.Success(
                    career.copy(
                        tactics = career.tactics + (
                            command.clubId to current.copy(
                                starters = current.starters.map {
                                    if (it.playerId == command.playerId) {
                                        it.copy(instruction = command.instruction)
                                    } else {
                                        it
                                    }
                                },
                                assistantManaged = false,
                            )
                            ),
                    ),
                )
            }

            is TacticsCommand.DelegateToAssistant -> {
                val built = buildAssistantLineup(
                    career, bases, command.clubId, competitionId,
                ) ?: return failure(
                    TacticsError.InsufficientPlayers(
                        command.clubId,
                        availableCount(career, bases, command.clubId, competitionId),
                    ),
                )
                TacticsResult.Success(
                    career.copy(
                        tactics = career.tactics + (command.clubId to built.first),
                    ),
                    explanations = built.second,
                )
            }
        }
    }

    private fun failure(error: TacticsError): TacticsResult =
        TacticsResult.Failure(error)

    private fun nameOf(bases: Map<PlayerId, PlayerBase>, playerId: PlayerId): String =
        bases[playerId]?.name ?: "jogador ${playerId.value}"

    // ------------------------------------------------------------ validação

    private fun validateLineup(
        career: CareerState,
        bases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        formation: Formation,
        starters: List<LineupSlot>,
        bench: List<PlayerId>,
        preset: TacticalPreset,
        competitionId: CompetitionId?,
        acknowledgeOutOfPosition: Boolean,
    ): TacticsError? {
        if (starters.size > 11) return TacticsError.LineupTooLarge(starters.size)
        if (bench.size > ClubTacticsState.MAX_BENCH) {
            return TacticsError.BenchTooLarge(bench.size, ClubTacticsState.MAX_BENCH)
        }
        val seen = mutableSetOf<PlayerId>()
        for (playerId in starters.map { it.playerId } + bench) {
            if (!seen.add(playerId)) return TacticsError.DuplicatePlayer(playerId)
        }
        if (starters.isNotEmpty()) {
            val expected = formation.slots.groupingBy { it }.eachCount()
            val actual = starters.map { it.position }.groupingBy { it }.eachCount()
            // XI parcial é permitido montando, mas vaga que a formação não
            // tem (ex.: segundo goleiro, ponta num 5-3-2) é erro.
            for ((position, count) in actual) {
                if (count > (expected[position] ?: 0)) {
                    return TacticsError.FormationMismatch(
                        "${formation.label} não tem ${PtBrFormat.plural(count, "vaga", "vagas")} de ${position.labelPt}",
                    )
                }
            }
        }
        for (slot in starters) {
            val error = validatePlayer(
                career, bases, clubId, slot.playerId, competitionId,
            )
            if (error != null) return error
            val base = bases.getValue(slot.playerId)
            if (positionFit(base, slot.position) == PositionFit.IMPOSSIBLE &&
                !acknowledgeOutOfPosition
            ) {
                return TacticsError.ImpossiblePosition(slot.playerId, slot.position)
            }
            val reason = unsupportedInstructionReason(
                slot.instruction, slot.position, preset,
            )
            if (reason != null) {
                return TacticsError.UnsupportedInstruction(
                    slot.playerId, slot.instruction, reason,
                )
            }
        }
        for (playerId in bench) {
            val error = validatePlayer(career, bases, clubId, playerId, competitionId)
            if (error != null) return error
        }
        return null
    }

    private fun validatePlayer(
        career: CareerState,
        bases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        playerId: PlayerId,
        competitionId: CompetitionId?,
    ): TacticsError? {
        val state = career.players[playerId]
        if (state == null || bases[playerId] == null) {
            return TacticsError.PlayerNotFound(playerId)
        }
        if (state.clubId != clubId) {
            return TacticsError.PlayerNotAtClub(playerId, clubId)
        }
        if (competitionId != null) {
            if (state.injury != null) return TacticsError.InjuredPlayer(playerId)
            if (state.isSuspendedFor(competitionId)) {
                return TacticsError.SuspendedPlayer(playerId, competitionId)
            }
        }
        return null
    }

    private fun lineupWarnings(
        career: CareerState,
        bases: Map<PlayerId, PlayerBase>,
        starters: List<LineupSlot>,
        bench: List<PlayerId>,
        competitionId: CompetitionId?,
    ): List<String> {
        val warnings = mutableListOf<String>()
        if (starters.size < 11) {
            warnings += "XI incompleto: ${starters.size}/11 — o auxiliar " +
                "completa na hora da partida se continuar assim"
        }
        for (slot in starters) {
            val base = bases[slot.playerId] ?: continue
            when (positionFit(base, slot.position)) {
                PositionFit.SAME_LINE, PositionFit.ADJACENT_LINE ->
                    warnings += "${base.name} improvisado em ${slot.position.labelPt} " +
                        "(posição de origem ${base.primaryPosition.labelPt})"
                PositionFit.IMPOSSIBLE ->
                    warnings += "${base.name} fora de posição em ${slot.position.labelPt} " +
                        "por escolha reconhecida do treinador"
                else -> Unit
            }
            val state = career.players[slot.playerId]
            if (competitionId == null && state?.injury != null) {
                warnings += "${base.name} está lesionado " +
                    "(${state.injury.daysRemaining} dias) e não joga até voltar"
            }
        }
        if (bench.none { bases[it]?.primaryPosition == Position.GK }) {
            warnings += "banco sem goleiro reserva"
        }
        return warnings
    }

    /** Problemas da escalação salva para uma competição (tela e reparo). */
    fun issuesFor(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        competitionId: CompetitionId?,
    ): List<TacticsIssue> {
        val bases = effectiveBases(career, playerBases, clubId)
        val tactics = tacticsOf(career, clubId)
        val issues = mutableListOf<TacticsIssue>()
        if (tactics.starters.size < 11) {
            issues += TacticsIssue(
                null,
                "XI incompleto: ${tactics.starters.size}/11",
                blocking = true,
            )
        }
        for (playerId in tactics.starters.map { it.playerId } + tactics.bench) {
            val state = career.players[playerId]
            val base = bases[playerId]
            when {
                state == null || base == null -> issues += TacticsIssue(
                    playerId, "jogador sem base/estado na escalação", true,
                )
                state.clubId != clubId -> issues += TacticsIssue(
                    playerId, "${base.name} não está mais no clube", true,
                )
                state.injury != null -> issues += TacticsIssue(
                    playerId,
                    "${base.name} lesionado (${state.injury.daysRemaining} dias)",
                    blocking = competitionId != null,
                )
                competitionId != null && state.isSuspendedFor(competitionId) ->
                    issues += TacticsIssue(
                        playerId, "${base.name} suspenso nesta competição", true,
                    )
            }
        }
        if (tactics.captainId == null && tactics.isComplete) {
            issues += TacticsIssue(null, "sem capitão definido", blocking = false)
        }
        return issues
    }

    // ------------------------------------------------------------ auxiliar

    private fun availablePlayers(
        career: CareerState,
        bases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        competitionId: CompetitionId?,
    ): List<Pair<PlayerBase, PlayerCareerState>> {
        // Bases já são as do elenco (effectiveBases por clube): andar
        // nelas evita varrer o mundo inteiro por escalação. O filtro
        // de clube/estado mantém a mesma semântica para bases mais
        // amplas; empates de nota são desempatados por ID nos
        // chamadores, então a ordem da lista não muda a escolha.
        val available = ArrayList<Pair<PlayerBase, PlayerCareerState>>()
        for ((playerId, base) in bases) {
            val state = career.players[playerId] ?: continue
            if (state.clubId != clubId) continue
            if (state.injury != null) continue
            if (competitionId != null && state.isSuspendedFor(competitionId)) {
                continue
            }
            available += base to state
        }
        return available
    }

    private fun availableCount(
        career: CareerState,
        bases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        competitionId: CompetitionId?,
    ): Int = availablePlayers(career, bases, clubId, competitionId).size

    /** Nota do auxiliar para um jogador numa função, neste preset. */
    fun assistantScore(
        base: PlayerBase,
        state: PlayerCareerState,
        position: Position,
        preset: TacticalPreset,
    ): Double = assistantScore(base, state, position, preset, presetFit(base, preset))

    private fun assistantScore(
        base: PlayerBase,
        state: PlayerCareerState,
        position: Position,
        preset: TacticalPreset,
        presetFitValue: Double,
    ): Double {
        val fitBonus = when (positionFit(base, position)) {
            PositionFit.PRIMARY -> 6.0
            PositionFit.SECONDARY -> 3.0
            PositionFit.SAME_LINE -> 0.0
            PositionFit.ADJACENT_LINE -> -4.0
            PositionFit.IMPOSSIBLE -> -14.0
        }
        val roleBonus = when (state.squadRole) {
            SquadRole.KEY_PLAYER -> 1.5
            SquadRole.FIRST_TEAM -> 0.8
            SquadRole.ROTATION -> 0.0
            SquadRole.BACKUP -> -0.8
            SquadRole.YOUTH -> -1.5
        }
        return state.currentOverall * 1.0 +
            fitBonus +
            presetFitValue * 0.12 +
            (state.form - 50) * 0.06 +
            (state.morale - 50) * 0.04 +
            (state.fitness - 85) * 0.05 -
            state.accumulatedFatigue * 0.07 +
            (state.tacticalFamiliarity - 50) * 0.03 +
            roleBonus +
            minOf(state.promiseDebtMinutes, 180) * 0.004
    }

    /** Encaixe de atributos no estilo, 0..100. */
    fun presetFit(base: PlayerBase, preset: TacticalPreset): Double {
        val t = base.attributes.technical
        val p = base.attributes.physical
        val m = base.attributes.mental
        // Mesma média de três atributos, sem montar lista por nota
        // (soma inteira pequena é exata em Double, como average()).
        val sum = when (preset.style) {
            PlayingStyle.HIGH_PRESS -> m.workRate + p.stamina + p.pace
            PlayingStyle.POSSESSION -> t.passing + t.technique + m.vision
            PlayingStyle.COUNTER_ATTACK -> p.pace + t.dribbling + t.finishing
            PlayingStyle.LOW_BLOCK -> t.tackling + m.positioning + p.strength
            PlayingStyle.DIRECT -> p.pace + t.heading + p.strength
            PlayingStyle.WING_PLAY -> t.crossing + p.pace + t.dribbling
            PlayingStyle.BALANCED -> m.decisionMaking + t.technique + m.workRate
        }
        return sum / 3.0
    }

    /**
     * Monta a escalação completa do auxiliar. `null` só se houver menos de
     * 11 disponíveis — nem assim inventa jogador.
     */
    fun buildAssistantLineup(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        competitionId: CompetitionId?,
        formation: Formation? = null,
    ): Pair<ClubTacticsState, List<String>>? {
        val bases = effectiveBases(career, playerBases, clubId)
        val preset = presetOf(career, clubId)
        val chosenFormation = formation ?: tacticsOf(career, clubId).formation
        val pool = availablePlayers(career, bases, clubId, competitionId)
            .toMutableList()
        if (pool.size < 11) return null

        val explanations = mutableListOf<String>()
        val starters = mutableListOf<LineupSlot>()
        // Vagas mais restritas primeiro (goleiro, laterais/alas), para o
        // improviso cair onde custa menos.
        val slotOrder = chosenFormation.slots.withIndex().sortedBy { (_, pos) ->
            when (pos) {
                Position.GK -> 0
                Position.RB, Position.LB, Position.RWB, Position.LWB -> 1
                Position.RW, Position.LW, Position.AM -> 2
                else -> 3
            }
        }
        val assigned = arrayOfNulls<LineupSlot>(chosenFormation.slots.size)
        // Encaixe no preset por jogador uma vez: o comparador antigo
        // recalculava a nota (e o encaixe) a cada comparação.
        val presetFitByPlayer = HashMap<PlayerId, Double>(pool.size * 2)
        for ((base, _) in pool) {
            presetFitByPlayer[base.id] = presetFit(base, preset)
        }
        for ((index, position) in slotOrder) {
            // Mesmo critério/desempate do maxWithOrNull anterior
            // (nota desc; no empate, o comparador antigo escolhia
            // menor overall e maior ID — preservado à risca).
            var best: Pair<PlayerBase, PlayerCareerState>? = null
            var bestScore = Double.NEGATIVE_INFINITY
            for (candidate in pool) {
                val score = assistantScore(
                    candidate.first, candidate.second, position, preset,
                    presetFitByPlayer.getValue(candidate.first.id),
                )
                val currentBest = best
                val better = currentBest == null || score > bestScore ||
                    (score == bestScore &&
                        (candidate.second.currentOverall <
                            currentBest.second.currentOverall ||
                            (candidate.second.currentOverall ==
                                currentBest.second.currentOverall &&
                                candidate.first.id.value >
                                currentBest.first.id.value)))
                if (better) {
                    best = candidate
                    bestScore = score
                }
            }
            val chosen = best ?: return null
            pool.remove(chosen)
            val bestPlayer = chosen
            assigned[index] = LineupSlot(
                position = position,
                playerId = bestPlayer.first.id,
                instruction = assistantInstruction(
                    bestPlayer.first, position, preset,
                ),
            )
            if (position == Position.GK &&
                bestPlayer.first.primaryPosition != Position.GK
            ) {
                explanations += "sem goleiro disponível: " +
                    "${bestPlayer.first.name} vai improvisado no gol"
            }
        }
        starters += assigned.filterNotNull()

        // Banco: goleiro reserva primeiro, depois os melhores e
        // versáteis (nota pré-computada uma vez por jogador).
        val benchScores = HashMap<PlayerId, Double>(pool.size * 2)
        for ((base, state) in pool) {
            benchScores[base.id] = assistantScore(
                base, state, base.primaryPosition, preset,
                presetFitByPlayer.getValue(base.id),
            ) + base.secondaryPositions.size * 0.7
        }
        val benchPool = pool.sortedWith(
            compareByDescending<Pair<PlayerBase, PlayerCareerState>> {
                it.first.primaryPosition == Position.GK
            }.thenByDescending {
                benchScores.getValue(it.first.id)
            }.thenBy { it.first.id.value },
        )
        val bench = benchPool.take(ClubTacticsState.MAX_BENCH)
            .map { it.first.id }

        val byId = (starters.map { it.playerId }).associateWith { playerId ->
            bases.getValue(playerId) to career.players.getValue(playerId)
        }
        val captain = starters.maxWithOrNull(
            compareBy<LineupSlot> {
                val (base, state) = byId.getValue(it.playerId)
                base.attributes.mental.leadership * 1.0 +
                    state.currentOverall * 0.35 +
                    state.stats.appearances * 0.05
            }.thenBy { it.playerId.value },
        )?.playerId
        if (captain != null) {
            explanations += "capitão: ${nameOf(bases, captain)} " +
                "(liderança ${bases.getValue(captain).attributes.mental.leadership})"
        }
        val takers = mutableMapOf<SetPieceDuty, PlayerId>()
        fun bestTaker(score: (PlayerBase) -> Int): PlayerId? =
            starters.filter { it.position != Position.GK }
                .maxWithOrNull(
                    compareBy<LineupSlot> { score(bases.getValue(it.playerId)) }
                        .thenBy { it.playerId.value },
                )?.playerId
                ?: starters.firstOrNull()?.playerId
        bestTaker {
            it.attributes.technical.finishing * 2 +
                it.attributes.mental.composure
        }?.let { takers[SetPieceDuty.PENALTY] = it }
        bestTaker {
            it.attributes.technical.technique * 2 +
                it.attributes.technical.passing
        }?.let { takers[SetPieceDuty.FREE_KICK] = it }
        bestTaker {
            it.attributes.technical.crossing * 2 +
                it.attributes.technical.technique
        }?.let { takers[SetPieceDuty.CORNER] = it }
        explanations += "XI montado pelo auxiliar no ${chosenFormation.label} " +
            "do preset ${preset.name}, por overall, forma, moral, fadiga e encaixe"

        return ClubTacticsState(
            formation = chosenFormation,
            starters = starters,
            bench = bench,
            captainId = captain,
            setPieceTakers = takers,
            assistantManaged = true,
        ) to explanations
    }

    private fun assistantInstruction(
        base: PlayerBase,
        position: Position,
        preset: TacticalPreset,
    ): RoleInstruction = when {
        position == Position.DM -> RoleInstruction.HOLD_POSITION
        (position == Position.RB || position == Position.LB ||
            position == Position.RWB || position == Position.LWB) &&
            base.attributes.physical.pace >= 72 &&
            preset.parameters.width >= 60 -> RoleInstruction.ATTACKING
        (position == Position.RW || position == Position.LW) &&
            preset.style == PlayingStyle.WING_PLAY -> RoleInstruction.CUT_INSIDE
        (position == Position.RW || position == Position.LW) &&
            preset.parameters.pressingIntensity >= 75 &&
            base.attributes.mental.workRate >= 70 -> RoleInstruction.PRESS_MORE
        else -> RoleInstruction.DEFAULT
    }

    private fun remapToFormation(
        current: ClubTacticsState,
        formation: Formation,
        bases: Map<PlayerId, PlayerBase>,
        career: CareerState,
    ): ClubTacticsState {
        if (current.starters.isEmpty()) {
            return current.copy(formation = formation)
        }
        val preset = TacticalPresets.BALANCED
        val pool = current.starters.map { it.playerId }.toMutableList()
        val assigned = arrayOfNulls<LineupSlot>(formation.slots.size)
        val slotOrder = formation.slots.withIndex().sortedBy { (_, pos) ->
            if (pos == Position.GK) 0 else 1
        }
        for ((index, position) in slotOrder) {
            if (pool.isEmpty()) break
            val best = pool.maxWithOrNull(
                compareBy<PlayerId> { playerId ->
                    val base = bases[playerId]
                    val state = career.players[playerId]
                    if (base == null || state == null) {
                        -1_000.0
                    } else {
                        assistantScore(base, state, position, preset)
                    }
                }.thenBy { it.value },
            ) ?: break
            pool.remove(best)
            val oldInstruction = current.slotOf(best)?.instruction
                ?: RoleInstruction.DEFAULT
            assigned[index] = LineupSlot(
                position = position,
                playerId = best,
                instruction = if (
                    unsupportedInstructionReason(oldInstruction, position, preset) == null
                ) {
                    oldInstruction
                } else {
                    RoleInstruction.DEFAULT
                },
            )
        }
        val starters = assigned.filterNotNull()
        // Quem sobrou do XI antigo vai para o banco se houver vaga.
        val bench = (current.bench + pool)
            .distinct()
            .filter { playerId -> starters.none { it.playerId == playerId } }
            .take(ClubTacticsState.MAX_BENCH)
        return current.copy(
            formation = formation,
            starters = starters,
            bench = bench,
            captainId = current.captainId?.takeIf { captain ->
                starters.any { it.playerId == captain }
            },
            setPieceTakers = current.setPieceTakers.filterValues { taker ->
                starters.any { it.playerId == taker }
            },
        )
    }

    // ------------------------------------------------------------ partida

    /**
     * Garante time válido para a partida e devolve a entrada do motor.
     * Escolha manual completa e disponível é respeitada como está; o resto
     * é reparado/remontado pelo auxiliar e gravado de volta na carreira
     * devolvida. Falha só com menos de 11 disponíveis no clube.
     */
    fun ensureForMatch(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        competitionId: CompetitionId,
    ): MatchLineupResult {
        val bases = effectiveBases(career, playerBases, clubId)
        if (career.clubs[clubId] == null) {
            return MatchLineupResult.Failure(TacticsError.ClubNotFound(clubId))
        }
        val preset = presetOf(career, clubId)
        val saved = career.tactics[clubId]
        val explanations = mutableListOf<String>()
        var nextCareer = career
        var repaired = false

        val tactics: ClubTacticsState = when {
            saved == null || saved.assistantManaged -> {
                val built = buildAssistantLineup(
                    career, bases, clubId, competitionId,
                    formation = saved?.formation,
                ) ?: return MatchLineupResult.Failure(
                    TacticsError.InsufficientPlayers(
                        clubId,
                        availableCount(career, bases, clubId, competitionId),
                    ),
                )
                repaired = saved == null ||
                    built.first.starters.map { it.playerId } !=
                    saved.starters.map { it.playerId }
                explanations += built.second
                nextCareer = career.copy(
                    tactics = career.tactics + (clubId to built.first),
                )
                built.first
            }

            else -> {
                val blocking = issuesFor(career, bases, clubId, competitionId)
                    .filter { it.blocking }
                if (blocking.isEmpty() && saved.isComplete) {
                    saved
                } else {
                    val fixed = repairManualLineup(
                        career, bases, clubId, competitionId, saved,
                    ) ?: return MatchLineupResult.Failure(
                        TacticsError.InsufficientPlayers(
                            clubId,
                            availableCount(career, bases, clubId, competitionId),
                        ),
                    )
                    repaired = true
                    explanations += "auxiliar reparou a escalação: " +
                        blocking.joinToString("; ") { it.message }
                    nextCareer = career.copy(
                        tactics = career.tactics + (clubId to fixed),
                    )
                    fixed
                }
            }
        }

        fun inputOf(playerId: PlayerId, position: Position): PlayerMatchInput =
            PlayerMatchInput(
                base = bases.getValue(playerId),
                state = nextCareer.players.getValue(playerId),
                assignedPosition = position,
                suspended = nextCareer.players.getValue(playerId)
                    .isSuspendedFor(competitionId),
            )

        val team = TeamMatchInput(
            clubId = clubId,
            preset = preset,
            starters = tactics.starters.map { inputOf(it.playerId, it.position) },
            bench = tactics.bench.map { playerId ->
                inputOf(playerId, bases.getValue(playerId).primaryPosition)
            },
            cohesion = nextCareer.clubs.getValue(clubId).cohesion,
            captainId = tactics.captainId,
            setPieceTakers = tactics.setPieceTakers,
            roleInstructions = tactics.starters
                .filter { it.instruction != RoleInstruction.DEFAULT }
                .associate { it.playerId to it.instruction },
        )
        return MatchLineupResult.Success(
            MatchLineup(nextCareer, team, repaired, explanations),
        )
    }

    /** Repara escolha manual preservando quem pode jogar, na mesma vaga. */
    private fun repairManualLineup(
        career: CareerState,
        bases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        competitionId: CompetitionId,
        saved: ClubTacticsState,
    ): ClubTacticsState? {
        val preset = presetOf(career, clubId)
        val available = availablePlayers(career, bases, clubId, competitionId)
        if (available.size < 11) return null
        val availableIds = available.map { it.first.id }.toSet()

        val assigned = arrayOfNulls<LineupSlot>(saved.formation.slots.size)
        val used = mutableSetOf<PlayerId>()
        // 1) Mantém titulares válidos na vaga original.
        val slotQueues = saved.formation.slots.withIndex()
            .groupBy { it.value }
            .mapValues { (_, slots) -> slots.map { it.index }.toMutableList() }
        for (slot in saved.starters) {
            if (slot.playerId !in availableIds || slot.playerId in used) continue
            val index = slotQueues[slot.position]?.firstOrNull() ?: continue
            slotQueues.getValue(slot.position).remove(index)
            assigned[index] = slot
            used += slot.playerId
        }
        // 2) Completa vagas vazias com o melhor disponível (banco primeiro
        //    na preferência, depois o resto do elenco).
        val pool = available.filter { it.first.id !in used }.toMutableList()
        val presetFitByPlayer = HashMap<PlayerId, Double>(available.size * 2)
        for ((base, _) in available) {
            presetFitByPlayer[base.id] = presetFit(base, preset)
        }
        val savedBench = saved.bench.toHashSet()
        for ((index, position) in saved.formation.slots.withIndex()) {
            if (assigned[index] != null) continue
            // Mesmo desempate do maxWithOrNull anterior (empate de
            // nota escolhe o maior ID), nota calculada uma vez.
            var best: Pair<PlayerBase, PlayerCareerState>? = null
            var bestScore = Double.NEGATIVE_INFINITY
            for (candidate in pool) {
                val score = assistantScore(
                    candidate.first, candidate.second, position, preset,
                    presetFitByPlayer.getValue(candidate.first.id),
                ) + if (candidate.first.id in savedBench) 2.0 else 0.0
                val currentBest = best
                if (currentBest == null || score > bestScore ||
                    (score == bestScore &&
                        candidate.first.id.value > currentBest.first.id.value)
                ) {
                    best = candidate
                    bestScore = score
                }
            }
            val chosen = best ?: return null
            pool.remove(chosen)
            val bestPlayer = chosen
            used += bestPlayer.first.id
            assigned[index] = LineupSlot(
                position = position,
                playerId = bestPlayer.first.id,
                instruction = assistantInstruction(
                    bestPlayer.first, position, preset,
                ),
            )
        }
        val starters = assigned.filterNotNull()
        if (starters.size != 11) return null
        // 3) Banco: mantém reservas válidos e completa.
        val bench = mutableListOf<PlayerId>()
        for (playerId in saved.bench) {
            if (playerId in availableIds && playerId !in used &&
                bench.size < ClubTacticsState.MAX_BENCH
            ) {
                bench += playerId
                used += playerId
            }
        }
        val restScores = HashMap<PlayerId, Double>(pool.size * 2)
        for ((base, state) in pool) {
            restScores[base.id] = assistantScore(
                base, state, base.primaryPosition, preset,
                presetFitByPlayer.getValue(base.id),
            )
        }
        val rest = pool.filter { it.first.id !in used }.sortedWith(
            compareByDescending<Pair<PlayerBase, PlayerCareerState>> {
                it.first.primaryPosition == Position.GK
            }.thenByDescending {
                restScores.getValue(it.first.id)
            }.thenBy { it.first.id.value },
        )
        for ((base, _) in rest) {
            if (bench.size >= ClubTacticsState.MAX_BENCH) break
            bench += base.id
        }
        // 4) Capitão/cobradores: mantém se seguem titulares; senão o
        //    auxiliar escolhe de novo pelos mesmos critérios.
        val starterIds = starters.map { it.playerId }.toSet()
        val captain = saved.captainId?.takeIf { it in starterIds }
            ?: starters.maxWithOrNull(
                compareBy<LineupSlot> {
                    bases.getValue(it.playerId).attributes.mental.leadership
                }.thenBy { it.playerId.value },
            )?.playerId
        val takers = saved.setPieceTakers.filterValues { it in starterIds }
            .toMutableMap()
        if (SetPieceDuty.PENALTY !in takers) {
            starters.filter { it.position != Position.GK }
                .maxWithOrNull(
                    compareBy<LineupSlot> {
                        val base = bases.getValue(it.playerId)
                        base.attributes.technical.finishing * 2 +
                            base.attributes.mental.composure
                    }.thenBy { it.playerId.value },
                )?.let { takers[SetPieceDuty.PENALTY] = it.playerId }
        }
        return saved.copy(
            starters = starters,
            bench = bench,
            captainId = captain,
            setPieceTakers = takers,
        )
    }
}

/** Resultado de [TacticsEngine.ensureForMatch]. */
sealed interface MatchLineupResult {
    data class Success(val lineup: MatchLineup) : MatchLineupResult
    data class Failure(val error: TacticsError) : MatchLineupResult
}
