package com.kaiser.promanager.core.presentation.commentary

import com.kaiser.promanager.core.model.PlayerId

/**
 * Narração/comentários PT-BR da partida assistida.
 *
 * Regra central: frase só nasce de evento real do motor
 * ([com.kaiser.promanager.core.match.MatchEvent]). Nenhuma frase afirma fato
 * que o evento não contém — sem posse inventada, sem cobrança de pênalti
 * detalhada que o evento agregado não traz, sem intenção tática presumida em
 * substituição comum. Nome de jogador/clube vem sempre da entrada; se o nome
 * necessário não foi fornecido, a frase é omitida em vez de inventada.
 *
 * A seleção de frase é determinística (hash próprio, sem RNG do mundo): a
 * mesma partida gera a mesma narração, e uma janela anti-repetição impede a
 * mesma frase em sequência curta.
 */

/** Informações de exibição que a narração pode citar. */
data class CommentaryMatchInfo(
    val homeClubName: String,
    val awayClubName: String,
    /** Nome de exibição por jogador (titulares e banco dos dois times). */
    val playerNames: Map<PlayerId, String>,
    /** Preset inicial de cada time, quando conhecido pela tela. */
    val homePresetId: String? = null,
    val awayPresetId: String? = null,
    /** Nome do preset inicial customizado, quando não é de fábrica. */
    val homePresetName: String? = null,
    val awayPresetName: String? = null,
)

enum class CommentaryKind {
    OPENING,
    GOAL,
    CHANCE,
    YELLOW_CARD,
    RED_CARD,
    INJURY,
    SUBSTITUTION,
    PRESET_CHANGE,
    HALF_TIME,
    FULL_TIME,
    SHOOTOUT,
}

/**
 * Contexto derivado do prefixo de eventos e do próprio evento. Cada marca só
 * entra quando o fato correspondente está nos eventos: empate/virada pelo
 * placar antes/depois, chance grande pelo xG registrado, pressão pela
 * sequência de chances do time, segundo gol pela contagem do prefixo etc.
 */
enum class CommentaryTag {
    EQUALIZER,
    GO_AHEAD,
    EXTEND_LEAD,
    REDUCE_DEFICIT,
    LATE,
    EARLY,
    BIG_CHANCE,
    LOW_XG,
    ASSIST,
    COUNTER,
    SET_PIECE,
    HIGH_TURNOVER,
    PRESSING_STYLE,
    COUNTER_STYLE,
    SECOND_GOAL_OF_PLAYER,
    HAT_TRICK_OF_PLAYER,
    TEAM_PRESSURE,
    SAVED,
    OFF_TARGET,
    BLOCKED,
    WOODWORK,
    SECOND_YELLOW,
    STRAIGHT_RED,
    FORCED_SUBSTITUTION,
    HALF_TIME_DRAW,
    HALF_TIME_LEAD,
    FULL_TIME_WINNER,
    FULL_TIME_DRAW,
    PRESETS_KNOWN,
}

/** Uma frase de narração ligada ao evento que a gerou. */
data class CommentaryLine(
    val eventIndex: Int,
    val minute: Int,
    val kind: CommentaryKind,
    /** ID do modelo do catálogo usado (auditoria da anti-repetição). */
    val templateId: String,
    val text: String,
)
