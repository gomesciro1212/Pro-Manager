package com.kaiser.promanager.core.presentation.career

import com.kaiser.promanager.core.academy.AcademyEngine
import com.kaiser.promanager.core.board.BoardEngine
import com.kaiser.promanager.core.board.BoardInterviewSetup
import com.kaiser.promanager.core.board.BoardStateChampionshipInterview
import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.data.CanonicalCompetitionMapping
import com.kaiser.promanager.core.data.CanonicalMappingResult
import com.kaiser.promanager.core.data.LoadedDataPackage
import com.kaiser.promanager.core.management.ManagementCommandResult
import com.kaiser.promanager.core.management.ManagementContext
import com.kaiser.promanager.core.management.ManagementEngine
import com.kaiser.promanager.core.model.BoardInterviewQuestion
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubFinanceState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.DevelopmentState
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarSelection
import com.kaiser.promanager.core.presentation.theme.VisualThemes
import com.kaiser.promanager.core.rng.RngStateSnapshot
import com.kaiser.promanager.core.season.AdvanceOptions
import com.kaiser.promanager.core.season.SeasonProgression
import kotlin.math.roundToInt

/**
 * Máquina de estados da criação de carreira.
 *
 * Contrato de todos os comandos: entrada inválida ou fora de etapa devolve
 * [CareerCreationResult.Failure] com motivo em PT-BR e **não muta nada** —
 * o rascunho recebido continua sendo o estado válido. Comando válido devolve
 * um rascunho novo na etapa seguinte. Voltar preserva o preenchido; trocar de
 * clube limpa as respostas da entrevista (elas são daquele presidente),
 * manter o mesmo clube as preserva.
 *
 * A confirmação é o único comando que gera mundo, e gera completo:
 * `SeasonProgression.createWorld` com desenvolvimento e gestão ligados
 * (calendário das 16 competições, finanças derivadas ou declaradas, fornada
 * da base, diretoria/objetivos, comissão técnica, mercado de treinadores) e
 * a entrevista respondida via `ManagementEngine.answerInterview`, com os
 * efeitos reais em confiança/paciência/orçamento/moral e a mensagem do
 * evento na caixa de entrada. As [AdvanceOptions] devolvidas ligam pessoas,
 * finanças, mercado (+IA), desenvolvimento (+scout da IA) e gestão (+staff
 * da IA) para a progressão seguinte: nenhum sistema nasce desligado.
 */
object CareerCreationEngine {

    const val MIN_MANAGER_NAME_LENGTH: Int = 2
    const val MAX_MANAGER_NAME_LENGTH: Int = 40

    // ------------------------------------------------------------ entrada

    /**
     * Valida a entrada inteira antes de qualquer tela: composição das 16
     * competições como `createWorld` exige, bases cobrindo os clubes,
     * contrato declarado para quem tem clube. Problema aqui é erro de
     * pacote/app, não do usuário, e
     * aparece já na abertura do fluxo — não depois da entrevista.
     */
    fun start(input: CareerCreationInput): CareerCreationResult<CareerCreationDraft> {
        validateInput(input)?.let { return CareerCreationResult.Failure(it) }
        return CareerCreationResult.Success(CareerCreationDraft(input = input))
    }

    /**
     * Caminho canônico ponta a ponta: pacote carregado -> composição das
     * competições, nível de academia e ausências declaradas pelo
     * [CanonicalCompetitionMapping], sem quem chama declarar composição.
     * Pacote incompatível devolve erro tipado com todos os problemas.
     */
    fun inputFromLoadedPackageCanonical(
        loaded: LoadedDataPackage,
        careerId: String,
        seed: Long,
        startDate: GameDate,
    ): CareerCreationResult<CareerCreationInput> =
        when (val mapped = CanonicalCompetitionMapping.derive(loaded)) {
            is CanonicalMappingResult.Failure -> CareerCreationResult.Failure(
                CareerCreationError.InvalidInput(
                    mapped.errors.joinToString(" "),
                ),
            )
            is CanonicalMappingResult.Success -> CareerCreationResult.Success(
                inputFromLoadedPackage(
                    loaded = loaded,
                    careerId = careerId,
                    seed = seed,
                    startDate = startDate,
                    leagueMemberships = mapped.composition.leagueMemberships,
                    estadualMemberships =
                        mapped.composition.estadualMemberships,
                    mlsDivisionClubIds =
                        mapped.composition.mlsDivisionClubIds,
                ).copy(
                    academyLevelByClub =
                        mapped.composition.academyLevelByClub,
                    declaredAbsenceCodes =
                        mapped.composition.absences.map { it.code },
                ),
            )
        }

    /**
     * Monta a entrada a partir do pacote de dados carregado: contratos,
     * finanças e nível de academia vêm dos registros do pacote (o que a
     * base imutável não carrega). A composição declarada continua aceita
     * para fixture/teste; o caminho do jogo é
     * [inputFromLoadedPackageCanonical].
     *
     * Saldo inicial vem de `initialCashEur` do registro (derivado por
     * regra registrada na base v1); pacote antigo sem o campo nasce com
     * caixa zero, ausência declarada e nunca inventada aqui.
     * Lealdade/tempo de clube do jogador não existe no pacote v1: nenhum
     * efeito em moral inicial ou risco de saída (ausência declarada pelo
     * mapeamento canônico).
     */
    fun inputFromLoadedPackage(
        loaded: LoadedDataPackage,
        careerId: String,
        seed: Long,
        startDate: GameDate,
        leagueMemberships: Map<CompetitionId, List<ClubId>>,
        estadualMemberships: Map<CompetitionId, List<ClubId>>,
        mlsDivisionClubIds: List<List<ClubId>>,
    ): CareerCreationInput = CareerCreationInput(
        careerId = careerId,
        seed = seed,
        startDate = startDate,
        leagueBases = loaded.leagues,
        clubBases = loaded.clubs,
        playerBases = loaded.players,
        leagueMemberships = leagueMemberships,
        estadualMemberships = estadualMemberships,
        mlsDivisionClubIds = mlsDivisionClubIds,
        contractUntilSeasonYearByPlayer = loaded.playerRecords.mapValues {
            it.value.contractUntilSeasonYear
        },
        initialFinanceByClub = loaded.clubRecords.mapValues { (_, record) ->
            ClubFinanceState(
                transferBudgetEur = record.transferBudgetEur,
                wageBudgetWeeklyEur = record.weeklyWageBudgetEur,
                sponsorWeeklyIncomeEur = record.sponsorWeeklyIncomeEur,
                ticketPriceEur = record.ticketPriceEur,
                operatingCostWeeklyEur = record.operatingCostWeeklyEur,
            )
        },
        initialBalanceEurByClub = loaded.clubRecords
            .filterValues { it.initialCashEur > 0L }
            .mapValues { it.value.initialCashEur },
        academyLevelByClub = loaded.clubRecords
            .filterValues { it.academyLevel in 1..5 }
            .mapValues { it.value.academyLevel },
    )

    // ------------------------------------------------------- leitura p/ UI

    /** As 8 ligas jogáveis com o resumo de cada clube, para a tela de escolha. */
    fun leagueChoices(input: CareerCreationInput): List<LeagueChoice> =
        CompetitionDefinitions.LEAGUES.map { definition ->
            LeagueChoice(
                competitionId = definition.id,
                name = definition.name,
                countryCode = definition.countryCode,
                clubs = input.leagueMemberships[definition.id].orEmpty()
                    .mapNotNull { clubId -> clubSummary(input, clubId) }
                    .sortedWith(
                        compareByDescending<ClubSummary> {
                            it.bestElevenStrengthTenths ?: -1
                        }.thenBy { it.name },
                    ),
            )
        }

    /**
     * Resumo de um clube jogável, ou `null` se ele não existe ou não está
     * numa das 8 ligas. Só leitura derivada da entrada; nada é estimado além
     * da posição esperada, que usa a mesma conta da diretoria.
     */
    fun clubSummary(input: CareerCreationInput, clubId: ClubId): ClubSummary? {
        val base = input.clubBases[clubId] ?: return null
        val leagueId = leagueOf(input, clubId) ?: return null
        val definition = CompetitionDefinitions.byId(leagueId) ?: return null
        val squad = input.playerBases.values.filter { it.clubId == clubId }
        val bestElevenTenths = bestElevenStrengthTenths(input, clubId)
        val peers = input.leagueMemberships[leagueId].orEmpty()
            .filter { it != clubId }
            .mapNotNull { peerId ->
                bestElevenStrengthTenths(input, peerId)?.let { tenths ->
                    (tenths / 10.0).roundToInt()
                }
            }
        val expectedPosition = bestElevenTenths?.let { tenths ->
            BoardEngine.expectedLeaguePosition(
                ownStrength = (tenths / 10.0).roundToInt().coerceIn(1, 99),
                peerStrengths = peers,
                reputation = base.reputation,
                leagueSize = input.leagueMemberships[leagueId].orEmpty().size
                    .coerceAtLeast(2),
            )
        }
        val finance = input.initialFinanceByClub[clubId]
        val wageBill = squad.sumOf { it.weeklyWageEur }
        val wageBudget = finance?.wageBudgetWeeklyEur?.takeIf { it > 0L }
        return ClubSummary(
            clubId = clubId,
            name = base.name,
            shortName = base.shortName,
            leagueCompetitionId = leagueId,
            leagueName = definition.name,
            reputation = base.reputation,
            squadSize = squad.size,
            squadAverageOverallTenths = averageTenths(squad.map { it.overall }),
            bestElevenStrengthTenths = bestElevenTenths,
            averageAgeTenths = averageTenths(squad.map { it.age }),
            wageBillWeeklyEur = wageBill,
            transferBudgetEur = finance?.transferBudgetEur?.takeIf { it > 0L },
            wageBudgetWeeklyEur = wageBudget,
            wageMarginWeeklyEur = wageBudget?.let { it - wageBill },
            expectedLeaguePosition = expectedPosition,
            expectationLabel = expectedPosition?.let { position ->
                expectationLabel(position, definition.expectedClubCount)
            },
            stateChampionshipName = estadualOf(input, clubId)?.let { estadualId ->
                CompetitionDefinitions.byId(estadualId)?.name
            },
            stadiumName = base.stadiumName,
            stadiumCapacity = base.stadiumCapacity,
            primaryColorArgb = base.primaryColorArgb,
            secondaryColorArgb = base.secondaryColorArgb,
        )
    }

    /**
     * Perguntas da entrevista do clube escolhido, do catálogo real do
     * presidente (`BoardEngine.interviewQuestions`), com a pergunta extra do
     * Estadual para clube brasileiro apresentando os participantes. É leitura:
     * pode ser pedida na etapa da entrevista e na de confirmação.
     */
    fun interviewQuestions(
        draft: CareerCreationDraft,
    ): CareerCreationResult<List<BoardInterviewQuestion>> {
        val clubId = draft.selectedClubId
        if (clubId == null ||
            (draft.step != CareerCreationStep.PRESIDENT_INTERVIEW &&
                draft.step != CareerCreationStep.CONFIRMATION)
        ) {
            return CareerCreationResult.Failure(
                CareerCreationError.InvalidTransition(
                    draft.step,
                    "ver as perguntas da entrevista",
                ),
            )
        }
        return CareerCreationResult.Success(
            BoardEngine.interviewQuestions(interviewSetup(draft.input, clubId)),
        )
    }

    // ------------------------------------------------------------ comandos

    /** Etapa do treinador: nome válido + avatar/tema dos catálogos reais. */
    fun submitManagerProfile(
        draft: CareerCreationDraft,
        name: String,
        avatar: ManagerAvatarSelection,
        themeId: String,
    ): CareerCreationResult<CareerCreationDraft> {
        if (draft.step != CareerCreationStep.MANAGER_PROFILE) {
            return invalidTransition(draft, "preencher o treinador")
        }
        val normalizedName = name.trim().replace(Regex("\\s+"), " ")
        validateManagerName(normalizedName)?.let {
            return CareerCreationResult.Failure(it)
        }
        val avatarErrors = ManagerAvatarCatalog.validate(avatar)
        if (avatarErrors.isNotEmpty()) {
            return CareerCreationResult.Failure(
                CareerCreationError.InvalidAvatar(avatarErrors),
            )
        }
        if (VisualThemes.byId(themeId) == null) {
            return CareerCreationResult.Failure(
                CareerCreationError.UnknownTheme(themeId),
            )
        }
        return CareerCreationResult.Success(
            draft.copy(
                step = CareerCreationStep.CLUB_SELECTION,
                managerName = normalizedName,
                avatar = avatar,
                themeId = themeId,
            ),
        )
    }

    /**
     * Etapa de escolha: só clube de uma das 8 ligas jogáveis. Trocar de
     * clube limpa as respostas da entrevista; repetir o mesmo as mantém.
     */
    fun selectClub(
        draft: CareerCreationDraft,
        clubId: ClubId,
    ): CareerCreationResult<CareerCreationDraft> {
        if (draft.step != CareerCreationStep.CLUB_SELECTION) {
            return invalidTransition(draft, "escolher o clube")
        }
        val base = draft.input.clubBases[clubId]
            ?: return CareerCreationResult.Failure(
                CareerCreationError.ClubNotFound(clubId),
            )
        if (leagueOf(draft.input, clubId) == null) {
            return CareerCreationResult.Failure(
                CareerCreationError.ClubNotPlayable(clubId, base.name),
            )
        }
        val sameClub = draft.selectedClubId == clubId
        return CareerCreationResult.Success(
            draft.copy(
                step = CareerCreationStep.PRESIDENT_INTERVIEW,
                selectedClubId = clubId,
                interviewAnswers = if (sameClub) {
                    draft.interviewAnswers
                } else {
                    emptyMap()
                },
            ),
        )
    }

    /**
     * Etapa da entrevista: todas as perguntas respondidas com opções reais.
     * As respostas só ganham efeito na confirmação, pelo motor de gestão —
     * aqui elas são validadas e guardadas no rascunho.
     */
    fun submitInterviewAnswers(
        draft: CareerCreationDraft,
        answers: Map<String, String>,
    ): CareerCreationResult<CareerCreationDraft> {
        if (draft.step != CareerCreationStep.PRESIDENT_INTERVIEW) {
            return invalidTransition(draft, "responder à entrevista")
        }
        val clubId = draft.selectedClubId
            ?: return invalidTransition(draft, "responder à entrevista")
        val questions = BoardEngine.interviewQuestions(
            interviewSetup(draft.input, clubId),
        )
        val questionIds = questions.map { it.id }.toSet()
        val unknownQuestion = answers.keys.filter { it !in questionIds }
            .sorted().firstOrNull()
        if (unknownQuestion != null) {
            return CareerCreationResult.Failure(
                CareerCreationError.InterviewUnknownQuestion(unknownQuestion),
            )
        }
        val missing = questions.map { it.id }.filter { it !in answers }
        if (missing.isNotEmpty()) {
            return CareerCreationResult.Failure(
                CareerCreationError.InterviewIncomplete(missing),
            )
        }
        for (question in questions) {
            val optionId = answers.getValue(question.id)
            if (question.options.none { it.id == optionId }) {
                return CareerCreationResult.Failure(
                    CareerCreationError.InterviewUnknownOption(
                        question.id,
                        optionId,
                    ),
                )
            }
        }
        return CareerCreationResult.Success(
            draft.copy(
                step = CareerCreationStep.CONFIRMATION,
                interviewAnswers = answers.toMap(),
            ),
        )
    }

    /**
     * Volta uma etapa sem perder o preenchido. Da primeira etapa não há para
     * onde voltar; de concluída também não.
     */
    fun back(
        draft: CareerCreationDraft,
    ): CareerCreationResult<CareerCreationDraft> {
        val previous = when (draft.step) {
            CareerCreationStep.MANAGER_PROFILE,
            CareerCreationStep.COMPLETED,
            -> return invalidTransition(draft, "voltar de etapa")
            CareerCreationStep.CLUB_SELECTION ->
                CareerCreationStep.MANAGER_PROFILE
            CareerCreationStep.PRESIDENT_INTERVIEW ->
                CareerCreationStep.CLUB_SELECTION
            CareerCreationStep.CONFIRMATION ->
                CareerCreationStep.PRESIDENT_INTERVIEW
        }
        return CareerCreationResult.Success(draft.copy(step = previous))
    }

    /**
     * Confirmação: gera o mundo inicial completo com todos os sistemas
     * ligados e aplica a entrevista pelo motor de gestão. Falha em qualquer
     * ponto devolve erro tipado e nenhum mundo pela metade.
     */
    fun confirm(
        draft: CareerCreationDraft,
    ): CareerCreationResult<CreatedCareer> {
        if (draft.step != CareerCreationStep.CONFIRMATION) {
            return invalidTransition(draft, "confirmar a criação da carreira")
        }
        val profile = draft.profile
            ?: return invalidTransition(draft, "confirmar a criação da carreira")
        val clubId = draft.selectedClubId
            ?: return invalidTransition(draft, "confirmar a criação da carreira")
        val input = draft.input

        val world = try {
            SeasonProgression.createWorld(
                career = initialCareerState(input, profile, clubId),
                currentDate = input.startDate,
                leagueMemberships = input.leagueMemberships,
                estadualMemberships = input.estadualMemberships,
                mlsDivisionClubIds = input.mlsDivisionClubIds,
                playerAges = input.playerBases.mapValues { it.value.age },
                clubBases = input.clubBases,
                playerBases = input.playerBases,
                leagueBases = input.leagueBases,
                developmentEnabled = true,
                managementEnabled = true,
            )
        } catch (failure: IllegalArgumentException) {
            return CareerCreationResult.Failure(
                CareerCreationError.WorldCreationFailed(
                    failure.message ?: "entrada recusada pelo núcleo",
                ),
            )
        }

        val context = ManagementContext(
            date = input.startDate,
            competitions = world.competitions,
            leagueMemberships = input.leagueMemberships,
            estadualMemberships = input.estadualMemberships,
            clubBases = input.clubBases,
            playerBases = input.playerBases + world.career.generatedPlayers,
            playerAges = world.playerAges,
        )
        val answered = ManagementEngine.answerInterview(
            career = world.career,
            context = context,
            clubId = clubId,
            answers = draft.interviewAnswers,
        )
        val (careerAfterInterview, interviewDetail) = when (answered) {
            is ManagementCommandResult.Failure -> return CareerCreationResult.Failure(
                CareerCreationError.InterviewFailed(answered.error.message),
            )
            is ManagementCommandResult.Success -> answered.career to answered.detail
        }
        val finalWorld = world.copy(career = careerAfterInterview)
        return CareerCreationResult.Success(
            CreatedCareer(
                profile = profile,
                clubId = clubId,
                world = finalWorld,
                advanceOptions = AdvanceOptions(
                    playerBases = input.playerBases,
                    clubBases = input.clubBases,
                    leagueBases = input.leagueBases,
                    peopleEnabled = true,
                    financeEnabled = true,
                    marketEnabled = true,
                    aiMarketEnabled = true,
                    developmentEnabled = true,
                    aiScoutingEnabled = true,
                    managementEnabled = true,
                    aiStaffEnabled = true,
                    retirementEnabled = true,
                ),
                interviewDetail = interviewDetail,
                boardObjectives = careerAfterInterview.management.boards[clubId]
                    ?.objectives.orEmpty(),
                completedDraft = draft.copy(step = CareerCreationStep.COMPLETED),
            ),
        )
    }

    // ------------------------------------------------------------- internos

    private fun invalidTransition(
        draft: CareerCreationDraft,
        actionLabel: String,
    ): CareerCreationResult.Failure = CareerCreationResult.Failure(
        CareerCreationError.InvalidTransition(draft.step, actionLabel),
    )

    private fun validateManagerName(name: String): CareerCreationError? = when {
        name.isEmpty() -> CareerCreationError.InvalidManagerName(
            "Informe o nome do treinador.",
        )
        name.length < MIN_MANAGER_NAME_LENGTH ->
            CareerCreationError.InvalidManagerName(
                "Nome do treinador muito curto: use pelo menos " +
                    "$MIN_MANAGER_NAME_LENGTH caracteres.",
            )
        name.length > MAX_MANAGER_NAME_LENGTH ->
            CareerCreationError.InvalidManagerName(
                "Nome do treinador muito longo: use no máximo " +
                    "$MAX_MANAGER_NAME_LENGTH caracteres.",
            )
        name.none { it.isLetter() } -> CareerCreationError.InvalidManagerName(
            "Nome do treinador precisa ter pelo menos uma letra.",
        )
        name.any { it.isISOControl() } -> CareerCreationError.InvalidManagerName(
            "Nome do treinador contém caracteres inválidos.",
        )
        else -> null
    }

    private fun validateInput(input: CareerCreationInput): CareerCreationError? {
        fun invalid(detail: String) = CareerCreationError.InvalidInput(detail)
        if (input.careerId.isBlank()) {
            return invalid("A carreira precisa de um identificador (careerId vazio).")
        }
        val leagueIds = CompetitionDefinitions.LEAGUES.map { it.id }.toSet()
        if (input.leagueMemberships.keys != leagueIds) {
            return invalid(
                "A composição precisa das 8 ligas jogáveis; vieram " +
                    "${input.leagueMemberships.size} competições de liga.",
            )
        }
        val estadualIds = CompetitionDefinitions.ESTADUAIS.map { it.id }.toSet()
        if (input.estadualMemberships.keys != estadualIds) {
            return invalid(
                "A composição precisa dos 8 Estaduais; vieram " +
                    "${input.estadualMemberships.size} competições estaduais.",
            )
        }
        val leagueClubs = mutableListOf<ClubId>()
        for (definition in CompetitionDefinitions.LEAGUES) {
            val clubs = input.leagueMemberships.getValue(definition.id)
            if (clubs.size != definition.expectedClubCount) {
                return invalid(
                    "${definition.name} espera ${definition.expectedClubCount} " +
                        "clubes, vieram ${clubs.size}.",
                )
            }
            if (clubs.size != clubs.distinct().size) {
                return invalid("${definition.name} tem clube duplicado na composição.")
            }
            leagueClubs += clubs
        }
        if (leagueClubs.size != leagueClubs.distinct().size) {
            return invalid("Há clube em mais de uma liga na composição.")
        }
        for (definition in CompetitionDefinitions.ESTADUAIS) {
            val clubs = input.estadualMemberships.getValue(definition.id)
            if (clubs.size != definition.expectedClubCount) {
                return invalid(
                    "${definition.name} espera ${definition.expectedClubCount} " +
                        "clubes, vieram ${clubs.size}.",
                )
            }
            if (clubs.size != clubs.distinct().size) {
                return invalid("${definition.name} tem clube duplicado na composição.")
            }
        }
        if (input.mlsDivisionClubIds.size != 5 ||
            input.mlsDivisionClubIds.any { it.size != 6 }
        ) {
            return invalid("A MLS precisa de 5 divisões de 6 clubes.")
        }
        if (input.mlsDivisionClubIds.flatten().toSet() !=
            input.leagueMemberships.getValue(CompetitionDefinitions.MLS.id).toSet()
        ) {
            return invalid("As divisões da MLS não fecham os clubes da liga.")
        }
        val competitionClubs = (leagueClubs +
            input.estadualMemberships.values.flatten()).distinct()
        for (clubId in competitionClubs) {
            if (clubId !in input.clubBases) {
                return invalid(
                    "Clube ${clubId.value} da composição não existe na base de clubes.",
                )
            }
        }
        for ((clubId, base) in input.clubBases) {
            if (base.id != clubId) {
                return invalid("Base de clubes com chave divergente do ID do clube.")
            }
            if (base.leagueId !in input.leagueBases) {
                return invalid(
                    "Clube ${base.name} aponta para liga fora da base de ligas.",
                )
            }
        }
        for ((playerId, base) in input.playerBases) {
            if (base.id != playerId) {
                return invalid("Base de jogadores com chave divergente do ID do jogador.")
            }
            val clubId = base.clubId
            if (clubId != null && clubId !in input.clubBases) {
                return invalid(
                    "Jogador ${base.name} aponta para clube fora da base de clubes.",
                )
            }
            if (clubId != null) {
                val contractYear = input.contractUntilSeasonYearByPlayer[playerId]
                    ?: return invalid(
                        "Jogador ${base.name} tem clube, mas nenhum contrato " +
                            "declarado na entrada.",
                    )
                if (contractYear !in 2000..2100) {
                    return invalid(
                        "Contrato de ${base.name} com ano final inválido: $contractYear.",
                    )
                }
            }
        }
        if (input.contractUntilSeasonYearByPlayer.keys.any {
                it !in input.playerBases
            }
        ) {
            return invalid("Há contrato declarado para jogador fora da base.")
        }
        if (input.initialFinanceByClub.keys.any { it !in input.clubBases } ||
            input.initialBalanceEurByClub.keys.any { it !in input.clubBases }
        ) {
            return invalid("Há finanças/saldo declarados para clube fora da base.")
        }
        if (input.academyLevelByClub.keys.any { it !in input.clubBases }) {
            return invalid("Há nível de academia declarado para clube fora da base.")
        }
        if (input.academyLevelByClub.values.any { it !in 1..5 }) {
            return invalid("Nível de academia declarado fora de 1..5.")
        }
        val squadSizes = input.playerBases.values
            .mapNotNull { it.clubId }
            .groupingBy { it }
            .eachCount()
        for (clubId in competitionClubs) {
            val squadSize = squadSizes[clubId] ?: 0
            if (squadSize < 11) {
                return invalid(
                    "Clube ${input.clubBases.getValue(clubId).name} tem só " +
                        "$squadSize jogadores: não monta um time.",
                )
            }
        }
        return null
    }

    /**
     * Estado inicial da carreira a partir das bases: overall/potencial da
     * base, contrato declarado, papel no elenco derivado da hierarquia de
     * overall do clube (regra de nascimento documentada, igual para todos).
     */
    private fun initialCareerState(
        input: CareerCreationInput,
        profile: ManagerProfile,
        clubId: ClubId,
    ): CareerState {
        val players = LinkedHashMap<PlayerId, PlayerCareerState>()
        val byClub = input.playerBases.values.groupBy { it.clubId }
        for ((ownerClubId, squad) in byClub) {
            val ranked = squad.sortedWith(
                compareByDescending<PlayerBase> {
                    it.overall
                }.thenBy { it.id.value },
            )
            for ((index, base) in ranked.withIndex()) {
                players[base.id] = PlayerCareerState(
                    playerId = base.id,
                    clubId = ownerClubId,
                    currentOverall = base.overall,
                    currentPotential = base.potential,
                    contract = if (ownerClubId == null) {
                        null
                    } else {
                        ContractState(
                            untilSeasonYear = input
                                .contractUntilSeasonYearByPlayer
                                .getValue(base.id),
                            weeklyWageEur = base.weeklyWageEur,
                        )
                    },
                    squadRole = initialSquadRole(rank = index + 1, age = base.age),
                )
            }
        }
        val seasonYear = if (input.startDate.month >= 7) {
            input.startDate.year + 1
        } else {
            input.startDate.year
        }
        return CareerState(
            careerId = input.careerId,
            managerName = profile.name,
            managerAvatar = profile.avatar.encode(),
            managerThemeId = profile.themeId,
            currentClubId = clubId,
            seasonYear = seasonYear,
            currentDayIndex = 0,
            players = players,
            clubs = input.clubBases.keys.associateWith { id ->
                ClubCareerState(
                    clubId = id,
                    balanceEur = input.initialBalanceEurByClub[id] ?: 0L,
                    finance = input.initialFinanceByClub[id] ?: ClubFinanceState(),
                )
            },
            rng = RngStateSnapshot(seed = input.seed),
            // Academia declarada no pacote semeia a estrutura da base junto
            // da reputação (REGRA_ACADEMIA_DO_PACOTE); initializeDevelopment
            // nunca sobrescreve clube já configurado, e clube sem declaração
            // deriva da reputação como antes.
            development = DevelopmentState(
                clubs = input.academyLevelByClub.mapValues { (id, level) ->
                    AcademyEngine.developmentForPackage(
                        clubId = id,
                        reputation = input.clubBases[id]?.reputation ?: 50,
                        academyLevel = level,
                    )
                },
            ),
        )
    }

    /**
     * Papel inicial pela posição na hierarquia de overall do elenco:
     * 1-3 peça-chave, 4-14 titular, 15-20 rotação, resto reserva — exceto
     * jovem de até 18 anos fora dos 20 primeiros, que nasce na base.
     */
    private fun initialSquadRole(rank: Int, age: Int): SquadRole = when {
        rank <= 3 -> SquadRole.KEY_PLAYER
        rank <= 14 -> SquadRole.FIRST_TEAM
        rank <= 20 -> SquadRole.ROTATION
        age <= 18 -> SquadRole.YOUTH
        else -> SquadRole.BACKUP
    }

    /**
     * Preparação da entrevista para leitura/validação das respostas. O
     * catálogo de perguntas e opções é o do motor da diretoria; os efeitos
     * reais (orçamento em euros pela receita do clube, objetivo estadual com
     * prazo do calendário) são aplicados na confirmação pelo motor de gestão,
     * que reconstrói a preparação a partir do mundo criado.
     */
    private fun interviewSetup(
        input: CareerCreationInput,
        clubId: ClubId,
    ): BoardInterviewSetup {
        val estadualId = estadualOf(input, clubId)
        val stateInterview = estadualId?.let { id ->
            val participants = input.estadualMemberships[id].orEmpty()
            if (participants.size < 2) {
                null
            } else {
                BoardStateChampionshipInterview(
                    competitionId = id,
                    competitionName = CompetitionDefinitions.byId(id)?.name
                        ?: "Estadual",
                    participantNames = participants.map { participantId ->
                        input.clubBases[participantId]?.name
                            ?: "clube ${participantId.value}"
                    },
                    deadlineEpochDay = GameDate(
                        input.startDate.year + 1,
                        4,
                        30,
                    ).epochDay,
                )
            }
        }
        return BoardInterviewSetup(
            clubName = input.clubBases[clubId]?.name ?: "clube ${clubId.value}",
            stateChampionship = stateInterview,
        )
    }

    private fun leagueOf(
        input: CareerCreationInput,
        clubId: ClubId,
    ): CompetitionId? = input.leagueMemberships.entries
        .filter { clubId in it.value }
        .minByOrNull { it.key.value }
        ?.key

    private fun estadualOf(
        input: CareerCreationInput,
        clubId: ClubId,
    ): CompetitionId? = input.estadualMemberships.entries
        .filter { clubId in it.value }
        .minByOrNull { it.key.value }
        ?.key

    private fun bestElevenStrengthTenths(
        input: CareerCreationInput,
        clubId: ClubId,
    ): Int? {
        val topEleven = input.playerBases.values
            .filter { it.clubId == clubId }
            .map { it.overall }
            .sortedDescending()
            .take(11)
        if (topEleven.size < 11) return null
        return averageTenths(topEleven)
    }

    private fun averageTenths(values: List<Int>): Int? =
        if (values.isEmpty()) {
            null
        } else {
            (values.sum().toDouble() * 10.0 / values.size).roundToInt()
        }

    private fun expectationLabel(position: Int, leagueSize: Int): String = when {
        position <= 1 -> "brigar pelo título"
        position <= 4 -> "brigar na parte de cima da tabela"
        position <= leagueSize / 2 -> "terminar na metade de cima da tabela"
        position <= leagueSize - 3 -> "temporada tranquila no meio da tabela"
        else -> "evitar a parte de baixo da tabela"
    }
}
