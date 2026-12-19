package com.kaiser.promanager.core.model

/**
 * Caixa de entrada persistível: mensagens e notícias do treinador.
 *
 * Regra central, herdada do inventário do remaster ("notícias hardcoded"
 * foram descartadas): **nenhuma mensagem existe sem evento-fonte real**.
 * Toda [InboxMessage] carrega [InboxMessage.sourceKey] (a chave idempotente
 * do evento no ledger/mundo que a originou) e [InboxMessage.sourceKind]
 * (de que sistema o evento veio). O construtor recusa chave vazia e o
 * tipo é não-nulo por construção — não há caminho para criar notícia
 * inventada. Título e corpo são templates determinísticos sobre os dados
 * do evento-fonte (ver `MessageEngine`); este arquivo só guarda o estado.
 *
 * Datas são `epochDay` (dias desde 1970-01-01, o mesmo número de
 * `GameDate.epochDay`) para o pacote `model` não depender de `competition`,
 * no mesmo padrão de [FinanceLedgerEntry]. Dinheiro é `Long` em euros.
 *
 * Retenção: a caixa guarda no máximo [InboxState.MAX_RETAINED_MESSAGES]
 * mensagens após a poda do motor, **exceto** decisões pendentes, que nunca
 * são podadas (uma decisão esperando resposta não some por limite de
 * caixa). As chaves já processadas vivem em
 * [InboxState.processedSourceKeys] mesmo depois da poda, para a geração
 * continuar idempotente e uma notícia podada nunca renascer.
 */

/** De que sistema do mundo veio o evento-fonte da mensagem. */
enum class MessageSourceKind {
    /** Resultado, classificação, playoff, fim de temporada. */
    MATCH,

    /** Transferência, empréstimo, contrato, agente livre. */
    MARKET,

    /** Diretoria/presidente: objetivo, confiança, cobrança, aporte. */
    BOARD,

    /** Categoria de base: fornada, promoção, jovem em destaque. */
    ACADEMY,

    /** Lesão e retorno de lesão. */
    INJURY,

    /** Ledger financeiro: prêmio, folha, saúde financeira. */
    FINANCE,

    /** Emprego do treinador: proposta, demissão, contratação. */
    EMPLOYMENT,

    /** Pedido de decisão sem outro sistema dono (imprensa, vestiário). */
    DECISION,
}

/** Prioridade de leitura; [rank] maior = mais urgente na ordenação. */
enum class MessagePriority(val rank: Int) {
    LOW(0),
    NORMAL(1),
    HIGH(2),
    URGENT(3),
}

/** Que tipo de decisão a mensagem pede, quando pede. */
enum class MessageDecisionKind {
    /** Promessa de minutos/papel a um jogador. */
    PLAYER_PROMISE,

    /** Resposta à diretoria/presidente. */
    BOARD_RESPONSE,

    /** Resposta à imprensa. */
    PRESS_RESPONSE,

    /** Aceitar/recusar proposta de emprego de outro clube. */
    JOB_OFFER,
}

enum class MessageDecisionStatus {
    PENDING,
    RESOLVED,
    EXPIRED,
}

/**
 * Efeito estruturado e auditável de uma decisão (ou de ignorá-la).
 *
 * O motor de mensagens **não aplica** o efeito no mundo: ele devolve a
 * lista para o coordenador aplicar nos donos certos (moral no
 * `PeopleEngine`, confiança em [ClubCareerState.boardConfidence], promessa
 * em [PlayerCareerState.promisedMinutesPerMatch], emprego em
 * [CareerState.currentClubId] via mercado de treinadores). Assim a decisão
 * tem consequência legível sem a caixa de entrada virar escritora de
 * estado alheio.
 */
enum class MessageEffectKind {
    /** [MessageEffect.delta] aplicado à moral do jogador (0..100). */
    PLAYER_MORALE,

    /** [MessageEffect.delta] aplicado à moral do clube/vestiário. */
    CLUB_MORALE,

    /** [MessageEffect.delta] aplicado à confiança da diretoria. */
    BOARD_CONFIDENCE,

    /** Promessa de [MessageEffect.minutesPerMatch] minutos por jogo. */
    PROMISE_MINUTES,

    /** Aceitar o emprego do clube referenciado (proposta [MessageEffect.offerId]). */
    ACCEPT_JOB,

    /** Recusar o emprego do clube referenciado (proposta [MessageEffect.offerId]). */
    DECLINE_JOB,
}

data class MessageEffect(
    val kind: MessageEffectKind,
    /** Delta assinado para efeitos de moral/confiança; 0 nos demais. */
    val delta: Int = 0,
    val playerId: PlayerId? = null,
    val clubId: ClubId? = null,
    /** Só para [MessageEffectKind.PROMISE_MINUTES]: 0..90. */
    val minutesPerMatch: Int? = null,
    /** Só para aceite/recusa de emprego: ID da proposta no mercado de treinadores. */
    val offerId: String? = null,
) {
    init {
        require(delta in -100..100) { "MessageEffect.delta fora de -100..100: $delta" }
        when (kind) {
            MessageEffectKind.PLAYER_MORALE -> {
                require(playerId != null) { "MessageEffect PLAYER_MORALE sem jogador" }
                require(delta != 0) { "MessageEffect PLAYER_MORALE com delta zero" }
            }
            MessageEffectKind.CLUB_MORALE, MessageEffectKind.BOARD_CONFIDENCE -> {
                require(clubId != null) { "MessageEffect $kind sem clube" }
                require(delta != 0) { "MessageEffect $kind com delta zero" }
            }
            MessageEffectKind.PROMISE_MINUTES -> {
                require(playerId != null) { "MessageEffect PROMISE_MINUTES sem jogador" }
                require(minutesPerMatch != null && minutesPerMatch in 0..90) {
                    "MessageEffect PROMISE_MINUTES fora de 0..90: $minutesPerMatch"
                }
            }
            MessageEffectKind.ACCEPT_JOB, MessageEffectKind.DECLINE_JOB -> {
                require(clubId != null) { "MessageEffect $kind sem clube" }
                require(!offerId.isNullOrBlank()) { "MessageEffect $kind sem offerId" }
            }
        }
    }
}

/**
 * Uma opção de decisão. Toda opção carrega pelo menos um efeito: decisão
 * sem consequência não é decisão, é enfeite — e enfeite foi o que o
 * inventário mandou descartar.
 */
data class MessageDecisionOption(
    val id: String,
    val label: String,
    val effects: List<MessageEffect>,
) {
    init {
        require(id.isNotBlank()) { "MessageDecisionOption.id vazio" }
        require(label.isNotBlank()) { "MessageDecisionOption.label vazio" }
        require(effects.isNotEmpty()) {
            "MessageDecisionOption sem efeito (decisão precisa ter consequência): $id"
        }
    }
}

/**
 * Decisão pedida por uma mensagem.
 *
 * [expiresEpochDay] é inclusivo: decidir **no** dia do vencimento vale;
 * depois dele o motor recusa e a consequência de ignorar
 * ([ignoredEffects]) é a que vale. Ignorar também é uma escolha com preço
 * declarado, nunca um vazio.
 */
data class MessageDecision(
    val kind: MessageDecisionKind,
    val options: List<MessageDecisionOption>,
    val expiresEpochDay: Long,
    /** Consequência declarada de deixar a decisão expirar sem resposta. */
    val ignoredEffects: List<MessageEffect> = emptyList(),
    val status: MessageDecisionStatus = MessageDecisionStatus.PENDING,
    val chosenOptionId: String? = null,
    /** Dia da resolução ou da expiração; `null` enquanto pendente. */
    val resolvedEpochDay: Long? = null,
) {
    init {
        require(options.size >= 2) {
            "MessageDecision precisa de pelo menos 2 opções: ${options.size}"
        }
        require(options.map { it.id }.distinct().size == options.size) {
            "MessageDecision com IDs de opção duplicados"
        }
        when (status) {
            MessageDecisionStatus.PENDING -> {
                require(chosenOptionId == null && resolvedEpochDay == null) {
                    "MessageDecision pendente com resolução registrada"
                }
            }
            MessageDecisionStatus.RESOLVED -> {
                require(chosenOptionId != null && options.any { it.id == chosenOptionId }) {
                    "MessageDecision resolvida com opção desconhecida: $chosenOptionId"
                }
                require(resolvedEpochDay != null && resolvedEpochDay <= expiresEpochDay) {
                    "MessageDecision resolvida depois do vencimento"
                }
            }
            MessageDecisionStatus.EXPIRED -> {
                require(chosenOptionId == null) {
                    "MessageDecision expirada com opção escolhida"
                }
                require(resolvedEpochDay != null && resolvedEpochDay > expiresEpochDay) {
                    "MessageDecision expirada sem dia posterior ao vencimento"
                }
            }
        }
    }

    val isPending: Boolean get() = status == MessageDecisionStatus.PENDING

    fun option(optionId: String): MessageDecisionOption? =
        options.firstOrNull { it.id == optionId }
}

/**
 * Uma mensagem/notícia da caixa de entrada.
 *
 * [sourceKey] é a identidade: é a chave do evento-fonte (ledger de
 * temporada, ledger financeiro, movimentação de mercado, proposta de
 * emprego...) e também a trava de idempotência da geração. Referências a
 * clube/jogador/competição vêm do evento-fonte quando existem; a UI navega
 * por elas em vez de parsear texto.
 */
data class InboxMessage(
    /** Chave do evento-fonte real que gerou a mensagem. Nunca vazia. */
    val sourceKey: String,
    val sourceKind: MessageSourceKind,
    val title: String,
    val body: String,
    val createdEpochDay: Long,
    /** Último dia (inclusivo) em que a notícia é corrente; depois pode ser podada. */
    val expiresEpochDay: Long,
    val priority: MessagePriority = MessagePriority.NORMAL,
    val read: Boolean = false,
    val clubId: ClubId? = null,
    val playerId: PlayerId? = null,
    val competitionId: CompetitionId? = null,
    /** Valor do evento-fonte em euros, quando o evento tem valor (assinado). */
    val amountEur: Long = 0L,
    val decision: MessageDecision? = null,
) {
    init {
        require(sourceKey.isNotBlank()) {
            "InboxMessage sem fonte: sourceKey vazia (notícia inventada é proibida)"
        }
        require(title.isNotBlank()) { "InboxMessage.title vazio (fonte=$sourceKey)" }
        require(body.isNotBlank()) { "InboxMessage.body vazio (fonte=$sourceKey)" }
        require(expiresEpochDay >= createdEpochDay) {
            "InboxMessage expira antes de nascer (fonte=$sourceKey)"
        }
        if (decision != null) {
            require(decision.expiresEpochDay >= createdEpochDay) {
                "InboxMessage: decisão vencida antes da mensagem (fonte=$sourceKey)"
            }
            require(decision.expiresEpochDay <= expiresEpochDay) {
                "InboxMessage: decisão vence depois da mensagem (fonte=$sourceKey)"
            }
        }
    }

    /** Decisão ainda esperando resposta (nunca podada pela retenção). */
    val hasPendingDecision: Boolean get() = decision?.isPending == true

    /** Expirada como notícia corrente no dia dado (vencimento inclusivo). */
    fun isExpiredOn(epochDay: Long): Boolean = epochDay > expiresEpochDay
}

/**
 * A caixa de entrada inteira, persistível junto da carreira.
 *
 * [processedSourceKeys] é a memória de idempotência: contém toda fonte já
 * transformada em mensagem, inclusive as já podadas. Sem isso, podar a
 * caixa faria a mesma notícia renascer na próxima geração.
 */
data class InboxState(
    val messages: List<InboxMessage> = emptyList(),
    val processedSourceKeys: Set<String> = messages.map { it.sourceKey }.toSet(),
) {
    init {
        messagesCache.check2(
            messages, messages.size,
            processedSourceKeys, processedSourceKeys.size,
        ) {
            requireDistinctBy(messages, { "InboxState com sourceKey duplicada" }) {
                it.sourceKey
            }
            for (message in messages) {
                require(message.sourceKey in processedSourceKeys) {
                    "InboxState: mensagem fora de processedSourceKeys"
                }
            }
            require(processedSourceKeys.none { it.isBlank() }) {
                "InboxState com sourceKey vazia em processedSourceKeys"
            }
        }
    }

    val unreadCount: Int get() = messages.count { !it.read }

    val pendingDecisionCount: Int get() = messages.count { it.hasPendingDecision }

    fun message(sourceKey: String): InboxMessage? =
        messages.firstOrNull { it.sourceKey == sourceKey }

    companion object {
        private val messagesCache = ValidationCache()

        /**
         * Limite documentado de retenção da caixa: após a poda ficam no
         * máximo estas mensagens, **mais** qualquer decisão pendente (que
         * nunca é podada, mesmo que isso passe do limite).
         */
        const val MAX_RETAINED_MESSAGES: Int = 300

        /**
         * Teto da memória de idempotência da caixa. Chave de mensagem
         * retida nunca sai; chave de notícia já podada sai depois desta
         * janela — a geração só lê eventos recentes (desde o último dia
         * processado), então fonte antiga podada não renasce.
         */
        const val MAX_PROCESSED_SOURCE_KEYS: Int = 5_000
    }
}
