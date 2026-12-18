package com.kaiser.promanager.core.season

import com.kaiser.promanager.core.academy.AcademyEngine
import com.kaiser.promanager.core.competition.CalendarPlanner
import com.kaiser.promanager.core.competition.CompetitionDefinition
import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.FixtureGenerator
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.competition.KnockoutFormat
import com.kaiser.promanager.core.competition.KnockoutLegs
import com.kaiser.promanager.core.competition.MatchResult
import com.kaiser.promanager.core.competition.SchedulePattern
import com.kaiser.promanager.core.competition.StandingRow
import com.kaiser.promanager.core.competition.Standings
import com.kaiser.promanager.core.competition.TiedTieResolution
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.finance.PrizePolicies
import com.kaiser.promanager.core.management.ManagementContext
import com.kaiser.promanager.core.management.ManagementEngine
import com.kaiser.promanager.core.market.MarketEngine
import com.kaiser.promanager.core.market.PlayerValuation
import com.kaiser.promanager.core.match.AggregateScoreBeforeMatch
import com.kaiser.promanager.core.match.MatchResultDetail
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubFinanceState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.SeasonStats
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.people.PeopleEngine
import com.kaiser.promanager.core.retirement.RetirementEngine
import com.kaiser.promanager.core.rng.DeterministicRng
import com.kaiser.promanager.core.rng.RngStream
import com.kaiser.promanager.core.scouting.ScoutingEngine
import com.kaiser.promanager.core.tactics.MatchLineupResult
import com.kaiser.promanager.core.tactics.TacticsEngine
import com.kaiser.promanager.core.training.TrainingEngine

/**
 * Quem produz o resultado de um jogo agendado. Na entrega completa é o
 * motor de partida; no harness de temporadas é um provedor provisório
 * claramente marcado. A progressão não sabe (nem precisa saber) como o
 * placar nasceu — só cobra o contrato: mata-mata empatado resolvido nos
 * pênaltis exige [MatchOutcome.penaltyWinnerClubId]. Empate é do
 * AGREGADO do confronto: na volta de ida/volta, [detailedResult] recebe
 * o agregado da ida e volta decisiva que empata o agregado também
 * precisa de vencedor nos pênaltis.
 */
fun interface MatchResultProvider {
    fun result(match: ScheduledMatch, rng: RngStream): MatchOutcome

    /**
     * Resultado com detalhe por jogador, quando o provedor o produz.
     * O padrão embrulha [result] sem detalhe; o motor de partida
     * sobrescreve e a progressão aplica as consequências nas pessoas.
     * [career] é a carreira no momento do jogo (elenco/lesão/suspensão
     * correntes) para provedores que montam os times do estado vivo.
     * Só a carreira, não o mundo inteiro: materializar snapshot do
     * mundo a cada partida custava cópia/validação de idades e ledger
     * milhares de vezes por temporada, e nenhum provedor lê além da
     * carreira. Provedor não deve reter nem mutar a referência.
     */
    fun detailedResult(
        match: ScheduledMatch,
        career: CareerState?,
        rng: RngStream,
        aggregateBefore: AggregateScoreBeforeMatch = AggregateScoreBeforeMatch.NONE,
    ): ProvidedMatchResult = ProvidedMatchResult(outcome = result(match, rng))
}

/** Resultado de um jogo: placar/estatísticas + detalhe por jogador. */
data class ProvidedMatchResult(
    val outcome: MatchOutcome,
    val detail: MatchResultDetail? = null,
)

/**
 * Opções de sistemas da progressão. A entrega completa liga finanças e
 * mercado com as bases do pacote de dados; harness sintético pode rodar
 * só calendário/partida. Consequências nas pessoas ligam por padrão e só
 * aplicam quando o provedor entrega detalhe de jogadores da carreira.
 */
data class AdvanceOptions(
    val playerBases: Map<PlayerId, PlayerBase> = emptyMap(),
    val clubBases: Map<ClubId, ClubBase> = emptyMap(),
    val leagueBases: Map<LeagueId, LeagueBase> = emptyMap(),
    val peopleEnabled: Boolean = true,
    val financeEnabled: Boolean = false,
    val marketEnabled: Boolean = false,
    val aiMarketEnabled: Boolean = false,
    /** Treino, base e scout ligados ao preset, nas mesmas regras p/ CPU. */
    val developmentEnabled: Boolean = false,
    /** CPU contrata olheiros e põe missões (exige developmentEnabled). */
    val aiScoutingEnabled: Boolean = false,
    /**
     * Diretoria/presidente, comissão técnica, mensagens e carreira do
     * treinador (ManagementEngine). Desligado = progressão como antes,
     * sem nenhuma chamada de gestão.
     */
    val managementEnabled: Boolean = false,
    /** CPU monta e mantém comissão técnica (exige managementEnabled). */
    val aiStaffEnabled: Boolean = true,
    /**
     * Escalação escolhida alimenta a partida e o auxiliar repara lesão/
     * suspensão de última hora antes do jogo, gravando o reparo. Só age
     * com bases de jogadores presentes (harness sintético sem bases roda
     * como antes).
     */
    val tacticsEnabled: Boolean = true,
    /**
     * Aposentadoria anunciada, saída de agente livre/jovem dispensado e
     * reposição de elenco da CPU nas viradas de temporada. Desligado =
     * ninguém sai do mundo (harness sintético antigo).
     */
    val retirementEnabled: Boolean = false,
)

/**
 * Progressão de temporadas do mundo inteiro, em paralelo.
 *
 * Lições do jogo atual que este desenho corrige por construção:
 * - Ligas que não são do jogador avançam junto: [advanceTo] processa
 *   cronologicamente todos os jogos de todas as competições até a data.
 * - Fim de temporada nunca dispara no fluxo vivo -> aqui ele é parte do
 *   avanço: último jogo da competição processa campeão, prêmio e arquivo
 *   na mesma chamada.
 * - Fim de temporada disparando todo dia -> travas de idempotência
 *   (fase COMPLETED + endProcessed + chave única no ledger). Chamar
 *   [advanceTo] de novo, ou avançar anos, nunca paga prêmio duas vezes.
 *
 * Calendários deslocados convivem: Europa/MLS jul-mai, Brasileirão
 * jan-dez e Estaduais no início do ano. A trava de espelho da primeira
 * temporada sai da regra de agendamento: cada competição é agendada na
 * próxima ocorrência cuja primeira rodada ainda não passou (começar em
 * julho agenda o Brasil para janeiro seguinte; começar em janeiro agenda
 * a Europa para julho seguinte).
 *
 * Rollover anual em 1º de julho: envelhecimento de todos os jogadores,
 * expiração de contratos vencidos e agendamento da temporada europeia/MLS
 * seguinte, exatamente uma vez por ano. Estatísticas de temporada são
 * zeradas no fim da liga principal do clube (não no Estadual).
 */
object SeasonProgression {

    /**
     * Dias de eventos de temporada detalhados no mundo. Evento velho
     * (jogo disputado, prêmio, agendamento) sai do ledger e da memória
     * de idempotência depois disso — são ~3.700 jogos por temporada.
     * Acesso/rebaixamento e temporada concluída ficam para sempre
     * (poucos por ano, são o histórico do mundo), e as travas que
     * importam no longo prazo vivem fora do ledger: anos de rollover,
     * anos de acesso/rebaixamento, resumos de temporada concluída e o
     * resultado gravado em cada jogo. A progressão é monotônica, então
     * chave velha podada nunca é regenerada. 180 dias (antes 400):
     * medido em regime, os eventos do mundo cresciam +0,10 MB por
     * temporada no save, e meia temporada cobre qualquer
     * reprocessamento da temporada corrente.
     */
    const val EVENT_LEDGER_RETENTION_DAYS: Long = 180L

    /**
     * Cria o mundo e agenda a próxima ocorrência de cada competição
     * (8 ligas + 8 Estaduais) a partir de [currentDate].
     */
    fun createWorld(
        career: CareerState,
        currentDate: GameDate,
        leagueMemberships: Map<CompetitionId, List<ClubId>>,
        estadualMemberships: Map<CompetitionId, List<ClubId>>,
        mlsDivisionClubIds: List<List<ClubId>>,
        playerAges: Map<PlayerId, Int>,
        prizePolicies: Map<CompetitionId, CompetitionPrizePolicy> = emptyMap(),
        clubBases: Map<ClubId, ClubBase> = emptyMap(),
        playerBases: Map<PlayerId, PlayerBase> = emptyMap(),
        leagueBases: Map<LeagueId, LeagueBase> = emptyMap(),
        developmentEnabled: Boolean = false,
        managementEnabled: Boolean = false,
    ): SeasonWorldState {
        validateMemberships(career, leagueMemberships, estadualMemberships, mlsDivisionClubIds)
        require(playerAges.keys == career.players.keys) {
            "createWorld: playerAges precisa cobrir exatamente os jogadores da carreira"
        }
        require(prizePolicies.keys.all { CompetitionDefinitions.byId(it) != null }) {
            "createWorld: política de prêmio para competição desconhecida"
        }

        var initialCareer = initializeFinances(
            career, leagueMemberships, clubBases, playerBases,
        )
        // Escalação inicial do auxiliar para todo clube sem táticas
        // gravadas: a tela de Táticas já abre montada e a CPU joga pelas
        // mesmas regras. Escolha manual existente nunca é sobrescrita.
        if (playerBases.isNotEmpty()) {
            var tactics = initialCareer.tactics
            for (clubId in initialCareer.clubs.keys) {
                if (clubId in tactics) continue
                val built = TacticsEngine.buildAssistantLineup(
                    initialCareer, playerBases, clubId, competitionId = null,
                ) ?: continue
                tactics = tactics + (clubId to built.first)
            }
            initialCareer = initialCareer.copy(tactics = tactics)
        }
        var initialAges = playerAges
        if (developmentEnabled) {
            val initialized = initializeDevelopment(
                initialCareer, currentDate, clubBases, leagueBases,
                playerBases, initialAges,
            )
            initialCareer = initialized.first
            initialAges = initialized.second
        }
        val builder = Builder(
            career = initialCareer,
            currentDate = currentDate,
            leagueMemberships = leagueMemberships,
            nextLeagueMemberships = leagueMemberships,
            estadualMemberships = estadualMemberships,
            mlsDivisionClubIds = mlsDivisionClubIds,
            playerAges = initialAges,
            prizePolicies = prizePolicies.ifEmpty { PrizePolicies.defaults() },
        )
        for (definition in CompetitionDefinitions.ALL) {
            val seasonYear = nextSeasonYear(definition, currentDate)
            builder.scheduleCompetition(definition, seasonYear)
        }
        if (managementEnabled) {
            // Gestão nasce depois do agendamento: diretoria/objetivos
            // leem competições e memberships já coerentes do mundo novo.
            builder.initializeManagement(currentDate, clubBases, playerBases)
        }
        val lastRolloverYear = if (currentDate.month >= 7) {
            currentDate.year
        } else {
            currentDate.year - 1
        }
        return builder.build(annualRolloverYears = setOf(lastRolloverYear))
    }

    /**
     * Avança o mundo até [targetDate], jogando tudo o que estiver agendado
     * no caminho, em ordem cronológica, e processando playoffs, fins de
     * temporada, acesso/rebaixamento, rollovers anuais e agendamentos das
     * temporadas seguintes. Idempotente para datas já processadas.
     */
    fun advanceTo(
        world: SeasonWorldState,
        targetDate: GameDate,
        provider: MatchResultProvider,
        options: AdvanceOptions = AdvanceOptions(),
    ): SeasonAdvanceResult {
        require(targetDate >= world.currentDate) {
            "advanceTo: data alvo $targetDate antes da data atual ${world.currentDate}"
        }
        val builder = Builder.fromWorld(world, options)
        builder.advanceTo(targetDate, provider)
        val eventsAdded = builder.addedEventsSnapshot()
        val newWorld = builder.build()
        return SeasonAdvanceResult(
            world = newWorld,
            eventsAdded = eventsAdded,
        )
    }

    /** Classificação da fase de pontos corridos a partir dos resultados. */
    fun standingsOf(state: CompetitionSeasonState): List<StandingRow> {
        val definition = requireNotNull(CompetitionDefinitions.byId(state.competitionId)) {
            "standingsOf: competição desconhecida ${state.competitionId.value}"
        }
        val results = state.leagueMatches.mapNotNull { match ->
            match.outcome?.let { outcome ->
                MatchResult(
                    homeClubId = match.homeClubId,
                    awayClubId = match.awayClubId,
                    homeGoals = outcome.homeGoals,
                    awayGoals = outcome.awayGoals,
                    homeYellowCards = outcome.homeYellowCards,
                    homeRedCards = outcome.homeRedCards,
                    awayYellowCards = outcome.awayYellowCards,
                    awayRedCards = outcome.awayRedCards,
                )
            }
        }
        return Standings.compute(state.clubIds, results, definition.leagueFormat)
    }

    /** Classificação de cada divisão (MLS), só com jogos intradivisão. */
    fun divisionStandingsOf(state: CompetitionSeasonState): List<List<StandingRow>> {
        val definition = requireNotNull(CompetitionDefinitions.byId(state.competitionId)) {
            "divisionStandingsOf: competição desconhecida ${state.competitionId.value}"
        }
        return state.divisionClubIds.map { divisionClubs ->
            val divisionSet = divisionClubs.toSet()
            val results = state.leagueMatches.mapNotNull { match ->
                if (match.homeClubId !in divisionSet || match.awayClubId !in divisionSet) {
                    null
                } else {
                    match.outcome?.let { outcome ->
                        MatchResult(
                            homeClubId = match.homeClubId,
                            awayClubId = match.awayClubId,
                            homeGoals = outcome.homeGoals,
                            awayGoals = outcome.awayGoals,
                            homeYellowCards = outcome.homeYellowCards,
                            homeRedCards = outcome.homeRedCards,
                            awayYellowCards = outcome.awayYellowCards,
                            awayRedCards = outcome.awayRedCards,
                        )
                    }
                }
            }
            Standings.compute(divisionClubs, results, definition.leagueFormat)
        }
    }

    /**
     * Bases efetivas do mundo vivo: database + jogadores gerados pela
     * base, com idade/overall/potencial/clube/atributos correntes. É a
     * leitura que pessoas, mercado, treino e scout compartilham — jovem
     * gerado e evolução de atributo existem para todos os sistemas.
     */
    internal fun effectivePlayerBases(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        playerAges: Map<PlayerId, Int>,
    ): Map<PlayerId, PlayerBase> =
        // Só quem está vivo na carreira: jogador que saiu do mundo
        // (aposentadoria/saída) some de mercado, olheiros e partida,
        // mesmo a base dele continuando no pacote de dados. Passada
        // única sem mapa intermediário de fusão/filtro, e base sem
        // nenhum campo corrente divergente é reutilizada como está
        // (igualdade de valor idêntica, sem cópia por jogador).
        buildMap {
            fun putEffective(playerId: PlayerId, base: PlayerBase) {
                val state = career.players[playerId] ?: return
                val age = playerAges[playerId] ?: base.age
                val attributes = state.currentAttributes ?: base.attributes
                put(
                    playerId,
                    if (age == base.age && state.clubId == base.clubId &&
                        state.currentOverall == base.overall &&
                        state.currentPotential == base.potential &&
                        attributes === base.attributes
                    ) {
                        base
                    } else {
                        base.copy(
                            age = age,
                            clubId = state.clubId,
                            overall = state.currentOverall,
                            potential = state.currentPotential,
                            attributes = attributes,
                        )
                    },
                )
            }
            for ((playerId, base) in playerBases) putEffective(playerId, base)
            // Gerado sobrescreve a base do pacote, como na fusão anterior.
            for ((playerId, base) in career.generatedPlayers) {
                if (playerId in career.players) {
                    putEffective(playerId, base)
                } else {
                    remove(playerId)
                }
            }
        }

    /**
     * Liga base/treino/scout num mundo que ainda não os tem: estrutura
     * por reputação, jovens reais registrados e fornada da temporada
     * corrente (idempotente). Devolve carreira + idades (gerados entram).
     */
    private fun initializeDevelopment(
        career: CareerState,
        date: GameDate,
        clubBases: Map<ClubId, ClubBase>,
        leagueBases: Map<LeagueId, LeagueBase>,
        playerBases: Map<PlayerId, PlayerBase>,
        playerAges: Map<PlayerId, Int>,
    ): Pair<CareerState, Map<PlayerId, Int>> {
        if (clubBases.isEmpty()) return career to playerAges
        val seasonYear = if (date.month >= 7) date.year + 1 else date.year
        var result = AcademyEngine.initializeDevelopment(career, clubBases)
        result = AcademyEngine.registerRealYouth(
            result,
            effectivePlayerBases(result, playerBases, playerAges),
            playerAges,
            seasonYear,
        )
        var ages = playerAges
        val intakePending = result.clubs.keys.any { clubId ->
            "${clubId.value}:$seasonYear" !in
                result.development.processedAcademyIntakes
        }
        if (intakePending) {
            val intake = AcademyEngine.runAnnualIntake(
                result, clubBases, leagueBases, seasonYear,
            )
            result = intake.career
            ages = ages + intake.generatedAges
        }
        if (result.development.currentWeekStartEpochDay < 0L) {
            result = result.copy(
                development = result.development.copy(
                    currentWeekStartEpochDay = TrainingEngine.mondayOf(date.epochDay),
                ),
            )
        }
        return result to ages
    }

    /**
     * Orçamentos/receitas iniciais derivados de liga e reputação quando o
     * clube ainda não tem finanças configuradas. Clube já configurado
     * (save, editor, teste) nunca é sobrescrito. Sem base de clubes, o
     * estado vem como está e as finanças ligam quando houver dado.
     */
    private fun initializeFinances(
        career: CareerState,
        leagueMemberships: Map<CompetitionId, List<ClubId>>,
        clubBases: Map<ClubId, ClubBase>,
        playerBases: Map<PlayerId, PlayerBase>,
    ): CareerState {
        if (clubBases.isEmpty()) return career
        val leagueOf = HashMap<ClubId, CompetitionId>()
        for ((competitionId, clubs) in leagueMemberships) {
            for (clubId in clubs) leagueOf[clubId] = competitionId
        }
        val wageBill = HashMap<ClubId, Long>()
        for (player in career.players.values) {
            val clubId = player.clubId ?: continue
            val wage = player.contract?.weeklyWageEur
                ?: playerBases[player.playerId]?.weeklyWageEur
                ?: 0L
            val share = player.loan?.wageSharePercent ?: 100
            wageBill[clubId] = (wageBill[clubId] ?: 0L) + wage * share / 100L
            val parent = player.loan?.parentClubId
            if (parent != null) {
                wageBill[parent] = (wageBill[parent] ?: 0L) + wage * (100 - share) / 100L
            }
        }
        val clubs = career.clubs.mapValues { (clubId, clubState) ->
            val finance = clubState.finance
            val configured = finance.transferBudgetEur > 0L ||
                finance.wageBudgetWeeklyEur > 0L ||
                finance.sponsorWeeklyIncomeEur > 0L
            val base = clubBases[clubId]
            if (configured || base == null) {
                clubState
            } else {
                val leagueScale = when (leagueOf[clubId]) {
                    CompetitionDefinitions.PREMIER_LEAGUE.id -> 100L
                    CompetitionDefinitions.LA_LIGA.id -> 62L
                    CompetitionDefinitions.BUNDESLIGA.id -> 55L
                    CompetitionDefinitions.SERIE_A.id -> 48L
                    CompetitionDefinitions.LIGUE_1.id -> 38L
                    CompetitionDefinitions.CHAMPIONSHIP.id -> 22L
                    CompetitionDefinitions.BRASILEIRAO.id -> 18L
                    CompetitionDefinitions.MLS.id -> 16L
                    else -> 6L
                }
                val reputationFactor = 40L + base.reputation.toLong()
                val weeklyRevenue = leagueScale * reputationFactor * 1_000L
                val bill = wageBill[clubId] ?: 0L
                clubState.copy(
                    finance = ClubFinanceState(
                        // Pote de transferência ~16 semanas de receita;
                        // teto de folha 65% da receita (nunca abaixo da
                        // folha atual +15%, para a carreira não nascer
                        // furando a própria margem).
                        transferBudgetEur = maxOf(
                            clubState.balanceEur.coerceAtLeast(0L) / 2L,
                            weeklyRevenue * 16L,
                        ),
                        wageBudgetWeeklyEur = maxOf(
                            bill * 115L / 100L,
                            weeklyRevenue * 65L / 100L,
                        ),
                        sponsorWeeklyIncomeEur = weeklyRevenue * 40L / 100L,
                        ticketPriceEur = 12L + leagueScale / 4L,
                        operatingCostWeeklyEur = weeklyRevenue * 30L / 100L,
                    ),
                )
            }
        }
        return career.copy(clubs = clubs)
    }

    // ------------------------------------------------------------ validação

    private fun validateMemberships(
        career: CareerState,
        leagueMemberships: Map<CompetitionId, List<ClubId>>,
        estadualMemberships: Map<CompetitionId, List<ClubId>>,
        mlsDivisionClubIds: List<List<ClubId>>,
    ) {
        require(leagueMemberships.keys == CompetitionDefinitions.LEAGUES.map { it.id }.toSet()) {
            "createWorld: leagueMemberships precisa das 8 ligas"
        }
        require(estadualMemberships.keys == CompetitionDefinitions.ESTADUAIS.map { it.id }.toSet()) {
            "createWorld: estadualMemberships precisa dos 8 Estaduais"
        }
        val leagueClubs = mutableListOf<ClubId>()
        for (definition in CompetitionDefinitions.LEAGUES) {
            val clubs = leagueMemberships.getValue(definition.id)
            require(clubs.size == definition.expectedClubCount) {
                "createWorld: ${definition.name} espera ${definition.expectedClubCount} clubes, veio ${clubs.size}"
            }
            require(clubs.size == clubs.distinct().size) {
                "createWorld: ${definition.name} com clubes duplicados"
            }
            leagueClubs += clubs
        }
        require(leagueClubs.size == leagueClubs.distinct().size) {
            "createWorld: clube em mais de uma liga"
        }
        for (definition in CompetitionDefinitions.ESTADUAIS) {
            val clubs = estadualMemberships.getValue(definition.id)
            require(clubs.size == definition.expectedClubCount) {
                "createWorld: ${definition.name} espera ${definition.expectedClubCount} clubes, veio ${clubs.size}"
            }
            require(clubs.size == clubs.distinct().size) {
                "createWorld: ${definition.name} com clubes duplicados"
            }
        }
        require(mlsDivisionClubIds.size == 5 && mlsDivisionClubIds.all { it.size == 6 }) {
            "createWorld: MLS precisa de 5 divisões de 6 clubes"
        }
        require(
            mlsDivisionClubIds.flatten().toSet() ==
                leagueMemberships.getValue(CompetitionDefinitions.MLS.id).toSet(),
        ) { "createWorld: divisões da MLS não fecham os clubes da liga" }
        val allClubs = leagueClubs + estadualMemberships.values.flatten()
        for (clubId in allClubs) {
            require(clubId in career.clubs) {
                "createWorld: clube ${clubId.value} fora do estado da carreira"
            }
        }
    }

    private fun roundCount(definition: CompetitionDefinition): Int =
        when (definition.leagueFormat.schedule) {
            SchedulePattern.SingleRoundRobin -> definition.expectedClubCount - 1
            SchedulePattern.DoubleRoundRobin -> 2 * (definition.expectedClubCount - 1)
            is SchedulePattern.DivisionWeighted -> CalendarPlanner.MLS_REGULAR_ROUNDS
        }

    /** Próxima temporada cuja primeira rodada ainda não passou. */
    private fun nextSeasonYear(definition: CompetitionDefinition, currentDate: GameDate): Int {
        var candidate = when (definition.calendarWindow) {
            com.kaiser.promanager.core.competition.CalendarWindow.AUGUST_TO_MAY,
            com.kaiser.promanager.core.competition.CalendarWindow.JULY_TO_MAY_WINTER_BREAK,
            -> if (currentDate.month >= 7) currentDate.year + 1 else currentDate.year

            com.kaiser.promanager.core.competition.CalendarWindow.JANUARY_TO_DECEMBER,
            com.kaiser.promanager.core.competition.CalendarWindow.EARLY_YEAR,
            -> currentDate.year
        }
        while (true) {
            val firstMatch = CalendarPlanner
                .leagueRoundDates(definition, candidate, roundCount(definition))
                .first()
            if (firstMatch >= currentDate) return candidate
            candidate++
        }
    }

    // ------------------------------------------------------------ builder

    private class Builder(
        career: CareerState,
        var currentDate: GameDate,
        leagueMemberships: Map<CompetitionId, List<ClubId>>,
        nextLeagueMemberships: Map<CompetitionId, List<ClubId>>,
        private val estadualMemberships: Map<CompetitionId, List<ClubId>>,
        private val mlsDivisionClubIds: List<List<ClubId>>,
        playerAges: Map<PlayerId, Int>,
        private val prizePolicies: Map<CompetitionId, CompetitionPrizePolicy>,
        private val options: AdvanceOptions = AdvanceOptions(),
    ) {
        private var careerState = career
        private var rng: DeterministicRng = DeterministicRng.fromSnapshot(career.rng)
        private var cachedBases: Map<PlayerId, PlayerBase>? = null
        private var cachedBasesEpochDay: Long = Long.MIN_VALUE
        private val competitions = LinkedHashMap<CompetitionId, CompetitionSeasonState>()
        private var leagueMembershipsState = leagueMemberships
        private var nextLeagueMembershipsState = nextLeagueMemberships
        private val playerAgesState = playerAges.toMutableMap()
        private val completedSeasons = mutableListOf<CompetitionSeasonSummary>()
        private val eventLedger = mutableListOf<SeasonEvent>()
        private val processedEventKeys = mutableSetOf<String>()
        private val addedEvents = mutableListOf<SeasonEvent>()

        /** Eventos registrados neste avanço (antes da poda de retenção). */
        fun addedEventsSnapshot(): List<SeasonEvent> = addedEvents.toList()
        private var annualRolloverYearsState = mutableSetOf<Int>()
        private val movementSeasonYearsState = mutableSetOf<Int>()

        companion object {
            fun fromWorld(world: SeasonWorldState, options: AdvanceOptions): Builder {
                val builder = Builder(
                    career = world.career,
                    currentDate = world.currentDate,
                    leagueMemberships = world.leagueMemberships,
                    nextLeagueMemberships = world.nextLeagueMemberships,
                    estadualMemberships = world.estadualMemberships,
                    mlsDivisionClubIds = world.mlsDivisionClubIds,
                    playerAges = world.playerAges,
                    prizePolicies = world.prizePolicies,
                    options = options,
                )
                builder.competitions.putAll(world.competitions)
                builder.completedSeasons += world.completedSeasons
                builder.eventLedger += world.eventLedger
                builder.processedEventKeys += world.processedEventKeys
                builder.annualRolloverYearsState = world.annualRolloverYears.toMutableSet()
                builder.movementSeasonYearsState += world.movementSeasonYears
                return builder
            }
        }

        fun build(annualRolloverYears: Set<Int>? = null): SeasonWorldState {
            if (annualRolloverYears != null) {
                annualRolloverYearsState = annualRolloverYears.toMutableSet()
            }
            val seasonYear = if (currentDate.month >= 7) {
                currentDate.year + 1
            } else {
                currentDate.year
            }
            val dayIndex = GameDate(seasonYear - 1, 7, 1).daysUntil(currentDate).toInt()
            val career = careerState.copy(
                seasonYear = seasonYear,
                currentDayIndex = dayIndex,
                rng = rng.snapshot(),
            )
            val retained = retainedEvents()
            return SeasonWorldState(
                career = career,
                currentDate = currentDate,
                competitions = competitions.toMap(),
                leagueMemberships = leagueMembershipsState,
                nextLeagueMemberships = nextLeagueMembershipsState,
                estadualMemberships = estadualMemberships,
                mlsDivisionClubIds = mlsDivisionClubIds,
                playerAges = playerAgesState.toMap(),
                prizePolicies = prizePolicies,
                completedSeasons = completedSeasons.toList(),
                eventLedger = retained,
                processedEventKeys = retained.map { it.key }.toSet(),
                annualRolloverYears = annualRolloverYearsState.toSet(),
                movementSeasonYears = movementSeasonYearsState.toSet(),
            )
        }

        private fun recordEvent(event: SeasonEvent): Boolean {
            if (!processedEventKeys.add(event.key)) return false
            eventLedger += event
            addedEvents += event
            return true
        }

        /** Poda de retenção do ledger de eventos (ver constante). */
        private fun retainedEvents(): List<SeasonEvent> {
            val cutoff = currentDate.epochDay - EVENT_LEDGER_RETENTION_DAYS
            return eventLedger.filter { event ->
                event.date.epochDay >= cutoff ||
                    event.type == SeasonEventType.PROMOTION_RELEGATION ||
                    event.type == SeasonEventType.SEASON_COMPLETED
            }
        }

        /**
         * Poda o ledger do builder nas viradas de ano: avanço contínuo
         * de vários anos não acumula evento de partida sem limite na
         * memória. O mundo final é o mesmo — [build] poda pela data
         * final, que só retém menos — e chave podada já era esquecida
         * entre chamadas de avanço pelo mesmo caminho.
         */
        private fun pruneEventLedger() {
            val retained = retainedEvents()
            if (retained.size == eventLedger.size) return
            eventLedger.clear()
            eventLedger += retained
            processedEventKeys.clear()
            processedEventKeys += retained.map { it.key }
        }

        // -------------------------------------------------------- agendamento

        fun scheduleCompetition(definition: CompetitionDefinition, seasonYear: Int) {
            val existing = competitions[definition.id]
            require(existing == null || existing.isCompleted) {
                "scheduleCompetition: ${definition.name} já tem temporada em curso"
            }
            require(
                completedSeasons.none {
                    it.competitionId == definition.id && it.seasonYear == seasonYear
                },
            ) { "scheduleCompetition: ${definition.name} $seasonYear já encerrada" }

            val clubIds: List<ClubId> = when (definition.kind) {
                com.kaiser.promanager.core.competition.CompetitionKind.STATE_CHAMPIONSHIP ->
                    estadualMemberships.getValue(definition.id)

                else -> leagueMembershipsState.getValue(definition.id)
            }
            val matches: List<ScheduledMatch> = if (definition.id == CompetitionDefinitions.MLS.id) {
                FixtureGenerator.divisionWeighted(
                    divisions = mlsDivisionClubIds,
                    seed = careerState.rng.seed,
                    seasonYear = seasonYear,
                ).map { dated ->
                    ScheduledMatch(
                        id = matchId(
                            definition, seasonYear, MatchStage.LEAGUE,
                            dated.fixture.round, dated.fixture.homeClubId, dated.fixture.awayClubId,
                        ),
                        competitionId = definition.id,
                        seasonYear = seasonYear,
                        stage = MatchStage.LEAGUE,
                        round = dated.fixture.round,
                        date = dated.date,
                        homeClubId = dated.fixture.homeClubId,
                        awayClubId = dated.fixture.awayClubId,
                    )
                }
            } else {
                val shuffled = rng.stream("calendar:${definition.id.value}:$seasonYear")
                    .shuffled(clubIds)
                val fixtures = FixtureGenerator.forLeagueFormat(shuffled, definition.leagueFormat)
                val rounds = fixtures.maxOf { it.round }
                val dates = CalendarPlanner.leagueRoundDates(definition, seasonYear, rounds)
                fixtures.map { fixture ->
                    ScheduledMatch(
                        id = matchId(
                            definition, seasonYear, MatchStage.LEAGUE,
                            fixture.round, fixture.homeClubId, fixture.awayClubId,
                        ),
                        competitionId = definition.id,
                        seasonYear = seasonYear,
                        stage = MatchStage.LEAGUE,
                        round = fixture.round,
                        date = dates[fixture.round - 1],
                        homeClubId = fixture.homeClubId,
                        awayClubId = fixture.awayClubId,
                    )
                }
            }
            competitions[definition.id] = CompetitionSeasonState(
                competitionId = definition.id,
                seasonYear = seasonYear,
                clubIds = clubIds,
                divisionClubIds = if (definition.id == CompetitionDefinitions.MLS.id) {
                    mlsDivisionClubIds
                } else {
                    emptyList()
                },
                matches = matches.sortedWith(
                    compareBy<ScheduledMatch> { it.date }
                        .thenBy { it.round }
                        .thenBy { it.id },
                ),
            )
            recordEvent(
                SeasonEvent(
                    key = "schedule:${definition.id.value}:$seasonYear",
                    date = currentDate,
                    type = SeasonEventType.COMPETITION_SCHEDULED,
                    competitionId = definition.id,
                    detail = "${definition.name} $seasonYear agendada com ${matches.size} jogos",
                ),
            )
        }

        private fun matchId(
            definition: CompetitionDefinition,
            seasonYear: Int,
            stage: MatchStage,
            round: Int,
            home: ClubId,
            away: ClubId,
            leg: Int = 1,
        ): String =
            "${definition.id.value}:$seasonYear:${stage.name}:$round:${home.value}-${away.value}:$leg"

        // ------------------------------------------------------------ avanço

        fun advanceTo(targetDate: GameDate, provider: MatchResultProvider) {
            // Dia a dia: recuperação, finanças semanais e mercado são
            // sistemas diários; pular direto para o próximo jogo apagaria
            // o custo do calendário congestionado e o ritmo do mercado.
            while (currentDate < targetDate) {
                val nextDate = currentDate.plusDays(1)
                currentDate = nextDate
                processDate(nextDate, provider)
            }
            currentDate = targetDate
        }

        /** Ano de término da temporada financeira corrente na data. */
        private fun financeSeasonYear(date: GameDate): Int =
            if (date.month >= 7) date.year + 1 else date.year

        private fun effectiveBases(): Map<PlayerId, PlayerBase> {
            val cached = cachedBases
            if (cached != null && cachedBasesEpochDay == currentDate.epochDay) {
                return cached
            }
            val bases = effectivePlayerBases(
                careerState, options.playerBases, playerAgesState,
            )
            cachedBases = bases
            cachedBasesEpochDay = currentDate.epochDay
            return bases
        }

        /** Motores que consomem RNG da carreira devolvem o stream aqui. */
        private fun absorbCareerRng() {
            val careerSnapshot = careerState.rng
            val builderSnapshot = rng.snapshot()
            if (careerSnapshot.seed != builderSnapshot.seed) return
            val merged = builderSnapshot.streams + careerSnapshot.streams
            rng = DeterministicRng.fromSnapshot(
                builderSnapshot.copy(streams = merged),
            )
        }

        private fun syncCareerRng() {
            careerState = careerState.copy(rng = rng.snapshot())
        }

        /**
         * Contexto da gestão com o mundo como está agora. As bases de
         * jogadores vão cruas, sem recalcular as efetivas dos 4.456
         * jogadores a cada chamada (a gestão é chamada todo dia e após
         * cada partida): o motor de gestão só lê nome e, como reserva
         * quando a idade corrente falta, a idade da base — nome é o
         * mesmo na base crua, a idade efetiva sem idade corrente é a
         * da base crua, e jogador gerado cai no fallback de
         * `career.generatedPlayers` dos dois únicos usos. Equivalência
         * coberta por teste. Idades vão por referência de leitura, sem
         * cópia do mapa inteiro por chamada.
         */
        private fun managementContext(date: GameDate): ManagementContext =
            ManagementContext(
                date = date,
                competitions = competitions.toMap(),
                leagueMemberships = leagueMembershipsState,
                estadualMemberships = estadualMemberships,
                clubBases = options.clubBases,
                playerBases = options.playerBases,
                playerAges = playerAgesState,
                aiStaffEnabled = options.aiStaffEnabled,
            )

        /**
         * Chamada de gestão com o RNG em dia nos dois sentidos: a
         * carreira entra com o snapshot do builder e qualquer stream
         * que a gestão avance volta para o builder (nunca regride).
         * Gestão desligada não chama nada — comportamento idêntico.
         */
        private fun applyManagement(
            date: GameDate,
            call: (CareerState, ManagementContext) -> CareerState,
        ) {
            if (!options.managementEnabled) return
            syncCareerRng()
            careerState = call(careerState, managementContext(date))
            absorbCareerRng()
        }

        /**
         * Inicialização da gestão na criação do mundo. As bases vêm dos
         * parâmetros de [createWorld] (o builder de criação roda sem
         * [AdvanceOptions]) e vão cruas, pela mesma equivalência de
         * [managementContext]: gestão só lê nome/idade de reserva, com
         * fallback para os gerados da carreira.
         */
        fun initializeManagement(
            date: GameDate,
            clubBases: Map<ClubId, ClubBase>,
            playerBases: Map<PlayerId, PlayerBase>,
        ) {
            syncCareerRng()
            careerState = ManagementEngine.initialize(
                careerState,
                ManagementContext(
                    date = date,
                    competitions = competitions.toMap(),
                    leagueMemberships = leagueMembershipsState,
                    estadualMemberships = estadualMemberships,
                    clubBases = clubBases,
                    playerBases = playerBases,
                    playerAges = playerAgesState,
                ),
            )
            absorbCareerRng()
        }

        private fun ensureDevelopment(date: GameDate) {
            if (!options.developmentEnabled || options.clubBases.isEmpty()) return
            val needsInit = careerState.development.clubs.isEmpty() ||
                careerState.development.currentWeekStartEpochDay < 0L
            if (needsInit) {
                syncCareerRng()
                val initialized = initializeDevelopment(
                    careerState, date, options.clubBases, options.leagueBases,
                    options.playerBases, playerAgesState,
                )
                careerState = initialized.first
                playerAgesState.putAll(initialized.second)
                absorbCareerRng()
                cachedBases = null
            }
            val monday = TrainingEngine.mondayOf(date.epochDay)
            if (careerState.development.trainingPlans.values
                    .none { it.weekStartEpochDay == monday }
            ) {
                careerState = TrainingEngine.prepareAssistantPlans(
                    careerState, monday, effectiveBases(),
                    weekContexts(monday), playerAgesState,
                )
            }
        }

        /** Jogos por clube na semana e descanso antes dela, p/ o auxiliar. */
        private fun weekContexts(
            weekStartEpochDay: Long,
        ): Map<ClubId, TrainingEngine.ClubWeekContext> {
            val matches = mutableMapOf<ClubId, Int>()
            val lastBefore = mutableMapOf<ClubId, Long>()
            fun account(clubId: ClubId, epoch: Long) {
                if (epoch in weekStartEpochDay..weekStartEpochDay + 6L) {
                    matches[clubId] = (matches[clubId] ?: 0) + 1
                } else if (epoch < weekStartEpochDay) {
                    val previous = lastBefore[clubId]
                    if (previous == null || epoch > previous) {
                        lastBefore[clubId] = epoch
                    }
                }
            }
            for (competition in competitions.values) {
                for (match in competition.matches) {
                    val epoch = match.date.epochDay
                    account(match.homeClubId, epoch)
                    account(match.awayClubId, epoch)
                }
            }
            return careerState.clubs.keys.associateWith { clubId ->
                val rest = lastBefore[clubId]
                    ?.let { (weekStartEpochDay - it).toInt() } ?: 7
                TrainingEngine.ClubWeekContext(
                    matchesScheduled = (matches[clubId] ?: 0).coerceIn(0, 4),
                    restDaysBeforeWeek = rest.coerceIn(0, 14),
                )
            }
        }

        /** Fecha a semana de treino/base e gira os minutos semanais. */
        private fun closeDevelopmentWeek(weekStartEpochDay: Long) {
            val development = careerState.development
            val recentMinutes = mutableMapOf<PlayerId, Int>()
            for (week in listOf(development.currentWeekMinutes) +
                development.recentWeekMinutes) {
                for ((playerId, minutes) in week) {
                    recentMinutes[playerId] =
                        (recentMinutes[playerId] ?: 0) + minutes
                }
            }
            syncCareerRng()
            val trained = TrainingEngine.processWeekAllClubs(
                careerState, weekStartEpochDay, effectiveBases(),
                recentMinutes, playerAgesState, weekContexts(weekStartEpochDay),
            )
            careerState = trained.career
            absorbCareerRng()
            careerState = AcademyEngine.processYouthWeek(
                careerState, playerAgesState, development.currentWeekMinutes,
            )
            careerState = AcademyEngine.syncLoanStatus(careerState)
            val rotated = careerState.development.copy(
                // Idempotência só precisa das semanas recentes; semana
                // antiga é rejeitada como passado pelo comando manual.
                processedTrainingWeeks = careerState.development
                    .processedTrainingWeeks.filter { key ->
                        val week = key.substringAfterLast(':').toLongOrNull()
                        week == null || week >= weekStartEpochDay - 56L
                    }.toSet(),
                currentWeekStartEpochDay = weekStartEpochDay + 7L,
                currentWeekMinutes = emptyMap(),
                recentWeekMinutes = (
                    listOf(development.currentWeekMinutes) +
                        development.recentWeekMinutes
                    ).take(3),
            )
            careerState = careerState.copy(development = rotated)
            cachedBases = null
        }

        /** Segunda-feira: fecha a semana anterior e prepara a nova. */
        private fun processDevelopmentMonday(date: GameDate) {
            if (!options.developmentEnabled) return
            val monday = date.epochDay
            var weekStart = careerState.development.currentWeekStartEpochDay
            if (weekStart < 0L) weekStart = monday
            while (weekStart < monday) {
                closeDevelopmentWeek(weekStart)
                weekStart += 7L
            }
            careerState = TrainingEngine.prepareAssistantPlans(
                careerState, monday, effectiveBases(),
                weekContexts(monday), playerAgesState,
            )
            careerState = AcademyEngine.processWeeklyAcademyCosts(
                careerState, options.clubBases, date,
            )
        }

        /**
         * Disputa via scout: interesse da CPU nasce do conhecimento dela
         * e abre negociação pelo mesmo mercado do jogador, com termos
         * derivados da avaliação pública e da margem salarial.
         */
        private fun processScoutInterests(date: GameDate) {
            if (!options.developmentEnabled || !options.marketEnabled ||
                !options.aiMarketEnabled
            ) {
                return
            }
            val bases = effectiveBases()
            val interests = ScoutingEngine.clubInterests(careerState, bases)
                .filter { it.clubId != careerState.currentClubId }
                .take(24)
            var opened = 0
            // Tamanhos de elenco uma vez por segunda, não uma varredura
            // do mundo por interesse; refeitos só se uma abertura mudar
            // o estado no meio do laço.
            var squadSizes = MarketEngine.squadSizesByClub(careerState)
            var squadSizesFor: CareerState = careerState
            for (interest in interests) {
                if (opened >= 8) break
                val player = careerState.players[interest.playerId] ?: continue
                val base = bases[interest.playerId] ?: continue
                if (careerState.market.activeNegotiationFor(
                        interest.playerId, interest.clubId,
                    ) != null
                ) {
                    continue
                }
                if (squadSizesFor !== careerState) {
                    squadSizes = MarketEngine.squadSizesByClub(careerState)
                    squadSizesFor = careerState
                }
                if ((squadSizes[interest.clubId] ?: 0) >= 28 &&
                    player.squadRole != SquadRole.YOUTH
                ) {
                    continue
                }
                if (MarketEngine.windowAt(date) == null && player.clubId != null) {
                    continue
                }
                val currentWage = player.contract?.weeklyWageEur
                    ?: base.weeklyWageEur
                val offeredWage = maxOf(
                    currentWage * 112L / 100L, currentWage + 5_000L,
                )
                if (offeredWage >
                    FinanceEngine.wageMarginWeeklyEur(careerState, interest.clubId)
                ) {
                    continue
                }
                val fee = if (player.clubId == null) {
                    0L
                } else {
                    PlayerValuation.askingPriceEur(
                        careerState, bases, interest.playerId, interest.clubId,
                        date, financeSeasonYear(date),
                    )
                }
                if (fee > FinanceEngine.availableTransferBudgetEur(
                        careerState, interest.clubId,
                    )
                ) {
                    continue
                }
                val years = when {
                    base.age <= 27 -> 4
                    base.age <= 30 -> 3
                    else -> 2
                }
                val result = ScoutingEngine.openNegotiationForInterest(
                    careerState, date, financeSeasonYear(date), interest,
                    NegotiationTerms(
                        feeEur = fee,
                        upfrontEur = fee,
                        weeklyWageEur = offeredWage,
                        contractYears = years,
                    ),
                    bases, options.clubBases,
                )
                if (result is MarketEngine.MarketResult.Success) {
                    careerState = result.career
                    opened++
                }
            }
        }

        /** Sistemas diários antes dos jogos do dia. */
        /** Clubes do calendário brasileiro (Brasileirão + Estaduais). */
        private fun brazilClubIds(): Set<ClubId> =
            (leagueMembershipsState[CompetitionDefinitions.BRASILEIRAO.id]
                .orEmpty() +
                estadualMemberships.values.flatten()).toSet()

        /** Clubes do calendário Europa/MLS (jul-mai). */
        private fun europeClubIds(): Set<ClubId> =
            careerState.clubs.keys - brazilClubIds()

        /**
         * Anúncios de aposentadoria da coorte. O RNG da carreira é
         * sincronizado antes/depois como nos outros motores, para o
         * sorteio não repetir em save/load.
         */
        private fun announceRetirements(
            date: GameDate,
            effectiveSeasonYear: Int,
            cohortKey: String,
            cohortClubIds: Set<ClubId>,
        ) {
            if (!options.retirementEnabled || options.playerBases.isEmpty()) return
            syncCareerRng()
            val result = RetirementEngine.announceRetirements(
                career = careerState,
                playerBases = effectiveBases(),
                playerAges = playerAgesState,
                date = date,
                effectiveSeasonYear = effectiveSeasonYear,
                cohortKey = cohortKey,
                cohortClubIds = cohortClubIds,
            )
            careerState = result.career
            absorbCareerRng()
            cachedBases = null
            if (result.announcedPlayerIds.isNotEmpty()) {
                recordEvent(
                    SeasonEvent(
                        key = "retirement-announce:$effectiveSeasonYear:$cohortKey",
                        date = date,
                        type = SeasonEventType.ANNUAL_ROLLOVER,
                        detail = "${result.announcedPlayerIds.size} aposentadorias " +
                            "anunciadas para o fim da temporada " +
                            "$effectiveSeasonYear ($cohortKey)",
                    ),
                )
            }
        }

        /**
         * Saídas da virada de temporada da coorte + reposição da CPU.
         * Quem saiu também sai do mapa de idades do mundo.
         */
        private fun executePlayerExits(
            date: GameDate,
            seasonYear: Int,
            cohortKey: String,
            cohortClubIds: Set<ClubId>,
            includeFreeAgents: Boolean,
        ) {
            if (!options.retirementEnabled || options.playerBases.isEmpty()) return
            val result = RetirementEngine.executeExits(
                career = careerState,
                playerBases = effectiveBases(),
                playerAges = playerAgesState,
                date = date,
                seasonYear = seasonYear,
                cohortKey = cohortKey,
                cohortClubIds = cohortClubIds,
                includeFreeAgents = includeFreeAgents,
            )
            careerState = result.career
            for (exit in result.exits) {
                playerAgesState.remove(exit.playerId)
            }
            cachedBases = null
            if (result.exits.isNotEmpty()) {
                val retired = result.exits.count {
                    it.reason ==
                        com.kaiser.promanager.core.model.PlayerExitReason.RETIREMENT
                }
                recordEvent(
                    SeasonEvent(
                        key = "player-exits:$seasonYear:$cohortKey",
                        date = date,
                        type = SeasonEventType.ANNUAL_ROLLOVER,
                        detail = "${result.exits.size} jogadores saíram do mundo " +
                            "na virada de $seasonYear ($cohortKey): " +
                            "$retired aposentadorias, " +
                            "${result.exits.size - retired} outras saídas",
                    ),
                )
            }
            careerState = RetirementEngine.replenishCpuSquads(
                career = careerState,
                playerBases = effectiveBases(),
                clubBases = options.clubBases,
                playerAges = playerAgesState,
                date = date,
                seasonYear = seasonYear + 1,
            )
            cachedBases = null
        }

        private fun processDailySystems(date: GameDate) {
            if (options.retirementEnabled) {
                careerState = RetirementEngine.trackFreeAgents(
                    careerState, date.epochDay,
                )
            }
            val bases = effectiveBases()
            if (options.peopleEnabled) {
                careerState = PeopleEngine.processDay(careerState, date, bases)
            }
            if (options.developmentEnabled) {
                careerState = TrainingEngine.processDay(
                    careerState, date.epochDay, bases, playerAgesState,
                )
                careerState = ScoutingEngine.processDay(
                    careerState, date, bases, options.clubBases,
                    options.leagueBases,
                )
            }
            if (options.financeEnabled && date.dayOfWeek == 1) {
                // Segunda-feira: folha, patrocínio e custo operacional.
                careerState = FinanceEngine.processWeekly(
                    careerState,
                    date,
                    financeSeasonYear(date),
                )
                careerState = FinanceEngine.applyHealthConsequences(
                    careerState,
                    date,
                    financeSeasonYear(date),
                )
            }
            if (options.marketEnabled) {
                careerState = MarketEngine.processDay(
                    careerState,
                    date,
                    financeSeasonYear(date),
                    bases,
                    options.clubBases,
                    rng.stream("market:world"),
                    options.aiMarketEnabled,
                )
            }
            // Planejamento de scout da CPU é diário: o próprio motor
            // distribui contratações/missões por slot semanal de cada
            // olheiro/clube e teto diário de ações — chamar só na
            // segunda concentrava ~4.800 relatórios num dia só.
            // Interesses e sincronia de empréstimo seguem semanais.
            if (options.developmentEnabled && options.aiScoutingEnabled) {
                careerState = ScoutingEngine.planAiScouting(
                    careerState, date, bases, options.clubBases,
                    options.leagueBases,
                )
            }
            if (date.dayOfWeek == 1 && options.developmentEnabled) {
                processScoutInterests(date)
                careerState = AcademyEngine.syncLoanStatus(careerState)
            }
        }

        private fun processDate(date: GameDate, provider: MatchResultProvider) {
            if ((date.month == 1 || date.month == 7) && date.day == 1) {
                pruneEventLedger()
            }
            if (date.month == 1 && date.day == 1) {
                // Virada brasileira: aposentados do Brasil saem antes de
                // agendar a temporada nova, nunca no meio dela.
                executePlayerExits(
                    date = date,
                    seasonYear = date.year - 1,
                    cohortKey = RetirementEngine.COHORT_BRAZIL,
                    cohortClubIds = brazilClubIds(),
                    includeFreeAgents = false,
                )
                scheduleBrazilianSeason(date.year)
                // Gestão depois do agendamento: objetivos do Brasil
                // nascem com Brasileirão/Estaduais já no calendário.
                applyManagement(date) { career, context ->
                    ManagementEngine.startBrazilianSeason(
                        career, context, date.year,
                    )
                }
            }
            if (date.month == 7 && date.day == 1 && date.year !in annualRolloverYearsState) {
                annualRollover(date)
                // Gestão depois do rollover do mundo (idades, contratos
                // e temporada europeia/MLS seguinte já agendada), uma
                // vez por ano pela mesma trava do rollover.
                applyManagement(date) { career, context ->
                    ManagementEngine.annualRollover(
                        career, context, date.year + 1,
                    )
                }
            }
            // Anúncios com antecedência: Europa/MLS em fevereiro (sai em
            // julho), Brasil em setembro (sai em janeiro).
            if (date.month == 2 && date.day == 1) {
                announceRetirements(
                    date = date,
                    effectiveSeasonYear = date.year,
                    cohortKey = RetirementEngine.COHORT_EUROPE,
                    cohortClubIds = europeClubIds(),
                )
            }
            if (date.month == 9 && date.day == 1) {
                announceRetirements(
                    date = date,
                    effectiveSeasonYear = date.year,
                    cohortKey = RetirementEngine.COHORT_BRAZIL,
                    cohortClubIds = brazilClubIds(),
                )
            }
            ensureDevelopment(date)
            // Mundo criado sem gestão (ou save migrado) ganha diretoria/
            // comissão aqui, com memberships/competições já coerentes;
            // já inicializada, é no-op do motor.
            applyManagement(date) { career, context ->
                ManagementEngine.ensureInitialized(career, context)
            }
            if (date.dayOfWeek == 1) {
                processDevelopmentMonday(date)
                applyManagement(date) { career, context ->
                    ManagementEngine.processMonday(career, context)
                }
            }
            processDailySystems(date)
            // Gestão diária antes dos jogos: proposta, demissão e
            // mensagem do dia valem para o dia, não para o seguinte.
            applyManagement(date) { career, context ->
                ManagementEngine.processDay(career, context)
            }

            // Passada única coletando só os devidos: materializar todos
            // os jogos de todas as competições todo dia era alocação
            // pura. Ordem final idêntica (mesmo comparador).
            val matchesToday = mutableListOf<ScheduledMatch>()
            for (competition in competitions.values) {
                for (match in competition.matches) {
                    if (!match.isPlayed && match.date <= date) {
                        matchesToday += match
                    }
                }
            }
            matchesToday.sortWith(
                compareBy<ScheduledMatch> { it.competitionId.value }
                    .thenBy { it.stage }
                    .thenBy { it.round }
                    .thenBy { it.id },
            )
            for (match in matchesToday) {
                playMatch(match, provider)
            }

            // Fases podem virar no mesmo dia do último jogo.
            for (definition in CompetitionDefinitions.ALL) {
                progressCompetitionPhase(definition, date)
            }
            applyPromotionRelegationIfReady(date)
        }

        /**
         * Garante XI válido dos dois clubes para esta competição: escolha
         * manual válida é respeitada, delegado é remontado com o estado
         * do dia e lesão/suspensão de última hora é reparada pelo
         * auxiliar, com o reparo gravado na carreira.
         */
        private fun ensureMatchLineups(match: ScheduledMatch) {
            if (!options.tacticsEnabled || options.playerBases.isEmpty()) return
            for (clubId in listOf(match.homeClubId, match.awayClubId)) {
                if (careerState.clubs[clubId] == null) continue
                when (
                    val result = TacticsEngine.ensureForMatch(
                        careerState,
                        options.playerBases,
                        clubId,
                        match.competitionId,
                    )
                ) {
                    is MatchLineupResult.Success -> {
                        // Só as táticas voltam: o RNG do builder nunca regride.
                        careerState = careerState.copy(
                            tactics = result.lineup.career.tactics,
                        )
                    }
                    is MatchLineupResult.Failure -> error(
                        "escalação impossível para o jogo ${match.id}: " +
                            result.error.message,
                    )
                }
            }
        }

        /**
         * Agregado da ida para o jogo de volta de um confronto, na
         * perspectiva mandante/visitante da volta. Ida, jogo único e
         * pontos corridos: [AggregateScoreBeforeMatch.NONE].
         */
        private fun aggregateBefore(
            match: ScheduledMatch,
            state: CompetitionSeasonState,
        ): AggregateScoreBeforeMatch {
            if (match.stage != MatchStage.PLAYOFF || match.leg != 2) {
                return AggregateScoreBeforeMatch.NONE
            }
            val tieId = match.tieId ?: return AggregateScoreBeforeMatch.NONE
            val firstLeg = state.matches.firstOrNull {
                it.tieId == tieId && it.leg == 1 && it.isPlayed
            } ?: return AggregateScoreBeforeMatch.NONE
            val outcome = requireNotNull(firstLeg.outcome)
            fun goalsOf(clubId: ClubId): Int =
                if (firstLeg.homeClubId == clubId) {
                    outcome.homeGoals
                } else {
                    outcome.awayGoals
                }
            return AggregateScoreBeforeMatch(
                homeGoals = goalsOf(match.homeClubId),
                awayGoals = goalsOf(match.awayClubId),
            )
        }

        private fun playMatch(match: ScheduledMatch, provider: MatchResultProvider) {
            val state = competitions.getValue(match.competitionId)
            val matchIndex = state.matches.indexOfFirst { it.id == match.id }
            val current = state.matches[matchIndex]
            if (current.isPlayed) return
            ensureMatchLineups(current)
            val provided = provider.detailedResult(
                current,
                careerState,
                rng.stream("season:results"),
                aggregateBefore(current, state),
            )
            val outcome = provided.outcome
            if (current.stage == MatchStage.LEAGUE) {
                require(outcome.penaltyWinnerClubId == null) {
                    "playMatch: pênaltis em jogo de pontos corridos (${current.id})"
                }
            }
            val played = current.copy(outcome = outcome)
            competitions[match.competitionId] = state.copy(
                matches = state.matches.toMutableList()
                    .also { it[matchIndex] = played },
            )
            recordEvent(
                SeasonEvent(
                    key = "match:${match.id}",
                    date = match.date,
                    type = SeasonEventType.MATCH_PLAYED,
                    competitionId = match.competitionId,
                    detail = "${match.homeClubId.value} ${outcome.homeGoals}x" +
                        "${outcome.awayGoals} ${match.awayClubId.value}",
                ),
            )
            applyMatchConsequences(current, provided)
            if (options.financeEnabled) {
                careerState = FinanceEngine.matchdayTicketIncome(
                    careerState,
                    current,
                    options.clubBases,
                )
            }
            // Gestão lê o jogo já com outcome e as competições
            // atualizadas (o mapa já guarda o jogo disputado), depois
            // de pessoas e bilheteria: confiança/objetivo enxergam o
            // estado pós-jogo completo.
            applyManagement(match.date) { career, context ->
                ManagementEngine.recordMatch(career, context, played)
            }
        }

        /**
         * Consequências nas pessoas, só quando o detalhe é de jogadores
         * da carreira nos clubes do jogo. Provedor sintético com IDs fora
         * da carreira não inventa estado: placar entra, pessoa não.
         */
        private fun applyMatchConsequences(
            match: ScheduledMatch,
            provided: ProvidedMatchResult,
        ) {
            if (!options.peopleEnabled && !options.developmentEnabled) return
            val detail = provided.detail ?: return
            val participants = detail.playerOutcomes
            val belongsToCareer = participants.all { outcome ->
                val player = careerState.players[outcome.playerId]
                player != null &&
                    (player.clubId == match.homeClubId ||
                        player.clubId == match.awayClubId)
            }
            if (!belongsToCareer) return
            fun presetOf(clubId: ClubId) =
                TacticalPresets.byId(
                    careerState.clubs[clubId]?.tacticalPresetId ?: "",
                ) ?: TacticalPresets.BALANCED
            if (options.peopleEnabled) {
                careerState = PeopleEngine.applyMatch(
                    careerState,
                    match,
                    detail,
                    effectiveBases(),
                    presetOf(match.homeClubId),
                    presetOf(match.awayClubId),
                )
            }
            if (options.developmentEnabled) {
                // Carga única: a partida alimenta a mesma carga do treino
                // e os minutos da semana (base/treino leem daqui).
                val loads = participants
                    .filter { it.minutesPlayed > 0 }
                    .map { outcome ->
                        val clubId = careerState.players[outcome.playerId]?.clubId
                        val preset = if (clubId == match.awayClubId) {
                            presetOf(match.awayClubId)
                        } else {
                            presetOf(match.homeClubId)
                        }
                        TrainingEngine.MatchLoad(
                            playerId = outcome.playerId,
                            minutes = outcome.minutesPlayed.coerceIn(0, 130),
                            intensityPercent =
                                TrainingEngine.intensityPercentForPreset(preset),
                        )
                    }
                careerState = TrainingEngine.recordMatchLoads(careerState, loads)
                val monday = TrainingEngine.mondayOf(match.date.epochDay)
                val development = careerState.development
                val weekMinutes = if (
                    development.currentWeekStartEpochDay == monday
                ) {
                    development.currentWeekMinutes.toMutableMap()
                } else {
                    mutableMapOf()
                }
                for (outcome in participants) {
                    if (outcome.minutesPlayed <= 0) continue
                    weekMinutes[outcome.playerId] =
                        ((weekMinutes[outcome.playerId] ?: 0) +
                            outcome.minutesPlayed).coerceAtMost(600)
                }
                careerState = careerState.copy(
                    development = development.copy(
                        currentWeekStartEpochDay = monday,
                        currentWeekMinutes = weekMinutes,
                    ),
                )
            }
        }

        // ------------------------------------------------------------- fases

        private fun progressCompetitionPhase(definition: CompetitionDefinition, date: GameDate) {
            var state = competitions[definition.id] ?: return
            if (state.isCompleted) return

            if (state.phase == CompetitionPhase.LEAGUE) {
                if (state.leagueMatches.any { !it.isPlayed }) return
                val standings = standingsOf(state)
                state = state.copy(regularSeasonChampionClubId = standings.first().clubId)
                competitions[definition.id] = state
                if (definition.playoffFormat == null) {
                    completeCompetition(definition, date, playoffWinner = null)
                    return
                }
                val entrants = playoffEntrants(definition, state, standings)
                state = state.copy(
                    phase = CompetitionPhase.PLAYOFFS,
                    playoffEntrants = entrants,
                )
                competitions[definition.id] = state
                recordEvent(
                    SeasonEvent(
                        key = "playoffs:${definition.id.value}:${state.seasonYear}",
                        date = date,
                        type = SeasonEventType.PLAYOFFS_STARTED,
                        competitionId = definition.id,
                        detail = "${definition.name}: ${entrants.size} classificados",
                    ),
                )
                createPlayoffRound(definition, roundIndex = 0, seededClubs = entrants)
                return
            }

            if (state.phase == CompetitionPhase.PLAYOFFS) {
                val playoff = requireNotNull(definition.playoffFormat)
                val currentRound = state.playoffMatches.maxOfOrNull { it.round } ?: return
                val roundMatches = state.playoffMatches.filter { it.round == currentRound }
                if (roundMatches.any { !it.isPlayed }) return
                val winners = tieWinners(state, currentRound)
                if (currentRound >= playoff.rounds.size) {
                    completeCompetition(
                        definition,
                        date,
                        playoffWinner = winners.single(),
                    )
                } else {
                    createPlayoffRound(
                        definition,
                        roundIndex = currentRound,
                        seededClubs = winners,
                        pairAdjacent = true,
                    )
                }
            }
        }

        private fun playoffEntrants(
            definition: CompetitionDefinition,
            state: CompetitionSeasonState,
            standings: List<StandingRow>,
        ): List<ClubId> {
            val playoff = requireNotNull(definition.playoffFormat)
            return when (definition.id) {
                CompetitionDefinitions.CHAMPIONSHIP.id ->
                    // Playoff de acesso: 3º a 6º colocados.
                    standings.subList(2, 2 + playoff.playoffSpots).map { it.clubId }

                CompetitionDefinitions.MLS.id -> mlsPlayoffEntrants(state, standings)

                else -> standings.take(playoff.playoffSpots).map { it.clubId }
            }
        }

        /**
         * MLS: 5 vencedores de divisão (pela mini-tabela de divisão) com
         * vaga garantida + 11 melhores restantes da tabela única. Seed é
         * pela tabela única; vencedor de divisão fora do top 16 entra como
         * último seed.
         */
        private fun mlsPlayoffEntrants(
            state: CompetitionSeasonState,
            standings: List<StandingRow>,
        ): List<ClubId> {
            val playoff = requireNotNull(
                CompetitionDefinitions.MLS.playoffFormat,
            )
            val divisionWinners = divisionStandingsOf(state).map { it.first().clubId }
            require(divisionWinners.size == playoff.divisionWinnersGuaranteedSpots)
            val positionOf = standings.associate { it.clubId to it.position }
            val qualified = divisionWinners.toMutableList()
            for (row in standings) {
                if (qualified.size >= playoff.playoffSpots) break
                if (row.clubId !in qualified) qualified += row.clubId
            }
            require(qualified.size == playoff.playoffSpots)
            val insideTop = qualified
                .filter { positionOf.getValue(it) <= playoff.playoffSpots }
                .sortedBy { positionOf.getValue(it) }
            val outsideTop = qualified
                .filter { positionOf.getValue(it) > playoff.playoffSpots }
                .sortedBy { positionOf.getValue(it) }
            return insideTop + outsideTop
        }

        private fun createPlayoffRound(
            definition: CompetitionDefinition,
            roundIndex: Int,
            seededClubs: List<ClubId>,
            pairAdjacent: Boolean = false,
        ) {
            val state = competitions.getValue(definition.id)
            val playoff = requireNotNull(definition.playoffFormat)
            val round = playoff.rounds[roundIndex]
            require(seededClubs.size == round.entrants) {
                "createPlayoffRound: ${definition.name} fase ${roundIndex + 1} " +
                    "espera ${round.entrants} clubes, veio ${seededClubs.size}"
            }
            val leagueEnd = state.leagueMatches.maxOf { it.date }
            val dates = CalendarPlanner.playoffRoundDates(
                definition,
                state.seasonYear,
                leagueEnd,
            )[roundIndex]
            val seedOf = state.playoffEntrants
                .mapIndexed { index, clubId -> clubId to index + 1 }
                .toMap()

            val pairs: List<Pair<ClubId, ClubId>> = if (pairAdjacent) {
                (seededClubs.indices step 2).map { i ->
                    seededClubs[i] to seededClubs[i + 1]
                }
            } else {
                (0 until seededClubs.size / 2).map { i ->
                    seededClubs[i] to seededClubs[seededClubs.size - 1 - i]
                }
            }

            val newMatches = mutableListOf<ScheduledMatch>()
            for ((first, second) in pairs) {
                val firstSeed = seedOf.getValue(first)
                val secondSeed = seedOf.getValue(second)
                val higherSeedClub = if (firstSeed < secondSeed) first else second
                val lowerSeedClub = if (higherSeedClub == first) second else first
                val tieId = "${definition.id.value}:${state.seasonYear}:tie:" +
                    "${roundIndex + 1}:${higherSeedClub.value}-${lowerSeedClub.value}"
                when (round.format.legs) {
                    KnockoutLegs.SINGLE_MATCH -> {
                        val home = if (round.format.higherSeedHostsSingleMatch) {
                            higherSeedClub
                        } else {
                            lowerSeedClub
                        }
                        val away = if (home == higherSeedClub) lowerSeedClub else higherSeedClub
                        newMatches += ScheduledMatch(
                            id = matchId(
                                definition, state.seasonYear, MatchStage.PLAYOFF,
                                roundIndex + 1, home, away,
                            ),
                            competitionId = definition.id,
                            seasonYear = state.seasonYear,
                            stage = MatchStage.PLAYOFF,
                            round = roundIndex + 1,
                            date = dates[0],
                            homeClubId = home,
                            awayClubId = away,
                            tieId = tieId,
                            homeSeed = seedOf.getValue(home),
                            awaySeed = seedOf.getValue(away),
                        )
                    }

                    KnockoutLegs.TWO_LEGS -> {
                        val firstLegHome = if (round.format.higherSeedHostsSecondLeg) {
                            lowerSeedClub
                        } else {
                            higherSeedClub
                        }
                        val secondLegHome = if (firstLegHome == lowerSeedClub) {
                            higherSeedClub
                        } else {
                            lowerSeedClub
                        }
                        newMatches += ScheduledMatch(
                            id = matchId(
                                definition, state.seasonYear, MatchStage.PLAYOFF,
                                roundIndex + 1, firstLegHome, secondLegHome, leg = 1,
                            ),
                            competitionId = definition.id,
                            seasonYear = state.seasonYear,
                            stage = MatchStage.PLAYOFF,
                            round = roundIndex + 1,
                            date = dates[0],
                            homeClubId = firstLegHome,
                            awayClubId = secondLegHome,
                            leg = 1,
                            tieId = tieId,
                            homeSeed = seedOf.getValue(firstLegHome),
                            awaySeed = seedOf.getValue(secondLegHome),
                        )
                        newMatches += ScheduledMatch(
                            id = matchId(
                                definition, state.seasonYear, MatchStage.PLAYOFF,
                                roundIndex + 1, secondLegHome, firstLegHome, leg = 2,
                            ),
                            competitionId = definition.id,
                            seasonYear = state.seasonYear,
                            stage = MatchStage.PLAYOFF,
                            round = roundIndex + 1,
                            date = dates[1],
                            homeClubId = secondLegHome,
                            awayClubId = firstLegHome,
                            leg = 2,
                            tieId = tieId,
                            homeSeed = seedOf.getValue(secondLegHome),
                            awaySeed = seedOf.getValue(firstLegHome),
                        )
                    }
                }
            }
            competitions[definition.id] = state.copy(matches = state.matches + newMatches)
        }

        /** Vencedores dos confrontos de uma fase, na ordem da chave. */
        private fun tieWinners(state: CompetitionSeasonState, round: Int): List<ClubId> {
            val definition = requireNotNull(CompetitionDefinitions.byId(state.competitionId))
            val format = requireNotNull(definition.playoffFormat).rounds[round - 1].format
            val ties = state.playoffMatches
                .filter { it.round == round }
                .groupBy { requireNotNull(it.tieId) }
            // Ordem da chave: pelo melhor seed de cada confronto.
            val orderedTies = ties.values.sortedBy { matches ->
                matches.minOf { minOf(it.homeSeed ?: Int.MAX_VALUE, it.awaySeed ?: Int.MAX_VALUE) }
            }
            return orderedTies.map { matches -> tieWinner(matches, format) }
        }

        private fun tieWinner(matches: List<ScheduledMatch>, format: KnockoutFormat): ClubId {
            val sorted = matches.sortedBy { it.leg }
            require(sorted.all { it.isPlayed }) { "tieWinner: confronto não encerrado" }
            val clubs = sorted.flatMap { listOf(it.homeClubId, it.awayClubId) }.distinct()
            require(clubs.size == 2) { "tieWinner: confronto com ${clubs.size} clubes" }
            val (clubA, clubB) = clubs
            var goalsA = 0
            var goalsB = 0
            var awayGoalsA = 0
            var awayGoalsB = 0
            for (match in sorted) {
                val outcome = requireNotNull(match.outcome)
                if (match.homeClubId == clubA) {
                    goalsA += outcome.homeGoals
                    goalsB += outcome.awayGoals
                    awayGoalsB += outcome.awayGoals
                } else {
                    goalsB += outcome.homeGoals
                    goalsA += outcome.awayGoals
                    awayGoalsA += outcome.awayGoals
                }
            }
            if (goalsA != goalsB) return if (goalsA > goalsB) clubA else clubB
            if (format.awayGoalsRule && awayGoalsA != awayGoalsB) {
                return if (awayGoalsA > awayGoalsB) clubA else clubB
            }
            return when (format.tiedResolution) {
                TiedTieResolution.HIGHER_SEED_ADVANCES -> {
                    val seedA = sorted.firstNotNullOf { match ->
                        when (clubA) {
                            match.homeClubId -> match.homeSeed
                            match.awayClubId -> match.awaySeed
                            else -> null
                        }
                    }
                    val seedB = sorted.firstNotNullOf { match ->
                        when (clubB) {
                            match.homeClubId -> match.homeSeed
                            match.awayClubId -> match.awaySeed
                            else -> null
                        }
                    }
                    if (seedA < seedB) clubA else clubB
                }

                TiedTieResolution.PENALTIES,
                TiedTieResolution.EXTRA_TIME_THEN_PENALTIES,
                -> {
                    val penaltyWinner = sorted
                        .mapNotNull { it.outcome?.penaltyWinnerClubId }
                        .lastOrNull()
                    requireNotNull(penaltyWinner) {
                        "tieWinner: mata-mata empatado sem vencedor nos pênaltis " +
                            "(${sorted.first().tieId})"
                    }
                }
            }
        }

        // ---------------------------------------------------- fim de temporada

        private fun completeCompetition(
            definition: CompetitionDefinition,
            date: GameDate,
            playoffWinner: ClubId?,
        ) {
            val state = competitions.getValue(definition.id)
            if (state.isCompleted || state.endProcessed) return
            val standings = standingsOf(state)
            val regularChampion = standings.first().clubId
            val champion = when {
                playoffWinner == null -> regularChampion
                definition.playoffPromotionSlots > 0 -> regularChampion
                else -> playoffWinner
            }

            // Prêmio exatamente uma vez: a chave do evento é a trava.
            // Metade do prêmio-base já pode ter entrado como adiantamento
            // no rollover de 1º de julho (ver payPrizeAdvances): aqui só
            // entra o restante, e o total da temporada continua sendo o
            // prêmio integral da posição. O adiantamento é lido do
            // ledger financeiro (chave prize-advance:...) e não do ledger
            // de eventos, cuja retenção de 180 dias já o teria podado
            // quando a Europa encerra ~10 meses depois; lançamento raro
            // de prêmio fica 800 dias no caixa. Sem adiantamento no
            // ledger (primeira temporada, Estadual, clube que não estava
            // na competição em julho, competição sem prêmio-base), o
            // prêmio entra inteiro aqui, como antes.
            val policy = prizePolicies[definition.id] ?: CompetitionPrizePolicy()
            val advancePrefix = "prize-advance:${definition.id.value}:${state.seasonYear}:"
            val advancesByClub = HashMap<ClubId, Long>()
            for (entry in careerState.financeLedger) {
                if (entry.key.startsWith(advancePrefix)) {
                    advancesByClub[entry.clubId] =
                        (advancesByClub[entry.clubId] ?: 0L) + entry.amountEur
                }
            }
            var totalPrize = 0L
            for (row in standings) {
                val prize = policy.prizeFor(
                    position = row.position,
                    clubCount = standings.size,
                    isChampion = row.clubId == champion,
                )
                val advance = advancesByClub[row.clubId] ?: 0L
                if (prize == 0L && advance == 0L) continue
                // Política trocada entre adiantamento e fim não gera
                // cobrança de volta: restante nunca negativo.
                val remainder = maxOf(0L, prize - advance)
                val recorded = recordEvent(
                    SeasonEvent(
                        key = "prize:${definition.id.value}:${state.seasonYear}:${row.clubId.value}",
                        date = date,
                        type = SeasonEventType.PRIZE_PAID,
                        competitionId = definition.id,
                        clubId = row.clubId,
                        amountEur = remainder,
                        detail = "${definition.name}: prêmio da posição ${row.position}" +
                            if (advance > 0L) {
                                " (restante após adiantamento de julho)"
                            } else {
                                ""
                            },
                    ),
                )
                if (recorded) {
                    // Prêmio entra pelo ledger único, nunca por fora.
                    careerState = FinanceEngine.post(
                        careerState,
                        key = "prize-ledger:${definition.id.value}:" +
                            "${state.seasonYear}:${row.clubId.value}",
                        date = date,
                        clubId = row.clubId,
                        type = FinanceEntryType.PRIZE_INCOME,
                        amountEur = remainder,
                        detail = "${definition.name}: prêmio da posição ${row.position}" +
                            if (advance > 0L) {
                                " (restante após adiantamento de julho)"
                            } else {
                                ""
                            },
                    )
                    // Total pago da temporada = adiantamento + restante.
                    totalPrize += advance + remainder
                }
            }

            // Estado como ficará arquivado, gravado já: o contexto da
            // gestão e o parâmetro enxergam campeão/vencedor de playoff
            // coerentes, sem esperar o fim desta função.
            val archivedState = state.copy(
                phase = CompetitionPhase.COMPLETED,
                regularSeasonChampionClubId = regularChampion,
                playoffWinnerClubId = playoffWinner,
                championClubId = champion,
                endProcessed = true,
                totalPrizePaidEur = totalPrize,
            )
            competitions[definition.id] = archivedState

            // Gestão fecha a competição exatamente uma vez (a trava
            // endProcessed/isCompleted acima protege): depois dos
            // prêmios pagos, para o objetivo financeiro ler o caixa
            // pós-prêmio, e antes do reset de estatísticas, para o
            // objetivo de minutos de jovens ler os stats da temporada.
            applyManagement(date) { career, context ->
                ManagementEngine.completeCompetition(
                    career,
                    context,
                    archivedState,
                    standings.map { it.clubId },
                    champion,
                    playoffWinner,
                )
            }

            // Estatísticas zeradas no fim da liga principal do clube.
            val isPrimaryLeague = definition.id in CompetitionDefinitions.LEAGUES.map { it.id }
            if (isPrimaryLeague) {
                val recorded = recordEvent(
                    SeasonEvent(
                        key = "stats-reset:${definition.id.value}:${state.seasonYear}",
                        date = date,
                        type = SeasonEventType.SEASON_COMPLETED,
                        competitionId = definition.id,
                        detail = "${definition.name}: estatísticas da temporada zeradas",
                    ),
                )
                if (recorded) {
                    val clubSet = state.clubIds.toSet()
                    careerState = careerState.copy(
                        players = careerState.players.mapValues { (_, player) ->
                            if (player.clubId in clubSet) {
                                player.copy(stats = SeasonStats())
                            } else {
                                player
                            }
                        },
                    )
                }
            }

            completedSeasons += CompetitionSeasonSummary(
                competitionId = definition.id,
                seasonYear = state.seasonYear,
                championClubId = champion,
                regularSeasonChampionClubId = regularChampion,
                playoffWinnerClubId = playoffWinner,
                finalStandings = standings.map { it.clubId },
                totalPrizePaidEur = totalPrize,
                completedOn = date,
            )
            recordEvent(
                SeasonEvent(
                    key = "season-completed:${definition.id.value}:${state.seasonYear}",
                    date = date,
                    type = SeasonEventType.SEASON_COMPLETED,
                    competitionId = definition.id,
                    clubId = champion,
                    amountEur = totalPrize,
                    detail = "${definition.name} ${state.seasonYear}: campeão ${champion.value}",
                ),
            )
        }

        private fun applyPromotionRelegationIfReady(date: GameDate) {
            val premier = competitions[CompetitionDefinitions.PREMIER_LEAGUE.id] ?: return
            val championship = competitions[CompetitionDefinitions.CHAMPIONSHIP.id] ?: return
            if (!premier.isCompleted || !championship.isCompleted) return
            if (premier.seasonYear != championship.seasonYear) return
            val seasonYear = premier.seasonYear
            if (seasonYear in movementSeasonYearsState) return

            val premierStandings = standingsOf(premier)
            val championshipStandings = standingsOf(championship)
            val relegated = premierStandings.takeLast(
                CompetitionDefinitions.PREMIER_LEAGUE.relegationSlots,
            ).map { it.clubId }
            val promotedDirect = championshipStandings.take(
                CompetitionDefinitions.CHAMPIONSHIP.directPromotionSlots,
            ).map { it.clubId }
            val promotedPlayoff = requireNotNull(championship.playoffWinnerClubId) {
                "applyPromotionRelegation: Championship sem vencedor de playoff"
            }
            val promoted = promotedDirect + promotedPlayoff
            require(relegated.size == promoted.size) {
                "applyPromotionRelegation: sobem ${promoted.size}, caem ${relegated.size}"
            }

            val nextPremier = premierStandings.map { it.clubId }
                .filter { it !in relegated } + promoted
            val nextChampionship = championshipStandings.map { it.clubId }
                .filter { it !in promoted } + relegated
            nextLeagueMembershipsState = nextLeagueMembershipsState.toMutableMap().apply {
                put(CompetitionDefinitions.PREMIER_LEAGUE.id, nextPremier)
                put(CompetitionDefinitions.CHAMPIONSHIP.id, nextChampionship)
            }
            movementSeasonYearsState += seasonYear
            recordEvent(
                SeasonEvent(
                    key = "movement:$seasonYear",
                    date = date,
                    type = SeasonEventType.PROMOTION_RELEGATION,
                    detail = "Sobem ${promoted.map { it.value }}; caem ${relegated.map { it.value }}",
                ),
            )
            // Gestão reage ao acesso/rebaixamento real já aplicado à
            // composição da temporada seguinte (nextLeagueMemberships),
            // uma vez pela trava movementSeasonYearsState acima.
            applyManagement(date) { career, context ->
                ManagementEngine.processPromotionRelegation(
                    career, context, seasonYear, promoted, relegated,
                )
            }
        }

        // ---------------------------------------------------------- rollovers

        private fun scheduleBrazilianSeason(year: Int) {
            val brazilian = CompetitionDefinitions.ESTADUAIS +
                listOf(CompetitionDefinitions.BRASILEIRAO)
            for (definition in brazilian) {
                val state = competitions[definition.id]
                if (state == null || (state.isCompleted && state.seasonYear < year)) {
                    scheduleCompetition(definition, year)
                }
            }
        }

        private fun annualRollover(date: GameDate) {
            val year = date.year
            if (!recordEvent(
                    SeasonEvent(
                        key = "annual-rollover:$year",
                        date = date,
                        type = SeasonEventType.ANNUAL_ROLLOVER,
                        detail = "Rollover anual de $year: envelhecimento e contratos",
                    ),
                )
            ) {
                annualRolloverYearsState += year
                return
            }
            annualRolloverYearsState += year

            // Virada Europa/MLS: aposentados anunciados, agentes livres
            // vencidos e jovens dispensados saem antes de envelhecer e
            // da fornada — a reposição da CPU roda na mesma virada e a
            // fornada seguinte já enxerga o mundo equilibrado.
            executePlayerExits(
                date = date,
                seasonYear = year,
                cohortKey = RetirementEngine.COHORT_EUROPE,
                cohortClubIds = europeClubIds(),
                includeFreeAgents = true,
            )

            for ((playerId, age) in playerAgesState) {
                playerAgesState[playerId] = age + 1
            }
            var expiredCount = 0
            var loanReturns = 0
            careerState = careerState.copy(
                players = careerState.players.mapValues { (_, player) ->
                    val contract = player.contract
                    val expired = contract != null && contract.untilSeasonYear <= year
                    if (expired) expiredCount++
                    // Empréstimo vencido retorna ao clube de origem e a
                    // folha volta inteira para ele (sem campo espelhado).
                    val loan = player.loan
                    val loanEnded = loan != null && loan.untilSeasonYear <= year
                    if (loanEnded) loanReturns++
                    player.copy(
                        clubId = when {
                            expired -> null
                            loanEnded -> loan.parentClubId
                            else -> player.clubId
                        },
                        contract = if (expired) null else contract,
                        loan = if (expired || loanEnded) null else loan,
                        fitness = if (player.injury == null) 100 else player.fitness,
                        accumulatedFatigue = 0,
                        form = 50,
                        suspensions = player.suspensions.map {
                            it.copy(accumulatedYellowCards = 0)
                        },
                        stats = if (player.clubId == null || expired) {
                            SeasonStats()
                        } else {
                            player.stats
                        },
                    )
                },
                clubs = careerState.clubs.mapValues { (_, club) ->
                    // Nova temporada financeira: contadores zeram, saldo e
                    // orçamentos permanecem (diretoria recalibra depois).
                    club.copy(
                        finance = club.finance.copy(
                            seasonTransferSpendEur = 0L,
                            seasonTransferIncomeEur = 0L,
                        ),
                    )
                },
            )
            if (loanReturns > 0) {
                recordEvent(
                    SeasonEvent(
                        key = "loan-returns:$year",
                        date = date,
                        type = SeasonEventType.CONTRACT_EXPIRED,
                        detail = "$loanReturns empréstimos retornaram no rollover de $year",
                    ),
                )
            }
            if (expiredCount > 0) {
                recordEvent(
                    SeasonEvent(
                        key = "contracts-expired:$year",
                        date = date,
                        type = SeasonEventType.CONTRACT_EXPIRED,
                        detail = "$expiredCount contratos expirados no rollover de $year",
                    ),
                )
            }

            if (options.developmentEnabled && options.clubBases.isNotEmpty()) {
                // Base no rollover: saída aos 21, jovens reais novos e
                // fornada da temporada que começa, uma vez por clube/ano.
                syncCareerRng()
                careerState = AcademyEngine.syncLoanStatus(careerState)
                careerState = AcademyEngine.processSeasonRollover(
                    careerState, playerAgesState, date.epochDay,
                ).career
                careerState = AcademyEngine.registerRealYouth(
                    careerState, effectiveBases(), playerAgesState, year + 1,
                )
                val intake = AcademyEngine.runAnnualIntake(
                    careerState, options.clubBases, options.leagueBases,
                    year + 1,
                )
                careerState = intake.career
                playerAgesState.putAll(intake.generatedAges)
                absorbCareerRng()
                cachedBases = null
            }

            // Temporada europeia/MLS seguinte com a composição já movimentada.
            leagueMembershipsState = nextLeagueMembershipsState
            val european = CompetitionDefinitions.LEAGUES.filter {
                it.id != CompetitionDefinitions.BRASILEIRAO.id
            }
            for (definition in european) {
                val state = competitions[definition.id]
                val nextSeasonYear = year + 1
                if (state == null || (state.isCompleted && state.seasonYear < nextSeasonYear)) {
                    scheduleCompetition(definition, nextSeasonYear)
                }
            }

            payPrizeAdvances(date)
        }

        /**
         * Adiantamento de prêmio em 1º de julho: 50% do prêmio-base de
         * cada competição em curso ou recém-agendada, por clube dela,
         * como [FinanceEntryType.PRIZE_INCOME] no ledger único (chave
         * `prize-advance:{competição}:{temporada}:{clube}`). Prêmio
         * concentrado só no fim da temporada deixava o caixa sem lastro
         * no meio do ano — aportes da diretoria medidos 13 → 27 na 2ª
         * temporada (teto 17), sobretudo Brasileirão (jan–dez, prêmio só
         * em dezembro). Europa/MLS recebem pela temporada que começa
         * (composição já movimentada: promovido entra, rebaixado sai
         * para a divisão dele), o Brasileirão no meio do campeonato
         * dele. Estadual já encerrou antes de julho e não recebe
         * adiantamento — o prêmio dele entra inteiro no fim, no início
         * do ano. Competição sem prêmio-base não adianta nada. No fim
         * da competição, [completeCompetition] paga só o restante:
         * o total da temporada não muda, só o calendário do caixa.
         *
         * Idempotência em duas travas: o rollover anual roda uma vez
         * por ano (annualRolloverYears) e a chave do lançamento no
         * ledger faz [FinanceEngine.post] recusar repetição mesmo em
         * replay do mesmo dia. Clube da competição fora da carreira
         * (menor de Estadual ainda não materializado) é pulado, como
         * na bilheteria — sem lançamento, sem desconto no fim.
         */
        private fun payPrizeAdvances(date: GameDate) {
            for (definition in CompetitionDefinitions.ALL) {
                val state = competitions[definition.id] ?: continue
                if (state.isCompleted || state.endProcessed) continue
                val policy = prizePolicies[definition.id] ?: continue
                val advance = policy.basePrizeEur / 2L
                if (advance <= 0L) continue
                for (clubId in state.clubIds) {
                    if (clubId !in careerState.clubs) continue
                    careerState = FinanceEngine.post(
                        careerState,
                        key = "prize-advance:${definition.id.value}:" +
                            "${state.seasonYear}:${clubId.value}",
                        date = date,
                        clubId = clubId,
                        type = FinanceEntryType.PRIZE_INCOME,
                        amountEur = advance,
                        detail = "${definition.name}: adiantamento de 50% " +
                            "do prêmio-base da temporada ${state.seasonYear}",
                    )
                }
            }
        }
    }
}
