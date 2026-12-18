package com.kaiser.promanager.core.match

import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.RoleInstruction
import com.kaiser.promanager.core.model.SetPieceDuty
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.rng.RngStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Motor de partida do núcleo: um modelo, duas resoluções.
 *
 * - [simulateDetailed]: eventos minuto a minuto (chances com xG, cartões,
 *   lesões, substituições, mudança de preset), base dos comentários e do
 *   campo 2D.
 * - [simulateAggregate]: o mesmo modelo de chances sem materializar a
 *   linha do tempo, para as ligas de fundo. Como as duas resoluções geram
 *   chances do mesmo processo, as distribuições de placar são compatíveis
 *   por construção — o harness de calibração mede isso.
 *
 * Força é derivada por setor (quem joga, função, atributos do setor, forma,
 * moral, condição e entrosamento), nunca overall solto. O preset cobra:
 * pressão e contrapressão criam chance e fadiga; linha alta expõe as
 * costas para time direto; risco abre o jogo dos dois lados; posse reduz o
 * volume do adversário. Chance tem qualidade (xG) e gol é conversão sobre
 * ela, ajustada por finalização e goleiro. Estatística deriva dos eventos.
 *
 * Determinístico: toda aleatoriedade vem do [RngStream] recebido. A
 * simulação avança em ticks fixos de 1 minuto, independentes dos comandos:
 * adicionar um comando no minuto M não muda nenhum sorteio anterior a M,
 * então o prefixo já assistido é idêntico na re-simulação (contrato da
 * partida assistida, ver [AssistedMatchSession]). Comando inválido é
 * rejeitado com erro tipado — o que é invariante, antes de qualquer
 * sorteio; o que depende do estado em campo (lesão/expulsão anterior),
 * no minuto do comando, sem aplicar nada.
 */
object MatchEngine {

    /** Versão da semântica do motor; mudar constante exige subir e migrar. */
    const val ENGINE_VERSION: Int = 4

    const val MAX_SUBSTITUTIONS: Int = 5

    // ------------------------------------------------------------ força

    /** Força por setor de um time, com explicação legível. */
    fun strengthOf(team: TeamMatchInput): TeamStrengthBreakdown = strengthOf(
        players = team.starters,
        cohesion = team.cohesion,
        fatigueLoads = emptyMap(),
        captainId = team.captainId,
        setPieceTakers = team.setPieceTakers,
        roleInstructions = team.roleInstructions,
    )

    /** Expectativa pré-jogo dos dois times (sem sorteio). */
    fun expectation(input: MatchInput): MatchExpectation =
        expectationOf(
            home = RuntimeTeam(input.home),
            away = RuntimeTeam(input.away),
            context = input.context,
            homeGoals = 0,
            awayGoals = 0,
            minute = 0,
        )

    // ------------------------------------------------------------ simulação

    fun simulateDetailed(
        input: MatchInput,
        rng: RngStream,
        commands: List<MatchCommand> = emptyList(),
    ): MatchSimulationResult = simulate(input, rng, commands, detailed = true)

    /** Resolução agregada: mesmo modelo, sem linha do tempo de eventos. */
    fun simulateAggregate(
        input: MatchInput,
        rng: RngStream,
    ): MatchResultDetail =
        when (val result = simulate(input, rng, emptyList(), detailed = false)) {
            is MatchSimulationResult.Success -> result.result
            is MatchSimulationResult.Failure ->
                error("agregado sem comandos não pode falhar: ${result.errors}")
        }

    private fun simulate(
        input: MatchInput,
        rng: RngStream,
        commands: List<MatchCommand>,
        detailed: Boolean,
    ): MatchSimulationResult {
        val orderedCommands = commands.withIndex()
            .sortedWith(compareBy({ it.value.minute }, { it.index }))
            .map { it.value }
        val errors = validateCommands(input, orderedCommands)
        if (errors.isNotEmpty()) return MatchSimulationResult.Failure(errors)

        val home = RuntimeTeam(input.home)
        val away = RuntimeTeam(input.away)
        val teams = mapOf(MatchSide.HOME to home, MatchSide.AWAY to away)
        val events = mutableListOf<MatchEvent>()
        if (detailed) events += MatchEvent.KickOff()

        // Abertura do jogo compartilhada: fator latente que correlaciona o
        // volume dos dois times (jogo aberto ou travado), no espírito da
        // correção de placares baixos de Dixon-Coles.
        val openness = exp(normal(rng) * 0.16 - 0.0128).coerceIn(0.62, 1.58)

        // Ticks fixos de 1 minuto: a fronteira de segmento nunca depende
        // dos comandos, então comando novo não reescreve o passado.
        var commandCursor = 0
        var extraTimePlayed = false
        var endMinute = 90

        fun applyCommandsAt(minute: Int): MatchCommandError? {
            while (commandCursor < orderedCommands.size &&
                orderedCommands[commandCursor].minute == minute
            ) {
                val error = applyCommand(
                    orderedCommands[commandCursor], teams, events, detailed,
                )
                if (error != null) return error
                commandCursor++
            }
            return null
        }

        fun playMinute(minute: Int) {
            simulateSegment(
                home = home,
                away = away,
                context = input.context,
                fromMinute = minute,
                toMinute = minute + 1,
                openness = openness,
                rng = rng,
                events = events,
                detailed = detailed,
            )
        }

        for (minute in 0 until 90) {
            applyCommandsAt(minute)?.let {
                return MatchSimulationResult.Failure(listOf(it))
            }
            playMinute(minute)
            if (detailed && minute == 44) {
                events += MatchEvent.HalfTime(
                    homeGoals = home.goals,
                    awayGoals = away.goals,
                )
            }
        }

        // Prorrogação só quando a competição pede e o empate persiste
        // no agregado do confronto (jogo único: agregado = placar).
        if (input.context.extraTimeMinutes > 0 && aggregateTied(input, home, away)) {
            extraTimePlayed = true
            endMinute = input.context.maxMinute
            for (minute in 90 until endMinute) {
                applyCommandsAt(minute)?.let {
                    return MatchSimulationResult.Failure(listOf(it))
                }
                playMinute(minute)
            }
        }
        // Comando que nunca chegou (minuto de prorrogação que não houve)
        // é inválido: não aplicar em silêncio nem fingir que valeu.
        if (commandCursor < orderedCommands.size) {
            return MatchSimulationResult.Failure(
                orderedCommands.drop(commandCursor)
                    .map { MatchCommandError.InvalidMinute(it) },
            )
        }

        var penaltyWinner: MatchSide? = null
        var homePenaltyGoals = 0
        var awayPenaltyGoals = 0
        if (input.context.requiresWinner && aggregateTied(input, home, away)) {
            val shootout = penaltyShootout(home, away, rng, endMinute)
            penaltyWinner = shootout.first
            homePenaltyGoals = shootout.second
            awayPenaltyGoals = shootout.third
            if (detailed) {
                events += MatchEvent.PenaltyShootout(
                    minute = endMinute,
                    winnerSide = shootout.first,
                    homeScored = shootout.second,
                    awayScored = shootout.third,
                )
            }
        }
        if (detailed) {
            events += MatchEvent.FullTime(
                minute = endMinute,
                homeGoals = home.goals,
                awayGoals = away.goals,
            )
        }

        home.opponentGoals = away.goals
        away.opponentGoals = home.goals
        val sortedEvents = if (detailed) {
            events.withIndex()
                .sortedWith(compareBy({ it.value.minute }, { it.index }))
                .map { it.value }
        } else {
            emptyList()
        }
        return MatchSimulationResult.Success(
            MatchResultDetail(
                homeGoals = home.goals,
                awayGoals = away.goals,
                homeStats = home.stats(away),
                awayStats = away.stats(home),
                expectation = expectationOf(home, away, input.context, 0, 0, 0),
                playerOutcomes = home.outcomes(MatchSide.HOME) +
                    away.outcomes(MatchSide.AWAY),
                events = sortedEvents,
                penaltyWinnerSide = penaltyWinner,
                homePenaltyGoals = homePenaltyGoals,
                awayPenaltyGoals = awayPenaltyGoals,
                homePresetId = home.preset.id,
                awayPresetId = away.preset.id,
                extraTimePlayed = extraTimePlayed,
                aggregateBefore = input.context.aggregateBefore,
                endMinute = endMinute,
            ),
        )
    }

    // ------------------------------------------------------------ comandos

    /**
     * Validação invariante, antes de qualquer sorteio: minuto dentro da
     * partida possível, limite de substituições comandadas, jogador
     * existe no time, quem entra não é titular nem entra duas vezes e
     * goleiro só troca por goleiro. O que depende do estado em campo no
     * minuto do comando (quem saiu por lesão/expulsão, substituições
     * forçadas já gastas) é cobrado em [applyCommand].
     */
    private fun validateCommands(
        input: MatchInput,
        commands: List<MatchCommand>,
    ): List<MatchCommandError> {
        val errors = mutableListOf<MatchCommandError>()
        val substitutionsCommanded = mutableMapOf(MatchSide.HOME to 0, MatchSide.AWAY to 0)
        val commandedOn = mutableMapOf(
            MatchSide.HOME to mutableSetOf<PlayerId>(),
            MatchSide.AWAY to mutableSetOf<PlayerId>(),
        )
        for (command in commands) {
            if (command.minute !in 1 until input.context.maxMinute) {
                errors += MatchCommandError.InvalidMinute(command)
                continue
            }
            if (command !is MatchCommand.Substitution) continue
            val team = input.team(command.side)
            val playerOff = team.player(command.playerOffId)
            val playerOn = team.player(command.playerOnId)
            when {
                substitutionsCommanded.getValue(command.side) >= MAX_SUBSTITUTIONS ->
                    errors += MatchCommandError.SubstitutionLimitReached(command)

                playerOff == null ->
                    errors += MatchCommandError.PlayerNotOnPitch(command)

                playerOn == null ||
                    team.starters.any { it.playerId == command.playerOnId } ||
                    command.playerOnId in commandedOn.getValue(command.side) ->
                    errors += MatchCommandError.PlayerNotOnBench(command)

                !playerOn.isAvailable ->
                    errors += MatchCommandError.PlayerUnavailable(command)

                (playerOff.assignedPosition == Position.GK) !=
                    (playerOn.assignedPosition == Position.GK) ->
                    errors += MatchCommandError.GoalkeeperMustRemain(command)

                else -> {
                    substitutionsCommanded[command.side] =
                        substitutionsCommanded.getValue(command.side) + 1
                    commandedOn.getValue(command.side) += command.playerOnId
                }
            }
        }
        return errors
    }

    /**
     * Aplica o comando no estado real do minuto dele. Inválido aqui
     * (quem sai já saiu por lesão/expulsão, quem entra já entrou numa
     * forçada, limite gasto por forçadas) retorna erro tipado e nada é
     * aplicado — a sessão assistida mantém a linha do tempo anterior.
     */
    private fun applyCommand(
        command: MatchCommand,
        teams: Map<MatchSide, RuntimeTeam>,
        events: MutableList<MatchEvent>,
        detailed: Boolean,
    ): MatchCommandError? {
        val team = teams.getValue(command.side)
        when (command) {
            is MatchCommand.ChangePreset -> {
                team.preset = command.newPreset
                if (detailed) {
                    events += MatchEvent.PresetChanged(
                        minute = command.minute,
                        side = command.side,
                        newPresetId = command.newPreset.id,
                    )
                }
            }

            is MatchCommand.Substitution -> {
                when {
                    team.substitutionsUsed >= MAX_SUBSTITUTIONS ->
                        return MatchCommandError.SubstitutionLimitReached(command)

                    !team.isOnPitch(command.playerOffId) ->
                        return MatchCommandError.PlayerNotOnPitch(command)

                    !team.isOnBench(command.playerOnId) ->
                        return MatchCommandError.PlayerNotOnBench(command)
                }
                team.substitute(
                    minute = command.minute,
                    playerOffId = command.playerOffId,
                    playerOnId = command.playerOnId,
                )
                if (detailed) {
                    events += MatchEvent.SubstitutionMade(
                        minute = command.minute,
                        side = command.side,
                        playerOffId = command.playerOffId,
                        playerOnId = command.playerOnId,
                        forced = false,
                    )
                }
            }
        }
        return null
    }

    /** Agregado do confronto empatado com o placar corrente somado. */
    private fun aggregateTied(
        input: MatchInput,
        home: RuntimeTeam,
        away: RuntimeTeam,
    ): Boolean =
        home.goals + input.context.aggregateBefore.homeGoals ==
            away.goals + input.context.aggregateBefore.awayGoals

    // ------------------------------------------------------------ segmento

    private fun simulateSegment(
        home: RuntimeTeam,
        away: RuntimeTeam,
        context: MatchContext,
        fromMinute: Int,
        toMinute: Int,
        openness: Double,
        rng: RngStream,
        events: MutableList<MatchEvent>,
        detailed: Boolean,
    ) {
        val duration = toMinute - fromMinute
        val expectation = expectationOf(
            home, away, context, home.goals, away.goals, fromMinute,
        )
        home.possessionWeight += expectation.home.expectedPossessionPercent * duration
        away.possessionWeight += expectation.away.expectedPossessionPercent * duration
        home.passWeight += expectation.home.expectedPossessionPercent * duration
        away.passWeight += expectation.away.expectedPossessionPercent * duration

        // Chances dos dois times no segmento, em ordem de minuto.
        val pending = mutableListOf<PendingChance>()
        for ((side, team, opponent, teamExpectation) in listOf(
            ChanceSource(MatchSide.HOME, home, away, expectation.home),
            ChanceSource(MatchSide.AWAY, away, home, expectation.away),
        )) {
            val lambda = teamExpectation.expectedChances * duration / 90.0 * openness
            val chanceCount = poisson(rng, lambda)
            repeat(chanceCount) {
                val minute = fromMinute + rng.nextInt(duration)
                pending += PendingChance(side, team, opponent, teamExpectation, minute)
            }
        }
        pending.sortBy { it.minute }
        for (chance in pending) {
            resolveChance(chance, home, away, rng, events, detailed)
        }

        // Quem está em campo no início do tick jogou este minuto, mesmo
        // se sair lesionado/expulso dentro dele: sem o crédito, titular
        // removido no minuto 0 saía com started=true e 0 minutos, o que
        // o contrato de consequências nas pessoas rejeita — e a lesão/
        // suspensão do outcome se perdia como "não participação".
        val homePlayedSegment = home.onPitch.toList()
        val awayPlayedSegment = away.onPitch.toList()

        // Cartões e lesões do segmento.
        for ((side, team, opponent) in listOf(
            Triple(MatchSide.HOME, home, away),
            Triple(MatchSide.AWAY, away, home),
        )) {
            resolveCards(side, team, opponent, context, fromMinute, duration, rng, events, detailed)
            resolveInjuries(side, team, fromMinute, duration, rng, events, detailed)
        }

        // Fadiga cobra no fim do segmento: pressão, ritmo e minutos.
        // Substituto forçado que entrou no tick também é creditado
        // (está em campo no fim); quem saiu no tick, pelo snapshot.
        home.accumulateFatigue(duration, homePlayedSegment)
        away.accumulateFatigue(duration, awayPlayedSegment)
        home.addMinutes(duration, homePlayedSegment)
        away.addMinutes(duration, awayPlayedSegment)
    }

    private data class ChanceSource(
        val side: MatchSide,
        val team: RuntimeTeam,
        val opponent: RuntimeTeam,
        val expectation: TeamExpectation,
    )

    private data class PendingChance(
        val side: MatchSide,
        val team: RuntimeTeam,
        val opponent: RuntimeTeam,
        val expectation: TeamExpectation,
        val minute: Int,
    )

    private fun resolveChance(
        chance: PendingChance,
        home: RuntimeTeam,
        away: RuntimeTeam,
        rng: RngStream,
        events: MutableList<MatchEvent>,
        detailed: Boolean,
    ) {
        val team = chance.team
        val opponent = chance.opponent
        val shooter = team.pickShooter(rng) ?: return
        val assist = team.pickCreator(rng, exclude = shooter.input.playerId)
        val meanQuality = if (chance.expectation.expectedChances > 0.0) {
            chance.expectation.expectedGoals / chance.expectation.expectedChances
        } else {
            0.11
        }
        val xg = (meanQuality * chanceQualityFactor(rng)).coerceIn(0.01, 0.92)
        val zone = pickZone(team.preset, opponent.preset, rng)

        val finishingFactor = 0.80 + shooter.input.base.attributes.technical.finishing / 375.0
        val goalkeeperFactor = 1.16 - opponent.strength(chance.minute).goalkeeping / 468.75
        val goalProbability = (xg * finishingFactor * goalkeeperFactor)
            .coerceIn(0.005, 0.94)
        val isGoal = rng.nextChance(goalProbability)
        val outcome = if (isGoal) {
            ChanceOutcome.GOAL
        } else {
            val roll = rng.nextDouble()
            when {
                roll < 0.40 -> ChanceOutcome.SAVED
                roll < 0.45 -> ChanceOutcome.WOODWORK
                roll < 0.64 -> ChanceOutcome.BLOCKED
                else -> ChanceOutcome.OFF_TARGET
            }
        }

        team.shots++
        team.xg += xg
        shooter.shots++
        shooter.xg += xg
        if (outcome == ChanceOutcome.GOAL ||
            outcome == ChanceOutcome.SAVED ||
            outcome == ChanceOutcome.WOODWORK
        ) {
            team.shotsOnTarget++
        }
        if (outcome == ChanceOutcome.SAVED) {
            opponent.saves++
            opponent.goalkeeper()?.let { it.saves++ }
        }
        if (outcome == ChanceOutcome.BLOCKED ||
            (outcome == ChanceOutcome.SAVED && rng.nextChance(0.55))
        ) {
            team.corners++
        }
        if (isGoal) {
            team.goals++
            shooter.goals++
            if (assist != null && rng.nextChance(0.78)) {
                assist.assists++
            }
        }
        if (detailed) {
            events += MatchEvent.Chance(
                minute = chance.minute,
                side = chance.side,
                shooterId = shooter.input.playerId,
                assistId = assist?.input?.playerId,
                zone = zone,
                xg = xg,
                outcome = outcome,
                homeGoalsAfter = home.goals,
                awayGoalsAfter = away.goals,
            )
        }
    }

    private fun resolveCards(
        side: MatchSide,
        team: RuntimeTeam,
        opponent: RuntimeTeam,
        context: MatchContext,
        fromMinute: Int,
        duration: Int,
        rng: RngStream,
        events: MutableList<MatchEvent>,
        detailed: Boolean,
    ) {
        val parameters = team.preset.parameters
        val yellowLambda = (
            1.55 +
                (parameters.pressingIntensity - 50) * 0.012 +
                (parameters.counterPressing - 50) * 0.006 +
                (parameters.riskTaking - 50) * 0.004 +
                (context.importance - 50) * 0.004
            ).coerceIn(0.5, 3.4) * duration / 90.0
        val yellowCount = poisson(rng, yellowLambda)
        team.fouls += poisson(
            rng,
            (11.0 + (parameters.pressingIntensity - 50) * 0.05) * duration / 90.0,
        )
        repeat(yellowCount) {
            val player = team.pickCardCandidate(rng) ?: return@repeat
            val minute = fromMinute + rng.nextInt(duration)
            player.yellowCards++
            team.yellowCards++
            val secondYellow = player.yellowCards >= 2
            if (detailed) {
                events += MatchEvent.YellowCard(
                    minute = minute,
                    side = side,
                    playerId = player.input.playerId,
                    secondYellow = secondYellow,
                )
            }
            if (secondYellow && !player.sentOff) {
                sendOff(side, team, player, minute, straightRed = false, events, detailed)
            }
        }
        val redLambda = (
            0.030 + (parameters.pressingIntensity - 50) * 0.0006 +
                (context.importance - 50) * 0.0004
            ).coerceIn(0.005, 0.09) * duration / 90.0
        if (rng.nextChance(redLambda)) {
            val player = team.pickCardCandidate(rng)
            if (player != null && !player.sentOff) {
                val minute = fromMinute + rng.nextInt(duration)
                sendOff(side, team, player, minute, straightRed = true, events, detailed)
            }
        }
        // Referência ao adversário mantida para simetria do modelo de faltas.
        check(opponent.clubId != team.clubId) { "times iguais no segmento" }
    }

    private fun sendOff(
        side: MatchSide,
        team: RuntimeTeam,
        player: RuntimePlayer,
        minute: Int,
        straightRed: Boolean,
        events: MutableList<MatchEvent>,
        detailed: Boolean,
    ) {
        player.sentOff = true
        player.redCard = true
        player.suspensionMatches = if (straightRed) 2 else 1
        team.redCards++
        team.removeFromPitch(player)
        if (detailed) {
            events += MatchEvent.RedCard(
                minute = minute,
                side = side,
                playerId = player.input.playerId,
                straightRed = straightRed,
            )
        }
        // Goleiro expulso: entra o reserva se houver substituição.
        if (player.input.assignedPosition == Position.GK) {
            team.forcedGoalkeeperChange(minute, side, events, detailed)
        }
    }

    private fun resolveInjuries(
        side: MatchSide,
        team: RuntimeTeam,
        fromMinute: Int,
        duration: Int,
        rng: RngStream,
        events: MutableList<MatchEvent>,
        detailed: Boolean,
    ) {
        val parameters = team.preset.parameters
        for (player in team.onPitch.toList()) {
            val ageFactor = 1.0 + max(0, player.input.base.age - 30) * 0.05
            val fatigueFactor = 1.0 + player.fatigueLoad / 90.0
            val loadFactor = 1.0 +
                (parameters.pressingIntensity - 50) * 0.004 +
                (parameters.tempo - 50) * 0.003
            val probability = 0.020 * ageFactor * fatigueFactor * loadFactor *
                duration / 90.0
            if (!rng.nextChance(probability.coerceIn(0.0, 0.20))) continue
            val minute = fromMinute + rng.nextInt(duration)
            val weeks = when (rng.nextDouble()) {
                in 0.0..0.55 -> rng.nextIntInRange(1, 3)
                in 0.55..0.85 -> rng.nextIntInRange(3, 6)
                else -> rng.nextIntInRange(6, 13)
            }
            val type = INJURY_TYPES[rng.nextInt(INJURY_TYPES.size)]
            val cause = when {
                player.fatigueLoad > 55.0 -> "carga acumulada e fadiga"
                parameters.pressingIntensity > 70 -> "intensidade da pressão"
                else -> "choque em disputa de bola"
            }
            player.injuryType = type
            player.injuryWeeksOut = weeks
            player.injuryCause = cause
            team.removeFromPitch(player)
            if (detailed) {
                events += MatchEvent.Injury(
                    minute = minute,
                    side = side,
                    playerId = player.input.playerId,
                    injuryType = type,
                    weeksOut = weeks,
                    cause = cause,
                )
            }
            team.forcedSubstitution(minute, side, player, events, detailed)
        }
    }

    private fun penaltyShootout(
        home: RuntimeTeam,
        away: RuntimeTeam,
        rng: RngStream,
        minute: Int,
    ): Triple<MatchSide, Int, Int> {
        var homeScored = 0
        var awayScored = 0
        var round = 0
        while (true) {
            round++
            if (takePenalty(home, away, round, rng, minute)) homeScored++
            if (round <= 5) {
                val remaining = 5 - round
                if (homeScored > awayScored + remaining + 1) break
                if (awayScored > homeScored + remaining) break
            }
            if (takePenalty(away, home, round, rng, minute)) awayScored++
            if (round >= 5 && homeScored != awayScored) break
            if (round >= 20) {
                // Trava de segurança determinística: melhor goleiro decide.
                if (home.strength(minute).goalkeeping >= away.strength(minute).goalkeeping) {
                    homeScored++
                } else {
                    awayScored++
                }
                break
            }
        }
        val winner = if (homeScored > awayScored) MatchSide.HOME else MatchSide.AWAY
        return Triple(winner, homeScored, awayScored)
    }

    private fun takePenalty(
        team: RuntimeTeam,
        opponent: RuntimeTeam,
        round: Int,
        rng: RngStream,
        minute: Int,
    ): Boolean {
        val designated = team.input.setPieceTakers[SetPieceDuty.PENALTY]
        val takers = team.onPitch
            .sortedWith(
                compareByDescending<RuntimePlayer> {
                    it.input.playerId == designated
                }.thenByDescending {
                    it.input.base.attributes.technical.finishing
                },
            )
        if (takers.isEmpty()) return false
        val taker = takers[(round - 1) % takers.size]
        val probability = (
            0.66 +
                (taker.input.base.attributes.technical.finishing - 70) * 0.004 -
                (opponent.strength(minute).goalkeeping - 72.0) * 0.004
            ).coerceIn(0.45, 0.92)
        return rng.nextChance(probability)
    }

    // ------------------------------------------------------------ expectativa

    private fun expectationOf(
        home: RuntimeTeam,
        away: RuntimeTeam,
        context: MatchContext,
        homeGoals: Int,
        awayGoals: Int,
        minute: Int,
    ): MatchExpectation {
        val homeStrength = home.strength(minute)
        val awayStrength = away.strength(minute)
        val homeXg = expectedGoals(
            team = home,
            opponent = away,
            teamStrength = homeStrength,
            opponentStrength = awayStrength,
            isHome = true,
            context = context,
            scoreDiff = homeGoals - awayGoals,
            minute = minute,
        )
        val awayXg = expectedGoals(
            team = away,
            opponent = home,
            teamStrength = awayStrength,
            opponentStrength = homeStrength,
            isHome = false,
            context = context,
            scoreDiff = awayGoals - homeGoals,
            minute = minute,
        )
        val possessionHome = (
            50.0 +
                (homeStrength.midfield - awayStrength.midfield) * 0.55 +
                (away.preset.parameters.passingDirectness -
                    home.preset.parameters.passingDirectness) * 0.10 +
                (home.preset.parameters.width - away.preset.parameters.width) * 0.03
            ).coerceIn(24.0, 76.0)
        return MatchExpectation(
            home = TeamExpectation(
                expectedGoals = homeXg,
                expectedChances = homeXg / meanChanceQuality(home.preset),
                expectedPossessionPercent = possessionHome,
                strength = homeStrength,
            ),
            away = TeamExpectation(
                expectedGoals = awayXg,
                expectedChances = awayXg / meanChanceQuality(away.preset),
                expectedPossessionPercent = 100.0 - possessionHome,
                strength = awayStrength,
            ),
        )
    }

    private fun expectedGoals(
        team: RuntimeTeam,
        opponent: RuntimeTeam,
        teamStrength: TeamStrengthBreakdown,
        opponentStrength: TeamStrengthBreakdown,
        isHome: Boolean,
        context: MatchContext,
        scoreDiff: Int,
        minute: Int,
    ): Double {
        val attackIndex = teamStrength.attack * 0.55 +
            teamStrength.creation * 0.30 +
            teamStrength.transition * 0.15
        val defenceIndex = opponentStrength.defence * 0.62 +
            opponentStrength.goalkeeping * 0.38
        // Bases +6,8% sobre 1,325/1,48/1,17 (harness de 1 temporada,
        // 2026-12-18: 2,41 gols/jogo e xG 2,42, abaixo do piso de 2,50;
        // mando 43,7% e empate 26,8% dentro da faixa). Escala proporcional
        // nos dois lados preserva a razão mando/visitante — sobe criação
        // total sem mexer no equilíbrio do confronto. Projeção: gols
        // ≈2,57 e xG ≈2,58, longe do teto de xG (2,90).
        // Ajuste 2026-12-18 (harness 2 temporadas pós-correções: mando
        // 41,94%, piso 42; gols 2,70): razão mando/visitante sobe
        // (1,63/1,22) com soma quase igual (2,85 vs 2,83) — transfere
        // criação ao mandante sem inflar o total.
        val base = when {
            context.neutralVenue -> 1.415
            isHome -> 1.63
            else -> 1.22
        }
        val p = team.preset.parameters
        val o = opponent.preset.parameters
        var logModifier = (attackIndex - defenceIndex) * 0.055
        // Coeficientes recalibrados pela réplica analítica de confrontos
        // de preset (tools/replica_presets.py, ENGINE_VERSION 4): a
        // versão anterior fazia pressão alta dominar todo confronto
        // (+0,24 pt/jogo sobre o segundo preset, times iguais) e bloco
        // baixo ser o pior até como azarão. Regra da recalibração:
        // ritmo/risco abrem o jogo dos dois lados por igual; pressão
        // cria, mas a linha alta paga espaço nas costas e a supressão
        // sofrida é menor que a criação, para o custo aparecer no
        // placar e não só em cartão/fadiga; linha baixa protege de
        // verdade; posse curta do adversário fecha o volume.
        logModifier += (p.tempo - 50) * 0.0016
        logModifier += (o.tempo - 50) * 0.0016
        logModifier += (p.riskTaking - 50) * 0.0022
        logModifier += (o.riskTaking - 50) * 0.0022
        // Pressão cria chance alta; pressão sofrida atrapalha a saída.
        logModifier += (p.pressingIntensity - 50) * 0.0016
        logModifier += (p.counterPressing - 50) * 0.0009
        logModifier -= (o.pressingIntensity - 50) * 0.0012
        logModifier -= (o.counterPressing - 50) * 0.0006
        // Linha alta do adversário é espaço nas costas, sobretudo para
        // time direto e de transição forte; linha baixa fecha a área.
        logModifier += max(0, o.defensiveLineHeight - 50) * 0.0035
        logModifier -= max(0, 50 - o.defensiveLineHeight) * 0.0032
        logModifier += max(0, o.defensiveLineHeight - 50) *
            max(0, p.passingDirectness - 50) * 0.00013
        // Linha própria muito baixa protege, mas isola o ataque.
        logModifier -= max(0, 50 - p.defensiveLineHeight) * 0.0007
        // Largura contra time estreito; jogo direto rende em transição
        // e abre o jogo; posse curta rende controle e fecha o volume
        // do rival.
        logModifier += (p.width - o.width) * 0.0011
        logModifier += (p.passingDirectness - 50) * 0.0011
        logModifier += (o.passingDirectness - 50) * 0.0008
        // Fadiga coletiva derruba o rendimento no fim.
        logModifier -= team.averageFatigueLoad() * 0.0016
        // Estado do placar no fim: quem perde se expõe, quem ganha gere.
        if (minute >= 60) {
            logModifier += when {
                scoreDiff < 0 -> 0.09
                scoreDiff > 0 -> -0.05
                else -> 0.0
            }
        }
        // Jogar com um a menos cobra nos dois lados do campo.
        val playerDiff = team.onPitch.size - opponent.onPitch.size
        logModifier += playerDiff * 0.16
        return (base * exp(logModifier)).coerceIn(0.12, 4.60)
    }

    private fun meanChanceQuality(preset: TacticalPreset): Double {
        val p = preset.parameters
        return (
            0.108 +
                (p.passingDirectness - 50) * 0.00022 +
                (p.riskTaking - 50) * 0.00016 -
                (p.pressingIntensity - 50) * 0.00010
            ).coerceIn(0.085, 0.145)
    }

    private fun pickZone(
        teamPreset: TacticalPreset,
        opponentPreset: TacticalPreset,
        rng: RngStream,
    ): ChanceZone {
        val p = teamPreset.parameters
        val weights = listOf(
            ChanceZone.CENTRAL to 34.0,
            ChanceZone.LEFT to 12.0 + p.width * 0.14,
            ChanceZone.RIGHT to 12.0 + p.width * 0.14,
            ChanceZone.SET_PIECE to 13.0,
            ChanceZone.COUNTER to 7.0 + p.passingDirectness * 0.16 +
                max(0, opponentPreset.parameters.defensiveLineHeight - 50) * 0.18,
            ChanceZone.HIGH_TURNOVER to 4.0 + p.pressingIntensity * 0.14 +
                p.counterPressing * 0.08,
        )
        val total = weights.sumOf { it.second }
        var roll = rng.nextDouble() * total
        for ((zone, weight) in weights) {
            roll -= weight
            if (roll <= 0.0) return zone
        }
        return ChanceZone.CENTRAL
    }

    // ------------------------------------------------------------ força interna

    private fun strengthOf(
        players: List<PlayerMatchInput>,
        cohesion: Int,
        fatigueLoads: Map<PlayerId, Double>,
        captainId: PlayerId? = null,
        setPieceTakers: Map<SetPieceDuty, PlayerId> = emptyMap(),
        roleInstructions: Map<PlayerId, RoleInstruction> = emptyMap(),
    ): TeamStrengthBreakdown {
        fun sectorScore(
            weight: (PlayerMatchInput) -> Double,
            score: (PlayerMatchInput) -> Double,
        ): Double {
            var weighted = 0.0
            var weights = 0.0
            for (player in players) {
                val w = weight(player)
                if (w <= 0.0) continue
                val fatigue = fatigueLoads[player.playerId] ?: 0.0
                weighted += w * (score(player) - fatigue * 0.045)
                weights += w
            }
            if (weights == 0.0) return 35.0
            val countFactor = 0.70 + 0.30 * (players.size / 11.0)
            return (weighted / weights) * countFactor + (cohesion - 50) * 0.030
        }

        fun lineWeight(player: PlayerMatchInput, vararg lines: PositionLine): Double =
            if (player.assignedPosition.line in lines) 1.0 else 0.0

        val attack = sectorScore(
            weight = {
                when (it.assignedPosition.line) {
                    PositionLine.ATTACK -> 1.0
                    PositionLine.MIDFIELD -> 0.45
                    PositionLine.DEFENCE -> 0.12
                    PositionLine.GOALKEEPER -> 0.0
                }
            },
            score = { playerScore(it, Sector.ATTACK) },
        )
        val creation = sectorScore(
            weight = {
                when (it.assignedPosition.line) {
                    PositionLine.MIDFIELD -> 1.0
                    PositionLine.ATTACK -> 0.65
                    PositionLine.DEFENCE -> 0.35
                    PositionLine.GOALKEEPER -> 0.05
                }
            },
            score = { playerScore(it, Sector.CREATION) },
        )
        val midfield = sectorScore(
            weight = {
                when (it.assignedPosition.line) {
                    PositionLine.MIDFIELD -> 1.0
                    PositionLine.DEFENCE -> 0.40
                    PositionLine.ATTACK -> 0.35
                    PositionLine.GOALKEEPER -> 0.0
                }
            },
            score = { playerScore(it, Sector.MIDFIELD) },
        )
        val defence = sectorScore(
            weight = {
                when (it.assignedPosition.line) {
                    PositionLine.DEFENCE -> 1.0
                    PositionLine.MIDFIELD -> 0.45
                    PositionLine.ATTACK -> 0.10
                    PositionLine.GOALKEEPER -> 0.0
                }
            },
            score = { playerScore(it, Sector.DEFENCE) },
        )
        val goalkeeper = players.firstOrNull { it.assignedPosition == Position.GK }
        val goalkeeping = if (goalkeeper == null) {
            38.0
        } else {
            playerScore(goalkeeper, Sector.GOALKEEPING) -
                (fatigueLoads[goalkeeper.playerId] ?: 0.0) * 0.030 +
                (cohesion - 50) * 0.015
        }
        val pressing = sectorScore(
            weight = { lineWeight(it, PositionLine.ATTACK, PositionLine.MIDFIELD) + 0.3 },
            score = { playerScore(it, Sector.PRESSING) },
        )
        val transition = sectorScore(
            weight = {
                when (it.assignedPosition.line) {
                    PositionLine.ATTACK -> 1.0
                    PositionLine.MIDFIELD -> 0.70
                    PositionLine.DEFENCE -> 0.25
                    PositionLine.GOALKEEPER -> 0.05
                }
            },
            score = { playerScore(it, Sector.TRANSITION) },
        )
        val baseSetPiece = sectorScore(
            weight = { 1.0 },
            score = { playerScore(it, Sector.SET_PIECE) },
        )
        // Cobrador designado puxa a bola parada para o nível dele (para o
        // bem e para o mal): escolher mal cobra, escolher bem premia.
        val takerScores = listOf(SetPieceDuty.FREE_KICK, SetPieceDuty.CORNER)
            .mapNotNull { duty ->
                val takerId = setPieceTakers[duty] ?: return@mapNotNull null
                players.firstOrNull { it.playerId == takerId }
                    ?.let { playerScore(it, Sector.SET_PIECE) }
            }
        val setPiece = if (takerScores.isEmpty()) {
            baseSetPiece
        } else {
            baseSetPiece * 0.70 + takerScores.average() * 0.30
        }
        // Instruções por função: cada uma troca um setor por outro, nunca
        // é bônus grátis. Capitão líder segura o bloco (defesa/meio).
        var attackAdj = 0.0
        var creationAdj = 0.0
        var midfieldAdj = 0.0
        var defenceAdj = 0.0
        var pressingAdj = 0.0
        var transitionAdj = 0.0
        for ((playerId, instruction) in roleInstructions) {
            if (players.none { it.playerId == playerId }) continue
            when (instruction) {
                RoleInstruction.DEFAULT -> Unit
                RoleInstruction.ATTACKING -> {
                    attackAdj += 0.35; defenceAdj -= 0.30
                }
                RoleInstruction.DEFENSIVE -> {
                    defenceAdj += 0.35; attackAdj -= 0.25
                }
                RoleInstruction.HOLD_POSITION -> {
                    defenceAdj += 0.25; midfieldAdj += 0.15; transitionAdj -= 0.20
                }
                RoleInstruction.ROAM -> {
                    creationAdj += 0.35; midfieldAdj -= 0.25
                }
                RoleInstruction.PRESS_MORE -> {
                    pressingAdj += 0.45; defenceAdj -= 0.20
                }
                RoleInstruction.PRESS_LESS -> {
                    pressingAdj -= 0.35; defenceAdj += 0.20
                }
                RoleInstruction.CUT_INSIDE -> {
                    attackAdj += 0.30; creationAdj -= 0.15
                }
                RoleInstruction.STAY_WIDE -> {
                    creationAdj += 0.25; attackAdj -= 0.10
                }
            }
        }
        val captain = captainId?.let { id ->
            players.firstOrNull { it.playerId == id }
        }
        val captainAdj = if (captain == null) {
            0.0
        } else {
            ((captain.base.attributes.mental.leadership - 65) * 0.012)
                .coerceIn(-0.45, 0.45)
        }
        val adjAttack = attack + attackAdj
        val adjCreation = creation + creationAdj
        val adjMidfield = midfield + midfieldAdj + captainAdj * 0.6
        val adjDefence = defence + defenceAdj + captainAdj
        val adjPressing = pressing + pressingAdj
        val adjTransition = transition + transitionAdj
        val overall = adjAttack * 0.20 + adjCreation * 0.18 +
            adjMidfield * 0.20 + adjDefence * 0.22 + goalkeeping * 0.12 +
            adjPressing * 0.04 + adjTransition * 0.04
        val averageFitness = if (players.isEmpty()) {
            0.0
        } else {
            players.map { it.state.fitness }.average()
        }
        val explanation = listOf(
            "ataque ${attack.roundToInt()}, criação ${creation.roundToInt()}, " +
                "meio ${midfield.roundToInt()}, defesa ${defence.roundToInt()}, " +
                "gol ${goalkeeping.roundToInt()}",
            "entrosamento $cohesion, condição média ${averageFitness.roundToInt()}",
            if (players.size < 11) {
                "jogando com ${players.size} em campo"
            } else {
                "time completo em campo"
            },
        )
        return TeamStrengthBreakdown(
            attack = adjAttack,
            creation = adjCreation,
            midfield = adjMidfield,
            defence = adjDefence,
            goalkeeping = goalkeeping,
            pressing = adjPressing,
            transition = adjTransition,
            setPiece = setPiece,
            overall = overall,
            explanation = explanation,
        )
    }

    private enum class Sector {
        ATTACK, CREATION, MIDFIELD, DEFENCE, GOALKEEPING, PRESSING,
        TRANSITION, SET_PIECE,
    }

    private fun playerScore(player: PlayerMatchInput, sector: Sector): Double {
        val base = player.base
        val state = player.state
        val t = base.attributes.technical
        val p = base.attributes.physical
        val m = base.attributes.mental
        val gk = base.attributes.goalkeeper
        val sectorScore = when (sector) {
            Sector.ATTACK ->
                state.currentOverall * 0.45 + t.finishing * 0.25 +
                    p.pace * 0.15 + m.positioning * 0.15

            Sector.CREATION ->
                state.currentOverall * 0.35 + m.vision * 0.30 +
                    t.passing * 0.20 + t.technique * 0.15

            Sector.MIDFIELD ->
                state.currentOverall * 0.40 + t.passing * 0.25 +
                    m.decisionMaking * 0.20 + m.workRate * 0.15

            Sector.DEFENCE ->
                state.currentOverall * 0.40 + t.tackling * 0.30 +
                    m.positioning * 0.15 + p.strength * 0.15

            Sector.GOALKEEPING -> if (gk == null) {
                state.currentOverall * 0.55
            } else {
                state.currentOverall * 0.40 +
                    (gk.reflexes + gk.handling + gk.aerialReach +
                        gk.oneOnOne + gk.distribution) / 5.0 * 0.60
            }

            Sector.PRESSING ->
                state.currentOverall * 0.35 + m.workRate * 0.30 +
                    p.stamina * 0.20 + p.pace * 0.15

            Sector.TRANSITION ->
                state.currentOverall * 0.35 + p.pace * 0.30 +
                    t.dribbling * 0.20 + t.passing * 0.15

            Sector.SET_PIECE ->
                state.currentOverall * 0.40 + t.crossing * 0.25 +
                    t.heading * 0.20 + t.technique * 0.15
        }
        return sectorScore +
            positionFitPenalty(player) +
            (state.form - 50) * 0.035 +
            (state.morale - 50) * 0.025 +
            (state.fitness - 85) * 0.045
    }

    private fun positionFitPenalty(player: PlayerMatchInput): Double {
        val assigned = player.assignedPosition
        return when {
            assigned == player.base.primaryPosition -> 0.0
            assigned in player.base.secondaryPositions -> -2.0
            assigned.line == player.base.primaryPosition.line -> -5.0
            assigned.line == PositionLine.GOALKEEPER ||
                player.base.primaryPosition.line == PositionLine.GOALKEEPER -> -24.0
            else -> -9.0
        }
    }

    // ------------------------------------------------------------ runtime

    private class RuntimePlayer(val input: PlayerMatchInput) {
        var minutesPlayed: Int = 0
        var goals: Int = 0
        var assists: Int = 0
        var shots: Int = 0
        var xg: Double = 0.0
        var saves: Int = 0
        var yellowCards: Int = 0
        var redCard: Boolean = false
        var sentOff: Boolean = false
        var fatigueLoad: Double = 0.0
        var injuryType: String? = null
        var injuryWeeksOut: Int = 0
        var injuryCause: String = ""
        var started: Boolean = false
        var suspensionMatches: Int = 0
        var enteredMinute: Int = 0
        var leftMinute: Int? = null
    }

    private class RuntimeTeam(val input: TeamMatchInput) {
        val clubId get() = input.clubId
        var preset: TacticalPreset = input.preset
        val onPitch: MutableList<RuntimePlayer> =
            input.starters.map { RuntimePlayer(it).apply { started = true } }
                .toMutableList()
        private val bench: MutableList<RuntimePlayer> =
            input.bench.map { RuntimePlayer(it) }.toMutableList()
        private val everyone: MutableList<RuntimePlayer> =
            (onPitch + bench).toMutableList()
        var substitutionsUsed: Int = 0
        var goals: Int = 0
        var xg: Double = 0.0
        var shots: Int = 0
        var shotsOnTarget: Int = 0
        var corners: Int = 0
        var fouls: Int = 0
        var yellowCards: Int = 0
        var redCards: Int = 0
        var saves: Int = 0
        var possessionWeight: Double = 0.0
        var passWeight: Double = 0.0

        // Força em cache por bloco de 15 minutos: tick de 1 minuto não
        // pode recalcular setores (com explicação) 90 vezes por jogo nas
        // ligas de fundo. O bloco é função só do minuto e a invalidação
        // por troca de elenco só afeta o futuro — prefixo intacto. A
        // fadiga coletiva continua entrando minuto a minuto via
        // averageFatigueLoad na expectativa.
        private var cachedStrength: TeamStrengthBreakdown? = null
        private var cachedStrengthBucket: Int = -1

        fun strength(minute: Int): TeamStrengthBreakdown {
            val bucket = minute / 15
            val cached = cachedStrength
            if (cached != null && bucket == cachedStrengthBucket) return cached
            val computed = strengthOf(
                players = onPitch.map { it.input },
                cohesion = input.cohesion,
                fatigueLoads = onPitch.associate { it.input.playerId to it.fatigueLoad },
                captainId = input.captainId,
                setPieceTakers = input.setPieceTakers,
                roleInstructions = input.roleInstructions,
            )
            cachedStrength = computed
            cachedStrengthBucket = bucket
            return computed
        }

        private fun invalidateStrength() {
            cachedStrength = null
            cachedStrengthBucket = -1
        }

        fun isOnPitch(playerId: PlayerId): Boolean =
            onPitch.any { it.input.playerId == playerId }

        fun isOnBench(playerId: PlayerId): Boolean =
            bench.any { it.input.playerId == playerId }

        fun averageFatigueLoad(): Double =
            if (onPitch.isEmpty()) 0.0 else onPitch.map { it.fatigueLoad }.average()

        fun goalkeeper(): RuntimePlayer? =
            onPitch.firstOrNull { it.input.assignedPosition == Position.GK }

        fun addMinutes(
            duration: Int,
            alsoPlayed: List<RuntimePlayer> = emptyList(),
        ) {
            for (player in (onPitch + alsoPlayed).distinct()) {
                player.minutesPlayed += duration
            }
        }

        fun accumulateFatigue(
            duration: Int,
            alsoPlayed: List<RuntimePlayer> = emptyList(),
        ) {
            val p = preset.parameters
            val intensity = 0.72 +
                p.pressingIntensity / 100.0 * 0.34 +
                p.counterPressing / 100.0 * 0.22 +
                p.tempo / 100.0 * 0.20
            for (player in (onPitch + alsoPlayed).distinct()) {
                val stamina = player.input.base.attributes.physical.stamina
                val positionLoad = when (player.input.assignedPosition.line) {
                    PositionLine.GOALKEEPER -> 0.30
                    PositionLine.DEFENCE -> 0.85
                    PositionLine.MIDFIELD -> 1.10
                    PositionLine.ATTACK -> 1.00
                }
                val load = duration * intensity * positionLoad *
                    (1.25 - stamina / 200.0)
                player.fatigueLoad = min(100.0, player.fatigueLoad + load)
            }
        }

        fun substitute(minute: Int, playerOffId: PlayerId, playerOnId: PlayerId) {
            val off = onPitch.first { it.input.playerId == playerOffId }
            val on = bench.first { it.input.playerId == playerOnId }
            off.leftMinute = minute
            on.enteredMinute = minute
            onPitch.remove(off)
            bench.remove(on)
            onPitch += on
            substitutionsUsed++
            invalidateStrength()
        }

        fun removeFromPitch(player: RuntimePlayer) {
            onPitch.remove(player)
            invalidateStrength()
        }

        fun forcedSubstitution(
            minute: Int,
            side: MatchSide,
            injured: RuntimePlayer,
            events: MutableList<MatchEvent>,
            detailed: Boolean,
        ) {
            if (substitutionsUsed >= MAX_SUBSTITUTIONS || bench.isEmpty()) return
            val replacement = if (injured.input.assignedPosition == Position.GK) {
                bench.firstOrNull { it.input.assignedPosition == Position.GK }
            } else {
                bench
                    .filter { it.input.assignedPosition != Position.GK }
                    .maxWithOrNull(
                        compareBy<RuntimePlayer>(
                            { it.input.assignedPosition.line == injured.input.assignedPosition.line },
                            { it.input.state.currentOverall },
                        ),
                    )
            } ?: return
            replacement.enteredMinute = minute
            bench.remove(replacement)
            onPitch += replacement
            substitutionsUsed++
            invalidateStrength()
            if (detailed) {
                events += MatchEvent.SubstitutionMade(
                    minute = minute,
                    side = side,
                    playerOffId = injured.input.playerId,
                    playerOnId = replacement.input.playerId,
                    forced = true,
                )
            }
        }

        fun forcedGoalkeeperChange(
            minute: Int,
            side: MatchSide,
            events: MutableList<MatchEvent>,
            detailed: Boolean,
        ) {
            if (goalkeeper() != null) return
            val replacement = bench.firstOrNull {
                it.input.assignedPosition == Position.GK
            }
            if (replacement != null && substitutionsUsed < MAX_SUBSTITUTIONS) {
                // Sai um jogador de linha para o goleiro reserva entrar.
                val sacrificed = onPitch
                    .filter { it.input.assignedPosition != Position.GK }
                    .minByOrNull { it.input.state.currentOverall }
                    ?: return
                sacrificed.leftMinute = minute
                onPitch.remove(sacrificed)
                replacement.enteredMinute = minute
                bench.remove(replacement)
                onPitch += replacement
                substitutionsUsed++
                invalidateStrength()
                if (detailed) {
                    events += MatchEvent.SubstitutionMade(
                        minute = minute,
                        side = side,
                        playerOffId = sacrificed.input.playerId,
                        playerOnId = replacement.input.playerId,
                        forced = true,
                    )
                }
            }
            // Sem goleiro reserva: o motor segue com força de gol baixa
            // (strengthOf cobra a ausência), sem inventar jogador.
        }

        fun pickShooter(rng: RngStream): RuntimePlayer? = weightedPick(rng) { player ->
            val lineWeight = when (player.input.assignedPosition.line) {
                PositionLine.ATTACK -> 10.0
                PositionLine.MIDFIELD -> 4.2
                PositionLine.DEFENCE -> 1.1
                PositionLine.GOALKEEPER -> 0.02
            }
            lineWeight *
                (0.55 + player.input.base.attributes.technical.finishing / 110.0) *
                (1.0 - player.fatigueLoad / 260.0)
        }

        fun pickCreator(rng: RngStream, exclude: PlayerId): RuntimePlayer? =
            weightedPick(rng, exclude) { player ->
                val lineWeight = when (player.input.assignedPosition.line) {
                    PositionLine.MIDFIELD -> 8.0
                    PositionLine.ATTACK -> 5.5
                    PositionLine.DEFENCE -> 2.2
                    PositionLine.GOALKEEPER -> 0.15
                }
                lineWeight *
                    (0.55 + player.input.base.attributes.mental.vision / 110.0)
            }

        fun pickCardCandidate(rng: RngStream): RuntimePlayer? =
            weightedPick(rng) { player ->
                val lineWeight = when (player.input.assignedPosition.line) {
                    PositionLine.DEFENCE -> 6.0
                    PositionLine.MIDFIELD -> 5.0
                    PositionLine.ATTACK -> 2.4
                    PositionLine.GOALKEEPER -> 0.5
                }
                // Cautela do já amarelado (réplica de disponibilidade):
                // sem ela, o sorteio ponderado repetia o mesmo defensor e
                // gerava 5,7 vermelhos/clube/temporada no equilibrado
                // (11,6 na pressão); com peso x0,25 após o 1º amarelo do
                // jogo, 2,6 e 5,2 — custo da pressão continua, sem absurdo.
                val caution = if (player.yellowCards >= 1) 0.25 else 1.0
                lineWeight *
                    (0.55 + player.input.base.attributes.mental.workRate / 130.0) *
                    (1.0 + player.fatigueLoad / 180.0) * caution
            }

        private fun weightedPick(
            rng: RngStream,
            exclude: PlayerId? = null,
            weight: (RuntimePlayer) -> Double,
        ): RuntimePlayer? {
            val candidates = onPitch.filter { it.input.playerId != exclude }
            if (candidates.isEmpty()) return null
            val weights = candidates.map { max(0.001, weight(it)) }
            var roll = rng.nextDouble() * weights.sum()
            for ((index, candidate) in candidates.withIndex()) {
                roll -= weights[index]
                if (roll <= 0.0) return candidate
            }
            return candidates.last()
        }

        fun stats(opponent: RuntimeTeam): TeamMatchStats {
            val totalWeight = possessionWeight + opponent.possessionWeight
            val possession = if (totalWeight <= 0.0) {
                50.0
            } else {
                possessionWeight / totalWeight * 100.0
            }
            val totalPasses = 920.0 +
                (preset.parameters.tempo + opponent.preset.parameters.tempo - 100) * 1.1
            val passes = (totalPasses * possession / 100.0).roundToInt()
            val passingQuality = onPitch
                .map { it.input.base.attributes.technical.passing }
                .averageOrZero()
            val accuracy = (
                58.0 + passingQuality * 0.34 -
                    (preset.parameters.passingDirectness - 50) * 0.10 -
                    (opponent.preset.parameters.pressingIntensity - 50) * 0.07
                ).coerceIn(52.0, 94.0)
            return TeamMatchStats(
                goals = goals,
                xg = xg,
                shots = shots,
                shotsOnTarget = shotsOnTarget,
                possessionPercent = possession,
                passes = passes,
                passAccuracyPercent = accuracy,
                corners = corners,
                fouls = fouls,
                yellowCards = yellowCards,
                redCards = redCards,
                saves = saves,
            )
        }

        fun outcomes(side: MatchSide): List<PlayerMatchOutcome> =
            everyone.map { player ->
                val minutes = player.minutesPlayed
                val rating = ratingOf(player, side)
                PlayerMatchOutcome(
                    playerId = player.input.playerId,
                    side = side,
                    started = player.started,
                    assignedPosition = player.input.assignedPosition,
                    minutesPlayed = minutes,
                    goals = player.goals,
                    assists = player.assists,
                    shots = player.shots,
                    xg = player.xg,
                    saves = player.saves,
                    yellowCards = player.yellowCards,
                    redCard = player.redCard,
                    rating = rating,
                    fitnessAfter = (
                        player.input.state.fitness - player.fatigueLoad * 0.42
                        ).roundToInt().coerceIn(5, 100),
                    fatigueLoad = player.fatigueLoad.roundToInt().coerceIn(0, 100),
                    injuryType = player.injuryType,
                    injuryWeeksOut = player.injuryWeeksOut,
                    injuryCause = player.injuryCause,
                    suspensionMatches = player.suspensionMatches,
                )
            }

        private fun ratingOf(player: RuntimePlayer, side: MatchSide): Double {
            if (player.minutesPlayed == 0) return 6.0
            var rating = 6.15
            rating += player.goals * 0.85
            rating += player.assists * 0.55
            rating += min(0.45, player.xg * 0.35)
            rating += min(0.60, player.saves * 0.11)
            rating -= player.yellowCards * 0.28
            if (player.redCard) rating -= 1.15
            // Goleiro e defesa pagam gol sofrido; ataque é cobrado pelo xG
            // desperdiçado. Nota deriva do desempenho, com teto e piso.
            val conceded = goalsConcededAgainst(side)
            if (player.input.assignedPosition.line == PositionLine.GOALKEEPER) {
                rating -= conceded * 0.32
                if (conceded == 0) rating += 0.45
            } else if (player.input.assignedPosition.line == PositionLine.DEFENCE) {
                rating -= conceded * 0.14
                if (conceded == 0) rating += 0.22
            }
            if (player.shots >= 3 && player.goals == 0) rating -= 0.18
            rating -= player.fatigueLoad / 420.0
            return rating.coerceIn(4.0, 10.0)
        }

        // Preenchido pelo motor via goals do adversário no fechamento;
        // RuntimeTeam não conhece o outro lado, então o valor é injetado.
        var opponentGoals: Int = 0

        private fun goalsConcededAgainst(side: MatchSide): Int = opponentGoals
    }

    // ------------------------------------------------------------ utilidades

    private fun poisson(rng: RngStream, lambda: Double): Int {
        if (lambda <= 0.0) return 0
        val limit = exp(-lambda)
        var product = 1.0
        var count = 0
        do {
            count++
            product *= rng.nextDouble()
        } while (product > limit && count < 40)
        return count - 1
    }

    /** Normal padrão por Box-Muller sobre o RNG determinístico. */
    private fun normal(rng: RngStream): Double {
        val u1 = max(1e-12, rng.nextDouble())
        val u2 = rng.nextDouble()
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    /**
     * Fator de qualidade da chance com média 1: muitas chances fracas,
     * poucas claríssimas. Distribuição calibrada analiticamente; o harness
     * mede o resultado agregado.
     */
    private fun chanceQualityFactor(rng: RngStream): Double {
        val roll = rng.nextDouble()
        val raw = when {
            roll < 0.58 -> rng.nextDoubleInRange(0.08, 0.68)
            roll < 0.90 -> rng.nextDoubleInRange(0.68, 1.85)
            else -> rng.nextDoubleInRange(1.85, 4.60)
        }
        // Média bruta da mistura = 0.949; normaliza para média 1.
        return raw / 0.949
    }

    private fun List<Int>.averageOrZero(): Double =
        if (isEmpty()) 0.0 else average()

    private val INJURY_TYPES: List<String> = listOf(
        "lesão muscular",
        "entorse de tornozelo",
        "lesão no joelho",
        "pancada na coxa",
        "lesão no adutor",
    )
}
