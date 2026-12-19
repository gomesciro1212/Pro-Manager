package com.kaiser.promanager.core.match

import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.RoleInstruction
import com.kaiser.promanager.core.model.SetPieceDuty
import com.kaiser.promanager.core.model.TacticalPreset

/**
 * Contrato do motor de partida: entradas, comandos, eventos e saídas.
 *
 * O motor é Kotlin puro e determinístico: mesma entrada + mesmo estado do
 * RNG = mesma partida, evento a evento. A UI emite [MatchCommand]s e lê
 * [MatchEvent]s; nenhuma regra mora na tela. Os eventos detalhados são a
 * base futura dos comentários e do campo 2D (posição/zona da chance e
 * causa de cada acontecimento já nascem aqui).
 */

enum class MatchSide { HOME, AWAY }

fun MatchSide.opponent(): MatchSide =
    if (this == MatchSide.HOME) MatchSide.AWAY else MatchSide.HOME

/** Zona do campo onde a chance nasceu (leitura para comentário/2D). */
enum class ChanceZone { CENTRAL, LEFT, RIGHT, SET_PIECE, COUNTER, HIGH_TURNOVER }

/** Como a chance terminou. Gol é conversão sobre o xG, nunca sorteio solto. */
enum class ChanceOutcome { GOAL, SAVED, OFF_TARGET, BLOCKED, WOODWORK }

/**
 * Um jogador escalado: base imutável + estado de carreira + função no jogo.
 * [assignedPosition] pode diferir da posição primária — o motor cobra o
 * encaixe na força derivada, de forma legível.
 */
data class PlayerMatchInput(
    val base: PlayerBase,
    val state: PlayerCareerState,
    val assignedPosition: Position,
    /** Suspenso para este jogo (cartões acumulados). Não pode ser escalado. */
    val suspended: Boolean = false,
) {
    init {
        require(base.id == state.playerId) {
            "PlayerMatchInput: base ${base.id.value} != estado ${state.playerId.value}"
        }
    }

    val playerId: PlayerId get() = base.id
    val isAvailable: Boolean get() = !suspended && state.injury == null
}

/**
 * Um time para a partida: preset em uso, 11 titulares, banco e
 * entrosamento coletivo (0..100, 50 = neutro).
 */
data class TeamMatchInput(
    val clubId: ClubId,
    val preset: TacticalPreset,
    val starters: List<PlayerMatchInput>,
    val bench: List<PlayerMatchInput> = emptyList(),
    val cohesion: Int = 50,
    /** Capitão em campo; liderança dele pesa na força derivada. */
    val captainId: PlayerId? = null,
    /** Cobradores escolhidos; o de pênalti cobra primeiro na disputa. */
    val setPieceTakers: Map<SetPieceDuty, PlayerId> = emptyMap(),
    /** Instrução por função de cada titular (só as diferentes do padrão). */
    val roleInstructions: Map<PlayerId, RoleInstruction> = emptyMap(),
) {
    init {
        require(starters.size == 11) {
            "TeamMatchInput: titulares devem ser 11, veio ${starters.size} (clube ${clubId.value})"
        }
        require(bench.size <= 12) {
            "TeamMatchInput: banco com mais de 12 jogadores (clube ${clubId.value})"
        }
        val allIds = (starters + bench).map { it.playerId }
        require(allIds.size == allIds.distinct().size) {
            "TeamMatchInput: jogador duplicado entre titulares/banco (clube ${clubId.value})"
        }
        require(starters.count { it.assignedPosition == Position.GK } == 1) {
            "TeamMatchInput: exatamente um goleiro titular (clube ${clubId.value})"
        }
        require(starters.all { it.isAvailable }) {
            "TeamMatchInput: titular lesionado ou suspenso (clube ${clubId.value})"
        }
        require(bench.all { it.isAvailable }) {
            "TeamMatchInput: banco com jogador lesionado ou suspenso (clube ${clubId.value})"
        }
        require(cohesion in 0..100) {
            "TeamMatchInput.cohesion fora de 0..100: $cohesion (clube ${clubId.value})"
        }
        if (captainId != null) {
            require(starters.any { it.playerId == captainId }) {
                "TeamMatchInput: capitão fora dos titulares (clube ${clubId.value})"
            }
        }
        for ((duty, takerId) in setPieceTakers) {
            require(starters.any { it.playerId == takerId }) {
                "TeamMatchInput: cobrador de $duty fora dos titulares (clube ${clubId.value})"
            }
        }
        for (playerId in roleInstructions.keys) {
            require(starters.any { it.playerId == playerId }) {
                "TeamMatchInput: instrução para não titular (clube ${clubId.value})"
            }
        }
    }

    fun player(playerId: PlayerId): PlayerMatchInput? =
        (starters + bench).firstOrNull { it.playerId == playerId }
}

/**
 * Placar agregado do confronto antes desta partida (jogo de volta de
 * mata-mata ida/volta), na perspectiva mandante/visitante DESTA partida.
 * Sem isto o motor só enxerga o placar do jogo: volta decisiva que empata
 * o agregado (ida 2x0, volta 0x2) não gerava disputa de pênaltis e o
 * confronto ficava sem vencedor. Jogo único e ida usam [NONE].
 */
data class AggregateScoreBeforeMatch(
    val homeGoals: Int = 0,
    val awayGoals: Int = 0,
) {
    init {
        require(homeGoals >= 0 && awayGoals >= 0) {
            "AggregateScoreBeforeMatch: gols negativos $homeGoals x $awayGoals"
        }
    }

    val isEmpty: Boolean get() = homeGoals == 0 && awayGoals == 0

    companion object {
        val NONE: AggregateScoreBeforeMatch = AggregateScoreBeforeMatch()
    }
}

/** Contexto da partida que não é dos times. */
data class MatchContext(
    /** Jogo em campo neutro: sem vantagem de mando. */
    val neutralVenue: Boolean = false,
    /** Mata-mata: empate exige vencedor nos pênaltis. */
    val requiresWinner: Boolean = false,
    /**
     * Prorrogação quando a competição pede: 0 (pênaltis direto no empate)
     * ou 30 (dois tempos de 15; empate persistindo vai aos pênaltis).
     * Só faz sentido com [requiresWinner].
     */
    val extraTimeMinutes: Int = 0,
    /** Importância 0..100 (final > jogo comum): mexe em ritmo e cartões. */
    val importance: Int = 50,
    /**
     * Agregado do confronto antes do apito inicial (volta de ida/volta).
     * Com [requiresWinner], prorrogação e pênaltis decidem pelo agregado
     * empatado, não só pelo placar desta partida.
     */
    val aggregateBefore: AggregateScoreBeforeMatch = AggregateScoreBeforeMatch.NONE,
) {
    init {
        require(importance in 0..100) { "MatchContext.importance fora de 0..100: $importance" }
        require(extraTimeMinutes == 0 || extraTimeMinutes == 30) {
            "MatchContext.extraTimeMinutes deve ser 0 ou 30: $extraTimeMinutes"
        }
        require(extraTimeMinutes == 0 || requiresWinner) {
            "MatchContext: prorrogação exige requiresWinner"
        }
        require(aggregateBefore.isEmpty || requiresWinner) {
            "MatchContext: agregado de confronto exige requiresWinner"
        }
    }

    /** Último minuto jogável se houver prorrogação (90 ou 120). */
    val maxMinute: Int get() = 90 + extraTimeMinutes
}

data class MatchInput(
    val home: TeamMatchInput,
    val away: TeamMatchInput,
    val context: MatchContext = MatchContext(),
) {
    init {
        require(home.clubId != away.clubId) { "MatchInput: clube contra si mesmo" }
        val homeIds = (home.starters + home.bench).map { it.playerId }.toSet()
        val awayIds = (away.starters + away.bench).map { it.playerId }.toSet()
        require(homeIds.intersect(awayIds).isEmpty()) {
            "MatchInput: jogador escalado nos dois times"
        }
    }

    fun team(side: MatchSide): TeamMatchInput =
        if (side == MatchSide.HOME) home else away
}

/**
 * Força derivada e explicável por setor. Nunca overall solto: cada setor
 * nasce de quem joga, da função, dos atributos do setor, forma, moral,
 * condição física e entrosamento — e [explanation] diz de onde veio.
 */
data class TeamStrengthBreakdown(
    val attack: Double,
    val creation: Double,
    val midfield: Double,
    val defence: Double,
    val goalkeeping: Double,
    val pressing: Double,
    val transition: Double,
    val setPiece: Double,
    /** Média ponderada dos setores, para leitura rápida. */
    val overall: Double,
    val explanation: List<String>,
)

/** Expectativa do modelo para um time, antes do sorteio. */
data class TeamExpectation(
    val expectedGoals: Double,
    val expectedChances: Double,
    val expectedPossessionPercent: Double,
    val strength: TeamStrengthBreakdown,
)

data class MatchExpectation(
    val home: TeamExpectation,
    val away: TeamExpectation,
)

/** Comando durante a partida. Validado pelo motor; inválido é rejeitado. */
sealed interface MatchCommand {
    val minute: Int
    val side: MatchSide

    data class Substitution(
        override val minute: Int,
        override val side: MatchSide,
        val playerOffId: PlayerId,
        val playerOnId: PlayerId,
    ) : MatchCommand

    data class ChangePreset(
        override val minute: Int,
        override val side: MatchSide,
        val newPreset: TacticalPreset,
    ) : MatchCommand
}

/** Por que um comando foi rejeitado. Erro tipado, nunca exceção de fluxo. */
sealed interface MatchCommandError {
    val command: MatchCommand

    data class InvalidMinute(override val command: MatchCommand) : MatchCommandError
    data class PlayerNotOnPitch(override val command: MatchCommand) : MatchCommandError
    data class PlayerNotOnBench(override val command: MatchCommand) : MatchCommandError
    data class PlayerUnavailable(override val command: MatchCommand) : MatchCommandError
    data class SubstitutionLimitReached(override val command: MatchCommand) : MatchCommandError
    data class GoalkeeperMustRemain(override val command: MatchCommand) : MatchCommandError
}

/** Evento da partida detalhada, em ordem cronológica. */
sealed interface MatchEvent {
    val minute: Int

    data class KickOff(override val minute: Int = 0) : MatchEvent
    data class HalfTime(override val minute: Int = 45, val homeGoals: Int, val awayGoals: Int) :
        MatchEvent

    data class FullTime(override val minute: Int = 90, val homeGoals: Int, val awayGoals: Int) :
        MatchEvent

    data class Chance(
        override val minute: Int,
        val side: MatchSide,
        val shooterId: PlayerId,
        val assistId: PlayerId?,
        val zone: ChanceZone,
        /** Qualidade da chance, 0..1. Gol é conversão sobre este valor. */
        val xg: Double,
        val outcome: ChanceOutcome,
        val homeGoalsAfter: Int,
        val awayGoalsAfter: Int,
    ) : MatchEvent

    data class YellowCard(
        override val minute: Int,
        val side: MatchSide,
        val playerId: PlayerId,
        /** Segundo amarelo do mesmo jogador: vem acompanhado de expulsão. */
        val secondYellow: Boolean,
    ) : MatchEvent

    data class RedCard(
        override val minute: Int,
        val side: MatchSide,
        val playerId: PlayerId,
        val straightRed: Boolean,
    ) : MatchEvent

    data class Injury(
        override val minute: Int,
        val side: MatchSide,
        val playerId: PlayerId,
        val injuryType: String,
        val weeksOut: Int,
        /** Causa legível: carga, fadiga, choque. */
        val cause: String,
    ) : MatchEvent

    data class SubstitutionMade(
        override val minute: Int,
        val side: MatchSide,
        val playerOffId: PlayerId,
        val playerOnId: PlayerId,
        /** Forçada por lesão/expulsão do goleiro, sem comando do treinador. */
        val forced: Boolean,
    ) : MatchEvent

    data class PresetChanged(
        override val minute: Int,
        val side: MatchSide,
        val newPresetId: String,
    ) : MatchEvent

    data class PenaltyShootout(
        override val minute: Int = 90,
        val winnerSide: MatchSide,
        val homeScored: Int,
        val awayScored: Int,
    ) : MatchEvent
}

/** Estatísticas de um time, derivadas dos eventos (nunca inventadas). */
data class TeamMatchStats(
    val goals: Int,
    val xg: Double,
    val shots: Int,
    val shotsOnTarget: Int,
    val possessionPercent: Double,
    val passes: Int,
    val passAccuracyPercent: Double,
    val corners: Int,
    val fouls: Int,
    val yellowCards: Int,
    val redCards: Int,
    val saves: Int,
)

/** Desempenho e consequência física de um jogador na partida. */
data class PlayerMatchOutcome(
    val playerId: PlayerId,
    val side: MatchSide,
    /** Entrou como titular (não apenas participou). */
    val started: Boolean = false,
    /** Posição exercida na partida (para nota, forma e estatística). */
    val assignedPosition: Position = Position.CM,
    val minutesPlayed: Int,
    val goals: Int,
    val assists: Int,
    val shots: Int,
    val xg: Double,
    val saves: Int,
    val yellowCards: Int,
    val redCard: Boolean,
    /** Nota 4.0..10.0 derivada do desempenho, não sorteada. */
    val rating: Double,
    /** Condição física ao fim do jogo, 0..100 (entra no estado de carreira). */
    val fitnessAfter: Int,
    /** Fadiga acumulada no jogo, 0..100: preço do preset e dos minutos. */
    val fatigueLoad: Int,
    val injuryType: String? = null,
    val injuryWeeksOut: Int = 0,
    /** Causa legível da lesão, quando houve. */
    val injuryCause: String = "",
    /** Suspensão gerada (expulsão): jogos a cumprir. */
    val suspensionMatches: Int = 0,
)

/** Resultado completo de uma partida, nas duas resoluções. */
data class MatchResultDetail(
    val homeGoals: Int,
    val awayGoals: Int,
    val homeStats: TeamMatchStats,
    val awayStats: TeamMatchStats,
    val expectation: MatchExpectation,
    val playerOutcomes: List<PlayerMatchOutcome>,
    /** Eventos minuto a minuto; vazio na resolução agregada. */
    val events: List<MatchEvent>,
    val penaltyWinnerSide: MatchSide? = null,
    val homePenaltyGoals: Int = 0,
    val awayPenaltyGoals: Int = 0,
    /** Preset final de cada time (depois dos comandos). */
    val homePresetId: String,
    val awayPresetId: String,
    /** Houve prorrogação (empate aos 90 em competição que a pede). */
    val extraTimePlayed: Boolean = false,
    /**
     * Agregado do confronto antes desta partida, ecoado do contexto:
     * é o que legitima [penaltyWinnerSide] com placar decisivo na volta
     * (agregado empatado) para quem consome o detalhe.
     */
    val aggregateBefore: AggregateScoreBeforeMatch = AggregateScoreBeforeMatch.NONE,
    /** Minuto do apito final: 90, ou 120 com prorrogação. */
    val endMinute: Int = 90,
) {
    /** Vencedor do confronto: agregado (volta) ou placar (jogo único). */
    val winnerSide: MatchSide?
        get() {
            val aggregateHome = homeGoals + aggregateBefore.homeGoals
            val aggregateAway = awayGoals + aggregateBefore.awayGoals
            return when {
                aggregateHome > aggregateAway -> MatchSide.HOME
                aggregateAway > aggregateHome -> MatchSide.AWAY
                else -> penaltyWinnerSide
            }
        }
}

sealed interface MatchSimulationResult {
    data class Success(val result: MatchResultDetail) : MatchSimulationResult
    data class Failure(val errors: List<MatchCommandError>) : MatchSimulationResult
}

/** Linha de posição de uma posição, para pesos de setor. */
internal fun Position.isGoalkeeper(): Boolean = line == PositionLine.GOALKEEPER
