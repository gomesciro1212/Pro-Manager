package com.kaiser.promanager.core.finance

import com.kaiser.promanager.core.academy.AcademyEngine
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.FinanceLedgerEntry
import com.kaiser.promanager.core.model.FinancialHealth
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.staff.StaffEngine
import com.kaiser.promanager.core.text.PtBrFormat
import kotlin.math.max
import kotlin.math.min

/**
 * Finanças do núcleo: ledger único, folha, orçamentos, bilheteria e a
 * escada de saúde financeira.
 *
 * Regras que este objeto garante (e que o mercado consome, sem reimplementar):
 *
 * - **Ledger único e idempotente.** Todo euro que entra ou sai passa por
 *   [post] com uma chave única; repetir a mesma chave não lança de novo.
 *   O saldo em `ClubCareerState.balanceEur` é sempre o saldo anterior mais
 *   a soma dos lançamentos — caixa negativo é estado legítimo e visível,
 *   nunca escondido por clamp.
 * - **Orçamento de transferência é compromisso, não caixa.**
 *   `ClubFinanceState.transferBudgetEur` é o pote bruto da temporada;
 *   `seasonTransferSpendEur`/`seasonTransferIncomeEur` acumulam o valor
 *   *comprometido* (taxa cheia na execução, mesmo parcelada; bônus de
 *   assinatura e sell-on pago contam como gasto; taxa/sell-on recebidos
 *   contam como receita). Parcela futura é só caixa: quando vence, sai do
 *   saldo, mas não consome orçamento de novo. Quem atualiza os contadores
 *   é a execução do mercado; [post] sozinho não mexe neles.
 * - **Reserva é a última proposta do comprador.** Enquanto uma negociação
 *   está ativa, o orçamento do comprador fica comprometido pelo valor da
 *   última oferta *dele* (taxa + bônus; em agente livre/renovação, só o
 *   bônus). Contraproposta do vendedor não aumenta a reserva de quem não
 *   concordou com ela. A reserva também é registrada no ledger com valor 0
 *   no caixa ([FinanceEntryType.NEGOTIATION_RESERVED] /
 *   [FinanceEntryType.NEGOTIATION_RESERVATION_RELEASED]) para auditoria;
 *   a leitura corrente vem das negociações ativas, não da soma do ledger.
 * - **Folha com empréstimo dividido sem perder euro.** Quem recebe paga
 *   `salário * percentual / 100` (piso) e o clube de origem paga o resto;
 *   a soma dos dois lados é sempre o salário integral do contrato.
 * - **Comissão técnica na mesma folha, uma vez só.** Com a gestão
 *   inicializada (`CareerState.management.isInitialized`), a margem
 *   salarial ([wageMarginWeeklyEur]) e a queima líquida semanal já
 *   descontam a folha de staff ([StaffEngine.weeklyCostEur]) — quem
 *   monta `StaffBudgetInput` a partir da margem NÃO subtrai a folha de
 *   novo. A cobrança semanal da folha de staff é do coordenador de
 *   gestão (lançamento `STAFF_WAGES`); [processWeekly] continua cobrando
 *   só folha de jogadores, patrocínio e operação, para não duplicar.
 *   Sem gestão inicializada, nada muda em relação ao comportamento
 *   anterior.
 */
object FinanceEngine {

    /** Piso da referência de compromissos da saúde financeira. */
    private const val HEALTH_REFERENCE_FLOOR_EUR: Long = 500_000L

    /** Semanas de queima líquida que a referência de saúde considera. */
    private const val HEALTH_HORIZON_WEEKS: Long = 8L

    /** Capacidade assumida quando a base do clube não traz estádio. */
    private const val DEFAULT_STADIUM_CAPACITY: Int = 12_000

    /**
     * Dias de livro-caixa detalhado de clube da CPU. Lançamento
     * recorrente mais velho que isso é compactado por clube/tipo/ano
     * em [compactLedger]: sem isso são dezenas de milhares de
     * lançamentos por temporada (folha, patrocínio, operação,
     * bilheteria e comissão de ~198 clubes). Medido em regime: o
     * ledger era o maior motor de crescimento do save, +1,55 MB por
     * temporada com detalhe de 400 dias para todos; ninguém lê o
     * detalhe recorrente antigo da CPU, e 180 dias cobre a janela de
     * idempotência de qualquer reprocessamento (chave antiga carrega
     * data/semana passada, que a progressão monotônica nunca regenera).
     */
    const val CPU_LEDGER_DETAIL_RETENTION_DAYS: Long = 180L

    /**
     * Dias de livro-caixa detalhado do clube do usuário
     * (`CareerState.currentClubId`): a tela de finanças lê o ledger
     * dele, então o detalhe recorrente fica por 400 dias (temporada
     * corrente e a anterior) antes de virar resumo anual.
     */
    const val USER_LEDGER_DETAIL_RETENTION_DAYS: Long = 400L

    /**
     * Dias de detalhe de lançamento raro (prêmio, transferência,
     * parcela, bônus...) de clube da CPU antes de compactar por
     * clube/tipo/ano. [FinanceEntryType.BOARD_INJECTION] nunca
     * compacta: é a auditoria de aporte da diretoria (contagem de
     * aportes lê o ledger). Lançamento raro do clube do usuário
     * também nunca compacta.
     */
    const val CPU_RARE_LEDGER_RETENTION_DAYS: Long = 800L

    /** Tipos recorrentes de alto volume que a compactação resume. */
    private val COMPACTABLE_TYPES: Set<FinanceEntryType> = setOf(
        FinanceEntryType.TICKET_INCOME,
        FinanceEntryType.SPONSOR_INCOME,
        FinanceEntryType.WAGES_PAID,
        FinanceEntryType.OPERATING_COSTS,
        FinanceEntryType.ACADEMY_COSTS,
        FinanceEntryType.SCOUT_WAGES,
        FinanceEntryType.STAFF_WAGES,
        FinanceEntryType.NEGOTIATION_RESERVED,
        FinanceEntryType.NEGOTIATION_RESERVATION_RELEASED,
    )

    // ------------------------------------------------------------------
    // Folha salarial
    // ------------------------------------------------------------------

    /**
     * Quanto [clubId] paga por semana pelo contrato de [player]: salário
     * integral se ele joga lá sem empréstimo, a fatia combinada se está
     * emprestado *para* o clube, e o restante se está emprestado *pelo*
     * clube. Zero para quem não tem relação com o clube.
     */
    internal fun wageContributionWeeklyEur(player: PlayerCareerState, clubId: ClubId): Long {
        val wage = player.contract?.weeklyWageEur ?: return 0L
        val loan = player.loan
        return when {
            player.clubId == clubId && loan == null -> wage
            player.clubId == clubId && loan != null -> wageShareEur(wage, loan.wageSharePercent)
            loan != null && loan.parentClubId == clubId -> wage - wageShareEur(wage, loan.wageSharePercent)
            else -> 0L
        }
    }

    /** Fatia de [wageEur] correspondente a [sharePercent] (piso). */
    internal fun wageShareEur(wageEur: Long, sharePercent: Int): Long =
        wageEur * sharePercent.toLong() / 100L

    /**
     * Cache de uma entrada das folhas de todos os clubes, por identidade
     * do mapa de jogadores (estado imutável por convenção, mesma
     * ressalva do ValidationCache: mutação no lugar da mesma instância
     * com o mesmo tamanho não recalcula). Sem ele, cada leitura de
     * margem/saúde varria os ~5 mil jogadores do mundo, e laços por
     * clube (saúde semanal, elegibilidade da IA) pagavam 170 varreduras
     * pelo mesmo estado. O cálculo em lote é a mesma aritmética de
     * [wageContributionWeeklyEur] somada por clube de uma vez.
     */
    private var cachedPlayersMap: Map<PlayerId, PlayerCareerState>? = null
    private var cachedPlayersSize: Int = -1
    private var cachedWageBills: Map<ClubId, Long> = emptyMap()

    /** Soma (sinal +1) ou desconta (-1) a folha de [player] em [bills]. */
    private fun addWageContribution(
        bills: MutableMap<ClubId, Long>,
        player: PlayerCareerState,
        sign: Long,
    ) {
        val wage = player.contract?.weeklyWageEur ?: return
        val loan = player.loan
        val club = player.clubId
        when {
            club != null && loan == null ->
                bills[club] = (bills[club] ?: 0L) + sign * wage
            club != null && loan != null -> {
                val share = wageShareEur(wage, loan.wageSharePercent)
                bills[club] = (bills[club] ?: 0L) + sign * share
                if (loan.parentClubId != club) {
                    bills[loan.parentClubId] =
                        (bills[loan.parentClubId] ?: 0L) + sign * (wage - share)
                }
            }
            club == null && loan != null -> {
                val share = wageShareEur(wage, loan.wageSharePercent)
                bills[loan.parentClubId] =
                    (bills[loan.parentClubId] ?: 0L) + sign * (wage - share)
            }
        }
    }

    /** Folha salarial semanal total do clube, já com divisão de empréstimos. */
    fun wageBillWeeklyEur(career: CareerState, clubId: ClubId): Long {
        val players = career.players
        synchronized(this) {
            if (cachedPlayersMap === players && cachedPlayersSize == players.size) {
                return cachedWageBills[clubId] ?: 0L
            }
            // Diff contra o mapa cacheado: o estado muda de poucos
            // jogadores por vez (um acordo, um jogo), e refazer a folha
            // do mundo inteiro a cada troca de mapa era varredura de
            // ~5 mil jogadores por leitura de margem. Só as entradas
            // cuja referência mudou são descontadas/somadas; mudança
            // em massa (treino semanal) cai na varredura completa.
            val previous = cachedPlayersMap
            if (previous != null && previous.size == players.size) {
                val changed = ArrayList<Pair<PlayerCareerState, PlayerCareerState>>()
                var tooMany = false
                for ((playerId, player) in players) {
                    val old = previous[playerId]
                    if (old == null) {
                        tooMany = true
                        break
                    }
                    if (old !== player) {
                        // Só contrato/clube/empréstimo mexem na folha.
                        if (old.clubId != player.clubId ||
                            old.contract !== player.contract ||
                            old.loan !== player.loan
                        ) {
                            changed += old to player
                            if (changed.size > 128) {
                                tooMany = true
                                break
                            }
                        }
                    }
                }
                if (!tooMany) {
                    val bills = HashMap(cachedWageBills)
                    for ((old, player) in changed) {
                        addWageContribution(bills, old, -1L)
                        addWageContribution(bills, player, 1L)
                    }
                    cachedPlayersMap = players
                    cachedPlayersSize = players.size
                    cachedWageBills = bills
                    return bills[clubId] ?: 0L
                }
            }
            val bills = HashMap<ClubId, Long>()
            for (player in players.values) {
                addWageContribution(bills, player, 1L)
            }
            cachedPlayersMap = players
            cachedPlayersSize = players.size
            cachedWageBills = bills
            return bills[clubId] ?: 0L
        }
    }

    /**
     * Folha semanal da comissão técnica do clube. Zero sem gestão
     * inicializada: antes da comissão existir, os custos legados de
     * base/scout são cobrados pelos motores deles; depois, quem cobra é
     * a folha única de staff do coordenador, e esta leitura é o que
     * margem e queima descontam para o dinheiro não ser contado duas
     * vezes nem esquecido.
     */
    fun staffWageBillWeeklyEur(career: CareerState, clubId: ClubId): Long =
        if (career.management.isInitialized) {
            StaffEngine.weeklyCostEur(career.management.staff, clubId)
        } else {
            0L
        }

    /**
     * Margem semanal da folha: teto menos folha de jogadores e, com a
     * gestão inicializada, menos a folha de staff (pode ser negativa).
     * Mercado de jogadores e contratação de staff leem a mesma margem —
     * é o mesmo teto pagando os dois.
     */
    fun wageMarginWeeklyEur(career: CareerState, clubId: ClubId): Long {
        val club = career.clubs[clubId] ?: return 0L
        return club.finance.wageBudgetWeeklyEur -
            wageBillWeeklyEur(career, clubId) -
            staffWageBillWeeklyEur(career, clubId)
    }

    // ------------------------------------------------------------------
    // Orçamento de transferência e reservas
    // ------------------------------------------------------------------

    /**
     * Valor reservado por uma negociação ativa: última oferta do comprador
     * (taxa + bônus em transferência/empréstimo; só bônus em agente livre e
     * renovação). Negociação encerrada não reserva nada.
     */
    internal fun reservedByNegotiationEur(negotiation: NegotiationState): Long {
        if (!negotiation.status.isActive) return 0L
        val buyerTerms = negotiation.history
            .lastOrNull { it.fromClubId == negotiation.buyerClubId }
            ?.terms
            ?: negotiation.terms
        return when (negotiation.kind) {
            NegotiationKind.TRANSFER, NegotiationKind.LOAN ->
                buyerTerms.feeEur + buyerTerms.signingBonusEur
            NegotiationKind.FREE_AGENT, NegotiationKind.RENEWAL ->
                buyerTerms.signingBonusEur
        }
    }

    // Cache de uma entrada do reservado por comprador, por identidade
    // da lista de negociações (mesma ressalva do ValidationCache):
    // orçamento disponível é lido por tentativa da IA e varria todas
    // as negociações do mundo a cada leitura.
    private var cachedNegotiations: List<NegotiationState>? = null
    private var cachedNegotiationsSize: Int = -1
    private var cachedReservedByBuyer: Map<ClubId, Long> = emptyMap()

    /** Total reservado pelas negociações ativas em que [clubId] é comprador. */
    fun reservedTransferEur(career: CareerState, clubId: ClubId): Long {
        val negotiations = career.market.negotiations
        synchronized(this) {
            if (cachedNegotiations === negotiations &&
                cachedNegotiationsSize == negotiations.size
            ) {
                return cachedReservedByBuyer[clubId] ?: 0L
            }
            val reserved = HashMap<ClubId, Long>()
            for (negotiation in negotiations) {
                val amount = reservedByNegotiationEur(negotiation)
                if (amount != 0L) {
                    reserved[negotiation.buyerClubId] =
                        (reserved[negotiation.buyerClubId] ?: 0L) + amount
                }
            }
            cachedNegotiations = negotiations
            cachedNegotiationsSize = negotiations.size
            cachedReservedByBuyer = reserved
            return reserved[clubId] ?: 0L
        }
    }

    /**
     * Orçamento de transferência ainda livre: pote da temporada, menos o já
     * comprometido, mais o já recebido, menos o reservado em negociações
     * ativas — **com lastro de caixa**: nunca mais que o saldo acima de
     * oito semanas de queima líquida (a mesma referência de compromissos
     * da saúde financeira). Pote sem caixa por trás era a causa medida dos
     * aportes da 2ª temporada (13 → 27, teto 17): a CPU gastava o pote
     * inteiro com o prêmio ainda por entrar e afundava no meio do ano.
     * Pode ficar negativo se o já comprometido passou do pote — é leitura
     * honesta, não clamp; o teto de caixa só limita o lado positivo.
     */
    fun availableTransferBudgetEur(career: CareerState, clubId: ClubId): Long {
        val club = career.clubs[clubId] ?: return 0L
        val finance = club.finance
        val budget = finance.transferBudgetEur -
            finance.seasonTransferSpendEur +
            finance.seasonTransferIncomeEur -
            reservedTransferEur(career, clubId)
        val cashBacking = max(
            0L,
            club.balanceEur - 8L * weeklyNetBurnEur(career, clubId),
        )
        return min(budget, cashBacking)
    }

    // ------------------------------------------------------------------
    // Ledger
    // ------------------------------------------------------------------

    /**
     * Cache de uma entrada das chaves do ledger, por identidade da
     * lista (mesma ressalva do ValidationCache): [post] conferia
     * idempotência varrendo o ledger inteiro a cada lançamento, e o
     * ledger cresce a dezenas de milhares por temporada. Ao lançar, o
     * cache já avança para a lista nova com a chave incluída.
     */
    private var cachedLedger: List<FinanceLedgerEntry>? = null
    private var cachedLedgerSize: Int = -1
    private var cachedLedgerKeys: HashSet<String> = HashSet()

    /**
     * Lança [amountEur] (assinado: positivo entra, negativo sai) no caixa de
     * [clubId] e registra no ledger com a chave idempotente [key]. Se a
     * chave já existe, devolve a carreira intacta — chamar de novo nunca
     * cobra duas vezes.
     *
     * Reservas de negociação usam `amountEur = 0` e [reservedEur] com o
     * valor comprometido/liberado: orçamento comprometido não é gasto.
     */
    fun post(
        career: CareerState,
        key: String,
        date: GameDate,
        clubId: ClubId,
        type: FinanceEntryType,
        amountEur: Long,
        reservedEur: Long = 0L,
        counterpartyClubId: ClubId? = null,
        playerId: PlayerId? = null,
        detail: String = "",
    ): CareerState {
        require(key.isNotBlank()) { "FinanceEngine.post: chave vazia" }
        synchronized(this) {
            if (cachedLedger !== career.financeLedger ||
                cachedLedgerSize != career.financeLedger.size
            ) {
                cachedLedgerKeys = HashSet(career.financeLedger.size * 2)
                for (existing in career.financeLedger) {
                    cachedLedgerKeys += existing.key
                }
                cachedLedger = career.financeLedger
                cachedLedgerSize = career.financeLedger.size
            }
            if (key in cachedLedgerKeys) return career
        }
        val club = requireNotNull(career.clubs[clubId]) {
            "FinanceEngine.post: clube desconhecido ${clubId.value}"
        }
        val newBalance = club.balanceEur + amountEur
        val entry = FinanceLedgerEntry(
            key = key,
            epochDay = date.epochDay,
            clubId = clubId,
            type = type,
            amountEur = amountEur,
            balanceAfterEur = newBalance,
            reservedEur = reservedEur,
            counterpartyClubId = counterpartyClubId,
            playerId = playerId,
            detail = detail,
        )
        val newLedger = career.financeLedger + entry
        synchronized(this) {
            // Só avança o cache se ele ainda descreve o ledger de
            // entrada (outra carreira pode ter passado no meio).
            if (cachedLedger === career.financeLedger &&
                cachedLedgerSize == career.financeLedger.size
            ) {
                cachedLedgerKeys += key
                cachedLedger = newLedger
                cachedLedgerSize = newLedger.size
            }
        }
        // Substituição de um clube em mapa já validado: invariantes
        // de clubes/táticas preservadas sem revarrer os mapas.
        val newClubs = career.clubs + (clubId to club.copy(balanceEur = newBalance))
        CareerState.markClubsValidated(newClubs)
        CareerState.markTacticsSubsetValidated(career.tactics, newClubs)
        return career.copy(
            clubs = newClubs,
            financeLedger = newLedger,
        )
    }

    // ------------------------------------------------------------------
    // Semana financeira e bilheteria
    // ------------------------------------------------------------------

    /**
     * Cobra a semana de todos os clubes: folha salarial de jogadores
     * (com divisão de empréstimo), patrocínio e custo operacional. A
     * folha da comissão técnica não sai daqui: com a gestão inicializada
     * quem a cobra é o coordenador, uma vez, como `STAFF_WAGES` — cobrar
     * nos dois lugares seria dupla cobrança.
     *
     * Idempotente por semana: a chave de cada lançamento usa a segunda-feira
     * da semana de [date], então chamar duas vezes na mesma semana (em dias
     * diferentes) cobra uma vez só. Lançamentos de valor zero são omitidos.
     * O caixa pode ficar negativo — a consequência vem de [healthFor] e
     * [applyHealthConsequences], não de um clamp aqui.
     */
    fun processWeekly(career: CareerState, date: GameDate, seasonYear: Int): CareerState {
        val monday = date.plusDays(-((date.dayOfWeek + 6) % 7))
        var result = career
        for (clubId in career.clubs.keys.sortedBy { it.value }) {
            val club = result.clubs.getValue(clubId)
            val wages = wageBillWeeklyEur(result, clubId)
            if (wages > 0L) {
                result = post(
                    result, "wages:${clubId.value}:$monday", date, clubId,
                    FinanceEntryType.WAGES_PAID, -wages,
                    detail = "Folha salarial semanal (temporada $seasonYear)",
                )
            }
            val sponsor = club.finance.sponsorWeeklyIncomeEur
            if (sponsor > 0L) {
                result = post(
                    result, "sponsor:${clubId.value}:$monday", date, clubId,
                    FinanceEntryType.SPONSOR_INCOME, sponsor,
                    detail = "Patrocínio semanal (temporada $seasonYear)",
                )
            }
            val operating = club.finance.operatingCostWeeklyEur
            if (operating > 0L) {
                result = post(
                    result, "operating:${clubId.value}:$monday", date, clubId,
                    FinanceEntryType.OPERATING_COSTS, -operating,
                    detail = "Custo operacional semanal (temporada $seasonYear)",
                )
            }
        }
        return compactLedger(result, date)
    }

    /**
     * Retenção do livro-caixa (medido em regime: +1,55 MB por
     * temporada no save, maior item isolado). Três janelas de detalhe:
     *
     * - recorrente de clube da CPU: [CPU_LEDGER_DETAIL_RETENTION_DAYS]
     *   dias; do clube do usuário (`CareerState.currentClubId`),
     *   [USER_LEDGER_DETAIL_RETENTION_DAYS] dias — a tela de finanças
     *   lê o detalhe dele;
     * - raro (prêmio, transferência, parcela, bônus...) de clube da
     *   CPU: [CPU_RARE_LEDGER_RETENTION_DAYS] dias, exceto
     *   [FinanceEntryType.BOARD_INJECTION], que nunca compacta
     *   (auditoria de aporte); raro do usuário também nunca compacta.
     *
     * O que envelhece além da janela vira um resumo por clube, tipo e
     * ano civil, com soma de valor e de reserva preservadas e saldo
     * após o último lançamento do grupo. Resumo de ano anterior ao
     * ano civil passado funde no arquivo rolante do clube/tipo (um
     * lançamento só, sem ano), preservando soma, contagem e saldo —
     * sem isso cada ano deixaria ~9 resumos por clube para sempre.
     * Lançamento que já nasce além do ano passado (ex.: detalhe do
     * usuário de 450 dias) entra direto no arquivo, para compactar
     * duas vezes ser idempotente: resumo existente absorve o que
     * envelheceu depois, somando a contagem. O saldo corrente dos
     * clubes não muda — compactação é só leitura histórica, nenhum
     * euro entra ou sai.
     */
    fun compactLedger(career: CareerState, currentDate: GameDate): CareerState {
        val userClubId = career.currentClubId
        // Anos anteriores ao ano civil passado moram no arquivo rolante.
        val archiveBeforeYear = currentDate.year - 1
        fun detailRetentionDays(entry: FinanceLedgerEntry): Long? = when {
            entry.type in COMPACTABLE_TYPES ->
                if (entry.clubId == userClubId) {
                    USER_LEDGER_DETAIL_RETENTION_DAYS
                } else {
                    CPU_LEDGER_DETAIL_RETENTION_DAYS
                }
            entry.clubId != userClubId &&
                entry.type != FinanceEntryType.BOARD_INJECTION ->
                CPU_RARE_LEDGER_RETENTION_DAYS
            else -> null
        }
        val (old, recent) = career.financeLedger.partition { entry ->
            if (entry.key.startsWith(COMPACTED_KEY_PREFIX)) {
                // Todo resumo reentra: detalhe que envelheceu depois no
                // mesmo clube/tipo/ano precisa fundir no resumo anual
                // existente — se o resumo ficasse nos recentes, a
                // compactação geraria uma segunda entrada com a mesma
                // chave. Sozinho, o resumo regenera idêntico e a trava
                // de idempotência abaixo devolve o estado intacto.
                true
            } else {
                val retention = detailRetentionDays(entry)
                retention != null &&
                    entry.epochDay < currentDate.epochDay - retention
            }
        }
        if (old.isEmpty()) return career
        val summaries = old
            .groupBy { entry ->
                val year = GameDate.fromEpochDay(entry.epochDay).year
                // Ano null = arquivo rolante do clube/tipo.
                Triple(
                    entry.clubId,
                    entry.type,
                    if (year < archiveBeforeYear) null else year,
                )
            }
            .map { (group, entries) ->
                val (clubId, type, year) = group
                val last = entries.withIndex().maxWithOrNull(
                    compareBy<IndexedValue<FinanceLedgerEntry>> {
                        it.value.epochDay
                    }.thenBy { it.index },
                )?.value ?: entries.last()
                val count = entries.sumOf { entry ->
                    if (entry.key.startsWith(COMPACTED_KEY_PREFIX)) {
                        entry.detail.substringAfter("Resumo de ")
                            .substringBefore(" lançamentos")
                            .toIntOrNull() ?: 1
                    } else {
                        1
                    }
                }
                val recurring = if (type in COMPACTABLE_TYPES) {
                    "recorrentes "
                } else {
                    ""
                }
                FinanceLedgerEntry(
                    key = COMPACTED_KEY_PREFIX + type.name.lowercase() +
                        ":" + clubId.value + ":" +
                        (year?.toString() ?: COMPACTED_ARCHIVE_NAME),
                    epochDay = last.epochDay,
                    clubId = clubId,
                    type = type,
                    amountEur = entries.sumOf { it.amountEur },
                    balanceAfterEur = last.balanceAfterEur,
                    reservedEur = entries.sumOf { it.reservedEur },
                    detail = if (year != null) {
                        "Resumo de $count lançamentos ${recurring}de $year " +
                            "(compactado para retenção; soma preservada)"
                    } else {
                        "Resumo de $count lançamentos ${recurring}em " +
                            "arquivo rolante até " +
                            "${GameDate.fromEpochDay(last.epochDay).year} " +
                            "(compactado para retenção; soma preservada)"
                    },
                )
            }
        if (summaries.size == old.size && summaries.toSet() == old.toSet()) {
            return career
        }
        // Resumos (velhos) antes, recentes na ordem original de
        // lançamento: a sequência de saldo após cada lançamento recente
        // continua auditável na ordem em que aconteceu.
        val retained = summaries.sortedWith(
            compareBy<FinanceLedgerEntry> { it.epochDay }.thenBy { it.key },
        ) + recent
        return career.copy(financeLedger = retained)
    }

    private const val COMPACTED_KEY_PREFIX: String = "compactado:"

    /** Nome do arquivo rolante na chave do resumo sem ano. */
    private const val COMPACTED_ARCHIVE_NAME: String = "arquivo"


    /**
     * Bilheteria do mandante num jogo: capacidade do estádio × ocupação ×
     * preço médio. A ocupação parte da reputação do clube e responde à
     * forma média do elenco (50 = neutra): time em boa fase lota mais.
     *
     * Idempotente por jogo (chave com o ID da partida). Clube mandante fora
     * da carreira (ex.: clube de Estadual ainda não materializado) é no-op,
     * não erro de dia de jogo. Capacidade ausente na base usa
     * [DEFAULT_STADIUM_CAPACITY]; preço zerado na finança deriva da
     * reputação (€8 + reputação/3) para a receita nunca nascer morta.
     */
    fun matchdayTicketIncome(
        career: CareerState,
        match: ScheduledMatch,
        clubBases: Map<ClubId, ClubBase>,
    ): CareerState {
        val homeClubId = match.homeClubId
        val club = career.clubs[homeClubId] ?: return career
        val base = clubBases[homeClubId]
        val capacity = base?.stadiumCapacity ?: DEFAULT_STADIUM_CAPACITY
        val reputation = base?.reputation ?: 50
        val ticketPrice = if (club.finance.ticketPriceEur > 0L) {
            club.finance.ticketPriceEur
        } else {
            8L + reputation / 3L
        }
        val squad = career.players.values.filter { it.clubId == homeClubId }
        val averageForm = if (squad.isEmpty()) 50.0 else squad.sumOf { it.form }.toDouble() / squad.size
        // Ocupação base 0,58 (antes 0,50): reputação 70 lota 86% e
        // reputação 50 lota 78%, na faixa das ligas reais do pacote.
        // A base antiga subestimava a receita recorrente de bilheteria
        // em ≈10% e, somada ao prêmio concentrado no fim da temporada,
        // empurrava clube solvente para caixa negativo no meio do ano
        // (23 aportes no harness de 1 temporada, teto 17).
        val occupancy = (0.58 + reputation * 0.004 + (averageForm - 50.0) * 0.003)
            .coerceIn(0.25, 0.98)
        val attendance = (capacity * occupancy).toLong()
        val income = attendance * ticketPrice
        if (income <= 0L) return career
        return post(
            career, "tickets:${match.id}:${homeClubId.value}", match.date, homeClubId,
            FinanceEntryType.TICKET_INCOME, income,
            counterpartyClubId = match.awayClubId,
            detail = "Bilheteria: público ${PtBrFormat.integer(attendance)} de " +
                "${PtBrFormat.integer(capacity.toLong())} a ${PtBrFormat.eur(ticketPrice)}",
        )
    }

    // ------------------------------------------------------------------
    // Saúde financeira e consequências
    // ------------------------------------------------------------------

    /**
     * Queima líquida semanal: folha de jogadores + folha de staff (com
     * gestão inicializada) + academia + operação − patrocínio, sem ir
     * abaixo de zero. É a queima que a saúde financeira e o aporte da
     * diretoria enxergam — comissão técnica, base e operação também
     * queimam caixa toda semana. A academia entra pelo mesmo custo que
     * [AcademyEngine.processWeeklyAcademyCosts] cobra (sem o salário do
     * diretor quando a gestão está inicializada, porque ele já está na
     * folha de staff): saúde que ignora custo cobrado toda semana
     * declararia saudável quem está sangrando.
     */
    internal fun weeklyNetBurnEur(career: CareerState, clubId: ClubId): Long {
        val club = career.clubs[clubId] ?: return 0L
        val academy = career.development.clubs[clubId]?.let { development ->
            AcademyEngine.weeklyAcademyCostEur(
                development,
                includeYouthCoachWage = !career.management.isInitialized,
            )
        } ?: 0L
        val burn = wageBillWeeklyEur(career, clubId) +
            staffWageBillWeeklyEur(career, clubId) +
            academy +
            club.finance.operatingCostWeeklyEur -
            club.finance.sponsorWeeklyIncomeEur
        return max(0L, burn)
    }

    /**
     * Referência de compromissos contra a qual o caixa é medido: oito
     * semanas de queima líquida mais todas as parcelas futuras ainda não
     * pagas pelo clube, com piso de €500 mil para clube pequeno não cair em
     * administração por trocado.
     */
    // Cache de uma entrada das parcelas não pagas por pagador, por
    // identidade da lista (mesma ressalva do ValidationCache): saúde
    // financeira é lida por clube na elegibilidade da IA e varria
    // todas as parcelas do mundo por clube.
    private var cachedInstallments:
        List<com.kaiser.promanager.core.model.InstallmentState>? = null
    private var cachedInstallmentsSize: Int = -1
    private var cachedUnpaidByPayer: Map<ClubId, Long> = emptyMap()

    private fun unpaidInstallmentsEur(career: CareerState, clubId: ClubId): Long {
        val installments = career.market.installments
        synchronized(this) {
            if (cachedInstallments === installments &&
                cachedInstallmentsSize == installments.size
            ) {
                return cachedUnpaidByPayer[clubId] ?: 0L
            }
            val unpaid = HashMap<ClubId, Long>()
            for (installment in installments) {
                if (!installment.isPaid) {
                    unpaid[installment.payerClubId] =
                        (unpaid[installment.payerClubId] ?: 0L) +
                        installment.amountEur
                }
            }
            cachedInstallments = installments
            cachedInstallmentsSize = installments.size
            cachedUnpaidByPayer = unpaid
            return unpaid[clubId] ?: 0L
        }
    }

    internal fun commitmentsReferenceEur(career: CareerState, clubId: ClubId): Long {
        val unpaidInstallments = unpaidInstallmentsEur(career, clubId)
        val reference = weeklyNetBurnEur(career, clubId) * HEALTH_HORIZON_WEEKS + unpaidInstallments
        return max(reference, HEALTH_REFERENCE_FLOOR_EUR)
    }

    /**
     * Saúde financeira derivada do caixa contra os compromissos:
     *
     * - caixa cobre todos os compromissos → [FinancialHealth.HEALTHY]
     * - cobre metade → [FinancialHealth.WATCH]
     * - positivo, mas abaixo da metade → [FinancialHealth.RESTRICTED]
     *   (não paga taxa; ainda pode aumentar a folha — ver o enum)
     * - negativo até metade dos compromissos → [FinancialHealth.CRISIS]
     * - negativo além disso → [FinancialHealth.ADMINISTRATION]
     *
     * É leitura viva: validações de mercado usam esta função, não o campo
     * gravado `ClubFinanceState.health` (que é só o último nível aplicado,
     * para detectar mudança de escada).
     */
    fun healthFor(career: CareerState, clubId: ClubId): FinancialHealth {
        val club = requireNotNull(career.clubs[clubId]) {
            "FinanceEngine.healthFor: clube desconhecido ${clubId.value}"
        }
        val reference = commitmentsReferenceEur(career, clubId)
        val balance = club.balanceEur
        return when {
            balance >= reference -> FinancialHealth.HEALTHY
            balance >= reference / 2L -> FinancialHealth.WATCH
            balance >= 0L -> FinancialHealth.RESTRICTED
            balance >= -reference / 2L -> FinancialHealth.CRISIS
            else -> FinancialHealth.ADMINISTRATION
        }
    }

    /**
     * Aplica a escada de consequências da saúde financeira em todos os
     * clubes:
     *
     * - **Mudança de nível mexe na confiança da diretoria** uma vez por
     *   transição: piorar para WATCH/RESTRICTED/CRISIS/ADMINISTRATION custa
     *   −2/−5/−10/−15; melhorar devolve +3 (caminho de recuperação quando o
     *   caixa volta — as restrições de taxa/folha saem sozinhas via
     *   [healthFor]). Exceção de autoridade: clube com diretoria em
     *   `management.boards` tem a confiança governada pelo `BoardEngine`
     *   (que registra o evento no histórico dele) — aqui
     *   `ClubCareerState.boardConfidence` NÃO é tocado diretamente, para
     *   o espelho nunca divergir da fonte. Quem coordena a gestão lê a
     *   transição de `ClubFinanceState.health` e a entrega ao
     *   `BoardEngine`; nível de saúde e aporte continuam daqui.
     * - **Aporte da diretoria só em administração**, uma vez por temporada
     *   por clube: cobre o déficit mais doze semanas de queima líquida
     *   (mínimo de €750 mil de fôlego — colchão curto de 4 semanas/€250 mil
     *   fazia o resgatado recair e pedir de novo na temporada seguinte;
     *   aportes medidos 13 → 27 na 2ª temporada, teto 17), registrado no
     *   ledger como
     *   [FinanceEntryType.BOARD_INJECTION]. É aporte, não empréstimo — não
     *   gera parcela de devolução; a recuperação é o clube voltar a subir a
     *   escada. Se queimar o aporte e recair na mesma temporada, não há
     *   segundo aporte: a restrição morde de verdade. Caixa apenas
     *   negativo ([FinancialHealth.CRISIS]) NÃO recebe aporte: a dívida
     *   continua visível no saldo, o clube fica sem pagar taxa nem
     *   aumentar folha e a confiança cai — mas diretoria não resgata na
     *   primeira semana negativa de um clube cujo prêmio de fim de
     *   temporada ainda vai entrar. Resgate é para quem afundou além de
     *   metade dos compromissos ([FinancialHealth.ADMINISTRATION]);
     *   aportar em qualquer negativo gerava 23 aportes/temporada no
     *   harness (teto 17), a maioria travessia de caixa, não insolvência.
     *
     * Idempotente no mesmo estado: sem mudança de nível e sem aporte novo,
     * chamar de novo não altera confiança nem caixa.
     */
    fun applyHealthConsequences(career: CareerState, date: GameDate, seasonYear: Int): CareerState {
        var result = career
        for (clubId in career.clubs.keys.sortedBy { it.value }) {
            var club = result.clubs.getValue(clubId)
            val previous = club.finance.health
            var current = healthFor(result, clubId)

            // Com diretoria em management.boards, a confiança é do
            // BoardEngine: a transição de saúde fica gravada em
            // finance.health (abaixo) para o coordenador registrá-la lá,
            // e o espelho boardConfidence só anda pela sincronização.
            val boardGovernsConfidence = clubId in result.management.boards
            if (current != previous && !boardGovernsConfidence) {
                val delta = if (current.ordinal > previous.ordinal) {
                    when (current) {
                        FinancialHealth.HEALTHY -> 0
                        FinancialHealth.WATCH -> -2
                        FinancialHealth.RESTRICTED -> -5
                        FinancialHealth.CRISIS -> -10
                        FinancialHealth.ADMINISTRATION -> -15
                    }
                } else {
                    3
                }
                club = club.copy(
                    boardConfidence = (club.boardConfidence + delta).coerceIn(0, 100),
                )
                result = result.copy(clubs = result.clubs + (clubId to club))
            }

            val inAdministration = current == FinancialHealth.ADMINISTRATION
            if (inAdministration &&
                club.balanceEur < 0L &&
                club.finance.lastBoardInjectionSeasonYear != seasonYear
            ) {
                val burn = weeklyNetBurnEur(result, clubId)
                val injection = -club.balanceEur + max(burn * 12L, 750_000L)
                result = post(
                    result, "board-injection:${clubId.value}:$seasonYear", date, clubId,
                    FinanceEntryType.BOARD_INJECTION, injection,
                    detail = "Aporte da diretoria em crise (temporada $seasonYear)",
                )
                club = result.clubs.getValue(clubId)
                club = club.copy(
                    finance = club.finance.copy(lastBoardInjectionSeasonYear = seasonYear),
                )
                result = result.copy(clubs = result.clubs + (clubId to club))
                current = healthFor(result, clubId)
            }

            club = result.clubs.getValue(clubId)
            if (club.finance.health != current) {
                val updated = club.copy(finance = club.finance.copy(health = current))
                result = result.copy(clubs = result.clubs + (clubId to updated))
            }
        }
        return result
    }
}
