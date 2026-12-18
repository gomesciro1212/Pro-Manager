package com.kaiser.promanager.core.retirement

import com.kaiser.promanager.core.academy.AcademyEngine
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.inbox.MessageEngine
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerExitReason
import com.kaiser.promanager.core.model.PlayerExitRecord
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.RetirementAnnouncement
import com.kaiser.promanager.core.model.RetirementState
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.rng.DeterministicRng
import kotlin.math.max
import kotlin.math.min

/**
 * Aposentadoria e saída do mundo — o equilíbrio das fornadas.
 *
 * Regras declaradas (calibração de desenho, medida pelo harness no CI):
 *
 * 1. **Aposentadoria é anunciada, nunca surpresa no meio da competição.**
 *    Uma vez por temporada/coorte o motor sorteia quem anuncia, com
 *    probabilidade por idade (goleiro 3 anos mais tarde), minutos
 *    recentes, lesão em curso, overall e contrato. Quem anuncia joga até
 *    o fim da temporada e sai na virada dela: Europa/MLS em 1º de julho,
 *    Brasil em 1º de janeiro (calendários deslocados, coortes separadas).
 * 2. **Agente livre sem clube por tempo demais sai do mundo.** O prazo
 *    cresce com o overall (jogador bom espera mais): 545 dias na base
 *    (1,5 ano; eram 730 — população media 1,09× em 2 temporadas, teto
 *    1,08), +30 dias por ponto acima de 65, teto de 3 anos.
 * 3. **Jovem dispensado sem evolução sai mais cedo**: status RELEASED,
 *    sem clube há 1 ano, menos de 450 minutos profissionais e overall
 *    até 68. Quem evoluiu ou achou clube fica.
 * 4. **Sair limpa tudo que é vivo e arquiva o que é história**: fora de
 *    elenco, gerados, táticas, treino, conhecimento/lista de alvos/
 *    relatórios de olheiro e negociações ativas (reserva liberada);
 *    registro da base e arquivo de saída ficam.
 * 5. **CPU repõe**: clube da CPU abaixo do piso de elenco promove jovem
 *    da própria base e contrata agente livre pelo mercado validado, na
 *    mesma virada — aposentadoria em massa não deixa clube quebrado.
 *
 * Determinístico: sorteio pelo stream "retirement" do RNG da carreira,
 * ordem estável por ID, idempotente por chave temporada:coorte.
 */
object RetirementEngine {

    /** Idade em que a curva de aposentadoria começa a pesar (linha). */
    const val RETIREMENT_AGE_LINE: Int = 33

    /** Goleiro aposenta mais tarde: mesma curva deslocada. */
    const val RETIREMENT_AGE_GOALKEEPER: Int = 36

    /** Idade em que ninguém continua, anunciado ou não. */
    const val HARD_RETIREMENT_AGE: Int = 45

    /** Prazo base de agente livre sem clube antes de sair (dias). */
    const val FREE_AGENT_EXIT_DAYS: Long = 545L

    /** Prazo do jovem dispensado sem evolução (dias sem clube). */
    const val RELEASED_YOUTH_EXIT_DAYS: Long = 365L

    data class AnnounceResult(
        val career: CareerState,
        val announcedPlayerIds: List<PlayerId>,
        val alreadyProcessed: Boolean,
    )

    data class ExitResult(
        val career: CareerState,
        val exits: List<PlayerExitRecord>,
        val alreadyProcessed: Boolean,
    )

    /**
     * Probabilidade de anunciar aposentadoria nesta temporada, em
     * milésimos. Curva por idade relativa ao limiar da posição, ajustada
     * por minutos da temporada, lesão em curso, overall e contrato.
     */
    fun retirementProbabilityMilli(
        age: Int,
        position: Position,
        minutesThisSeason: Int,
        injuryDaysRemaining: Int,
        overall: Int,
        contractYearsLeft: Int?,
    ): Int {
        if (age >= HARD_RETIREMENT_AGE) return 1000
        val threshold = if (position == Position.GK) {
            RETIREMENT_AGE_GOALKEEPER
        } else {
            RETIREMENT_AGE_LINE
        }
        val relative = age - threshold
        var milli = when {
            relative <= -3 -> 0
            relative == -2 -> 20
            relative == -1 -> 60
            relative == 0 -> 140
            relative == 1 -> 260
            relative == 2 -> 420
            relative == 3 -> 600
            relative == 4 -> 780
            else -> 920
        }
        if (milli == 0) return 0
        milli += when {
            minutesThisSeason < 300 -> 120
            minutesThisSeason < 900 -> 50
            minutesThisSeason >= 2700 -> -140
            minutesThisSeason >= 1800 -> -80
            else -> 0
        }
        milli += when {
            injuryDaysRemaining >= 90 -> 150
            injuryDaysRemaining >= 30 -> 70
            else -> 0
        }
        milli += when {
            overall >= 80 -> -100
            overall >= 75 -> -40
            overall <= 62 -> 80
            else -> 0
        }
        milli += when {
            contractYearsLeft == null -> 150
            contractYearsLeft <= 0 -> 60
            contractYearsLeft >= 3 -> -80
            else -> 0
        }
        return milli.coerceIn(0, 980)
    }

    /** Prazo de saída do agente livre, em dias sem clube. */
    fun freeAgentExitThresholdDays(overall: Int): Long =
        min(
            FREE_AGENT_EXIT_DAYS + max(0, overall - 65) * 30L,
            FREE_AGENT_EXIT_DAYS * 2,
        )

    /**
     * Registra desde quando cada agente livre está sem clube. Quem assina
     * sai do registro; quem fica livre entra com a data de hoje — tempo
     * anterior ao sistema existir não é inventado (migração começa agora).
     */
    fun trackFreeAgents(career: CareerState, epochDay: Long): CareerState {
        val current = career.retirement.freeAgentSinceEpochDay
        val updated = career.players.values
            .filter { it.clubId == null }
            .associate { it.playerId to (current[it.playerId] ?: epochDay) }
        if (updated == current) return career
        return career.copy(
            retirement = career.retirement.copy(freeAgentSinceEpochDay = updated),
        )
    }

    /**
     * Sorteia os anúncios da temporada para uma coorte de clubes
     * ([cohortClubIds] `null` = mundo inteiro, incluindo agentes livres).
     * Jogador relevante do usuário (jogador-chave/titular ou overall 75+)
     * gera mensagem de evento real e o vestiário reage; os demais
     * anúncios ficam no estado para a tela de elenco mostrar.
     */
    fun announceRetirements(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        playerAges: Map<PlayerId, Int>,
        date: GameDate,
        effectiveSeasonYear: Int,
        cohortKey: String,
        cohortClubIds: Set<ClubId>? = null,
    ): AnnounceResult {
        val key = "$effectiveSeasonYear:$cohortKey"
        if (key in career.retirement.processedAnnouncementKeys) {
            return AnnounceResult(career, emptyList(), alreadyProcessed = true)
        }
        val rng = DeterministicRng.fromSnapshot(career.rng)
        val stream = rng.stream("retirement:announce:$key")
        var result = career
        val announced = mutableListOf<PlayerId>()
        val candidates = result.players.values
            .filter { player ->
                player.playerId !in result.retirement.announcements &&
                    player.squadRole != SquadRole.YOUTH &&
                    (cohortClubIds == null ||
                        player.clubId in cohortClubIds ||
                        (player.clubId == null && cohortKey == COHORT_EUROPE))
            }
            .sortedBy { it.playerId.value }
        for (player in candidates) {
            val base = playerBases[player.playerId] ?: continue
            val age = playerAges[player.playerId] ?: base.age
            val probability = retirementProbabilityMilli(
                age = age,
                position = base.primaryPosition,
                minutesThisSeason = player.stats.minutesPlayed,
                injuryDaysRemaining = player.injury?.daysRemaining ?: 0,
                overall = player.currentOverall,
                contractYearsLeft = player.contract?.let {
                    it.untilSeasonYear - effectiveSeasonYear
                },
            )
            if (probability == 0) continue
            if (!stream.nextChance(probability / 1000.0)) continue
            val announcement = RetirementAnnouncement(
                playerId = player.playerId,
                clubId = player.clubId,
                announcedEpochDay = date.epochDay,
                effectiveSeasonYear = effectiveSeasonYear,
                probabilityMilli = probability,
                reason = announcementReason(age, base.primaryPosition, player),
            )
            result = result.copy(
                retirement = result.retirement.copy(
                    announcements = result.retirement.announcements +
                        (player.playerId to announcement),
                ),
            )
            announced += player.playerId
            result = applyAnnouncementReaction(result, playerBases, announcement, date)
        }
        result = result.copy(
            rng = rng.snapshot(),
            retirement = result.retirement.copy(
                processedAnnouncementKeys =
                    result.retirement.processedAnnouncementKeys + key,
            ),
        )
        return AnnounceResult(result, announced, alreadyProcessed = false)
    }

    /**
     * Efetiva as saídas da virada de temporada de uma coorte: aposentados
     * anunciados para esta temporada (ou anteriores, se a virada foi
     * pulada), idade-limite sem anúncio, agentes livres vencidos e jovens
     * dispensados sem evolução (estes dois só com [includeFreeAgents],
     * para não rodar duas vezes no ano).
     */
    fun executeExits(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        playerAges: Map<PlayerId, Int>,
        date: GameDate,
        seasonYear: Int,
        cohortKey: String,
        cohortClubIds: Set<ClubId>? = null,
        includeFreeAgents: Boolean = true,
    ): ExitResult {
        val key = "$seasonYear:$cohortKey"
        if (key in career.retirement.processedExitKeys) {
            return ExitResult(career, emptyList(), alreadyProcessed = true)
        }
        var result = trackFreeAgents(career, date.epochDay)
        val leaving = mutableListOf<Pair<PlayerId, PlayerExitReason>>()
        for (player in result.players.values.sortedBy { it.playerId.value }) {
            val base = playerBases[player.playerId] ?: continue
            val age = playerAges[player.playerId] ?: base.age
            val announcement = result.retirement.announcements[player.playerId]
            val inCohort = cohortClubIds == null ||
                player.clubId in cohortClubIds ||
                (player.clubId == null && includeFreeAgents)
            if (!inCohort) continue
            val reason = when {
                announcement != null &&
                    announcement.effectiveSeasonYear <= seasonYear ->
                    PlayerExitReason.RETIREMENT

                age >= HARD_RETIREMENT_AGE &&
                    player.squadRole != SquadRole.YOUTH ->
                    PlayerExitReason.RETIREMENT

                player.clubId == null && includeFreeAgents &&
                    isReleasedYouthWithoutProgress(result, player.playerId, date) ->
                    PlayerExitReason.RELEASED_YOUTH_NO_PROGRESS

                player.clubId == null && includeFreeAgents &&
                    freeAgentDays(result, player.playerId, date) >=
                    freeAgentExitThresholdDays(player.currentOverall) ->
                    PlayerExitReason.LONG_TERM_FREE_AGENT

                else -> null
            }
            if (reason != null) leaving += player.playerId to reason
        }
        val exits = mutableListOf<PlayerExitRecord>()
        for ((playerId, reason) in leaving) {
            val player = result.players[playerId] ?: continue
            val base = playerBases[playerId] ?: continue
            val record = PlayerExitRecord(
                playerId = playerId,
                playerName = base.name,
                lastClubId = player.clubId,
                age = playerAges[playerId] ?: base.age,
                overall = player.currentOverall,
                reason = reason,
                exitEpochDay = date.epochDay,
                seasonYear = seasonYear,
                finalSeasonStats = player.stats,
                professionalMinutes =
                    result.development.academy.youth[playerId]
                        ?.professionalMinutes ?: 0,
            )
            result = removePlayerFromWorld(result, playerId, date, reason)
            exits += record
            result = applyExitReaction(result, record, date)
        }
        val retainedExits = (result.retirement.exits + exits)
            .takeLast(RetirementState.MAX_RETAINED_EXITS)
        result = result.copy(
            retirement = result.retirement.copy(
                exits = retainedExits,
                processedExitKeys = result.retirement.processedExitKeys + key,
            ),
        )
        return ExitResult(result, exits, alreadyProcessed = false)
    }

    /**
     * Reposição da CPU na virada: clube abaixo do piso de elenco promove
     * jovem da base (melhor overall, 18+) e contrata agente livre pelo
     * mercado validado (mesma [MarketEngine.openNegotiation] do usuário),
     * até voltar ao piso ou acabarem as opções viáveis. Clube do usuário
     * não é mexido: o anúncio deu o aviso, a reposição é decisão dele.
     */
    fun replenishCpuSquads(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        playerAges: Map<PlayerId, Int>,
        date: GameDate,
        seasonYear: Int,
    ): CareerState {
        var result = career
        for (clubId in result.clubs.keys.sortedBy { it.value }) {
            if (clubId == result.currentClubId) continue
            var guard = 0
            while (squadSize(result, clubId) < MarketEngine.MIN_SQUAD_SIZE &&
                guard < MarketEngine.MIN_SQUAD_SIZE
            ) {
                guard++
                val promoted = promoteBestYouth(result, clubId, playerAges, date)
                if (promoted != null) {
                    result = promoted
                    continue
                }
                val signed = signBestFreeAgent(
                    result, clubId, playerBases, clubBases, playerAges,
                    date, seasonYear,
                )
                if (signed == null) break
                result = signed
            }
        }
        return result
    }

    /** Tamanho do elenco profissional (base sub-20 não conta). */
    fun squadSize(career: CareerState, clubId: ClubId): Int =
        career.players.values.count {
            it.clubId == clubId && it.squadRole != SquadRole.YOUTH
        }

    // ------------------------------------------------------------ internos

    const val COHORT_EUROPE: String = "europe-mls"
    const val COHORT_BRAZIL: String = "brazil"

    private fun announcementReason(
        age: Int,
        position: Position,
        player: com.kaiser.promanager.core.model.PlayerCareerState,
    ): String {
        val parts = mutableListOf("aos $age anos")
        if (position == Position.GK) parts += "carreira longa no gol"
        if (player.stats.minutesPlayed < 300) parts += "poucos minutos na temporada"
        if ((player.injury?.daysRemaining ?: 0) >= 30) {
            parts += "lesão longa em curso"
        }
        if (player.clubId == null) parts += "sem clube"
        return "Anunciou a aposentadoria " + parts.joinToString(", ") +
            "; joga até o fim da temporada."
    }

    private fun isRelevantForUser(
        career: CareerState,
        playerId: PlayerId,
    ): Boolean {
        val player = career.players[playerId] ?: return false
        if (player.clubId == null || player.clubId != career.currentClubId) {
            return false
        }
        return player.squadRole == SquadRole.KEY_PLAYER ||
            player.squadRole == SquadRole.FIRST_TEAM ||
            player.currentOverall >= 75
    }

    /**
     * Reação ao anúncio: despedida mexe com o vestiário (moral do clube e
     * dos companheiros sobe um pouco quando é referência) e jogador
     * relevante do usuário vira mensagem com fonte real.
     */
    private fun applyAnnouncementReaction(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        announcement: RetirementAnnouncement,
        date: GameDate,
    ): CareerState {
        var result = career
        val clubId = announcement.clubId
        if (clubId != null && result.clubs.containsKey(clubId)) {
            val player = result.players[announcement.playerId]
            val isReference = player != null &&
                (player.squadRole == SquadRole.KEY_PLAYER ||
                    player.currentOverall >= 78)
            if (isReference) {
                result = result.copy(
                    clubs = result.clubs.mapValues { (id, club) ->
                        if (id == clubId) {
                            club.copy(morale = min(100, club.morale + 2))
                        } else {
                            club
                        }
                    },
                    players = result.players.mapValues { (_, teammate) ->
                        if (teammate.clubId == clubId &&
                            teammate.playerId != announcement.playerId
                        ) {
                            teammate.copy(morale = min(100, teammate.morale + 1))
                        } else {
                            teammate
                        }
                    },
                )
            }
        }
        if (isRelevantForUser(result, announcement.playerId)) {
            val base = playerBases[announcement.playerId]
            val generated = MessageEngine.generate(
                result.management.inbox,
                listOf(
                    MessageEngine.InboxSourceEvent(
                        sourceKey = "retirement:announce:" +
                            "${announcement.playerId.value}:" +
                            announcement.effectiveSeasonYear,
                        sourceKind = MessageSourceKind.MARKET,
                        epochDay = date.epochDay,
                        clubId = announcement.clubId,
                        playerId = announcement.playerId,
                        playerName = base?.name ?: "",
                        sourceDetail = announcement.reason +
                            " Planeje a reposição: ele sai na virada da temporada.",
                        priority = MessagePriority.HIGH,
                    ),
                ),
            )
            result = result.copy(
                management = result.management.copy(inbox = generated.inbox),
            )
        }
        return result
    }

    /** Despedida efetivada de jogador relevante do usuário vira mensagem. */
    private fun applyExitReaction(
        career: CareerState,
        record: PlayerExitRecord,
        date: GameDate,
    ): CareerState {
        if (record.reason != PlayerExitReason.RETIREMENT) return career
        if (record.lastClubId == null ||
            record.lastClubId != career.currentClubId ||
            record.overall < 75
        ) {
            return career
        }
        val generated = MessageEngine.generate(
            career.management.inbox,
            listOf(
                MessageEngine.InboxSourceEvent(
                    sourceKey = "retirement:exit:${record.playerId.value}:" +
                        record.seasonYear,
                    sourceKind = MessageSourceKind.MARKET,
                    epochDay = date.epochDay,
                    clubId = record.lastClubId,
                    playerId = record.playerId,
                    playerName = record.playerName,
                    sourceDetail = "${record.playerName} encerrou a carreira " +
                        "aos ${record.age} anos, com overall ${record.overall}. " +
                        "Última temporada: ${record.finalSeasonStats.appearances} " +
                        "jogos, ${record.finalSeasonStats.goals} gols e " +
                        "${record.finalSeasonStats.assists} assistências.",
                    priority = MessagePriority.NORMAL,
                ),
            ),
        )
        return career.copy(
            management = career.management.copy(inbox = generated.inbox),
        )
    }

    private fun freeAgentDays(
        career: CareerState,
        playerId: PlayerId,
        date: GameDate,
    ): Long {
        val since = career.retirement.freeAgentSinceEpochDay[playerId]
            ?: return 0L
        return max(0L, date.epochDay - since)
    }

    private fun isReleasedYouthWithoutProgress(
        career: CareerState,
        playerId: PlayerId,
        date: GameDate,
    ): Boolean {
        val youth = career.development.academy.youth[playerId] ?: return false
        val player = career.players[playerId] ?: return false
        return youth.status == YouthStatus.RELEASED &&
            youth.professionalMinutes < 450 &&
            player.currentOverall <= 68 &&
            freeAgentDays(career, playerId, date) >= RELEASED_YOUTH_EXIT_DAYS
    }

    /**
     * Remove o jogador de tudo que é vivo, preservando arquivo: elenco,
     * base gerada, táticas, último XI, treino, minutos recentes,
     * conhecimento/lista/relatórios de olheiro, alvos de missão e
     * negociações ativas (canceladas com reserva liberada). Registro da
     * base (jovem) e histórico de mercado ficam como história.
     */
    private fun removePlayerFromWorld(
        career: CareerState,
        playerId: PlayerId,
        date: GameDate,
        reason: PlayerExitReason,
    ): CareerState {
        var result = MarketEngine.cancelForPlayerExit(
            career, date, playerId,
            "jogador saiu do mundo (${reason.labelPt})",
        )
        val development = result.development
        val scouting = development.scouting
        result = result.copy(
            players = result.players - playerId,
            generatedPlayers = result.generatedPlayers - playerId,
            clubs = result.clubs.mapValues { (_, club) ->
                club.copy(
                    lastStartingXi = club.lastStartingXi.filter { it != playerId },
                )
            },
            tactics = result.tactics.mapValues { (_, tactics) ->
                val starters = tactics.starters.filter { it.playerId != playerId }
                tactics.copy(
                    starters = starters,
                    bench = tactics.bench.filter { it != playerId },
                    captainId = tactics.captainId?.takeIf { it != playerId },
                    setPieceTakers = tactics.setPieceTakers
                        .filterValues { it != playerId },
                    // XI desfalcado volta para o auxiliar remontar.
                    assistantManaged = tactics.assistantManaged ||
                        starters.size != tactics.starters.size,
                )
            },
            development = development.copy(
                trainingPlans = development.trainingPlans.mapValues { (_, plan) ->
                    plan.copy(
                        individualFocuses = plan.individualFocuses
                            .filter { it.playerId != playerId },
                    )
                },
                currentWeekMinutes = development.currentWeekMinutes - playerId,
                recentWeekMinutes = development.recentWeekMinutes
                    .map { it - playerId },
                academy = development.academy.copy(
                    youth = development.academy.youth.mapValues { (id, youth) ->
                        if (id == playerId &&
                            youth.status != YouthStatus.RELEASED
                        ) {
                            youth.copy(status = YouthStatus.RELEASED)
                        } else {
                            youth
                        }
                    },
                ),
                scouting = scouting.copy(
                    knowledge = scouting.knowledge
                        .filterValues { it.playerId != playerId },
                    shortlist = scouting.shortlist
                        .filterValues { it.playerId != playerId },
                    reports = scouting.reports.filter { it.playerId != playerId },
                    missions = scouting.missions.mapValues { (_, mission) ->
                        mission.copy(
                            targetPlayerIds = mission.targetPlayerIds
                                .filter { it != playerId },
                        )
                    },
                ),
            ),
            retirement = result.retirement.copy(
                announcements = result.retirement.announcements - playerId,
                freeAgentSinceEpochDay =
                    result.retirement.freeAgentSinceEpochDay - playerId,
            ),
        )
        return result
    }

    private fun promoteBestYouth(
        career: CareerState,
        clubId: ClubId,
        playerAges: Map<PlayerId, Int>,
        date: GameDate,
    ): CareerState? {
        val candidate = career.development.academy.youth.values
            .filter { youth ->
                youth.academyClubId == clubId &&
                    youth.status == YouthStatus.ACADEMY &&
                    (playerAges[youth.playerId] ?: 0) >= 18 &&
                    career.players[youth.playerId]?.clubId == clubId
            }
            .maxByOrNull {
                career.players[it.playerId]?.currentOverall ?: 0
            } ?: return null
        return when (
            val outcome = AcademyEngine.promote(
                career, candidate.playerId, date.epochDay,
            )
        ) {
            is AcademyEngine.AcademyResult.Success -> outcome.career
            is AcademyEngine.AcademyResult.Failure -> null
        }
    }

    private fun signBestFreeAgent(
        career: CareerState,
        clubId: ClubId,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        playerAges: Map<PlayerId, Int>,
        date: GameDate,
        seasonYear: Int,
    ): CareerState? {
        val margin = FinanceEngine.wageMarginWeeklyEur(career, clubId)
        if (margin <= 0L) return null
        val candidates = career.players.values
            .filter { player ->
                player.clubId == null &&
                    player.squadRole != SquadRole.YOUTH &&
                    player.playerId !in career.retirement.announcements &&
                    (playerAges[player.playerId] ?: 99) <= 34
            }
            .sortedWith(
                compareByDescending<com.kaiser.promanager.core.model.PlayerCareerState> {
                    it.currentOverall
                }.thenBy { it.playerId.value },
            )
        for (candidate in candidates) {
            val base = playerBases[candidate.playerId] ?: continue
            val wage = min(base.weeklyWageEur, margin)
            if (wage <= 0L) continue
            val outcome = MarketEngine.openNegotiation(
                career = career,
                date = date,
                seasonYear = seasonYear,
                kind = NegotiationKind.FREE_AGENT,
                playerId = candidate.playerId,
                buyerClubId = clubId,
                terms = NegotiationTerms(
                    weeklyWageEur = wage,
                    contractYears = 2,
                ),
                playerBases = playerBases,
                clubBases = clubBases,
            )
            if (outcome is MarketEngine.MarketResult.Success &&
                outcome.career.players[candidate.playerId]?.clubId == clubId
            ) {
                return outcome.career
            }
        }
        return null
    }
}
