package com.kaiser.promanager.core.scouting

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.PlayerKnowledgeState
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.PositionLine
import com.kaiser.promanager.core.model.ScoutMissionState
import com.kaiser.promanager.core.model.ScoutQualityBands
import com.kaiser.promanager.core.model.ScoutRecommendation
import com.kaiser.promanager.core.model.ScoutReportState
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.ScoutState
import com.kaiser.promanager.core.model.ScoutingState
import com.kaiser.promanager.core.model.ShortlistEntryState
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.model.toStaffSpecialty
import com.kaiser.promanager.core.staff.FireStaffCommand
import com.kaiser.promanager.core.staff.HireStaffCommand
import com.kaiser.promanager.core.staff.StaffBudgetInput
import com.kaiser.promanager.core.staff.StaffCandidate
import com.kaiser.promanager.core.staff.StaffCommandResult
import com.kaiser.promanager.core.staff.StaffEngine
import com.kaiser.promanager.core.staff.StaffError
import com.kaiser.promanager.core.staff.StaffLedgerEffect
import com.kaiser.promanager.core.text.PtBrFormat
import kotlin.math.max
import kotlin.math.min

/**
 * Scout profundo e determinístico (documento-mestre 3.2).
 *
 * ## Modelo de precisão (o contrato que os testes cobram)
 *
 * O conhecimento de um clube sobre um jogador é `knowledgeMilli` (0..1000).
 * Overall é exato e sempre visível; potencial e atributos só existem para
 * fora do motor como faixa estimada:
 *
 * - **Largura mínima** da faixa de potencial: `2 + 22*(1000-k)/1000`
 *   (24 sem observação, 13 com k=500, 2 com k=1000). Atributos:
 *   `2 + 18*(1000-k)/1000` (20 → 2). A faixa real é a mínima mais um
 *   extra determinístico de 0..3 que some conforme o conhecimento cresce.
 * - **Confiança máxima**: `5 + 90*k/1000` (5 sem observação, 95 no teto).
 *   A confiança gravada é exatamente esse teto — nunca acima dele.
 * - **Centro da faixa**: mistura entre o prior público (potencial =
 *   overall + bônus de idade; atributo = regressão por grupo de posição
 *   sobre o overall exato, ver [ScoutingAttributePrior]) e a verdade interna,
 *   com peso `k/1000`, mais um viés determinístico por
 *   clube/jogador/atributo de até ±8 pontos que encolhe com `(1000-k)`.
 *   Sem observação a faixa pode nem conter a verdade (é estimativa, não
 *   vazamento); observando, centro e viés convergem e a faixa estreita.
 * - **Ganho por observação**: base por nível do olheiro
 *   (16/24/34/46/60 milli/dia), ×1,5 se a especialidade casa com o perfil
 *   do jogador (×1,25 tático, ×0,8 especialidade errada), ×1,25 se a
 *   missão é na região do olheiro (×0,8 em região estranha), com retorno
 *   decrescente `*(1000-k)/1000`. Olheiro melhor acumula conhecimento
 *   mais rápido e, no agregado, erra menos — cobrado em teste.
 * - **Decaimento**: dia sem observar multiplica o conhecimento por
 *   992/1000 (meia-vida ≈ 86 dias); a faixa volta a alargar e a confiança
 *   cai junto. Esquecer é voltar em direção ao prior público.
 *
 * ## Regras de mundo
 *
 * - Contratar/demitir/missão/shortlist são comandos validados com erro
 *   tipado; comando inválido não muta nada. Jogador e CPU passam pelas
 *   mesmas validações e custos — nada aqui lê `currentClubId` para regra
 *   (só [planAiScouting] o usa para saber quem é CPU).
 * - Salário do olheiro sai toda segunda-feira pelo ledger único
 *   ([FinanceEngine.post], [FinanceEntryType.SCOUT_WAGES], chave
 *   idempotente por clube/olheiro/semana). Teto de
 *   [MAX_SCOUTS_PER_CLUB] olheiros por clube.
 * - Missão descobre só alvo coerente com região (nacionalidade ou país da
 *   liga do clube do alvo; `WORLD` = qualquer), posição (primária ou
 *   secundária) e perfil da especialidade (jovem ≤23, linha do campo).
 *   Ranking de descoberta usa só overall exato, idade, necessidade da
 *   linha e jitter determinístico — nunca potencial/atributo verdadeiro.
 * - [processDay] avança dia a dia até a data (granularidade de chamada
 *   não muda o resultado), é idempotente na mesma data e usa
 *   `DevelopmentState.lastProcessedEpochDay` como marca d'água.
 * - Interesse da IA ([clubInterests]) nasce só do conhecimento próprio de
 *   cada clube; negociar é sempre pelo mesmo [MarketEngine] do jogador
 *   ([openNegotiationForInterest] é só a delegação, sem atalho).
 *
 * ## Comissão técnica: um modelo, sem dupla cobrança
 *
 * Com a gestão inicializada (`management.isInitialized`), o olheiro é um
 * membro da comissão como qualquer outro e este motor não cria nem cobra
 * olheiro por fora:
 * - [hireScout]/[fireScout] delegam ao [StaffEngine] (orçamento e margem
 *   lidos das finanças — a margem já desconta a folha de staff —, luvas
 *   e indenização lançadas no ledger como `STAFF_WAGES`, espelho
 *   [ScoutState] atualizado na mesma operação e missões do demitido
 *   encerradas). Rejeição do modelo de staff volta como
 *   [StaffCommandRejected], sem mutar nada. [planAiScouting] contrata
 *   pelo mesmo caminho, porque chama [hireScout].
 * - Salário semanal de olheiro NÃO sai daqui (folha única de staff do
 *   coordenador) e contrato vencido NÃO é expirado aqui: quem expira a
 *   comissão remove membro, espelho e missões juntos (contrato do
 *   [StaffEngine]), para os dois estados nunca divergirem.
 * - Conhecimento continua dirigido pelo nível/especialidade do espelho,
 *   sincronizado do staff: nenhum multiplicador de staff por cima.
 *
 * Sem gestão inicializada, tudo é o comportamento anterior (contratação
 * direta, salário às segundas, expiração aqui). A dependência
 * scout ↔ staff é do mesmo módulo e sem chamada em inicialização de
 * objeto (o staff só lê [weeklyWageEur] em tempo de comando), então a
 * delegação não cria ciclo de runtime.
 */

/**
 * Comando de olheiro rejeitado pelo modelo único de staff (orçamento,
 * margem, teto, vaga...), com o erro original preservado para a UI
 * mostrar o motivo exato. Só acontece com a gestão inicializada.
 */
data class StaffCommandRejected(val staffError: StaffError) : ScoutingError {
    override val message: String
        get() = "Comando rejeitado pela comissão técnica: ${staffError.message}"
}
object ScoutingEngine {

    /** Teto de olheiros por clube, igual para jogador e CPU. */
    const val MAX_SCOUTS_PER_CLUB: Int = 8

    /**
     * Teto de ações (contratação + início de missão) do planejamento
     * de scout da CPU por dia. Com slot semanal por olheiro/clube,
     * 29/dia ≈ 200/semana — o mesmo volume semanal de antes, espalhado
     * pela semana em vez de concentrado na segunda.
     */
    const val MAX_AI_SCOUTING_ACTIONS_PER_DAY: Int = 29

    /** Alvos máximos acumulados por missão. */
    const val MAX_MISSION_TARGETS: Int = 12

    const val MIN_MISSION_DAYS: Int = 7
    const val MAX_MISSION_DAYS: Int = 56

    /**
     * Relatórios retidos por clube da CPU; os mais antigos do clube
     * saem. Retenção global antiga (1.000 no mundo) podava em lote
     * quem concluía missão no dia da enxurrada e deixava clube de ID
     * alto sem relatório nenhum — teto por clube distribui a retenção
     * igual para todos (8 × ~170 clubes ≈ o mesmo tamanho de save).
     */
    const val MAX_REPORTS_PER_CLUB: Int = 8

    /** Relatórios retidos do clube do treinador: a tela dele lê o histórico. */
    const val MAX_REPORTS_USER_CLUB: Int = 120

    /**
     * Teto de conhecimento retido por clube, igual para jogador e CPU.
     * Medido no mundo real: knowledge era o maior motor de crescimento
     * do save (633 entradas no dia 7, 2.507 no dia 14, ~290 bytes por
     * entrada já no formato compacto v10) e sem teto acumula por anos,
     * porque o decaimento leva centenas de dias para zerar uma entrada.
     * 48 por clube retém exatamente uma rodada completa de missões
     * da CPU (máx. 4 olheiros × 12 alvos = 48) e limita a seção a
     * 48 × 170 clubes no mundo inteiro — medido em regime, knowledge
     * ainda crescia +0,21 MB por temporada com o teto de 80.
     * Shortlist e alvo de missão ativa nunca são despejados (podem passar do teto); o resto sai
     * pelo menor conhecimento, desempate determinístico em
     * [pruneHistory]. Despejar não vaza verdade: a entrada some inteira
     * e observar de novo recomeça do prior público, como jogador nunca
     * observado.
     */
    const val MAX_KNOWLEDGE_PER_CLUB: Int = 48

    /** Salário semanal base por nível 1..5, em euros. */
    private val LEVEL_WAGE_EUR = longArrayOf(600L, 1_200L, 2_200L, 3_600L, 5_500L)

    /** Ganho bruto de conhecimento por dia de observação, por nível 1..5. */
    private val LEVEL_DAILY_GAIN = intArrayOf(16, 24, 34, 46, 60)

    /** Decaimento diário do conhecimento sem observação: ×992/1000. */
    private const val DECAY_NUMERATOR: Int = 992
    private const val DECAY_DENOMINATOR: Int = 1000

    /**
     * Estimativas de atributo como mapa somente-leitura respaldado
     * por array alinhado a [ScoutingAttributePrior.ATTRIBUTE_ORDER]:
     * o decaimento diário reconstrói isto para todo o conhecimento
     * (milhares de entradas), e um LinkedHashMap de 18-23 nós por
     * entrada era alocação/hash puros. Ordem de iteração, igualdade
     * e hashCode são os de um mapa comum com as mesmas entradas
     * (AbstractMap); leitura por nome resolve o índice direto.
     */
    private class AttributeEstimateMap(
        val ranges: Array<EstimateRange>,
    ) : AbstractMap<String, EstimateRange>() {
        override val size: Int get() = ranges.size

        override fun get(key: String): EstimateRange? {
            val index = indexOfAttribute(key)
            return if (index < 0 || index >= ranges.size) {
                null
            } else {
                ranges[index]
            }
        }

        override fun containsKey(key: String): Boolean {
            val index = indexOfAttribute(key)
            return index in ranges.indices
        }

        override val entries: Set<Map.Entry<String, EstimateRange>>
            get() = object : AbstractSet<Map.Entry<String, EstimateRange>>() {
                override val size: Int get() = ranges.size

                override fun iterator():
                    Iterator<Map.Entry<String, EstimateRange>> =
                    object : Iterator<Map.Entry<String, EstimateRange>> {
                        private var index = 0

                        override fun hasNext(): Boolean = index < ranges.size

                        override fun next(): Map.Entry<String, EstimateRange> {
                            if (!hasNext()) throw NoSuchElementException()
                            val entry = java.util.AbstractMap.SimpleEntry(
                                ScoutingAttributePrior.ATTRIBUTE_ORDER[index],
                                ranges[index],
                            )
                            index++
                            return entry
                        }
                    }

                override fun contains(
                    element: Map.Entry<String, EstimateRange>,
                ): Boolean = get(element.key) == element.value
            }

        private fun indexOfAttribute(name: String): Int = when (name) {
            "finishing" -> 0
            "passing" -> 1
            "dribbling" -> 2
            "tackling" -> 3
            "heading" -> 4
            "crossing" -> 5
            "technique" -> 6
            "pace" -> 7
            "stamina" -> 8
            "strength" -> 9
            "agility" -> 10
            "jumping" -> 11
            "vision" -> 12
            "positioning" -> 13
            "composure" -> 14
            "workRate" -> 15
            "leadership" -> 16
            "decisionMaking" -> 17
            "reflexes" -> 18
            "handling" -> 19
            "aerialReach" -> 20
            "oneOnOne" -> 21
            "distribution" -> 22
            else -> -1
        }
    }

    // EstimateRange é imutável e o domínio é pequeno (low/high em
    // 1..99): internar evita milhões de objetos idênticos no
    // decaimento diário. Igualdade é por valor, como antes.
    private val estimateRangeCache = arrayOfNulls<EstimateRange>(100 * 100)

    private fun estimateRangeOf(low: Int, high: Int): EstimateRange {
        val index = low * 100 + high
        estimateRangeCache[index]?.let { return it }
        synchronized(this) {
            estimateRangeCache[index]?.let { return it }
            val created = EstimateRange(low = low, high = high)
            estimateRangeCache[index] = created
            return created
        }
    }

    // ------------------------------------------------------------------
    // Modelo de precisão: funções públicas e auditáveis
    // ------------------------------------------------------------------

    /** Largura mínima da faixa de potencial para o conhecimento [knowledgeMilli]. */
    fun minPotentialWidth(knowledgeMilli: Int): Int {
        val k = knowledgeMilli.coerceIn(0, 1000)
        return 2 + 22 * (1000 - k) / 1000
    }

    /** Largura mínima da faixa de atributo para o conhecimento [knowledgeMilli]. */
    fun minAttributeWidth(knowledgeMilli: Int): Int {
        val k = knowledgeMilli.coerceIn(0, 1000)
        return 2 + 18 * (1000 - k) / 1000
    }

    /** Confiança máxima (0..100) que o conhecimento [knowledgeMilli] permite. */
    fun maxConfidence(knowledgeMilli: Int): Int {
        val k = knowledgeMilli.coerceIn(0, 1000)
        return 5 + 90 * k / 1000
    }

    /**
     * Salário semanal de um olheiro: base do nível × especialidade
     * (geral 1,0; base 1,1; linha/goleiro 1,15; encaixe tático 1,25),
     * +10% para atuação mundial (`WORLD`).
     */
    fun weeklyWageEur(level: Int, specialty: ScoutSpecialty, regionCode: String): Long {
        require(level in 1..5) { "weeklyWageEur: nível fora de 1..5: $level" }
        val specialtyMilli = when (specialty) {
            ScoutSpecialty.GENERAL -> 1000
            ScoutSpecialty.YOUTH -> 1100
            ScoutSpecialty.GOALKEEPERS, ScoutSpecialty.DEFENDERS,
            ScoutSpecialty.MIDFIELDERS, ScoutSpecialty.ATTACKERS -> 1150
            ScoutSpecialty.TACTICAL_FIT -> 1250
        }
        val regionMilli = if (normalizeRegion(regionCode) == "WORLD") 1100 else 1000
        return LEVEL_WAGE_EUR[level - 1] * specialtyMilli / 1000L * regionMilli / 1000L
    }

    // ------------------------------------------------------------------
    // Contratar / demitir
    // ------------------------------------------------------------------

    /**
     * Contrata olheiro para [clubId]. Contrato de 1..5 anos contando a
     * temporada corrente como ano 1 (`contractUntilSeasonYear =
     * seasonYear + anos - 1`, válido até 30 de junho desse ano).
     * Mesmas regras para clube do jogador e CPU.
     *
     * Com a gestão inicializada, a contratação passa pelo modelo único
     * de staff: qualidade fina é o centro da faixa do nível, salário é o
     * mesmo [weeklyWageEur] de sempre, luvas padrão do staff saem do
     * orçamento de transferência, o salário precisa caber na margem
     * (que já desconta a folha de staff) e o ID do olheiro é o ID do
     * membro da comissão. Sem gestão, contratação direta como antes,
     * sem luvas nem checagem de orçamento.
     */
    fun hireScout(
        career: CareerState,
        date: GameDate,
        clubId: ClubId,
        name: String,
        level: Int,
        specialty: ScoutSpecialty,
        regionCode: String,
        contractYears: Int,
    ): ScoutingResult {
        if (career.clubs[clubId] == null) {
            return ScoutingResult.Failure(ScoutingError.ClubNotFound(clubId))
        }
        if (level !in 1..5) return ScoutingResult.Failure(ScoutingError.InvalidLevel(level))
        if (name.isBlank()) return ScoutingResult.Failure(ScoutingError.InvalidName())
        val region = normalizeRegion(regionCode)
        if (!isValidRegion(region)) {
            return ScoutingResult.Failure(ScoutingError.InvalidRegion(regionCode))
        }
        if (contractYears !in 1..5) {
            return ScoutingResult.Failure(ScoutingError.InvalidContractYears(contractYears))
        }
        val scouting = career.development.scouting
        val clubScouts = scouting.scouts.values.count { it.clubId == clubId }
        if (clubScouts >= MAX_SCOUTS_PER_CLUB) {
            return ScoutingResult.Failure(
                ScoutingError.ScoutCapReached(clubId, MAX_SCOUTS_PER_CLUB),
            )
        }
        val untilSeasonYear = career.seasonYear + contractYears - 1
        if (date > contractEndDate(untilSeasonYear)) {
            return ScoutingResult.Failure(
                ScoutingError.InvalidDate(
                    "Contrato terminaria em ${PtBrFormat.date(contractEndDate(untilSeasonYear))}, antes de ${PtBrFormat.date(date)}.",
                ),
            )
        }
        if (career.management.isInitialized) {
            return hireScoutViaStaff(
                career, date, clubId, name.trim(), level, specialty, region, contractYears,
            )
        }
        val scoutId = "scout-${scouting.nextScoutSequence}"
        val scout = ScoutState(
            scoutId = scoutId,
            clubId = clubId,
            name = name.trim(),
            level = level,
            specialty = specialty,
            regionCode = region,
            weeklyWageEur = weeklyWageEur(level, specialty, region),
            contractUntilSeasonYear = untilSeasonYear,
        )
        val updated = updateScouting(career) {
            it.copy(
                scouts = it.scouts + (scoutId to scout),
                nextScoutSequence = it.nextScoutSequence + 1L,
            )
        }
        return ScoutingResult.Success(updated, scoutId = scoutId)
    }

    /**
     * Demite o olheiro.
     *
     * Sem gestão inicializada (comportamento anterior): olheiro em missão
     * ativa não sai — cancele a missão antes ([cancelMission]) — e não
     * há multa rescisória.
     *
     * Com a gestão inicializada, a demissão passa pelo modelo único de
     * staff: indenização do [StaffEngine] lançada no ledger como
     * `STAFF_WAGES`, membro e espelho removidos juntos e missões ativas
     * do demitido encerradas na mesma operação (não bloqueia por missão).
     * A indenização depende da data: informe [date]; sem ela, vale a
     * marca d'água de processamento do scout
     * (`development.lastProcessedEpochDay`) e, se nem ela existir, o
     * comando é rejeitado pedindo a data — nunca uma data inventada.
     */
    fun fireScout(
        career: CareerState,
        clubId: ClubId,
        scoutId: String,
        date: GameDate? = null,
    ): ScoutingResult {
        if (career.clubs[clubId] == null) {
            return ScoutingResult.Failure(ScoutingError.ClubNotFound(clubId))
        }
        val scout = career.development.scouting.scouts[scoutId]
            ?: return ScoutingResult.Failure(ScoutingError.ScoutNotFound(scoutId))
        if (scout.clubId != clubId) {
            return ScoutingResult.Failure(ScoutingError.ScoutNotInClub(scoutId, clubId))
        }
        if (career.management.isInitialized) {
            return fireScoutViaStaff(career, clubId, scoutId, date)
        }
        val active = activeMissionOf(career, scoutId)
        if (active != null) {
            return ScoutingResult.Failure(ScoutingError.ScoutBusy(scoutId, active.missionId))
        }
        val updated = updateScouting(career) { it.copy(scouts = it.scouts - scoutId) }
        return ScoutingResult.Success(updated, scoutId = scoutId)
    }

    /**
     * Contratação pelo modelo único de staff (gestão inicializada):
     * orçamento/margem das finanças, luvas no ledger `STAFF_WAGES` e
     * espelho [ScoutState] criado do membro contratado, na mesma
     * operação. Erro do staff vira [StaffCommandRejected] sem mutar nada.
     */
    private fun hireScoutViaStaff(
        career: CareerState,
        date: GameDate,
        clubId: ClubId,
        name: String,
        level: Int,
        specialty: ScoutSpecialty,
        region: String,
        contractYears: Int,
    ): ScoutingResult {
        val command = HireStaffCommand(
            clubId = clubId,
            candidate = StaffCandidate(
                role = StaffRole.SCOUT,
                name = name,
                quality = ScoutQualityBands.centerQuality(level),
                specialty = specialty.toStaffSpecialty(),
                weeklyWageEur = weeklyWageEur(level, specialty, region),
                scoutLevel = level,
                regionCode = region,
            ),
            contractSeasons = contractYears,
            seasonYear = career.seasonYear,
            epochDay = date.epochDay,
            budget = StaffBudgetInput(
                clubId = clubId,
                availableBudgetEur = FinanceEngine.availableTransferBudgetEur(career, clubId),
                // Margem já líquida da folha de staff (FinanceEngine):
                // não subtrair a folha de novo aqui.
                wageMarginWeeklyEur = FinanceEngine.wageMarginWeeklyEur(career, clubId),
            ),
        )
        return when (val result = StaffEngine.hire(career.management.staff, command)) {
            is StaffCommandResult.Failure ->
                ScoutingResult.Failure(StaffCommandRejected(result.error))
            is StaffCommandResult.Success -> {
                val member = requireNotNull(result.member) {
                    "StaffEngine.hire sem membro no sucesso (clube ${clubId.value})"
                }
                val mirror = requireNotNull(member.toScoutState()) {
                    "Membro olheiro sem espelho de olheiro: ${member.id}"
                }
                var updated = career.copy(
                    management = career.management.copy(staff = result.state),
                )
                updated = updateScouting(updated) {
                    it.copy(scouts = it.scouts + (mirror.scoutId to mirror))
                }
                updated = postStaffEffects(updated, date, result.effects)
                ScoutingResult.Success(updated, scoutId = member.id)
            }
        }
    }

    /**
     * Demissão pelo modelo único de staff (gestão inicializada):
     * indenização no ledger `STAFF_WAGES`, membro e espelho removidos e
     * missões ativas do demitido encerradas, na mesma operação.
     */
    private fun fireScoutViaStaff(
        career: CareerState,
        clubId: ClubId,
        scoutId: String,
        date: GameDate?,
    ): ScoutingResult {
        val watermark = career.development.lastProcessedEpochDay
        val effectiveDate = when {
            date != null -> date
            watermark >= 0L -> GameDate.fromEpochDay(watermark)
            else -> return ScoutingResult.Failure(
                ScoutingError.InvalidDate(
                    "Demissão de olheiro com comissão técnica precisa da data " +
                        "para calcular a indenização; informe a data do comando.",
                ),
            )
        }
        val command = FireStaffCommand(
            clubId = clubId,
            staffId = scoutId,
            seasonYear = career.seasonYear,
            epochDay = effectiveDate.epochDay,
        )
        return when (val result = StaffEngine.fire(career.management.staff, command)) {
            is StaffCommandResult.Failure ->
                ScoutingResult.Failure(StaffCommandRejected(result.error))
            is StaffCommandResult.Success -> {
                var updated = career.copy(
                    management = career.management.copy(staff = result.state),
                )
                updated = updateScouting(updated) { state ->
                    state.copy(
                        scouts = state.scouts - scoutId,
                        missions = state.missions.mapValues { (_, mission) ->
                            if (!mission.completed && mission.scoutId == scoutId) {
                                mission.copy(completed = true)
                            } else {
                                mission
                            }
                        },
                    )
                }
                updated = postStaffEffects(updated, effectiveDate, result.effects)
                ScoutingResult.Success(updated, scoutId = scoutId)
            }
        }
    }

    /**
     * Lança os efeitos de staff (luvas/indenização) no ledger financeiro
     * único, com a chave idempotente sugerida pelo [StaffEngine] e tipo
     * `STAFF_WAGES` — o mesmo caminho de qualquer custo de comissão.
     */
    private fun postStaffEffects(
        career: CareerState,
        date: GameDate,
        effects: List<StaffLedgerEffect>,
    ): CareerState {
        var result = career
        for (effect in effects) {
            result = FinanceEngine.post(
                career = result,
                key = effect.suggestedKey,
                date = date,
                clubId = effect.clubId,
                type = effect.financeEntryType,
                amountEur = effect.amountEur,
                detail = effect.detail,
            )
        }
        return result
    }

    // ------------------------------------------------------------------
    // Missões
    // ------------------------------------------------------------------

    /**
     * Inicia missão de [scoutId] por [durationDays] dias a partir de
     * [date] (inclusive). O perfil da missão é região + posição opcional +
     * especialidade: é isso que filtra os alvos descobertos em
     * [processDay]. Olheiro ocupado, clube/olheiro desconhecido, região
     * inválida, duração fora de 7..56 ou data antes da marca d'água de
     * processamento são rejeitados sem mutar nada.
     */
    fun startMission(
        career: CareerState,
        date: GameDate,
        clubId: ClubId,
        scoutId: String,
        regionCode: String,
        position: Position? = null,
        specialty: ScoutSpecialty = ScoutSpecialty.GENERAL,
        durationDays: Int = 14,
    ): ScoutingResult {
        if (career.clubs[clubId] == null) {
            return ScoutingResult.Failure(ScoutingError.ClubNotFound(clubId))
        }
        val scout = career.development.scouting.scouts[scoutId]
            ?: return ScoutingResult.Failure(ScoutingError.ScoutNotFound(scoutId))
        if (scout.clubId != clubId) {
            return ScoutingResult.Failure(ScoutingError.ScoutNotInClub(scoutId, clubId))
        }
        val region = normalizeRegion(regionCode)
        if (!isValidRegion(region)) {
            return ScoutingResult.Failure(ScoutingError.InvalidRegion(regionCode))
        }
        if (durationDays !in MIN_MISSION_DAYS..MAX_MISSION_DAYS) {
            return ScoutingResult.Failure(ScoutingError.InvalidDuration(durationDays))
        }
        val watermark = career.development.lastProcessedEpochDay
        if (watermark >= 0L && date.epochDay < watermark) {
            return ScoutingResult.Failure(
                ScoutingError.InvalidDate("Missão não pode começar no passado (${PtBrFormat.date(date)})."),
            )
        }
        if (date > contractEndDate(scout.contractUntilSeasonYear)) {
            return ScoutingResult.Failure(
                ScoutingError.InvalidDate("Contrato do olheiro $scoutId já venceu."),
            )
        }
        val active = activeMissionOf(career, scoutId)
        if (active != null) {
            return ScoutingResult.Failure(ScoutingError.ScoutBusy(scoutId, active.missionId))
        }
        val scouting = career.development.scouting
        val missionId = "mission-${scouting.nextMissionSequence}"
        val mission = ScoutMissionState(
            missionId = missionId,
            clubId = clubId,
            scoutId = scoutId,
            regionCode = region,
            position = position,
            specialty = specialty,
            startedEpochDay = date.epochDay,
            endsEpochDay = date.epochDay + durationDays - 1L,
        )
        val updated = updateScouting(career) {
            it.copy(
                missions = it.missions + (missionId to mission),
                nextMissionSequence = it.nextMissionSequence + 1L,
            )
        }
        return ScoutingResult.Success(updated, missionId = missionId)
    }

    /** Cancela missão ativa (olheiro volta a ficar livre, sem relatórios). */
    fun cancelMission(career: CareerState, clubId: ClubId, missionId: String): ScoutingResult {
        if (career.clubs[clubId] == null) {
            return ScoutingResult.Failure(ScoutingError.ClubNotFound(clubId))
        }
        val mission = career.development.scouting.missions[missionId]
            ?: return ScoutingResult.Failure(ScoutingError.MissionNotFound(missionId))
        if (mission.clubId != clubId) {
            return ScoutingResult.Failure(ScoutingError.MissionNotFound(missionId))
        }
        if (mission.completed) {
            return ScoutingResult.Failure(ScoutingError.MissionAlreadyCompleted(missionId))
        }
        val updated = updateScouting(career) {
            it.copy(missions = it.missions + (missionId to mission.copy(completed = true)))
        }
        return ScoutingResult.Success(updated, missionId = missionId)
    }

    /**
     * Observação direta de um jogador por um olheiro (assistir ao jogo
     * dele fora de missão). Um clube observa o mesmo jogador no máximo
     * uma vez por dia. Jogador do próprio clube não é alvo.
     */
    fun observePlayer(
        career: CareerState,
        date: GameDate,
        clubId: ClubId,
        scoutId: String,
        playerId: PlayerId,
        playerBases: Map<PlayerId, PlayerBase>,
    ): ScoutingResult {
        if (career.clubs[clubId] == null) {
            return ScoutingResult.Failure(ScoutingError.ClubNotFound(clubId))
        }
        val scout = career.development.scouting.scouts[scoutId]
            ?: return ScoutingResult.Failure(ScoutingError.ScoutNotFound(scoutId))
        if (scout.clubId != clubId) {
            return ScoutingResult.Failure(ScoutingError.ScoutNotInClub(scoutId, clubId))
        }
        val player = career.players[playerId]
            ?: return ScoutingResult.Failure(ScoutingError.PlayerNotFound(playerId))
        if (playerBases[playerId] == null) {
            return ScoutingResult.Failure(ScoutingError.PlayerBaseNotFound(playerId))
        }
        if (player.clubId == clubId) {
            return ScoutingResult.Failure(ScoutingError.OwnPlayer(playerId))
        }
        if (date > contractEndDate(scout.contractUntilSeasonYear)) {
            return ScoutingResult.Failure(
                ScoutingError.InvalidDate("Contrato do olheiro $scoutId já venceu."),
            )
        }
        val knowledge = knowledgeOf(career, clubId, playerId)
        if (knowledge != null && knowledge.lastObservedEpochDay == date.epochDay) {
            return ScoutingResult.Failure(ScoutingError.AlreadyObservedToday(playerId))
        }
        if (knowledge != null && date.epochDay < knowledge.lastObservedEpochDay) {
            return ScoutingResult.Failure(
                ScoutingError.InvalidDate("Observação não pode voltar no tempo (${PtBrFormat.date(date)})."),
            )
        }
        // Região da observação direta é a do alvo: familiaridade do
        // olheiro com ela modula o ganho, como numa missão.
        val base = playerBases.getValue(playerId)
        val targetRegion = normalizeRegion(base.nationalityCode)
        val updated = applyObservation(career, date, scout, playerId, playerBases, targetRegion)
        return ScoutingResult.Success(updated, scoutId = scoutId)
    }

    /**
     * Relatório sob demanda de jogador já observado pelo clube. Sem
     * observação prévia não há relatório: a verdade de não observado não
     * vira documento.
     */
    fun requestReport(
        career: CareerState,
        date: GameDate,
        clubId: ClubId,
        scoutId: String,
        playerId: PlayerId,
        playerBases: Map<PlayerId, PlayerBase>,
    ): ScoutingResult {
        if (career.clubs[clubId] == null) {
            return ScoutingResult.Failure(ScoutingError.ClubNotFound(clubId))
        }
        val scout = career.development.scouting.scouts[scoutId]
            ?: return ScoutingResult.Failure(ScoutingError.ScoutNotFound(scoutId))
        if (scout.clubId != clubId) {
            return ScoutingResult.Failure(ScoutingError.ScoutNotInClub(scoutId, clubId))
        }
        if (career.players[playerId] == null) {
            return ScoutingResult.Failure(ScoutingError.PlayerNotFound(playerId))
        }
        if (playerBases[playerId] == null) {
            return ScoutingResult.Failure(ScoutingError.PlayerBaseNotFound(playerId))
        }
        val knowledge = knowledgeOf(career, clubId, playerId)
        if (knowledge == null || knowledge.observations == 0) {
            return ScoutingResult.Failure(ScoutingError.NoKnowledge(playerId))
        }
        val (updated, reportId) = appendReport(career, date, clubId, playerId, scoutId, playerBases)
        return ScoutingResult.Success(updated, scoutId = scoutId, reportId = reportId)
    }

    // ------------------------------------------------------------------
    // Shortlist
    // ------------------------------------------------------------------

    fun addToShortlist(
        career: CareerState,
        date: GameDate,
        clubId: ClubId,
        playerId: PlayerId,
        priority: Int = 3,
        note: String = "",
    ): ScoutingResult {
        if (career.clubs[clubId] == null) {
            return ScoutingResult.Failure(ScoutingError.ClubNotFound(clubId))
        }
        val player = career.players[playerId]
            ?: return ScoutingResult.Failure(ScoutingError.PlayerNotFound(playerId))
        if (player.clubId == clubId) {
            return ScoutingResult.Failure(ScoutingError.OwnPlayer(playerId))
        }
        if (priority !in 1..5) {
            return ScoutingResult.Failure(ScoutingError.InvalidPriority(priority))
        }
        val entry = ShortlistEntryState(
            clubId = clubId,
            playerId = playerId,
            addedEpochDay = date.epochDay,
            priority = priority,
            note = note,
        )
        if (career.development.scouting.shortlist.containsKey(entry.key)) {
            return ScoutingResult.Failure(ScoutingError.AlreadyShortlisted(playerId))
        }
        val updated = updateScouting(career) {
            it.copy(shortlist = it.shortlist + (entry.key to entry))
        }
        return ScoutingResult.Success(updated)
    }

    fun removeFromShortlist(
        career: CareerState,
        clubId: ClubId,
        playerId: PlayerId,
    ): ScoutingResult {
        if (career.clubs[clubId] == null) {
            return ScoutingResult.Failure(ScoutingError.ClubNotFound(clubId))
        }
        val key = "${clubId.value}:${playerId.value}"
        if (!career.development.scouting.shortlist.containsKey(key)) {
            return ScoutingResult.Failure(ScoutingError.NotShortlisted(playerId))
        }
        val updated = updateScouting(career) { it.copy(shortlist = it.shortlist - key) }
        return ScoutingResult.Success(updated)
    }

    fun setShortlistPriority(
        career: CareerState,
        clubId: ClubId,
        playerId: PlayerId,
        priority: Int,
    ): ScoutingResult {
        if (career.clubs[clubId] == null) {
            return ScoutingResult.Failure(ScoutingError.ClubNotFound(clubId))
        }
        if (priority !in 1..5) {
            return ScoutingResult.Failure(ScoutingError.InvalidPriority(priority))
        }
        val key = "${clubId.value}:${playerId.value}"
        val entry = career.development.scouting.shortlist[key]
            ?: return ScoutingResult.Failure(ScoutingError.NotShortlisted(playerId))
        val updated = updateScouting(career) {
            it.copy(shortlist = it.shortlist + (key to entry.copy(priority = priority)))
        }
        return ScoutingResult.Success(updated)
    }

    // ------------------------------------------------------------------
    // Processamento diário: salários, missões, decaimento, relatórios
    // ------------------------------------------------------------------

    /**
     * Avança o scout até [date], processando cada dia intermediário:
     * vencimento de contrato de olheiro, salário semanal na segunda-feira
     * (ledger, idempotente), descoberta + observação das missões ativas,
     * decaimento do conhecimento não observado e relatórios na conclusão
     * da missão.
     *
     * Idempotente: chamar de novo com a mesma data (ou anterior) devolve a
     * carreira intacta. A primeira chamada processa só o dia [date] e fixa
     * a marca d'água — a integração deve chamar todo dia desde o início da
     * carreira. As bases devem incluir jogadores gerados
     * (`career.generatedPlayers` mesclado pelo chamador).
     */
    fun processDay(
        career: CareerState,
        date: GameDate,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase> = emptyMap(),
    ): CareerState {
        val watermark = career.development.lastProcessedEpochDay
        if (watermark >= date.epochDay) return career
        val firstDay = if (watermark < 0L) date.epochDay else watermark + 1L
        var result = career
        var epochDay = firstDay
        while (epochDay <= date.epochDay) {
            result = processSingleDay(
                result, GameDate.fromEpochDay(epochDay), playerBases, clubBases, leagueBases,
            )
            epochDay++
        }
        return result.copy(
            development = result.development.copy(lastProcessedEpochDay = date.epochDay),
        )
    }

    private fun processSingleDay(
        career: CareerState,
        date: GameDate,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase>,
    ): CareerState {
        var result = expireScoutContracts(career, date)
        result = payWeeklyScoutWages(result, date)
        val observedToday = mutableSetOf<String>()
        result = runMissions(result, date, playerBases, clubBases, leagueBases, observedToday)
        result = decayKnowledge(result, date, playerBases, observedToday)
        return pruneHistory(result, date)
    }

    /**
     * Retenção para carreiras longas: missão concluída há mais de 8
     * semanas e conhecimento zerado sem observação há 180 dias (fora da
     * shortlist) saem do estado, e cada clube retém no máximo
     * [MAX_KNOWLEDGE_PER_CLUB] entradas de conhecimento — o save não
     * cresce sem fim. No teto, shortlist e alvo de missão ativa são
     * protegidos; entre os demais ficam os de maior conhecimento
     * (desempate: observação mais recente, mais observações, menor
     * playerId), regra determinística e igual para todos os clubes.
     */
    private fun pruneHistory(career: CareerState, date: GameDate): CareerState {
        val scouting = career.development.scouting
        fun missionRetained(mission: ScoutMissionState): Boolean =
            !mission.completed || mission.endsEpochDay >= date.epochDay - 56L
        fun knowledgeRetained(key: String, entry: PlayerKnowledgeState): Boolean =
            entry.knowledgeMilli > 0 ||
                entry.lastObservedEpochDay >= date.epochDay - 180L ||
                key in scouting.shortlist
        // Dia comum não poda nada nem estoura o teto: conferir numa
        // passada (retenção + contagem por clube) antes de montar
        // mapas novos — filtrar missões/conhecimento inteiros todo
        // dia era reconstruir ~7 mil entradas para descartar o mapa.
        var pruneMissions = false
        for (mission in scouting.missions.values) {
            if (!missionRetained(mission)) {
                pruneMissions = true
                break
            }
        }
        var pruneKnowledge = false
        var capExceeded = false
        val counts = HashMap<ClubId, Int>()
        for ((key, entry) in scouting.knowledge) {
            if (!knowledgeRetained(key, entry)) {
                pruneKnowledge = true
                continue
            }
            val count = (counts[entry.clubId] ?: 0) + 1
            counts[entry.clubId] = count
            if (count > MAX_KNOWLEDGE_PER_CLUB) capExceeded = true
        }
        if (!pruneMissions && !pruneKnowledge && !capExceeded) {
            return career
        }
        val missions = if (pruneMissions) {
            scouting.missions.filterValues { missionRetained(it) }
                .also { ScoutingState.markMissionsValidated(it) }
        } else {
            scouting.missions
        }
        val retained = if (pruneKnowledge) {
            scouting.knowledge.filter { (key, entry) ->
                knowledgeRetained(key, entry)
            }
        } else {
            scouting.knowledge
        }
        // Chaves protegidas só são montadas se algum clube estourar o
        // teto: no dia comum ninguém estoura e montar o conjunto era
        // trabalho diário jogado fora.
        val knowledge = if (capExceeded) {
            val protectedKeys = mutableSetOf<String>()
            protectedKeys += scouting.shortlist.keys
            for (mission in missions.values) {
                if (mission.completed) continue
                for (targetId in mission.targetPlayerIds) {
                    protectedKeys += "${mission.clubId.value}:${targetId.value}"
                }
            }
            capKnowledgePerClub(retained, protectedKeys)
        } else {
            retained
        }
        if (knowledge !== scouting.knowledge) {
            ScoutingState.markKnowledgeValidated(knowledge)
        }
        if (missions.size == scouting.missions.size &&
            knowledge.size == scouting.knowledge.size
        ) {
            return career
        }
        return updateScouting(career) {
            it.copy(missions = missions, knowledge = knowledge)
        }
    }

    /**
     * Aplica [MAX_KNOWLEDGE_PER_CLUB] por clube sobre [knowledge],
     * preservando a ordem de inserção das entradas retidas. Clube
     * dentro do teto (contando protegidos) não muda; acima dele,
     * protegidos ficam sempre e as vagas restantes vão para os de
     * maior conhecimento, com desempate determinístico.
     */
    private fun capKnowledgePerClub(
        knowledge: Map<String, PlayerKnowledgeState>,
        protectedKeys: Set<String>,
    ): Map<String, PlayerKnowledgeState> {
        val byClub = knowledge.values.groupBy { it.clubId }
        if (byClub.values.all { it.size <= MAX_KNOWLEDGE_PER_CLUB }) {
            return knowledge
        }
        val keepKeys = mutableSetOf<String>()
        for ((_, entries) in byClub) {
            if (entries.size <= MAX_KNOWLEDGE_PER_CLUB) {
                entries.forEach { keepKeys += it.key }
                continue
            }
            val protected = entries.filter { it.key in protectedKeys }
            protected.forEach { keepKeys += it.key }
            val room = MAX_KNOWLEDGE_PER_CLUB - protected.size
            if (room > 0) {
                entries
                    .filter { it.key !in protectedKeys }
                    .sortedWith(
                        compareByDescending<PlayerKnowledgeState> {
                            it.knowledgeMilli
                        }.thenByDescending { it.lastObservedEpochDay }
                            .thenByDescending { it.observations }
                            .thenBy { it.playerId.value },
                    )
                    .take(room)
                    .forEach { keepKeys += it.key }
            }
        }
        return knowledge.filterKeys { it in keepKeys }
    }

    /**
     * Contrato vencido (após 30/06 do ano final) remove o olheiro e
     * encerra a missão dele. Com a gestão inicializada, NÃO expira aqui:
     * quem expira a comissão (`StaffEngine.expireContracts`, via
     * coordenador) remove membro, espelho e missões juntos e emite o
     * evento — expirar só o espelho aqui deixaria o membro cobrando na
     * folha de staff sem existir no scout.
     */
    private fun expireScoutContracts(career: CareerState, date: GameDate): CareerState {
        if (career.management.isInitialized) return career
        val scouting = career.development.scouting
        val expired = scouting.scouts.values
            .filter { date > contractEndDate(it.contractUntilSeasonYear) }
            .map { it.scoutId }
            .toSet()
        if (expired.isEmpty()) return career
        return updateScouting(career) { state ->
            state.copy(
                scouts = state.scouts - expired,
                missions = state.missions.mapValues { (_, mission) ->
                    if (!mission.completed && mission.scoutId in expired) {
                        mission.copy(completed = true)
                    } else {
                        mission
                    }
                },
            )
        }
    }

    /**
     * Salário semanal dos olheiros, cobrado na segunda-feira pelo ledger
     * único. Chave idempotente por clube/olheiro/semana: reprocessar a
     * semana nunca cobra duas vezes. Olheiro contratado no meio da semana
     * só entra na folha da segunda seguinte.
     *
     * Com a gestão inicializada, NÃO cobra aqui: o salário do olheiro
     * entra na folha única de staff do coordenador (`STAFF_WAGES`, junto
     * do resto da comissão). Cobrar nos dois lugares seria dupla
     * cobrança do mesmo salário.
     */
    private fun payWeeklyScoutWages(career: CareerState, date: GameDate): CareerState {
        if (career.management.isInitialized) return career
        if (date.dayOfWeek != 1) return career
        var result = career
        val scouts = result.development.scouting.scouts.values
            .sortedWith(compareBy({ it.clubId.value }, { it.scoutId }))
        for (scout in scouts) {
            if (scout.weeklyWageEur <= 0L) continue
            if (result.clubs[scout.clubId] == null) continue
            result = FinanceEngine.post(
                career = result,
                key = "scout-wages:${scout.clubId.value}:${scout.scoutId}:$date",
                date = date,
                clubId = scout.clubId,
                type = FinanceEntryType.SCOUT_WAGES,
                amountEur = -scout.weeklyWageEur,
                detail = "Salário semanal do olheiro ${scout.name} (nível ${scout.level})",
            )
        }
        return result
    }

    /**
     * Missões do dia: descoberta de alvos coerentes, observação em rodízio
     * determinístico (capacidade 2+nível por dia, recém-descobertos sempre
     * observados no dia) e conclusão com relatórios no último dia. Missão
     * cujo fim já passou sem processamento (integração atrasada) conclui
     * com o conhecimento que tem, sem inventar observação.
     */
    private fun runMissions(
        career: CareerState,
        date: GameDate,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase>,
        observedToday: MutableSet<String>,
    ): CareerState {
        var result = career
        // Observações do dia acumulam num overlay e fundem no mapa de
        // conhecimento uma vez só (antes de relatórios de conclusão e
        // no fim): copiar o mapa inteiro (~6,6 mil entradas) a cada
        // observação era o maior custo do scout no profile. A ordem de
        // inserção resultante é a mesma da aplicação sequencial.
        val pendingKnowledge = LinkedHashMap<String, PlayerKnowledgeState>()
        fun flushKnowledge() {
            if (pendingKnowledge.isEmpty()) return
            val merged = LinkedHashMap(result.development.scouting.knowledge)
            merged.putAll(pendingKnowledge)
            pendingKnowledge.clear()
            // Entradas pendentes nascem com chave = value.key sobre
            // mapa já validado: sem revarrer o conhecimento inteiro.
            ScoutingState.markKnowledgeValidated(merged)
            result = updateScouting(result) { it.copy(knowledge = merged) }
        }
        // Idem para missões: atualizar alvo/conclusão copiava o mapa de
        // missões (~1,6 mil entradas) e revalidava o estado a cada
        // missão do dia. Overlay fundido nos mesmos pontos do
        // conhecimento; ordem de inserção idêntica à sequencial
        // (chaves já existem, put preserva a posição).
        val pendingMissions = LinkedHashMap<String, ScoutMissionState>()
        fun flushMissions() {
            if (pendingMissions.isEmpty()) return
            val merged = LinkedHashMap(result.development.scouting.missions)
            merged.putAll(pendingMissions)
            pendingMissions.clear()
            ScoutingState.markMissionsValidated(merged)
            result = updateScouting(result) { it.copy(missions = merged) }
        }
        // Pool de descoberta do dia: candidatos e médias de linha são
        // função só do mapa de jogadores, que não muda durante
        // runMissions (só scouting muda); montar uma vez por dia em
        // vez de varrer o mundo por missão. A identidade do mapa é
        // conferida no uso — se mudar, o pool é remontado.
        val discoverPool = DiscoverPool()
        // Relatórios de conclusão do dia em lote, fundidos no fim com
        // a mesma retenção/sequência da anexação um a um.
        val pendingReports = mutableListOf<ScoutReportState>()
        var nextReportSequence =
            result.development.scouting.nextReportSequence
        fun flushReports() {
            if (pendingReports.isEmpty()) return
            val merged = retainReports(
                result.development.scouting.reports + pendingReports,
                result.currentClubId,
            )
            val sequence = nextReportSequence
            pendingReports.clear()
            result = updateScouting(result) {
                it.copy(reports = merged, nextReportSequence = sequence)
            }
        }
        val missionIds = result.development.scouting.missions.values
            .filter { !it.completed }
            .map { it.missionId }
            .sorted()
        for (missionId in missionIds) {
            val mission = pendingMissions[missionId]
                ?: result.development.scouting.missions[missionId] ?: continue
            if (mission.completed) continue
            if (date.epochDay < mission.startedEpochDay) continue
            val scout = result.development.scouting.scouts[mission.scoutId]
            if (scout == null || scout.clubId != mission.clubId) {
                pendingMissions[missionId] = mission.copy(completed = true)
                continue
            }
            var current = mission
            if (date.epochDay <= mission.endsEpochDay) {
                current = runMissionDay(
                    result, date, mission, scout, playerBases, clubBases, leagueBases,
                    observedToday, pendingKnowledge, discoverPool,
                )
                if (current !== mission) {
                    pendingMissions[missionId] = current
                }
            }
            if (date.epochDay >= current.endsEpochDay && !current.completed) {
                pendingMissions[missionId] = current.copy(completed = true)
                for (targetId in current.targetPlayerIds.sortedBy { it.value }) {
                    val key = "${current.clubId.value}:${targetId.value}"
                    val knowledge = pendingKnowledge[key]
                        ?: knowledgeOf(result, current.clubId, targetId)
                    if (knowledge != null && knowledge.observations > 0 &&
                        playerBases[targetId] != null && result.players[targetId] != null
                    ) {
                        appendReport(
                            result, date, current.clubId, targetId, current.scoutId,
                            playerBases,
                            pendingReports = pendingReports,
                            knowledge = knowledge,
                            reportSequence = nextReportSequence,
                        )
                        nextReportSequence++
                    }
                }
            }
        }
        flushKnowledge()
        flushMissions()
        flushReports()
        return result
    }

    private fun runMissionDay(
        career: CareerState,
        date: GameDate,
        mission: ScoutMissionState,
        scout: ScoutState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase>,
        observedToday: MutableSet<String>,
        pendingKnowledge: MutableMap<String, PlayerKnowledgeState>,
        discoverPool: DiscoverPool,
    ): ScoutMissionState {
        val result = career
        var current = mission
        // Descoberta: poucos alvos novos por dia, até o teto da missão.
        val room = MAX_MISSION_TARGETS - current.targetPlayerIds.size
        if (room > 0) {
            val discoverLimit = min(room, 1 + scout.level / 2)
            val discovered = discoverTargets(
                result, current, playerBases, clubBases, leagueBases, discoverLimit,
                discoverPool,
            )
            if (discovered.isNotEmpty()) {
                current = current.copy(
                    targetPlayerIds = current.targetPlayerIds + discovered,
                )
                for (targetId in discovered.sortedBy { it.value }) {
                    observeIfNeeded(
                        result, date, scout, targetId, playerBases,
                        current.regionCode, observedToday, pendingKnowledge,
                    )
                }
            }
        }
        // Rodízio determinístico sobre todos os alvos da missão.
        val targets = current.targetPlayerIds.sortedBy { it.value }
        if (targets.isNotEmpty()) {
            val capacity = 2 + scout.level
            val dayOffset = (date.epochDay - current.startedEpochDay).toInt()
            val start = (dayOffset * capacity) % targets.size
            val slice = (0 until min(capacity, targets.size)).map {
                targets[(start + it) % targets.size]
            }
            for (targetId in slice.sortedBy { it.value }) {
                observeIfNeeded(
                    result, date, scout, targetId, playerBases,
                    current.regionCode, observedToday, pendingKnowledge,
                )
            }
        }
        return current
    }

    private fun observeIfNeeded(
        career: CareerState,
        date: GameDate,
        scout: ScoutState,
        playerId: PlayerId,
        playerBases: Map<PlayerId, PlayerBase>,
        missionRegion: String,
        observedToday: MutableSet<String>,
        pendingKnowledge: MutableMap<String, PlayerKnowledgeState>,
    ) {
        val key = "${scout.clubId.value}:${playerId.value}"
        if (key in observedToday) return
        val player = career.players[playerId] ?: return
        if (player.clubId == scout.clubId) return
        if (playerBases[playerId] == null) return
        val knowledge = pendingKnowledge[key] ?: knowledgeOf(career, scout.clubId, playerId)
        if (knowledge != null && knowledge.lastObservedEpochDay >= date.epochDay) {
            observedToday += key
            return
        }
        observedToday += key
        val entry = computeObservation(
            career, date, scout, playerId, playerBases, missionRegion, knowledge,
        )
        pendingKnowledge[entry.key] = entry
    }

    /**
     * Decaimento diário de todo conhecimento não observado hoje: o
     * conhecimento cai, a faixa volta a alargar em direção ao prior e a
     * confiança cai para o novo teto. Sem base do jogador, alarga a faixa
     * gravada em torno do ponto médio (nunca estreita sem observar).
     */
    private fun decayKnowledge(
        career: CareerState,
        date: GameDate,
        playerBases: Map<PlayerId, PlayerBase>,
        observedToday: Set<String>,
    ): CareerState {
        val scouting = career.development.scouting
        if (scouting.knowledge.isEmpty()) return career
        var changed = false
        val updated = LinkedHashMap<String, PlayerKnowledgeState>()
        // Ordem final é por chave; ordenar de novo todo dia é desperdício
        // quando as chaves já estão ordenadas (caso comum após o
        // primeiro decaimento, com cauda curta de observações novas).
        val entries = scouting.knowledge.entries
        var alreadySorted = true
        var previousKey: String? = null
        for (key in scouting.knowledge.keys) {
            if (previousKey != null && previousKey > key) {
                alreadySorted = false
                break
            }
            previousKey = key
        }
        val orderedEntries = if (alreadySorted) entries else entries.sortedBy { it.key }
        for ((key, knowledge) in orderedEntries) {
            if (key in observedToday || knowledge.knowledgeMilli == 0 ||
                knowledge.lastObservedEpochDay >= date.epochDay
            ) {
                updated[key] = knowledge
                continue
            }
            val newK = knowledge.knowledgeMilli * DECAY_NUMERATOR / DECAY_DENOMINATOR
            if (newK == knowledge.knowledgeMilli) {
                updated[key] = knowledge
                continue
            }
            changed = true
            val base = playerBases[knowledge.playerId]
            val player = career.players[knowledge.playerId]
            updated[key] = if (base != null && player != null) {
                val (potential, attributes) = buildEstimates(
                    knowledge.clubId, base, player, newK,
                )
                knowledge.copy(
                    knowledgeMilli = newK,
                    estimatedPotential = potential,
                    estimatedAttributes = attributes,
                    confidence = maxConfidence(newK),
                    presetFit = presetFitFor(career, knowledge.clubId, base, attributes),
                )
            } else {
                val widenedAttributes = knowledge.estimatedAttributes.mapValues { (_, range) ->
                    widen(range, minAttributeWidth(newK))
                }
                knowledge.copy(
                    knowledgeMilli = newK,
                    estimatedPotential = widen(
                        knowledge.estimatedPotential, minPotentialWidth(newK),
                    ),
                    estimatedAttributes = widenedAttributes,
                    confidence = min(knowledge.confidence, maxConfidence(newK)),
                )
            }
        }
        if (!changed) return career
        // Mesmas chaves/valores derivados por copy (clubId/playerId
        // intactos): invariante preservada sem revarrer o mapa.
        ScoutingState.markKnowledgeValidated(updated)
        return updateScouting(career) { it.copy(knowledge = updated) }
    }

    // ------------------------------------------------------------------
    // Leituras: busca pública, estimativa, comparação, shortlist
    // ------------------------------------------------------------------

    /**
     * Busca pública: nome, clube, posição, idade, nacionalidade e overall
     * exato. Potencial e atributos não existem nesta leitura.
     */
    fun publicSearch(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase> = emptyMap(),
        filter: PublicSearchFilter = PublicSearchFilter(),
    ): List<PublicPlayerView> {
        val region = filter.regionCode?.let { normalizeRegion(it) }
        val query = filter.nameQuery?.trim()?.lowercase()
        val views = mutableListOf<PublicPlayerView>()
        for ((playerId, player) in career.players) {
            val base = playerBases[playerId] ?: continue
            if (filter.excludeClubId != null && player.clubId == filter.excludeClubId) continue
            if (filter.position != null &&
                base.primaryPosition != filter.position &&
                filter.position !in base.secondaryPositions
            ) {
                continue
            }
            if (region != null && region != "WORLD" &&
                !playerInRegion(base, player, clubBases, leagueBases, region)
            ) {
                continue
            }
            if (filter.maxAge != null && base.age > filter.maxAge) continue
            if (filter.minOverall != null && player.currentOverall < filter.minOverall) continue
            if (filter.maxOverall != null && player.currentOverall > filter.maxOverall) continue
            if (!query.isNullOrEmpty() && query !in base.name.lowercase()) continue
            views += PublicPlayerView(
                playerId = playerId,
                name = base.name,
                clubId = player.clubId,
                clubName = player.clubId?.let { clubBases[it]?.name },
                position = base.primaryPosition,
                secondaryPositions = base.secondaryPositions,
                age = base.age,
                nationalityCode = base.nationalityCode,
                overall = player.currentOverall,
            )
        }
        return views
            .sortedWith(
                compareByDescending<PublicPlayerView> { it.overall }
                    .thenBy { it.playerId.value },
            )
            .take(filter.limit.coerceIn(1, 1000))
    }

    /**
     * Estimativa do clube sobre o jogador. Sem conhecimento gravado,
     * devolve o prior público (faixa larga, confiança 5) sem mutar nada.
     * Com conhecimento, saneia a leitura: faixa nunca abaixo da largura
     * mínima e confiança nunca acima do teto do conhecimento.
     */
    fun estimateFor(
        career: CareerState,
        clubId: ClubId,
        playerId: PlayerId,
        playerBases: Map<PlayerId, PlayerBase>,
    ): PlayerEstimateView? = estimateForKnowledge(
        career, clubId, playerId, playerBases,
        knowledgeOf(career, clubId, playerId),
    )

    /** [estimateFor] com o conhecimento já resolvido pelo chamador. */
    private fun estimateForKnowledge(
        career: CareerState,
        clubId: ClubId,
        playerId: PlayerId,
        playerBases: Map<PlayerId, PlayerBase>,
        knowledge: PlayerKnowledgeState?,
    ): PlayerEstimateView? {
        if (career.clubs[clubId] == null) return null
        val player = career.players[playerId] ?: return null
        val base = playerBases[playerId] ?: return null
        if (knowledge == null) {
            val (potential, attributes) = buildEstimates(clubId, base, player, 0)
            return PlayerEstimateView(
                clubId = clubId,
                playerId = playerId,
                name = base.name,
                position = base.primaryPosition,
                age = base.age,
                overall = player.currentOverall,
                estimatedPotential = potential,
                estimatedAttributes = attributes,
                confidence = maxConfidence(0),
                presetFit = presetFitFor(career, clubId, base, attributes),
                knowledgeMilli = 0,
                observations = 0,
                lastObservedEpochDay = -1L,
            )
        }
        val k = knowledge.knowledgeMilli
        val attributes = if (knowledge.estimatedAttributes.isEmpty()) {
            buildEstimates(clubId, base, player, k).second
        } else {
            knowledge.estimatedAttributes.mapValues { (_, range) ->
                widen(range, minAttributeWidth(k))
            }
        }
        return PlayerEstimateView(
            clubId = clubId,
            playerId = playerId,
            name = base.name,
            position = base.primaryPosition,
            age = base.age,
            overall = player.currentOverall,
            estimatedPotential = widen(knowledge.estimatedPotential, minPotentialWidth(k)),
            estimatedAttributes = attributes,
            confidence = min(knowledge.confidence, maxConfidence(k)),
            presetFit = knowledge.presetFit
                ?: presetFitFor(career, clubId, base, attributes),
            knowledgeMilli = k,
            observations = knowledge.observations,
            lastObservedEpochDay = knowledge.lastObservedEpochDay,
        )
    }

    /**
     * Comparação entre alvos usando só estimativas/conhecimento do clube
     * (jogador desconhecido entra com o prior largo). Ordenada pelo score
     * derivado das estimativas.
     */
    fun compare(
        career: CareerState,
        clubId: ClubId,
        playerIds: List<PlayerId>,
        playerBases: Map<PlayerId, PlayerBase>,
    ): List<ComparisonRow> =
        playerIds.distinct()
            .mapNotNull { comparisonRow(career, clubId, it, playerBases) }
            .sortedWith(
                compareByDescending<ComparisonRow> { it.score }
                    .thenByDescending { it.overall }
                    .thenBy { it.playerId.value },
            )

    /** Shortlist do clube como linhas de comparação, prioridade maior primeiro. */
    fun shortlistRows(
        career: CareerState,
        clubId: ClubId,
        playerBases: Map<PlayerId, PlayerBase>,
    ): List<ComparisonRow> =
        career.development.scouting.shortlist.values
            .filter { it.clubId == clubId }
            .sortedWith(
                compareByDescending<ShortlistEntryState> { it.priority }
                    .thenBy { it.addedEpochDay }
                    .thenBy { it.playerId.value },
            )
            .mapNotNull { comparisonRow(career, clubId, it.playerId, playerBases) }

    private fun comparisonRow(
        career: CareerState,
        clubId: ClubId,
        playerId: PlayerId,
        playerBases: Map<PlayerId, PlayerBase>,
    ): ComparisonRow? {
        val estimate = estimateFor(career, clubId, playerId, playerBases) ?: return null
        val player = career.players[playerId] ?: return null
        val priority = career.development.scouting.shortlist[
            "${clubId.value}:${playerId.value}"
        ]?.priority
        return ComparisonRow(
            playerId = playerId,
            name = estimate.name,
            clubId = player.clubId,
            position = estimate.position,
            age = estimate.age,
            overall = estimate.overall,
            estimatedPotential = estimate.estimatedPotential,
            confidence = estimate.confidence,
            presetFit = estimate.presetFit,
            knowledgeMilli = estimate.knowledgeMilli,
            observations = estimate.observations,
            shortlistPriority = priority,
            score = estimateScore(estimate),
        )
    }

    /** Score 0..100 só de estimativas: potencial estimado, encaixe, confiança. */
    private fun estimateScore(estimate: PlayerEstimateView): Int {
        val potentialMidMilli =
            (estimate.estimatedPotential.low + estimate.estimatedPotential.high) * 500
        val potentialScore = ((potentialMidMilli - 45_000) / 500).coerceIn(0, 100)
        return (potentialScore * 45 + estimate.presetFit * 35 + estimate.confidence * 20) / 100
    }

    // ------------------------------------------------------------------
    // Disputa da IA: conhecimento próprio, interesse auditável, mesmo mercado
    // ------------------------------------------------------------------

    /**
     * Interesses de todos os clubes a partir do conhecimento próprio de
     * cada um: só entra jogador descoberto e observado pelo interessado
     * (≥3 observações, confiança ≥30), que não seja do próprio clube, com
     * score composto (encaixe, necessidade da linha, confiança, potencial
     * estimado) acima de [minScore]. É leitura auditável — não move
     * jogador nem reserva dinheiro. A integração decide quem negocia e
     * abre pelo mesmo mercado via [openNegotiationForInterest].
     */
    fun clubInterests(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        minScore: Int = 55,
    ): List<ClubInterest> {
        val interests = mutableListOf<ClubInterest>()
        // Cache da média da linha por clube: lineNeed varria todos os
        // jogadores a cada entrada de conhecimento (mesma aritmética).
        val lineAverageCache = mutableMapOf<ClubId, Map<PositionLine, Int?>>()
        val entries = career.development.scouting.knowledge.values
            .sortedWith(compareBy({ it.clubId.value }, { it.playerId.value }))
        for (knowledge in entries) {
            if (knowledge.observations < 3 || knowledge.confidence < 30) continue
            if (career.clubs[knowledge.clubId] == null) continue
            val player = career.players[knowledge.playerId] ?: continue
            if (player.clubId == knowledge.clubId) continue
            val base = playerBases[knowledge.playerId] ?: continue
            val estimate = estimateFor(career, knowledge.clubId, knowledge.playerId, playerBases)
                ?: continue
            val line = base.primaryPosition.line
            val average = lineAverageCache.getOrPut(knowledge.clubId) {
                lineAveragesForClub(career, playerBases, knowledge.clubId)
            }[line]
            val need = lineNeedFromAverage(average, player.currentOverall)
            val potentialMidMilli =
                (estimate.estimatedPotential.low + estimate.estimatedPotential.high) * 500
            val potentialScore = ((potentialMidMilli - 45_000) / 500).coerceIn(0, 100)
            val score = (
                estimate.presetFit * 40 + need * 35 +
                    estimate.confidence * 15 + potentialScore * 10
                ) / 100
            if (score < minScore) continue
            interests += ClubInterest(
                clubId = knowledge.clubId,
                playerId = knowledge.playerId,
                overall = player.currentOverall,
                estimatedPotential = estimate.estimatedPotential,
                confidence = estimate.confidence,
                presetFit = estimate.presetFit,
                need = need,
                interestScore = score,
                observations = knowledge.observations,
                recommendation = recommendationFor(
                    player.currentOverall, estimate.estimatedPotential,
                    estimate.confidence, estimate.presetFit,
                ),
                reason = "necessidade $need na linha, encaixe ${estimate.presetFit}% " +
                    "no preset, confiança ${estimate.confidence}% após " +
                    "${knowledge.observations} observações",
            )
        }
        return interests.sortedWith(
            compareByDescending<ClubInterest> { it.interestScore }
                .thenBy { it.clubId.value }
                .thenBy { it.playerId.value },
        )
    }

    /**
     * Abre a negociação do interesse pelo **mesmo** [MarketEngine] do
     * jogador: janela, orçamento, margem salarial, elenco e saúde
     * financeira valem igual, e o vendedor responde pelas regras do
     * mercado. Scout não tem atalho de contratação.
     */
    fun openNegotiationForInterest(
        career: CareerState,
        date: GameDate,
        seasonYear: Int,
        interest: ClubInterest,
        terms: NegotiationTerms,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
    ): MarketEngine.MarketResult {
        val player = career.players[interest.playerId]
        val kind = if (player?.clubId == null) {
            NegotiationKind.FREE_AGENT
        } else {
            NegotiationKind.TRANSFER
        }
        return MarketEngine.openNegotiation(
            career = career,
            date = date,
            seasonYear = seasonYear,
            kind = kind,
            playerId = interest.playerId,
            buyerClubId = interest.clubId,
            terms = terms,
            playerBases = playerBases,
            clubBases = clubBases,
        )
    }

    /**
     * Dia da semana (0=domingo..6=sábado) em que o olheiro da CPU pode
     * começar missão: slot semanal determinístico por clube/olheiro,
     * sem RNG — o mesmo olheiro cai sempre no mesmo dia, e os ~400
     * olheiros do mundo se espalham pelos 7 dias.
     */
    internal fun aiScoutSlotDay(clubId: ClubId, scoutId: String): Int =
        Math.floorMod(stableHash("${clubId.value}:$scoutId"), 7L).toInt()

    /** Dia da semana em que o clube da CPU pode contratar olheiro. */
    internal fun aiClubSlotDay(clubId: ClubId): Int =
        Math.floorMod(stableHash("${clubId.value}"), 7L).toInt()

    /**
     * Duração da missão da CPU que começa em [date]: 12–16 dias por
     * hash determinístico de clube/olheiro/semana. Duração fixa de 14
     * fazia todas as missões da semana concluírem no mesmo dia
     * (~4.800 relatórios de uma vez); variando a duração, as
     * conclusões — e os relatórios — se espalham pela semana.
     */
    internal fun aiMissionDurationDays(
        clubId: ClubId,
        scoutId: String,
        date: GameDate,
    ): Int {
        val week = Math.floorDiv(date.epochDay, 7L)
        return 12 + Math.floorMod(
            stableHash("${clubId.value}:$scoutId:$week"), 5L,
        ).toInt()
    }

    /**
     * Gestão de scout dos clubes da CPU (todos exceto o do treinador):
     * contrata até o alvo por reputação (1..4 olheiros, no máximo um por
     * chamada e por clube) e põe olheiro livre em missão de 12–16 dias
     * na região dele, mirando a linha mais fraca do elenco quando a
     * especialidade é geral. Tudo passa pelos mesmos comandos validados
     * do jogador — mesmo teto, mesmo salário no ledger, mesma missão.
     * Com a gestão inicializada, a contratação da CPU também passa pelo
     * modelo único de staff (via [hireScout], com orçamento/margem do
     * clube): nenhum olheiro nasce fora da comissão, e clube sem margem
     * simplesmente não contrata nesta rodada.
     *
     * **Distribuição semanal** (a integração chama todo dia): missão só
     * começa no slot semanal do olheiro ([aiScoutSlotDay]) e
     * contratação só no slot do clube ([aiClubSlotDay]), com teto de
     * [MAX_AI_SCOUTING_ACTIONS_PER_DAY] ações por dia. Antes era tudo
     * na segunda, duração fixa de 14 dias e iteração por ClubId
     * crescente com teto semanal de 200: conclusões e relatórios
     * concentrados num dia só e clube de ID alto faminto atrás do
     * teto. Agora os candidatos do dia formam uma fila por tempo de
     * espera — `waitingSince` = maior `endsEpochDay` de missão
     * concluída do olheiro (sem missão = [Long.MIN_VALUE], espera
     * máxima; contratação idem), desempate por hash semanal de
     * clube/olheiro e pelos IDs — atendida em rodízio de uma ação por
     * clube por passada. Quem ficou atrás do teto hoje volta na semana
     * seguinte com espera maior e hash de desempate novo: ninguém fica
     * faminto por ID. Sem campo novo no estado: espera e slots derivam
     * das missões/IDs que já existem. Determinístico, sem RNG.
     */
    fun planAiScouting(
        career: CareerState,
        date: GameDate,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase> = emptyMap(),
        maxActions: Int = MAX_AI_SCOUTING_ACTIONS_PER_DAY,
    ): CareerState {
        // O teto diário vale mesmo se o chamador pedir mais.
        val actionCap = minOf(maxActions, MAX_AI_SCOUTING_ACTIONS_PER_DAY)
        if (actionCap <= 0) return career
        var result = career
        var actions = 0
        val specialties = listOf(
            ScoutSpecialty.GENERAL, ScoutSpecialty.YOUTH, ScoutSpecialty.DEFENDERS,
            ScoutSpecialty.MIDFIELDERS, ScoutSpecialty.ATTACKERS,
            ScoutSpecialty.TACTICAL_FIT,
        )
        // Índices locais da rodada: filtrar olheiros/missões do mundo
        // inteiro por clube (170x) era o custo da chamada. Contratação/
        // missão bem-sucedidas atualizam os índices na mesma ordem em
        // que o estado mudaria.
        val scoutsByClub = HashMap<ClubId, MutableList<ScoutState>>()
        for (scout in career.development.scouting.scouts.values) {
            scoutsByClub.getOrPut(scout.clubId) { mutableListOf() } += scout
        }
        val activeScoutIds = HashSet<String>()
        // Espera de cada olheiro: fim da missão concluída mais recente.
        val waitingSinceByScout = HashMap<String, Long>()
        for (mission in career.development.scouting.missions.values) {
            if (!mission.completed) {
                activeScoutIds += mission.scoutId
            } else {
                val previous = waitingSinceByScout[mission.scoutId]
                if (previous == null || mission.endsEpochDay > previous) {
                    waitingSinceByScout[mission.scoutId] = mission.endsEpochDay
                }
            }
        }
        // Jogadores/bases não mudam durante o planejamento: linha
        // mais fraca por clube é calculada uma vez.
        val weakestByClub = HashMap<ClubId, ScoutSpecialty>()
        val week = Math.floorDiv(date.epochDay, 7L)

        // Candidato do dia: contratação (scoutId null) ou missão de
        // olheiro livre no slot dele.
        data class Candidate(
            val clubId: ClubId,
            val scoutId: String?,
            val waitingSince: Long,
            val weeklyHash: Long,
        )
        val candidateOrder = compareBy<Candidate> { it.waitingSince }
            .thenBy { it.weeklyHash }
            .thenBy { it.clubId.value }
            .thenBy { it.scoutId ?: "" }
        fun targetScoutsFor(clubId: ClubId): Int {
            val reputation = clubBases[clubId]?.reputation ?: 50
            return when {
                reputation >= 85 -> 4
                reputation >= 70 -> 3
                reputation >= 55 -> 2
                else -> 1
            }
        }
        val remaining = mutableListOf<Candidate>()
        for (clubId in career.clubs.keys) {
            if (clubId == career.currentClubId) continue
            val clubScouts = scoutsByClub[clubId] ?: emptyList()
            if (clubScouts.size < targetScoutsFor(clubId) &&
                aiClubSlotDay(clubId) == date.dayOfWeek
            ) {
                remaining += Candidate(
                    clubId = clubId,
                    scoutId = null,
                    waitingSince = Long.MIN_VALUE,
                    weeklyHash = stableHash("${clubId.value}:hire:$week"),
                )
            }
            for (scout in clubScouts) {
                if (scout.scoutId in activeScoutIds) continue
                if (aiScoutSlotDay(clubId, scout.scoutId) != date.dayOfWeek) {
                    continue
                }
                remaining += Candidate(
                    clubId = clubId,
                    scoutId = scout.scoutId,
                    waitingSince = waitingSinceByScout[scout.scoutId]
                        ?: Long.MIN_VALUE,
                    weeklyHash = stableHash(
                        "${clubId.value}:${scout.scoutId}:$week",
                    ),
                )
            }
        }
        remaining.sortWith(candidateOrder)

        // Rodízio: cada passada atende no máximo uma ação por clube,
        // na ordem da fila; candidato tentado sai da fila mesmo se o
        // comando validar contra (sem margem, contrato vencido...) —
        // ele volta no slot da semana seguinte, com espera maior.
        while (actions < actionCap && remaining.isNotEmpty()) {
            val servedClubs = HashSet<ClubId>()
            var attempted = false
            for (candidate in remaining.toList()) {
                if (actions >= actionCap) break
                if (candidate.clubId in servedClubs) continue
                if (!remaining.remove(candidate)) continue
                servedClubs += candidate.clubId
                attempted = true
                val clubId = candidate.clubId
                if (candidate.scoutId == null) {
                    val clubScouts = scoutsByClub[clubId] ?: emptyList()
                    if (clubScouts.size >= targetScoutsFor(clubId)) continue
                    val reputation = clubBases[clubId]?.reputation ?: 50
                    val level = when {
                        reputation >= 85 -> 4
                        reputation >= 70 -> 3
                        reputation >= 55 -> 2
                        else -> 1
                    }
                    val specialty = specialties[
                        ((clubId.value % specialties.size).toInt() +
                            clubScouts.size) % specialties.size
                    ]
                    val region = leagueCountryOf(clubId, clubBases, leagueBases)
                        ?: "WORLD"
                    val hired = hireScout(
                        career = result,
                        date = date,
                        clubId = clubId,
                        name = "Olheiro ${clubId.value}-${clubScouts.size + 1}",
                        level = level,
                        specialty = specialty,
                        regionCode = region,
                        contractYears = 2,
                    )
                    if (hired is ScoutingResult.Success) {
                        result = hired.career
                        actions++
                        val newScout = hired.scoutId?.let { scoutId ->
                            result.development.scouting.scouts[scoutId]
                        }
                        if (newScout != null) {
                            scoutsByClub.getOrPut(clubId) { mutableListOf() } +=
                                newScout
                            // Recém-contratado cujo slot é hoje entra na
                            // fila do dia (próxima passada do rodízio,
                            // pois o clube já agiu nesta).
                            if (aiScoutSlotDay(clubId, newScout.scoutId) ==
                                date.dayOfWeek
                            ) {
                                remaining += Candidate(
                                    clubId = clubId,
                                    scoutId = newScout.scoutId,
                                    waitingSince = Long.MIN_VALUE,
                                    weeklyHash = stableHash(
                                        "${clubId.value}:${newScout.scoutId}:$week",
                                    ),
                                )
                                remaining.sortWith(candidateOrder)
                            }
                        }
                    }
                } else {
                    val scout = result.development.scouting.scouts[
                        candidate.scoutId
                    ] ?: continue
                    if (scout.scoutId in activeScoutIds) continue
                    val specialty = if (scout.specialty == ScoutSpecialty.GENERAL) {
                        weakestByClub.getOrPut(clubId) {
                            weakestLineSpecialty(result, playerBases, clubId)
                        }
                    } else {
                        scout.specialty
                    }
                    val started = startMission(
                        career = result,
                        date = date,
                        clubId = clubId,
                        scoutId = scout.scoutId,
                        regionCode = scout.regionCode,
                        position = null,
                        specialty = specialty,
                        // 12–16 dias do hash semanal do candidato: o
                        // mesmo hash(clube:olheiro:semana) do desempate.
                        durationDays = 12 +
                            Math.floorMod(candidate.weeklyHash, 5L).toInt(),
                    )
                    if (started is ScoutingResult.Success) {
                        result = started.career
                        actions++
                        activeScoutIds += scout.scoutId
                    }
                }
            }
            if (!attempted) break
        }
        return result
    }

    // ------------------------------------------------------------------
    // Núcleo de conhecimento e estimativas
    // ------------------------------------------------------------------

    private fun knowledgeOf(
        career: CareerState,
        clubId: ClubId,
        playerId: PlayerId,
    ): PlayerKnowledgeState? =
        career.development.scouting.knowledge["${clubId.value}:${playerId.value}"]

    private fun activeMissionOf(career: CareerState, scoutId: String): ScoutMissionState? =
        career.development.scouting.missions.values
            .firstOrNull { it.scoutId == scoutId && !it.completed }

    private fun updateScouting(
        career: CareerState,
        transform: (ScoutingState) -> ScoutingState,
    ): CareerState = career.copy(
        development = career.development.copy(
            scouting = transform(career.development.scouting),
        ),
    )

    private fun contractEndDate(untilSeasonYear: Int): GameDate =
        GameDate(untilSeasonYear, 6, 30)

    /**
     * Aplica uma observação: conhecimento sobe conforme nível,
     * especialidade e familiaridade regional do olheiro, e as faixas são
     * recalculadas do novo conhecimento. Pressupõe comando já validado.
     */
    private fun applyObservation(
        career: CareerState,
        date: GameDate,
        scout: ScoutState,
        playerId: PlayerId,
        playerBases: Map<PlayerId, PlayerBase>,
        missionRegion: String,
    ): CareerState {
        val knowledge = computeObservation(
            career, date, scout, playerId, playerBases, missionRegion,
            knowledgeOf(career, scout.clubId, playerId),
        )
        return updateScouting(career) {
            it.copy(knowledge = it.knowledge + (knowledge.key to knowledge))
        }
    }

    /** Entrada de conhecimento resultante de uma observação (sem aplicar). */
    private fun computeObservation(
        career: CareerState,
        date: GameDate,
        scout: ScoutState,
        playerId: PlayerId,
        playerBases: Map<PlayerId, PlayerBase>,
        missionRegion: String,
        previous: PlayerKnowledgeState?,
    ): PlayerKnowledgeState {
        val base = playerBases.getValue(playerId)
        val player = career.players.getValue(playerId)
        val oldK = previous?.knowledgeMilli ?: 0
        val specialtyMilli = when {
            scout.specialty == ScoutSpecialty.TACTICAL_FIT -> 1250
            scout.specialty == ScoutSpecialty.GENERAL -> 1000
            specialtyMatches(scout.specialty, base) -> 1500
            else -> 800
        }
        val regionMilli = regionFamiliarityMilli(scout.regionCode, missionRegion)
        val rawGain = LEVEL_DAILY_GAIN[scout.level - 1] * specialtyMilli / 1000 *
            regionMilli / 1000
        val effectiveGain = if (oldK >= 1000) {
            0
        } else {
            max(1, rawGain * (1000 - oldK) / 1000)
        }
        val newK = min(1000, oldK + effectiveGain)
        val (potential, attributes) = buildEstimates(scout.clubId, base, player, newK)
        return PlayerKnowledgeState(
            clubId = scout.clubId,
            playerId = playerId,
            knowledgeMilli = newK,
            observations = (previous?.observations ?: 0) + 1,
            lastObservedEpochDay = date.epochDay,
            estimatedPotential = potential,
            estimatedAttributes = attributes,
            confidence = maxConfidence(newK),
            presetFit = presetFitFor(career, scout.clubId, base, attributes),
        )
    }

    /**
     * Faixas estimadas de potencial e atributos para o conhecimento [k].
     * A verdade interna entra só aqui dentro; o que sai é faixa com
     * largura ≥ mínimo, centro misturado com o prior público e viés
     * determinístico que encolhe com o conhecimento.
     */
    private fun buildEstimates(
        clubId: ClubId,
        base: PlayerBase,
        player: PlayerCareerState,
        k: Int,
    ): Pair<EstimateRange, Map<String, EstimateRange>> {
        val overall = player.currentOverall
        // Prefixo do hash de viés é comum às 19 faixas do par
        // clube/jogador: continua o FNV por nome de atributo (hash
        // idêntico ao de stableHash("clube:jogador:chave")).
        val hashPrefixState = fnvStateOfPair(clubId.value, base.id.value)
        val potential = estimateRange(
            hash = stableHashFromState(hashPrefixState, "potential"),
            truth = player.currentPotential,
            prior = priorPotential(overall, base.age),
            k = k,
            minWidth = minPotentialWidth(k),
        )
        // Verdades e priors alinhados a ATTRIBUTE_ORDER, sem montar
        // lista de pares nem buscar prior atributo a atributo: o
        // decaimento diário reconstrói isto para todo o conhecimento.
        val truths = attributeTruthValues(
            player.currentAttributes ?: base.attributes,
        )
        val priors = ScoutingAttributePrior.priors(base, overall)
        val minWidth = minAttributeWidth(k)
        val ranges = arrayOfNulls<EstimateRange>(truths.size)
        for (index in truths.indices) {
            val name = ScoutingAttributePrior.ATTRIBUTE_ORDER[index]
            ranges[index] = estimateRange(
                hash = stableHashFromState(hashPrefixState, name),
                truth = truths[index],
                prior = priors[index],
                k = k,
                minWidth = minWidth,
            )
        }
        @Suppress("UNCHECKED_CAST")
        return potential to AttributeEstimateMap(
            ranges as Array<EstimateRange>,
        )
    }

    private fun estimateRange(
        hash: Long,
        truth: Int,
        prior: Int,
        k: Int,
        minWidth: Int,
    ): EstimateRange {
        // Viés fixo do par clube/jogador/atributo, -1000..1000 (milli),
        // com amplitude de ±8 pontos sem conhecimento, zerando em k=1000.
        val biasUnitMilli = (Math.floorMod(hash, 2001L) - 1000L).toInt()
        val biasMilli = biasUnitMilli * 8 * (1000 - k) / 1000
        val centerMilli = prior * 1000 + (truth - prior) * k + biasMilli
        // Extra de largura 0..3 sem conhecimento, sumindo com k.
        val extraWidth = (Math.floorMod(hash ushr 21, 4L).toInt()) * (1000 - k) / 1000
        val width = minWidth + extraWidth
        var low = Math.floorDiv(centerMilli - width * 500 + 500, 1000)
        if (low < 1) low = 1
        if (low + width > 99) low = 99 - width
        return estimateRangeOf(low = low, high = low + width)
    }

    /**
     * Prior público de potencial: overall exato + bônus de idade.
     * Bônus calibrado pela réplica analítica sobre a base v1
     * (`tools/replica_olheiro.py`, n=4.431): a tabela anterior
     * (10/8/6/4/2/0/-2) ficava sistematicamente 2–4 pontos abaixo da
     * média real de potencial−overall por faixa etária
     * (13,8/11,3/9,0/6,5/3,6/1,0/0,1), gerando viés de centro de
     * −2,43 sem observação; a tabela abaixo é essa média arredondada.
     */
    private fun priorPotential(overall: Int, age: Int): Int {
        val bonus = when {
            age <= 18 -> 14
            age <= 20 -> 11
            age <= 22 -> 9
            age <= 24 -> 6
            age <= 27 -> 4
            age <= 30 -> 1
            else -> 0
        }
        return (overall + bonus).coerceIn(1, 99)
    }

    /**
     * Verdades de atributo alinhadas a
     * [ScoutingAttributePrior.ATTRIBUTE_ORDER] (18 de linha, +5 de
     * goleiro quando há atributos de goleiro). Uso interno, nunca
     * exposto.
     */
    private fun attributeTruthValues(attributes: PlayerAttributes): IntArray {
        val technical = attributes.technical
        val physical = attributes.physical
        val mental = attributes.mental
        val goalkeeper = attributes.goalkeeper
        val values = IntArray(if (goalkeeper == null) 18 else 23)
        values[0] = technical.finishing
        values[1] = technical.passing
        values[2] = technical.dribbling
        values[3] = technical.tackling
        values[4] = technical.heading
        values[5] = technical.crossing
        values[6] = technical.technique
        values[7] = physical.pace
        values[8] = physical.stamina
        values[9] = physical.strength
        values[10] = physical.agility
        values[11] = physical.jumping
        values[12] = mental.vision
        values[13] = mental.positioning
        values[14] = mental.composure
        values[15] = mental.workRate
        values[16] = mental.leadership
        values[17] = mental.decisionMaking
        if (goalkeeper != null) {
            values[18] = goalkeeper.reflexes
            values[19] = goalkeeper.handling
            values[20] = goalkeeper.aerialReach
            values[21] = goalkeeper.oneOnOne
            values[22] = goalkeeper.distribution
        }
        return values
    }

    /** Alarga a faixa até [minWidth] em torno do ponto médio; nunca estreita. */
    private fun widen(range: EstimateRange, minWidth: Int): EstimateRange {
        if (range.width >= minWidth) return range
        val centerMilli = (range.low + range.high) * 500
        var low = Math.floorDiv(centerMilli - minWidth * 500 + 500, 1000)
        if (low < 1) low = 1
        if (low + minWidth > 99) low = 99 - minWidth
        return estimateRangeOf(low = low, high = low + minWidth)
    }

    // ------------------------------------------------------------------
    // Encaixe no preset, recomendação e relatório
    // ------------------------------------------------------------------

    private fun presetFitFor(
        career: CareerState,
        clubId: ClubId,
        base: PlayerBase,
        estimatedAttributes: Map<String, EstimateRange>,
    ): Int {
        val presetId = career.clubs[clubId]?.tacticalPresetId
        val preset = presetId?.let { TacticalPresets.byId(it) } ?: TacticalPresets.BALANCED
        return presetFit(preset, base, estimatedAttributes)
    }

    /**
     * Encaixe 0..100 do jogador no preset, calculado dos pontos médios
     * **estimados** ponderados pelos parâmetros do estilo (pressão pede
     * workRate/stamina, posse pede passe/técnica/visão, jogo direto pede
     * ritmo/cabeceio/força, largura pede cruzamento/drible...). Atributo
     * estimado médio 35 → 0, 90 → 100.
     */
    private fun presetFit(
        preset: TacticalPreset,
        base: PlayerBase,
        estimatedAttributes: Map<String, EstimateRange>,
    ): Int {
        // Caminho quente (decaimento/observação): índices diretos no
        // array de faixas, sem lista de componentes nem busca por
        // nome. Pesos e aritmética idênticos aos do caminho por nome.
        if (estimatedAttributes is AttributeEstimateMap) {
            return presetFitFromRanges(preset, base, estimatedAttributes.ranges)
        }
        val components: List<Pair<String, Int>> = if (base.isGoalkeeper) {
            listOf(
                "reflexes" to 3, "handling" to 2, "aerialReach" to 2,
                "oneOnOne" to 2, "distribution" to 1,
                "positioning" to 1, "composure" to 1,
            )
        } else {
            val p = preset.parameters
            listOf(
                "technique" to 2,
                "positioning" to 2,
                "composure" to 1,
                "stamina" to 1 + p.pressingIntensity / 20,
                "workRate" to p.pressingIntensity / 20 + p.counterPressing / 25,
                "pace" to p.tempo / 25 + p.passingDirectness / 25 +
                    p.defensiveLineHeight / 25,
                "agility" to p.counterPressing / 25,
                "decisionMaking" to p.tempo / 25,
                "heading" to p.passingDirectness / 20 + (100 - p.defensiveLineHeight) / 20,
                "strength" to p.passingDirectness / 25,
                "passing" to (100 - p.passingDirectness) / 20,
                "vision" to (100 - p.passingDirectness) / 25 + p.riskTaking / 25,
                "crossing" to p.width / 20,
                "dribbling" to p.width / 25 + p.riskTaking / 25,
                "tackling" to (100 - p.defensiveLineHeight) / 20,
                "finishing" to p.riskTaking / 25,
            )
        }
        var weightedSum = 0L
        var weightTotal = 0L
        for ((name, weight) in components) {
            if (weight <= 0) continue
            val range = estimatedAttributes[name] ?: continue
            val midMilli = (range.low + range.high) * 500L
            weightedSum += midMilli * weight
            weightTotal += weight
        }
        if (weightTotal == 0L) return 50
        val scoreMilli = weightedSum / weightTotal
        return ((scoreMilli - 35_000L) * 100L / 55_000L).toInt().coerceIn(0, 100)
    }

    /**
     * [presetFit] por índice em ATTRIBUTE_ORDER (finishing 0, passing
     * 1, dribbling 2, tackling 3, heading 4, crossing 5, technique 6,
     * pace 7, stamina 8, strength 9, agility 10, jumping 11, vision
     * 12, positioning 13, composure 14, workRate 15, leadership 16,
     * decisionMaking 17, reflexes 18, handling 19, aerialReach 20,
     * oneOnOne 21, distribution 22).
     */
    private fun presetFitFromRanges(
        preset: TacticalPreset,
        base: PlayerBase,
        ranges: Array<EstimateRange>,
    ): Int {
        var weightedSum = 0L
        var weightTotal = 0L
        fun add(index: Int, weight: Int) {
            if (weight <= 0 || index >= ranges.size) return
            val range = ranges[index]
            weightedSum += (range.low + range.high) * 500L * weight
            weightTotal += weight
        }
        if (base.isGoalkeeper) {
            add(18, 3)
            add(19, 2)
            add(20, 2)
            add(21, 2)
            add(22, 1)
            add(13, 1)
            add(14, 1)
        } else {
            val p = preset.parameters
            add(6, 2)
            add(13, 2)
            add(14, 1)
            add(8, 1 + p.pressingIntensity / 20)
            add(15, p.pressingIntensity / 20 + p.counterPressing / 25)
            add(
                7,
                p.tempo / 25 + p.passingDirectness / 25 +
                    p.defensiveLineHeight / 25,
            )
            add(10, p.counterPressing / 25)
            add(17, p.tempo / 25)
            add(
                4,
                p.passingDirectness / 20 +
                    (100 - p.defensiveLineHeight) / 20,
            )
            add(9, p.passingDirectness / 25)
            add(1, (100 - p.passingDirectness) / 20)
            add(12, (100 - p.passingDirectness) / 25 + p.riskTaking / 25)
            add(5, p.width / 20)
            add(2, p.width / 25 + p.riskTaking / 25)
            add(3, (100 - p.defensiveLineHeight) / 20)
            add(0, p.riskTaking / 25)
        }
        if (weightTotal == 0L) return 50
        val scoreMilli = weightedSum / weightTotal
        return ((scoreMilli - 35_000L) * 100L / 55_000L).toInt().coerceIn(0, 100)
    }

    private fun recommendationFor(
        overall: Int,
        estimatedPotential: EstimateRange,
        confidence: Int,
        presetFit: Int,
    ): ScoutRecommendation {
        val potentialMidMilli = (estimatedPotential.low + estimatedPotential.high) * 500
        val potentialScore = ((potentialMidMilli - 45_000) / 500).coerceIn(0, 100)
        val score = (presetFit * 45 + confidence * 20 + potentialScore * 35) / 100
        return when {
            presetFit < 35 || score < 38 ||
                (confidence >= 50 && estimatedPotential.high < overall) ->
                ScoutRecommendation.AVOID
            confidence >= 55 && presetFit >= 65 &&
                potentialMidMilli >= (overall + 2) * 1000 && score >= 68 ->
                ScoutRecommendation.SIGN
            confidence >= 35 && presetFit >= 55 && score >= 55 ->
                ScoutRecommendation.SHORTLIST
            else -> ScoutRecommendation.MONITOR
        }
    }

    /**
     * Poda de retenção dos relatórios: ficam os últimos
     * [MAX_REPORTS_PER_CLUB] de cada clube da CPU e os últimos
     * [MAX_REPORTS_USER_CLUB] do clube do treinador ([userClubId]),
     * preservando a ordem global de criação dos retidos. Único ponto
     * da regra — conclusão de missão em lote e relatório sob demanda
     * passam por aqui.
     */
    private fun retainReports(
        reports: List<ScoutReportState>,
        userClubId: ClubId?,
    ): List<ScoutReportState> {
        val keptPerClub = HashMap<ClubId, Int>()
        val keep = BooleanArray(reports.size)
        for (index in reports.indices.reversed()) {
            val clubId = reports[index].clubId
            val cap = if (clubId == userClubId) {
                MAX_REPORTS_USER_CLUB
            } else {
                MAX_REPORTS_PER_CLUB
            }
            val kept = keptPerClub[clubId] ?: 0
            if (kept < cap) {
                keep[index] = true
                keptPerClub[clubId] = kept + 1
            }
        }
        return reports.filterIndexed { index, _ -> keep[index] }
    }

    /**
     * Gera e anexa relatório a partir do conhecimento atual do clube.
     * Com [pendingReports], o relatório vai para a lista do chamador
     * (lote do dia em runMissions) e a carreira volta intacta: anexar
     * um a um copiava a lista retida (~1 mil) e revalidava o estado a
     * cada relatório. [knowledge] permite enxergar observação ainda
     * no overlay do dia sem fundir o mapa de conhecimento antes.
     * [reportSequence] é a sequência do id deste relatório.
     */
    private fun appendReport(
        career: CareerState,
        date: GameDate,
        clubId: ClubId,
        playerId: PlayerId,
        scoutId: String,
        playerBases: Map<PlayerId, PlayerBase>,
        pendingReports: MutableList<ScoutReportState>? = null,
        knowledge: PlayerKnowledgeState? = null,
        reportSequence: Long = career.development.scouting.nextReportSequence,
    ): Pair<CareerState, String> {
        val base = playerBases.getValue(playerId)
        val player = career.players.getValue(playerId)
        val estimate = estimateForKnowledge(
            career, clubId, playerId, playerBases,
            knowledge ?: knowledgeOf(career, clubId, playerId),
        ) ?: error("appendReport sem estimativa para ${playerId.value}")
        val presetId = career.clubs[clubId]?.tacticalPresetId
        val preset = presetId?.let { TacticalPresets.byId(it) } ?: TacticalPresets.BALANCED
        val recommendation = recommendationFor(
            player.currentOverall, estimate.estimatedPotential,
            estimate.confidence, estimate.presetFit,
        )
        val recommendationText = when (recommendation) {
            ScoutRecommendation.SIGN -> "contratar"
            ScoutRecommendation.SHORTLIST -> "manter na lista de alvos"
            ScoutRecommendation.MONITOR -> "continuar monitorando"
            ScoutRecommendation.AVOID -> "evitar"
        }
        val summary = "${base.name} (${base.primaryPosition}, ${base.age} anos): " +
            "overall ${player.currentOverall}, potencial estimado " +
            "${estimate.estimatedPotential.low}–${estimate.estimatedPotential.high}, " +
            "confiança ${estimate.confidence}% após ${estimate.observations} " +
            "observações, encaixe ${estimate.presetFit}% no preset ${preset.name}. " +
            "Recomendação: $recommendationText."
        val reportId = "report-$reportSequence"
        val report = ScoutReportState(
            reportId = reportId,
            clubId = clubId,
            playerId = playerId,
            scoutId = scoutId,
            createdEpochDay = date.epochDay,
            overall = player.currentOverall,
            estimatedPotential = estimate.estimatedPotential,
            estimatedAttributes = estimate.estimatedAttributes,
            confidence = estimate.confidence,
            presetFit = estimate.presetFit,
            recommendation = recommendation,
            summary = summary,
        )
        if (pendingReports != null) {
            pendingReports += report
            return career to reportId
        }
        val updated = updateScouting(career) { state ->
            state.copy(
                reports = retainReports(state.reports + report, career.currentClubId),
                nextReportSequence = state.nextReportSequence + 1L,
            )
        }
        return updated to reportId
    }

    // ------------------------------------------------------------------
    // Descoberta, região, necessidade
    // ------------------------------------------------------------------

    /**
     * Candidato de descoberta pré-computado do dia, achatado: tudo que
     * [discoverTargets] lia por candidato a cada missão (base, região
     * normalizada, escores de idade, posição) resolvido uma vez por
     * mapa de jogadores. Região vira id inteiro do pool; posição
     * secundária vira máscara de bits. Valores idênticos aos da
     * varredura antiga; só muda onde são calculados.
     */
    private class DiscoverCandidate(
        val playerId: PlayerId,
        /** Clube atual; [Long.MIN_VALUE] = agente livre. */
        val clubValue: Long,
        val overall: Int,
        val positionOrdinal: Int,
        val secondaryMask: Int,
        val lineOrdinal: Int,
        val nationalityRegionId: Int,
        /** País da liga do clube; -1 sem clube/país. */
        val countryRegionId: Int,
        val ageScore: Int,
        val youthBonus: Int,
    ) {
        /** Teto do escore base: necessidade é no máximo 100. */
        val upperBound: Int = overall * 10 + ageScore + 100
        val youthUpperBound: Int = upperBound + youthBonus
    }

    /**
     * Pool de descoberta reutilizável enquanto o mapa de jogadores for
     * a mesma instância (e tamanho): candidatos particionados pela
     * especialidade da missão e ordenados pelo teto do escore, para a
     * varredura parar quando nem o teto + jitter máximo alcança o
     * pior do top. Médias de linha por clube também vivem aqui.
     */
    private class DiscoverPool {
        var sourcePlayers: Map<PlayerId, PlayerCareerState>? = null
        var sourceSize: Int = -1
        var all: List<DiscoverCandidate> = emptyList()
        var youth: List<DiscoverCandidate> = emptyList()
        var byLine: List<List<DiscoverCandidate>> = emptyList()
        var regionIds: Map<String, Int> = emptyMap()

        /**
         * Médias de linha de todos os clubes (Int.MIN_VALUE = linha
         * vazia), calculadas na montagem do pool: por clube/missão
         * era uma varredura do mundo por clube com missão ativa.
         */
        var lineAveragesByClub: Map<ClubId, IntArray> = emptyMap()
    }

    private fun ensureDiscoverPool(
        pool: DiscoverPool,
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase>,
    ) {
        with(pool) {
            if (sourcePlayers === career.players &&
                sourceSize == career.players.size
            ) {
                return
            }
            val regionIdByName = HashMap<String, Int>()
            fun regionId(raw: String): Int {
                val normalized = normalizeRegion(raw)
                return regionIdByName.getOrPut(normalized) {
                    regionIdByName.size
                }
            }
            val built = ArrayList<DiscoverCandidate>(career.players.size)
            // Top-4 de overall por clube/linha para as médias de
            // necessidade, na mesma passada dos candidatos.
            val topByClub = HashMap<ClubId, Array<IntArray>>()
            val countByClub = HashMap<ClubId, IntArray>()
            for ((playerId, player) in career.players) {
                val base = playerBases[playerId] ?: continue
                val playerClubId = player.clubId
                if (playerClubId != null) {
                    val lineOrdinal = base.primaryPosition.line.ordinal
                    val top = topByClub.getOrPut(playerClubId) {
                        Array(PositionLine.entries.size) {
                            IntArray(4) { Int.MIN_VALUE }
                        }
                    }[lineOrdinal]
                    val counts = countByClub.getOrPut(playerClubId) {
                        IntArray(PositionLine.entries.size)
                    }
                    counts[lineOrdinal]++
                    var insertAt = top.size - 1
                    if (player.currentOverall > top[insertAt]) {
                        while (insertAt > 0 &&
                            top[insertAt - 1] < player.currentOverall
                        ) {
                            top[insertAt] = top[insertAt - 1]
                            insertAt--
                        }
                        top[insertAt] = player.currentOverall
                    }
                }
                val country = player.clubId?.let { clubId ->
                    leagueCountryOf(clubId, clubBases, leagueBases)
                }
                var secondaryMask = 0
                for (position in base.secondaryPositions) {
                    secondaryMask = secondaryMask or (1 shl position.ordinal)
                }
                built += DiscoverCandidate(
                    playerId = playerId,
                    clubValue = player.clubId?.value ?: Long.MIN_VALUE,
                    overall = player.currentOverall,
                    positionOrdinal = base.primaryPosition.ordinal,
                    secondaryMask = secondaryMask,
                    lineOrdinal = base.primaryPosition.line.ordinal,
                    nationalityRegionId = regionId(base.nationalityCode),
                    countryRegionId = country?.let { regionId(it) } ?: -1,
                    ageScore = when {
                        base.age <= 21 -> 60
                        base.age <= 24 -> 40
                        base.age <= 27 -> 20
                        base.age <= 30 -> 0
                        else -> -30
                    },
                    youthBonus = max(0, 24 - base.age) * 5,
                )
            }
            // Ordenar pelo teto do escore: a varredura encontra os
            // melhores primeiro e pode parar cedo (ver discoverTargets).
            all = built.sortedByDescending { it.upperBound }
            // youthBonus > 0 equivale a idade <= 23 (perfil YOUTH).
            youth = built
                .filter { it.youthBonus > 0 }
                .sortedByDescending { it.youthUpperBound }
            byLine = PositionLine.entries.map { line ->
                all.filter { it.lineOrdinal == line.ordinal }
            }
            regionIds = regionIdByName
            lineAveragesByClub = topByClub.mapValues { (clubId, top) ->
                val counts = countByClub.getValue(clubId)
                IntArray(PositionLine.entries.size) { lineOrdinal ->
                    val count = counts[lineOrdinal]
                    if (count == 0) {
                        Int.MIN_VALUE
                    } else {
                        // Goleiro: média do melhor; demais linhas:
                        // média dos 4 melhores (mesma amostra de
                        // lineAveragesForClub).
                        val sample = if (
                            lineOrdinal == PositionLine.GOALKEEPER.ordinal
                        ) {
                            1
                        } else {
                            min(4, count)
                        }
                        var sum = 0
                        for (index in 0 until sample) {
                            sum += top[lineOrdinal][index]
                        }
                        sum / sample
                    }
                }
            }
            sourcePlayers = career.players
            sourceSize = career.players.size
        }
    }

    /**
     * Alvos novos da missão, só coerentes com região/posição/perfil e fora
     * do clube. Ranking por overall exato, idade, necessidade da linha e
     * jitter determinístico da missão — potencial/atributo verdadeiros
     * não entram na descoberta de quem ainda não foi observado.
     */
    private fun discoverTargets(
        career: CareerState,
        mission: ScoutMissionState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase>,
        limit: Int,
        pool: DiscoverPool,
    ): List<PlayerId> {
        if (limit <= 0) return emptyList()
        ensureDiscoverPool(pool, career, playerBases, clubBases, leagueBases)
        // Partição da especialidade já aplica specialtyProfileMatches.
        val youthMission = mission.specialty == ScoutSpecialty.YOUTH
        val candidates = when (mission.specialty) {
            ScoutSpecialty.GENERAL, ScoutSpecialty.TACTICAL_FIT -> pool.all
            ScoutSpecialty.YOUTH -> pool.youth
            ScoutSpecialty.GOALKEEPERS ->
                pool.byLine[PositionLine.GOALKEEPER.ordinal]
            ScoutSpecialty.DEFENDERS ->
                pool.byLine[PositionLine.DEFENCE.ordinal]
            ScoutSpecialty.MIDFIELDERS ->
                pool.byLine[PositionLine.MIDFIELD.ordinal]
            ScoutSpecialty.ATTACKERS ->
                pool.byLine[PositionLine.ATTACK.ordinal]
        }
        // Médias de linha de todos os clubes já vêm do pool (uma
        // passada na montagem). Int.MIN_VALUE = linha vazia.
        val averagesByLine = pool.lineAveragesByClub[mission.clubId]
            ?: IntArray(PositionLine.entries.size) { Int.MIN_VALUE }
        val region = normalizeRegion(mission.regionCode)
        val regionId = if (region == "WORLD") {
            -2
        } else {
            // Região que nenhum candidato tem: ninguém passa no filtro.
            pool.regionIds[region] ?: return emptyList()
        }
        val missionPositionOrdinal = mission.position?.ordinal ?: -1
        val missionPositionBit = if (missionPositionOrdinal >= 0) {
            1 shl missionPositionOrdinal
        } else {
            0
        }
        val missionClubValue = mission.clubId.value
        // Alvos já na missão são no máximo 12: busca linear em array
        // primitivo sai mais barata que hash por candidato.
        val alreadyValues = LongArray(mission.targetPlayerIds.size) { index ->
            mission.targetPlayerIds[index].value
        }
        // Prefixo do hash de jitter é o mesmo para todo candidato:
        // continua o FNV a partir do estado do prefixo (hash idêntico
        // ao de stableHash("${mission.missionId}:${playerId.value}")).
        val jitterPrefixState = fnvState("${mission.missionId}:")
        // Top-[limit] limitado (score desc, playerId asc), como antes.
        // Candidatos vêm ordenados pelo teto do escore base e o jitter
        // é 0..40: quando o teto + 40 do próximo fica abaixo do pior
        // escore final do top, nenhum restante pode entrar (nem
        // empatar) e a varredura para — mesmo resultado, sem varrer
        // o mundo inteiro por missão.
        val best = mutableListOf<Pair<Int, PlayerId>>()
        fun isBetter(score: Int, playerId: PlayerId, other: Pair<Int, PlayerId>): Boolean =
            score > other.first ||
                (score == other.first && playerId.value < other.second.value)
        for (candidate in candidates) {
            val upperBound = if (youthMission) {
                candidate.youthUpperBound
            } else {
                candidate.upperBound
            }
            if (best.size == limit && upperBound + 40 < best.last().first) {
                break
            }
            if (candidate.clubValue == missionClubValue) continue
            if (missionPositionOrdinal >= 0 &&
                candidate.positionOrdinal != missionPositionOrdinal &&
                candidate.secondaryMask and missionPositionBit == 0
            ) {
                continue
            }
            if (regionId >= 0 &&
                candidate.nationalityRegionId != regionId &&
                candidate.countryRegionId != regionId
            ) {
                continue
            }
            var alreadyTarget = false
            for (value in alreadyValues) {
                if (value == candidate.playerId.value) {
                    alreadyTarget = true
                    break
                }
            }
            if (alreadyTarget) continue
            val average = averagesByLine[candidate.lineOrdinal]
            val need = if (average == Int.MIN_VALUE) {
                90
            } else {
                (50 + (candidate.overall - average) * 4).coerceIn(0, 100)
            }
            val ageScore = candidate.ageScore +
                if (youthMission) candidate.youthBonus else 0
            val baseScore = candidate.overall * 10 + ageScore + need
            // Jitter é 0..40: quem não alcança o pior do top nem com o
            // jitter máximo não precisa do hash.
            if (best.size == limit && baseScore + 40 < best.last().first) continue
            val jitter = Math.floorMod(
                stableHashFromState(jitterPrefixState, candidate.playerId.value),
                41L,
            ).toInt()
            val score = baseScore + jitter
            if (best.size == limit && !isBetter(score, candidate.playerId, best.last())) {
                continue
            }
            var insertAt = best.size
            while (insertAt > 0 &&
                isBetter(score, candidate.playerId, best[insertAt - 1])
            ) {
                insertAt--
            }
            best.add(insertAt, score to candidate.playerId)
            if (best.size > limit) best.removeAt(best.lastIndex)
        }
        return best.map { it.second }
    }

    /** Perfil de alvo da especialidade (filtro de descoberta da missão). */
    private fun specialtyProfileMatches(specialty: ScoutSpecialty, base: PlayerBase): Boolean =
        when (specialty) {
            ScoutSpecialty.GENERAL, ScoutSpecialty.TACTICAL_FIT -> true
            ScoutSpecialty.YOUTH -> base.age <= 23
            ScoutSpecialty.GOALKEEPERS -> base.primaryPosition.line == PositionLine.GOALKEEPER
            ScoutSpecialty.DEFENDERS -> base.primaryPosition.line == PositionLine.DEFENCE
            ScoutSpecialty.MIDFIELDERS -> base.primaryPosition.line == PositionLine.MIDFIELD
            ScoutSpecialty.ATTACKERS -> base.primaryPosition.line == PositionLine.ATTACK
        }

    /** Especialidade do olheiro casa com o perfil do jogador observado? */
    private fun specialtyMatches(specialty: ScoutSpecialty, base: PlayerBase): Boolean =
        when (specialty) {
            ScoutSpecialty.GENERAL, ScoutSpecialty.TACTICAL_FIT -> false
            ScoutSpecialty.YOUTH -> base.age <= 23
            ScoutSpecialty.GOALKEEPERS -> base.primaryPosition.line == PositionLine.GOALKEEPER
            ScoutSpecialty.DEFENDERS -> base.primaryPosition.line == PositionLine.DEFENCE
            ScoutSpecialty.MIDFIELDERS -> base.primaryPosition.line == PositionLine.MIDFIELD
            ScoutSpecialty.ATTACKERS -> base.primaryPosition.line == PositionLine.ATTACK
        }

    private fun normalizeRegion(regionCode: String): String =
        regionCode.trim().uppercase()

    private fun isValidRegion(region: String): Boolean =
        region.isNotEmpty() && region.length <= 12 &&
            region.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    /** Jogador está na região? Nacionalidade ou país da liga do clube dele. */
    private fun playerInRegion(
        base: PlayerBase,
        player: PlayerCareerState,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase>,
        regionCode: String,
    ): Boolean {
        val region = normalizeRegion(regionCode)
        if (region == "WORLD") return true
        if (normalizeRegion(base.nationalityCode) == region) return true
        val clubId = player.clubId ?: return false
        val country = leagueCountryOf(clubId, clubBases, leagueBases) ?: return false
        return normalizeRegion(country) == region
    }


    private fun leagueCountryOf(
        clubId: ClubId,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase>,
    ): String? {
        val leagueId = clubBases[clubId]?.leagueId ?: return null
        return leagueBases[leagueId]?.countryCode
    }

    /** Familiaridade regional: mesma região 1,25; mundial 1,0; estranha 0,8. */
    private fun regionFamiliarityMilli(scoutRegion: String, missionRegion: String): Int {
        val scout = normalizeRegion(scoutRegion)
        val mission = normalizeRegion(missionRegion)
        return when {
            mission == "WORLD" -> 1000
            scout == mission -> 1250
            scout == "WORLD" -> 1000
            else -> 800
        }
    }

    /**
     * Necessidade 0..100 de um jogador de overall [targetOverall] na linha
     * [line] do clube: compara com a média dos melhores da linha no
     * elenco (goleiro: o melhor). Linha vazia = necessidade alta.
     */
    private fun lineNeed(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        line: PositionLine,
        targetOverall: Int,
    ): Int = lineNeedFromAverage(
        lineAverage(career, playerBases, clubId, line),
        targetOverall,
    )

    /**
     * Média dos melhores da linha no elenco (goleiro: o melhor);
     * `null` = linha vazia. Depende só de clube+linha, nunca do alvo:
     * quem avalia muitos candidatos pré-computa/cacheia este valor.
     */
    private fun lineAverage(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
        line: PositionLine,
    ): Int? {
        val lineOveralls = career.players.values
            .filter { it.clubId == clubId }
            .filter { playerBases[it.playerId]?.primaryPosition?.line == line }
            .map { it.currentOverall }
            .sortedDescending()
        if (lineOveralls.isEmpty()) return null
        val sample = lineOveralls.take(if (line == PositionLine.GOALKEEPER) 1 else 4)
        return sample.sum() / sample.size
    }

    /**
     * Médias das 4 linhas do clube numa varredura só dos jogadores
     * (mesma amostra/aritmética de [lineAverage] por linha).
     */
    private fun lineAveragesForClub(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
    ): Map<PositionLine, Int?> {
        // Top-4 por linha em arrays primitivos, mesma amostra/
        // aritmética da ordenação completa anterior.
        val top = Array(PositionLine.entries.size) {
            IntArray(4) { Int.MIN_VALUE }
        }
        val counts = IntArray(PositionLine.entries.size)
        for (player in career.players.values) {
            if (player.clubId != clubId) continue
            val line = playerBases[player.playerId]?.primaryPosition?.line
                ?: continue
            val lineOrdinal = line.ordinal
            counts[lineOrdinal]++
            val lineTop = top[lineOrdinal]
            var insertAt = lineTop.size - 1
            if (player.currentOverall > lineTop[insertAt]) {
                while (insertAt > 0 &&
                    lineTop[insertAt - 1] < player.currentOverall
                ) {
                    lineTop[insertAt] = lineTop[insertAt - 1]
                    insertAt--
                }
                lineTop[insertAt] = player.currentOverall
            }
        }
        return PositionLine.entries.associateWith { line ->
            val count = counts[line.ordinal]
            if (count == 0) {
                null
            } else {
                val sample = if (line == PositionLine.GOALKEEPER) {
                    1
                } else {
                    min(4, count)
                }
                var sum = 0
                for (index in 0 until sample) sum += top[line.ordinal][index]
                sum / sample
            }
        }
    }

    /** Necessidade a partir da média pré-computada; linha vazia = 90. */
    private fun lineNeedFromAverage(average: Int?, targetOverall: Int): Int {
        if (average == null) return 90
        return (50 + (targetOverall - average) * 4).coerceIn(0, 100)
    }

    private fun weakestLineSpecialty(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        clubId: ClubId,
    ): ScoutSpecialty {
        // Uma passada com top-4 por linha (antes: quatro varreduras
        // do mundo com ordenação, uma por linha). Média vazia = 0 e
        // empate fica com a primeira linha, como antes.
        val top = Array(PositionLine.entries.size) {
            IntArray(4) { Int.MIN_VALUE }
        }
        val counts = IntArray(PositionLine.entries.size)
        for (player in career.players.values) {
            if (player.clubId != clubId) continue
            val line = playerBases[player.playerId]?.primaryPosition?.line
                ?: continue
            val lineOrdinal = line.ordinal
            counts[lineOrdinal]++
            val lineTop = top[lineOrdinal]
            var insertAt = lineTop.size - 1
            if (player.currentOverall > lineTop[insertAt]) {
                while (insertAt > 0 &&
                    lineTop[insertAt - 1] < player.currentOverall
                ) {
                    lineTop[insertAt] = lineTop[insertAt - 1]
                    insertAt--
                }
                lineTop[insertAt] = player.currentOverall
            }
        }
        var weakest = PositionLine.MIDFIELD
        var weakestAverage = Int.MAX_VALUE
        for (line in PositionLine.entries) {
            val count = counts[line.ordinal]
            val average = if (count == 0) {
                0
            } else {
                val sample = min(4, count)
                var sum = 0
                for (index in 0 until sample) sum += top[line.ordinal][index]
                sum / sample
            }
            if (average < weakestAverage) {
                weakestAverage = average
                weakest = line
            }
        }
        return when (weakest) {
            PositionLine.GOALKEEPER -> ScoutSpecialty.GOALKEEPERS
            PositionLine.DEFENCE -> ScoutSpecialty.DEFENDERS
            PositionLine.MIDFIELD -> ScoutSpecialty.MIDFIELDERS
            PositionLine.ATTACK -> ScoutSpecialty.ATTACKERS
        }
    }

    /**
     * Hash estável próprio (FNV-1a 64 + finalizador SplitMix): viés e
     * jitter determinísticos entre versões, sem `kotlin.random` e sem
     * depender de `String.hashCode`. Mudar constantes muda estimativas de
     * saves existentes — tratar como versão do modelo de precisão.
     */
    /**
     * Estado FNV-1a de `"clube:jogador:"` sem montar string nem array
     * de bytes (IDs decimais ASCII, mesmos bytes de [fnvState]).
     */
    private fun fnvStateOfPair(first: Long, second: Long): Long {
        var hash = 0xcbf29ce484222325UL.toLong()
        hash = fnvAppendDecimal(hash, first)
        hash = hash xor ':'.code.toLong()
        hash *= 0x100000001b3L
        hash = fnvAppendDecimal(hash, second)
        hash = hash xor ':'.code.toLong()
        hash *= 0x100000001b3L
        return hash
    }

    private fun fnvAppendDecimal(state: Long, value: Long): Long {
        var hash = state
        var remaining = value
        if (remaining < 0L) {
            hash = hash xor '-'.code.toLong()
            hash *= 0x100000001b3L
            remaining = -remaining
        }
        var divisor = 1L
        while (remaining / divisor >= 10L) divisor *= 10L
        while (divisor > 0L) {
            val digit = (remaining / divisor).toInt()
            hash = hash xor ('0'.code + digit).toLong()
            hash *= 0x100000001b3L
            remaining %= divisor
            divisor /= 10L
        }
        return hash
    }

    /** Estado FNV-1a após consumir [text] (sem o finalizador). */
    private fun fnvState(text: String): Long {
        var hash = 0xcbf29ce484222325UL.toLong()
        for (byte in text.encodeToByteArray()) {
            hash = hash xor (byte.toLong() and 0xFFL)
            hash *= 0x100000001b3L
        }
        return hash
    }

    private fun stableHashFinalize(state: Long): Long {
        var hash = state
        hash = hash xor (hash ushr 33)
        hash *= 0xff51afd7ed558ccdUL.toLong()
        hash = hash xor (hash ushr 33)
        hash *= 0xc4ceb9fe1a85ec53UL.toLong()
        return hash xor (hash ushr 33)
    }

    private fun stableHash(text: String): Long = stableHashFinalize(fnvState(text))

    /**
     * Hash de `prefixo + sufixo decimal` continuando o FNV do prefixo:
     * idêntico a `stableHash(prefixo + sufixo.toString())`, sem montar
     * a string nem o array de bytes por candidato.
     */
    private fun stableHashFromState(prefixState: Long, suffix: Long): Long {
        if (suffix == Long.MIN_VALUE) {
            return stableHashFromState(prefixState, suffix.toString())
        }
        var hash = prefixState
        var value = suffix
        if (value < 0L) {
            hash = hash xor '-'.code.toLong()
            hash *= 0x100000001b3L
            value = -value
        }
        // Dígitos decimais sem montar a string (String.valueOf era
        // alocação por candidato no profile).
        var divisor = 1L
        while (value / divisor >= 10L) divisor *= 10L
        while (divisor > 0L) {
            val digit = (value / divisor).toInt()
            hash = hash xor ('0'.code + digit).toLong()
            hash *= 0x100000001b3L
            value %= divisor
            divisor /= 10L
        }
        return stableHashFinalize(hash)
    }

    /** Idem, com sufixo textual ASCII (dígitos, '-', nomes de atributo). */
    private fun stableHashFromState(prefixState: Long, suffix: String): Long {
        var hash = prefixState
        for (char in suffix) {
            // Sufixo ASCII: byte UTF-8 é o próprio código do caractere.
            hash = hash xor char.code.toLong()
            hash *= 0x100000001b3L
        }
        return stableHashFinalize(hash)
    }
}
