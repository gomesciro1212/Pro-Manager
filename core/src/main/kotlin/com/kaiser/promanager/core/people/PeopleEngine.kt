package com.kaiser.promanager.core.people

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.match.MatchResultDetail
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.match.PlayerMatchOutcome
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.SeasonStats
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.SuspensionState
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.staff.StaffEngine
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Consequências da partida nas pessoas e recuperação diária.
 *
 * Único escritor de: estatísticas da temporada, forma, moral, fadiga
 * acumulada, condição física pós-jogo, lesão, suspensão/cartões por
 * competição, dívida de minutos prometidos, familiaridade tática,
 * entrosamento e moral do clube. Jogador e CPU passam exatamente pelas
 * mesmas regras — nada aqui lê `CareerState.currentClubId`.
 *
 * Determinístico: sem RNG, sem relógio, sem Android. Mesma entrada produz
 * o mesmo estado, jogador a jogador, independentemente da ordem do mapa.
 *
 * Contrato com o integrador:
 * - [applyMatch] é chamado uma vez por partida jogada, com o preset
 *   efetivamente usado por cada clube. A troca de preset é detectada pela
 *   familiaridade registrada do clube ([ClubCareerState.presetFamiliarity]):
 *   preset sem familiaridade registrada num clube que já registrou outro é
 *   preset novo para o elenco, mesmo que `tacticalPresetId` já tenha sido
 *   atualizado antes do jogo. Ao fim, `tacticalPresetId` passa a ser o
 *   preset usado.
 * - [processDay] é chamado uma vez por dia de calendário, antes dos jogos
 *   do dia. Calendário congestionado cobra porque há menos chamadas entre
 *   partidas — não há recuperação "por jogo" escondida aqui.
 *
 * Comissão técnica (só com `management.isInitialized`; sem gestão, o
 * comportamento é exatamente o anterior — um canal, um caminho):
 * - **Médico** é o dono de três canais novos: duração inicial da lesão
 *   de partida ([StaffEngine.StaffEffects.medicalInjuryDaysMilli]),
 *   velocidade diária de recuperação
 *   ([StaffEngine.StaffEffects.medicalRecoverySpeedMilli], ver
 *   [processDay]) e bônus de fitness no retorno
 *   ([StaffEngine.StaffEffects.medicalReturnFitnessBonus]).
 * - **Auxiliar** move só a coesão pós-partida
 *   ([StaffEngine.StaffEffects.assistantCohesionGainMilli]). Plano
 *   semanal e familiaridade já são dirigidos pela qualidade sincronizada
 *   em `ClubDevelopmentState` no motor de treino — o multiplicador de
 *   staff não entra nesses canais de novo.
 * - **Preparador** reduz a fadiga crônica gerada pela partida
 *   ([StaffEngine.StaffEffects.fitnessFatigueDeltaMilli]).
 *   Recuperação diária e risco de lesão de treino já são dirigidos pela
 *   qualidade sincronizada no motor de treino — sem multiplicador aqui.
 *
 * Entrada incoerente é rejeitada com `require` (nunca corrigida em
 * silêncio): outcome de jogador desconhecido ou de clube fora do jogo,
 * outcome duplicado, minutos/nota/carga fora da faixa, lesão sem duração,
 * mais de 11 titulares por lado. Jogar lesionado/suspenso não é rejeitado
 * (o motor de partida impede a escalação); aqui ele apenas não cura lesão
 * nem cumpre suspensão jogando.
 */
object PeopleEngine {

    /** Minutos mínimos para a nota entrar na média e mover a forma. */
    private const val RATED_MIN_MINUTES: Int = 15

    /** Minutos mínimos para clean sheet de goleiro/defesa. */
    private const val CLEAN_SHEET_MIN_MINUTES: Int = 60

    /** Amarelos acumulados numa competição que geram 1 jogo de suspensão. */
    private const val YELLOWS_FOR_SUSPENSION: Int = 5

    /**
     * Fração da carga aguda do jogo ([PlayerMatchOutcome.fatigueLoad], que
     * já inclui minutos e preset) que vira fadiga crônica acumulada. Um jogo
     * inteiro de carga ~90 em preset neutro soma ~22; a recuperação diária
     * (ver [processDay]) limpa isso numa semana normal e não limpa em
     * calendário congestionado.
     */
    private const val CHRONIC_FATIGUE_SHARE: Double = 0.25

    /** Familiaridade presumida de preset nunca registrado pelo clube. */
    private const val NEW_PRESET_FAMILIARITY: Int = 30

    /** Familiaridade presumida no primeiro registro do clube (início de carreira). */
    private const val INITIAL_PRESET_FAMILIARITY: Int = 55

    // Cache de uma entrada da validação chave=id das bases, por
    // identidade do mapa (mesma ressalva do ValidationCache): a
    // conferência varria as ~5 mil bases a cada partida/dia sobre o
    // mesmo mapa do dia.
    private var validatedBases: Map<PlayerId, PlayerBase>? = null
    private var validatedBasesSize: Int = -1

    private fun validateBases(playerBases: Map<PlayerId, PlayerBase>, origin: String) {
        synchronized(this) {
            if (validatedBases === playerBases &&
                validatedBasesSize == playerBases.size
            ) {
                return
            }
        }
        for ((playerId, base) in playerBases) {
            require(base.id == playerId) {
                "$origin: base ${base.id.value} na chave ${playerId.value}"
            }
        }
        synchronized(this) {
            validatedBases = playerBases
            validatedBasesSize = playerBases.size
        }
    }

    // ------------------------------------------------------------- partida

    fun applyMatch(
        career: CareerState,
        match: ScheduledMatch,
        detail: MatchResultDetail,
        playerBases: Map<PlayerId, PlayerBase>,
        homePreset: TacticalPreset,
        awayPreset: TacticalPreset,
    ): CareerState {
        validateMatchInput(career, match, detail, playerBases)

        val homeClub = career.clubs.getValue(match.homeClubId)
        val awayClub = career.clubs.getValue(match.awayClubId)
        val medianWages = medianWagesEur(
            career, match.homeClubId, match.awayClubId, playerBases,
        )
        val home = clubContext(
            side = MatchSide.HOME,
            club = homeClub,
            preset = homePreset,
            goalsFor = detail.homeGoals,
            goalsAgainst = detail.awayGoals,
            ownStrength = detail.expectation.home.strength.overall,
            opponentStrength = detail.expectation.away.strength.overall,
            penaltyWinnerSide = detail.penaltyWinnerSide,
            medianWageEur = medianWages.first,
            starters = startersOf(detail, MatchSide.HOME),
            staffEffects = staffEffectsOrNull(career, match.homeClubId),
        )
        val away = clubContext(
            side = MatchSide.AWAY,
            club = awayClub,
            preset = awayPreset,
            goalsFor = detail.awayGoals,
            goalsAgainst = detail.homeGoals,
            ownStrength = detail.expectation.away.strength.overall,
            opponentStrength = detail.expectation.home.strength.overall,
            penaltyWinnerSide = detail.penaltyWinnerSide,
            medianWageEur = medianWages.second,
            starters = startersOf(detail, MatchSide.AWAY),
            staffEffects = staffEffectsOrNull(career, match.awayClubId),
        )

        // Participou = outcome com minutos. Outcome com 0 minutos é tratado
        // como não participação (não conta aparição, cumpre suspensão).
        val outcomesByPlayer: Map<PlayerId, PlayerMatchOutcome> =
            detail.playerOutcomes
                .filter { it.minutesPlayed > 0 }
                .associateBy { it.playerId }

        // Cópia preguiçosa: só os dois elencos mudam; reconstruir o
        // mapa do mundo por mapValues a cada partida era hash de
        // ~5 mil entradas para trocar ~56.
        var updatedPlayers: MutableMap<PlayerId, PlayerCareerState>? = null
        for ((playerId, state) in career.players) {
            val context = when (state.clubId) {
                match.homeClubId -> home
                match.awayClubId -> away
                else -> null
            } ?: continue
            val outcome = outcomesByPlayer[playerId]
            val updated = if (outcome != null) {
                applyParticipant(state, outcome, context, match, playerBases[playerId])
            } else {
                applyNonParticipant(state, context, match, playerBases[playerId])
            }
            if (updated !== state) {
                val target = updatedPlayers
                    ?: career.players.toMutableMap().also { updatedPlayers = it }
                target[playerId] = updated
            }
        }
        val playersAfterMatch = updatedPlayers ?: career.players
        if (playersAfterMatch !== career.players) {
            CareerState.markPlayersValidated(playersAfterMatch)
            CareerState.markGeneratedSubsetValidated(
                career.generatedPlayers, playersAfterMatch,
            )
        }

        val updatedClubs = career.clubs.toMutableMap()
        updatedClubs[match.homeClubId] = applyClubConsequences(homeClub, home)
        updatedClubs[match.awayClubId] = applyClubConsequences(awayClub, away)
        CareerState.markClubsValidated(updatedClubs)
        CareerState.markTacticsSubsetValidated(career.tactics, updatedClubs)

        return career.copy(players = playersAfterMatch, clubs = updatedClubs)
    }

    // ----------------------------------------------------------------- dia

    /**
     * Um dia de recuperação para todos os jogadores (inclusive agentes
     * livres). Fitness e fadiga recuperam conforme idade e stamina da base;
     * sem base, regra genérica documentada: idade 27, stamina 70
     * (fitness +8/dia, fadiga -5/dia).
     *
     * Lesão decrementa 1 dia; ao zerar, some e o fitness volta reduzido
     * (teto conforme a duração total estimada: <=7 dias 85, <=21 dias 75,
     * mais que isso 65; duração desconhecida, teto 70) — nunca 100 no dia
     * do retorno. Nos dias seguintes o fitness volta a subir normalmente.
     * Enquanto lesionado, fitness recupera à metade do ritmo até esse teto.
     *
     * Com a gestão inicializada, o departamento médico do clube do
     * jogador move dois canais: a velocidade de recuperação
     * (`medicalRecoverySpeedMilli`, 1000 = 1 dia por dia) e o teto de
     * fitness do retorno (`medicalReturnFitnessBonus`, teto final em
     * 40..95 — retorno nunca é 100). Sem estado fracionário novo: o
     * decremento do dia é 0, 1 ou 2, decidido por um limiar determinístico
     * de (jogador, dia) — função pura, sem sorteio nem consumo de stream
     * de RNG, estável em save/load. Para o mesmo jogador no mesmo dia,
     * médico melhor nunca decrementa menos; no agregado de dias, a média
     * do decremento é a velocidade do departamento. Agente livre não tem
     * departamento: decremento 1 e teto sem bônus, como antes.
     */
    fun processDay(
        career: CareerState,
        date: GameDate,
        playerBases: Map<PlayerId, PlayerBase>,
    ): CareerState {
        validateBases(playerBases, "PeopleEngine.processDay")
        // Efeitos por clube uma vez por dia, não por jogador.
        val effectsByClub: Map<ClubId, StaffEngine.StaffEffects> =
            if (career.management.isInitialized) {
                career.clubs.keys.associateWith { clubId ->
                    StaffEngine.effectsFor(career.management.staff, clubId)
                }
            } else {
                emptyMap()
            }
        // Cópia preguiçosa: dia em que ninguém muda devolve a carreira
        // como está, sem reconstruir o mapa de 4.456 jogadores.
        var updatedPlayers: MutableMap<PlayerId, PlayerCareerState>? = null
        for ((playerId, state) in career.players) {
            val recovered = recoverOneDay(
                state, date, playerBases[playerId],
                state.clubId?.let { effectsByClub[it] },
            )
            if (recovered !== state) {
                val target = updatedPlayers
                    ?: career.players.toMutableMap().also { updatedPlayers = it }
                target[playerId] = recovered
            }
        }
        val updated = updatedPlayers ?: return career
        return career.copy(players = updated)
    }

    /** Efeitos de staff do clube, ou `null` sem gestão inicializada. */
    private fun staffEffectsOrNull(
        career: CareerState,
        clubId: ClubId,
    ): StaffEngine.StaffEffects? =
        if (career.management.isInitialized) {
            StaffEngine.effectsFor(career.management.staff, clubId)
        } else {
            null
        }

    private fun recoverOneDay(
        state: PlayerCareerState,
        date: GameDate,
        base: PlayerBase?,
        staffEffects: StaffEngine.StaffEffects?,
    ): PlayerCareerState {
        val age = base?.age ?: GENERIC_AGE
        val stamina = base?.attributes?.physical?.stamina ?: GENERIC_STAMINA
        val ageAdjustment = when {
            age < 23 -> (23 - age) * 0.15
            age > 29 -> -(age - 29) * 0.35
            else -> 0.0
        }
        val fitnessRecovery = (8.0 + (stamina - 70) * 0.06 + ageAdjustment)
            .roundToInt().coerceIn(3, 14)
        val fatigueRecovery = (5.0 + (stamina - 70) * 0.04 + ageAdjustment * 0.7)
            .roundToInt().coerceIn(2, 10)
        val newFatigue = max(0, state.accumulatedFatigue - fatigueRecovery)

        val injury = state.injury
            ?: return if (state.fitness >= 100 && newFatigue == state.accumulatedFatigue) {
                state
            } else {
                state.copy(
                    fitness = min(100, state.fitness + fitnessRecovery),
                    accumulatedFatigue = newFatigue,
                )
            }

        val returnFitnessCap = returnFitnessCap(injury, date, staffEffects)
        val rehabFitness = if (state.fitness < returnFitnessCap) {
            min(returnFitnessCap, state.fitness + max(1, fitnessRecovery / 2))
        } else {
            state.fitness
        }
        val remaining = injury.daysRemaining -
            injuryDecrementToday(state.playerId, date, staffEffects)
        return if (remaining <= 0) {
            state.copy(
                fitness = min(rehabFitness, returnFitnessCap),
                accumulatedFatigue = newFatigue,
                injury = null,
            )
        } else {
            state.copy(
                fitness = rehabFitness,
                accumulatedFatigue = newFatigue,
                injury = injury.copy(daysRemaining = remaining),
            )
        }
    }

    /**
     * Teto de fitness no retorno, pela duração total estimada da lesão,
     * mais o bônus (ou penalidade) do departamento médico com a gestão
     * inicializada. Teto final em 40..95: nem o melhor médico devolve o
     * jogador a 100 no dia do retorno, nem a vaga aberta zera o retorno.
     */
    private fun returnFitnessCap(
        injury: InjuryState,
        date: GameDate,
        staffEffects: StaffEngine.StaffEffects?,
    ): Int {
        val baseCap = if (injury.occurredEpochDay < 0L) {
            70
        } else {
            val elapsed = (date.epochDay - injury.occurredEpochDay).toInt()
            val totalDays = max(injury.daysRemaining, elapsed + injury.daysRemaining)
            when {
                totalDays <= 7 -> 85
                totalDays <= 21 -> 75
                else -> 65
            }
        }
        val bonus = staffEffects?.medicalReturnFitnessBonus ?: 0
        return (baseCap + bonus).coerceIn(40, 95)
    }

    /**
     * Quantos dias a lesão anda hoje: 1 sem gestão/departamento; com
     * médico, a parte inteira da velocidade mais o resto decidido pelo
     * limiar determinístico do dia. Velocidade 850 (vaga aberta) anda 0
     * em ~15% dos dias; 1230 (médico forte) anda 2 em ~23% dos dias. O
     * limiar é função pura de (jogador, dia): mesmo jogador, mesmo dia,
     * velocidade maior nunca anda menos — monotônico por dia e no
     * agregado, sem estado fracionário e sem sorteio.
     */
    private fun injuryDecrementToday(
        playerId: PlayerId,
        date: GameDate,
        staffEffects: StaffEngine.StaffEffects?,
    ): Int {
        val speedMilli = staffEffects?.medicalRecoverySpeedMilli ?: return 1
        val wholeDays = speedMilli / 1000
        val remainderMilli = speedMilli % 1000
        if (remainderMilli == 0) return wholeDays
        val threshold = stableDayThresholdMilli(playerId, date.epochDay)
        return wholeDays + if (threshold < remainderMilli) 1 else 0
    }

    /**
     * Limiar 0..999 determinístico de (jogador, dia), no mesmo espírito
     * do hash estável do scout: mistura inteira pura, sem RNG, sem
     * relógio, idêntica após save/load e entre execuções.
     */
    private fun stableDayThresholdMilli(playerId: PlayerId, epochDay: Long): Int {
        var hash = playerId.value * -7046029254386353131L
        hash = hash xor (epochDay * -4658895280553007687L)
        hash = hash xor (hash ushr 33)
        hash *= -7723592293110705685L
        hash = hash xor (hash ushr 29)
        return Math.floorMod(hash, 1000L).toInt()
    }

    private const val GENERIC_AGE: Int = 27
    private const val GENERIC_STAMINA: Int = 70

    // ---------------------------------------------------------- participante

    private fun applyParticipant(
        state: PlayerCareerState,
        outcome: PlayerMatchOutcome,
        context: ClubMatchContext,
        match: ScheduledMatch,
        base: PlayerBase?,
    ): PlayerCareerState {
        val rated = outcome.minutesPlayed >= RATED_MIN_MINUTES
        val ratingDelta = if (rated) outcome.rating - expectedRating(state, outcome, context) else null

        val newDebt = updatedPromiseDebt(
            state = state,
            minutes = outcome.minutesPlayed,
            exemptFromDeficit = outcome.injuryType != null,
        )

        val (newMorale, newMoraleProgress) = moraleAfter(
            state = state,
            minutes = outcome.minutesPlayed,
            ratingDelta = ratingDelta,
            context = context,
            wageEur = wageEur(state, base),
            newDebtMinutes = newDebt,
            participated = true,
            unavailable = false,
        )
        return state.copy(
            fitness = min(state.fitness, outcome.fitnessAfter),
            morale = newMorale,
            moraleProgressMilli = newMoraleProgress,
            form = formAfter(state.form, outcome, ratingDelta),
            injury = injuryAfterMatch(state, outcome, match, context.staffEffects),
            stats = statsAfter(state.stats, outcome, context),
            accumulatedFatigue = fatigueAfter(
                state.accumulatedFatigue, outcome, context.preset, context.staffEffects,
            ),
            suspensions = suspensionsAfterCards(state, outcome, match),
            promiseDebtMinutes = newDebt,
            tacticalFamiliarity = familiarityAfterPlaying(state, outcome, context),
        )
    }

    private fun statsAfter(
        stats: SeasonStats,
        outcome: PlayerMatchOutcome,
        context: ClubMatchContext,
    ): SeasonStats {
        val cleanSheet = context.goalsAgainst == 0 &&
            outcome.minutesPlayed >= CLEAN_SHEET_MIN_MINUTES &&
            (outcome.assignedPosition.line == PositionLine.GOALKEEPER ||
                outcome.assignedPosition.line == PositionLine.DEFENCE)
        val rated = outcome.minutesPlayed >= RATED_MIN_MINUTES
        return stats.copy(
            appearances = stats.appearances + 1,
            starts = stats.starts + if (outcome.started) 1 else 0,
            goals = stats.goals + outcome.goals,
            assists = stats.assists + outcome.assists,
            minutesPlayed = stats.minutesPlayed + outcome.minutesPlayed,
            yellowCards = stats.yellowCards + outcome.yellowCards,
            redCards = stats.redCards + if (outcome.redCard) 1 else 0,
            cleanSheets = stats.cleanSheets + if (cleanSheet) 1 else 0,
            ratingMilliTotal = stats.ratingMilliTotal +
                if (rated) (outcome.rating * 1000.0).roundToInt() else 0,
            ratedAppearances = stats.ratedAppearances + if (rated) 1 else 0,
        )
    }

    /**
     * Nota esperada: nível do jogador (overall atual), linha da posição e
     * força do adversário em relação ao próprio time
     * ([MatchResultDetail.expectation]). Adversário mais forte baixa a
     * expectativa — a mesma nota vale mais forma contra ele.
     */
    private fun expectedRating(
        state: PlayerCareerState,
        outcome: PlayerMatchOutcome,
        context: ClubMatchContext,
    ): Double {
        val positionAdjustment = when (outcome.assignedPosition.line) {
            // Ajuste por linha calibrado pela réplica: a nota do motor
            // já embute gols/assistências do ataque e gols sofridos da
            // defesa/gol; sem compensar, forma de atacante nascia alta
            // e a de defensor/goleiro, baixa, sem desempenho envolvido.
            PositionLine.GOALKEEPER -> -0.22
            PositionLine.DEFENCE -> -0.23
            PositionLine.MIDFIELD -> 0.03
            PositionLine.ATTACK -> 0.17
        }
        val strengthGap = context.opponentStrength - context.ownStrength
        return (6.05 + (state.currentOverall - 72) * 0.028 + positionAdjustment -
            strengthGap * 0.018).coerceIn(5.0, 7.6)
    }

    /**
     * Forma é desempenho contra esperado: alvo 50 + desvio da nota x25,
     * movimento em direção ao alvo com peso dos minutos (jogo inteiro move
     * 35% do caminho). Sem nota válida (<15 min), forma não se move.
     */
    private fun formAfter(form: Int, outcome: PlayerMatchOutcome, ratingDelta: Double?): Int {
        if (ratingDelta == null) return form
        val target = (50.0 + ratingDelta * 25.0).coerceIn(0.0, 100.0)
        val weight = 0.35 * min(1.0, outcome.minutesPlayed / 90.0)
        return (form + (target - form) * weight).roundToInt().coerceIn(0, 100)
    }

    /**
     * Fadiga crônica sobe com a carga do jogo modulada pela intensidade do
     * preset (pressão, contrapressão e ritmo): preset neutro (média 50)
     * fator 1.0, pressão alta ~1.11, bloco baixo ~0.92.
     *
     * Com a gestão inicializada, o preparador físico escala a fadiga que
     * a partida gera (`fitnessFatigueDeltaMilli`, menor é melhor:
     * qualidade 90 gera ~0,88x, vaga aberta ~1,10x). É o canal novo do
     * preparador aqui — recuperação diária e risco de lesão de treino já
     * respondem à qualidade sincronizada no motor de treino e não são
     * multiplicados de novo.
     */
    private fun fatigueAfter(
        accumulatedFatigue: Int,
        outcome: PlayerMatchOutcome,
        preset: TacticalPreset,
        staffEffects: StaffEngine.StaffEffects?,
    ): Int {
        val parameters = preset.parameters
        val intensity = (parameters.pressingIntensity + parameters.counterPressing +
            parameters.tempo) / 3.0
        val intensityFactor = 0.85 + intensity / 100.0 * 0.3
        val fitnessFactor = (staffEffects?.fitnessFatigueDeltaMilli ?: 1000) / 1000.0
        val added = (outcome.fatigueLoad * CHRONIC_FATIGUE_SHARE * intensityFactor *
            fitnessFactor).roundToInt()
        return (accumulatedFatigue + added).coerceIn(0, 100)
    }

    /**
     * Lesão do outcome vira [InjuryState] (dias = semanas x7, causa e data
     * do jogo). Já lesionado não é curado por jogar: fica a lesão mais
     * longa entre a vigente e a nova.
     *
     * Com a gestão inicializada, a duração inicial é a do departamento
     * médico do clube (`medicalInjuryDaysMilli`, menor é melhor, já com
     * bônus de especialidade): médico forte encurta o prognóstico, vaga
     * aberta alonga. Mínimo de 1 dia — lesão de partida nunca nasce
     * curada. A velocidade de recuperação dia a dia é canal separado, em
     * [processDay].
     */
    private fun injuryAfterMatch(
        state: PlayerCareerState,
        outcome: PlayerMatchOutcome,
        match: ScheduledMatch,
        staffEffects: StaffEngine.StaffEffects?,
    ): InjuryState? {
        val injuryType = outcome.injuryType ?: return state.injury
        val baseDays = outcome.injuryWeeksOut * 7
        val adjustedDays = if (staffEffects == null) {
            baseDays
        } else {
            max(
                1,
                ceil(baseDays * staffEffects.medicalInjuryDaysMilli / 1000.0).toInt(),
            )
        }
        val newInjury = InjuryState(
            type = injuryType,
            daysRemaining = adjustedDays,
            cause = outcome.injuryCause,
            occurredEpochDay = match.date.epochDay,
        )
        val current = state.injury ?: return newInjury
        return if (current.daysRemaining >= newInjury.daysRemaining) current else newInjury
    }

    /**
     * Cartões do participante, só na competição do jogo. Expulsão
     * ([PlayerMatchOutcome.suspensionMatches] > 0; vermelho sem suspensão
     * informada vale 1 jogo) soma a suspensão e zera os amarelos
     * acumulados, sem somar os amarelos do próprio jogo. Sem expulsão,
     * amarelos acumulam; ao atingir 5, gera 1 jogo e zera o acúmulo.
     */
    private fun suspensionsAfterCards(
        state: PlayerCareerState,
        outcome: PlayerMatchOutcome,
        match: ScheduledMatch,
    ): List<SuspensionState> {
        val effectiveSuspension = max(
            outcome.suspensionMatches,
            if (outcome.redCard) 1 else 0,
        )
        if (effectiveSuspension == 0 && outcome.yellowCards == 0) return state.suspensions

        val existing = state.suspensions.firstOrNull { it.competitionId == match.competitionId }
        val updated = if (effectiveSuspension > 0) {
            SuspensionState(
                competitionId = match.competitionId,
                matchesRemaining = (existing?.matchesRemaining ?: 0) + effectiveSuspension,
                accumulatedYellowCards = 0,
                reason = "expulsão",
            )
        } else {
            val accumulated = (existing?.accumulatedYellowCards ?: 0) + outcome.yellowCards
            if (accumulated >= YELLOWS_FOR_SUSPENSION) {
                SuspensionState(
                    competitionId = match.competitionId,
                    matchesRemaining = (existing?.matchesRemaining ?: 0) + 1,
                    accumulatedYellowCards = 0,
                    reason = "acúmulo de cartões amarelos",
                )
            } else {
                SuspensionState(
                    competitionId = match.competitionId,
                    matchesRemaining = existing?.matchesRemaining ?: 0,
                    accumulatedYellowCards = accumulated,
                    reason = existing?.reason ?: "",
                )
            }
        }
        return replaceSuspension(state.suspensions, updated)
    }

    /**
     * Familiaridade do jogador: sobe jogando no preset estabelecido do
     * clube (jogo inteiro +3). Em preset novo para o clube, a referência
     * passa a ser a familiaridade do clube com ele — a familiaridade com o
     * preset antigo não se transfere.
     */
    private fun familiarityAfterPlaying(
        state: PlayerCareerState,
        outcome: PlayerMatchOutcome,
        context: ClubMatchContext,
    ): Int {
        val gain = when {
            outcome.minutesPlayed >= 60 -> 3
            outcome.minutesPlayed >= 30 -> 2
            else -> 1
        }
        val base = if (context.presetIsNewToClub) {
            min(state.tacticalFamiliarity, context.presetFamiliarityBefore)
        } else {
            state.tacticalFamiliarity
        }
        return (base + gain).coerceIn(0, 100)
    }

    // ------------------------------------------------------- não participante

    /**
     * Quem não jogou também reage: cumpre 1 jogo de suspensão vigente nesta
     * competição (outra competição não é cumprida nem afetada), sente o
     * resultado pela metade e cobra minutos contra papel/promessa.
     * Indisponível (lesionado ou suspenso nesta competição) não acumula
     * dívida nem perde moral por minutos — não era escalável.
     */
    private fun applyNonParticipant(
        state: PlayerCareerState,
        context: ClubMatchContext,
        match: ScheduledMatch,
        base: PlayerBase?,
    ): PlayerCareerState {
        val suspendedHere = state.isSuspendedFor(match.competitionId)
        val unavailable = state.injury != null || suspendedHere

        val suspensions = if (suspendedHere) {
            val existing = state.suspensions.first { it.competitionId == match.competitionId }
            val remaining = existing.matchesRemaining - 1
            replaceSuspension(
                state.suspensions,
                existing.copy(
                    matchesRemaining = remaining,
                    reason = if (remaining == 0) "" else existing.reason,
                ),
            )
        } else {
            state.suspensions
        }

        val newDebt = if (unavailable) {
            state.promiseDebtMinutes
        } else {
            updatedPromiseDebt(state, minutes = 0, exemptFromDeficit = false)
        }

        val familiarity = if (context.presetIsNewToClub) {
            min(state.tacticalFamiliarity, context.presetFamiliarityBefore)
        } else {
            state.tacticalFamiliarity
        }

        val (newMorale, newMoraleProgress) = moraleAfter(
            state = state,
            minutes = 0,
            ratingDelta = null,
            context = context,
            wageEur = wageEur(state, base),
            newDebtMinutes = newDebt,
            participated = false,
            unavailable = unavailable,
        )
        return state.copy(
            morale = newMorale,
            moraleProgressMilli = newMoraleProgress,
            suspensions = suspensions,
            promiseDebtMinutes = newDebt,
            tacticalFamiliarity = familiarity,
        )
    }

    private fun replaceSuspension(
        suspensions: List<SuspensionState>,
        updated: SuspensionState,
    ): List<SuspensionState> =
        if (suspensions.any { it.competitionId == updated.competitionId }) {
            suspensions.map { if (it.competitionId == updated.competitionId) updated else it }
        } else {
            suspensions + updated
        }

    // ----------------------------------------------------------------- moral

    /**
     * Dívida de promessa: déficit de minutos contra o prometido soma,
     * excedente abate (piso 0). Sem promessa, a dívida não se move — papel
     * gera expectativa de moral, não dívida. Lesão no jogo isenta o déficit
     * daquele jogo (o excedente continua abatendo).
     */
    private fun updatedPromiseDebt(
        state: PlayerCareerState,
        minutes: Int,
        exemptFromDeficit: Boolean,
    ): Int {
        val promised = state.promisedMinutesPerMatch ?: return state.promiseDebtMinutes
        val balance = promised - minutes
        if (balance > 0 && exemptFromDeficit) return state.promiseDebtMinutes
        return max(0, state.promiseDebtMinutes + balance)
    }

    /**
     * Moral = evento do jogo + atração para uma linha de base.
     *
     * Evento: resultado, nota contra esperado e minutos contra
     * papel/promessa (promessa quebrada tem penalidade extra; promessa
     * superada, bônus menor). Linha de base: 50 + salário relativo à
     * mediana do elenco + status do papel - dívida de promessa acumulada;
     * a atração é de 8% por jogo, para salário/papel pesarem como
     * equilíbrio, não como deriva infinita a cada partida.
     */
    private fun moraleAfter(
        state: PlayerCareerState,
        minutes: Int,
        ratingDelta: Double?,
        context: ClubMatchContext,
        wageEur: Long?,
        newDebtMinutes: Int,
        participated: Boolean,
        unavailable: Boolean,
    ): Pair<Int, Int> {
        val resultComponent = context.resultMoraleComponent *
            if (participated) 1.0 else 0.5
        val ratingComponent = ratingDelta?.let { (it * 3.0).coerceIn(-6.0, 6.0) } ?: 0.0

        val expectedMinutes = state.promisedMinutesPerMatch
            ?: state.squadRole.expectedMinutesPerMatch
        val minutesComponent = if (unavailable) {
            0.0
        } else {
            ((minutes - expectedMinutes) * 0.035).coerceIn(-6.0, 6.0)
        }
        val promisedMinutes = state.promisedMinutesPerMatch
        val promiseComponent = when {
            unavailable || promisedMinutes == null -> 0.0
            minutes < promisedMinutes ->
                -min(4.0, (promisedMinutes - minutes) * 0.025)
            else -> min(2.0, (minutes - promisedMinutes) * 0.0125)
        }

        val baseline = 50.0 + wageAdjustment(wageEur, context.medianWageEur) +
            roleAdjustment(state.squadRole) - min(10.0, newDebtMinutes / 45.0)
        val currentMorale = state.morale + state.moraleProgressMilli / 1000.0
        val pullToBaseline = (baseline - currentMorale) * 0.10

        val delta = (resultComponent + ratingComponent + minutesComponent +
            promiseComponent + pullToBaseline).coerceIn(-12.0, 12.0)
        val totalMilli = (state.morale * 1000 + state.moraleProgressMilli +
            (delta * 1000.0).roundToInt()).coerceIn(0, 100_000)
        return (totalMilli / 1000) to (totalMilli % 1000)
    }

    /** Salário contra a mediana do elenco: metade da mediana ~-4, dobro ~+4. */
    private fun wageAdjustment(wageEur: Long?, medianWageEur: Double?): Double {
        if (wageEur == null || medianWageEur == null || medianWageEur <= 0.0) return 0.0
        val ratio = max(0.05, wageEur.toDouble() / medianWageEur)
        return (ln(ratio) * 6.0).coerceIn(-8.0, 6.0)
    }

    private fun roleAdjustment(role: SquadRole): Double = when (role) {
        SquadRole.KEY_PLAYER -> 3.0
        SquadRole.FIRST_TEAM -> 2.0
        SquadRole.ROTATION -> 0.0
        SquadRole.BACKUP -> -2.0
        SquadRole.YOUTH -> -1.0
    }

    private fun wageEur(state: PlayerCareerState, base: PlayerBase?): Long? =
        state.contract?.weeklyWageEur ?: base?.weeklyWageEur

    /**
     * Medianas salariais dos dois elencos (contrato, senão base) numa
     * varredura só; null sem salários conhecidos.
     */
    private fun medianWagesEur(
        career: CareerState,
        homeClubId: ClubId,
        awayClubId: ClubId,
        playerBases: Map<PlayerId, PlayerBase>,
    ): Pair<Double?, Double?> {
        val homeWages = ArrayList<Long>()
        val awayWages = ArrayList<Long>()
        for (player in career.players.values) {
            val target = when (player.clubId) {
                homeClubId -> homeWages
                awayClubId -> awayWages
                else -> continue
            }
            wageEur(player, playerBases[player.playerId])?.let { target += it }
        }
        fun median(wages: ArrayList<Long>): Double? {
            if (wages.isEmpty()) return null
            wages.sort()
            val middle = wages.size / 2
            return if (wages.size % 2 == 1) {
                wages[middle].toDouble()
            } else {
                (wages[middle - 1] + wages[middle]) / 2.0
            }
        }
        return median(homeWages) to median(awayWages)
    }

    // ----------------------------------------------------------------- clube

    /**
     * Entrosamento evolui com continuidade do XI, familiaridade com o
     * preset (troca cobra conforme o quanto o elenco conhece o novo) e
     * resultado. Familiaridade do preset usado sobe; a dos demais decai
     * 1 por jogo do clube. Moral do clube reage ao resultado (com margem
     * e força do adversário no empate), com leve atração para 50.
     *
     * Com a gestão inicializada, o auxiliar move o delta de coesão
     * pós-partida (`assistantCohesionGainMilli`): ganho de coesão é
     * multiplicado pelo fator e perda é dividida por ele — auxiliar
     * forte faz o grupo entrosar mais rápido e segurar o vestiário na
     * derrota; vaga aberta faz o inverso. É o único canal do auxiliar
     * aqui: familiaridade (jogador e preset) já responde à qualidade
     * sincronizada no treino, sem multiplicador de staff por cima.
     */
    private fun applyClubConsequences(
        club: ClubCareerState,
        context: ClubMatchContext,
    ): ClubCareerState {
        val continuityComponent = if (club.lastStartingXi.isEmpty() || context.starters.isEmpty()) {
            0.0
        } else {
            val overlap = context.starters.count { it in club.lastStartingXi }
            val denominator = max(club.lastStartingXi.size, context.starters.size)
            (overlap.toDouble() / denominator - 0.6) * 10.0
        }
        val familiarityComponent = ((context.presetFamiliarityBefore - 55) / 10.0)
            .coerceIn(-3.0, 3.0)
        val presetChangePenalty = if (context.presetIsNewToClub) {
            -(70 - context.presetFamiliarityBefore).coerceIn(0, 40) / 10.0
        } else {
            0.0
        }
        val rawCohesionDelta = continuityComponent + familiarityComponent +
            presetChangePenalty + context.cohesionResultComponent
        val cohesionFactor =
            (context.staffEffects?.assistantCohesionGainMilli ?: 1000) / 1000.0
        val cohesionDelta = (
            if (rawCohesionDelta >= 0.0) {
                rawCohesionDelta * cohesionFactor
            } else {
                rawCohesionDelta / cohesionFactor
            }
            ).coerceIn(-10.0, 8.0)

        // Familiaridade do clube ruma ao equilíbrio da continuidade do
        // XI (alta 95, média 87, baixa 78) em passos de 8% da distância:
        // não satura em 100 só mantendo o preset, e rodar demais ou
        // trocar tarde cobra no objetivo de identidade da diretoria
        // (réplica tools/replica_objetivos_jovens_identidade.py).
        val familiarityEquilibrium = when {
            continuityComponent >= 1.0 -> 95
            continuityComponent >= 0.0 -> 87
            else -> 78
        }
        val familiarityGain = ((familiarityEquilibrium -
            context.presetFamiliarityBefore) * 0.08)
            .roundToInt().coerceIn(-2, 3)
        val updatedFamiliarity = club.presetFamiliarity
            .mapValues { (presetId, familiarity) ->
                if (presetId == context.preset.id) {
                    familiarity
                } else {
                    max(0, familiarity - 1)
                }
            }
            .toMutableMap()
        updatedFamiliarity[context.preset.id] =
            (context.presetFamiliarityBefore + familiarityGain).coerceIn(0, 100)

        val moraleDelta = (context.clubMoraleComponent +
            (50 - club.morale) * 0.03).coerceIn(-6.0, 6.0)

        return club.copy(
            morale = (club.morale + moraleDelta.roundToInt()).coerceIn(0, 100),
            tacticalPresetId = context.preset.id,
            cohesion = (club.cohesion + cohesionDelta.roundToInt()).coerceIn(0, 100),
            presetFamiliarity = updatedFamiliarity,
            lastStartingXi = if (context.starters.isEmpty()) {
                club.lastStartingXi
            } else {
                context.starters
            },
        )
    }

    // -------------------------------------------------------------- contexto

    private enum class ResultKind { WIN, PENALTY_WIN, DRAW, PENALTY_LOSS, LOSS }

    private data class ClubMatchContext(
        val side: MatchSide,
        val preset: TacticalPreset,
        val goalsFor: Int,
        val goalsAgainst: Int,
        val ownStrength: Double,
        val opponentStrength: Double,
        val medianWageEur: Double?,
        val starters: List<PlayerId>,
        val presetFamiliarityBefore: Int,
        val presetIsNewToClub: Boolean,
        val resultMoraleComponent: Double,
        val clubMoraleComponent: Double,
        val cohesionResultComponent: Double,
        /** Efeitos da comissão do clube; `null` sem gestão inicializada. */
        val staffEffects: StaffEngine.StaffEffects?,
    )

    private fun clubContext(
        side: MatchSide,
        club: ClubCareerState,
        preset: TacticalPreset,
        goalsFor: Int,
        goalsAgainst: Int,
        ownStrength: Double,
        opponentStrength: Double,
        penaltyWinnerSide: MatchSide?,
        medianWageEur: Double?,
        starters: List<PlayerId>,
        staffEffects: StaffEngine.StaffEffects?,
    ): ClubMatchContext {
        // Vencedor nos pênaltis decide o confronto: na volta, quem
        // venceu o jogo mas perdeu a disputa não sai como vencedor.
        val kind = when {
            penaltyWinnerSide == side -> ResultKind.PENALTY_WIN
            penaltyWinnerSide != null -> ResultKind.PENALTY_LOSS
            goalsFor > goalsAgainst -> ResultKind.WIN
            goalsFor < goalsAgainst -> ResultKind.LOSS
            else -> ResultKind.DRAW
        }
        // Empate contra adversário bem mais forte anima; contra bem mais
        // fraco, frustra.
        val drawComponent = when {
            opponentStrength - ownStrength >= 5.0 -> 1.0
            ownStrength - opponentStrength >= 5.0 -> -1.0
            else -> 0.0
        }
        val marginComponent = if (abs(goalsFor - goalsAgainst) >= 3) {
            if (goalsFor > goalsAgainst) 1.0 else -1.0
        } else {
            0.0
        }
        val resultMorale = when (kind) {
            ResultKind.WIN -> 4.0 + marginComponent
            ResultKind.PENALTY_WIN -> 3.0
            ResultKind.DRAW -> drawComponent
            ResultKind.PENALTY_LOSS -> -3.0
            ResultKind.LOSS -> -4.0 + marginComponent
        }
        val cohesionResult = when (kind) {
            ResultKind.WIN -> 2.0
            ResultKind.PENALTY_WIN -> 1.0
            ResultKind.DRAW -> 0.0
            ResultKind.PENALTY_LOSS -> -1.0
            ResultKind.LOSS -> -2.0
        }

        val presetIsNew = preset.id != club.tacticalPresetId ||
            (club.presetFamiliarity.isNotEmpty() && preset.id !in club.presetFamiliarity)
        val familiarityBefore = club.presetFamiliarity[preset.id]
            ?: if (presetIsNew) NEW_PRESET_FAMILIARITY else INITIAL_PRESET_FAMILIARITY

        return ClubMatchContext(
            side = side,
            preset = preset,
            goalsFor = goalsFor,
            goalsAgainst = goalsAgainst,
            ownStrength = ownStrength,
            opponentStrength = opponentStrength,
            medianWageEur = medianWageEur,
            starters = starters,
            presetFamiliarityBefore = familiarityBefore,
            presetIsNewToClub = presetIsNew,
            resultMoraleComponent = resultMorale,
            clubMoraleComponent = resultMorale,
            cohesionResultComponent = cohesionResult,
            staffEffects = staffEffects,
        )
    }

    private fun startersOf(detail: MatchResultDetail, side: MatchSide): List<PlayerId> =
        detail.playerOutcomes
            .filter { it.side == side && it.started && it.minutesPlayed > 0 }
            .map { it.playerId }

    // -------------------------------------------------------------- validação

    private fun validateMatchInput(
        career: CareerState,
        match: ScheduledMatch,
        detail: MatchResultDetail,
        playerBases: Map<PlayerId, PlayerBase>,
    ) {
        require(match.homeClubId in career.clubs) {
            "PeopleEngine.applyMatch: clube mandante ${match.homeClubId.value} fora da carreira"
        }
        require(match.awayClubId in career.clubs) {
            "PeopleEngine.applyMatch: clube visitante ${match.awayClubId.value} fora da carreira"
        }
        require(detail.homeGoals >= 0 && detail.awayGoals >= 0) {
            "PeopleEngine.applyMatch: placar negativo ${detail.homeGoals}x${detail.awayGoals}"
        }
        // Pênaltis decidem o AGREGADO: na volta de ida/volta o placar
        // do jogo pode ser decisivo com o agregado empatado.
        require(
            detail.penaltyWinnerSide == null ||
                detail.homeGoals + detail.aggregateBefore.homeGoals ==
                detail.awayGoals + detail.aggregateBefore.awayGoals,
        ) {
            "PeopleEngine.applyMatch: vencedor nos pênaltis sem empate no agregado"
        }
        validateBases(playerBases, "PeopleEngine.applyMatch")

        val outcomeIds = detail.playerOutcomes.map { it.playerId }
        require(outcomeIds.size == outcomeIds.distinct().size) {
            "PeopleEngine.applyMatch: outcome duplicado para o mesmo jogador"
        }
        for (side in MatchSide.values()) {
            val starterCount = detail.playerOutcomes.count { it.side == side && it.started }
            require(starterCount <= 11) {
                "PeopleEngine.applyMatch: $starterCount titulares de um lado (máximo 11)"
            }
        }

        for (outcome in detail.playerOutcomes) {
            val state = career.players[outcome.playerId]
                ?: throw IllegalArgumentException(
                    "PeopleEngine.applyMatch: outcome de jogador desconhecido " +
                        "${outcome.playerId.value}",
                )
            val expectedClubId = when (outcome.side) {
                MatchSide.HOME -> match.homeClubId
                MatchSide.AWAY -> match.awayClubId
            }
            require(state.clubId == expectedClubId) {
                "PeopleEngine.applyMatch: jogador ${outcome.playerId.value} é do clube " +
                    "${state.clubId?.value}, mas o outcome é pelo clube ${expectedClubId.value} " +
                    "no jogo ${match.id}"
            }
            validateOutcome(outcome)
        }
    }

    private fun validateOutcome(outcome: PlayerMatchOutcome) {
        val id = outcome.playerId.value
        require(outcome.minutesPlayed in 0..130) {
            "PeopleEngine.applyMatch: minutos fora de 0..130: ${outcome.minutesPlayed} (id=$id)"
        }
        require(!outcome.started || outcome.minutesPlayed > 0) {
            "PeopleEngine.applyMatch: titular com 0 minutos (id=$id)"
        }
        require(
            outcome.goals >= 0 && outcome.assists >= 0 &&
                outcome.shots >= 0 && outcome.saves >= 0,
        ) {
            "PeopleEngine.applyMatch: estatística negativa no outcome (id=$id)"
        }
        require(outcome.yellowCards in 0..2) {
            "PeopleEngine.applyMatch: amarelos fora de 0..2: ${outcome.yellowCards} (id=$id)"
        }
        require(outcome.rating.isFinite() && outcome.rating in 0.0..10.0) {
            "PeopleEngine.applyMatch: nota fora de 0..10: ${outcome.rating} (id=$id)"
        }
        require(outcome.xg.isFinite() && outcome.xg >= 0.0) {
            "PeopleEngine.applyMatch: xG inválido: ${outcome.xg} (id=$id)"
        }
        require(outcome.fitnessAfter in 0..100) {
            "PeopleEngine.applyMatch: fitnessAfter fora de 0..100: ${outcome.fitnessAfter} (id=$id)"
        }
        require(outcome.fatigueLoad in 0..100) {
            "PeopleEngine.applyMatch: fatigueLoad fora de 0..100: ${outcome.fatigueLoad} (id=$id)"
        }
        require(outcome.suspensionMatches in 0..10) {
            "PeopleEngine.applyMatch: suspensionMatches fora de 0..10: " +
                "${outcome.suspensionMatches} (id=$id)"
        }
        require(outcome.injuryWeeksOut >= 0) {
            "PeopleEngine.applyMatch: injuryWeeksOut negativo (id=$id)"
        }
        val injuryType = outcome.injuryType
        if (injuryType != null) {
            require(injuryType.isNotBlank()) {
                "PeopleEngine.applyMatch: injuryType vazio (id=$id)"
            }
            require(outcome.injuryWeeksOut > 0) {
                "PeopleEngine.applyMatch: lesão sem duração (id=$id)"
            }
        } else {
            require(outcome.injuryWeeksOut == 0) {
                "PeopleEngine.applyMatch: duração de lesão sem tipo de lesão (id=$id)"
            }
        }
    }
}
