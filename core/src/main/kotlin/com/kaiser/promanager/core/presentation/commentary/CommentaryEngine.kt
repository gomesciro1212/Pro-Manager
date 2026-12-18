package com.kaiser.promanager.core.presentation.commentary

import com.kaiser.promanager.core.match.ChanceOutcome
import com.kaiser.promanager.core.match.ChanceZone
import com.kaiser.promanager.core.match.MatchEvent
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.match.opponent
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.PlayingStyle
import com.kaiser.promanager.core.model.TacticalPresets

/**
 * Gera a narração PT-BR a partir dos eventos reais da partida.
 *
 * Determinístico e sem RNG do mundo: a escolha do modelo usa hash próprio
 * sobre identidade da partida, índice/minuto do evento e contexto. A janela
 * anti-repetição ([ANTI_REPETITION_WINDOW] frases) impede repetir o mesmo
 * modelo — e, quando há alternativa, o mesmo texto — em sequência curta.
 *
 * Evento sem os nomes necessários na entrada não gera frase inventada: ele
 * entra no contexto (placar, contagens) e a linha é simplesmente omitida.
 * Lista vazia gera narração vazia; abertura só existe com evento de apito
 * inicial.
 */
object CommentaryEngine {

    /** Frases recentes que não podem repetir modelo. */
    const val ANTI_REPETITION_WINDOW: Int = 6

    /** Narração completa da lista de eventos, em ordem. */
    fun generate(
        info: CommentaryMatchInfo,
        events: List<MatchEvent>,
    ): List<CommentaryLine> {
        val context = Context(info)
        val lines = ArrayList<CommentaryLine>()
        val recentTemplateIds = ArrayList<String>()
        val recentTexts = ArrayList<String>()
        for ((index, event) in events.withIndex()) {
            val line = context.lineFor(index, event, recentTemplateIds, recentTexts)
            if (line != null) {
                lines.add(line)
                recentTemplateIds.add(line.templateId)
                recentTexts.add(line.text)
            }
            context.advance(event)
        }
        return lines
    }

    /** Narração até o evento dado (inclusive), com a mesma anti-repetição. */
    fun linesUpTo(
        info: CommentaryMatchInfo,
        events: List<MatchEvent>,
        upToEventIndex: Int,
    ): List<CommentaryLine> {
        if (upToEventIndex < 0 || events.isEmpty()) return emptyList()
        val end = minOf(upToEventIndex, events.lastIndex)
        return generate(info, events.subList(0, end + 1))
    }

    /**
     * Frase de um evento específico, com contexto e anti-repetição do
     * prefixo anterior. `null` quando faltam nomes ou não há modelo elegível.
     */
    fun lineForEvent(
        info: CommentaryMatchInfo,
        events: List<MatchEvent>,
        eventIndex: Int,
    ): CommentaryLine? {
        if (eventIndex !in events.indices) return null
        return linesUpTo(info, events, eventIndex)
            .firstOrNull { it.eventIndex == eventIndex }
    }

    /** Contexto acumulado do prefixo já narrado. */
    private class Context(private val info: CommentaryMatchInfo) {
        private var homeGoals: Int = 0
        private var awayGoals: Int = 0
        private val goalsByPlayer: MutableMap<PlayerId, Int> = HashMap()
        private val chanceMinutesBySide: MutableMap<MatchSide, MutableList<Int>> = HashMap()
        private var homePresetId: String? = info.homePresetId
        private var awayPresetId: String? = info.awayPresetId

        fun advance(event: MatchEvent) {
            when (event) {
                is MatchEvent.Chance -> {
                    homeGoals = event.homeGoalsAfter
                    awayGoals = event.awayGoalsAfter
                    chanceMinutesBySide
                        .getOrPut(event.side) { ArrayList() }
                        .add(event.minute)
                    if (event.outcome == ChanceOutcome.GOAL) {
                        goalsByPlayer[event.shooterId] =
                            (goalsByPlayer[event.shooterId] ?: 0) + 1
                    }
                }
                is MatchEvent.HalfTime -> {
                    homeGoals = event.homeGoals
                    awayGoals = event.awayGoals
                }
                is MatchEvent.FullTime -> {
                    homeGoals = event.homeGoals
                    awayGoals = event.awayGoals
                }
                is MatchEvent.PresetChanged -> {
                    if (event.side == MatchSide.HOME) {
                        homePresetId = event.newPresetId
                    } else {
                        awayPresetId = event.newPresetId
                    }
                }
                else -> Unit
            }
        }

        fun lineFor(
            index: Int,
            event: MatchEvent,
            recentTemplateIds: List<String>,
            recentTexts: List<String>,
        ): CommentaryLine? {
            val kind = kindOf(event)
            val tags = tagsFor(event)
            val values = valuesFor(event)
            val eligible = CommentaryCatalog.templatesFor(kind).filter { template ->
                template.requiredTags.all { it in tags } &&
                    CommentaryCatalog.placeholdersOf(template).all { it in values }
            }
            if (eligible.isEmpty()) return null

            val pool = specificityPool(eligible)
            val start = (hashFor(index, event) % pool.size).toInt()
            val recentIds = recentTemplateIds.takeLast(ANTI_REPETITION_WINDOW).toSet()
            val recentTextSet = recentTexts.takeLast(ANTI_REPETITION_WINDOW).toSet()

            var fallback: CommentaryTemplate? = null
            for (offset in pool.indices) {
                val template = pool[(start + offset) % pool.size]
                val text = render(template, values) ?: continue
                if (template.id in recentIds) continue
                if (fallback == null) fallback = template
                if (text !in recentTextSet) {
                    return CommentaryLine(index, event.minute, kind, template.id, text)
                }
            }
            val chosen = fallback ?: pool[start]
            val text = render(chosen, values) ?: return null
            return CommentaryLine(index, event.minute, kind, chosen.id, text)
        }

        /**
         * Modelos mais específicos primeiro: acumula faixas de especificidade
         * até ter opções suficientes para a anti-repetição trabalhar.
         */
        private fun specificityPool(
            eligible: List<CommentaryTemplate>,
        ): List<CommentaryTemplate> {
            val sorted = eligible.sortedWith(
                compareByDescending<CommentaryTemplate> { it.requiredTags.size }
                    .thenBy { it.id },
            )
            val pool = ArrayList<CommentaryTemplate>()
            var index = 0
            while (index < sorted.size && pool.size < ANTI_REPETITION_WINDOW + 1) {
                val specificity = sorted[index].requiredTags.size
                while (index < sorted.size &&
                    sorted[index].requiredTags.size == specificity
                ) {
                    pool.add(sorted[index])
                    index++
                }
            }
            return pool
        }

        private fun render(
            template: CommentaryTemplate,
            values: Map<String, String>,
        ): String? {
            var text = template.pattern
            for ((key, value) in values) {
                text = text.replace("{$key}", value)
            }
            return if (text.contains('{') || text.contains('}')) null else text
        }

        private fun kindOf(event: MatchEvent): CommentaryKind = when (event) {
            is MatchEvent.KickOff -> CommentaryKind.OPENING
            is MatchEvent.Chance ->
                if (event.outcome == ChanceOutcome.GOAL) {
                    CommentaryKind.GOAL
                } else {
                    CommentaryKind.CHANCE
                }
            is MatchEvent.YellowCard -> CommentaryKind.YELLOW_CARD
            is MatchEvent.RedCard -> CommentaryKind.RED_CARD
            is MatchEvent.Injury -> CommentaryKind.INJURY
            is MatchEvent.SubstitutionMade -> CommentaryKind.SUBSTITUTION
            is MatchEvent.PresetChanged -> CommentaryKind.PRESET_CHANGE
            is MatchEvent.HalfTime -> CommentaryKind.HALF_TIME
            is MatchEvent.FullTime -> CommentaryKind.FULL_TIME
            is MatchEvent.PenaltyShootout -> CommentaryKind.SHOOTOUT
        }

        private fun tagsFor(event: MatchEvent): Set<CommentaryTag> {
            val tags = HashSet<CommentaryTag>()
            when (event) {
                is MatchEvent.KickOff -> {
                    if (presetNameOf(MatchSide.HOME) != null &&
                        presetNameOf(MatchSide.AWAY) != null
                    ) {
                        tags.add(CommentaryTag.PRESETS_KNOWN)
                    }
                }
                is MatchEvent.Chance -> {
                    if (event.minute >= 80) tags.add(CommentaryTag.LATE)
                    if (event.minute <= 10) tags.add(CommentaryTag.EARLY)
                    if (event.xg >= 0.35) tags.add(CommentaryTag.BIG_CHANCE)
                    if (event.xg <= 0.08) tags.add(CommentaryTag.LOW_XG)
                    if (event.assistId != null) tags.add(CommentaryTag.ASSIST)
                    when (event.zone) {
                        ChanceZone.COUNTER -> tags.add(CommentaryTag.COUNTER)
                        ChanceZone.SET_PIECE -> tags.add(CommentaryTag.SET_PIECE)
                        ChanceZone.HIGH_TURNOVER -> tags.add(CommentaryTag.HIGH_TURNOVER)
                        else -> Unit
                    }
                    val style = presetStyleOf(event.side)
                    if (style == PlayingStyle.HIGH_PRESS &&
                        event.zone == ChanceZone.HIGH_TURNOVER
                    ) {
                        tags.add(CommentaryTag.PRESSING_STYLE)
                    }
                    if (style == PlayingStyle.COUNTER_ATTACK &&
                        event.zone == ChanceZone.COUNTER
                    ) {
                        tags.add(CommentaryTag.COUNTER_STYLE)
                    }
                    val recentChances = (chanceMinutesBySide[event.side] ?: emptyList())
                        .count { it >= event.minute - 10 }
                    if (recentChances + 1 >= 3) tags.add(CommentaryTag.TEAM_PRESSURE)
                    when (event.outcome) {
                        ChanceOutcome.GOAL -> {
                            val beforeFor = goalsOf(event.side)
                            val beforeAgainst = goalsOf(event.side.opponent())
                            val afterFor = beforeFor + 1
                            when {
                                afterFor == beforeAgainst ->
                                    tags.add(CommentaryTag.EQUALIZER)
                                beforeFor == beforeAgainst ->
                                    tags.add(CommentaryTag.GO_AHEAD)
                                beforeFor > beforeAgainst ->
                                    tags.add(CommentaryTag.EXTEND_LEAD)
                                else -> tags.add(CommentaryTag.REDUCE_DEFICIT)
                            }
                            val scorerGoalsBefore = goalsByPlayer[event.shooterId] ?: 0
                            if (scorerGoalsBefore == 1) {
                                tags.add(CommentaryTag.SECOND_GOAL_OF_PLAYER)
                            }
                            if (scorerGoalsBefore == 2) {
                                tags.add(CommentaryTag.HAT_TRICK_OF_PLAYER)
                            }
                        }
                        ChanceOutcome.SAVED -> tags.add(CommentaryTag.SAVED)
                        ChanceOutcome.OFF_TARGET -> tags.add(CommentaryTag.OFF_TARGET)
                        ChanceOutcome.BLOCKED -> tags.add(CommentaryTag.BLOCKED)
                        ChanceOutcome.WOODWORK -> tags.add(CommentaryTag.WOODWORK)
                    }
                }
                is MatchEvent.YellowCard -> {
                    if (event.secondYellow) tags.add(CommentaryTag.SECOND_YELLOW)
                }
                is MatchEvent.RedCard -> {
                    tags.add(
                        if (event.straightRed) {
                            CommentaryTag.STRAIGHT_RED
                        } else {
                            CommentaryTag.SECOND_YELLOW
                        },
                    )
                }
                is MatchEvent.SubstitutionMade -> {
                    if (event.forced) tags.add(CommentaryTag.FORCED_SUBSTITUTION)
                }
                is MatchEvent.HalfTime -> {
                    tags.add(
                        if (event.homeGoals == event.awayGoals) {
                            CommentaryTag.HALF_TIME_DRAW
                        } else {
                            CommentaryTag.HALF_TIME_LEAD
                        },
                    )
                }
                is MatchEvent.FullTime -> {
                    tags.add(
                        if (event.homeGoals == event.awayGoals) {
                            CommentaryTag.FULL_TIME_DRAW
                        } else {
                            CommentaryTag.FULL_TIME_WINNER
                        },
                    )
                }
                else -> Unit
            }
            return tags
        }

        private fun goalsOf(side: MatchSide): Int =
            if (side == MatchSide.HOME) homeGoals else awayGoals

        private fun presetIdOf(side: MatchSide): String? =
            if (side == MatchSide.HOME) homePresetId else awayPresetId

        private fun presetStyleOf(side: MatchSide): PlayingStyle? =
            presetIdOf(side)?.let { TacticalPresets.byId(it)?.style }

        private fun presetNameOf(side: MatchSide): String? {
            val presetId = presetIdOf(side) ?: return null
            TacticalPresets.byId(presetId)?.let { return it.name }
            // Preset customizado: só o nome inicial fornecido pela tela.
            return if (side == MatchSide.HOME) {
                if (presetId == info.homePresetId) info.homePresetName else null
            } else {
                if (presetId == info.awayPresetId) info.awayPresetName else null
            }
        }

        private fun clubName(side: MatchSide): String? {
            val name = if (side == MatchSide.HOME) info.homeClubName else info.awayClubName
            return name.takeIf { it.isNotBlank() }
        }

        private fun playerName(playerId: PlayerId): String? =
            info.playerNames[playerId]?.takeIf { it.isNotBlank() }

        private fun scoreText(home: Int, away: Int): String? {
            val homeName = clubName(MatchSide.HOME) ?: return null
            val awayName = clubName(MatchSide.AWAY) ?: return null
            return "$homeName $home x $away $awayName"
        }

        private fun valuesFor(event: MatchEvent): Map<String, String> {
            val values = HashMap<String, String>()
            values["minute"] = "${event.minute}'"
            when (event) {
                is MatchEvent.KickOff -> {
                    clubName(MatchSide.HOME)?.let { values["club"] = it }
                    clubName(MatchSide.AWAY)?.let { values["opponent"] = it }
                    presetNameOf(MatchSide.HOME)?.let { values["homePreset"] = it }
                    presetNameOf(MatchSide.AWAY)?.let { values["awayPreset"] = it }
                }
                is MatchEvent.Chance -> {
                    clubName(event.side)?.let { values["club"] = it }
                    clubName(event.side.opponent())?.let { values["opponent"] = it }
                    playerName(event.shooterId)?.let { values["player"] = it }
                    event.assistId?.let { assistId ->
                        playerName(assistId)?.let { values["assist"] = it }
                    }
                    scoreText(event.homeGoalsAfter, event.awayGoalsAfter)
                        ?.let { values["score"] = it }
                    values["xg"] = formatXg(event.xg)
                }
                is MatchEvent.YellowCard -> {
                    clubName(event.side)?.let { values["club"] = it }
                    playerName(event.playerId)?.let { values["player"] = it }
                }
                is MatchEvent.RedCard -> {
                    clubName(event.side)?.let { values["club"] = it }
                    playerName(event.playerId)?.let { values["player"] = it }
                }
                is MatchEvent.Injury -> {
                    clubName(event.side)?.let { values["club"] = it }
                    playerName(event.playerId)?.let { values["player"] = it }
                    if (event.injuryType.isNotBlank()) {
                        values["injuryType"] = event.injuryType
                    }
                    values["weeks"] = if (event.weeksOut == 1) {
                        "1 semana"
                    } else {
                        "${event.weeksOut} semanas"
                    }
                    if (event.cause.isNotBlank()) values["cause"] = event.cause
                }
                is MatchEvent.SubstitutionMade -> {
                    clubName(event.side)?.let { values["club"] = it }
                    playerName(event.playerOffId)?.let { values["playerOff"] = it }
                    playerName(event.playerOnId)?.let { values["playerOn"] = it }
                }
                is MatchEvent.PresetChanged -> {
                    clubName(event.side)?.let { values["club"] = it }
                    // Nome do novo preset: só se for de fábrica conhecido.
                    TacticalPresets.byId(event.newPresetId)?.let {
                        values["preset"] = it.name
                    }
                }
                is MatchEvent.HalfTime -> {
                    scoreText(event.homeGoals, event.awayGoals)
                        ?.let { values["score"] = it }
                    if (event.homeGoals != event.awayGoals) {
                        val leaderSide = if (event.homeGoals > event.awayGoals) {
                            MatchSide.HOME
                        } else {
                            MatchSide.AWAY
                        }
                        clubName(leaderSide)?.let { values["leader"] = it }
                    }
                }
                is MatchEvent.FullTime -> {
                    clubName(MatchSide.HOME)?.let { values["club"] = it }
                    clubName(MatchSide.AWAY)?.let { values["opponent"] = it }
                    scoreText(event.homeGoals, event.awayGoals)
                        ?.let { values["score"] = it }
                    if (event.homeGoals != event.awayGoals) {
                        val winnerSide = if (event.homeGoals > event.awayGoals) {
                            MatchSide.HOME
                        } else {
                            MatchSide.AWAY
                        }
                        clubName(winnerSide)?.let { values["winner"] = it }
                        clubName(winnerSide.opponent())?.let { values["loser"] = it }
                    }
                }
                is MatchEvent.PenaltyShootout -> {
                    val winnerSide = event.winnerSide
                    val winnerName = clubName(winnerSide)
                    val loserName = clubName(winnerSide.opponent())
                    if (winnerName != null) values["winner"] = winnerName
                    if (loserName != null) values["loser"] = loserName
                    if (winnerName != null && loserName != null) {
                        val winnerGoals = if (winnerSide == MatchSide.HOME) {
                            event.homeScored
                        } else {
                            event.awayScored
                        }
                        val loserGoals = if (winnerSide == MatchSide.HOME) {
                            event.awayScored
                        } else {
                            event.homeScored
                        }
                        values["shootoutScore"] =
                            "$winnerName $winnerGoals x $loserGoals $loserName"
                    }
                }
            }
            return values
        }

        private fun formatXg(xg: Double): String {
            val hundredths = kotlin.math.round(xg * 100.0).toInt().coerceIn(0, 100)
            val whole = hundredths / 100
            val fraction = hundredths % 100
            val fractionText = if (fraction < 10) "0$fraction" else fraction.toString()
            return "$whole,$fractionText"
        }

        private fun hashFor(index: Int, event: MatchEvent): Long {
            var hash = -3750763034362895579L
            fun mix(value: Long) {
                hash = hash xor value
                hash *= 1099511628211L
                hash = hash xor (hash ushr 29)
            }
            for (char in info.homeClubName) mix(char.code.toLong())
            for (char in info.awayClubName) mix(char.code.toLong() * 31L)
            mix(index.toLong())
            mix(event.minute.toLong())
            when (event) {
                is MatchEvent.Chance -> {
                    mix(event.shooterId.value)
                    mix(event.side.ordinal.toLong())
                    mix(event.outcome.ordinal.toLong())
                    mix((event.xg * 1000.0).toLong())
                }
                is MatchEvent.YellowCard -> mix(event.playerId.value)
                is MatchEvent.RedCard -> mix(event.playerId.value)
                is MatchEvent.Injury -> mix(event.playerId.value)
                is MatchEvent.SubstitutionMade -> {
                    mix(event.playerOffId.value)
                    mix(event.playerOnId.value)
                }
                is MatchEvent.PresetChanged -> {
                    for (char in event.newPresetId) mix(char.code.toLong())
                }
                else -> mix(event.minute.toLong() * 7L)
            }
            return if (hash == Long.MIN_VALUE) 0L else kotlin.math.abs(hash)
        }
    }
}
