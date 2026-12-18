package com.kaiser.promanager.core.manager

import com.kaiser.promanager.core.model.ClubEmploymentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ClubTenure
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.CpuManager
import com.kaiser.promanager.core.model.InterviewAnswerOption
import com.kaiser.promanager.core.model.InterviewQuestion
import com.kaiser.promanager.core.model.InterviewTemplate
import com.kaiser.promanager.core.model.JobObjective
import com.kaiser.promanager.core.model.JobOffer
import com.kaiser.promanager.core.model.JobOfferStatus
import com.kaiser.promanager.core.model.ManagerAward
import com.kaiser.promanager.core.model.ManagerCareerEffect
import com.kaiser.promanager.core.model.ManagerCareerHistory
import com.kaiser.promanager.core.model.ManagerEffectKind
import com.kaiser.promanager.core.model.ManagerMarketState
import com.kaiser.promanager.core.model.ManagerRecordEntry
import com.kaiser.promanager.core.model.ManagerSeasonRecord
import com.kaiser.promanager.core.model.TenureEndReason
import kotlin.math.abs

/**
 * Histórico de carreira, propostas de emprego, demissão e mercado de
 * treinadores da CPU.
 *
 * Contrato com o coordenador (integração com `CareerState`/save/progressão
 * é dele):
 * - alimente [recordMatch]/[recordSeason] com eventos estruturados do
 *   mundo; ambos são idempotentes por chave e reputação só anda uma vez
 *   por temporada registrada;
 * - ao avançar o dia chame [processManagerMarketDay] (expira propostas,
 *   gera propostas ao usuário, preenche vagas da CPU) e
 *   [processBoardReviews] com a confiança/posição reais de cada clube —
 *   demissão nasce desses dados, nunca de sorteio solto;
 * - proposta aceita/recusada é comando validado ([respondToOffer]) com
 *   erro tipado e sem mutar em erro; os efeitos devolvidos são para o
 *   coordenador aplicar em `CareerState.currentClubId`, confiança inicial
 *   (50 + delta da entrevista, limitado a 0..100) e orçamentos;
 * - demissão não é beco sem saída: o usuário fica desempregado, propostas
 *   continuam chegando (a faixa de clubes se alarga com o tempo de
 *   desemprego até incluir clube menor) e aceitar clube menor não pune
 *   reputação de quem estava sem clube;
 * - vaga da CPU tem prazo: clube com proposta pendente ao usuário está
 *   reservado, os demais são preenchidos por treinador desempregado do
 *   pool pelos mesmos critérios de reputação/necessidade e, passado o
 *   prazo de garantia sem candidato, por interino determinístico — nenhum
 *   clube fica vago para sempre e nenhum treinador ocupa dois clubes
 *   (invariante do estado, cobrada em toda construção).
 *
 * Determinístico por seed explícita (hash SplitMix64 próprio, sem
 * `kotlin.random`): mesma seed + mesmo estado + mesmo dia = mesmas
 * propostas e contratações. Datas em epochDay, dinheiro em euros `Long`.
 */
object ManagerCareerEngine {

    /** Dias mínimos de vaga antes de a CPU contratar (janela de busca). */
    const val CPU_MIN_VACANCY_DAYS: Long = 5L

    /** A partir daqui a vaga é preenchida de qualquer jeito (interino). */
    const val CPU_VACANCY_GUARANTEE_DAYS: Long = 35L

    /** Dias sem nova proposta de um clube que o usuário recusou/deixou vencer. */
    const val OFFER_COOLDOWN_DAYS: Long = 30L

    /**
     * Intervalo mínimo entre propostas a treinador empregado, de qualquer
     * clube. Sem ele, proposta vencida em 7 dias era substituída no dia
     * seguinte por outro clube (cooldown era só por clube): a remedição
     * do harness contou 13 propostas/temporada ao usuário empregado,
     * acima do teto de 12 do portão. Com 45 dias, o teto teórico cai
     * para ~8/temporada. Desempregado não tem intervalo: porta aberta
     * continua sendo a regra para quem está sem clube.
     */
    const val EMPLOYED_OFFER_INTERVAL_DAYS: Long = 45L

    // ------------------------------------------------------------ histórico

    /** Partida do treinador, para agregado e recordes. Idempotente por [key]. */
    data class ManagerMatchEvent(
        /** Chave única da partida no mundo (ex.: ID do jogo agendado). */
        val key: String,
        val epochDay: Long,
        val clubId: ClubId,
        val clubName: String = "",
        val competitionId: CompetitionId? = null,
        val goalsFor: Int,
        val goalsAgainst: Int,
        val opponentClubName: String = "",
    ) {
        init {
            require(key.isNotBlank()) { "ManagerMatchEvent.key vazia" }
            require(goalsFor >= 0 && goalsAgainst >= 0) {
                "ManagerMatchEvent com placar negativo (key=$key)"
            }
        }
    }

    data class RecordMatchResult(
        val history: ManagerCareerHistory,
        /** `false` = partida já registrada, nada mudou. */
        val applied: Boolean,
        /** Chaves de recorde criadas/superadas nesta partida. */
        val recordsUpdated: List<String> = emptyList(),
    )

    /**
     * Fim de temporada do treinador. [expectedPosition] é a expectativa da
     * diretoria (objetivo) e [clubReputation] a reputação do clube: são os
     * dados contra os quais a reputação evolui, fornecidos pelo mundo.
     *
     * [countStatsInTotals]: `true` só quando o coordenador **não** alimentou
     * partida a partida naquela temporada; com partidas alimentadas, o
     * resumo entra como posição/título e os números não contam duas vezes.
     */
    data class ManagerSeasonOutcome(
        val record: ManagerSeasonRecord,
        val expectedPosition: Int? = null,
        val clubReputation: Int? = null,
        val countStatsInTotals: Boolean = false,
    ) {
        init {
            if (expectedPosition != null) {
                require(expectedPosition >= 1) {
                    "ManagerSeasonOutcome.expectedPosition inválida: $expectedPosition"
                }
            }
            if (clubReputation != null) {
                require(clubReputation in 1..100) {
                    "ManagerSeasonOutcome.clubReputation fora de 1..100: $clubReputation"
                }
            }
        }
    }

    data class RecordSeasonResult(
        val history: ManagerCareerHistory,
        /** `false` = temporada já registrada, nada mudou (nem reputação). */
        val applied: Boolean,
        /** Delta de reputação efetivamente aplicado (após limites 1..100). */
        val reputationDelta: Int = 0,
    )

    fun recordMatch(
        history: ManagerCareerHistory,
        event: ManagerMatchEvent,
    ): RecordMatchResult {
        if (event.key in history.processedMatchKeys) {
            return RecordMatchResult(history = history, applied = false)
        }
        val margin = event.goalsFor - event.goalsAgainst
        var records = history.records
        val updated = mutableListOf<String>()
        if (margin > 0) {
            val detail = scoreDetail(event)
            val (next, changed) = upsertRecord(
                records,
                ManagerRecordEntry(
                    key = RECORD_BIGGEST_WIN_MARGIN,
                    label = "Maior goleada a favor",
                    value = margin.toLong(),
                    epochDay = event.epochDay,
                    clubId = event.clubId,
                    detail = detail,
                ),
            )
            records = next
            if (changed) updated.add(RECORD_BIGGEST_WIN_MARGIN)
        }
        val (nextGoals, goalsChanged) = upsertRecord(
            records,
            ManagerRecordEntry(
                key = RECORD_MOST_GOALS_IN_MATCH,
                label = "Mais gols marcados num jogo",
                value = event.goalsFor.toLong(),
                epochDay = event.epochDay,
                clubId = event.clubId,
                detail = scoreDetail(event),
            ),
        )
        records = nextGoals
        if (goalsChanged) updated.add(RECORD_MOST_GOALS_IN_MATCH)
        return RecordMatchResult(
            history = history.copy(
                records = records,
                processedMatchKeys = history.processedMatchKeys + event.key,
                totalMatches = history.totalMatches + 1,
                totalWins = history.totalWins + if (margin > 0) 1 else 0,
                totalDraws = history.totalDraws + if (margin == 0) 1 else 0,
                totalLosses = history.totalLosses + if (margin < 0) 1 else 0,
                totalGoalsFor = history.totalGoalsFor + event.goalsFor,
                totalGoalsAgainst = history.totalGoalsAgainst + event.goalsAgainst,
            ),
            applied = true,
            recordsUpdated = updated,
        )
    }

    private fun scoreDetail(event: ManagerMatchEvent): String {
        val club = event.clubName.ifBlank { "clube ${event.clubId.value}" }
        val opponent = event.opponentClubName.ifBlank { "adversário" }
        return "$club ${event.goalsFor} x ${event.goalsAgainst} $opponent"
    }

    /** Recorde só é substituído por valor maior; empate mantém o primeiro. */
    private fun upsertRecord(
        records: List<ManagerRecordEntry>,
        entry: ManagerRecordEntry,
    ): Pair<List<ManagerRecordEntry>, Boolean> {
        val existing = records.firstOrNull { it.key == entry.key }
        return when {
            existing == null -> (records + entry) to true
            entry.value > existing.value ->
                records.map { if (it.key == entry.key) entry else it } to true
            else -> records to false
        }
    }

    /** Registra/atualiza recorde vindo do mundo (ex.: sequência, público). */
    fun recordRecord(
        history: ManagerCareerHistory,
        entry: ManagerRecordEntry,
    ): RecordMatchResult {
        val (records, changed) = upsertRecord(history.records, entry)
        return RecordMatchResult(
            history = if (changed) history.copy(records = records) else history,
            applied = changed,
            recordsUpdated = if (changed) listOf(entry.key) else emptyList(),
        )
    }

    /** Prêmio do treinador, idempotente por chave. */
    fun recordAward(
        history: ManagerCareerHistory,
        award: ManagerAward,
    ): RecordMatchResult {
        if (history.awards.any { it.key == award.key }) {
            return RecordMatchResult(history = history, applied = false)
        }
        return RecordMatchResult(
            history = history.copy(awards = history.awards + award),
            applied = true,
        )
    }

    fun recordSeason(
        history: ManagerCareerHistory,
        outcome: ManagerSeasonOutcome,
    ): RecordSeasonResult {
        val record = outcome.record
        if (history.seasons.any { it.key == record.key }) {
            return RecordSeasonResult(history = history, applied = false)
        }
        val rawDelta = reputationDeltaForSeason(outcome)
        val newReputation = (history.reputation + rawDelta).coerceIn(1, 100)
        val countStats = outcome.countStatsInTotals
        return RecordSeasonResult(
            history = history.copy(
                reputation = newReputation,
                seasons = history.seasons + record,
                countedSeasonKeys = if (countStats) {
                    history.countedSeasonKeys + record.key
                } else {
                    history.countedSeasonKeys
                },
                totalMatches = history.totalMatches + if (countStats) record.matches else 0,
                totalWins = history.totalWins + if (countStats) record.wins else 0,
                totalDraws = history.totalDraws + if (countStats) record.draws else 0,
                totalLosses = history.totalLosses + if (countStats) record.losses else 0,
                totalGoalsFor = history.totalGoalsFor + if (countStats) record.goalsFor else 0,
                totalGoalsAgainst = history.totalGoalsAgainst +
                    if (countStats) record.goalsAgainst else 0,
            ),
            applied = true,
            reputationDelta = newReputation - history.reputation,
        )
    }

    /**
     * Evolução de reputação por temporada, antes dos limites 1..100:
     * título, acesso e playoff sobem; rebaixamento cai; posição contra a
     * expectativa da diretoria pesa metade da diferença (limitada); sem
     * expectativa, quartil da tabela aproxima; aproveitamento extremo
     * ajusta. Total limitado a -10..+12 por temporada.
     */
    fun reputationDeltaForSeason(outcome: ManagerSeasonOutcome): Int {
        val record = outcome.record
        var delta = 0
        if (record.champion) delta += 6
        if (record.playoffWinner && !record.champion) delta += 3
        if (record.promoted) delta += 5
        if (record.relegated) delta -= 6
        val position = record.finalPosition
        val expected = outcome.expectedPosition
        if (position != null && expected != null) {
            delta += ((expected - position) / 2).coerceIn(-5, 5)
        } else if (position != null && record.clubCount != null && record.clubCount >= 4) {
            val quarter = record.clubCount / 4
            if (position <= quarter) delta += 2
            if (position > record.clubCount - quarter) delta -= 2
        }
        if (record.matches >= 10) {
            val pointsMilli = record.points * 1000 / (record.matches * 3)
            if (pointsMilli >= 650) delta += 2
            if (pointsMilli <= 250) delta -= 2
        }
        return delta.coerceIn(-10, 12)
    }

    // ------------------------------------------------------------ passagens

    sealed class TenureError {
        data class AlreadyAtClub(val clubId: ClubId) : TenureError()
        data class EmployedElsewhere(val clubId: ClubId) : TenureError()
        object NotEmployed : TenureError()
        data class InvalidDate(val epochDay: Long) : TenureError()
    }

    sealed class TenureResult {
        data class Success(
            val history: ManagerCareerHistory,
            val applied: Boolean,
        ) : TenureResult()

        data class Failure(val error: TenureError) : TenureResult()
    }

    /** Começa passagem (criação de carreira/contratação fora do mercado). */
    fun startTenure(
        history: ManagerCareerHistory,
        clubId: ClubId,
        clubName: String,
        epochDay: Long,
    ): TenureResult {
        val ongoing = history.tenures.firstOrNull { it.isOngoing }
        if (ongoing != null) {
            return if (ongoing.clubId == clubId) {
                TenureResult.Success(history = history, applied = false)
            } else {
                TenureResult.Failure(TenureError.EmployedElsewhere(ongoing.clubId))
            }
        }
        val lastEnd = history.tenures.mapNotNull { it.endedEpochDay }.maxOrNull()
        if (lastEnd != null && epochDay < lastEnd) {
            return TenureResult.Failure(TenureError.InvalidDate(epochDay))
        }
        return TenureResult.Success(
            history = history.copy(
                tenures = history.tenures + ClubTenure(
                    clubId = clubId,
                    clubName = clubName,
                    startedEpochDay = epochDay,
                ),
            ),
            applied = true,
        )
    }

    fun endTenure(
        history: ManagerCareerHistory,
        epochDay: Long,
        reason: TenureEndReason,
    ): TenureResult {
        require(reason != TenureEndReason.ONGOING) { "endTenure com motivo ONGOING" }
        val ongoing = history.tenures.firstOrNull { it.isOngoing }
            ?: return TenureResult.Failure(TenureError.NotEmployed)
        if (epochDay < ongoing.startedEpochDay) {
            return TenureResult.Failure(TenureError.InvalidDate(epochDay))
        }
        return TenureResult.Success(
            history = history.copy(tenures = closeOngoingTenure(history, epochDay, reason)),
            applied = true,
        )
    }

    private fun closeOngoingTenure(
        history: ManagerCareerHistory,
        epochDay: Long,
        reason: TenureEndReason,
    ): List<ClubTenure> = history.tenures.map { tenure ->
        if (tenure.isOngoing) {
            tenure.copy(
                endedEpochDay = maxOf(epochDay, tenure.startedEpochDay),
                endReason = reason,
            )
        } else {
            tenure
        }
    }

    // ------------------------------------------------------------- propostas

    data class GenerateOffersResult(
        val market: ManagerMarketState,
        val offersAdded: List<JobOffer>,
    )

    /**
     * Gera propostas de clubes vagos ao usuário, por reputação dele,
     * desempenho recente (última temporada registrada) e necessidade do
     * clube (tempo de vaga). Determinístico por [seed].
     *
     * Elegibilidade: clube até 25 pontos acima da reputação do treinador e
     * até 45 abaixo; desempregado há mais de 30/90 dias alarga a faixa para
     * baixo (65/sem limite) e, se mesmo assim nada couber, o clube vago
     * mais próximo em reputação faz proposta — desemprego prolongado
     * sempre tem porta, nem que seja clube menor. Empregado só recebe
     * proposta de clube claramente maior (passo acima), no máximo uma
     * pendente por vez além das já existentes até [maxPendingOffers].
     * Clube recusado/deixado vencer fica em cooldown de
     * [OFFER_COOLDOWN_DAYS] dias.
     */
    fun generateUserOffers(
        market: ManagerMarketState,
        history: ManagerCareerHistory,
        currentEpochDay: Long,
        seed: Long,
        maxPendingOffers: Int = 3,
    ): GenerateOffersResult {
        require(maxPendingOffers >= 1) { "maxPendingOffers deve ser >= 1" }
        val pending = market.pendingOffers
        val slots = maxPendingOffers - pending.size
        if (slots <= 0) return GenerateOffersResult(market, emptyList())
        val pendingClubIds = pending.map { it.clubId }.toSet()
        val cooldownClubIds = market.userOffers
            .filter {
                (it.status == JobOfferStatus.DECLINED ||
                    it.status == JobOfferStatus.EXPIRED) &&
                    it.decidedEpochDay != null &&
                    currentEpochDay - it.decidedEpochDay < OFFER_COOLDOWN_DAYS
            }
            .map { it.clubId }
            .toSet()
        val unemployedDays = market.userUnemployedSinceEpochDay
            ?.let { maxOf(0L, currentEpochDay - it) }
        if (unemployedDays == null) {
            val lastOfferDay = market.userOffers.maxOfOrNull { it.offeredEpochDay }
            if (lastOfferDay != null &&
                currentEpochDay - lastOfferDay < EMPLOYED_OFFER_INTERVAL_DAYS
            ) {
                return GenerateOffersResult(market, emptyList())
            }
        }
        val userClubReputation = market.userClubId
            ?.let { market.club(it)?.clubReputation }
        val candidates = market.vacantClubs.filter {
            it.clubId !in pendingClubIds && it.clubId !in cooldownClubIds
        }
        if (candidates.isEmpty()) return GenerateOffersResult(market, emptyList())

        val lowerBound = when {
            unemployedDays == null -> history.reputation - 45
            unemployedDays > 90L -> 1
            unemployedDays > 30L -> history.reputation - 65
            else -> history.reputation - 45
        }
        val upperBound = history.reputation + 25
        var eligible = candidates.filter { club ->
            club.clubReputation in lowerBound..upperBound &&
                (userClubReputation == null ||
                    club.clubReputation >= userClubReputation + 6)
        }
        if (eligible.isEmpty() && unemployedDays != null) {
            // Sem beco sem saída: o clube vago mais próximo em reputação
            // (tipicamente um menor) faz a proposta.
            eligible = listOf(
                candidates.minWith(
                    compareBy<ClubEmploymentState> {
                        abs(it.clubReputation - history.reputation)
                    }.thenBy { it.clubId.value },
                ),
            )
        }
        if (eligible.isEmpty()) return GenerateOffersResult(market, emptyList())

        val recentFormBonus = recentPerformanceBonus(history)
        val targetReputation = history.reputation + if (unemployedDays == null) 8 else 0
        val ranked = eligible.sortedWith(
            compareByDescending<ClubEmploymentState> { club ->
                offerScore(club, targetReputation, currentEpochDay, seed) + recentFormBonus
            }.thenBy { it.clubId.value },
        )
        val limit = if (unemployedDays == null) minOf(slots, 1) else slots
        val added = ranked.take(limit).mapIndexed { index, club ->
            buildOffer(
                club = club,
                history = history,
                currentEpochDay = currentEpochDay,
                unemployed = unemployedDays != null,
                sequence = market.userOffers.size + index,
            )
        }
        return GenerateOffersResult(
            market = market.copy(userOffers = market.userOffers + added),
            offersAdded = added,
        )
    }

    /** Bônus de desempenho recente: título/acesso na última temporada atrai clube. */
    private fun recentPerformanceBonus(history: ManagerCareerHistory): Int {
        val last = history.seasons.maxByOrNull { it.seasonYear } ?: return 0
        var bonus = 0
        if (last.champion) bonus += 6
        if (last.promoted) bonus += 4
        if (last.relegated) bonus -= 4
        return bonus
    }

    private fun offerScore(
        club: ClubEmploymentState,
        targetReputation: Int,
        currentEpochDay: Long,
        seed: Long,
    ): Int {
        val fit = 100 - abs(club.clubReputation - targetReputation)
        val vacancyDays = club.vacancySinceEpochDay
            ?.let { maxOf(0L, currentEpochDay - it) } ?: 0L
        val urgency = minOf(20L, vacancyDays).toInt()
        return fit + urgency + jitter(seed, club.clubId.value, currentEpochDay)
    }

    private fun buildOffer(
        club: ClubEmploymentState,
        history: ManagerCareerHistory,
        currentEpochDay: Long,
        unemployed: Boolean,
        sequence: Int,
    ): JobOffer {
        val objective = objectiveFor(club)
        val reputationGap = club.clubReputation - history.reputation
        val contractYears = when {
            reputationGap >= 10 -> 3
            reputationGap <= -20 -> 2
            else -> 2
        }
        return JobOffer(
            id = "offer:${club.clubId.value}:$currentEpochDay:$sequence",
            clubId = club.clubId,
            clubName = club.clubName,
            offeredEpochDay = currentEpochDay,
            expiresEpochDay = currentEpochDay + if (unemployed) 10L else 7L,
            weeklySalaryEur = weeklySalaryFor(club),
            contractYears = contractYears,
            objective = objective,
            objectiveSummary = objectiveSummary(club, objective),
            clubReputation = club.clubReputation,
        )
    }

    /** Salário semanal derivado de reputação/divisão, arredondado a €500. */
    fun weeklySalaryFor(club: ClubEmploymentState): Long {
        val base = club.clubReputation.toLong() * club.clubReputation.toLong() * 12L
        val tierAdjusted = when (club.leagueTier) {
            1 -> base
            2 -> base * 55L / 100L
            else -> base * 35L / 100L
        }
        return maxOf(500L, (tierAdjusted + 250L) / 500L * 500L)
    }

    fun objectiveFor(club: ClubEmploymentState): JobObjective = when {
        club.leagueTier >= 2 && club.clubReputation >= 60 -> JobObjective.PROMOTION
        club.leagueTier >= 2 && club.clubReputation >= 45 -> JobObjective.PLAYOFFS
        club.leagueTier >= 2 -> JobObjective.AVOID_RELEGATION
        club.clubReputation >= 85 -> JobObjective.TITLE
        club.clubReputation >= 65 -> JobObjective.TOP_HALF
        club.clubReputation >= 50 -> JobObjective.MID_TABLE
        else -> JobObjective.AVOID_RELEGATION
    }

    private fun objectiveSummary(club: ClubEmploymentState, objective: JobObjective): String {
        val goal = when (objective) {
            JobObjective.AVOID_RELEGATION -> "manter o clube na divisão"
            JobObjective.MID_TABLE -> "terminar no meio da tabela"
            JobObjective.TOP_HALF -> "terminar na metade de cima da tabela"
            JobObjective.PLAYOFFS -> "chegar aos playoffs"
            JobObjective.PROMOTION -> "subir de divisão"
            JobObjective.TITLE -> "brigar pelo título"
        }
        return "A diretoria do ${club.clubName} espera $goal."
    }

    data class OfferExpirationResult(
        val market: ManagerMarketState,
        val expiredOffers: List<JobOffer>,
    )

    /** Vence propostas pendentes; idempotente e libera o clube para a CPU. */
    fun processOfferExpirations(
        market: ManagerMarketState,
        currentEpochDay: Long,
    ): OfferExpirationResult {
        val expired = mutableListOf<JobOffer>()
        val offers = market.userOffers.map { offer ->
            if (offer.isPending && currentEpochDay > offer.expiresEpochDay) {
                val updated = offer.copy(
                    status = JobOfferStatus.EXPIRED,
                    decidedEpochDay = currentEpochDay,
                )
                expired.add(updated)
                updated
            } else {
                offer
            }
        }
        return OfferExpirationResult(
            market = if (expired.isEmpty()) market else market.copy(userOffers = offers),
            expiredOffers = expired,
        )
    }

    // ------------------------------------------------------------- entrevista

    /**
     * Entrevista padrão de contratação, reutilizável na criação de carreira
     * e na troca de clube. Ambição alinhada ao objetivo e plano para a base
     * rendem confiança/orçamento; promessa vazia cobra.
     */
    fun defaultInterview(clubName: String, objective: JobObjective): InterviewTemplate {
        val objectiveLabel = when (objective) {
            JobObjective.AVOID_RELEGATION -> "manter o clube na divisão"
            JobObjective.MID_TABLE -> "estabilizar o clube no meio da tabela"
            JobObjective.TOP_HALF -> "levar o clube à metade de cima"
            JobObjective.PLAYOFFS -> "chegar aos playoffs"
            JobObjective.PROMOTION -> "subir de divisão"
            JobObjective.TITLE -> "brigar pelo título"
        }
        return InterviewTemplate(
            id = "contratacao-padrao",
            questions = listOf(
                InterviewQuestion(
                    id = "ambicao",
                    prompt = "O objetivo do $clubName é $objectiveLabel. Como você encara?",
                    options = listOf(
                        InterviewAnswerOption(
                            id = "alinhado",
                            label = "É o objetivo certo e tenho um plano para ele",
                            boardConfidenceDelta = 6,
                        ),
                        InterviewAnswerOption(
                            id = "cauteloso",
                            label = "É possível, mas depende muito do elenco",
                            boardConfidenceDelta = 1,
                        ),
                        InterviewAnswerOption(
                            id = "promessa-vazia",
                            label = "Garanto resultado acima disso, sem dúvida",
                            boardConfidenceDelta = -5,
                        ),
                    ),
                ),
                InterviewQuestion(
                    id = "base",
                    prompt = "Qual o papel da categoria de base no seu trabalho?",
                    options = listOf(
                        InterviewAnswerOption(
                            id = "formar",
                            label = "Formar e aproveitar jovens do clube",
                            boardConfidenceDelta = 4,
                            transferBudgetDeltaPercent = 5,
                        ),
                        InterviewAnswerOption(
                            id = "equilibrio",
                            label = "Equilíbrio entre base e contratações",
                            boardConfidenceDelta = 2,
                        ),
                        InterviewAnswerOption(
                            id = "so-contratacao",
                            label = "Prefiro elenco pronto, base é secundária",
                            boardConfidenceDelta = -3,
                            transferBudgetDeltaPercent = -10,
                        ),
                    ),
                ),
                InterviewQuestion(
                    id = "estilo",
                    prompt = "Como o time vai jogar sob o seu comando?",
                    options = listOf(
                        InterviewAnswerOption(
                            id = "identidade-clara",
                            label = "Identidade clara, adaptada ao elenco",
                            boardConfidenceDelta = 4,
                        ),
                        InterviewAnswerOption(
                            id = "pragmatico",
                            label = "O que funcionar para vencer o próximo jogo",
                            boardConfidenceDelta = 0,
                        ),
                        InterviewAnswerOption(
                            id = "impor-sistema",
                            label = "Meu sistema acima de tudo, custe o que custar",
                            boardConfidenceDelta = -4,
                        ),
                    ),
                ),
                InterviewQuestion(
                    id = "orcamento",
                    prompt = "O que você precisa de orçamento para começar?",
                    options = listOf(
                        InterviewAnswerOption(
                            id = "trabalhar-com-o-que-tem",
                            label = "Trabalho com o que o clube pode oferecer",
                            boardConfidenceDelta = 5,
                            wageBudgetDeltaPercent = 5,
                        ),
                        InterviewAnswerOption(
                            id = "reforcos-pontuais",
                            label = "Reforços pontuais nas posições carentes",
                            boardConfidenceDelta = 1,
                            transferBudgetDeltaPercent = 10,
                        ),
                        InterviewAnswerOption(
                            id = "reformulacao-total",
                            label = "Reformulação total do elenco já nesta janela",
                            boardConfidenceDelta = -6,
                            transferBudgetDeltaPercent = -15,
                            wageBudgetDeltaPercent = -10,
                        ),
                    ),
                ),
            ),
        )
    }

    sealed class InterviewError {
        data class MissingAnswer(val questionId: String) : InterviewError()
        data class UnknownQuestion(val questionId: String) : InterviewError()
        data class UnknownOption(val questionId: String, val optionId: String) :
            InterviewError()
    }

    data class InterviewOutcome(
        /** Soma limitada a -30..30; confiança inicial = 50 + isto (0..100). */
        val boardConfidenceDelta: Int,
        val transferBudgetDeltaPercent: Int,
        val wageBudgetDeltaPercent: Int,
        /** Efeitos estruturados para o coordenador aplicar no novo clube. */
        val effects: List<ManagerCareerEffect>,
    )

    sealed class InterviewResult {
        data class Success(val outcome: InterviewOutcome) : InterviewResult()
        data class Failure(val error: InterviewError) : InterviewResult()
    }

    /**
     * Pontua respostas da entrevista. Toda pergunta precisa de resposta
     * válida; resposta a pergunta inexistente é erro, não é ignorada.
     */
    fun evaluateInterview(
        template: InterviewTemplate,
        answers: Map<String, String>,
        clubId: ClubId? = null,
        offerId: String? = null,
    ): InterviewResult {
        for (questionId in answers.keys) {
            if (template.questions.none { it.id == questionId }) {
                return InterviewResult.Failure(InterviewError.UnknownQuestion(questionId))
            }
        }
        var confidence = 0
        var transfer = 0
        var wage = 0
        for (question in template.questions) {
            val optionId = answers[question.id]
                ?: return InterviewResult.Failure(InterviewError.MissingAnswer(question.id))
            val option = question.options.firstOrNull { it.id == optionId }
                ?: return InterviewResult.Failure(
                    InterviewError.UnknownOption(question.id, optionId),
                )
            confidence += option.boardConfidenceDelta
            transfer += option.transferBudgetDeltaPercent
            wage += option.wageBudgetDeltaPercent
        }
        val confidenceDelta = confidence.coerceIn(-30, 30)
        val transferPercent = transfer.coerceIn(-40, 40)
        val wagePercent = wage.coerceIn(-40, 40)
        val effects = mutableListOf(
            ManagerCareerEffect(
                kind = ManagerEffectKind.BOARD_CONFIDENCE,
                clubId = clubId,
                delta = confidenceDelta,
                offerId = offerId,
                detail = "entrevista de contratação",
            ),
        )
        if (transferPercent != 0) {
            effects.add(
                ManagerCareerEffect(
                    kind = ManagerEffectKind.TRANSFER_BUDGET_PERCENT,
                    clubId = clubId,
                    delta = transferPercent,
                    offerId = offerId,
                    detail = "entrevista de contratação",
                ),
            )
        }
        if (wagePercent != 0) {
            effects.add(
                ManagerCareerEffect(
                    kind = ManagerEffectKind.WAGE_BUDGET_PERCENT,
                    clubId = clubId,
                    delta = wagePercent,
                    offerId = offerId,
                    detail = "entrevista de contratação",
                ),
            )
        }
        return InterviewResult.Success(
            InterviewOutcome(
                boardConfidenceDelta = confidenceDelta,
                transferBudgetDeltaPercent = transferPercent,
                wageBudgetDeltaPercent = wagePercent,
                effects = effects,
            ),
        )
    }

    // ------------------------------------------------------- responder oferta

    sealed class OfferError {
        data class OfferNotFound(val offerId: String) : OfferError()
        data class OfferNotPending(val offerId: String, val status: JobOfferStatus) :
            OfferError()

        data class OfferExpired(
            val offerId: String,
            val expiresEpochDay: Long,
            val currentEpochDay: Long,
        ) : OfferError()

        data class ClubNoLongerVacant(val clubId: ClubId) : OfferError()
        data class InvalidDate(val epochDay: Long) : OfferError()
        object InterviewTemplateMissing : OfferError()
        data class InterviewInvalid(val error: InterviewError) : OfferError()
    }

    sealed class OfferResult {
        data class Success(
            val market: ManagerMarketState,
            val history: ManagerCareerHistory,
            val offer: JobOffer,
            val effects: List<ManagerCareerEffect>,
        ) : OfferResult()

        data class Failure(val error: OfferError) : OfferResult()
    }

    /**
     * Aceitar/recusar proposta, validado antes de mutar: proposta
     * inexistente, já decidida, vencida, clube preenchido ou entrevista
     * inválida devolvem erro tipado sem tocar em mercado nem histórico.
     *
     * Aceitar fecha a passagem atual como demissão voluntária
     * ([TenureEndReason.RESIGNED]), abre a nova, retira as outras propostas
     * pendentes e devolve efeitos (clube atual, confiança/orçamento da
     * entrevista, reputação quando é passo claro acima/abaixo estando
     * empregado). Quem estava desempregado não perde reputação por aceitar
     * clube menor.
     */
    fun respondToOffer(
        market: ManagerMarketState,
        history: ManagerCareerHistory,
        offerId: String,
        accept: Boolean,
        currentEpochDay: Long,
        interviewTemplate: InterviewTemplate? = null,
        interviewAnswers: Map<String, String> = emptyMap(),
    ): OfferResult {
        val offer = market.offer(offerId)
            ?: return OfferResult.Failure(OfferError.OfferNotFound(offerId))
        if (!offer.isPending) {
            return OfferResult.Failure(OfferError.OfferNotPending(offerId, offer.status))
        }
        if (currentEpochDay < offer.offeredEpochDay) {
            return OfferResult.Failure(OfferError.InvalidDate(currentEpochDay))
        }
        if (currentEpochDay > offer.expiresEpochDay) {
            return OfferResult.Failure(
                OfferError.OfferExpired(offerId, offer.expiresEpochDay, currentEpochDay),
            )
        }
        if (!accept) {
            val declined = offer.copy(
                status = JobOfferStatus.DECLINED,
                decidedEpochDay = currentEpochDay,
            )
            return OfferResult.Success(
                market = market.copy(
                    userOffers = market.userOffers.map {
                        if (it.id == offerId) declined else it
                    },
                ),
                history = history,
                offer = declined,
                effects = emptyList(),
            )
        }
        val club = market.club(offer.clubId)
        if (club == null || !club.isVacant) {
            return OfferResult.Failure(OfferError.ClubNoLongerVacant(offer.clubId))
        }
        val ongoing = history.tenures.firstOrNull { it.isOngoing }
        if (ongoing != null && currentEpochDay < ongoing.startedEpochDay) {
            return OfferResult.Failure(OfferError.InvalidDate(currentEpochDay))
        }
        val lastEnd = history.tenures.mapNotNull { it.endedEpochDay }.maxOrNull()
        if (ongoing == null && lastEnd != null && currentEpochDay < lastEnd) {
            return OfferResult.Failure(OfferError.InvalidDate(currentEpochDay))
        }
        var interviewEffects = emptyList<ManagerCareerEffect>()
        if (interviewAnswers.isNotEmpty()) {
            val template = interviewTemplate
                ?: return OfferResult.Failure(OfferError.InterviewTemplateMissing)
            when (
                val evaluated = evaluateInterview(
                    template = template,
                    answers = interviewAnswers,
                    clubId = offer.clubId,
                    offerId = offerId,
                )
            ) {
                is InterviewResult.Failure ->
                    return OfferResult.Failure(OfferError.InterviewInvalid(evaluated.error))
                is InterviewResult.Success -> interviewEffects = evaluated.outcome.effects
            }
        }

        val wasEmployed = market.userClubId != null
        val reputationGap = offer.clubReputation - history.reputation
        val rawReputationDelta = when {
            reputationGap >= 15 -> 2
            wasEmployed && reputationGap <= -25 -> -1
            else -> 0
        }
        val newReputation = (history.reputation + rawReputationDelta).coerceIn(1, 100)
        val reputationDelta = newReputation - history.reputation

        val closedTenures = if (ongoing != null) {
            closeOngoingTenure(history, currentEpochDay, TenureEndReason.RESIGNED)
        } else {
            history.tenures
        }
        val newHistory = history.copy(
            reputation = newReputation,
            tenures = closedTenures + ClubTenure(
                clubId = offer.clubId,
                clubName = offer.clubName,
                startedEpochDay = currentEpochDay,
            ),
        )
        val accepted = offer.copy(
            status = JobOfferStatus.ACCEPTED,
            decidedEpochDay = currentEpochDay,
        )
        val newMarket = market.copy(
            clubs = market.clubs.map { existing ->
                when {
                    existing.clubId == offer.clubId -> existing.copy(
                        managerId = market.userManagerId,
                        vacancySinceEpochDay = null,
                        lastManagerChangeEpochDay = currentEpochDay,
                    )
                    existing.managerId == market.userManagerId -> existing.copy(
                        managerId = null,
                        vacancySinceEpochDay = currentEpochDay,
                        lastManagerChangeEpochDay = currentEpochDay,
                    )
                    else -> existing
                }
            },
            userOffers = market.userOffers.map { existing ->
                when {
                    existing.id == offerId -> accepted
                    existing.isPending -> existing.copy(
                        status = JobOfferStatus.WITHDRAWN,
                        decidedEpochDay = currentEpochDay,
                    )
                    else -> existing
                }
            },
            userClubId = offer.clubId,
            userUnemployedSinceEpochDay = null,
        )
        val effects = mutableListOf(
            ManagerCareerEffect(
                kind = ManagerEffectKind.CURRENT_CLUB_CHANGED,
                clubId = offer.clubId,
                offerId = offerId,
                detail = "proposta aceita: ${offer.clubName}",
            ),
        )
        effects.addAll(interviewEffects)
        if (reputationDelta != 0) {
            effects.add(
                ManagerCareerEffect(
                    kind = ManagerEffectKind.REPUTATION,
                    clubId = offer.clubId,
                    delta = reputationDelta,
                    offerId = offerId,
                    detail = "passo de carreira ao aceitar proposta",
                ),
            )
        }
        return OfferResult.Success(
            market = newMarket,
            history = newHistory,
            offer = accepted,
            effects = effects,
        )
    }

    // ------------------------------------------------------------ demissão

    data class LeaveClubResult(
        val market: ManagerMarketState,
        val history: ManagerCareerHistory,
        /** `false` = já estava desempregado; carreira continua, nada quebrou. */
        val applied: Boolean,
        val effects: List<ManagerCareerEffect> = emptyList(),
    )

    /** Demissão do usuário: fica desempregado, propostas seguem chegando. */
    fun sackUser(
        market: ManagerMarketState,
        history: ManagerCareerHistory,
        currentEpochDay: Long,
    ): LeaveClubResult = leaveUserClub(
        market = market,
        history = history,
        currentEpochDay = currentEpochDay,
        reason = TenureEndReason.SACKED,
        reputationDelta = -4,
        detail = "demitido",
    )

    /** Pedido de demissão do usuário. */
    fun resignUser(
        market: ManagerMarketState,
        history: ManagerCareerHistory,
        currentEpochDay: Long,
    ): LeaveClubResult = leaveUserClub(
        market = market,
        history = history,
        currentEpochDay = currentEpochDay,
        reason = TenureEndReason.RESIGNED,
        reputationDelta = -1,
        detail = "pediu demissão",
    )

    private fun leaveUserClub(
        market: ManagerMarketState,
        history: ManagerCareerHistory,
        currentEpochDay: Long,
        reason: TenureEndReason,
        reputationDelta: Int,
        detail: String,
    ): LeaveClubResult {
        val clubId = market.userClubId
            ?: return LeaveClubResult(market = market, history = history, applied = false)
        val newReputation = (history.reputation + reputationDelta).coerceIn(1, 100)
        val appliedDelta = newReputation - history.reputation
        val newHistory = history.copy(
            reputation = newReputation,
            tenures = closeOngoingTenure(history, currentEpochDay, reason),
        )
        val newMarket = market.copy(
            clubs = market.clubs.map { club ->
                if (club.clubId == clubId) {
                    club.copy(
                        managerId = null,
                        vacancySinceEpochDay = currentEpochDay,
                        lastManagerChangeEpochDay = currentEpochDay,
                    )
                } else {
                    club
                }
            },
            userClubId = null,
            userUnemployedSinceEpochDay = currentEpochDay,
        )
        val effects = mutableListOf(
            ManagerCareerEffect(
                kind = ManagerEffectKind.CURRENT_CLUB_CHANGED,
                clubId = null,
                detail = detail,
            ),
        )
        if (appliedDelta != 0) {
            effects.add(
                ManagerCareerEffect(
                    kind = ManagerEffectKind.REPUTATION,
                    clubId = clubId,
                    delta = appliedDelta,
                    detail = detail,
                ),
            )
        }
        return LeaveClubResult(
            market = newMarket,
            history = newHistory,
            applied = true,
            effects = effects,
        )
    }

    // --------------------------------------------------------- diretoria/CPU

    /**
     * Leitura da diretoria de um clube, vinda do mundo: confiança atual,
     * jogos disputados e posição contra a expectativa. É o dado que pode
     * demitir — usuário e CPU pela mesma régua.
     */
    data class ClubBoardReview(
        val clubId: ClubId,
        /** Confiança da diretoria no treinador, 0..100. */
        val boardConfidence: Int,
        val matchesPlayed: Int,
        val currentPosition: Int? = null,
        val expectedPosition: Int? = null,
        val epochDay: Long,
    ) {
        init {
            require(boardConfidence in 0..100) {
                "ClubBoardReview.boardConfidence fora de 0..100: $boardConfidence"
            }
            require(matchesPlayed >= 0) { "ClubBoardReview.matchesPlayed negativo" }
            if (currentPosition != null) {
                require(currentPosition >= 1) { "ClubBoardReview.currentPosition inválida" }
            }
            if (expectedPosition != null) {
                require(expectedPosition >= 1) { "ClubBoardReview.expectedPosition inválida" }
            }
        }
    }

    /**
     * Régua única de demissão: confiança no chão com jogos suficientes, ou
     * confiança baixa **e** posição muito abaixo da expectativa. Começo de
     * temporada (poucos jogos) não demite ninguém.
     */
    fun boardWillSack(review: ClubBoardReview): Boolean {
        if (review.matchesPlayed < 6) return false
        if (review.boardConfidence <= 12) return true
        val position = review.currentPosition
        val expected = review.expectedPosition
        return review.boardConfidence <= 25 &&
            position != null && expected != null &&
            position - expected >= 6
    }

    data class BoardReviewResult(
        val market: ManagerMarketState,
        val history: ManagerCareerHistory,
        /** Clubes que demitiram nesta chamada, em ordem de ID. */
        val sackedClubIds: List<ClubId>,
        val effects: List<ManagerCareerEffect>,
    )

    /**
     * Aplica revisões de diretoria: quem cruza a régua é demitido (usuário
     * inclusive, com o mesmo custo de reputação de [sackUser]; CPU volta
     * ao pool com reputação menor). Clube já vago ou fora da régua não
     * muda; repetir a mesma revisão não demite duas vezes.
     */
    fun processBoardReviews(
        market: ManagerMarketState,
        history: ManagerCareerHistory,
        reviews: List<ClubBoardReview>,
    ): BoardReviewResult {
        var clubs = market.clubs
        var cpuManagers = market.cpuManagers
        var userClubId = market.userClubId
        var userUnemployedSince = market.userUnemployedSinceEpochDay
        var currentHistory = history
        val sacked = mutableListOf<ClubId>()
        val effects = mutableListOf<ManagerCareerEffect>()
        for (review in reviews.sortedBy { it.clubId.value }) {
            val club = clubs.firstOrNull { it.clubId == review.clubId } ?: continue
            val managerId = club.managerId ?: continue
            if (!boardWillSack(review)) continue
            clubs = clubs.map { existing ->
                if (existing.clubId == club.clubId) {
                    existing.copy(
                        managerId = null,
                        vacancySinceEpochDay = review.epochDay,
                        lastManagerChangeEpochDay = review.epochDay,
                    )
                } else {
                    existing
                }
            }
            sacked.add(club.clubId)
            if (managerId == market.userManagerId) {
                val newReputation = (currentHistory.reputation - 4).coerceIn(1, 100)
                val delta = newReputation - currentHistory.reputation
                currentHistory = currentHistory.copy(
                    reputation = newReputation,
                    tenures = closeOngoingTenure(
                        currentHistory,
                        review.epochDay,
                        TenureEndReason.SACKED,
                    ),
                )
                userClubId = null
                userUnemployedSince = review.epochDay
                effects.add(
                    ManagerCareerEffect(
                        kind = ManagerEffectKind.CURRENT_CLUB_CHANGED,
                        clubId = null,
                        detail = "demitido pela diretoria do ${club.clubName}",
                    ),
                )
                if (delta != 0) {
                    effects.add(
                        ManagerCareerEffect(
                            kind = ManagerEffectKind.REPUTATION,
                            clubId = club.clubId,
                            delta = delta,
                            detail = "demitido pela diretoria do ${club.clubName}",
                        ),
                    )
                }
            } else {
                cpuManagers = cpuManagers.map { cpu ->
                    if (cpu.managerId == managerId) {
                        cpu.copy(
                            reputation = (cpu.reputation - 3).coerceIn(1, 100),
                            currentClubId = null,
                            unemployedSinceEpochDay = review.epochDay,
                        )
                    } else {
                        cpu
                    }
                }
            }
        }
        if (sacked.isEmpty()) {
            return BoardReviewResult(market, history, emptyList(), emptyList())
        }
        return BoardReviewResult(
            market = market.copy(
                clubs = clubs,
                cpuManagers = cpuManagers,
                userClubId = userClubId,
                userUnemployedSinceEpochDay = userUnemployedSince,
            ),
            history = currentHistory,
            sackedClubIds = sacked,
            effects = effects,
        )
    }

    data class FilledVacancy(
        val clubId: ClubId,
        val managerId: String,
        /** `true` = interino criado pela garantia de vaga preenchida. */
        val caretaker: Boolean,
    )

    data class FillVacanciesResult(
        val market: ManagerMarketState,
        val filled: List<FilledVacancy>,
    )

    /**
     * Preenche vagas da CPU pelos mesmos critérios das propostas ao
     * usuário: encaixe de reputação, tempo de vaga e tempo de desemprego
     * do candidato, determinístico por [seed]. Clube com proposta pendente
     * ao usuário está reservado e nunca é preenchido por baixo. A faixa de
     * reputação aceita alarga com a idade da vaga e, após
     * [guaranteeAfterDays] sem candidato, um interino determinístico assume
     * (o coordenador pode substituí-lo por nome do pool de dados depois) —
     * vaga eterna não existe.
     */
    fun fillCpuVacancies(
        market: ManagerMarketState,
        currentEpochDay: Long,
        seed: Long,
        minVacancyDays: Long = CPU_MIN_VACANCY_DAYS,
        guaranteeAfterDays: Long = CPU_VACANCY_GUARANTEE_DAYS,
    ): FillVacanciesResult {
        require(minVacancyDays >= 0L) { "minVacancyDays negativo" }
        require(guaranteeAfterDays >= minVacancyDays) {
            "guaranteeAfterDays menor que minVacancyDays"
        }
        val reservedClubIds = market.pendingOffers.map { it.clubId }.toSet()
        val vacancies = market.vacantClubs
            .filter { it.clubId !in reservedClubIds }
            .filter { club ->
                val since = club.vacancySinceEpochDay ?: return@filter false
                currentEpochDay - since >= minVacancyDays
            }
            .sortedWith(
                compareBy<ClubEmploymentState> { it.vacancySinceEpochDay ?: Long.MAX_VALUE }
                    .thenBy { it.clubId.value },
            )
        if (vacancies.isEmpty()) return FillVacanciesResult(market, emptyList())

        var clubs = market.clubs
        var cpuManagers = market.cpuManagers
        val filled = mutableListOf<FilledVacancy>()
        for (vacancy in vacancies) {
            val vacancyDays = currentEpochDay - (vacancy.vacancySinceEpochDay ?: currentEpochDay)
            val window = when {
                vacancyDays >= 21L -> 45
                vacancyDays >= 14L -> 35
                else -> 25
            }
            val candidates = cpuManagers.filter {
                it.currentClubId == null &&
                    abs(it.reputation - vacancy.clubReputation) <= window
            }
            val chosen = candidates.maxWithOrNull(
                compareBy<CpuManager> { cpu ->
                    val fit = 100 - abs(cpu.reputation - vacancy.clubReputation)
                    val unemployedDays = cpu.unemployedSinceEpochDay
                        ?.let { maxOf(0L, currentEpochDay - it) } ?: 0L
                    fit + minOf(15L, unemployedDays).toInt() +
                        jitter(seed, vacancy.clubId.value * 31L + cpu.managerId.hashCode(), currentEpochDay)
                }.thenBy { it.managerId },
            )
            val manager: CpuManager
            val caretaker: Boolean
            if (chosen != null) {
                manager = chosen
                caretaker = false
            } else if (vacancyDays >= guaranteeAfterDays) {
                manager = CpuManager(
                    managerId = "caretaker:${vacancy.clubId.value}:$currentEpochDay",
                    name = "Interino do ${vacancy.clubName}",
                    reputation = (vacancy.clubReputation - 15).coerceIn(20, 85),
                    currentClubId = null,
                    unemployedSinceEpochDay = currentEpochDay,
                )
                cpuManagers = cpuManagers + manager
                caretaker = true
            } else {
                continue
            }
            clubs = clubs.map { club ->
                if (club.clubId == vacancy.clubId) {
                    club.copy(
                        managerId = manager.managerId,
                        vacancySinceEpochDay = null,
                        lastManagerChangeEpochDay = currentEpochDay,
                    )
                } else {
                    club
                }
            }
            cpuManagers = cpuManagers.map { cpu ->
                if (cpu.managerId == manager.managerId) {
                    cpu.copy(
                        currentClubId = vacancy.clubId,
                        unemployedSinceEpochDay = null,
                    )
                } else {
                    cpu
                }
            }
            filled.add(
                FilledVacancy(
                    clubId = vacancy.clubId,
                    managerId = manager.managerId,
                    caretaker = caretaker,
                ),
            )
        }
        if (filled.isEmpty()) return FillVacanciesResult(market, emptyList())
        return FillVacanciesResult(
            market = market.copy(clubs = clubs, cpuManagers = cpuManagers),
            filled = filled,
        )
    }

    // ------------------------------------------------------------ dia a dia

    data class MarketDayResult(
        val market: ManagerMarketState,
        val expiredOffers: List<JobOffer>,
        val offersAdded: List<JobOffer>,
        val filledVacancies: List<FilledVacancy>,
        /** `false` = dia já processado, chamada foi no-op idempotente. */
        val processed: Boolean,
    )

    /**
     * Processamento diário do mercado, nesta ordem: propostas vencem,
     * novas propostas ao usuário nascem dos clubes vagos (reservando-os) e
     * só então a CPU preenche as vagas restantes. Repetir o mesmo dia (ou
     * voltar no tempo) é no-op.
     */
    fun processManagerMarketDay(
        market: ManagerMarketState,
        history: ManagerCareerHistory,
        currentEpochDay: Long,
        seed: Long,
    ): MarketDayResult {
        if (currentEpochDay <= market.lastProcessedEpochDay) {
            return MarketDayResult(market, emptyList(), emptyList(), emptyList(), false)
        }
        val expiration = processOfferExpirations(market, currentEpochDay)
        val generation = generateUserOffers(
            market = expiration.market,
            history = history,
            currentEpochDay = currentEpochDay,
            seed = seed,
        )
        val filling = fillCpuVacancies(
            market = generation.market,
            currentEpochDay = currentEpochDay,
            seed = seed,
        )
        return MarketDayResult(
            market = filling.market.copy(lastProcessedEpochDay = currentEpochDay),
            expiredOffers = expiration.expiredOffers,
            offersAdded = generation.offersAdded,
            filledVacancies = filling.filled,
            processed = true,
        )
    }

    // ------------------------------------------------------------ determinismo

    /** Jitter determinístico 0..9 por seed/entidade/dia (SplitMix64). */
    private fun jitter(seed: Long, entity: Long, epochDay: Long): Int {
        var z = seed + entity * -7046029254386353131L + epochDay * -4658895280553007687L
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        z = z xor (z ushr 31)
        return ((z ushr 40) % 10L).toInt()
    }

    const val RECORD_BIGGEST_WIN_MARGIN: String = "biggest-win-margin"
    const val RECORD_MOST_GOALS_IN_MATCH: String = "most-goals-in-match"
}
