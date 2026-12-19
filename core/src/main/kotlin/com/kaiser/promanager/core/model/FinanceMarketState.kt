package com.kaiser.promanager.core.model

/**
 * Estado de finanças e mercado que vive no save da carreira.
 *
 * Ledger único: todo euro que entra ou sai de um clube passa por uma
 * [FinanceLedgerEntry] com chave idempotente e saldo resultante. O saldo
 * em [ClubCareerState.balanceEur] é a leitura corrente desse ledger,
 * nunca um número ajustado por fora. Caixa negativo é estado legítimo e
 * visível, com escada de consequências — nunca escondido por clamp.
 *
 * Datas aqui são `epochDay` (dias desde 1970-01-01, o mesmo número de
 * `GameDate.epochDay`) para o pacote `model` não depender de `competition`.
 */

enum class FinanceEntryType {
    OPENING_BALANCE,
    TICKET_INCOME,
    SPONSOR_INCOME,
    PRIZE_INCOME,
    TRANSFER_FEE_PAID,
    TRANSFER_FEE_RECEIVED,
    INSTALLMENT_PAID,
    INSTALLMENT_RECEIVED,
    LOAN_FEE_PAID,
    LOAN_FEE_RECEIVED,
    SIGNING_BONUS_PAID,
    SELL_ON_PAID,
    SELL_ON_RECEIVED,
    WAGES_PAID,
    OPERATING_COSTS,
    BOARD_INJECTION,
    BOARD_LOAN_REPAYMENT,
    NEGOTIATION_RESERVED,
    NEGOTIATION_RESERVATION_RELEASED,
    ACADEMY_COSTS,
    SCOUT_WAGES,
    STAFF_WAGES,
}

/**
 * Um lançamento do ledger financeiro. [amountEur] é assinado: positivo
 * entra, negativo sai. Reservas de negociação têm valor 0 no caixa (o
 * dinheiro reservado é orçamento comprometido, não gasto) e guardam o
 * valor reservado em [reservedEur].
 */
data class FinanceLedgerEntry(
    /** Chave única e idempotente (ex.: "wages:12:2026-08-03"). */
    val key: String,
    val epochDay: Long,
    val clubId: ClubId,
    val type: FinanceEntryType,
    val amountEur: Long,
    /** Saldo do clube imediatamente depois deste lançamento. */
    val balanceAfterEur: Long,
    /** Orçamento de transferência reservado/liberado (só reservas). */
    val reservedEur: Long = 0L,
    val counterpartyClubId: ClubId? = null,
    val playerId: PlayerId? = null,
    val detail: String = "",
) {
    init {
        require(key.isNotBlank()) { "FinanceLedgerEntry.key vazia" }
        require(reservedEur >= 0L) { "FinanceLedgerEntry.reservedEur negativo: $reservedEur" }
    }
}

/** Saúde financeira derivada do caixa e dos compromissos do clube. */
enum class FinancialHealth {
    HEALTHY,
    WATCH,
    RESTRICTED,
    CRISIS,
    ADMINISTRATION,
    ;

    /** Pode pagar taxa de transferência neste nível? */
    val canPayTransferFees: Boolean
        get() = this == HEALTHY || this == WATCH

    /** Pode aumentar a folha salarial neste nível? */
    val canIncreaseWageBill: Boolean
        get() = this != CRISIS && this != ADMINISTRATION
}

/**
 * Orçamentos e receitas recorrentes do clube. Orçamento de transferência
 * e teto de folha são separados e coerentes: contratar cobra os dois
 * (taxa no orçamento, salário na margem da folha), sempre.
 */
data class ClubFinanceState(
    /** Orçamento de transferência da temporada corrente. */
    val transferBudgetEur: Long = 0L,
    /** Teto da folha salarial semanal. */
    val wageBudgetWeeklyEur: Long = 0L,
    /** Receita semanal de patrocínio. */
    val sponsorWeeklyIncomeEur: Long = 0L,
    /** Preço médio do ingresso, para receita de bilheteria. */
    val ticketPriceEur: Long = 0L,
    /** Custo operacional semanal (estrutura, viagens, base). */
    val operatingCostWeeklyEur: Long = 0L,
    /** Taxas pagas na temporada corrente (para leitura e auditoria). */
    val seasonTransferSpendEur: Long = 0L,
    /** Taxas recebidas na temporada corrente. */
    val seasonTransferIncomeEur: Long = 0L,
    /** Último nível de saúde aplicado (para detectar mudança de escada). */
    val health: FinancialHealth = FinancialHealth.HEALTHY,
    /** Temporada do último aporte da diretoria (um por temporada). */
    val lastBoardInjectionSeasonYear: Int = 0,
) {
    init {
        require(transferBudgetEur >= 0L) { "ClubFinanceState.transferBudgetEur negativo" }
        require(wageBudgetWeeklyEur >= 0L) { "ClubFinanceState.wageBudgetWeeklyEur negativo" }
        require(sponsorWeeklyIncomeEur >= 0L) { "ClubFinanceState.sponsorWeeklyIncomeEur negativo" }
        require(ticketPriceEur >= 0L) { "ClubFinanceState.ticketPriceEur negativo" }
        require(operatingCostWeeklyEur >= 0L) { "ClubFinanceState.operatingCostWeeklyEur negativo" }
        require(seasonTransferSpendEur >= 0L) { "ClubFinanceState.seasonTransferSpendEur negativo" }
        require(seasonTransferIncomeEur >= 0L) { "ClubFinanceState.seasonTransferIncomeEur negativo" }
    }
}

enum class NegotiationKind {
    TRANSFER,
    LOAN,
    FREE_AGENT,
    RENEWAL,
}

enum class NegotiationStatus {
    OPEN,
    COUNTERED,
    ACCEPTED,
    REJECTED,
    EXPIRED,
    WITHDRAWN,
    COMPLETED,
    ;

    val isActive: Boolean
        get() = this == OPEN || this == COUNTERED || this == ACCEPTED
}

/**
 * Termos completos de uma proposta. Parcelamento é executado como
 * negociado: [upfrontEur] agora e [installmentCount] parcelas de
 * [installmentEur] nas datas combinadas; a soma fecha a taxa.
 */
data class NegotiationTerms(
    val feeEur: Long = 0L,
    val upfrontEur: Long = 0L,
    val installmentCount: Int = 0,
    val installmentEur: Long = 0L,
    /** Meses entre parcelas (ex.: 12 = anual). */
    val installmentIntervalMonths: Int = 12,
    val weeklyWageEur: Long = 0L,
    /** Anos de contrato oferecidos (transferência/livre/renovação). */
    val contractYears: Int = 0,
    val signingBonusEur: Long = 0L,
    val releaseClauseEur: Long? = null,
    /** Percentual de venda futura para o clube vendedor, 0..50. */
    val sellOnPercent: Int = 0,
    /** Empréstimo: percentual do salário pago por quem recebe. */
    val loanWageSharePercent: Int = 100,
    val loanBuyOptionEur: Long? = null,
    val loanBuyObligationMinutes: Int? = null,
    val loanRecallAllowed: Boolean = false,
) {
    init {
        require(feeEur >= 0L) { "NegotiationTerms.feeEur negativo: $feeEur" }
        require(upfrontEur in 0L..feeEur) {
            "NegotiationTerms.upfrontEur fora de 0..feeEur: $upfrontEur"
        }
        require(installmentCount >= 0) {
            "NegotiationTerms.installmentCount negativo: $installmentCount"
        }
        require(installmentEur >= 0L) {
            "NegotiationTerms.installmentEur negativo: $installmentEur"
        }
        require(installmentIntervalMonths >= 1) {
            "NegotiationTerms.installmentIntervalMonths deve ser >= 1"
        }
        require(weeklyWageEur >= 0L) { "NegotiationTerms.weeklyWageEur negativo" }
        require(contractYears >= 0) { "NegotiationTerms.contractYears negativo" }
        require(signingBonusEur >= 0L) { "NegotiationTerms.signingBonusEur negativo" }
        if (releaseClauseEur != null) {
            require(releaseClauseEur >= 0L) { "NegotiationTerms.releaseClauseEur negativa" }
        }
        require(sellOnPercent in 0..50) {
            "NegotiationTerms.sellOnPercent fora de 0..50: $sellOnPercent"
        }
        require(loanWageSharePercent in 0..100) {
            "NegotiationTerms.loanWageSharePercent fora de 0..100: $loanWageSharePercent"
        }
        if (loanBuyOptionEur != null) {
            require(loanBuyOptionEur >= 0L) { "NegotiationTerms.loanBuyOptionEur negativo" }
        }
        // A soma do parcelamento fecha a taxa, sem euro perdido nem criado.
        require(upfrontEur + installmentCount.toLong() * installmentEur == feeEur) {
            "NegotiationTerms: entrada + parcelas != taxa " +
                "($upfrontEur + $installmentCount x $installmentEur != $feeEur)"
        }
    }

    /** Custo total plurianual para o comprador: taxa + bônus + salários. */
    fun totalCostEur(): Long =
        feeEur + signingBonusEur + weeklyWageEur * 52L * contractYears.toLong()
}

/** Uma proposta registrada no histórico da negociação (memória). */
data class OfferRecord(
    val epochDay: Long,
    val fromClubId: ClubId,
    val terms: NegotiationTerms,
    /** Resposta legível: "aberta", "contraproposta", "aceita", "recusada"... */
    val response: String,
) {
    init {
        require(response.isNotBlank()) { "OfferRecord.response vazia" }
    }
}

/**
 * Negociação como máquina de estados com memória. Dinheiro da proposta
 * vigente fica reservado no orçamento do comprador enquanto ela estiver
 * ativa; aceitar executa (ou fica ACCEPTED com [failureReason] e tenta
 * de novo a cada dia — nunca preso em silêncio como no jogo atual).
 */
data class NegotiationState(
    val id: Long,
    val kind: NegotiationKind,
    val playerId: PlayerId,
    val buyerClubId: ClubId,
    /** Clube vendedor/dono; `null` em agente livre. Na renovação, o próprio clube. */
    val sellerClubId: ClubId?,
    val status: NegotiationStatus = NegotiationStatus.OPEN,
    val terms: NegotiationTerms,
    val openedEpochDay: Long,
    /** Expira se ninguém responder até este dia. */
    val expiresEpochDay: Long,
    /** Quem fez a última proposta (o outro lado responde). */
    val lastOfferFromClubId: ClubId,
    val history: List<OfferRecord> = emptyList(),
    /** Por que a execução de um aceite ainda não aconteceu, se for o caso. */
    val failureReason: String = "",
) {
    init {
        require(id > 0L) { "NegotiationState.id deve ser positivo: $id" }
        require(expiresEpochDay >= openedEpochDay) {
            "NegotiationState: expiração antes da abertura"
        }
        if (kind != NegotiationKind.RENEWAL) {
            require(buyerClubId != sellerClubId) {
                "NegotiationState: comprador igual ao vendedor fora de renovação"
            }
        }
    }
}

/** Parcela futura de uma transferência já executada. Paga na data, sempre. */
data class InstallmentState(
    val id: Long,
    val negotiationId: Long,
    val playerId: PlayerId,
    val payerClubId: ClubId,
    val receiverClubId: ClubId,
    val amountEur: Long,
    val dueEpochDay: Long,
    val paidEpochDay: Long? = null,
) {
    init {
        require(id > 0L) { "InstallmentState.id deve ser positivo: $id" }
        require(amountEur > 0L) { "InstallmentState.amountEur deve ser positivo: $amountEur" }
    }

    val isPaid: Boolean get() = paidEpochDay != null
}

/** Movimentação concluída, para feed de mercado e auditoria. */
data class TransferRecord(
    val epochDay: Long,
    val kind: NegotiationKind,
    val playerId: PlayerId,
    val fromClubId: ClubId?,
    val toClubId: ClubId,
    val feeEur: Long,
    val weeklyWageEur: Long,
) {
    init {
        require(feeEur >= 0L) { "TransferRecord.feeEur negativo: $feeEur" }
        require(weeklyWageEur >= 0L) { "TransferRecord.weeklyWageEur negativo" }
    }
}

/** Estado inteiro do mercado dentro do save. */
data class MarketState(
    val negotiations: List<NegotiationState> = emptyList(),
    val installments: List<InstallmentState> = emptyList(),
    val history: List<TransferRecord> = emptyList(),
    val nextNegotiationId: Long = 1L,
    val nextInstallmentId: Long = 1L,
    /** Último dia em que o mercado do mundo foi processado (idempotência). */
    val lastProcessedEpochDay: Long = Long.MIN_VALUE,
) {
    init {
        negotiationsCache.check(negotiations, negotiations.size) {
            requireDistinctBy(
                negotiations,
                { "MarketState: negociações com IDs duplicados" },
            ) { it.id }
        }
        installmentsCache.check(installments, installments.size) {
            requireDistinctBy(
                installments,
                { "MarketState: parcelas com IDs duplicados" },
            ) { it.id }
        }
        require(nextNegotiationId > 0L) { "MarketState.nextNegotiationId deve ser positivo" }
        require(nextInstallmentId > 0L) { "MarketState.nextInstallmentId deve ser positivo" }
    }

    internal companion object {
        private val negotiationsCache = ValidationCache()
        private val installmentsCache = ValidationCache()

        /**
         * Marca a lista como já validada (IDs distintos) sem varrer de
         * novo. Só para lista derivada de uma já validada substituindo
         * uma negociação pelo mesmo ID ou podando entradas — distinct
         * é preservado por construção.
         */
        internal fun markNegotiationsValidated(
            negotiations: List<NegotiationState>,
        ) {
            negotiationsCache.markValidated(negotiations, negotiations.size)
        }

        /** Idem para parcelas: substituição pelo mesmo ID ou poda. */
        internal fun markInstallmentsValidated(
            installments: List<InstallmentState>,
        ) {
            installmentsCache.markValidated(installments, installments.size)
        }
    }

    fun activeNegotiationFor(playerId: PlayerId, buyerClubId: ClubId): NegotiationState? =
        negotiations.firstOrNull {
            it.playerId == playerId && it.buyerClubId == buyerClubId && it.status.isActive
        }
}
