package com.kaiser.promanager.core.inbox

import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.FinanceLedgerEntry
import com.kaiser.promanager.core.model.InboxMessage
import com.kaiser.promanager.core.model.InboxState
import com.kaiser.promanager.core.model.MessageDecision
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessageDecisionStatus
import com.kaiser.promanager.core.model.MessageEffect
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.TransferRecord
import com.kaiser.promanager.core.season.SeasonEvent
import com.kaiser.promanager.core.season.SeasonEventType
import com.kaiser.promanager.core.text.PtBrFormat

/**
 * Motor da caixa de entrada: transforma evento-fonte estruturado em
 * mensagem, e só isso. Nenhuma notícia nasce aqui sem fonte — a entrada é
 * sempre um [InboxSourceEvent] com chave do ledger/mundo, e título/corpo
 * são templates determinísticos sobre os campos desse evento (nome, placar,
 * posição, valor, dias). Se o coordenador não alimentou o evento, não há
 * mensagem; se alimentou duas vezes, a segunda é ignorada pela chave.
 *
 * Contrato com o coordenador:
 * - alimente [generate] com os eventos novos do ledger de temporada, do
 *   ledger financeiro, das movimentações de mercado, de lesões, da base e
 *   do mercado de treinadores (adaptadores prontos abaixo para os três
 *   primeiros; os demais montam [InboxSourceEvent] direto);
 * - chame [processExpirations] ao avançar o dia e aplique os efeitos de
 *   decisão ignorada que ele devolver;
 * - decisão do usuário é comando validado ([decide]): erro tipado, sem
 *   mutar nada em erro, decisão vencida nunca aceita. Os efeitos devolvidos
 *   são para o coordenador aplicar nos donos (moral, confiança, promessa,
 *   emprego) — este motor não escreve estado alheio;
 * - [prune] mantém a retenção documentada em [InboxState.MAX_RETAINED_MESSAGES]
 *   sem nunca podar decisão pendente.
 *
 * Determinístico: sem relógio, sem sorteio, ordenação estável por
 * (dia, prioridade, chave). Datas em epochDay, dinheiro em euros `Long`.
 */
object MessageEngine {

    /** Dias que uma notícia comum continua corrente sem vencimento explícito. */
    const val DEFAULT_NEWS_LIFETIME_DAYS: Long = 45L

    /**
     * Evento-fonte estruturado de entrada. É a fronteira anti-invenção:
     * sem [sourceKey] não há evento, e os campos de texto são nomes/detalhe
     * vindos do mundo (base de dados/ledger), nunca redação livre do motor.
     */
    data class InboxSourceEvent(
        /** Chave idempotente do evento no ledger/mundo de origem. */
        val sourceKey: String,
        val sourceKind: MessageSourceKind,
        val epochDay: Long,
        val clubId: ClubId? = null,
        val playerId: PlayerId? = null,
        val competitionId: CompetitionId? = null,
        /** Nomes vindos da base; vazios caem para "clube/jogador <id>". */
        val clubName: String = "",
        val playerName: String = "",
        val competitionName: String = "",
        val opponentClubName: String = "",
        /** Detalhe do ledger de origem, reproduzido no corpo quando presente. */
        val sourceDetail: String = "",
        /** Valor do evento em euros (assinado), quando o evento tem valor. */
        val amountEur: Long = 0L,
        /** Placar do clube/jogador referenciado, quando o evento é de partida. */
        val goalsFor: Int? = null,
        val goalsAgainst: Int? = null,
        /** Posição em tabela, quando o evento carrega classificação. */
        val position: Int? = null,
        /** Dias de afastamento, quando o evento é lesão. */
        val daysUnavailable: Int? = null,
        /** Prioridade explícita; `null` deriva do tipo/decisão. */
        val priority: MessagePriority? = null,
        /** Vencimento explícito da notícia; `null` usa decisão ou padrão. */
        val expiresEpochDay: Long? = null,
        /** Decisão pedida ao usuário, com opções e efeitos já declarados. */
        val decision: MessageDecision? = null,
    ) {
        init {
            require(sourceKey.isNotBlank()) {
                "InboxSourceEvent sem fonte: sourceKey vazia"
            }
            require((goalsFor == null) == (goalsAgainst == null)) {
                "InboxSourceEvent: placar incompleto (fonte=$sourceKey)"
            }
            if (goalsFor != null && goalsAgainst != null) {
                require(goalsFor >= 0 && goalsAgainst >= 0) {
                    "InboxSourceEvent: placar negativo (fonte=$sourceKey)"
                }
            }
            if (position != null) {
                require(position >= 1) {
                    "InboxSourceEvent.position inválida: $position (fonte=$sourceKey)"
                }
            }
            if (daysUnavailable != null) {
                require(daysUnavailable >= 0) {
                    "InboxSourceEvent.daysUnavailable negativo (fonte=$sourceKey)"
                }
            }
            if (expiresEpochDay != null) {
                require(expiresEpochDay >= epochDay) {
                    "InboxSourceEvent expira antes de nascer (fonte=$sourceKey)"
                }
            }
            if (decision != null) {
                require(decision.status == MessageDecisionStatus.PENDING) {
                    "InboxSourceEvent: decisão de entrada precisa estar pendente (fonte=$sourceKey)"
                }
                require(decision.expiresEpochDay >= epochDay) {
                    "InboxSourceEvent: decisão vencida antes do evento (fonte=$sourceKey)"
                }
                if (expiresEpochDay != null) {
                    require(decision.expiresEpochDay <= expiresEpochDay) {
                        "InboxSourceEvent: decisão vence depois da notícia (fonte=$sourceKey)"
                    }
                }
            }
        }
    }

    data class GenerateResult(
        val inbox: InboxState,
        /** Mensagens criadas nesta chamada, em ordem estável. */
        val added: List<InboxMessage>,
        /** Fontes ignoradas por já terem virado mensagem (idempotência). */
        val skippedSourceKeys: List<String>,
    )

    /** Decisão que venceu sem resposta e a consequência declarada dela. */
    data class ExpiredDecision(
        val sourceKey: String,
        val effects: List<MessageEffect>,
    )

    data class ExpirationResult(
        val inbox: InboxState,
        /** Vencidas nesta chamada; repetir a chamada devolve lista vazia. */
        val expired: List<ExpiredDecision>,
    )

    sealed class DecisionError {
        data class MessageNotFound(val sourceKey: String) : DecisionError()
        data class NoDecision(val sourceKey: String) : DecisionError()
        data class DecisionNotPending(
            val sourceKey: String,
            val status: MessageDecisionStatus,
        ) : DecisionError()

        data class DecisionExpired(
            val sourceKey: String,
            val expiresEpochDay: Long,
            val currentEpochDay: Long,
        ) : DecisionError()

        data class UnknownOption(val sourceKey: String, val optionId: String) :
            DecisionError()
    }

    sealed class DecisionResult {
        data class Success(
            val inbox: InboxState,
            val message: InboxMessage,
            /** Efeitos auditáveis para o coordenador aplicar nos donos. */
            val effects: List<MessageEffect>,
        ) : DecisionResult()

        data class Failure(val error: DecisionError) : DecisionResult()
    }

    // ------------------------------------------------------------- geração

    /**
     * Gera mensagens dos eventos novos. Idempotente por [InboxSourceEvent.sourceKey]:
     * fonte já processada (inclusive podada) é ignorada e reportada em
     * [GenerateResult.skippedSourceKeys]; duplicada dentro do mesmo lote
     * também só entra uma vez. Ao final aplica a retenção.
     */
    fun generate(inbox: InboxState, events: List<InboxSourceEvent>): GenerateResult {
        val ordered = events.sortedWith(
            compareBy<InboxSourceEvent> { it.epochDay }
                .thenByDescending { effectivePriority(it).rank }
                .thenBy { it.sourceKey },
        )
        val processed = inbox.processedSourceKeys.toMutableSet()
        val added = mutableListOf<InboxMessage>()
        val skipped = mutableListOf<String>()
        for (event in ordered) {
            if (!processed.add(event.sourceKey)) {
                skipped.add(event.sourceKey)
                continue
            }
            added.add(toMessage(event))
        }
        val merged = InboxState(
            messages = inbox.messages + added,
            processedSourceKeys = processed,
        )
        val currentDay = ordered.maxOfOrNull { it.epochDay }
        val retained = if (currentDay != null) prune(merged, currentDay) else merged
        // A poda pode ter removido notícia velha recém-gerada; "added" só
        // lista o que de fato ficou na caixa.
        val retainedKeys = retained.messages.map { it.sourceKey }.toSet()
        return GenerateResult(
            inbox = retained,
            added = added.filter { it.sourceKey in retainedKeys },
            skippedSourceKeys = skipped,
        )
    }

    /** Mensagem de um evento-fonte, sem tocar na caixa (template puro). */
    fun toMessage(event: InboxSourceEvent): InboxMessage {
        val expires = event.expiresEpochDay
            ?: event.decision?.expiresEpochDay
            ?: (event.epochDay + DEFAULT_NEWS_LIFETIME_DAYS)
        return InboxMessage(
            sourceKey = event.sourceKey,
            sourceKind = event.sourceKind,
            title = titleFor(event),
            body = bodyFor(event),
            createdEpochDay = event.epochDay,
            expiresEpochDay = expires,
            priority = effectivePriority(event),
            read = false,
            clubId = event.clubId,
            playerId = event.playerId,
            competitionId = event.competitionId,
            amountEur = event.amountEur,
            decision = event.decision,
        )
    }

    /**
     * Prioridade efetiva: explícita manda, mas decisão nunca fica abaixo de
     * HIGH e proposta de emprego é URGENT — pedir resposta em voz baixa é
     * como decisão some na caixa.
     */
    fun effectivePriority(event: InboxSourceEvent): MessagePriority {
        val derived = when {
            event.decision?.kind == MessageDecisionKind.JOB_OFFER -> MessagePriority.URGENT
            event.decision != null -> MessagePriority.HIGH
            event.sourceKind == MessageSourceKind.INJURY -> MessagePriority.HIGH
            event.sourceKind == MessageSourceKind.BOARD -> MessagePriority.HIGH
            event.sourceKind == MessageSourceKind.EMPLOYMENT -> MessagePriority.HIGH
            event.sourceKind == MessageSourceKind.ACADEMY -> MessagePriority.LOW
            else -> MessagePriority.NORMAL
        }
        val explicit = event.priority ?: return derived
        return if (event.decision != null && explicit.rank < derived.rank) derived else explicit
    }

    // ------------------------------------------------------------ templates

    private fun clubLabel(event: InboxSourceEvent): String = when {
        event.clubName.isNotBlank() -> event.clubName
        event.clubId != null -> "clube ${event.clubId.value}"
        else -> "o clube"
    }

    private fun playerLabel(event: InboxSourceEvent): String = when {
        event.playerName.isNotBlank() -> event.playerName
        event.playerId != null -> "jogador ${event.playerId.value}"
        else -> "o jogador"
    }

    private fun competitionLabel(event: InboxSourceEvent): String = when {
        event.competitionName.isNotBlank() -> event.competitionName
        event.competitionId != null -> "competição ${event.competitionId.value}"
        else -> ""
    }

    private fun scoreLabel(event: InboxSourceEvent): String =
        if (event.goalsFor != null && event.goalsAgainst != null) {
            "${event.goalsFor} x ${event.goalsAgainst}"
        } else {
            ""
        }

    private fun titleFor(event: InboxSourceEvent): String {
        val club = clubLabel(event)
        val player = playerLabel(event)
        val score = scoreLabel(event)
        return when (event.sourceKind) {
            MessageSourceKind.MATCH -> when {
                score.isNotEmpty() && event.opponentClubName.isNotBlank() ->
                    "$club $score ${event.opponentClubName}"
                score.isNotEmpty() -> "$club: $score"
                event.position != null -> "$club em ${event.position}º lugar"
                else -> "Resultado de $club"
            }
            MessageSourceKind.MARKET -> when {
                event.amountEur != 0L -> "Movimentação de mercado: $player"
                else -> "Mercado: $player"
            }
            MessageSourceKind.BOARD -> "Diretoria do $club"
            MessageSourceKind.ACADEMY -> "Base do $club: $player"
            MessageSourceKind.INJURY -> when {
                event.daysUnavailable != null && event.daysUnavailable > 0 ->
                    "$player fora por ${event.daysUnavailable} dias"
                event.daysUnavailable == 0 -> "$player de volta aos treinos"
                else -> "Departamento médico: $player"
            }
            MessageSourceKind.FINANCE -> "Finanças do $club"
            MessageSourceKind.EMPLOYMENT -> when {
                event.decision?.kind == MessageDecisionKind.JOB_OFFER ->
                    "Proposta de emprego do $club"
                else -> "Situação de emprego: $club"
            }
            MessageSourceKind.DECISION -> when (event.decision?.kind) {
                MessageDecisionKind.PLAYER_PROMISE -> "$player pede uma definição"
                MessageDecisionKind.BOARD_RESPONSE -> "A diretoria aguarda resposta"
                MessageDecisionKind.PRESS_RESPONSE -> "Imprensa aguarda posicionamento"
                MessageDecisionKind.JOB_OFFER -> "Proposta de emprego do $club"
                null -> "Decisão pendente"
            }
        }
    }

    private fun bodyFor(event: InboxSourceEvent): String {
        val parts = mutableListOf<String>()
        val competition = competitionLabel(event)
        if (competition.isNotEmpty()) parts.add("Competição: $competition.")
        val score = scoreLabel(event)
        if (score.isNotEmpty()) {
            val opponent = if (event.opponentClubName.isNotBlank()) {
                " contra ${event.opponentClubName}"
            } else {
                ""
            }
            parts.add("${clubLabel(event)} fez $score$opponent.")
        }
        if (event.position != null) {
            parts.add("Posição registrada: ${event.position}º lugar.")
        }
        if (event.daysUnavailable != null && event.daysUnavailable > 0) {
            parts.add(
                "${playerLabel(event)} fica fora por ${event.daysUnavailable} dias " +
                    "segundo o departamento médico.",
            )
        }
        if (event.amountEur != 0L) {
            parts.add("Valor registrado no evento: ${formatEur(event.amountEur)}.")
        }
        if (event.sourceDetail.isNotBlank()) {
            parts.add(event.sourceDetail.trim())
        }
        if (event.decision != null) {
            parts.add("Uma decisão é necessária antes do vencimento desta mensagem.")
        }
        if (parts.isEmpty()) {
            // Sem campo além da fonte: o corpo declara a origem em vez de
            // inventar relato. O detalhe real vive no ledger referenciado.
            parts.add("Registro originado do evento ${event.sourceKey}.")
        }
        return parts.joinToString(" ")
    }

    /** Euros em PT-BR (ver [PtBrFormat.eur]). */
    fun formatEur(amountEur: Long): String = PtBrFormat.eur(amountEur)

    // --------------------------------------------------------- adaptadores

    /**
     * Evento do ledger de temporada virando fonte de mensagem. O
     * coordenador decide quais eventos merecem caixa (nem todo jogo do
     * mundo é notícia para o treinador); aqui só o mapeamento é fixo.
     */
    fun fromSeasonEvent(
        event: SeasonEvent,
        clubName: String = "",
        competitionName: String = "",
    ): InboxSourceEvent {
        val kind = when (event.type) {
            SeasonEventType.MATCH_PLAYED,
            SeasonEventType.PLAYOFFS_STARTED,
            SeasonEventType.SEASON_COMPLETED,
            SeasonEventType.PROMOTION_RELEGATION,
            SeasonEventType.COMPETITION_SCHEDULED,
            -> MessageSourceKind.MATCH
            SeasonEventType.PRIZE_PAID -> MessageSourceKind.FINANCE
            SeasonEventType.CONTRACT_EXPIRED -> MessageSourceKind.MARKET
            SeasonEventType.ANNUAL_ROLLOVER -> MessageSourceKind.BOARD
        }
        val priority = when (event.type) {
            SeasonEventType.SEASON_COMPLETED,
            SeasonEventType.PROMOTION_RELEGATION,
            -> MessagePriority.HIGH
            SeasonEventType.COMPETITION_SCHEDULED,
            SeasonEventType.ANNUAL_ROLLOVER,
            -> MessagePriority.LOW
            else -> MessagePriority.NORMAL
        }
        return InboxSourceEvent(
            sourceKey = event.key,
            sourceKind = kind,
            epochDay = event.date.epochDay,
            clubId = event.clubId,
            competitionId = event.competitionId,
            clubName = clubName,
            competitionName = competitionName,
            sourceDetail = event.detail,
            amountEur = event.amountEur,
            priority = priority,
        )
    }

    /** Movimentação concluída de mercado virando fonte de mensagem. */
    fun fromTransferRecord(
        record: TransferRecord,
        playerName: String = "",
        fromClubName: String = "",
        toClubName: String = "",
    ): InboxSourceEvent {
        val detail = when (record.kind) {
            NegotiationKind.TRANSFER -> "Transferência concluída" +
                if (fromClubName.isNotBlank()) " de $fromClubName" else ""
            NegotiationKind.LOAN -> "Empréstimo concluído" +
                if (fromClubName.isNotBlank()) " de $fromClubName" else ""
            NegotiationKind.FREE_AGENT -> "Contratação de agente livre concluída"
            NegotiationKind.RENEWAL -> "Renovação de contrato concluída"
        }
        return InboxSourceEvent(
            sourceKey = "transfer:${record.epochDay}:${record.playerId.value}:" +
                "${record.fromClubId?.value ?: 0}:${record.toClubId.value}:${record.kind.name}",
            sourceKind = MessageSourceKind.MARKET,
            epochDay = record.epochDay,
            clubId = record.toClubId,
            playerId = record.playerId,
            clubName = toClubName,
            playerName = playerName,
            sourceDetail = detail + ".",
            amountEur = record.feeEur,
        )
    }

    /** Lançamento do ledger financeiro virando fonte de mensagem. */
    fun fromFinanceEntry(
        entry: FinanceLedgerEntry,
        clubName: String = "",
        playerName: String = "",
    ): InboxSourceEvent = InboxSourceEvent(
        sourceKey = entry.key,
        sourceKind = MessageSourceKind.FINANCE,
        epochDay = entry.epochDay,
        clubId = entry.clubId,
        playerId = entry.playerId,
        clubName = clubName,
        playerName = playerName,
        sourceDetail = entry.detail,
        amountEur = entry.amountEur,
    )

    // -------------------------------------------------------------- leitura

    /** Ordenação de exibição: decisão pendente e urgência primeiro, depois recentes. */
    fun visibleMessages(inbox: InboxState): List<InboxMessage> =
        inbox.messages.sortedWith(
            compareByDescending<InboxMessage> { it.hasPendingDecision }
                .thenByDescending { it.priority.rank }
                .thenByDescending { it.createdEpochDay }
                .thenBy { it.sourceKey },
        )

    fun markRead(inbox: InboxState, sourceKey: String): InboxState {
        if (inbox.messages.none { it.sourceKey == sourceKey }) return inbox
        return inbox.copy(
            messages = inbox.messages.map {
                if (it.sourceKey == sourceKey) it.copy(read = true) else it
            },
        )
    }

    fun markAllRead(inbox: InboxState): InboxState =
        inbox.copy(messages = inbox.messages.map { if (it.read) it else it.copy(read = true) })

    // -------------------------------------------------------------- decisão

    /**
     * Comando de decidir, validado antes de qualquer mudança: mensagem
     * inexistente, sem decisão, já resolvida/expirada, vencida ou opção
     * desconhecida devolvem erro tipado e a caixa original fica intacta
     * (o chamador nem recebe caixa nova). Vencimento é inclusivo.
     */
    fun decide(
        inbox: InboxState,
        sourceKey: String,
        optionId: String,
        currentEpochDay: Long,
    ): DecisionResult {
        val message = inbox.message(sourceKey)
            ?: return DecisionResult.Failure(DecisionError.MessageNotFound(sourceKey))
        val decision = message.decision
            ?: return DecisionResult.Failure(DecisionError.NoDecision(sourceKey))
        if (decision.status != MessageDecisionStatus.PENDING) {
            return DecisionResult.Failure(
                DecisionError.DecisionNotPending(sourceKey, decision.status),
            )
        }
        if (currentEpochDay > decision.expiresEpochDay) {
            return DecisionResult.Failure(
                DecisionError.DecisionExpired(
                    sourceKey = sourceKey,
                    expiresEpochDay = decision.expiresEpochDay,
                    currentEpochDay = currentEpochDay,
                ),
            )
        }
        val option = decision.option(optionId)
            ?: return DecisionResult.Failure(DecisionError.UnknownOption(sourceKey, optionId))
        val resolved = message.copy(
            read = true,
            decision = decision.copy(
                status = MessageDecisionStatus.RESOLVED,
                chosenOptionId = optionId,
                resolvedEpochDay = currentEpochDay,
            ),
        )
        return DecisionResult.Success(
            inbox = inbox.copy(
                messages = inbox.messages.map {
                    if (it.sourceKey == sourceKey) resolved else it
                },
            ),
            message = resolved,
            effects = option.effects,
        )
    }

    /**
     * Vence decisões pendentes cujo prazo passou, devolvendo a consequência
     * declarada de ignorar cada uma. Idempotente: decisão já expirada não
     * gera efeito de novo. A mensagem fica na caixa (auditável) até a poda.
     */
    fun processExpirations(inbox: InboxState, currentEpochDay: Long): ExpirationResult {
        val expired = mutableListOf<ExpiredDecision>()
        val messages = inbox.messages.map { message ->
            val decision = message.decision
            if (decision != null && decision.isPending &&
                currentEpochDay > decision.expiresEpochDay
            ) {
                expired.add(
                    ExpiredDecision(
                        sourceKey = message.sourceKey,
                        effects = decision.ignoredEffects,
                    ),
                )
                message.copy(
                    decision = decision.copy(
                        status = MessageDecisionStatus.EXPIRED,
                        resolvedEpochDay = currentEpochDay,
                    ),
                )
            } else {
                message
            }
        }
        return ExpirationResult(inbox = inbox.copy(messages = messages), expired = expired)
    }

    // -------------------------------------------------------------- retenção

    /**
     * Poda da caixa, nesta ordem:
     * 1. notícia expirada sem decisão pendente sai;
     * 2. se ainda passar de [maxRetained], saem as de menor prioridade e
     *    mais antigas (lidas antes de não lidas na mesma prioridade/dia).
     *
     * Decisão pendente **nunca** sai, nem expirada como notícia: ela só
     * deixa de ser pendente via [decide] ou [processExpirations], e aí a
     * poda seguinte pode removê-la. As chaves processadas têm teto
     * próprio ([InboxState.MAX_PROCESSED_SOURCE_KEYS]): chave de
     * mensagem retida nunca sai, o resto guarda as mais recentes.
     */
    fun prune(
        inbox: InboxState,
        currentEpochDay: Long,
        maxRetained: Int = InboxState.MAX_RETAINED_MESSAGES,
    ): InboxState {
        require(maxRetained >= 0) { "prune.maxRetained negativo: $maxRetained" }
        val alive = inbox.messages.filter {
            it.hasPendingDecision || !it.isExpiredOn(currentEpochDay)
        }
        if (alive.size <= maxRetained) {
            val capped = capProcessedKeys(inbox, alive)
            return if (alive.size == inbox.messages.size &&
                capped.processedSourceKeys.size == inbox.processedSourceKeys.size
            ) {
                inbox
            } else {
                capped.copy(messages = alive)
            }
        }
        val pending = alive.filter { it.hasPendingDecision }
        val removable = alive.filter { !it.hasPendingDecision }
        val slotsForRemovable = maxOf(0, maxRetained - pending.size)
        // Sobreviventes: maior prioridade, mais recentes, não lidas antes.
        val survivors = removable.sortedWith(
            compareByDescending<InboxMessage> { it.priority.rank }
                .thenByDescending { it.createdEpochDay }
                .thenBy { it.read }
                .thenBy { it.sourceKey },
        ).take(slotsForRemovable)
        val survivorKeys = (pending + survivors).map { it.sourceKey }.toSet()
        val retained = alive.filter { it.sourceKey in survivorKeys }
        return capProcessedKeys(inbox, retained).copy(messages = retained)
    }

    /** Teto das chaves processadas, sem perder chave de mensagem retida. */
    private fun capProcessedKeys(
        inbox: InboxState,
        retained: List<InboxMessage>,
    ): InboxState {
        val max = InboxState.MAX_PROCESSED_SOURCE_KEYS
        if (inbox.processedSourceKeys.size <= max) return inbox
        val retainedKeys = retained.map { it.sourceKey }.toSet()
        val others = inbox.processedSourceKeys.filter { it !in retainedKeys }
        val slots = maxOf(0, max - retainedKeys.size)
        return inbox.copy(
            processedSourceKeys = retainedKeys + others.takeLast(slots),
        )
    }
}
