package com.kaiser.promanager.core.tactics

import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.Formation
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.RoleInstruction
import com.kaiser.promanager.core.model.SetPieceDuty
import com.kaiser.promanager.core.scouting.ScoutingEngine

/**
 * Modelo de leitura das telas de Táticas (em abas, como no jogo atual) e
 * de Elenco (lista + perfil ao lado, padrão aprovado). É dado pronto para
 * a UI horizontal: um foco por aba, sem densidade excessiva, e nenhuma
 * regra na tela — disponibilidade, encaixe e problemas já vêm calculados.
 *
 * Informação permitida: jogador do próprio clube mostra potencial e
 * atributos exatos; jogador de outro clube mostra overall exato e o resto
 * só em faixa estimada do scout (mesma fonte do sistema de scout), nunca
 * a verdade interna.
 */

enum class TacticsTab { LINEUP, INSTRUCTIONS, SET_PIECES, STYLE }

data class TacticsPlayerRow(
    val playerId: PlayerId,
    val name: String,
    /** Função exercida no XI; no banco, a posição de origem. */
    val position: Position,
    val primaryPosition: Position,
    val overall: Int,
    val form: Int,
    val morale: Int,
    val fitness: Int,
    val fatigue: Int,
    val fit: PositionFit,
    val instruction: RoleInstruction,
    val isCaptain: Boolean,
    val duties: List<SetPieceDuty>,
    /** `null` = disponível; senão o motivo legível. */
    val unavailableReason: String?,
)

data class TacticsScreenModel(
    val clubId: ClubId,
    val clubName: String?,
    val tabs: List<TacticsTab>,
    val presetId: String,
    val presetName: String,
    val formation: Formation,
    val assistantManaged: Boolean,
    /** Familiaridade registrada do elenco com o preset, 0..100. */
    val presetFamiliarity: Int,
    val cohesion: Int,
    val starters: List<TacticsPlayerRow>,
    val bench: List<TacticsPlayerRow>,
    val captainId: PlayerId?,
    val setPieceTakers: Map<SetPieceDuty, PlayerId>,
    val issues: List<TacticsIssue>,
) {
    val isReadyForMatch: Boolean get() = issues.none { it.blocking }
}

/** Linha enxuta da lista de elenco (o perfil detalha ao lado). */
data class SquadRow(
    val playerId: PlayerId,
    val name: String,
    val position: Position,
    val age: Int,
    val nationalityCode: String,
    val overall: Int,
    val form: Int,
    val morale: Int,
    val fitness: Int,
    val unavailableReason: String?,
    val inStartingXi: Boolean,
    val onBench: Boolean,
)

/**
 * Perfil simplificado (painel ao lado da lista) e completo (tela cheia).
 * Campos exatos de potencial/atributos só existem para o próprio clube;
 * para outro clube vêm [estimatedPotential]/[estimatedAttributes] em faixa
 * e os exatos ficam `null` por construção.
 */
data class PlayerProfileModel(
    val playerId: PlayerId,
    val name: String,
    val clubId: ClubId?,
    val clubName: String?,
    val position: Position,
    val secondaryPositions: Set<Position>,
    val age: Int,
    val nationalityCode: String,
    /** Overall exato, sempre. */
    val overall: Int,
    val ownClub: Boolean,
    val potential: Int?,
    val estimatedPotential: EstimateRange?,
    /** Atributos exatos por nome estável; só do próprio clube. */
    val attributes: Map<String, Int>?,
    /** Atributos estimados em faixa; só de outro clube. */
    val estimatedAttributes: Map<String, EstimateRange>?,
    val estimateConfidence: Int?,
    val form: Int?,
    val morale: Int?,
    val fitness: Int?,
    val fatigue: Int?,
    val tacticalFamiliarity: Int?,
    val squadRole: String?,
    val weeklyWageEur: Long?,
    val contractUntilSeasonYear: Int?,
    val marketValueEur: Long?,
    val seasonAppearances: Int?,
    val seasonGoals: Int?,
    val seasonAssists: Int?,
    val averageRating: Double?,
    val unavailableReason: String?,
)

data class SquadScreenModel(
    val clubId: ClubId,
    val rows: List<SquadRow>,
    /** Perfil simplificado do selecionado, para o painel ao lado. */
    val selectedProfile: PlayerProfileModel?,
)

/** Linha de comparação: mesma regra de informação do perfil. */
data class PlayerComparisonModel(
    val left: PlayerProfileModel,
    val right: PlayerProfileModel,
)

object TacticsReadModel {

    fun tacticsScreen(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase> = emptyMap(),
        clubId: ClubId,
        competitionId: CompetitionId? = null,
    ): TacticsScreenModel? {
        val club = career.clubs[clubId] ?: return null
        val bases = TacticsEngine.effectiveBases(career, playerBases)
        val tactics = TacticsEngine.tacticsOf(career, clubId)
        val preset = TacticsEngine.presetOf(career, clubId)

        fun row(
            playerId: PlayerId,
            position: Position,
            instruction: RoleInstruction,
        ): TacticsPlayerRow? {
            val base = bases[playerId] ?: return null
            val state = career.players[playerId] ?: return null
            return TacticsPlayerRow(
                playerId = playerId,
                name = base.name,
                position = position,
                primaryPosition = base.primaryPosition,
                overall = state.currentOverall,
                form = state.form,
                morale = state.morale,
                fitness = state.fitness,
                fatigue = state.accumulatedFatigue,
                fit = TacticsEngine.positionFit(base, position),
                instruction = instruction,
                isCaptain = tactics.captainId == playerId,
                duties = tactics.setPieceTakers
                    .filterValues { it == playerId }.keys.toList(),
                unavailableReason = unavailableReason(career, playerId, competitionId),
            )
        }

        return TacticsScreenModel(
            clubId = clubId,
            clubName = clubBases[clubId]?.name,
            tabs = TacticsTab.values().toList(),
            presetId = preset.id,
            presetName = preset.name,
            formation = tactics.formation,
            assistantManaged = tactics.assistantManaged,
            presetFamiliarity = club.presetFamiliarity[preset.id] ?: 35,
            cohesion = club.cohesion,
            starters = tactics.starters.mapNotNull {
                row(it.playerId, it.position, it.instruction)
            },
            bench = tactics.bench.mapNotNull { playerId ->
                val base = bases[playerId] ?: return@mapNotNull null
                row(playerId, base.primaryPosition, RoleInstruction.DEFAULT)
            },
            captainId = tactics.captainId,
            setPieceTakers = tactics.setPieceTakers,
            issues = TacticsEngine.issuesFor(career, bases, clubId, competitionId),
        )
    }

    fun squadScreen(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase> = emptyMap(),
        clubId: ClubId,
        selectedPlayerId: PlayerId? = null,
        competitionId: CompetitionId? = null,
    ): SquadScreenModel {
        val bases = TacticsEngine.effectiveBases(career, playerBases)
        val tactics = TacticsEngine.tacticsOf(career, clubId)
        val starterIds = tactics.starters.map { it.playerId }.toSet()
        val benchIds = tactics.bench.toSet()
        val rows = career.players.values
            .filter { it.clubId == clubId }
            .mapNotNull { state ->
                val base = bases[state.playerId] ?: return@mapNotNull null
                SquadRow(
                    playerId = state.playerId,
                    name = base.name,
                    position = base.primaryPosition,
                    age = base.age,
                    nationalityCode = base.nationalityCode,
                    overall = state.currentOverall,
                    form = state.form,
                    morale = state.morale,
                    fitness = state.fitness,
                    unavailableReason = unavailableReason(
                        career, state.playerId, competitionId,
                    ),
                    inStartingXi = state.playerId in starterIds,
                    onBench = state.playerId in benchIds,
                )
            }
            .sortedWith(
                compareBy<SquadRow> { it.position.line.ordinal }
                    .thenByDescending { it.overall }
                    .thenBy { it.name },
            )
        val selected = selectedPlayerId ?: rows.firstOrNull()?.playerId
        return SquadScreenModel(
            clubId = clubId,
            rows = rows,
            selectedProfile = selected?.let {
                profile(career, bases, clubBases, clubId, it, competitionId)
            },
        )
    }

    /**
     * Perfil de um jogador visto do clube [viewerClubId]. Próprio clube:
     * tudo exato. Outro clube/agente livre: overall exato + estimativas do
     * scout, sem forma/moral/contrato internos.
     */
    fun profile(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase> = emptyMap(),
        viewerClubId: ClubId,
        playerId: PlayerId,
        competitionId: CompetitionId? = null,
    ): PlayerProfileModel? {
        val bases = TacticsEngine.effectiveBases(career, playerBases)
        val base = bases[playerId] ?: return null
        val state = career.players[playerId] ?: return null
        val own = state.clubId == viewerClubId
        val estimate = if (own) {
            null
        } else {
            ScoutingEngine.estimateFor(career, viewerClubId, playerId, bases)
        }
        return PlayerProfileModel(
            playerId = playerId,
            name = base.name,
            clubId = state.clubId,
            clubName = state.clubId?.let { clubBases[it]?.name },
            position = base.primaryPosition,
            secondaryPositions = base.secondaryPositions,
            age = base.age,
            nationalityCode = base.nationalityCode,
            overall = state.currentOverall,
            ownClub = own,
            potential = if (own) state.currentPotential else null,
            estimatedPotential = estimate?.estimatedPotential,
            attributes = if (own) exactAttributes(base) else null,
            estimatedAttributes = estimate?.estimatedAttributes,
            estimateConfidence = estimate?.confidence,
            form = if (own) state.form else null,
            morale = if (own) state.morale else null,
            fitness = if (own) state.fitness else null,
            fatigue = if (own) state.accumulatedFatigue else null,
            tacticalFamiliarity = if (own) state.tacticalFamiliarity else null,
            squadRole = if (own) state.squadRole.name else null,
            weeklyWageEur = if (own) {
                state.contract?.weeklyWageEur ?: base.weeklyWageEur
            } else {
                null
            },
            contractUntilSeasonYear = if (own) {
                state.contract?.untilSeasonYear
            } else {
                null
            },
            marketValueEur = base.marketValueEur,
            seasonAppearances = state.stats.appearances,
            seasonGoals = state.stats.goals,
            seasonAssists = state.stats.assists,
            averageRating = state.stats.averageRating,
            unavailableReason = unavailableReason(career, playerId, competitionId),
        )
    }

    fun compare(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase> = emptyMap(),
        viewerClubId: ClubId,
        leftPlayerId: PlayerId,
        rightPlayerId: PlayerId,
    ): PlayerComparisonModel? {
        val left = profile(career, playerBases, clubBases, viewerClubId, leftPlayerId)
            ?: return null
        val right = profile(career, playerBases, clubBases, viewerClubId, rightPlayerId)
            ?: return null
        return PlayerComparisonModel(left, right)
    }

    private fun unavailableReason(
        career: CareerState,
        playerId: PlayerId,
        competitionId: CompetitionId?,
    ): String? {
        val state = career.players[playerId] ?: return "sem estado na carreira"
        state.injury?.let {
            return "lesionado: ${it.type} (${it.daysRemaining} dias)"
        }
        if (competitionId != null && state.isSuspendedFor(competitionId)) {
            return "suspenso nesta competição"
        }
        return null
    }

    private fun exactAttributes(base: PlayerBase): Map<String, Int> {
        val t = base.attributes.technical
        val p = base.attributes.physical
        val m = base.attributes.mental
        val attributes = linkedMapOf(
            "finishing" to t.finishing,
            "passing" to t.passing,
            "dribbling" to t.dribbling,
            "tackling" to t.tackling,
            "heading" to t.heading,
            "crossing" to t.crossing,
            "technique" to t.technique,
            "pace" to p.pace,
            "stamina" to p.stamina,
            "strength" to p.strength,
            "agility" to p.agility,
            "jumping" to p.jumping,
            "vision" to m.vision,
            "positioning" to m.positioning,
            "composure" to m.composure,
            "workRate" to m.workRate,
            "leadership" to m.leadership,
            "decisionMaking" to m.decisionMaking,
        )
        base.attributes.goalkeeper?.let { gk ->
            attributes["reflexes"] = gk.reflexes
            attributes["handling"] = gk.handling
            attributes["aerialReach"] = gk.aerialReach
            attributes["oneOnOne"] = gk.oneOnOne
            attributes["distribution"] = gk.distribution
        }
        return attributes
    }
}
