package com.kaiser.promanager.core.model

/**
 * Táticas e escalação persistidas por clube.
 *
 * O preset continua sendo o estilo/impacto ([TacticalPreset]); este estado
 * guarda as escolhas do treinador: formação, XI com função e instrução,
 * banco, capitão e cobradores. É a mesma estrutura para o clube do usuário
 * e para a CPU — quem valida/monta é o `TacticsEngine`, nunca a tela.
 *
 * Invariantes estruturais vivem aqui (tamanhos, duplicados, capitão e
 * cobradores dentro do XI). Disponibilidade (lesão/suspensão na competição),
 * pertencimento ao clube e encaixe de posição dependem do mundo e são
 * cobrados pelo motor de táticas na hora do comando e de novo, com reparo
 * do auxiliar, na hora da partida.
 */

/** Formações jogáveis; [slots] é a verdade estrutural das 11 vagas. */
enum class Formation(val label: String, val slots: List<Position>) {
    F_4_4_2(
        "4-4-2",
        listOf(
            Position.GK,
            Position.RB, Position.CB, Position.CB, Position.LB,
            Position.RM, Position.CM, Position.CM, Position.LM,
            Position.ST, Position.ST,
        ),
    ),
    F_4_3_3(
        "4-3-3",
        listOf(
            Position.GK,
            Position.RB, Position.CB, Position.CB, Position.LB,
            Position.CM, Position.CM, Position.CM,
            Position.RW, Position.ST, Position.LW,
        ),
    ),
    F_4_2_3_1(
        "4-2-3-1",
        listOf(
            Position.GK,
            Position.RB, Position.CB, Position.CB, Position.LB,
            Position.DM, Position.DM,
            Position.RW, Position.AM, Position.LW,
            Position.ST,
        ),
    ),
    F_4_1_4_1(
        "4-1-4-1",
        listOf(
            Position.GK,
            Position.RB, Position.CB, Position.CB, Position.LB,
            Position.DM,
            Position.RM, Position.CM, Position.CM, Position.LM,
            Position.ST,
        ),
    ),
    F_3_5_2(
        "3-5-2",
        listOf(
            Position.GK,
            Position.CB, Position.CB, Position.CB,
            Position.RWB, Position.CM, Position.DM, Position.CM, Position.LWB,
            Position.ST, Position.ST,
        ),
    ),
    F_5_3_2(
        "5-3-2",
        listOf(
            Position.GK,
            Position.RWB, Position.CB, Position.CB, Position.CB, Position.LWB,
            Position.CM, Position.CM, Position.CM,
            Position.ST, Position.ST,
        ),
    ),
    ;

    init {
        require(slots.size == 11) { "Formation $label sem 11 vagas" }
        require(slots.count { it == Position.GK } == 1) {
            "Formation $label sem exatamente um goleiro"
        }
    }

    companion object {
        /** Formação escrita do preset ("4-3-3") para a formação jogável. */
        fun fromLabel(label: String): Formation? =
            values().firstOrNull { it.label == label.trim() }
    }
}

/**
 * Instrução individual por função. Nem toda instrução faz sentido em toda
 * função/preset: o motor de táticas recusa combinação não suportada com
 * erro tipado, em vez de guardar uma instrução decorativa.
 */
enum class RoleInstruction {
    DEFAULT,
    /** Sobe mais: laterais/alas/meias/ pontas atacando o espaço. */
    ATTACKING,
    /** Segura a posição e protege as costas. */
    DEFENSIVE,
    /** Fica na zona, sem perseguir a bola (volante/zagueiro/meia central). */
    HOLD_POSITION,
    /** Liberdade para sair da função e procurar a bola. */
    ROAM,
    /** Pressiona mais que o bloco; exige preset de pressão. */
    PRESS_MORE,
    /** Poupa pressão e guarda posição; exige preset sem pressão alta. */
    PRESS_LESS,
    /** Ponta cortando para dentro. */
    CUT_INSIDE,
    /** Ponta/lateral mantendo a largura. */
    STAY_WIDE,
}

/** Cobranças de bola parada atribuídas a um titular. */
enum class SetPieceDuty { PENALTY, FREE_KICK, CORNER }

/** Uma vaga do XI: função exercida, jogador e instrução. */
data class LineupSlot(
    val position: Position,
    val playerId: PlayerId,
    val instruction: RoleInstruction = RoleInstruction.DEFAULT,
)

/**
 * Escolhas táticas de um clube. [starters] pode estar incompleto enquanto o
 * treinador monta (a tela mostra o que falta); escalação de partida exige
 * XI completo e válido — quem garante é o auxiliar no reparo de última hora.
 * [assistantManaged] = auxiliar mantém a escalação sozinho (padrão da CPU e
 * de quem não quer microgerenciar); qualquer comando manual desliga.
 */
data class ClubTacticsState(
    val formation: Formation = Formation.F_4_4_2,
    val starters: List<LineupSlot> = emptyList(),
    /** Banco ordenado, no máximo [MAX_BENCH]. */
    val bench: List<PlayerId> = emptyList(),
    val captainId: PlayerId? = null,
    val setPieceTakers: Map<SetPieceDuty, PlayerId> = emptyMap(),
    val assistantManaged: Boolean = true,
) {
    init {
        require(starters.size <= 11) { "ClubTacticsState: XI com ${starters.size} jogadores" }
        require(bench.size <= MAX_BENCH) { "ClubTacticsState: banco com ${bench.size} jogadores" }
        val ids = starters.map { it.playerId } + bench
        require(ids.size == ids.distinct().size) {
            "ClubTacticsState: jogador duplicado entre XI e banco"
        }
        require(starters.count { it.position == Position.GK } <= 1) {
            "ClubTacticsState: mais de um goleiro no XI"
        }
        if (captainId != null) {
            require(starters.any { it.playerId == captainId }) {
                "ClubTacticsState: capitão fora do XI"
            }
        }
        for ((duty, takerId) in setPieceTakers) {
            require(starters.any { it.playerId == takerId }) {
                "ClubTacticsState: cobrador de $duty fora do XI"
            }
        }
    }

    val isComplete: Boolean get() = starters.size == 11

    fun slotOf(playerId: PlayerId): LineupSlot? =
        starters.firstOrNull { it.playerId == playerId }

    companion object {
        /** Banco de partida: 9 relacionados, como o provedor já montava. */
        const val MAX_BENCH: Int = 9
    }
}
