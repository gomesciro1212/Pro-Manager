package com.kaiser.promanager.core.presentation.career

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.BoardObjective
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubFinanceState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.presentation.theme.AvatarSelectionError
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarSelection
import com.kaiser.promanager.core.season.AdvanceOptions
import com.kaiser.promanager.core.season.SeasonWorldState
import com.kaiser.promanager.core.text.PtBrFormat

/**
 * Modelo do fluxo de criação de carreira (documento-mestre, seções 2, 4 e 8):
 * treinador (nome, avatar, tema) -> liga/clube com resumo honesto ->
 * entrevista do presidente -> confirmação que gera o mundo inicial completo.
 *
 * Este pacote é apresentação no núcleo puro: nenhuma regra de jogo nova mora
 * aqui. A máquina de estados ([CareerCreationEngine]) só valida a ordem e as
 * entradas, e delega a criação do mundo a `SeasonProgression.createWorld`
 * (calendário, finanças, desenvolvimento) e a entrevista a
 * `ManagementEngine.answerInterview` (diretoria, efeitos reais, mensagem).
 *
 * Avatar é a seleção do catálogo real (`ManagerAvatarCatalog`), validada
 * eixo a eixo, e tema é id de um dos 8 temas reais (`VisualThemes`) — sem
 * catálogo injetado nem id opaco. Os dois persistem na carreira
 * (`CareerState.managerAvatar` codificado e `managerThemeId`, save v6).
 */

/** Etapas do fluxo, na ordem em que a UI as apresenta. */
enum class CareerCreationStep {
    MANAGER_PROFILE,
    CLUB_SELECTION,
    PRESIDENT_INTERVIEW,
    CONFIRMATION,
    COMPLETED,
}

/**
 * Tudo o que a criação precisa do pacote de dados e da camada de app.
 *
 * [leagueMemberships]/[estadualMemberships]/[mlsDivisionClubIds] são a
 * composição das competições (quais clubes em qual liga/Estadual/divisão da
 * MLS), derivada do pacote pelo mapeamento canônico
 * (`CanonicalCompetitionMapping`, via
 * [CareerCreationEngine.inputFromLoadedPackageCanonical]) — quem chama não
 * declara composição. A forma declarada continua aceita para fixture/teste.
 *
 * [contractUntilSeasonYearByPlayer] é obrigatório para todo jogador com
 * clube: contrato não é inventado na criação. Quem carrega o pacote usa
 * [CareerCreationEngine.inputFromLoadedPackage], que lê o ano do registro.
 *
 * [initialFinanceByClub] e [initialBalanceEurByClub] são opcionais: sem
 * finanças declaradas, `createWorld` deriva orçamentos de liga/reputação;
 * sem saldo declarado, o clube nasce com caixa zero (visível, sem clamp).
 */
data class CareerCreationInput(
    val careerId: String,
    val seed: Long,
    val startDate: GameDate,
    val leagueBases: Map<LeagueId, LeagueBase>,
    val clubBases: Map<ClubId, ClubBase>,
    val playerBases: Map<PlayerId, PlayerBase>,
    val leagueMemberships: Map<CompetitionId, List<ClubId>>,
    val estadualMemberships: Map<CompetitionId, List<ClubId>>,
    val mlsDivisionClubIds: List<List<ClubId>>,
    val contractUntilSeasonYearByPlayer: Map<PlayerId, Int>,
    val initialFinanceByClub: Map<ClubId, ClubFinanceState> = emptyMap(),
    val initialBalanceEurByClub: Map<ClubId, Long> = emptyMap(),
    /**
     * Nível de academia declarado no pacote por clube (1..5): semeia a
     * estrutura da base na criação junto da reputação
     * (REGRA_ACADEMIA_DO_PACOTE). Clube sem declaração deriva da reputação.
     */
    val academyLevelByClub: Map<ClubId, Int> = emptyMap(),
    /**
     * Códigos de ausência de fonte declarados pelo mapeamento canônico
     * (ex.: divisões da MLS, composição dos Estaduais, lealdade do
     * jogador): a UI pode mostrar a ressalva, nunca escondê-la.
     */
    val declaredAbsenceCodes: List<String> = emptyList(),
)

/** Perfil do treinador como o usuário preencheu (nome já normalizado). */
data class ManagerProfile(
    val name: String,
    val avatar: ManagerAvatarSelection,
    val themeId: String,
)

/**
 * Rascunho imutável da criação. Cada comando válido devolve um rascunho novo;
 * comando inválido devolve erro tipado e o rascunho anterior continua válido
 * e intacto (sem mutação). Voltar de etapa preserva o que já foi preenchido.
 */
data class CareerCreationDraft(
    val input: CareerCreationInput,
    val step: CareerCreationStep = CareerCreationStep.MANAGER_PROFILE,
    val managerName: String? = null,
    val avatar: ManagerAvatarSelection? = null,
    val themeId: String? = null,
    val selectedClubId: ClubId? = null,
    val interviewAnswers: Map<String, String> = emptyMap(),
) {
    /** Perfil completo, quando nome/avatar/tema já foram preenchidos. */
    val profile: ManagerProfile?
        get() {
            val name = managerName ?: return null
            val avatar = avatar ?: return null
            val theme = themeId ?: return null
            return ManagerProfile(name = name, avatar = avatar, themeId = theme)
        }
}

/** Erro tipado da criação, sempre com motivo legível em PT-BR. */
sealed interface CareerCreationError {
    val message: String

    /** Entrada do pacote/composição inválida; nada foi criado. */
    data class InvalidInput(val detail: String) : CareerCreationError {
        override val message: String get() = detail
    }

    data class InvalidManagerName(val detail: String) : CareerCreationError {
        override val message: String get() = detail
    }

    /** Seleção de avatar com opção fora do catálogo, eixo a eixo. */
    data class InvalidAvatar(val errors: List<AvatarSelectionError>) :
        CareerCreationError {
        override val message: String
            get() = "Avatar inválido: " + errors.joinToString("; ") { error ->
                when (error) {
                    is AvatarSelectionError.UnknownOption ->
                        "${error.axis.displayName} desconhecido: '${error.optionId}'"
                }
            } + ". Escolha opções do catálogo."
    }

    data class UnknownTheme(val themeId: String) : CareerCreationError {
        override val message: String
            get() = "Tema desconhecido: '$themeId'. Escolha um dos temas do jogo."
    }

    data class ClubNotFound(val clubId: ClubId) : CareerCreationError {
        override val message: String
            get() = "Clube inexistente na base de dados: ${clubId.value}."
    }

    /** Clube existe, mas não é de uma das 8 ligas jogáveis (ex.: só Estadual). */
    data class ClubNotPlayable(val clubId: ClubId, val clubName: String) :
        CareerCreationError {
        override val message: String
            get() = "$clubName não está em uma das 8 ligas jogáveis e não pode " +
                "ser o clube inicial da carreira."
    }

    /** Comando fora da etapa atual (inclui qualquer comando após concluir). */
    data class InvalidTransition(
        val step: CareerCreationStep,
        val actionLabel: String,
    ) : CareerCreationError {
        override val message: String
            get() = "Não dá para $actionLabel agora: a criação está na etapa " +
                stepLabelPt(step) + "."
    }

    data class InterviewIncomplete(val missingQuestionIds: List<String>) :
        CareerCreationError {
        override val message: String
            get() = "Entrevista incompleta: faltam " +
                PtBrFormat.plural(missingQuestionIds.size, "resposta", "respostas") +
                " ao presidente."
    }

    data class InterviewUnknownQuestion(val questionId: String) :
        CareerCreationError {
        override val message: String
            get() = "Pergunta desconhecida na entrevista: $questionId."
    }

    data class InterviewUnknownOption(
        val questionId: String,
        val optionId: String,
    ) : CareerCreationError {
        override val message: String
            get() = "Resposta desconhecida '$optionId' na pergunta $questionId " +
                "da entrevista."
    }

    /** A entrevista foi recusada pelo motor de gestão na confirmação. */
    data class InterviewFailed(val detail: String) : CareerCreationError {
        override val message: String get() = detail
    }

    /** O mundo inicial não pôde ser gerado a partir da entrada declarada. */
    data class WorldCreationFailed(val detail: String) : CareerCreationError {
        override val message: String
            get() = "Não foi possível gerar o mundo inicial: $detail"
    }
}

internal fun stepLabelPt(step: CareerCreationStep): String = when (step) {
    CareerCreationStep.MANAGER_PROFILE -> "do treinador"
    CareerCreationStep.CLUB_SELECTION -> "de escolha do clube"
    CareerCreationStep.PRESIDENT_INTERVIEW -> "da entrevista com o presidente"
    CareerCreationStep.CONFIRMATION -> "de confirmação"
    CareerCreationStep.COMPLETED -> "concluída"
}

/** Resultado de um comando do fluxo: sucesso com valor novo, ou erro tipado. */
sealed interface CareerCreationResult<out T> {
    data class Success<T>(val value: T) : CareerCreationResult<T>

    data class Failure(val error: CareerCreationError) :
        CareerCreationResult<Nothing>
}

/**
 * Resumo honesto de um clube para a tela de escolha, derivado só dos dados
 * reais da entrada. Campo `null` é ausência declarada (sem orçamento no
 * pacote, elenco curto demais para força de XI), nunca número inventado.
 *
 * Forças em décimos de overall (785 = 78,5) para não perder a fração sem
 * ponto flutuante no modelo.
 */
data class ClubSummary(
    val clubId: ClubId,
    val name: String,
    val shortName: String,
    val leagueCompetitionId: CompetitionId,
    val leagueName: String,
    val reputation: Int,
    val squadSize: Int,
    /** Média de overall do elenco inteiro, em décimos. */
    val squadAverageOverallTenths: Int?,
    /** Média de overall do melhor XI (top 11), em décimos; null se elenco < 11. */
    val bestElevenStrengthTenths: Int?,
    /** Idade média do elenco, em décimos de ano. */
    val averageAgeTenths: Int?,
    /** Folha salarial semanal somada dos salários reais do elenco. */
    val wageBillWeeklyEur: Long,
    /** Orçamento de transferência declarado no pacote; null quando não há. */
    val transferBudgetEur: Long?,
    /** Teto de folha declarado no pacote; null quando não há. */
    val wageBudgetWeeklyEur: Long?,
    /** Margem de folha (teto - folha atual); null sem teto declarado. */
    val wageMarginWeeklyEur: Long?,
    /**
     * Posição esperada na liga pela força relativa aos pares e reputação
     * (`BoardEngine.expectedLeaguePosition`, a mesma conta dos objetivos da
     * diretoria); null quando o elenco não permite medir força.
     */
    val expectedLeaguePosition: Int?,
    /** Leitura em PT-BR da expectativa (ex.: "brigar pelo título"). */
    val expectationLabel: String?,
    /** Estadual do clube brasileiro, quando ele disputa um. */
    val stateChampionshipName: String?,
    val stadiumName: String?,
    val stadiumCapacity: Int?,
    val primaryColorArgb: Int,
    val secondaryColorArgb: Int,
)

/** Liga jogável com seus clubes resumidos, para a tela de escolha. */
data class LeagueChoice(
    val competitionId: CompetitionId,
    val name: String,
    val countryCode: String,
    val clubs: List<ClubSummary>,
)

/**
 * Carreira criada e pronta para jogar: mundo inicial completo (calendário,
 * mercado, finanças, desenvolvimento e gestão ligados), entrevista já
 * respondida com efeitos aplicados e [advanceOptions] com todos os sistemas
 * ligados para a progressão seguinte.
 */
data class CreatedCareer(
    val profile: ManagerProfile,
    val clubId: ClubId,
    val world: SeasonWorldState,
    val advanceOptions: AdvanceOptions,
    /** Detalhe legível da entrevista concluída (do motor de gestão). */
    val interviewDetail: String,
    /** Objetivos-contrato vigentes do clube do usuário após a entrevista. */
    val boardObjectives: List<BoardObjective>,
    /** Rascunho na etapa concluída; nenhum comando novo é aceito nele. */
    val completedDraft: CareerCreationDraft,
)
