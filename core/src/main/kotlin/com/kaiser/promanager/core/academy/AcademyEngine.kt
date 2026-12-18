package com.kaiser.promanager.core.academy

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.model.AcademyIntakeRecord
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.YouthOrigin
import com.kaiser.promanager.core.model.YouthPlayerState
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.rng.DeterministicRng
import com.kaiser.promanager.core.staff.StaffEngine
import kotlin.math.floor

/**
 * Categoria de base: fornada anual, sub-20, promoção, dispensa,
 * empréstimo e custo — para o clube do usuário e para os clubes da IA,
 * pelas mesmas regras e validações (paridade CPU).
 *
 * Contrato com o mundo (quem orquestra a temporada chama, nesta ordem):
 *
 * 1. [initializeDevelopment] na criação da carreira (e quando um clube
 *    novo entrar): deriva academia/instalações/comissão/investimento da
 *    reputação, sem sobrescrever clube já configurado.
 * 2. [registerRealYouth] na criação: jovens reais da database (idade
 *    ≤ 20 no clube) entram no acompanhamento da base sem duplicar
 *    identidade nem criar `PlayerBase` novo.
 * 3. No rollover anual: [processSeasonRollover] (saída aos 21 de quem
 *    não foi promovido) e depois [runAnnualIntake] (fornada do ano,
 *    idempotente por clube/temporada). As idades dos gerados voltam em
 *    [IntakeResult.generatedAges] para o mundo registrar em
 *    `playerAges`.
 * 4. Toda semana: [processYouthWeek] com os minutos profissionais da
 *    semana (incluindo empréstimo) e [processWeeklyAcademyCosts] para o
 *    custo no ledger financeiro único.
 * 5. Comandos do usuário/IA: [promote] e [release], validados antes de
 *    qualquer mutação — comando inválido devolve [AcademyResult.Failure]
 *    e não toca o estado.
 *
 * Tetos que impedem o mundo de inflar:
 *
 * - Sub-20 de cada clube: no máximo [MAX_YOUTH_SQUAD] jovens em
 *   [YouthStatus.ACADEMY]/[YouthStatus.LOANED]. A fornada só ocupa o
 *   espaço livre.
 * - Necessidade do mundo: a fornada cheia pressupõe ≈[TARGET_PLAYERS_PER_CLUB]
 *   jogadores contratados por clube (elenco profissional + sub-20).
 *   Acima disso ela encolhe (2/3, 1/3) e zera quando o mundo já tem
 *   jogadores demais; quando aposentadorias/saídas esvaziam o mundo, ela
 *   volta ao tamanho normal. Agentes livres não contam como contratados.
 *   O alvo é o estado estacionário medido no harness de 1 temporada
 *   (2026-12-18): elenco profissional real ≈21/clube + pipeline sub-20
 *   de ≈10 (fornada de ≈3/ano por ≈3,5 anos de residência até promoção,
 *   dispensa ou saída aos 21). O alvo anterior (48) nunca freava — o
 *   mundo real tinha 36,8 contratados/clube e a fornada de 2.452 jovens
 *   contra 185 saídas inflou o mundo a 1,20× numa temporada.
 * - Saídas registradas: promoção, dispensa e saída aos 21 atualizam o
 *   [AcademyIntakeRecord] da fornada de origem.
 *
 * IDs gerados vivem numa faixa alta ([GENERATED_ID_BASE] + sequência
 * monotônica de `AcademyState.nextGeneratedSequence`), longe dos IDs da
 * database, e nunca são reutilizados — mesmo que um ID da faixa já
 * exista por algum caminho, a sequência pula por cima dele.
 *
 * Comissão técnica (só com `management.isInitialized`; sem gestão, o
 * comportamento é exatamente o anterior — um canal, um caminho). O
 * diretor de base já dirige, pela qualidade sincronizada
 * `youthCoachQuality`, o desenvolvimento de treino de quem tem até 22
 * anos e a média de potencial da fornada (`YouthFactory`); por isso
 * `academyIntakePotentialDeltaMilli` NÃO é aplicado na fornada e
 * `academyYouthDevelopmentMilli` NÃO multiplica o treino. O canal
 * próprio do diretor é este motor:
 * - **desenvolvimento semanal do jovem** em [processYouthWeek]
 *   (`academyYouthDevelopmentMilli` sobre o delta do score de
 *   desenvolvimento, pelo clube formador mesmo se emprestado);
 * - **realização de potencial** (`academyPotentialRealizationMilli`)
 *   aplicada uma vez, na promoção/graduação ao profissional: a fração
 *   do hiato potencial−overall que a formação entrega.
 * E o custo: com a gestão inicializada, o componente
 * `youthCoachQuality * 15` sai do custo semanal da academia — o salário
 * do diretor entra na folha única de staff do coordenador.
 *
 * Este motor é o único escritor de `DevelopmentState.academy` e dos
 * campos de clube em `DevelopmentState.clubs`. Overall/atributos do
 * jovem evoluem pelo treino; moral do profissional promovido é do motor
 * de pessoas — aqui a moral só é ajustada enquanto o jovem está na base
 * ou emprestado. Empréstimo em si é do mercado: [syncLoanStatus] apenas
 * reflete o empréstimo vigente no status do jovem, sem apagar o clube
 * formador.
 */
object AcademyEngine {

    /** Teto do sub-20 por clube (ACADEMY + LOANED). */
    const val MAX_YOUTH_SQUAD: Int = 24

    /** Temporadas de fornada retidas no estado (além da corrente). */
    const val INTAKE_RETENTION_SEASONS: Int = 6

    /** Teto do elenco profissional (papel diferente de YOUTH), como no mercado. */
    const val MAX_SENIOR_SQUAD: Int = 28

    /**
     * Jogadores contratados por clube que o mundo "precisa" manter:
     * ≈21 profissionais + ≈10 de sub-20 em estado estacionário (ver
     * doc da classe). Com fornada-base de 2–4 e o freio de
     * [worldNeedFactor], a entrada anual equilibra saídas
     * (aposentadorias + dispensas da base ≈330/temporada no harness)
     * em vez de somar ≈1.285 jovens líquidos por rollover.
     */
    const val TARGET_PLAYERS_PER_CLUB: Int = 32

    /** Base da faixa de IDs gerados; database vive muito abaixo disto. */
    const val GENERATED_ID_BASE: Long = 900_000_000L

    /** Idade máxima para entrar no acompanhamento como jovem real. */
    const val REAL_YOUTH_MAX_AGE: Int = 20

    /** Aos 21, quem não foi promovido sai do sub-20. */
    const val AGE_OUT_AGE: Int = 21

    /** Minutos profissionais que graduam o jovem aos 21 mesmo sem promoção formal. */
    const val GRADUATION_MINUTES: Int = 900

    sealed interface AcademyResult {
        data class Success(val career: CareerState) : AcademyResult
        data class Failure(val reason: String) : AcademyResult
    }

    /**
     * Resultado de uma fornada anual do mundo inteiro. [generatedAges]
     * traz a idade de cada jovem criado para o mundo integrar em
     * `playerAges`; [alreadyProcessed] é verdadeiro quando todos os
     * clubes já tinham a fornada da temporada registrada (chamada
     * repetida não gera ninguém de novo nem consome RNG).
     */
    data class IntakeResult(
        val career: CareerState,
        val generatedIds: List<PlayerId> = emptyList(),
        val generatedAges: Map<PlayerId, Int> = emptyMap(),
        val alreadyProcessed: Boolean = false,
    )

    /** Saídas do rollover anual, para notícias e auditoria do mundo. */
    data class RolloverResult(
        val career: CareerState,
        val promotedIds: List<PlayerId> = emptyList(),
        val releasedIds: List<PlayerId> = emptyList(),
    )

    // ------------------------------------------------------------------
    // Inicialização a partir da reputação
    // ------------------------------------------------------------------

    /**
     * Configura [ClubDevelopmentState] de cada clube da carreira que
     * ainda não tem um, derivando da reputação da base. Clube já
     * configurado (usuário ajustou investimento, save antigo etc.) nunca
     * é sobrescrito. Clube sem base conhecida usa reputação neutra 50.
     */
    fun initializeDevelopment(
        career: CareerState,
        clubBases: Map<ClubId, ClubBase>,
    ): CareerState {
        val missing = career.clubs.keys
            .filter { it !in career.development.clubs }
            .sortedBy { it.value }
        if (missing.isEmpty()) return career
        var clubs = career.development.clubs
        for (clubId in missing) {
            val reputation = clubBases[clubId]?.reputation ?: 50
            clubs = clubs + (clubId to developmentForReputation(clubId, reputation))
        }
        return career.copy(development = career.development.copy(clubs = clubs))
    }

    /** Academia/comissão/investimento coerentes com a reputação (1..100). */
    internal fun developmentForReputation(
        clubId: ClubId,
        reputation: Int,
    ): ClubDevelopmentState {
        val academyLevel = when {
            reputation >= 85 -> 5
            reputation >= 72 -> 4
            reputation >= 58 -> 3
            reputation >= 42 -> 2
            else -> 1
        }
        val facilitiesLevel = when {
            reputation >= 80 -> 5
            reputation >= 68 -> 4
            reputation >= 54 -> 3
            reputation >= 40 -> 2
            else -> 1
        }
        val investment = academyInvestmentWeeklyEur(academyLevel, reputation)
        return ClubDevelopmentState(
            clubId = clubId,
            academyLevel = academyLevel,
            trainingFacilitiesLevel = facilitiesLevel,
            assistantQuality = (32 + reputation * 55 / 100 + facilitiesLevel * 2)
                .coerceIn(1, 100),
            youthCoachQuality = (30 + reputation * 55 / 100 + academyLevel * 2)
                .coerceIn(1, 100),
            fitnessCoachQuality = (30 + reputation * 50 / 100 + facilitiesLevel * 2)
                .coerceIn(1, 100),
            academyInvestmentWeeklyEur = investment,
        )
    }

    /**
     * Estrutura inicial quando o pacote declara o nível de academia do
     * clube: o nível declarado manda (campo presente na fonte), reputação
     * alimenta instalações/comissão e escala o investimento do nível.
     * Regra registrada: REGRA_ACADEMIA_DO_PACOTE.
     */
    internal fun developmentForPackage(
        clubId: ClubId,
        reputation: Int,
        academyLevel: Int,
    ): ClubDevelopmentState {
        require(academyLevel in 1..5) {
            "developmentForPackage: academyLevel fora de 1..5: $academyLevel"
        }
        val derived = developmentForReputation(clubId, reputation)
        return derived.copy(
            academyLevel = academyLevel,
            youthCoachQuality = (30 + reputation * 55 / 100 + academyLevel * 2)
                .coerceIn(1, 100),
            academyInvestmentWeeklyEur = academyInvestmentWeeklyEur(
                academyLevel, reputation,
            ),
        )
    }

    // Investimento escala com a reputação: elite paga ~1,4x a base do
    // nível, clube pequeno ~0,8x. Semanal, em euros.
    private fun academyInvestmentWeeklyEur(
        academyLevel: Int,
        reputation: Int,
    ): Long {
        val baseInvestment = when (academyLevel) {
            1 -> 2_000L
            2 -> 5_000L
            3 -> 12_000L
            4 -> 28_000L
            else -> 60_000L
        }
        return baseInvestment * (50L + reputation) / 100L
    }

    // ------------------------------------------------------------------
    // Jovens reais da database
    // ------------------------------------------------------------------

    /**
     * Registra os jovens reais (idade ≤ [REAL_YOUTH_MAX_AGE], com clube)
     * no acompanhamento da base como [YouthOrigin.REAL_DATABASE].
     *
     * Não cria `PlayerBase`, não duplica quem já está registrado e não
     * mexe em papel/contrato: um jovem real já titular continua titular,
     * só passa a ser acompanhado (expectativa, minutos, saída aos 21).
     * Emprestado registra o clube dono como formador. Idade vem de
     * [playerAges] (idade corrente do mundo) e cai para a idade da base
     * quando o mundo ainda não a registrou.
     */
    fun registerRealYouth(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        playerAges: Map<PlayerId, Int>,
        seasonYear: Int,
    ): CareerState {
        var youth = career.development.academy.youth
        var changed = false
        val candidates = career.players.values
            .filter { it.clubId != null }
            .sortedBy { it.playerId.value }
        for (player in candidates) {
            if (player.playerId in youth) continue
            if (player.playerId in career.generatedPlayers) continue
            val base = playerBases[player.playerId] ?: continue
            val age = playerAges[player.playerId] ?: base.age
            if (age > REAL_YOUTH_MAX_AGE) continue
            val academyClubId = player.loan?.parentClubId ?: player.clubId ?: continue
            val potential = player.currentPotential
            youth = youth + (player.playerId to YouthPlayerState(
                playerId = player.playerId,
                academyClubId = academyClubId,
                intakeSeasonYear = seasonYear,
                origin = YouthOrigin.REAL_DATABASE,
                status = if (player.loan != null) YouthStatus.LOANED else YouthStatus.ACADEMY,
                // Jovem real é mais conhecido que o de fornada, mas a
                // faixa continua larga: potencial é estimativa.
                estimatedPotentialLow = (potential - 10).coerceIn(1, 99),
                estimatedPotentialHigh = (potential + 5).coerceIn(1, 99),
                careerExpectation = (35 + (potential - 65)).coerceIn(20, 85),
                professionalMinutes = 0,
                developmentScoreMilli = 500,
            ))
            changed = true
        }
        if (!changed) return career
        return career.copy(
            development = career.development.copy(
                academy = career.development.academy.copy(youth = youth),
            ),
        )
    }

    // ------------------------------------------------------------------
    // Fornada anual
    // ------------------------------------------------------------------

    /**
     * Fornada anual de todos os clubes da carreira (usuário e IA, mesma
     * regra), na ordem estável dos IDs de clube, consumindo o stream
     * "academy" do RNG da carreira.
     *
     * Idempotente por `processedAcademyIntakes` ("clubId:seasonYear"):
     * clube já processado na temporada é pulado; se todos já foram, o
     * estado volta intacto. O tamanho de cada fornada é o menor entre
     * espaço livre do sub-20 e o tamanho-base do nível de academia
     * (2..4, +1 com investimento alto, +1 se o elenco profissional
     * está curto), reduzido quando o mundo já tem jogadores contratados
     * demais por clube.
     */
    fun runAnnualIntake(
        career: CareerState,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase>,
        seasonYear: Int,
    ): IntakeResult {
        var result = initializeDevelopment(syncLoanStatus(career), clubBases)
        val clubIds = result.clubs.keys.sortedBy { it.value }
        val pending = clubIds.filter {
            intakeKey(it, seasonYear) !in result.development.processedAcademyIntakes
        }
        if (pending.isEmpty()) {
            return IntakeResult(career = career, alreadyProcessed = true)
        }

        val rng = DeterministicRng.fromSnapshot(result.rng)
        val stream = rng.stream("academy")
        var players = result.players
        var generatedPlayers = result.generatedPlayers
        var youth = result.development.academy.youth
        var intakes = result.development.academy.intakes
        var processed = result.development.processedAcademyIntakes
        var devClubs = result.development.clubs
        var sequence = result.development.academy.nextGeneratedSequence
        val generatedIds = mutableListOf<PlayerId>()
        val generatedAges = mutableMapOf<PlayerId, Int>()

        for (clubId in pending) {
            val development = devClubs.getValue(clubId)
            val reputation = clubBases[clubId]?.reputation ?: 50
            val countryCode = clubBases[clubId]
                ?.let { leagueBases[it.leagueId]?.countryCode }
                ?: "ENG"
            val size = intakeSize(
                career = result.copy(players = players),
                youth = youth,
                clubId = clubId,
                development = development,
            )
            val clubGenerated = mutableListOf<PlayerId>()
            repeat(size) {
                var playerId = PlayerId(GENERATED_ID_BASE + sequence)
                while (playerId in players || playerId in generatedPlayers) {
                    sequence++
                    playerId = PlayerId(GENERATED_ID_BASE + sequence)
                }
                sequence++
                val generated = YouthFactory.generate(
                    stream = stream,
                    playerId = playerId,
                    clubId = clubId,
                    countryCode = countryCode,
                    reputation = reputation,
                    development = development,
                    seasonYear = seasonYear,
                )
                players = players + (playerId to generated.careerState)
                generatedPlayers = generatedPlayers + (playerId to generated.base)
                youth = youth + (playerId to generated.youthState)
                clubGenerated += playerId
                generatedIds += playerId
                generatedAges[playerId] = generated.age
            }
            intakes = intakes + AcademyIntakeRecord(
                clubId = clubId,
                seasonYear = seasonYear,
                playerIds = clubGenerated,
                generatedCount = clubGenerated.size,
            )
            processed = processed + intakeKey(clubId, seasonYear)
            devClubs = devClubs + (clubId to development.copy(
                lastAcademyIntakeSeasonYear = seasonYear,
            ))
        }

        result = result.copy(
            players = players,
            generatedPlayers = generatedPlayers,
            rng = rng.snapshot(),
            development = result.development.copy(
                clubs = devClubs,
                academy = result.development.academy.copy(
                    youth = youth,
                    // Retenção: fornada antiga sai do estado (a tela lê
                    // a última; a mensagem lê a da temporada corrente).
                    // O registro do jovem fica: é o histórico da base e
                    // alimenta as métricas de promovidos/dispensados.
                    intakes = intakes.filter {
                        it.seasonYear >= seasonYear - INTAKE_RETENTION_SEASONS
                    },
                    nextGeneratedSequence = sequence,
                ),
                // Idempotência só precisa da temporada corrente e da
                // anterior; fornada de ano velho nunca é refeita.
                processedAcademyIntakes = processed.filter { key ->
                    val year = key.substringAfterLast(':').toIntOrNull()
                    year == null || year >= seasonYear - 1
                }.toSet(),
            ),
        )
        return IntakeResult(
            career = result,
            generatedIds = generatedIds,
            generatedAges = generatedAges,
        )
    }

    private fun intakeKey(clubId: ClubId, seasonYear: Int): String =
        "${clubId.value}:$seasonYear"

    /**
     * Tamanho da fornada de um clube: base por nível, necessidade do
     * elenco profissional, espaço do sub-20 e necessidade do mundo.
     */
    internal fun intakeSize(
        career: CareerState,
        youth: Map<PlayerId, YouthPlayerState>,
        clubId: ClubId,
        development: ClubDevelopmentState,
    ): Int {
        val space = MAX_YOUTH_SQUAD - youthSquadCount(youth, clubId)
        if (space <= 0) return 0
        // Base 2–4 (antes 4–8): com os níveis reais do pacote (3–5) a
        // fornada média cai de ≈6,9 para ≈3,3/clube na criação, que é
        // a reposição que as saídas anuais (≈185 aposentadorias + ≈148
        // dispensas da base no harness) sustentam sem inflar o mundo.
        // Academia melhor continua gerando mais e melhor; o que muda é
        // a escala, não a hierarquia.
        var base = when (development.academyLevel) {
            1 -> 2
            2 -> 2
            3 -> 3
            4 -> 3
            else -> 4
        }
        if (development.academyInvestmentWeeklyEur >= 40_000L) base += 1
        val senior = seniorSquadCount(career, clubId)
        if (senior < 20) base += 1
        val factor = worldNeedFactor(career)
        if (factor <= 0.0) return 0
        val sized = floor(base * factor).toInt().coerceAtLeast(1)
        return minOf(space, sized)
    }

    /**
     * Quanto o mundo ainda precisa de fornada: 1,0 com folga, encolhendo
     * até 0 quando os contratados por clube passam do alvo. É o freio
     * que faz a IA repor o mundo sem inflar em carreiras longas.
     */
    internal fun worldNeedFactor(career: CareerState): Double {
        val clubCount = career.clubs.size
        if (clubCount == 0) return 0.0
        val contracted = career.players.values.count { it.clubId != null }
        val perClub = contracted.toDouble() / clubCount
        val ratio = perClub / TARGET_PLAYERS_PER_CLUB
        // Freio começa antes do alvo, já em 0,82: a fornada da criação
        // (≈26,2 contratados/clube, ratio ≈0,82) ainda nasce cheia no
        // limite para montar o pipeline, mas a do rollover (≈27,7/clube,
        // ratio 0,87) já é reposição e entra a 2/3 — com o freio só em
        // 0,85 a população media 1,09× a inicial em 2 temporadas (teto
        // 1,08). No equilíbrio, fator 0,67 gera ≈400 jovens/ano contra
        // ≈330 saídas (mundo cresce devagar até ratio 0,95) e fator 0,34
        // gera ≈205 (mundo encolhe) — a oscilação fica em torno de
        // 30–30,4 contratados/clube.
        return when {
            ratio <= 0.82 -> 1.0
            ratio <= 0.95 -> 0.67
            ratio <= 1.05 -> 0.34
            else -> 0.0
        }
    }

    /** Jovens ocupando vaga do sub-20 do clube (base + emprestados). */
    fun youthSquadCount(career: CareerState, clubId: ClubId): Int =
        youthSquadCount(career.development.academy.youth, clubId)

    private fun youthSquadCount(
        youth: Map<PlayerId, YouthPlayerState>,
        clubId: ClubId,
    ): Int = youth.values.count {
        it.academyClubId == clubId &&
            (it.status == YouthStatus.ACADEMY || it.status == YouthStatus.LOANED)
    }

    /** Elenco profissional do clube: quem está lá com papel de profissional. */
    fun seniorSquadCount(career: CareerState, clubId: ClubId): Int =
        career.players.values.count {
            it.clubId == clubId && it.squadRole != SquadRole.YOUTH
        }

    // ------------------------------------------------------------------
    // Ciclo de vida semanal e anual
    // ------------------------------------------------------------------

    /**
     * Reflete o empréstimo vigente no status do jovem, sem apagar o
     * clube formador: emprestado pelo formador vira LOANED, retorno vira
     * ACADEMY, venda definitiva vira PROMOTED (saiu da base para o
     * profissional, onde estiver) e ficar sem clube vira RELEASED.
     * O empréstimo em si continua sendo criado/encerrado pelo mercado.
     */
    fun syncLoanStatus(career: CareerState): CareerState {
        var youth = career.development.academy.youth
        var changed = false
        for ((playerId, state) in youth) {
            if (state.status != YouthStatus.ACADEMY &&
                state.status != YouthStatus.LOANED
            ) {
                continue
            }
            val player = career.players[playerId] ?: continue
            val loan = player.loan
            val newStatus = when {
                loan != null && loan.parentClubId == state.academyClubId ->
                    YouthStatus.LOANED
                player.clubId == state.academyClubId && loan == null ->
                    YouthStatus.ACADEMY
                player.clubId == null -> YouthStatus.RELEASED
                else -> YouthStatus.PROMOTED
            }
            if (newStatus != state.status) {
                youth = youth + (playerId to state.copy(status = newStatus))
                changed = true
            }
        }
        if (!changed) return career
        return career.copy(
            development = career.development.copy(
                academy = career.development.academy.copy(youth = youth),
            ),
        )
    }

    /**
     * Semana de desenvolvimento dos jovens acompanhados.
     *
     * [minutesByPlayer] são os minutos profissionais jogados NA SEMANA
     * (pelo formador ou emprestado — minuto é minuto); jovem fora do
     * mapa jogou 0. Quem chama garante uma chamada por semana, como o
     * motor de pessoas garante uma por partida.
     *
     * Minutos contra a expectativa (idade e ambição do jovem) movem
     * desenvolvimento, moral e expectativa: jogar bem acima do esperado
     * acelera e sobe a ambição; semana sem minutos estagna o
     * desenvolvimento e cobra moral/expectativa — menos para os mais
     * novos, e nada de cobrança para quem está lesionado. Promovido só
     * acumula minutos/desenvolvimento aqui; a moral dele é do motor de
     * pessoas. Dispensado não é mais acompanhado.
     *
     * Com a gestão inicializada, o delta de desenvolvimento da semana é
     * escalado pelo diretor de base do clube formador
     * (`academyYouthDevelopmentMilli`, com sinal: semana boa rende mais
     * com diretor forte, semana de estagnação cobra menos; vaga aberta
     * inverte). Moral e expectativa não são escaladas — o canal do
     * diretor aqui é desenvolvimento, não vestiário.
     */
    fun processYouthWeek(
        career: CareerState,
        playerAges: Map<PlayerId, Int>,
        minutesByPlayer: Map<PlayerId, Int>,
    ): CareerState {
        var result = syncLoanStatus(career)
        // Mapas mutáveis de trabalho copiados uma vez: `mapa + par`
        // por jovem copiava youth (~1 mil) e players (~5 mil) a cada
        // atualização da semana. Chaves já existem, logo a ordem de
        // inserção final é a mesma; leituras dentro do laço enxergam
        // as atualizações como antes.
        val youth = LinkedHashMap(result.development.academy.youth)
        val players = LinkedHashMap(result.players)
        var changed = false
        // Efeitos do diretor de base por clube formador, uma vez por semana.
        val effectsByAcademyClub = mutableMapOf<ClubId, StaffEngine.StaffEffects?>()
        val tracked = youth.values
            .filter { it.status != YouthStatus.RELEASED }
            .sortedBy { it.playerId.value }
        for (state in tracked) {
            val player = players[state.playerId] ?: continue
            val minutes = (minutesByPlayer[state.playerId] ?: 0).coerceAtLeast(0)
            val age = playerAges[state.playerId] ?: 18
            val academyLevel = result.development.clubs[state.academyClubId]
                ?.academyLevel ?: 3
            val expected = expectedWeeklyMinutes(state.careerExpectation, age)
            var developmentDelta: Int
            var moraleDelta = 0
            var expectationDelta = 0
            when {
                minutes >= 60 -> {
                    developmentDelta = 6 + academyLevel
                    moraleDelta = 2
                    expectationDelta = 1
                }
                minutes >= expected -> {
                    developmentDelta = 4 + academyLevel / 2
                    moraleDelta = 1
                }
                minutes > 0 -> {
                    developmentDelta = 1
                    if (minutes * 2 < expected) moraleDelta = -1
                }
                player.injury != null -> {
                    developmentDelta = -1
                }
                else -> {
                    developmentDelta = -2
                    // Cobrança graduada: só jovem com expectativa
                    // profissional relevante (adulto e esperado ≥20
                    // min/semana) perde moral sem jogar; cobrar
                    // -2/semana de todo jovem sem minutos saturava a
                    // moral da base em zero (réplica de moral/forma).
                    moraleDelta = if (age >= 18 && expected >= 20) -1 else 0
                    expectationDelta = -1
                }
            }
            val staffEffects = effectsByAcademyClub.getOrPut(state.academyClubId) {
                staffEffectsOrNull(result, state.academyClubId)
            }
            val adjustedDevelopmentDelta = if (staffEffects == null) {
                developmentDelta
            } else {
                StaffEngine.adjustedDevelopmentMilli(
                    developmentDelta, staffEffects.academyYouthDevelopmentMilli,
                )
            }
            val newState = state.copy(
                professionalMinutes = state.professionalMinutes + minutes,
                developmentScoreMilli = (
                    state.developmentScoreMilli + adjustedDevelopmentDelta
                    ).coerceIn(0, 1000),
                careerExpectation = (state.careerExpectation + expectationDelta)
                    .coerceIn(5, 95),
            )
            if (newState != state) {
                youth[state.playerId] = newState
                changed = true
            }
            if (moraleDelta != 0 && state.status != YouthStatus.PROMOTED) {
                val newMorale = (player.morale + moraleDelta).coerceIn(0, 100)
                if (newMorale != player.morale) {
                    players[state.playerId] = player.copy(morale = newMorale)
                    changed = true
                }
            }
        }
        if (!changed) return result
        result = result.copy(
            players = players,
            development = result.development.copy(
                academy = result.development.academy.copy(youth = youth),
            ),
        )
        return result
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

    /**
     * Potencial realizado na passagem ao profissional, com a gestão
     * inicializada: o hiato potencial−overall é entregue na fração
     * `academyPotentialRealizationMilli` do diretor de base do clube
     * formador. Diretor forte (qualidade 90: ~1,15x) entrega o hiato e
     * um pouco mais de teto; vaga aberta (~0,88x) deixa parte do
     * potencial pelo caminho. Aplicado uma vez só — promoção ou
     * graduação aos 21, o que vier primeiro, porque depois disso o jovem
     * não volta ao sub-20. Sem gestão, ou sem hiato positivo, o
     * potencial não se move. A faixa estimada do jovem não é reescrita:
     * estimativa continua estimativa, quem anda é a verdade interna que
     * treino e scout consomem.
     */
    private fun realizedPotential(
        career: CareerState,
        academyClubId: ClubId,
        currentOverall: Int,
        currentPotential: Int,
    ): Int {
        val effects = staffEffectsOrNull(career, academyClubId) ?: return currentPotential
        val gap = currentPotential - currentOverall
        if (gap <= 0) return currentPotential
        val realizedGap = (gap * effects.academyPotentialRealizationMilli + 500) / 1000
        return (currentOverall + realizedGap).coerceIn(currentOverall, 99)
    }

    /** Minutos semanais que o jovem espera, por ambição e idade. */
    internal fun expectedWeeklyMinutes(careerExpectation: Int, age: Int): Int {
        val base = 10 + careerExpectation / 3
        val ageFactor = when {
            age <= 15 -> 0.25
            age == 16 -> 0.5
            age == 17 -> 0.75
            else -> 1.0
        }
        return floor(base * ageFactor).toInt().coerceAtLeast(1)
    }

    /**
     * Rollover anual da base: quem fez [AGE_OUT_AGE] e continua no
     * sub-20 sai dele — graduado como profissional se já jogou
     * [GRADUATION_MINUTES] minutos ou já tem papel de elenco
     * profissional, dispensado (agente livre) caso contrário. Jovem
     * emprestado aos 21 gradua sem ser dispensado no meio do
     * empréstimo; o clube dono decide o futuro dele como profissional.
     * Idade desconhecida (fora de [playerAges]) não é julgada.
     */
    fun processSeasonRollover(
        career: CareerState,
        playerAges: Map<PlayerId, Int>,
        epochDay: Long,
    ): RolloverResult {
        var result = syncLoanStatus(career)
        var youth = result.development.academy.youth
        var players = result.players
        var intakes = result.development.academy.intakes
        val promoted = mutableListOf<PlayerId>()
        val released = mutableListOf<PlayerId>()
        val candidates = youth.values
            .filter {
                it.status == YouthStatus.ACADEMY || it.status == YouthStatus.LOANED
            }
            .sortedBy { it.playerId.value }
        for (state in candidates) {
            val age = playerAges[state.playerId] ?: continue
            if (age < AGE_OUT_AGE) continue
            val player = players[state.playerId] ?: continue
            val graduates = state.status == YouthStatus.LOANED ||
                state.professionalMinutes >= GRADUATION_MINUTES ||
                (player.squadRole != SquadRole.YOUTH &&
                    player.squadRole != SquadRole.BACKUP)
            if (graduates) {
                youth = youth + (state.playerId to state.copy(
                    status = YouthStatus.PROMOTED,
                    promotedEpochDay = if (state.promotedEpochDay >= 0L) {
                        state.promotedEpochDay
                    } else {
                        epochDay
                    },
                ))
                // Graduação realiza o potencial pela fração do diretor
                // de base (uma vez; ver realizedPotential).
                players = players + (state.playerId to player.copy(
                    squadRole = if (player.squadRole == SquadRole.YOUTH) {
                        SquadRole.BACKUP
                    } else {
                        player.squadRole
                    },
                    currentPotential = realizedPotential(
                        result, state.academyClubId,
                        player.currentOverall, player.currentPotential,
                    ),
                ))
                intakes = bumpIntakeCount(intakes, state, promotedDelta = 1)
                promoted += state.playerId
            } else {
                youth = youth + (state.playerId to state.copy(
                    status = YouthStatus.RELEASED,
                ))
                players = players + (state.playerId to player.copy(
                    clubId = null,
                    contract = null,
                    loan = null,
                    transferListed = false,
                    loanListed = false,
                    morale = (player.morale - 5).coerceIn(0, 100),
                ))
                intakes = bumpIntakeCount(intakes, state, releasedDelta = 1)
                released += state.playerId
            }
        }
        if (promoted.isEmpty() && released.isEmpty()) {
            return RolloverResult(career = result)
        }
        result = result.copy(
            players = players,
            development = result.development.copy(
                academy = result.development.academy.copy(
                    youth = youth,
                    intakes = intakes,
                ),
            ),
        )
        return RolloverResult(career = result, promotedIds = promoted, releasedIds = released)
    }

    // ------------------------------------------------------------------
    // Comandos validados: promoção e dispensa
    // ------------------------------------------------------------------

    /**
     * Promove o jovem ao elenco profissional do clube formador.
     *
     * Inválido (sem mutar nada) se: jovem não acompanhado, já promovido/
     * dispensado, emprestado (precisa voltar antes), fora do clube
     * formador, ou elenco profissional cheio ([MAX_SENIOR_SQUAD]).
     * Promover ajusta o contrato para o piso profissional e garante
     * vínculo até pelo menos `seasonYear + 2`, sem encurtar contrato
     * vigente nem baixar salário.
     */
    fun promote(career: CareerState, playerId: PlayerId, epochDay: Long): AcademyResult {
        val state = career.development.academy.youth[playerId]
            ?: return AcademyResult.Failure("Jogador não é jovem acompanhado pela base.")
        when (state.status) {
            YouthStatus.PROMOTED ->
                return AcademyResult.Failure("Jovem já foi promovido ao profissional.")
            YouthStatus.RELEASED ->
                return AcademyResult.Failure("Jovem já foi dispensado da base.")
            YouthStatus.LOANED ->
                return AcademyResult.Failure(
                    "Jovem emprestado precisa retornar antes da promoção.",
                )
            YouthStatus.ACADEMY -> Unit
        }
        val player = career.players[playerId]
            ?: return AcademyResult.Failure("Jovem sem estado de carreira.")
        if (player.clubId != state.academyClubId || player.loan != null) {
            return AcademyResult.Failure("Jovem não está no clube formador.")
        }
        if (player.squadRole == SquadRole.YOUTH &&
            seniorSquadCount(career, state.academyClubId) >= MAX_SENIOR_SQUAD
        ) {
            return AcademyResult.Failure(
                "Elenco profissional cheio ($MAX_SENIOR_SQUAD jogadores).",
            )
        }
        val wageFloor = 800L + (player.currentOverall - 45).coerceAtLeast(0) * 50L
        val contract = ContractState(
            untilSeasonYear = maxOf(
                player.contract?.untilSeasonYear ?: 0,
                career.seasonYear + 2,
            ),
            weeklyWageEur = maxOf(player.contract?.weeklyWageEur ?: 0L, wageFloor),
            releaseClauseEur = player.contract?.releaseClauseEur,
            sellOnPercent = player.contract?.sellOnPercent ?: 0,
            sellOnClubId = player.contract?.sellOnClubId,
        )
        val updatedPlayer = player.copy(
            contract = contract,
            squadRole = if (player.squadRole == SquadRole.YOUTH) {
                SquadRole.BACKUP
            } else {
                player.squadRole
            },
            // Promoção realiza o potencial pela fração do diretor de
            // base (uma vez; ver realizedPotential).
            currentPotential = realizedPotential(
                career, state.academyClubId,
                player.currentOverall, player.currentPotential,
            ),
            morale = (player.morale + 3).coerceIn(0, 100),
        )
        val updatedYouth = career.development.academy.youth + (playerId to state.copy(
            status = YouthStatus.PROMOTED,
            promotedEpochDay = epochDay,
        ))
        val updatedIntakes = bumpIntakeCount(
            career.development.academy.intakes, state, promotedDelta = 1,
        )
        return AcademyResult.Success(
            career.copy(
                players = career.players + (playerId to updatedPlayer),
                development = career.development.copy(
                    academy = career.development.academy.copy(
                        youth = updatedYouth,
                        intakes = updatedIntakes,
                    ),
                ),
            ),
        )
    }

    /**
     * Dispensa o jovem da base: vira agente livre, sem contrato.
     *
     * Inválido (sem mutar nada) se: jovem não acompanhado, já
     * dispensado, já promovido (profissional sai pelo mercado/fim de
     * contrato, não pela base) ou emprestado (precisa retornar antes).
     */
    fun release(career: CareerState, playerId: PlayerId): AcademyResult {
        val state = career.development.academy.youth[playerId]
            ?: return AcademyResult.Failure("Jogador não é jovem acompanhado pela base.")
        when (state.status) {
            YouthStatus.RELEASED ->
                return AcademyResult.Failure("Jovem já foi dispensado da base.")
            YouthStatus.PROMOTED ->
                return AcademyResult.Failure(
                    "Profissional promovido não é dispensado pela base.",
                )
            YouthStatus.LOANED ->
                return AcademyResult.Failure(
                    "Jovem emprestado precisa retornar antes da dispensa.",
                )
            YouthStatus.ACADEMY -> Unit
        }
        val player = career.players[playerId]
            ?: return AcademyResult.Failure("Jovem sem estado de carreira.")
        val updatedPlayer = player.copy(
            clubId = null,
            contract = null,
            loan = null,
            transferListed = false,
            loanListed = false,
            morale = (player.morale - 5).coerceIn(0, 100),
        )
        val updatedYouth = career.development.academy.youth + (playerId to state.copy(
            status = YouthStatus.RELEASED,
        ))
        val updatedIntakes = bumpIntakeCount(
            career.development.academy.intakes, state, releasedDelta = 1,
        )
        return AcademyResult.Success(
            career.copy(
                players = career.players + (playerId to updatedPlayer),
                development = career.development.copy(
                    academy = career.development.academy.copy(
                        youth = updatedYouth,
                        intakes = updatedIntakes,
                    ),
                ),
            ),
        )
    }

    private fun bumpIntakeCount(
        intakes: List<AcademyIntakeRecord>,
        state: YouthPlayerState,
        promotedDelta: Int = 0,
        releasedDelta: Int = 0,
    ): List<AcademyIntakeRecord> = intakes.map { record ->
        if (record.clubId == state.academyClubId &&
            record.seasonYear == state.intakeSeasonYear
        ) {
            record.copy(
                promotedCount = record.promotedCount + promotedDelta,
                releasedCount = record.releasedCount + releasedDelta,
            )
        } else {
            record
        }
    }

    // ------------------------------------------------------------------
    // Custo semanal no ledger único
    // ------------------------------------------------------------------

    /**
     * Custo semanal total da base de um clube: investimento escolhido
     * mais manutenção das instalações (nível² × €400) e comissão de base
     * (qualidade × €15). Mesmo com investimento zerado a estrutura custa.
     *
     * Esta leitura é a legada, sem gestão: com a comissão técnica
     * inicializada, quem cobra usa
     * [weeklyAcademyCostEur] com `includeYouthCoachWage = false`, porque
     * o salário do diretor de base já entra na folha única de staff —
     * cobrar os dois seria dupla cobrança do mesmo profissional.
     */
    fun weeklyAcademyCostEur(development: ClubDevelopmentState): Long =
        weeklyAcademyCostEur(development, includeYouthCoachWage = true)

    /**
     * Custo semanal da base com ou sem o componente da comissão de base
     * (`youthCoachQuality * 15`). Sem o componente sobram investimento e
     * estrutura — o que a academia custa além das pessoas.
     */
    fun weeklyAcademyCostEur(
        development: ClubDevelopmentState,
        includeYouthCoachWage: Boolean,
    ): Long =
        development.academyInvestmentWeeklyEur +
            development.academyLevel.toLong() * development.academyLevel * 400L +
            if (includeYouthCoachWage) development.youthCoachQuality * 15L else 0L

    /**
     * Cobra o custo semanal da base de todos os clubes no ledger
     * financeiro único, via [FinanceEngine.post] com chave idempotente
     * por semana ("academy-costs:clubId:segunda-feira"): chamar de novo
     * na mesma semana, em qualquer dia, não cobra duas vezes. Clube sem
     * desenvolvimento configurado é inicializado pela reputação antes.
     *
     * Com a gestão inicializada, o componente da comissão de base sai
     * daqui (salário do diretor na folha única de staff do coordenador);
     * investimento e estrutura continuam cobrados aqui, uma vez.
     */
    fun processWeeklyAcademyCosts(
        career: CareerState,
        clubBases: Map<ClubId, ClubBase>,
        date: GameDate,
    ): CareerState {
        var result = initializeDevelopment(career, clubBases)
        val monday = date.plusDays(-((date.dayOfWeek + 6) % 7))
        val includeYouthCoachWage = !result.management.isInitialized
        for (clubId in result.clubs.keys.sortedBy { it.value }) {
            val development = result.development.clubs[clubId] ?: continue
            val cost = weeklyAcademyCostEur(development, includeYouthCoachWage)
            if (cost <= 0L) continue
            result = FinanceEngine.post(
                result,
                "academy-costs:${clubId.value}:$monday",
                date,
                clubId,
                FinanceEntryType.ACADEMY_COSTS,
                -cost,
                detail = "Base: investimento e estrutura (nível ${development.academyLevel})",
            )
        }
        return result
    }
}
