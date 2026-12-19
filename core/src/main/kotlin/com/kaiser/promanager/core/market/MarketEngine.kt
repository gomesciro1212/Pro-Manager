package com.kaiser.promanager.core.market

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.InstallmentState
import com.kaiser.promanager.core.model.LoanState
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.OfferRecord
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TransferRecord
import com.kaiser.promanager.core.rng.RngStream
import kotlin.math.max
import kotlin.math.min

/**
 * Mercado e contratos: negociação como máquina de estados com memória,
 * dinheiro reservado, execução completa (parcelas, sell-on, cláusula,
 * empréstimo com retorno/recall/opção) e IA do mundo com ritmo de janela.
 *
 * Invariantes que valem para jogador e CPU, em todos os caminhos
 * (abertura, contraproposta do comprador, aceite/execução, renovação e IA —
 * a IA só chama [openNegotiation], nunca escreve estado direto):
 *
 * - transferência/empréstimo só com janela aberta; agente livre e renovação
 *   podem fora da janela;
 * - orçamento de transferência disponível cobre taxa + bônus (a reserva da
 *   própria negociação não bloqueia a si mesma);
 * - margem salarial cobre o aumento de folha (descontando a fatia que o
 *   comprador já pagava por um emprestado que ele compra em definitivo);
 * - elenco profissional do comprador não passa de [MAX_SQUAD_SIZE] e o do
 *   vendedor não cai abaixo de [MIN_SQUAD_SIZE] por causa da saída —
 *   empréstimo conta nos dois lados pelo elenco profissional: quem recebe ganha
 *   um jogador no elenco, quem empresta perde um enquanto durar;
 * - saúde financeira permite: taxa/bônus exigem
 *   `FinancialHealth.canPayTransferFees`, aumento de folha exige
 *   `canIncreaseWageBill`;
 * - contrato de 1 a 5 anos, salário positivo, cláusula positiva se existir.
 *
 * Aceite nunca fica preso em silêncio: se a execução não passa na
 * validação no momento do aceite (janela fechou, orçamento foi consumido,
 * elenco encheu), a negociação fica `ACCEPTED` com `failureReason` legível
 * e [processDay] tenta de novo todo dia até executar ou expirar.
 *
 * Vendedor CPU responde na abertura e na contraproposta do comprador
 * comparando a taxa com o preço pedido de [PlayerValuation]; vendedor que
 * é o clube do treinador fica `OPEN` esperando o usuário — exceto cláusula
 * de rescisão atingida, que força o aceite de qualquer vendedor, inclusive
 * o do usuário (é para isso que a cláusula existe). Comprador CPU também
 * responde contraproposta do vendedor (aceita, contrapropõe ou desiste),
 * seja na chamada ou no [processDay] seguinte.
 *
 * O jogador tem voz: aceita ou recusa por salário relativo, papel
 * projetado, reputação do comprador, moral e duração. Recusa do jogador
 * encerra a negociação como `REJECTED`, com o motivo no histórico.
 */
object MarketEngine {

    sealed interface MarketResult {
        data class Success(val career: CareerState, val negotiationId: Long? = null) : MarketResult
        data class Failure(val reason: String) : MarketResult
    }

    /** Teto do elenco profissional de um clube (YOUTH não ocupa vaga). */
    const val MAX_SQUAD_SIZE: Int = 28

    /** Piso do elenco profissional: ninguém vende/empresta abaixo disto. */
    const val MIN_SQUAD_SIZE: Int = 18

    private const val SUMMER_EXPIRY_DAYS: Int = 14
    private const val JANUARY_EXPIRY_DAYS: Int = 7

    /** Revisão de renovações da CPU: cada clube é revisto 1x por semana. */
    const val AI_RENEWAL_REVIEW_PERIOD_DAYS: Long = 7L

    /** Teto de renovações tentadas por clube em cada revisão semanal. */
    const val AI_RENEWAL_MAX_PER_REVIEW: Int = 2

    /** Dias sem nova tentativa após uma renovação recusada/expirada. */
    const val AI_RENEWAL_RETRY_COOLDOWN_DAYS: Long = 90L

    /**
     * Janela universal vigente na data: verão de 1º de julho a 1º de
     * setembro (inclusive), janeiro de 1 a 31. Fora disso, `null`.
     */
    fun windowAt(date: GameDate): String? = when {
        date.month == 7 || date.month == 8 -> "SUMMER"
        date.month == 9 && date.day == 1 -> "SUMMER"
        date.month == 1 -> "JANUARY"
        else -> null
    }

    // ==================================================================
    // Abertura, contraproposta, aceite, recusa, desistência, renovação
    // ==================================================================

    /**
     * Abre uma negociação do [buyerClubId] pelo jogador, já validada e com
     * o dinheiro reservado no orçamento do comprador.
     *
     * O vendedor é derivado do estado: dono do contrato (clube de origem,
     * se emprestado) em transferência/empréstimo, `null` em agente livre,
     * o próprio clube em renovação. Comprar em definitivo um jogador que
     * está emprestado ao comprador (exercer a opção) é uma transferência
     * comum com vendedor = clube de origem.
     *
     * Resposta imediata: vendedor CPU aceita/contrapropõe/recusa; agente
     * livre e renovação vão direto à decisão do jogador; vendedor do
     * usuário espera (`OPEN`), salvo cláusula atingida.
     */
    fun openNegotiation(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        kind: NegotiationKind,
        playerId: PlayerId,
        buyerClubId: ClubId,
        terms: NegotiationTerms,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
    ): MarketResult {
        val player = career.players[playerId]
            ?: return MarketResult.Failure("Jogador desconhecido na carreira.")
        if (playerBases[playerId] == null) {
            return MarketResult.Failure("Base do jogador desconhecida.")
        }
        if (career.clubs[buyerClubId] == null) {
            return MarketResult.Failure("Clube comprador desconhecido.")
        }
        val sellerClubId = when (kind) {
            NegotiationKind.FREE_AGENT -> null
            NegotiationKind.RENEWAL -> buyerClubId
            NegotiationKind.TRANSFER, NegotiationKind.LOAN -> ownerClubId(player)
        }
        if (career.market.activeNegotiationFor(playerId, buyerClubId) != null) {
            return MarketResult.Failure(
                "Já existe negociação ativa deste clube pelo jogador; use contraproposta.",
            )
        }
        val invalid = validateDeal(
            career, date, seasonYear, kind, player, buyerClubId, sellerClubId, terms,
            excludeReservedEur = 0L, checkBuyerEconomics = true,
        )
        if (invalid != null) return MarketResult.Failure(invalid)

        val negotiation = NegotiationState(
            id = career.market.nextNegotiationId,
            kind = kind,
            playerId = playerId,
            buyerClubId = buyerClubId,
            sellerClubId = sellerClubId,
            status = NegotiationStatus.OPEN,
            terms = terms,
            openedEpochDay = date.epochDay,
            expiresEpochDay = date.plusDays(expiryDays(date)).epochDay,
            lastOfferFromClubId = buyerClubId,
            history = listOf(OfferRecord(date.epochDay, buyerClubId, terms, "proposta aberta")),
        )
        var result = career.copy(
            market = career.market.copy(
                negotiations = career.market.negotiations + negotiation,
                nextNegotiationId = career.market.nextNegotiationId + 1L,
            ),
        )
        result = reservePost(result, date, negotiation, "open")

        result = when (kind) {
            NegotiationKind.FREE_AGENT, NegotiationKind.RENEWAL ->
                acceptInternal(result, date, seasonYear, negotiation.id, buyerClubId, playerBases, clubBases)
            NegotiationKind.TRANSFER, NegotiationKind.LOAN -> {
                val clause = player.contract?.releaseClauseEur
                when {
                    kind == NegotiationKind.TRANSFER && clause != null && terms.feeEur >= clause ->
                        acceptInternal(
                            result, date, seasonYear, negotiation.id,
                            requireNotNull(sellerClubId), playerBases, clubBases,
                            acceptanceNote = "cláusula de rescisão atingida: aceite forçado do vendedor",
                        )
                    sellerClubId == career.currentClubId -> result
                    else -> cpuSellerResponse(result, date, seasonYear, negotiation.id, playerBases, clubBases)
                }
            }
        }
        return MarketResult.Success(result, negotiation.id)
    }

    /**
     * Contraproposta de quem **não** fez a última oferta. Contraproposta do
     * comprador passa pela validação completa e atualiza a reserva;
     * contraproposta do vendedor é um pedido (valida estrutura, janela e
     * elencos, mas não o bolso do comprador — quem decide se cabe é o
     * aceite). A resposta da CPU do outro lado vem na mesma chamada.
     */
    fun counterOffer(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        negotiationId: Long,
        fromClubId: ClubId,
        terms: NegotiationTerms,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
    ): MarketResult {
        val negotiation = findNegotiation(career, negotiationId)
            ?: return MarketResult.Failure("Negociação desconhecida.")
        if (negotiation.status != NegotiationStatus.OPEN &&
            negotiation.status != NegotiationStatus.COUNTERED
        ) {
            return MarketResult.Failure("Negociação não está aberta para contraproposta.")
        }
        val sellerClubId = negotiation.sellerClubId
        if (fromClubId != negotiation.buyerClubId && fromClubId != sellerClubId) {
            return MarketResult.Failure("Clube não é parte da negociação.")
        }
        if (fromClubId == negotiation.lastOfferFromClubId) {
            return MarketResult.Failure("Quem fez a última proposta aguarda a resposta do outro lado.")
        }
        val player = career.players[negotiation.playerId]
            ?: return MarketResult.Failure("Jogador desconhecido na carreira.")
        val fromBuyer = fromClubId == negotiation.buyerClubId
        val invalid = validateDeal(
            career, date, seasonYear, negotiation.kind, player,
            negotiation.buyerClubId, sellerClubId, terms,
            excludeReservedEur = FinanceEngine.reservedByNegotiationEur(negotiation),
            checkBuyerEconomics = fromBuyer,
        )
        if (invalid != null) return MarketResult.Failure(invalid)

        val oldReserved = FinanceEngine.reservedByNegotiationEur(negotiation)
        val updated = negotiation.copy(
            status = NegotiationStatus.COUNTERED,
            terms = terms,
            lastOfferFromClubId = fromClubId,
            expiresEpochDay = max(
                negotiation.expiresEpochDay,
                date.plusDays(expiryDays(date)).epochDay,
            ),
            history = negotiation.history + OfferRecord(
                date.epochDay, fromClubId, terms, "contraproposta",
            ),
        )
        var result = updateNegotiation(career, updated)
        if (fromBuyer) {
            val seq = "counter-${updated.history.size}"
            result = releasePost(result, date, negotiation, oldReserved, seq)
            result = reservePost(result, date, updated, seq)
        }

        val clause = player.contract?.releaseClauseEur
        result = when {
            negotiation.kind == NegotiationKind.TRANSFER &&
                clause != null && terms.feeEur >= clause && fromBuyer ->
                acceptInternal(
                    result, date, seasonYear, negotiationId,
                    requireNotNull(sellerClubId), playerBases, clubBases,
                    acceptanceNote = "cláusula de rescisão atingida: aceite forçado do vendedor",
                )
            fromBuyer && sellerClubId != null && sellerClubId != career.currentClubId ->
                cpuSellerResponse(result, date, seasonYear, negotiationId, playerBases, clubBases)
            !fromBuyer && negotiation.buyerClubId != career.currentClubId ->
                cpuBuyerResponse(result, date, seasonYear, negotiationId, playerBases, clubBases)
            else -> result
        }
        return MarketResult.Success(result, negotiationId)
    }

    /**
     * Aceite de quem não fez a última oferta (vendedor aceita a proposta do
     * comprador; comprador aceita a contraproposta do vendedor). Executa na
     * mesma chamada se janela e validações permitirem e o jogador aceitar;
     * se a execução não passar, fica `ACCEPTED` com `failureReason` para o
     * [processDay] tentar de novo. Recusa do jogador encerra como
     * `REJECTED`.
     */
    fun accept(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        negotiationId: Long,
        byClubId: ClubId,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
    ): MarketResult {
        val negotiation = findNegotiation(career, negotiationId)
            ?: return MarketResult.Failure("Negociação desconhecida.")
        if (negotiation.status != NegotiationStatus.OPEN &&
            negotiation.status != NegotiationStatus.COUNTERED
        ) {
            return MarketResult.Failure("Negociação não está aberta para aceite.")
        }
        val playerSideKind = negotiation.kind == NegotiationKind.FREE_AGENT ||
            negotiation.kind == NegotiationKind.RENEWAL
        val isParty = byClubId == negotiation.buyerClubId || byClubId == negotiation.sellerClubId
        if (!isParty) return MarketResult.Failure("Clube não é parte da negociação.")
        if (!playerSideKind && byClubId == negotiation.lastOfferFromClubId) {
            return MarketResult.Failure("Quem fez a última proposta não aceita a própria proposta.")
        }
        val result = acceptInternal(
            career, date, seasonYear, negotiationId, byClubId, playerBases, clubBases,
        )
        return MarketResult.Success(result, negotiationId)
    }

    /** Recusa de quem não fez a última oferta. Libera a reserva. */
    fun reject(
        career: CareerState,
        date: GameDate,
        negotiationId: Long,
        byClubId: ClubId,
    ): MarketResult = closeNegotiation(
        career, date, negotiationId, byClubId,
        status = NegotiationStatus.REJECTED,
        mustBeLastOffer = false,
        response = "recusada",
    )

    /** Desistência de quem fez a última oferta. Libera a reserva. */
    fun withdraw(
        career: CareerState,
        date: GameDate,
        negotiationId: Long,
        byClubId: ClubId,
    ): MarketResult = closeNegotiation(
        career, date, negotiationId, byClubId,
        status = NegotiationStatus.WITHDRAWN,
        mustBeLastOffer = true,
        response = "proposta retirada",
    )

    private fun closeNegotiation(
        career: CareerState,
        date: GameDate,
        negotiationId: Long,
        byClubId: ClubId,
        status: NegotiationStatus,
        mustBeLastOffer: Boolean,
        response: String,
    ): MarketResult {
        val negotiation = findNegotiation(career, negotiationId)
            ?: return MarketResult.Failure("Negociação desconhecida.")
        if (negotiation.status == NegotiationStatus.ACCEPTED) {
            return MarketResult.Failure(
                "Acordo já aceito; execução pendente: ${negotiation.failureReason}",
            )
        }
        if (negotiation.status != NegotiationStatus.OPEN &&
            negotiation.status != NegotiationStatus.COUNTERED
        ) {
            return MarketResult.Failure("Negociação já encerrada.")
        }
        val isParty = byClubId == negotiation.buyerClubId || byClubId == negotiation.sellerClubId
        if (!isParty) return MarketResult.Failure("Clube não é parte da negociação.")
        if (mustBeLastOffer && byClubId != negotiation.lastOfferFromClubId) {
            return MarketResult.Failure("Só quem fez a última proposta pode retirá-la.")
        }
        if (!mustBeLastOffer && byClubId == negotiation.lastOfferFromClubId) {
            return MarketResult.Failure("Quem fez a última proposta retira a proposta, não a recusa.")
        }
        val reserved = FinanceEngine.reservedByNegotiationEur(negotiation)
        val updated = negotiation.copy(
            status = status,
            history = negotiation.history + OfferRecord(
                date.epochDay, byClubId, negotiation.terms, response,
            ),
        )
        var result = updateNegotiation(career, updated)
        result = releasePost(result, date, negotiation, reserved, "final")
        return MarketResult.Success(result, negotiationId)
    }

    /**
     * Renovação validada com o clube dono do contrato (inclusive se o
     * jogador está emprestado para outro clube — quem renova é o dono, e a
     * margem considera a fatia que o dono paga).
     *
     * Anos de 1 a 5, salário positivo e dentro da margem considerando o
     * salário atual, saúde financeira permitindo aumento de folha. O novo
     * término é o maior entre o término atual e `seasonYear + anos − 1`
     * (renovar nunca encurta o contrato). Sell-on existente é preservado.
     * O jogador pode recusar; a tentativa fica registrada como negociação
     * de renovação encerrada.
     */
    fun renewContract(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        playerId: PlayerId,
        weeklyWageEur: Long,
        years: Int,
        releaseClauseEur: Long?,
        playerBases: Map<PlayerId, PlayerBase>,
    ): MarketResult {
        val player = career.players[playerId]
            ?: return MarketResult.Failure("Jogador desconhecido na carreira.")
        if (playerBases[playerId] == null) {
            return MarketResult.Failure("Base do jogador desconhecida.")
        }
        val clubId = ownerClubId(player)
            ?: return MarketResult.Failure("Jogador sem clube não renova; é agente livre.")
        if (player.contract == null) {
            return MarketResult.Failure("Jogador sem contrato vigente para renovar.")
        }
        val terms = NegotiationTerms(
            weeklyWageEur = weeklyWageEur,
            contractYears = years,
            releaseClauseEur = releaseClauseEur,
        )
        val invalid = validateDeal(
            career, date, seasonYear, NegotiationKind.RENEWAL, player,
            clubId, clubId, terms,
            excludeReservedEur = 0L, checkBuyerEconomics = true,
        )
        if (invalid != null) return MarketResult.Failure(invalid)

        val negotiation = NegotiationState(
            id = career.market.nextNegotiationId,
            kind = NegotiationKind.RENEWAL,
            playerId = playerId,
            buyerClubId = clubId,
            sellerClubId = clubId,
            status = NegotiationStatus.OPEN,
            terms = terms,
            openedEpochDay = date.epochDay,
            expiresEpochDay = date.plusDays(SUMMER_EXPIRY_DAYS).epochDay,
            lastOfferFromClubId = clubId,
            history = listOf(
                OfferRecord(date.epochDay, clubId, terms, "proposta de renovação"),
            ),
        )
        val withNegotiation = career.copy(
            market = career.market.copy(
                negotiations = career.market.negotiations + negotiation,
                nextNegotiationId = career.market.nextNegotiationId + 1L,
            ),
        )
        val result = acceptInternal(
            withNegotiation, date, seasonYear, negotiation.id, clubId,
            playerBases, emptyMap(),
        )
        return MarketResult.Success(result, negotiation.id)
    }

    // ==================================================================
    // Dia do mercado: parcelas, empréstimos, expirações, retries, IA
    // ==================================================================

    /**
     * Processa um dia do mundo, nesta ordem:
     *
     * 1. **Parcelas vencidas** são pagas sempre, mesmo com caixa negativo —
     *    a dívida aparece no ledger, nunca pula.
     * 2. **Empréstimos**: retorno ao fim da temporada do empréstimo
     *    (`seasonYear` passou do `untilSeasonYear`), com obrigação de compra
     *    virando negociação aceita se os minutos foram atingidos; e recall
     *    de janeiro (ver regra abaixo).
     * 3. **Expirações** de negociações ativas vencidas, liberando reservas.
     * 4. **Retry de aceites pendentes** (`ACCEPTED` com `failureReason`).
     * 5. **Respostas de CPU** pendentes (comprador CPU decidindo
     *    contraproposta, vendedor CPU decidindo proposta).
     * 6. **IA do mundo** (se [aiEnabled]): novas negociações com ritmo de
     *    janela — verão com alvo de 3–5 movimentações/dia e pico de 7–10 no
     *    deadline (29/ago–1/set); janeiro com 1–2/dia (cerca de 1/3) e
     *    pico de 3–4 no deadline. Fora da janela, só agente livre ocasional.
     *
     * A parte de IA roda uma vez por dia (`lastProcessedEpochDay` é a
     * trava); a manutenção (parcelas, retornos, expirações, retries) é
     * idempotente e pode ser chamada de novo no mesmo dia. Todo sorteio vem
     * de [rng] — sem `kotlin.random`, determinístico por seed.
     *
     * **Regra de recall**: em janeiro, empréstimo com `recallAllowed` volta
     * ao clube de origem se ele precisar do jogador — elenco físico abaixo
     * de 20 ou menos de 3 jogadores na linha da posição dele — desde que o
     * clube que recebe não caia abaixo do elenco mínimo com a saída.
     */
    fun processDay(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        rng: RngStream,
        aiEnabled: Boolean,
    ): CareerState {
        var result = payDueInstallments(career, date)
        result = processLoans(result, date, seasonYear, playerBases)
        result = expireNegotiations(result, date)
        result = retryAccepted(result, date, seasonYear, playerBases, clubBases)
        result = cpuResponses(result, date, seasonYear, playerBases, clubBases)

        // A trava de um-dia é só da IA: manutenção sem IA não consome o dia.
        val alreadyProcessed = date.epochDay <= result.market.lastProcessedEpochDay
        if (aiEnabled && !alreadyProcessed) {
            result = runAiRenewals(result, date, seasonYear, playerBases)
            result = runAiMarket(result, date, seasonYear, playerBases, clubBases, rng)
            result = result.copy(
                market = result.market.copy(lastProcessedEpochDay = date.epochDay),
            )
        }
        return pruneMarketHistory(result, date)
    }

    /**
     * Retenção do mercado (medido em regime: +0,11 MB por temporada
     * no save): negociação encerrada (recusada, expirada, retirada
     * ou concluída) sai do estado depois da janela de memória — 400
     * dias se envolve o clube do usuário, [CPU_NEGOTIATION_RETENTION_DAYS]
     * entre clubes da CPU —, parcela já paga sai depois de
     * [PAID_INSTALLMENT_RETENTION_DAYS] dias e registro de renovação
     * em `market.history` sai depois de [RENEWAL_HISTORY_RETENTION_DAYS]
     * dias (renovação é o grosso do histórico e ninguém lê a antiga:
     * a quarentena da IA já ignora RENEWAL e o feed só lê o recente).
     * Transferência, empréstimo e agente livre ficam no histórico
     * para auditoria, junto dos lançamentos do livro-caixa.
     * Negociação ativa nunca é podada, qualquer que seja a idade.
     */
    fun pruneMarketHistory(career: CareerState, date: GameDate): CareerState {
        val userClubId = career.currentClubId
        fun negotiationRetained(negotiation: NegotiationState): Boolean {
            if (negotiation.status.isActive) return true
            var lastActivity = negotiation.expiresEpochDay
            for (record in negotiation.history) {
                if (record.epochDay > lastActivity) {
                    lastActivity = record.epochDay
                }
            }
            if (negotiation.history.isEmpty() &&
                negotiation.openedEpochDay > lastActivity
            ) {
                lastActivity = negotiation.openedEpochDay
            }
            val involvesUser = userClubId != null &&
                (negotiation.buyerClubId == userClubId ||
                    negotiation.sellerClubId == userClubId)
            val retentionDays = if (involvesUser) {
                USER_NEGOTIATION_RETENTION_DAYS
            } else {
                CPU_NEGOTIATION_RETENTION_DAYS
            }
            return lastActivity >= date.epochDay - retentionDays
        }
        fun installmentRetained(installment: InstallmentState): Boolean {
            val paidDay = installment.paidEpochDay
            return paidDay == null ||
                paidDay >= date.epochDay - PAID_INSTALLMENT_RETENTION_DAYS
        }
        fun historyRetained(record: TransferRecord): Boolean =
            record.kind != NegotiationKind.RENEWAL ||
                record.epochDay >= date.epochDay - RENEWAL_HISTORY_RETENTION_DAYS
        // Dia comum não poda nada: conferir antes de montar listas
        // novas (a poda roda todo dia sobre o histórico inteiro).
        val pruneNegotiations =
            career.market.negotiations.any { !negotiationRetained(it) }
        val pruneInstallments =
            career.market.installments.any { !installmentRetained(it) }
        val pruneHistory =
            career.market.history.any { !historyRetained(it) }
        if (!pruneNegotiations && !pruneInstallments && !pruneHistory) {
            return career
        }
        val negotiations = if (pruneNegotiations) {
            career.market.negotiations.filter { negotiationRetained(it) }
                .also {
                    com.kaiser.promanager.core.model.MarketState
                        .markNegotiationsValidated(it)
                }
        } else {
            career.market.negotiations
        }
        val installments = if (pruneInstallments) {
            career.market.installments.filter { installmentRetained(it) }
                .also {
                    com.kaiser.promanager.core.model.MarketState
                        .markInstallmentsValidated(it)
                }
        } else {
            career.market.installments
        }
        val history = if (pruneHistory) {
            career.market.history.filter { historyRetained(it) }
        } else {
            career.market.history
        }
        return career.copy(
            market = career.market.copy(
                negotiations = negotiations,
                installments = installments,
                history = history,
            ),
        )
    }

    /** Memória de negociação encerrada envolvendo o clube do usuário. */
    const val USER_NEGOTIATION_RETENTION_DAYS: Long = 400L

    /**
     * Memória de negociação encerrada só entre clubes da CPU
     * (antes 180 dias; ninguém lê negociação CPU encerrada antiga).
     */
    const val CPU_NEGOTIATION_RETENTION_DAYS: Long = 90L

    /**
     * Parcela paga continua auditável por este tempo (antes 400
     * dias; o lançamento no livro-caixa é a auditoria de longo prazo).
     */
    const val PAID_INSTALLMENT_RETENTION_DAYS: Long = 180L

    /** Registro de renovação no histórico de mercado. */
    const val RENEWAL_HISTORY_RETENTION_DAYS: Long = 400L

    private fun payDueInstallments(career: CareerState, date: GameDate): CareerState {
        var result = career
        val due = career.market.installments
            .filter { !it.isPaid && it.dueEpochDay <= date.epochDay }
            .sortedWith(compareBy({ it.dueEpochDay }, { it.id }))
        for (installment in due) {
            if (result.clubs.containsKey(installment.payerClubId)) {
                result = FinanceEngine.post(
                    result, "installment:${installment.id}:paid", date,
                    installment.payerClubId, FinanceEntryType.INSTALLMENT_PAID,
                    -installment.amountEur,
                    counterpartyClubId = installment.receiverClubId,
                    playerId = installment.playerId,
                    detail = "Parcela de transferência vencida",
                )
            }
            if (result.clubs.containsKey(installment.receiverClubId)) {
                result = FinanceEngine.post(
                    result, "installment:${installment.id}:received", date,
                    installment.receiverClubId, FinanceEntryType.INSTALLMENT_RECEIVED,
                    installment.amountEur,
                    counterpartyClubId = installment.payerClubId,
                    playerId = installment.playerId,
                    detail = "Parcela de transferência recebida",
                )
            }
            // Clube ausente da carreira não trava a parcela para sempre:
            // ela é marcada paga e o ledger registra o que foi possível.
            val updated = installment.copy(paidEpochDay = date.epochDay)
            result = result.copy(
                market = result.market.copy(
                    installments = result.market.installments.map {
                        if (it.id == installment.id) updated else it
                    },
                ),
            )
        }
        return result
    }

    private fun processLoans(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        playerBases: Map<PlayerId, PlayerBase>,
    ): CareerState {
        var result = career
        val loaned = career.players.values
            .filter { it.loan != null }
            .sortedBy { it.playerId.value }
        for (snapshot in loaned) {
            val player = result.players[snapshot.playerId] ?: continue
            val loan = player.loan ?: continue
            val receiverClubId = player.clubId ?: continue
            when {
                seasonYear > loan.untilSeasonYear -> {
                    val obligationMet = loan.buyObligationMinutes != null &&
                        player.stats.minutesPlayed >= loan.buyObligationMinutes
                    result = returnFromLoan(result, date, player, playerBases)
                    if (obligationMet) {
                        result = createObligationNegotiation(
                            result, date, seasonYear, player.playerId,
                            buyerClubId = receiverClubId,
                            sellerClubId = loan.parentClubId,
                            priceEur = loan.buyOptionEur,
                            playerBases = playerBases,
                        )
                    }
                }
                date.month == 1 && loan.recallAllowed -> {
                    val parentSquad = result.players.values.filter { it.clubId == loan.parentClubId }
                    val line = playerBases[player.playerId]?.primaryPosition?.line
                    val lineDepth = if (line == null) {
                        Int.MAX_VALUE
                    } else {
                        parentSquad.count {
                            playerBases[it.playerId]?.primaryPosition?.line == line
                        }
                    }
                    val parentNeeds = squadSize(result, loan.parentClubId) < 20 || lineDepth < 3
                    val receiverKeepsMinimum =
                        squadSize(result, receiverClubId) - 1 >= MIN_SQUAD_SIZE
                    if (parentNeeds && receiverKeepsMinimum) {
                        result = returnFromLoan(result, date, player, playerBases)
                    }
                }
            }
        }
        return result
    }

    /** Devolve o jogador ao clube de origem, revertendo clube e folha. */
    private fun returnFromLoan(
        career: CareerState,
        date: GameDate,
        player: PlayerCareerState,
        playerBases: Map<PlayerId, PlayerBase>,
    ): CareerState {
        val loan = player.loan ?: return career
        val receiverClubId = player.clubId
        val parentExists = career.clubs.containsKey(loan.parentClubId)
        val age = playerBases[player.playerId]?.age ?: 25
        val returned = if (parentExists) {
            player.copy(
                clubId = loan.parentClubId,
                loan = null,
                squadRole = projectedRole(career, loan.parentClubId, player, age),
                transferListed = false,
                loanListed = false,
                promisedMinutesPerMatch = null,
                promiseDebtMinutes = 0,
            )
        } else {
            // Clube de origem fora da carreira: vira agente livre, sem
            // contrato fantasma cobrando folha de ninguém.
            player.copy(clubId = null, loan = null, contract = null)
        }
        val playersAfterReturn =
            career.players + (player.playerId to returned)
        CareerState.markPlayersValidated(playersAfterReturn)
        CareerState.markGeneratedSubsetValidated(
            career.generatedPlayers, playersAfterReturn,
        )
        var result = career.copy(players = playersAfterReturn)
        if (parentExists && receiverClubId != null) {
            result = result.copy(
                market = result.market.copy(
                    history = result.market.history + TransferRecord(
                        epochDay = date.epochDay,
                        kind = NegotiationKind.LOAN,
                        playerId = player.playerId,
                        fromClubId = receiverClubId,
                        toClubId = loan.parentClubId,
                        feeEur = 0L,
                        weeklyWageEur = player.contract?.weeklyWageEur ?: 0L,
                    ),
                ),
            )
        }
        return result
    }

    /**
     * Obrigação de compra atingida vira negociação já aceita (o acordo foi
     * assinado no empréstimo): executa no retry do dia se as validações
     * permitirem, senão fica pendente com o motivo — nunca some em silêncio.
     */
    private fun createObligationNegotiation(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        playerId: PlayerId,
        buyerClubId: ClubId,
        sellerClubId: ClubId,
        priceEur: Long?,
        playerBases: Map<PlayerId, PlayerBase>,
    ): CareerState {
        if (career.market.activeNegotiationFor(playerId, buyerClubId) != null) return career
        val player = career.players[playerId] ?: return career
        val price = priceEur ?: PlayerValuation.askingPriceEur(
            career, playerBases, playerId, buyerClubId, date, seasonYear,
        )
        val terms = NegotiationTerms(
            feeEur = price,
            upfrontEur = price,
            weeklyWageEur = max(1L, player.contract?.weeklyWageEur ?: 1L),
            contractYears = 3,
        )
        val negotiation = NegotiationState(
            id = career.market.nextNegotiationId,
            kind = NegotiationKind.TRANSFER,
            playerId = playerId,
            buyerClubId = buyerClubId,
            sellerClubId = sellerClubId,
            status = NegotiationStatus.ACCEPTED,
            terms = terms,
            openedEpochDay = date.epochDay,
            expiresEpochDay = date.plusDays(60).epochDay,
            lastOfferFromClubId = buyerClubId,
            history = listOf(
                OfferRecord(
                    date.epochDay, buyerClubId, terms,
                    "obrigação de compra do empréstimo atingida",
                ),
            ),
            failureReason = "aguardando execução da obrigação de compra",
        )
        var result = career.copy(
            market = career.market.copy(
                negotiations = career.market.negotiations + negotiation,
                nextNegotiationId = career.market.nextNegotiationId + 1L,
            ),
        )
        result = reservePost(result, date, negotiation, "open")
        return result
    }

    /**
     * Negociações que casam o filtro, em ordem de ID: a lista do
     * estado já nasce nessa ordem (IDs crescentes, substituição no
     * lugar), então ordenar de novo todo dia é desperdício; fora de
     * ordem, ordena como antes.
     */
    private fun negotiationsInIdOrder(
        career: CareerState,
        predicate: (NegotiationState) -> Boolean,
    ): List<NegotiationState> {
        val matched = ArrayList<NegotiationState>()
        var alreadySorted = true
        var previousId = Long.MIN_VALUE
        for (negotiation in career.market.negotiations) {
            if (!predicate(negotiation)) continue
            if (negotiation.id < previousId) alreadySorted = false
            previousId = negotiation.id
            matched += negotiation
        }
        if (!alreadySorted) matched.sortBy { it.id }
        return matched
    }

    private fun expireNegotiations(career: CareerState, date: GameDate): CareerState {
        var result = career
        val expiring = negotiationsInIdOrder(career) {
            it.status.isActive && it.expiresEpochDay < date.epochDay
        }
        for (snapshot in expiring) {
            val negotiation = findNegotiation(result, snapshot.id) ?: continue
            if (!negotiation.status.isActive) continue
            val reserved = FinanceEngine.reservedByNegotiationEur(negotiation)
            val updated = negotiation.copy(
                status = NegotiationStatus.EXPIRED,
                history = negotiation.history + OfferRecord(
                    date.epochDay, negotiation.buyerClubId, negotiation.terms,
                    "expirada sem acordo",
                ),
            )
            result = updateNegotiation(result, updated)
            result = releasePost(result, date, negotiation, reserved, "final")
        }
        return result
    }

    private fun retryAccepted(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
    ): CareerState {
        var result = career
        val pending = negotiationsInIdOrder(career) {
            it.status == NegotiationStatus.ACCEPTED
        }
        for (snapshot in pending) {
            val negotiation = findNegotiation(result, snapshot.id) ?: continue
            if (negotiation.status != NegotiationStatus.ACCEPTED) continue
            result = tryExecuteAccepted(result, date, seasonYear, negotiation, playerBases)
        }
        return result
    }

    private fun cpuResponses(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
    ): CareerState {
        var result = career
        val open = negotiationsInIdOrder(career) {
            it.status == NegotiationStatus.OPEN ||
                it.status == NegotiationStatus.COUNTERED
        }
        for (snapshot in open) {
            val negotiation = findNegotiation(result, snapshot.id) ?: continue
            if (negotiation.status != NegotiationStatus.OPEN &&
                negotiation.status != NegotiationStatus.COUNTERED
            ) {
                continue
            }
            val sellerClubId = negotiation.sellerClubId
            result = when {
                sellerClubId != null &&
                    negotiation.lastOfferFromClubId == negotiation.buyerClubId &&
                    sellerClubId != result.currentClubId &&
                    negotiation.buyerClubId != sellerClubId ->
                    cpuSellerResponse(result, date, seasonYear, negotiation.id, playerBases, clubBases)
                sellerClubId != null &&
                    negotiation.lastOfferFromClubId == sellerClubId &&
                    negotiation.buyerClubId != result.currentClubId &&
                    negotiation.buyerClubId != sellerClubId ->
                    cpuBuyerResponse(result, date, seasonYear, negotiation.id, playerBases, clubBases)
                else -> result
            }
        }
        return result
    }

    // ==================================================================
    // IA do mundo
    // ==================================================================

    /** Candidato da IA com utilidade auditável já calculada. */
    private data class AiCandidate(
        val player: PlayerCareerState,
        val base: PlayerBase,
        val utility: Double,
    )

    /**
     * Renovação de contratos pela CPU — a peça que faltava: sem ela,
     * nenhum clube renovava e todo contrato vencia em massa no rollover
     * de 1º de julho, inflando o pool de agentes livres (remedição do
     * harness: 474 livres, 9,04% do mundo, teto do portão 8%).
     *
     * Cada clube da CPU é revisto uma vez por semana (rotação
     * determinística por índice do clube e dia) e tenta renovar, pelo
     * mesmo [renewContract] validado do usuário, até
     * [AI_RENEWAL_MAX_PER_REVIEW] jogadores importantes com contrato
     * vencendo nesta ou na próxima temporada (`untilSeasonYear -
     * seasonYear <= 1`): papel de titular absoluto/titular ou overall
     * no nível do elenco, idade até 32 (goleiro 34), não listado para
     * transferência. Oferta de +10% de salário (o degrau de
     * alavancagem da decisão do jogador) e 4 anos até os 28, 3 anos
     * depois — prazo que tira o jogador da faixa de vencimento por
     * mais de uma temporada, sem ciclo anual de reajuste. Recusa entra em cooldown de
     * [AI_RENEWAL_RETRY_COOLDOWN_DAYS] dias para não gerar negociação
     * nova toda semana. Clube do usuário nunca é tocado: renovar o
     * elenco dele é decisão dele.
     */
    private fun runAiRenewals(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        playerBases: Map<PlayerId, PlayerBase>,
    ): CareerState {
        val clubIds = career.clubs.keys
            .filter { it != career.currentClubId }
            .sortedBy { it.value }
        if (clubIds.isEmpty()) return career
        val reviewSlot = Math.floorMod(date.epochDay, AI_RENEWAL_REVIEW_PERIOD_DAYS)
        val clubsToday = clubIds.filterIndexed { index, _ ->
            Math.floorMod(index.toLong(), AI_RENEWAL_REVIEW_PERIOD_DAYS) == reviewSlot
        }
        if (clubsToday.isEmpty()) return career

        // Tentativas recentes de renovação (cooldown) e negociações
        // ativas por jogador, numa varredura só.
        val recentRenewalAttempt = HashSet<PlayerId>()
        val activeNegotiationPlayers = HashSet<PlayerId>()
        for (negotiation in career.market.negotiations) {
            if (negotiation.status.isActive) {
                activeNegotiationPlayers += negotiation.playerId
            }
            if (negotiation.kind == NegotiationKind.RENEWAL &&
                date.epochDay - negotiation.openedEpochDay <
                AI_RENEWAL_RETRY_COOLDOWN_DAYS
            ) {
                recentRenewalAttempt += negotiation.playerId
            }
        }
        // Só os elencos revisados hoje: agrupar o mundo inteiro por
        // clube todo dia era alocação para 6/7 dos clubes fora da vez.
        val clubsTodaySet = clubsToday.toHashSet()
        val playersByClub = HashMap<ClubId, MutableList<PlayerCareerState>>()
        for (player in career.players.values) {
            val clubId = player.clubId ?: continue
            if (clubId in clubsTodaySet &&
                player.squadRole != SquadRole.YOUTH && player.loan == null
            ) {
                playersByClub.getOrPut(clubId) { mutableListOf() } += player
            }
        }

        var result = career
        for (clubId in clubsToday) {
            val squad = playersByClub[clubId] ?: emptyList()
            if (squad.isEmpty()) continue
            val level = squad.sortedByDescending { it.currentOverall }.take(18)
                .sumOf { it.currentOverall }.toDouble() / min(18, squad.size)
            val candidates = squad.filter { player ->
                val contract = player.contract ?: return@filter false
                if (contract.untilSeasonYear - seasonYear > 1) return@filter false
                if (player.transferListed) return@filter false
                if (player.playerId in recentRenewalAttempt) return@filter false
                if (player.playerId in activeNegotiationPlayers) return@filter false
                val base = playerBases[player.playerId] ?: return@filter false
                val ageLimit = if (base.primaryPosition.line ==
                    com.kaiser.promanager.core.model.PositionLine.GOALKEEPER
                ) {
                    34
                } else {
                    32
                }
                if (base.age > ageLimit) return@filter false
                player.squadRole == SquadRole.KEY_PLAYER ||
                    player.squadRole == SquadRole.FIRST_TEAM ||
                    player.currentOverall >= level - 1.0
            }.sortedWith(
                compareByDescending<PlayerCareerState> { it.currentOverall }
                    .thenBy { it.playerId.value },
            ).take(AI_RENEWAL_MAX_PER_REVIEW)
            for (player in candidates) {
                val current = result.players[player.playerId] ?: continue
                val contract = current.contract ?: continue
                if (current.clubId != clubId) continue
                val base = playerBases[player.playerId] ?: continue
                val offeredWage = max(
                    (contract.weeklyWageEur * 1.10).toLong(),
                    contract.weeklyWageEur + 1_000L,
                )
                val outcome = renewContract(
                    career = result,
                    date = date,
                    seasonYear = seasonYear,
                    playerId = player.playerId,
                    weeklyWageEur = offeredWage,
                    years = if (base.age <= 28) 4 else 3,
                    releaseClauseEur = contract.releaseClauseEur,
                    playerBases = playerBases,
                )
                if (outcome is MarketResult.Success) {
                    result = outcome.career
                }
            }
        }
        return result
    }

    /**
     * Novas negociações da IA no dia. Compradores elegíveis por necessidade,
     * orçamento, margem e elenco; alvos por utilidade auditável
     * (necessidade da linha, salto de qualidade, idade, salário, encaixe de
     * atributos da linha, listado/contrato curto). A IA só abre negociação
     * por [openNegotiation] — mesma validação do jogador, sem esvaziar
     * elenco abaixo do mínimo nem concentrar compras sem custo: no máximo
     * uma abertura por clube por dia e três negociações ativas por comprador.
     */
    private fun runAiMarket(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        rng: RngStream,
    ): CareerState {
        val window = windowAt(date)
        val target = when {
            window == "SUMMER" && isSummerDeadline(date) -> 7 + rng.nextInt(4)
            window == "SUMMER" -> 3 + rng.nextInt(3)
            window == "JANUARY" && date.day >= 29 -> 3 + rng.nextInt(2)
            window == "JANUARY" -> 1 + rng.nextInt(2)
            else -> if (rng.nextChance(0.30)) 1 else 0
        }
        if (target == 0) return career

        var result = career
        var opened = 0
        var attempts = 0
        val buyersUsedToday = mutableSetOf<ClubId>()
        // Elegibilidade só muda quando o estado ou os compradores do
        // dia mudam; tentativa que falha não recalcula os 170 clubes
        // (cada um varrendo elenco/folha inteiros). O sorteio do
        // comprador continua acontecendo a cada tentativa.
        var cachedForResult: CareerState? = null
        var cachedForBuyersUsed: Set<ClubId>? = null
        var cachedEligibleBuyers: List<ClubId> = emptyList()
        // Contagens/varreduras do estado (negociações ativas,
        // quarentena, ordem dos jogadores) só mudam quando uma
        // abertura muda o estado; tentativa que falha reutiliza.
        var contextForResult: CareerState? = null
        var context: AiMarketContext? = null
        while (opened < target && attempts < target * 15) {
            attempts++
            if (contextForResult !== result) {
                context = aiMarketContext(result)
                contextForResult = result
            }
            val dayContext = context!!
            val eligibleBuyers = if (cachedForResult === result &&
                cachedForBuyersUsed == buyersUsedToday
            ) {
                cachedEligibleBuyers
            } else {
                val squadSizes = dayContext.squadSizes
                val activeByBuyer = dayContext.activeCountByBuyer
                result.clubs.keys
                    .filter { clubId ->
                        clubId != result.currentClubId &&
                            clubId !in buyersUsedToday &&
                            (squadSizes[clubId] ?: 0) < MAX_SQUAD_SIZE &&
                            FinanceEngine.wageMarginWeeklyEur(result, clubId) > 0L &&
                            (activeByBuyer[clubId] ?: 0) < 3 &&
                            (FinanceEngine.healthFor(result, clubId)
                                .canPayTransferFees || window == null)
                    }
                    .sortedBy { it.value }
                    .also { computed ->
                        cachedForResult = result
                        cachedForBuyersUsed = buyersUsedToday.toSet()
                        cachedEligibleBuyers = computed
                    }
            }
            if (eligibleBuyers.isEmpty()) break
            val buyerClubId = rng.pick(eligibleBuyers)
            val deal = aiDealFor(
                result, date, seasonYear, buyerClubId, window, playerBases, rng,
                dayContext,
            ) ?: continue
            val outcome = openNegotiation(
                result, date, seasonYear, deal.first, deal.second, buyerClubId,
                deal.third, playerBases, clubBases,
            )
            if (outcome is MarketResult.Success) {
                result = outcome.career
                opened++
                buyersUsedToday += buyerClubId
            }
        }
        return result
    }

    private fun isSummerDeadline(date: GameDate): Boolean =
        (date.month == 8 && date.day >= 29) || (date.month == 9 && date.day == 1)

    /**
     * Varreduras do estado fixo compartilhadas pelas tentativas da IA
     * sobre o mesmo [CareerState]: tamanhos de elenco, negociações
     * ativas por vendedor/jogador/comprador, quarentena pós-mudança e
     * jogadores em ordem de ID (ordem em que o RNG consome).
     */
    private class AiMarketContext(
        val squadSizes: Map<ClubId, Int>,
        val activeBySeller: Map<ClubId?, Int>,
        val activeByPlayer: Map<PlayerId, Int>,
        val activeCountByBuyer: Map<ClubId, Int>,
        val activePlayersByBuyer: Map<ClubId, Set<PlayerId>>,
        val lastMoveDayByPlayer: Map<PlayerId, Long>,
        val orderedPlayers: Collection<PlayerCareerState>,
    )

    private fun aiMarketContext(career: CareerState): AiMarketContext {
        val activeBySeller = HashMap<ClubId?, Int>()
        val activeByPlayer = HashMap<PlayerId, Int>()
        val activeCountByBuyer = HashMap<ClubId, Int>()
        val activePlayersByBuyer = HashMap<ClubId, MutableSet<PlayerId>>()
        for (negotiation in career.market.negotiations) {
            if (!negotiation.status.isActive) continue
            activeBySeller[negotiation.sellerClubId] =
                (activeBySeller[negotiation.sellerClubId] ?: 0) + 1
            activeByPlayer[negotiation.playerId] =
                (activeByPlayer[negotiation.playerId] ?: 0) + 1
            activeCountByBuyer[negotiation.buyerClubId] =
                (activeCountByBuyer[negotiation.buyerClubId] ?: 0) + 1
            activePlayersByBuyer.getOrPut(negotiation.buyerClubId) {
                mutableSetOf()
            } += negotiation.playerId
        }
        // Quarentena pós-mudança: quem acabou de trocar de clube não é
        // alvo da IA por 180 dias. Sem isto, a réplica do ritmo
        // (tools/replica_ritmo_mercado_ia.py, base v1) mediu 120,6
        // movimentações repetidas do mesmo jogador por temporada e
        // gasto p90 de 3,0x o orçamento inicial, com a receita da venda
        // financiando a próxima compra do mesmo nome.
        val lastMoveDayByPlayer = HashMap<PlayerId, Long>()
        for (record in career.market.history) {
            if (record.kind == NegotiationKind.RENEWAL) continue
            val previous = lastMoveDayByPlayer[record.playerId]
            if (previous == null || record.epochDay > previous) {
                lastMoveDayByPlayer[record.playerId] = record.epochDay
            }
        }
        // Ordem de iteração é a de playerId (o RNG consome nessa
        // ordem): se o mapa já está nessa ordem, ordenar o mundo de
        // novo a cada comprador é desperdício; se não está, ordena
        // como antes. Resultado e sequência de RNG idênticos.
        var alreadySorted = true
        var previousId = Long.MIN_VALUE
        for (player in career.players.values) {
            if (player.playerId.value < previousId) {
                alreadySorted = false
                break
            }
            previousId = player.playerId.value
        }
        val orderedPlayers = if (alreadySorted) {
            career.players.values
        } else {
            career.players.values.sortedBy { it.playerId.value }
        }
        return AiMarketContext(
            squadSizes = squadSizesByClub(career),
            activeBySeller = activeBySeller,
            activeByPlayer = activeByPlayer,
            activeCountByBuyer = activeCountByBuyer,
            activePlayersByBuyer = activePlayersByBuyer,
            lastMoveDayByPlayer = lastMoveDayByPlayer,
            orderedPlayers = orderedPlayers,
        )
    }

    /** Monta (tipo, jogador, termos) para um comprador da IA, ou `null`. */
    private fun aiDealFor(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        buyerClubId: ClubId,
        window: String?,
        playerBases: Map<PlayerId, PlayerBase>,
        rng: RngStream,
        context: AiMarketContext,
    ): Triple<NegotiationKind, PlayerId, NegotiationTerms>? {
        // Elenco, nível (top-18) e profundidade/melhor por linha numa
        // passada só sobre o elenco do comprador.
        val buyerSquad = ArrayList<PlayerCareerState>()
        for (player in career.players.values) {
            if (player.clubId == buyerClubId &&
                player.squadRole != SquadRole.YOUTH
            ) {
                buyerSquad += player
            }
        }
        if (buyerSquad.isEmpty()) return null
        val topOveralls = IntArray(min(18, buyerSquad.size))
        var topCount = 0
        val lineDepth = IntArray(PositionLine.entries.size)
        val lineBest = IntArray(PositionLine.entries.size)
        for (player in buyerSquad) {
            val overall = player.currentOverall
            if (topCount < topOveralls.size) {
                var insertAt = topCount
                while (insertAt > 0 && topOveralls[insertAt - 1] < overall) {
                    topOveralls[insertAt] = topOveralls[insertAt - 1]
                    insertAt--
                }
                topOveralls[insertAt] = overall
                topCount++
            } else if (topOveralls.isNotEmpty() &&
                overall > topOveralls[topOveralls.lastIndex]
            ) {
                var insertAt = topOveralls.lastIndex
                while (insertAt > 0 && topOveralls[insertAt - 1] < overall) {
                    topOveralls[insertAt] = topOveralls[insertAt - 1]
                    insertAt--
                }
                topOveralls[insertAt] = overall
            }
            val line = playerBases[player.playerId]?.primaryPosition?.line
            if (line != null) {
                lineDepth[line.ordinal]++
                if (overall > lineBest[line.ordinal]) {
                    lineBest[line.ordinal] = overall
                }
            }
        }
        val buyerLevel = topOveralls.sum().toDouble() / min(18, buyerSquad.size)
        val margin = FinanceEngine.wageMarginWeeklyEur(career, buyerClubId)
        val budget = FinanceEngine.availableTransferBudgetEur(career, buyerClubId)

        // Alvos por linha na ordem de PositionLine (GK, DEF, MID, ATT).
        val lineTargets = intArrayOf(2, 8, 8, 5)
        var weakestLine = PositionLine.MIDFIELD
        var weakestScore = Double.NEGATIVE_INFINITY
        for (line in PositionLine.entries) {
            val score = (lineTargets[line.ordinal] - lineDepth[line.ordinal]) * 3.0 +
                (buyerLevel - lineBest[line.ordinal]) / 4.0
            if (score > weakestScore) {
                weakestScore = score
                weakestLine = line
            }
        }
        val weakestBelowTarget =
            lineDepth[weakestLine.ordinal] < lineTargets[weakestLine.ordinal]

        val squadSizes = context.squadSizes
        val activeBySeller = context.activeBySeller
        val activeByPlayer = context.activeByPlayer
        val activeForBuyer = context.activePlayersByBuyer[buyerClubId]
            ?: emptySet()
        val lastMoveDayByPlayer = context.lastMoveDayByPlayer

        // Top-8 limitado (utilidade desc, playerId asc), mesma ordem
        // final da ordenação completa anterior sem materializar nem
        // ordenar todos os candidatos.
        val shortlist = mutableListOf<AiCandidate>()
        for (player in context.orderedPlayers) {
            // Filtros baratos do próprio estado antes de buscar a base:
            // mesmo conjunto final, mesma ordem de consumo do RNG.
            if (player.clubId == buyerClubId) continue
            if (player.currentOverall < buyerLevel - 4 ||
                player.currentOverall > buyerLevel + 9
            ) {
                continue
            }
            val isFreeAgent = player.clubId == null
            if (window == null && !isFreeAgent) continue
            val base = playerBases[player.playerId] ?: continue
            if (base.age > 33) continue
            if (player.playerId in activeForBuyer) continue
            val lastMoveDay = lastMoveDayByPlayer[player.playerId]
            if (lastMoveDay != null && date.epochDay - lastMoveDay < 180L) continue
            val owner = ownerClubId(player)
            if (!isFreeAgent) {
                if (owner == null || owner == buyerClubId) continue
                // Não esvazia o vendedor: saída física respeita o mínimo.
                if (player.clubId == owner &&
                    (squadSizes[owner] ?: 0) <= MIN_SQUAD_SIZE
                ) {
                    continue
                }
                if ((activeBySeller[owner] ?: 0) >= 4) continue
                if (owner == career.currentClubId &&
                    (activeByPlayer[player.playerId] ?: 0) >= 2
                ) {
                    continue
                }
            }
            val currentWage = player.contract?.weeklyWageEur ?: base.weeklyWageEur
            val offeredWage = max((currentWage * 1.12).toLong(), currentWage + 5_000L)
            val loanCandidate = !isFreeAgent && base.age <= 22 &&
                (player.squadRole == SquadRole.BACKUP || player.squadRole == SquadRole.YOUTH) &&
                player.loan == null
            if (!loanCandidate && offeredWage > margin) continue

            var utility = 0.0
            if (base.primaryPosition.line == weakestLine) utility += 30.0
            if (base.secondaryPositions.any { it.line == weakestLine }) utility += 12.0
            val upgrade = player.currentOverall - lineBest[base.primaryPosition.line.ordinal]
            utility += upgrade.coerceIn(-5, 10) * 4.0
            utility += when {
                base.age in 23..28 -> 10.0
                base.age <= 22 -> 6.0
                base.age >= 31 -> -8.0
                else -> 0.0
            }
            if (player.transferListed || player.loanListed) utility += 12.0
            val yearsLeft = player.contract?.let { it.untilSeasonYear - seasonYear } ?: 0
            if (!isFreeAgent && yearsLeft <= 1) utility += 8.0
            utility += (attributeFit(base) - player.currentOverall).coerceIn(-10, 10).toDouble()
            // Jovem reserva emprestável precisa competir na utilidade:
            // sem o bônus, a réplica mediu 5,2 empréstimos por temporada
            // no mundo inteiro (1,4% das movimentações) — sistema morto.
            if (loanCandidate) utility += 20.0
            // Agente livre na janela: a utilidade ignorava a taxa
            // evitada e ele nunca vencia um contratado comparável —
            // réplica mediu 74,5 absorvidos fora da janela e nenhum
            // dentro. Bônus pela taxa zero/imediato, maior quando a
            // linha mais fraca está abaixo do alvo de profundidade;
            // candidato já passou pelo filtro de margem salarial.
            // Calibrado na réplica: +14/+8 gera ~13 livres no verão
            // (~5% das movimentações), sem inundar nem furar portões.
            if (isFreeAgent && window != null) {
                utility += 14.0
                if (weakestBelowTarget) {
                    utility += 8.0
                }
            }
            utility += rng.nextDouble() * 8.0
            val worst = shortlist.lastOrNull()
            if (shortlist.size == 8 && worst != null &&
                (utility < worst.utility ||
                    (utility == worst.utility &&
                        player.playerId.value > worst.player.playerId.value))
            ) {
                continue
            }
            var insertAt = shortlist.size
            while (insertAt > 0) {
                val other = shortlist[insertAt - 1]
                val better = utility > other.utility ||
                    (utility == other.utility &&
                        player.playerId.value < other.player.playerId.value)
                if (!better) break
                insertAt--
            }
            shortlist.add(insertAt, AiCandidate(player, base, utility))
            if (shortlist.size > 8) shortlist.removeAt(shortlist.lastIndex)
        }
        if (shortlist.isEmpty()) return null
        for (candidate in shortlist) {
            val player = candidate.player
            val base = candidate.base
            val askingPriceEur = PlayerValuation.askingPriceEur(
                career, playerBases, player.playerId, buyerClubId, date, seasonYear,
            )
            val currentWage = player.contract?.weeklyWageEur ?: base.weeklyWageEur
            val offeredWage = max((currentWage * 1.12).toLong(), currentWage + 5_000L)
            val years = when {
                base.age <= 27 -> 4
                base.age <= 30 -> 3
                else -> 2
            }
            when {
                player.clubId == null -> {
                    if (offeredWage > margin) continue
                    val bonus = min(offeredWage * 4L, max(0L, budget))
                    return Triple(
                        NegotiationKind.FREE_AGENT, player.playerId,
                        NegotiationTerms(
                            weeklyWageEur = offeredWage,
                            contractYears = years,
                            signingBonusEur = bonus,
                        ),
                    )
                }
                base.age <= 22 &&
                    (player.squadRole == SquadRole.BACKUP || player.squadRole == SquadRole.YOUTH) &&
                    player.loan == null && rng.nextChance(0.60) -> {
                    val share = if (rng.nextChance(0.5)) 100 else 80
                    val shareWage = FinanceEngine.wageShareEur(currentWage, share)
                    if (shareWage > margin) continue
                    val loanFee = PlayerValuation.roundMoney(askingPriceEur * 0.03)
                    if (loanFee > budget) continue
                    return Triple(
                        NegotiationKind.LOAN, player.playerId,
                        NegotiationTerms(
                            feeEur = loanFee,
                            upfrontEur = loanFee,
                            loanWageSharePercent = share,
                            loanBuyOptionEur = if (rng.nextChance(0.5)) {
                                PlayerValuation.roundMoney(askingPriceEur * 1.05)
                            } else {
                                null
                            },
                            loanRecallAllowed = true,
                        ),
                    )
                }
                else -> {
                    if (offeredWage > margin) continue
                    // Abertura abaixo do pedido (0,88–0,98): a 0,95–1,03
                    // o vendedor quase nunca recusava e a taxa executada
                    // era o preço pedido cheio (réplica: mediana €20,0M,
                    // verão €49,1M/clube contra portão de €40M). Abrir
                    // abaixo gera contraproposta e fecha no meio do caminho.
                    val factor = 0.88 + rng.nextDouble() * 0.10
                    val fee = PlayerValuation.roundMoney(askingPriceEur * factor)
                    if (fee > budget) continue
                    val terms = if (fee > 20_000_000L) {
                        val installment = fee * 20L / 100L
                        NegotiationTerms(
                            feeEur = fee,
                            upfrontEur = fee - installment * 2L,
                            installmentCount = 2,
                            installmentEur = installment,
                            installmentIntervalMonths = 12,
                            weeklyWageEur = offeredWage,
                            contractYears = years,
                            sellOnPercent = if (base.age <= 23 && rng.nextChance(0.5)) 10 else 0,
                            releaseClauseEur = if (rng.nextChance(0.4)) fee * 3L else null,
                        )
                    } else {
                        NegotiationTerms(
                            feeEur = fee,
                            upfrontEur = fee,
                            weeklyWageEur = offeredWage,
                            contractYears = years,
                            sellOnPercent = if (base.age <= 23 && rng.nextChance(0.5)) 10 else 0,
                            releaseClauseEur = if (rng.nextChance(0.4)) fee * 3L else null,
                        )
                    }
                    return Triple(NegotiationKind.TRANSFER, player.playerId, terms)
                }
            }
        }
        return null
    }

    /** Encaixe de atributos-chave da linha (leitura auditável da utilidade). */
    private fun attributeFit(base: PlayerBase): Int {
        // Mesma média inteira, sem montar lista por candidato.
        val attributes = base.attributes
        return when (base.primaryPosition.line) {
            PositionLine.GOALKEEPER -> {
                val goalkeeper = attributes.goalkeeper
                if (goalkeeper == null) {
                    base.overall
                } else {
                    (goalkeeper.reflexes + goalkeeper.handling +
                        goalkeeper.oneOnOne) / 3
                }
            }
            PositionLine.DEFENCE -> (
                attributes.technical.tackling +
                    attributes.mental.positioning +
                    attributes.physical.strength +
                    attributes.technical.heading
                ) / 4
            PositionLine.MIDFIELD -> (
                attributes.technical.passing +
                    attributes.mental.vision +
                    attributes.mental.workRate +
                    attributes.technical.technique
                ) / 4
            PositionLine.ATTACK -> (
                attributes.technical.finishing +
                    attributes.physical.pace +
                    attributes.technical.dribbling +
                    attributes.mental.composure
                ) / 4
        }
    }

    // ==================================================================
    // Respostas da CPU
    // ==================================================================

    /**
     * Vendedor CPU decide sobre a última proposta do comprador: aceita perto
     * do preço pedido (limiar menor se listado, reserva, contrato curto ou
     * finanças apertadas), recusa proposta insultuosa e contrapropõe no
     * meio do caminho nos demais casos. Empréstimo: titular absoluto não
     * sai emprestado; reserva/jovem listado sai com divisão de salário
     * decente, senão o vendedor contrapropõe a divisão.
     */
    private fun cpuSellerResponse(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        negotiationId: Long,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
    ): CareerState {
        val negotiation = findNegotiation(career, negotiationId) ?: return career
        val sellerClubId = negotiation.sellerClubId ?: return career
        val player = career.players[negotiation.playerId] ?: return career
        val base = playerBases[negotiation.playerId] ?: return career
        val terms = negotiation.terms
        val asking = PlayerValuation.askingPriceEur(
            career, playerBases, negotiation.playerId, negotiation.buyerClubId, date, seasonYear,
        )

        if (negotiation.kind == NegotiationKind.LOAN) {
            return when {
                player.squadRole == SquadRole.KEY_PLAYER && !player.loanListed ->
                    closeByCpu(career, date, negotiation, sellerClubId, "recusada pelo vendedor: titular absoluto não sai emprestado")
                terms.loanWageSharePercent >= 50 &&
                    (player.loanListed || player.squadRole != SquadRole.FIRST_TEAM) ->
                    acceptInternal(career, date, seasonYear, negotiationId, sellerClubId, playerBases, clubBases)
                else -> {
                    val counterTerms = terms.copy(
                        loanWageSharePercent = if (player.squadRole == SquadRole.FIRST_TEAM) 100 else 70,
                    )
                    counterByCpu(career, date, negotiation, sellerClubId, counterTerms)
                }
            }
        }
        if (negotiation.kind != NegotiationKind.TRANSFER) return career

        val yearsLeft = player.contract?.let { it.untilSeasonYear - seasonYear } ?: 0
        val sellerHealth = FinanceEngine.healthFor(career, sellerClubId)
        val motivated = player.transferListed ||
            player.squadRole == SquadRole.BACKUP ||
            player.squadRole == SquadRole.YOUTH ||
            yearsLeft <= 1 ||
            !sellerHealth.canPayTransferFees
        val acceptThreshold = asking * (if (motivated) 85L else 98L) / 100L
        val rejectThreshold = asking * (if (motivated) 40L else 55L) / 100L
        return when {
            terms.feeEur >= acceptThreshold ->
                acceptInternal(career, date, seasonYear, negotiationId, sellerClubId, playerBases, clubBases)
            terms.feeEur < rejectThreshold ->
                closeByCpu(career, date, negotiation, sellerClubId, "recusada pelo vendedor: proposta muito abaixo do preço pedido")
            else -> {
                var counterFee = PlayerValuation.roundMoney((terms.feeEur + asking) / 2.0)
                val minimumCounter = PlayerValuation.roundMoney(terms.feeEur * 1.03)
                if (counterFee < minimumCounter) counterFee = minimumCounter
                val counterTerms = rescaleFee(terms, counterFee).copy(
                    sellOnPercent = if (base.age <= 23 && terms.sellOnPercent == 0) {
                        10
                    } else {
                        terms.sellOnPercent
                    },
                )
                counterByCpu(career, date, negotiation, sellerClubId, counterTerms)
            }
        }
    }

    /**
     * Comprador CPU decide sobre a contraproposta do vendedor: aceita até
     * 8% acima do preço pedido se couber nas validações, contrapropõe no
     * meio do caminho até 30% acima (no máximo três ofertas próprias) e
     * desiste além disso.
     */
    private fun cpuBuyerResponse(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        negotiationId: Long,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
    ): CareerState {
        val negotiation = findNegotiation(career, negotiationId) ?: return career
        val player = career.players[negotiation.playerId] ?: return career
        val terms = negotiation.terms
        val asking = PlayerValuation.askingPriceEur(
            career, playerBases, negotiation.playerId, negotiation.buyerClubId, date, seasonYear,
        )

        if (negotiation.kind == NegotiationKind.LOAN) {
            val invalid = validateDeal(
                career, date, seasonYear, negotiation.kind, player,
                negotiation.buyerClubId, negotiation.sellerClubId, terms,
                excludeReservedEur = FinanceEngine.reservedByNegotiationEur(negotiation),
                checkBuyerEconomics = true,
            )
            return if (invalid == null && terms.feeEur <= asking * 10L / 100L) {
                acceptInternal(
                    career, date, seasonYear, negotiationId,
                    negotiation.buyerClubId, playerBases, clubBases,
                )
            } else {
                withdrawByCpu(career, date, negotiation, "comprador desistiu das condições do empréstimo")
            }
        }
        if (negotiation.kind != NegotiationKind.TRANSFER) return career

        val buyerOffers = negotiation.history.count { it.fromClubId == negotiation.buyerClubId }
        val lastBuyerFee = negotiation.history
            .lastOrNull { it.fromClubId == negotiation.buyerClubId }
            ?.terms?.feeEur ?: 0L
        return when {
            terms.feeEur <= asking * 108L / 100L -> {
                val invalid = validateDeal(
                    career, date, seasonYear, negotiation.kind, player,
                    negotiation.buyerClubId, negotiation.sellerClubId, terms,
                    excludeReservedEur = FinanceEngine.reservedByNegotiationEur(negotiation),
                    checkBuyerEconomics = true,
                )
                if (invalid == null) {
                    acceptInternal(
                        career, date, seasonYear, negotiationId,
                        negotiation.buyerClubId, playerBases, clubBases,
                    )
                } else {
                    withdrawByCpu(career, date, negotiation, "comprador desistiu: $invalid")
                }
            }
            terms.feeEur <= asking * 130L / 100L && buyerOffers < 3 -> {
                val counterFee = PlayerValuation.roundMoney((lastBuyerFee + terms.feeEur) / 2.0)
                val counterTerms = rescaleFee(terms, counterFee)
                val invalid = validateDeal(
                    career, date, seasonYear, negotiation.kind, player,
                    negotiation.buyerClubId, negotiation.sellerClubId, counterTerms,
                    excludeReservedEur = FinanceEngine.reservedByNegotiationEur(negotiation),
                    checkBuyerEconomics = true,
                )
                if (invalid != null) {
                    withdrawByCpu(career, date, negotiation, "comprador desistiu: $invalid")
                } else {
                    val oldReserved = FinanceEngine.reservedByNegotiationEur(negotiation)
                    val updated = negotiation.copy(
                        status = NegotiationStatus.COUNTERED,
                        terms = counterTerms,
                        lastOfferFromClubId = negotiation.buyerClubId,
                        expiresEpochDay = max(
                            negotiation.expiresEpochDay,
                            date.plusDays(expiryDays(date)).epochDay,
                        ),
                        history = negotiation.history + OfferRecord(
                            date.epochDay, negotiation.buyerClubId, counterTerms, "contraproposta",
                        ),
                    )
                    var result = updateNegotiation(career, updated)
                    val seq = "counter-${updated.history.size}"
                    result = releasePost(result, date, negotiation, oldReserved, seq)
                    result = reservePost(result, date, updated, seq)
                    result
                }
            }
            else -> withdrawByCpu(
                career, date, negotiation,
                "comprador desistiu: preço pedido muito acima do valor",
            )
        }
    }

    private fun counterByCpu(
        career: CareerState,
        date: GameDate,
        negotiation: NegotiationState,
        fromClubId: ClubId,
        terms: NegotiationTerms,
    ): CareerState {
        val updated = negotiation.copy(
            status = NegotiationStatus.COUNTERED,
            terms = terms,
            lastOfferFromClubId = fromClubId,
            expiresEpochDay = max(
                negotiation.expiresEpochDay,
                date.plusDays(expiryDays(date)).epochDay,
            ),
            history = negotiation.history + OfferRecord(
                date.epochDay, fromClubId, terms, "contraproposta",
            ),
        )
        return updateNegotiation(career, updated)
    }

    private fun closeByCpu(
        career: CareerState,
        date: GameDate,
        negotiation: NegotiationState,
        byClubId: ClubId,
        response: String,
    ): CareerState {
        val reserved = FinanceEngine.reservedByNegotiationEur(negotiation)
        val updated = negotiation.copy(
            status = NegotiationStatus.REJECTED,
            history = negotiation.history + OfferRecord(
                date.epochDay, byClubId, negotiation.terms, response,
            ),
        )
        var result = updateNegotiation(career, updated)
        result = releasePost(result, date, negotiation, reserved, "final")
        return result
    }

    private fun withdrawByCpu(
        career: CareerState,
        date: GameDate,
        negotiation: NegotiationState,
        response: String,
    ): CareerState {
        val reserved = FinanceEngine.reservedByNegotiationEur(negotiation)
        val updated = negotiation.copy(
            status = NegotiationStatus.WITHDRAWN,
            history = negotiation.history + OfferRecord(
                date.epochDay, negotiation.buyerClubId, negotiation.terms, response,
            ),
        )
        var result = updateNegotiation(career, updated)
        result = releasePost(result, date, negotiation, reserved, "final")
        return result
    }

    /** Reescala entrada/parcelas para uma nova taxa, fechando a soma exata. */
    private fun rescaleFee(terms: NegotiationTerms, newFeeEur: Long): NegotiationTerms {
        if (terms.installmentCount == 0 || terms.feeEur == 0L) {
            return terms.copy(feeEur = newFeeEur, upfrontEur = newFeeEur, installmentEur = 0L)
        }
        val upfrontShare = terms.upfrontEur.toDouble() / terms.feeEur.toDouble()
        var installment = ((newFeeEur * (1.0 - upfrontShare)) / terms.installmentCount).toLong()
        if (installment < 0L) installment = 0L
        val upfront = newFeeEur - installment * terms.installmentCount.toLong()
        return terms.copy(
            feeEur = newFeeEur,
            upfrontEur = upfront,
            installmentEur = installment,
        )
    }

    // ==================================================================
    // Aceite, decisão do jogador e execução
    // ==================================================================

    /**
     * Aceite interno: registra o aceite, ouve o jogador e tenta executar.
     * Jogador recusando encerra como `REJECTED`; validação falhando deixa
     * `ACCEPTED` com `failureReason` para retry diário.
     */
    private fun acceptInternal(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        negotiationId: Long,
        byClubId: ClubId,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        acceptanceNote: String = "aceita",
    ): CareerState {
        val negotiation = findNegotiation(career, negotiationId) ?: return career
        val player = career.players[negotiation.playerId] ?: return career
        val base = playerBases[negotiation.playerId] ?: return career

        val accepted = negotiation.copy(
            status = NegotiationStatus.ACCEPTED,
            history = negotiation.history + OfferRecord(
                date.epochDay, byClubId, negotiation.terms, acceptanceNote,
            ),
        )
        var result = updateNegotiation(career, accepted)

        val decision = playerDecision(result, player, base, negotiation, clubBases, seasonYear)
        if (!decision.first) {
            val reserved = FinanceEngine.reservedByNegotiationEur(accepted)
            val rejected = accepted.copy(
                status = NegotiationStatus.REJECTED,
                history = accepted.history + OfferRecord(
                    date.epochDay, negotiation.buyerClubId, negotiation.terms,
                    "recusada pelo jogador: ${decision.second}",
                ),
            )
            result = updateNegotiation(result, rejected)
            result = releasePost(result, date, accepted, reserved, "final")
            return result
        }
        val current = findNegotiation(result, negotiationId) ?: return result
        return tryExecuteAccepted(result, date, seasonYear, current, playerBases)
    }

    /** Tenta executar um aceite; falha de validação vira motivo legível. */
    private fun tryExecuteAccepted(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        negotiation: NegotiationState,
        playerBases: Map<PlayerId, PlayerBase>,
    ): CareerState {
        val player = career.players[negotiation.playerId] ?: return career
        val invalid = validateDeal(
            career, date, seasonYear, negotiation.kind, player,
            negotiation.buyerClubId, negotiation.sellerClubId, negotiation.terms,
            excludeReservedEur = FinanceEngine.reservedByNegotiationEur(negotiation),
            checkBuyerEconomics = true,
        )
        if (invalid != null) {
            if (negotiation.failureReason == invalid) return career
            val pending = negotiation.copy(
                failureReason = invalid,
                history = negotiation.history + OfferRecord(
                    date.epochDay, negotiation.buyerClubId, negotiation.terms,
                    "execução pendente: $invalid",
                ),
            )
            return updateNegotiation(career, pending)
        }
        return executeDeal(career, date, seasonYear, negotiation, playerBases)
    }

    /**
     * Decisão do jogador (determinística e auditável): salário relativo,
     * papel projetado, reputação do comprador, moral, duração e, em
     * empréstimo, chance de minutos. Devolve aceite + motivo legível.
     */
    private fun playerDecision(
        career: CareerState,
        player: PlayerCareerState,
        base: PlayerBase,
        negotiation: NegotiationState,
        clubBases: Map<ClubId, ClubBase>,
        seasonYear: Int,
    ): Pair<Boolean, String> {
        val terms = negotiation.terms
        val buyerClubId = negotiation.buyerClubId
        val sellerClubId = negotiation.sellerClubId

        if (negotiation.kind == NegotiationKind.LOAN) {
            var score = when (player.squadRole) {
                SquadRole.KEY_PLAYER -> -3
                SquadRole.FIRST_TEAM -> -1
                SquadRole.ROTATION -> 1
                SquadRole.BACKUP -> 2
                SquadRole.YOUTH -> 2
            }
            if (player.loanListed) score += 3
            if (player.morale < 40) score += 1
            if (base.age <= 21) score += 1
            val buyerLevel = squadLevel(career, buyerClubId)
            val sellerLevel = if (sellerClubId != null) squadLevel(career, sellerClubId) else buyerLevel
            if (buyerLevel < sellerLevel - 3.0) score += 2
            if (buyerLevel > sellerLevel + 3.0) score -= 1
            return if (score >= 0) {
                true to "aceitou o empréstimo em busca de minutos"
            } else {
                false to "não quer sair emprestado agora"
            }
        }

        val currentWage = player.contract?.weeklyWageEur ?: base.weeklyWageEur
        val ratio = if (currentWage <= 0L) 2.0 else terms.weeklyWageEur.toDouble() / currentWage
        // Degraus acima de 1,25: dinheiro continua convencendo. Sem eles,
        // dobrar o salário valia o mesmo que +25% e 133 jogadores da base
        // v1 recusavam qualquer oferta do clube mediano da liga (réplica
        // tools/replica_salarios_renovacao.py, 17 dez 2026).
        var score = when {
            ratio >= 2.25 -> 6
            ratio >= 1.75 -> 5
            ratio >= 1.40 -> 4
            ratio >= 1.25 -> 3
            ratio >= 1.10 -> 2
            ratio >= 1.00 -> 1
            ratio >= 0.90 -> 0
            ratio >= 0.80 -> -2
            else -> -4
        }

        if (negotiation.kind != NegotiationKind.RENEWAL) {
            val projected = projectedRole(career, buyerClubId, player, base.age)
            val roleDelta = player.squadRole.ordinal - projected.ordinal
            score += when {
                roleDelta > 0 -> 2
                roleDelta == 0 -> 1
                roleDelta == -1 -> -1
                else -> -3
            }
            val buyerReputation = clubBases[buyerClubId]?.reputation ?: 50
            val sellerReputation = sellerClubId?.let { clubBases[it]?.reputation } ?: 40
            val reputationDelta = buyerReputation - sellerReputation
            score += when {
                reputationDelta >= 15 -> 2
                reputationDelta >= 5 -> 1
                reputationDelta <= -15 -> -2
                reputationDelta <= -5 -> -1
                else -> 0
            }
            if (player.morale < 35) score += 2
            if (player.morale > 75 && ratio < 1.25) score -= 1
            if (negotiation.kind == NegotiationKind.FREE_AGENT) score += 1
        } else {
            if (player.morale < 35) score -= 2
            if (player.morale > 65) score += 1
            val topLevel = topOverallsAverage(career, buyerClubId, 3) ?: 0.0
            if (player.currentOverall >= topLevel - 1.0 && ratio < 1.10) score -= 2
            // Alavancagem na renovação: jogador-chave e jovem de elite não
            // renovam pelo mesmo salário. Sem isto, 86% da base v1 (e
            // 185/194 jovens <=21 com potential >=85) aceitava renovar sem
            // aumento e a folha nunca inflacionava por renovação (réplica
            // tools/replica_salarios_renovacao.py, 17 dez 2026).
            val hasLeverage = player.squadRole == SquadRole.KEY_PLAYER ||
                (base.age <= 23 &&
                    (player.currentPotential >= 85 ||
                        player.currentPotential >= player.currentOverall + 6))
            if (hasLeverage && ratio < 1.10) score -= 2
            val yearsLeft = player.contract?.let { it.untilSeasonYear - seasonYear } ?: 0
            if (yearsLeft <= 1 && base.age <= 28 && ratio < 1.20 && player.squadRole == SquadRole.KEY_PLAYER) {
                score -= 1
            }
        }

        if (terms.contractYears >= 4 && (base.age >= 30 || ratio >= 1.0)) score += 1
        if (terms.contractYears == 1 && base.age <= 27) score -= 1

        return if (score >= 1) {
            true to "aceitou salário, papel e projeto"
        } else {
            false to "salário/papel abaixo do esperado para o momento dele"
        }
    }

    private fun squadLevel(career: CareerState, clubId: ClubId): Double =
        topOverallsAverage(career, clubId, 18) ?: 65.0

    /** Média dos [count] maiores overalls seniores do clube. */
    private fun topOverallsAverage(
        career: CareerState,
        clubId: ClubId,
        count: Int,
    ): Double? {
        val overalls = seniorOverallsByClub(career)[clubId]
        if (overalls == null || overalls.isEmpty()) return null
        val take = min(count, overalls.size)
        var sum = 0
        for (index in overalls.size - take until overalls.size) {
            sum += overalls[index]
        }
        return sum.toDouble() / take
    }

    /**
     * Papel projetado no elenco do clube pelo overall relativo: entre os 3
     * melhores é titular absoluto, entre os 11 é titular, até o 18º é
     * rotação; abaixo disso, reserva (ou base, se jovem).
     */
    /** Quantos profissionais do clube estão acima do jogador. */
    private fun projectedRank(
        career: CareerState,
        clubId: ClubId,
        player: PlayerCareerState,
    ): Int {
        // Overalls seniores do clube ordenados (cache abaixo): o
        // próprio jogador nunca conta (overall não é maior que si
        // mesmo), então a contagem por busca binária é a mesma da
        // varredura do mundo.
        val overalls = seniorOverallsByClub(career)[clubId] ?: return 0
        var low = 0
        var high = overalls.size
        while (low < high) {
            val mid = (low + high) / 2
            if (overalls[mid] <= player.currentOverall) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return overalls.size - low
    }

    internal fun projectedRole(
        career: CareerState,
        clubId: ClubId,
        player: PlayerCareerState,
        age: Int,
    ): SquadRole {
        val rank = projectedRank(career, clubId, player)
        return when {
            rank <= 2 -> SquadRole.KEY_PLAYER
            rank <= 10 -> SquadRole.FIRST_TEAM
            rank <= 17 -> SquadRole.ROTATION
            age <= 21 -> SquadRole.YOUTH
            else -> SquadRole.BACKUP
        }
    }

    /**
     * Execução completa de um acordo aceito e validado: dinheiro no ledger
     * (entrada agora, parcelas agendadas), sell-on do contrato antigo,
     * contadores de orçamento pelo valor comprometido, contrato novo,
     * papel recalculado, histórico registrado, reserva liberada e demais
     * negociações ativas pelo jogador encerradas.
     */
    private fun executeDeal(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        negotiation: NegotiationState,
        playerBases: Map<PlayerId, PlayerBase>,
    ): CareerState {
        val player = career.players[negotiation.playerId] ?: return career
        val base = playerBases[negotiation.playerId]
        val age = base?.age ?: 25
        val terms = negotiation.terms
        val buyerClubId = negotiation.buyerClubId
        val sellerClubId = negotiation.sellerClubId
        val reserved = FinanceEngine.reservedByNegotiationEur(negotiation)
        var result = career

        // Dinheiro e contadores de orçamento (compromisso, não caixa).
        when (negotiation.kind) {
            NegotiationKind.TRANSFER, NegotiationKind.LOAN -> {
                val seller = requireNotNull(sellerClubId)
                val paidType = if (negotiation.kind == NegotiationKind.TRANSFER) {
                    FinanceEntryType.TRANSFER_FEE_PAID
                } else {
                    FinanceEntryType.LOAN_FEE_PAID
                }
                val receivedType = if (negotiation.kind == NegotiationKind.TRANSFER) {
                    FinanceEntryType.TRANSFER_FEE_RECEIVED
                } else {
                    FinanceEntryType.LOAN_FEE_RECEIVED
                }
                if (terms.upfrontEur > 0L) {
                    result = FinanceEngine.post(
                        result, "transfer:${negotiation.id}:fee-paid", date, buyerClubId,
                        paidType, -terms.upfrontEur,
                        counterpartyClubId = seller, playerId = negotiation.playerId,
                        detail = "Entrada da negociação ${negotiation.id}",
                    )
                    result = FinanceEngine.post(
                        result, "transfer:${negotiation.id}:fee-received", date, seller,
                        receivedType, terms.upfrontEur,
                        counterpartyClubId = buyerClubId, playerId = negotiation.playerId,
                        detail = "Entrada da negociação ${negotiation.id}",
                    )
                }
                if (terms.signingBonusEur > 0L) {
                    result = FinanceEngine.post(
                        result, "transfer:${negotiation.id}:signing-bonus", date, buyerClubId,
                        FinanceEntryType.SIGNING_BONUS_PAID, -terms.signingBonusEur,
                        counterpartyClubId = seller, playerId = negotiation.playerId,
                        detail = "Bônus de assinatura",
                    )
                }
                result = adjustTransferCounters(
                    result, buyerClubId, spendDelta = terms.feeEur + terms.signingBonusEur,
                )
                result = adjustTransferCounters(result, seller, incomeDelta = terms.feeEur)
                result = scheduleInstallments(result, date, negotiation, buyerClubId, seller)

                // Sell-on do contrato antigo, sobre a taxa total da venda.
                val oldContract = player.contract
                if (negotiation.kind == NegotiationKind.TRANSFER &&
                    oldContract != null &&
                    oldContract.sellOnPercent > 0 &&
                    oldContract.sellOnClubId != null &&
                    oldContract.sellOnClubId != seller &&
                    terms.feeEur > 0L
                ) {
                    val beneficiary = oldContract.sellOnClubId
                    val amount = terms.feeEur * oldContract.sellOnPercent.toLong() / 100L
                    if (amount > 0L && result.clubs.containsKey(beneficiary)) {
                        result = FinanceEngine.post(
                            result, "transfer:${negotiation.id}:sell-on-paid", date, seller,
                            FinanceEntryType.SELL_ON_PAID, -amount,
                            counterpartyClubId = beneficiary, playerId = negotiation.playerId,
                            detail = "Percentual de venda futura de ${oldContract.sellOnPercent}% da venda",
                        )
                        result = FinanceEngine.post(
                            result, "transfer:${negotiation.id}:sell-on-received", date, beneficiary,
                            FinanceEntryType.SELL_ON_RECEIVED, amount,
                            counterpartyClubId = seller, playerId = negotiation.playerId,
                            detail = "Percentual de venda futura de ${oldContract.sellOnPercent}% da venda",
                        )
                        result = adjustTransferCounters(result, seller, spendDelta = amount)
                        result = adjustTransferCounters(result, beneficiary, incomeDelta = amount)
                    }
                }
            }
            NegotiationKind.FREE_AGENT -> {
                if (terms.signingBonusEur > 0L) {
                    result = FinanceEngine.post(
                        result, "transfer:${negotiation.id}:signing-bonus", date, buyerClubId,
                        FinanceEntryType.SIGNING_BONUS_PAID, -terms.signingBonusEur,
                        playerId = negotiation.playerId,
                        detail = "Bônus de assinatura de agente livre",
                    )
                    result = adjustTransferCounters(
                        result, buyerClubId, spendDelta = terms.signingBonusEur,
                    )
                }
            }
            NegotiationKind.RENEWAL -> {
                if (terms.signingBonusEur > 0L) {
                    result = FinanceEngine.post(
                        result, "transfer:${negotiation.id}:signing-bonus", date, buyerClubId,
                        FinanceEntryType.SIGNING_BONUS_PAID, -terms.signingBonusEur,
                        playerId = negotiation.playerId,
                        detail = "Bônus de renovação",
                    )
                    result = adjustTransferCounters(
                        result, buyerClubId, spendDelta = terms.signingBonusEur,
                    )
                }
            }
        }

        // Estado do jogador depois do acordo.
        val updatedPlayer = when (negotiation.kind) {
            NegotiationKind.TRANSFER, NegotiationKind.FREE_AGENT -> player.copy(
                clubId = buyerClubId,
                loan = null,
                contract = ContractState(
                    untilSeasonYear = seasonYear + terms.contractYears - 1,
                    weeklyWageEur = terms.weeklyWageEur,
                    releaseClauseEur = terms.releaseClauseEur,
                    sellOnPercent = if (negotiation.kind == NegotiationKind.TRANSFER) {
                        terms.sellOnPercent
                    } else {
                        0
                    },
                    sellOnClubId = if (negotiation.kind == NegotiationKind.TRANSFER &&
                        terms.sellOnPercent > 0
                    ) {
                        sellerClubId
                    } else {
                        null
                    },
                ),
                squadRole = projectedRole(result, buyerClubId, player, age),
                morale = (player.morale + 5).coerceIn(0, 100),
                tacticalFamiliarity = 30,
                promisedMinutesPerMatch = null,
                promiseDebtMinutes = 0,
                transferListed = false,
                loanListed = false,
            )
            NegotiationKind.LOAN -> player.copy(
                clubId = buyerClubId,
                loan = LoanState(
                    parentClubId = requireNotNull(sellerClubId),
                    untilSeasonYear = seasonYear,
                    wageSharePercent = terms.loanWageSharePercent,
                    loanFeeEur = terms.feeEur,
                    buyOptionEur = terms.loanBuyOptionEur,
                    buyObligationMinutes = terms.loanBuyObligationMinutes,
                    recallAllowed = terms.loanRecallAllowed,
                ),
                squadRole = projectedRole(result, buyerClubId, player, age),
                morale = (player.morale + 2).coerceIn(0, 100),
                tacticalFamiliarity = 35,
                promisedMinutesPerMatch = null,
                promiseDebtMinutes = 0,
                transferListed = false,
                loanListed = false,
            )
            NegotiationKind.RENEWAL -> {
                val oldContract = player.contract
                player.copy(
                    contract = ContractState(
                        untilSeasonYear = max(
                            oldContract?.untilSeasonYear ?: seasonYear,
                            seasonYear + terms.contractYears - 1,
                        ),
                        weeklyWageEur = terms.weeklyWageEur,
                        releaseClauseEur = terms.releaseClauseEur,
                        sellOnPercent = oldContract?.sellOnPercent ?: 0,
                        sellOnClubId = oldContract?.sellOnClubId,
                    ),
                    morale = (player.morale + 3).coerceIn(0, 100),
                )
            }
        }
        // Quem assina deixa de ser agente livre no mesmo passo: manter o
        // registro com clube novo viola a invariante da carreira antes de
        // o rastreio diário (trackFreeAgents) ter chance de limpar.
        val playersAfterDeal =
            result.players + (player.playerId to updatedPlayer)
        CareerState.markPlayersValidated(playersAfterDeal)
        CareerState.markGeneratedSubsetValidated(
            result.generatedPlayers, playersAfterDeal,
        )
        result = result.copy(
            players = playersAfterDeal,
            retirement = if (updatedPlayer.clubId != null) {
                result.retirement.copy(
                    freeAgentSinceEpochDay =
                        result.retirement.freeAgentSinceEpochDay - player.playerId,
                )
            } else {
                result.retirement
            },
        )

        // Histórico, conclusão e liberação da reserva.
        result = result.copy(
            market = result.market.copy(
                history = result.market.history + TransferRecord(
                    epochDay = date.epochDay,
                    kind = negotiation.kind,
                    playerId = negotiation.playerId,
                    fromClubId = sellerClubId,
                    toClubId = buyerClubId,
                    feeEur = terms.feeEur,
                    weeklyWageEur = when (negotiation.kind) {
                        NegotiationKind.LOAN -> player.contract?.weeklyWageEur ?: 0L
                        else -> terms.weeklyWageEur
                    },
                ),
            ),
        )
        val completed = negotiation.copy(
            status = NegotiationStatus.COMPLETED,
            failureReason = "",
            history = negotiation.history + OfferRecord(
                date.epochDay, buyerClubId, terms, "executada",
            ),
        )
        result = updateNegotiation(result, completed)
        result = releasePost(result, date, negotiation, reserved, "final")

        // Outras negociações ativas pelo mesmo jogador morrem com a execução.
        val others = result.market.negotiations.filter {
            it.id != negotiation.id &&
                it.playerId == negotiation.playerId &&
                it.status.isActive
        }
        for (other in others) {
            val otherReserved = FinanceEngine.reservedByNegotiationEur(other)
            val closed = other.copy(
                status = NegotiationStatus.EXPIRED,
                history = other.history + OfferRecord(
                    date.epochDay, other.buyerClubId, other.terms,
                    "encerrada: jogador negociado com outro clube",
                ),
            )
            result = updateNegotiation(result, closed)
            result = releasePost(result, date, other, otherReserved, "final")
        }
        return result
    }

    private fun adjustTransferCounters(
        career: CareerState,
        clubId: ClubId,
        spendDelta: Long = 0L,
        incomeDelta: Long = 0L,
    ): CareerState {
        val club = career.clubs[clubId] ?: return career
        val finance = club.finance.copy(
            seasonTransferSpendEur = club.finance.seasonTransferSpendEur + spendDelta,
            seasonTransferIncomeEur = club.finance.seasonTransferIncomeEur + incomeDelta,
        )
        val newClubs = career.clubs + (clubId to club.copy(finance = finance))
        CareerState.markClubsValidated(newClubs)
        CareerState.markTacticsSubsetValidated(career.tactics, newClubs)
        return career.copy(clubs = newClubs)
    }

    private fun scheduleInstallments(
        career: CareerState,
        date: GameDate,
        negotiation: NegotiationState,
        payerClubId: ClubId,
        receiverClubId: ClubId,
    ): CareerState {
        val terms = negotiation.terms
        if (terms.installmentCount == 0 || terms.installmentEur == 0L) return career
        var nextId = career.market.nextInstallmentId
        val installments = (1..terms.installmentCount).map { index ->
            val due = plusMonths(date, terms.installmentIntervalMonths * index)
            InstallmentState(
                id = nextId++,
                negotiationId = negotiation.id,
                playerId = negotiation.playerId,
                payerClubId = payerClubId,
                receiverClubId = receiverClubId,
                amountEur = terms.installmentEur,
                dueEpochDay = due.epochDay,
            )
        }
        return career.copy(
            market = career.market.copy(
                installments = career.market.installments + installments,
                nextInstallmentId = nextId,
            ),
        )
    }

    /** Soma meses a uma data, prendendo o dia ao fim do mês de destino. */
    internal fun plusMonths(date: GameDate, months: Int): GameDate {
        val total = date.year * 12 + (date.month - 1) + months
        val year = total / 12
        val month = total % 12 + 1
        val day = min(date.day, GameDate.daysInMonth(year, month))
        return GameDate(year, month, day)
    }

    // ==================================================================
    // Validação única (jogador, CPU e IA passam por aqui)
    // ==================================================================

    /**
     * Devolve o motivo da recusa, ou `null` se o acordo pode executar.
     * [excludeReservedEur] é a reserva da própria negociação, que não pode
     * bloquear a si mesma. [checkBuyerEconomics] desligado só para
     * contraproposta do vendedor (pedido, não compromisso do comprador).
     */
    private fun validateDeal(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        kind: NegotiationKind,
        player: PlayerCareerState,
        buyerClubId: ClubId,
        sellerClubId: ClubId?,
        terms: NegotiationTerms,
        excludeReservedEur: Long,
        checkBuyerEconomics: Boolean,
    ): String? {
        if (career.clubs[buyerClubId] == null) return "Clube comprador desconhecido."
        if (sellerClubId != null && career.clubs[sellerClubId] == null) {
            return "Clube vendedor desconhecido."
        }
        val owner = ownerClubId(player)

        // Consistência do tipo de acordo com o estado do jogador.
        when (kind) {
            NegotiationKind.TRANSFER -> {
                if (owner == null) return "Jogador sem clube é agente livre, não transferência."
                if (sellerClubId != owner) return "Vendedor não é o dono do contrato."
                if (buyerClubId == owner) return "Comprador já é o dono do contrato."
            }
            NegotiationKind.LOAN -> {
                if (owner == null) return "Jogador sem clube não sai emprestado."
                if (sellerClubId != owner) return "Quem empresta não é o dono do contrato."
                if (buyerClubId == owner) return "Clube não empresta para si mesmo."
                if (player.loan != null) return "Jogador já está emprestado."
                if (player.contract == null) return "Jogador sem contrato não sai emprestado."
            }
            NegotiationKind.FREE_AGENT -> {
                if (player.clubId != null || player.loan != null) {
                    return "Jogador tem clube; não é agente livre."
                }
                if (terms.feeEur != 0L) return "Agente livre não tem taxa de transferência."
            }
            NegotiationKind.RENEWAL -> {
                if (owner == null || buyerClubId != owner || sellerClubId != owner) {
                    return "Renovação é com o clube dono do contrato."
                }
                if (player.contract == null) return "Jogador sem contrato vigente para renovar."
            }
        }

        // Termos estruturais.
        if (kind != NegotiationKind.LOAN) {
            if (terms.contractYears !in 1..5) return "Contrato deve ter de 1 a 5 anos."
            if (terms.weeklyWageEur <= 0L) return "Salário semanal deve ser positivo."
        }
        if (terms.releaseClauseEur != null && terms.releaseClauseEur <= 0L) {
            return "Cláusula de rescisão deve ser positiva."
        }
        if (terms.sellOnPercent > 0 && kind != NegotiationKind.TRANSFER) {
            return "Sell-on só existe em transferência."
        }
        if (terms.loanBuyObligationMinutes != null && terms.loanBuyObligationMinutes <= 0) {
            return "Obrigação de compra precisa de minutos positivos."
        }

        // Janela universal.
        if ((kind == NegotiationKind.TRANSFER || kind == NegotiationKind.LOAN) &&
            windowAt(date) == null
        ) {
            return "Janela de transferências fechada."
        }

        // Elencos físicos depois do movimento.
        if (kind != NegotiationKind.RENEWAL) {
            val buyerBefore = squadSize(career, buyerClubId)
            // Jovem da base (papel YOUTH) não ocupa vaga profissional —
            // salvo se o papel projetado na chegada for profissional
            // (entre os 18 melhores), caso em que ocupa sim.
            val incomingSenior = player.clubId != buyerClubId &&
                (player.squadRole != SquadRole.YOUTH ||
                    projectedRank(career, buyerClubId, player) <= 17)
            val buyerAfter = buyerBefore + if (incomingSenior) 1 else 0
            if (buyerAfter > buyerBefore && buyerAfter > MAX_SQUAD_SIZE) {
                return "Elenco do comprador passaria de $MAX_SQUAD_SIZE jogadores."
            }
            if (sellerClubId != null && sellerClubId != buyerClubId) {
                val sellerBefore = squadSize(career, sellerClubId)
                val outgoingSenior = player.clubId == sellerClubId &&
                    player.squadRole != SquadRole.YOUTH
                val sellerAfter = sellerBefore - if (outgoingSenior) 1 else 0
                if (sellerAfter < sellerBefore && sellerAfter < MIN_SQUAD_SIZE) {
                    return "Elenco do vendedor cairia abaixo de $MIN_SQUAD_SIZE jogadores."
                }
            }
        }

        if (!checkBuyerEconomics) return null

        // Orçamento de transferência (taxa + bônus comprometidos).
        val budgetAmount = when (kind) {
            NegotiationKind.TRANSFER, NegotiationKind.LOAN ->
                terms.feeEur + terms.signingBonusEur
            NegotiationKind.FREE_AGENT, NegotiationKind.RENEWAL ->
                terms.signingBonusEur
        }
        val available = FinanceEngine.availableTransferBudgetEur(career, buyerClubId) +
            excludeReservedEur
        if (budgetAmount > available) {
            return "Orçamento de transferência insuficiente para taxa e bônus."
        }

        // Margem salarial sobre o aumento de folha.
        val wageDelta = wageDeltaWeeklyEur(career, kind, player, buyerClubId, terms)
        if (wageDelta > FinanceEngine.wageMarginWeeklyEur(career, buyerClubId)) {
            return "Margem salarial insuficiente para o novo salário."
        }

        // Saúde financeira.
        val health = FinanceEngine.healthFor(career, buyerClubId)
        if (budgetAmount > 0L && !health.canPayTransferFees) {
            return "Saúde financeira ($health) não permite pagar taxa/bônus."
        }
        if (wageDelta > 0L && !health.canIncreaseWageBill) {
            return "Saúde financeira ($health) não permite aumentar a folha."
        }
        return null
    }

    /** Aumento semanal de folha do comprador se o acordo executar. */
    private fun wageDeltaWeeklyEur(
        career: CareerState,
        kind: NegotiationKind,
        player: PlayerCareerState,
        buyerClubId: ClubId,
        terms: NegotiationTerms,
    ): Long = when (kind) {
        NegotiationKind.TRANSFER -> {
            val alreadyPaid = if (player.clubId == buyerClubId) {
                FinanceEngine.wageContributionWeeklyEur(player, buyerClubId)
            } else {
                0L
            }
            terms.weeklyWageEur - alreadyPaid
        }
        NegotiationKind.LOAN -> {
            val wage = player.contract?.weeklyWageEur ?: 0L
            FinanceEngine.wageShareEur(wage, terms.loanWageSharePercent)
        }
        NegotiationKind.FREE_AGENT -> terms.weeklyWageEur
        NegotiationKind.RENEWAL -> {
            val current = FinanceEngine.wageContributionWeeklyEur(player, buyerClubId)
            val loan = player.loan
            val updated = if (loan != null && player.clubId != buyerClubId) {
                terms.weeklyWageEur -
                    FinanceEngine.wageShareEur(terms.weeklyWageEur, loan.wageSharePercent)
            } else {
                terms.weeklyWageEur
            }
            updated - current
        }
    }

    // ==================================================================
    // Utilidades de estado
    // ==================================================================

    /** Dono do contrato: clube de origem se emprestado, senão o clube atual. */
    internal fun ownerClubId(player: PlayerCareerState): ClubId? =
        player.loan?.parentClubId ?: player.clubId

    /**
     * Elenco profissional: jogadores no clube hoje com papel profissional
     * (emprestados contam; jovem da base com papel YOUTH não ocupa vaga
     * do elenco profissional nem segura o mínimo do vendedor).
     */
    internal fun squadSize(career: CareerState, clubId: ClubId): Int =
        squadSizesByClub(career)[clubId] ?: 0

    // Cache de uma entrada dos elencos seniores (tamanhos e overalls
    // ordenados por clube), por identidade do mapa de jogadores
    // (mesma ressalva do ValidationCache). Entre duas leituras o
    // mundo muda de poucos jogadores; o diff ajusta só os clubes
    // afetados em vez de varrer ~5 mil jogadores por validação/
    // papel projetado. Mudança em massa reconstrói.
    private var cachedSquadPlayers:
        Map<PlayerId, PlayerCareerState>? = null
    private var cachedSquadPlayersSize: Int = -1
    private var cachedSquadSizes: Map<ClubId, Int> = emptyMap()
    private var cachedSeniorOveralls: Map<ClubId, IntArray> = emptyMap()

    /** Tamanhos de elenco profissional de todos os clubes. */
    internal fun squadSizesByClub(career: CareerState): Map<ClubId, Int> {
        ensureSquadCache(career)
        return cachedSquadSizes
    }

    private fun seniorOverallsByClub(
        career: CareerState,
    ): Map<ClubId, IntArray> {
        ensureSquadCache(career)
        return cachedSeniorOveralls
    }

    private fun ensureSquadCache(career: CareerState) {
        synchronized(this) {
            if (cachedSquadPlayers === career.players &&
                cachedSquadPlayersSize == career.players.size
            ) {
                return
            }
            val previous = cachedSquadPlayers
            if (previous != null && previous.size == career.players.size) {
                val changed = ArrayList<
                    Pair<PlayerCareerState, PlayerCareerState>,
                    >()
                var tooMany = false
                for ((playerId, player) in career.players) {
                    val old = previous[playerId]
                    if (old == null) {
                        tooMany = true
                        break
                    }
                    if (old !== player &&
                        (old.clubId != player.clubId ||
                            old.squadRole != player.squadRole ||
                            old.currentOverall != player.currentOverall)
                    ) {
                        changed += old to player
                        if (changed.size > 128) {
                            tooMany = true
                            break
                        }
                    }
                }
                if (!tooMany) {
                    if (changed.isNotEmpty()) {
                        val overalls = HashMap(cachedSeniorOveralls)
                        val sizes = HashMap(cachedSquadSizes)
                        fun removeSenior(player: PlayerCareerState) {
                            val clubId = player.clubId ?: return
                            if (player.squadRole == SquadRole.YOUTH) return
                            val sorted = overalls[clubId] ?: return
                            overalls[clubId] =
                                removeSorted(sorted, player.currentOverall)
                            sizes[clubId] = (sizes[clubId] ?: 1) - 1
                        }
                        fun addSenior(player: PlayerCareerState) {
                            val clubId = player.clubId ?: return
                            if (player.squadRole == SquadRole.YOUTH) return
                            val sorted = overalls[clubId] ?: IntArray(0)
                            overalls[clubId] =
                                insertSorted(sorted, player.currentOverall)
                            sizes[clubId] = (sizes[clubId] ?: 0) + 1
                        }
                        for ((old, player) in changed) {
                            removeSenior(old)
                            addSenior(player)
                        }
                        cachedSeniorOveralls = overalls
                        cachedSquadSizes = sizes
                    }
                    cachedSquadPlayers = career.players
                    cachedSquadPlayersSize = career.players.size
                    return
                }
            }
            val grouped = HashMap<ClubId, MutableList<Int>>()
            for (player in career.players.values) {
                val clubId = player.clubId
                if (clubId != null && player.squadRole != SquadRole.YOUTH) {
                    grouped.getOrPut(clubId) { mutableListOf() } +=
                        player.currentOverall
                }
            }
            cachedSeniorOveralls = grouped.mapValues { (_, values) ->
                values.sorted().toIntArray()
            }
            cachedSquadSizes = grouped.mapValues { (_, values) -> values.size }
            cachedSquadPlayers = career.players
            cachedSquadPlayersSize = career.players.size
        }
    }

    private fun removeSorted(sorted: IntArray, value: Int): IntArray {
        val index = sorted.indexOf(value)
        if (index < 0) return sorted
        val result = IntArray(sorted.size - 1)
        sorted.copyInto(result, 0, 0, index)
        sorted.copyInto(result, index, index + 1, sorted.size)
        return result
    }

    private fun insertSorted(sorted: IntArray, value: Int): IntArray {
        var insertAt = sorted.size
        while (insertAt > 0 && sorted[insertAt - 1] > value) insertAt--
        val result = IntArray(sorted.size + 1)
        sorted.copyInto(result, 0, 0, insertAt)
        result[insertAt] = value
        sorted.copyInto(result, insertAt + 1, insertAt, sorted.size)
        return result
    }

    private fun expiryDays(date: GameDate): Int =
        if (windowAt(date) == "JANUARY") JANUARY_EXPIRY_DAYS else SUMMER_EXPIRY_DAYS

    private fun findNegotiation(career: CareerState, negotiationId: Long): NegotiationState? =
        career.market.negotiations.firstOrNull { it.id == negotiationId }

    private fun updateNegotiation(
        career: CareerState,
        updated: NegotiationState,
    ): CareerState {
        // Cópia da lista com substituição no índice (mesma ordem e
        // mesmo ID: distinct preservado sem revarrer a validação).
        val negotiations = career.market.negotiations.toMutableList()
        val index = negotiations.indexOfFirst { it.id == updated.id }
        if (index >= 0) negotiations[index] = updated
        com.kaiser.promanager.core.model.MarketState
            .markNegotiationsValidated(negotiations)
        return career.copy(
            market = career.market.copy(negotiations = negotiations),
        )
    }

    private fun reservePost(
        career: CareerState,
        date: GameDate,
        negotiation: NegotiationState,
        sequence: String,
    ): CareerState {
        val amount = FinanceEngine.reservedByNegotiationEur(negotiation)
        if (amount <= 0L) return career
        return FinanceEngine.post(
            career, "reserve:${negotiation.id}:$sequence", date, negotiation.buyerClubId,
            FinanceEntryType.NEGOTIATION_RESERVED, 0L,
            reservedEur = amount,
            counterpartyClubId = negotiation.sellerClubId,
            playerId = negotiation.playerId,
            detail = "Orçamento reservado pela negociação ${negotiation.id}",
        )
    }

    /**
     * Cancela toda negociação ativa de um jogador que está saindo do
     * mundo (aposentadoria/saída): status WITHDRAWN com o motivo no
     * histórico e reserva do comprador liberada no livro-caixa — inclusive
     * acordo já aceito e ainda não executado, que não pode executar sobre
     * jogador que não existe mais. Idempotente sem negociação ativa.
     */
    fun cancelForPlayerExit(
        career: CareerState,
        date: GameDate,
        playerId: PlayerId,
        reason: String,
    ): CareerState {
        var result = career
        val active = result.market.negotiations
            .filter { it.playerId == playerId && it.status.isActive }
            .sortedBy { it.id }
        for (negotiation in active) {
            val reserved = FinanceEngine.reservedByNegotiationEur(negotiation)
            val updated = negotiation.copy(
                status = NegotiationStatus.WITHDRAWN,
                failureReason = reason,
                history = negotiation.history + OfferRecord(
                    date.epochDay, negotiation.buyerClubId, negotiation.terms, reason,
                ),
            )
            result = updateNegotiation(result, updated)
            result = releasePost(result, date, negotiation, reserved, "player-exit")
        }
        return result
    }

    private fun releasePost(
        career: CareerState,
        date: GameDate,
        negotiation: NegotiationState,
        amountEur: Long,
        sequence: String,
    ): CareerState {
        if (amountEur <= 0L) return career
        return FinanceEngine.post(
            career, "release:${negotiation.id}:$sequence", date, negotiation.buyerClubId,
            FinanceEntryType.NEGOTIATION_RESERVATION_RELEASED, 0L,
            reservedEur = amountEur,
            counterpartyClubId = negotiation.sellerClubId,
            playerId = negotiation.playerId,
            detail = "Reserva liberada da negociação ${negotiation.id}",
        )
    }
}
