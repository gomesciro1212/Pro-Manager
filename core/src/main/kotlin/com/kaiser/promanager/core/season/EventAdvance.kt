package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.SquadRole

/**
 * Avanço por eventos (item 26 do playtest): o botão Avançar não pula
 * mais direto para o próximo jogo; ele para no próximo evento
 * relevante para o treinador, o que vier primeiro.
 *
 * Conjunto enxuto e determinístico de paradas **planejadas** (lidas do
 * estado corrente, sem sorteio):
 * - dia de jogo do clube do usuário (o jogo é disputado no avanço,
 *   como antes — a partida assistida abre nesse dia);
 * - abertura (1º/jul, 1º/jan) e último dia (1º/set, 31/jan) da janela
 *   de transferências universal (MarketEngine.windowAt);
 * - segunda-feira de treino: fecha a semana anterior (relatório) e
 *   prepara o plano da nova semana, que o usuário pode ajustar;
 * - prazo (último dia, inclusivo) de decisão pendente na caixa de
 *   entrada, de proposta de emprego pendente, de negociação ativa
 *   aguardando resposta do usuário e de objetivo da diretoria em
 *   curso do clube do usuário;
 * - retorno previsto de lesão relevante do elenco do usuário
 *   (jogador-chave/titular, ou afastamento restante de 14+ dias).
 *
 * Paradas **emergentes**: evento que exige decisão e nasce durante o
 * avanço (nova decisão pendente, nova proposta de emprego, negociação
 * que passa a aguardar o usuário, lesão relevante nova) interrompe o
 * avanço no próprio dia em que surge — nunca se avança além dele.
 * Para isso [advanceToNextEvent] avança dia a dia até a parada
 * planejada conferindo o estado após cada dia; cada dia é o mesmo
 * [SeasonProgression.advanceTo] de sempre, sem regra nova de
 * calendário, save ou RNG (equivalência dia a dia × salto direto
 * coberta por teste).
 *
 * Prazo que vence **hoje** não é parada planejada: o usuário já está
 * no dia do prazo e clicar Avançar é a escolha de seguir; a expiração
 * só é processada no dia seguinte pelos motores donos, como antes.
 * Dias vazios (sem nenhum evento acima) nunca são parada: com a
 * segunda de treino semanal, o avanço cobre no máximo 7 dias.
 */
enum class AdvanceStopKind(val labelPtBr: String) {
    USER_MATCH("dia de jogo"),
    TRANSFER_WINDOW_OPEN("abertura da janela de transferências"),
    TRANSFER_WINDOW_CLOSE("último dia da janela de transferências"),
    TRAINING_WEEK("semana de treino e relatório"),
    DECISION_DEADLINE("prazo de decisão pendente"),
    JOB_OFFER_DEADLINE("prazo de proposta de emprego"),
    NEGOTIATION_DEADLINE("prazo de negociação aguardando sua resposta"),
    BOARD_OBJECTIVE_DEADLINE("prazo de objetivo da diretoria"),
    INJURY_RETURN("retorno previsto de lesão"),
    NEW_DECISION("nova decisão pendente"),
    NEW_JOB_OFFER("nova proposta de emprego"),
    NEW_NEGOTIATION("negociação aguardando sua resposta"),
    NEW_INJURY("lesão relevante no elenco"),
}

/** Parada do avanço: data (dia já processado ao parar) e motivos. */
data class AdvanceStop(
    val date: GameDate,
    val kinds: List<AdvanceStopKind>,
) {
    init {
        require(kinds.isNotEmpty()) { "AdvanceStop sem motivo" }
        require(kinds.distinct().size == kinds.size) {
            "AdvanceStop com motivo duplicado"
        }
    }

    val opensUserMatch: Boolean get() = AdvanceStopKind.USER_MATCH in kinds

    /** Resumo legível dos motivos, na ordem de declaração do enum. */
    fun summaryPtBr(): String =
        kinds.sortedBy { it.ordinal }.joinToString(", ") { it.labelPtBr }
            .replaceFirstChar { it.uppercaseChar() }
}

/** Resultado do avanço por eventos: mundo, parada e eventos do ledger. */
data class EventAdvanceResult(
    val world: SeasonWorldState,
    val stop: AdvanceStop,
    val eventsAdded: List<SeasonEvent>,
    val daysAdvanced: Int,
)

object EventAdvancePlanner {

    /** Lesão relevante: chave/titular, ou 14+ dias restantes. */
    private fun isRelevantInjury(
        role: SquadRole,
        daysRemaining: Int,
    ): Boolean =
        role == SquadRole.KEY_PLAYER || role == SquadRole.FIRST_TEAM ||
            daysRemaining >= 14

    /** Negociação ativa cuja próxima resposta é do usuário. */
    private fun awaitsUser(
        negotiation: NegotiationState,
        userClubId: ClubId?,
    ): Boolean =
        userClubId != null && negotiation.status.isActive &&
            (negotiation.buyerClubId == userClubId ||
                negotiation.sellerClubId == userClubId) &&
            negotiation.lastOfferFromClubId != userClubId

    /**
     * Próxima parada planejada, sempre depois da data corrente.
     * Determinística: mesmos estado e data, mesma parada.
     */
    fun plannedStop(world: SeasonWorldState): AdvanceStop {
        val today = world.currentDate
        val career = world.career
        val userClubId = career.currentClubId
        val candidates = mutableListOf<Pair<GameDate, AdvanceStopKind>>()

        fun add(date: GameDate, kind: AdvanceStopKind) {
            if (date > today) candidates += date to kind
        }
        fun addEpochDay(epochDay: Long, kind: AdvanceStopKind) {
            if (epochDay > today.epochDay) {
                candidates += GameDate.fromEpochDay(epochDay) to kind
            }
        }

        // Jogo do usuário: o mais próximo não disputado. Jogo hoje (ou
        // atrasado) é disputado no avanço de amanhã, como no avanço
        // anterior por partidas — nunca fica para trás sem jogar.
        if (userClubId != null) {
            val nextMatchDate = world.competitions.values
                .asSequence()
                .flatMap { it.matches.asSequence() }
                .filter {
                    !it.isPlayed &&
                        (it.homeClubId == userClubId ||
                            it.awayClubId == userClubId)
                }
                .minOfOrNull { it.date }
            if (nextMatchDate != null) {
                val stopDate = if (nextMatchDate > today) {
                    nextMatchDate
                } else {
                    today.plusDays(1)
                }
                candidates += stopDate to AdvanceStopKind.USER_MATCH
            }
        }

        // Janela universal: abertura e último dia, ano corrente e o
        // seguinte (a próxima ocorrência sempre existe).
        for (year in today.year..today.year + 1) {
            add(GameDate(year, 7, 1), AdvanceStopKind.TRANSFER_WINDOW_OPEN)
            add(GameDate(year, 1, 1), AdvanceStopKind.TRANSFER_WINDOW_OPEN)
            add(GameDate(year, 9, 1), AdvanceStopKind.TRANSFER_WINDOW_CLOSE)
            add(GameDate(year, 1, 31), AdvanceStopKind.TRANSFER_WINDOW_CLOSE)
        }

        // Segunda-feira de treino/relatório (dayOfWeek 1 = segunda).
        val daysToMonday = Math.floorMod(1 - today.dayOfWeek, 7)
        add(
            today.plusDays(if (daysToMonday == 0) 7 else daysToMonday),
            AdvanceStopKind.TRAINING_WEEK,
        )

        // Prazos que exigem decisão do usuário (último dia inclusivo).
        for (message in career.management.inbox.messages) {
            val decision = message.decision ?: continue
            if (decision.isPending) {
                addEpochDay(
                    decision.expiresEpochDay,
                    AdvanceStopKind.DECISION_DEADLINE,
                )
            }
        }
        for (offer in career.management.managerMarket?.pendingOffers.orEmpty()) {
            addEpochDay(offer.expiresEpochDay, AdvanceStopKind.JOB_OFFER_DEADLINE)
        }
        for (negotiation in career.market.negotiations) {
            if (awaitsUser(negotiation, userClubId)) {
                addEpochDay(
                    negotiation.expiresEpochDay,
                    AdvanceStopKind.NEGOTIATION_DEADLINE,
                )
            }
        }
        if (userClubId != null) {
            val board = career.management.boards[userClubId]
            for (objective in board?.objectives.orEmpty()) {
                if (objective.status == BoardObjectiveStatus.IN_PROGRESS) {
                    addEpochDay(
                        objective.deadlineEpochDay,
                        AdvanceStopKind.BOARD_OBJECTIVE_DEADLINE,
                    )
                }
            }
            // Retorno previsto de lesão relevante do elenco. O
            // decremento diário pode acelerar com departamento médico;
            // a data é o limite superior determinístico de hoje.
            for (player in career.players.values) {
                val injury = player.injury ?: continue
                if (player.clubId != userClubId) continue
                if (!isRelevantInjury(player.squadRole, injury.daysRemaining)) {
                    continue
                }
                addEpochDay(
                    today.epochDay + injury.daysRemaining.toLong(),
                    AdvanceStopKind.INJURY_RETURN,
                )
            }
        }

        val stopDate = candidates.minOf { it.first }
        val kinds = candidates
            .filter { it.first == stopDate }
            .map { it.second }
            .distinct()
            .sortedBy { it.ordinal }
        return AdvanceStop(date = stopDate, kinds = kinds)
    }

    /** Assinatura do que exige decisão, para detectar o que nasceu. */
    private class DecisionSignature(
        val pendingDecisionKeys: Set<String>,
        val pendingOfferIds: Set<String>,
        val awaitingNegotiationIds: Set<Long>,
        val relevantInjuries: Map<PlayerId, Long>,
    )

    private fun signature(world: SeasonWorldState): DecisionSignature {
        val career = world.career
        val userClubId = career.currentClubId
        return DecisionSignature(
            pendingDecisionKeys = career.management.inbox.messages
                .filter { it.hasPendingDecision }
                .map { it.sourceKey }
                .toSet(),
            pendingOfferIds = career.management.managerMarket
                ?.pendingOffers.orEmpty().map { it.id }.toSet(),
            awaitingNegotiationIds = career.market.negotiations
                .filter { awaitsUser(it, userClubId) }
                .map { it.id }
                .toSet(),
            relevantInjuries = if (userClubId == null) {
                emptyMap()
            } else {
                career.players.values
                    .filter {
                        it.clubId == userClubId && it.injury != null &&
                            isRelevantInjury(
                                it.squadRole, it.injury.daysRemaining,
                            )
                    }
                    .associate { it.playerId to it.injury!!.occurredEpochDay }
            },
        )
    }

    private fun emergentKinds(
        before: DecisionSignature,
        after: DecisionSignature,
    ): List<AdvanceStopKind> {
        val kinds = mutableListOf<AdvanceStopKind>()
        if (after.pendingDecisionKeys.any { it !in before.pendingDecisionKeys }) {
            kinds += AdvanceStopKind.NEW_DECISION
        }
        if (after.pendingOfferIds.any { it !in before.pendingOfferIds }) {
            kinds += AdvanceStopKind.NEW_JOB_OFFER
        }
        if (after.awaitingNegotiationIds.any {
                it !in before.awaitingNegotiationIds
            }
        ) {
            kinds += AdvanceStopKind.NEW_NEGOTIATION
        }
        val newInjury = after.relevantInjuries.any { (playerId, occurred) ->
            before.relevantInjuries[playerId] != occurred
        }
        if (newInjury) kinds += AdvanceStopKind.NEW_INJURY
        return kinds
    }

    /**
     * Motivos emergentes entre dois estados (o que nasceu exigindo
     * decisão). Interno para teste direto da detecção; o laço de
     * [advanceToNextEvent] é quem para no dia em que eles surgem.
     */
    internal fun emergentKindsBetween(
        before: SeasonWorldState,
        after: SeasonWorldState,
    ): List<AdvanceStopKind> =
        emergentKinds(signature(before), signature(after))

    /**
     * Avança até o próximo evento relevante: dia a dia até a parada
     * planejada, interrompendo no dia em que nascer evento que exige
     * decisão. Nunca avança além de prazo/decisão e nunca para em
     * dia vazio. O mundo resultante é o de [SeasonProgression]
     * processando os mesmos dias, sem regra paralela.
     */
    fun advanceToNextEvent(
        world: SeasonWorldState,
        provider: MatchResultProvider,
        options: AdvanceOptions = AdvanceOptions(),
    ): EventAdvanceResult {
        val planned = plannedStop(world)
        var current = world
        var before = signature(current)
        val eventsAdded = mutableListOf<SeasonEvent>()
        var days = 0
        while (current.currentDate < planned.date) {
            val nextDay = current.currentDate.plusDays(1)
            val result = SeasonProgression.advanceTo(
                world = current,
                targetDate = nextDay,
                provider = provider,
                options = options,
            )
            current = result.world
            eventsAdded += result.eventsAdded
            days++
            val after = signature(current)
            val emergent = emergentKinds(before, after)
            before = after
            if (emergent.isNotEmpty() && current.currentDate < planned.date) {
                return EventAdvanceResult(
                    world = current,
                    stop = AdvanceStop(
                        date = current.currentDate,
                        kinds = emergent.sortedBy { it.ordinal },
                    ),
                    eventsAdded = eventsAdded,
                    daysAdvanced = days,
                )
            }
            if (current.currentDate == planned.date) {
                val kinds = (planned.kinds + emergent)
                    .distinct().sortedBy { it.ordinal }
                return EventAdvanceResult(
                    world = current,
                    stop = AdvanceStop(date = planned.date, kinds = kinds),
                    eventsAdded = eventsAdded,
                    daysAdvanced = days,
                )
            }
        }
        // plannedStop é sempre futura; este ponto é inalcançável.
        error("advanceToNextEvent: parada planejada não futura (${planned.date})")
    }
}
