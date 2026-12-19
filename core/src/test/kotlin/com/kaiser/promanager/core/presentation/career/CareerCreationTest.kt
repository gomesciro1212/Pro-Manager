package com.kaiser.promanager.core.presentation.career

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.BoardInterviewStatus
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.VisualThemes
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import com.kaiser.promanager.core.season.SeasonProgression
import com.kaiser.promanager.core.season.WorldMatchEngineResultProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fluxo de criação de carreira: máquina de estados validada, resumo honesto,
 * entrevista do presidente (com variação brasileira) e mundo inicial
 * completo e jogável, com todos os sistemas ligados.
 */
class CareerCreationTest {

    private val fixture = CareerCreationFixture

    private fun <T> success(result: CareerCreationResult<T>): T =
        fixture.success(result)

    private fun failure(result: CareerCreationResult<*>): CareerCreationError =
        when (result) {
            is CareerCreationResult.Failure -> result.error
            is CareerCreationResult.Success ->
                throw AssertionError("esperava falha, veio sucesso")
        }

    @Test
    fun `fluxo completo gera mundo jogavel com sistemas ligados`() {
        val created = fixture.createdEnglish
        val world = created.world
        val career = world.career
        val clubId = fixture.englishClubId

        assertEquals(clubId, created.clubId)
        assertEquals(clubId, career.currentClubId)
        assertEquals("Kaiser", career.managerName)
        assertEquals(ManagerAvatarCatalog.defaultSelection, created.profile.avatar)
        assertEquals(VisualThemes.default.id, created.profile.themeId)
        // Avatar/tema persistem na carreira e sobrevivem ao save v6.
        assertEquals(created.profile.avatar.encode(), career.managerAvatar)
        assertEquals(created.profile.themeId, career.managerThemeId)
        val decoded = SaveCodec.decode(SaveCodec.encodeWorld(world))
        assertTrue(decoded is SaveDecodeResult.Success)
        val reloaded = (decoded as SaveDecodeResult.Success).world!!.career
        assertEquals(career.managerAvatar, reloaded.managerAvatar)
        assertEquals(career.managerThemeId, reloaded.managerThemeId)
        assertEquals(
            CareerCreationStep.COMPLETED,
            created.completedDraft.step,
        )
        assertEquals(GameDate(2026, 7, 1), world.currentDate)
        assertEquals(16, world.competitions.size)
        assertTrue(world.competitions.values.all { it.matches.isNotEmpty() })

        // Todos os sistemas ligados nas opções de progressão devolvidas.
        val options = created.advanceOptions
        assertTrue(options.peopleEnabled)
        assertTrue(options.financeEnabled)
        assertTrue(options.marketEnabled)
        assertTrue(options.aiMarketEnabled)
        assertTrue(options.developmentEnabled)
        assertTrue(options.aiScoutingEnabled)
        assertTrue(options.managementEnabled)
        assertTrue(options.aiStaffEnabled)

        // Gestão inicializada: diretoria das 8 ligas, staff, histórico.
        val management = career.management
        assertTrue(management.isInitialized)
        assertEquals(170, management.boards.size)
        assertTrue(management.staff.members.isNotEmpty())
        assertEquals(clubId, management.managerMarket?.userClubId)
        assertNotNull(management.managerHistory)

        // Entrevista respondida com efeito real e objetivo de liga vigente.
        val board = management.boards.getValue(clubId)
        assertEquals(BoardInterviewStatus.COMPLETED, board.interview.status)
        assertEquals(10, board.interview.answers.size)
        assertTrue(
            created.boardObjectives.any {
                it.kind == BoardObjectiveKind.LEAGUE_POSITION
            },
        )
        assertEquals(
            board.confidence,
            career.clubs.getValue(clubId).boardConfidence,
        )
        // A entrevista virou mensagem de evento real na caixa de entrada.
        assertTrue(
            management.inbox.messages.any {
                it.priority == MessagePriority.HIGH && !it.read
            },
        )

        // Desenvolvimento ligado: estrutura por clube e fornada na criação.
        assertEquals(career.clubs.size, career.development.clubs.size)
        assertTrue(career.generatedPlayers.isNotEmpty())
        assertTrue(
            career.generatedPlayers.keys.all { it in world.playerAges },
        )

        // Finanças do clube: orçamento declarado preservado, folha coerente.
        val finance = career.clubs.getValue(clubId).finance
        assertTrue(finance.transferBudgetEur > 0L)
        assertTrue(finance.wageBudgetWeeklyEur > 0L)
        // Mercado nasce vazio: nenhuma movimentação inventada.
        assertTrue(career.market.history.isEmpty())
        assertTrue(career.market.negotiations.isEmpty())
    }

    @Test
    fun `mundo criado avanca com partidas treino e mercado ligados`() {
        val created = fixture.createdEnglish
        val advanced = SeasonProgression.advanceTo(
            created.world,
            GameDate(2026, 8, 31),
            WorldMatchEngineResultProvider(fixture.input.playerBases),
            created.advanceOptions,
        ).world

        assertEquals(GameDate(2026, 8, 31), advanced.currentDate)
        val championship = advanced.competitions
            .getValue(CompetitionDefinitions.CHAMPIONSHIP.id)
        assertTrue(championship.matches.any { it.isPlayed })
        // Treino do auxiliar preparado para os clubes na progressão.
        assertTrue(advanced.career.development.trainingPlans.isNotEmpty())
        // Saldo fecha com o ledger: nenhum euro fora dele.
        val ledgerByClub = advanced.career.financeLedger
            .groupBy { it.clubId }
        for ((clubId, entries) in ledgerByClub) {
            val opening = fixture.input.initialBalanceEurByClub[clubId] ?: 0L
            assertEquals(
                opening + entries.sumOf { it.amountEur },
                advanced.career.clubs.getValue(clubId).balanceEur,
            )
        }
    }

    @Test
    fun `entrevista brasileira tem pergunta do estadual e cria objetivo`() {
        val draft = fixture.draftAtInterview(fixture.brazilianClubId)
        val questions = success(CareerCreationEngine.interviewQuestions(draft))
        assertEquals(11, questions.size)
        val estadualQuestion = questions.first { it.id == "state_championship" }
        // Participantes reais do Estadual apresentados na pergunta.
        val estadualId = fixture.input.estadualMemberships.entries
            .first { fixture.brazilianClubId in it.value }
            .key
        for (participantId in fixture.input.estadualMemberships
            .getValue(estadualId)) {
            val name = fixture.input.clubBases.getValue(participantId).name
            assertTrue(
                "participante $name fora da pergunta: ${estadualQuestion.prompt}",
                estadualQuestion.prompt.contains(name),
            )
        }

        val created = fixture.createdBrazilian
        val board = created.world.career.management.boards
            .getValue(fixture.brazilianClubId)
        assertEquals(BoardInterviewStatus.COMPLETED, board.interview.status)
        assertEquals(11, board.interview.answers.size)
        assertTrue(
            created.boardObjectives.any {
                it.kind == BoardObjectiveKind.STATE_CHAMPIONSHIP &&
                    it.competitionId == estadualId
            },
        )
    }

    @Test
    fun `entrevista inglesa nao tem pergunta de estadual`() {
        val draft = fixture.draftAtInterview(fixture.englishClubId)
        val questions = success(CareerCreationEngine.interviewQuestions(draft))
        assertEquals(10, questions.size)
        assertTrue(questions.none { it.id == "state_championship" })
    }

    @Test
    fun `resumo do clube e coerente com os dados reais`() {
        val input = fixture.input
        val clubId = fixture.englishClubId
        val summary = CareerCreationEngine.clubSummary(input, clubId)
        assertNotNull(summary)
        summary!!

        val squad = input.playerBases.values.filter { it.clubId == clubId }
        assertEquals(squad.size, summary.squadSize)
        assertEquals(78, summary.reputation)
        assertEquals(
            CompetitionDefinitions.CHAMPIONSHIP.id,
            summary.leagueCompetitionId,
        )
        assertEquals("Championship", summary.leagueName)
        val expectedBestElevenTenths = squad.map { it.overall }
            .sortedDescending()
            .take(11)
            .let { top -> (top.sum() * 10 + top.size / 2) / top.size }
        assertEquals(expectedBestElevenTenths, summary.bestElevenStrengthTenths)
        assertEquals(
            squad.sumOf { it.weeklyWageEur },
            summary.wageBillWeeklyEur,
        )
        // Orçamento/folha declarados na entrada aparecem como declarados.
        assertEquals(12_000_000L, summary.transferBudgetEur)
        assertEquals(400_000L, summary.wageBudgetWeeklyEur)
        assertEquals(
            400_000L - summary.wageBillWeeklyEur,
            summary.wageMarginWeeklyEur,
        )
        assertNotNull(summary.expectedLeaguePosition)
        assertTrue(summary.expectedLeaguePosition!! in 1..24)
        assertNotNull(summary.expectationLabel)
        assertNull(summary.stateChampionshipName)

        // Clube sem finanças declaradas: ausência explícita, não inventado.
        val otherClubId = input.leagueMemberships
            .getValue(CompetitionDefinitions.CHAMPIONSHIP.id)
            .first { it != clubId }
        val otherSummary = CareerCreationEngine.clubSummary(input, otherClubId)!!
        assertNull(otherSummary.transferBudgetEur)
        assertNull(otherSummary.wageBudgetWeeklyEur)
        assertNull(otherSummary.wageMarginWeeklyEur)
        assertTrue(otherSummary.wageBillWeeklyEur > 0L)

        // Brasileiro mostra o Estadual que disputa.
        val brazilianSummary = CareerCreationEngine
            .clubSummary(input, fixture.brazilianClubId)!!
        assertNotNull(brazilianSummary.stateChampionshipName)
        assertEquals("Brasileirão", brazilianSummary.leagueName)

        // Inexistente e só-Estadual não têm resumo de clube jogável.
        assertNull(CareerCreationEngine.clubSummary(input, ClubId(999_999L)))
        assertNull(
            CareerCreationEngine.clubSummary(input, fixture.estadualOnlyClubId),
        )

        // As 8 ligas vêm completas para a tela de escolha.
        val choices = CareerCreationEngine.leagueChoices(input)
        assertEquals(8, choices.size)
        for (choice in choices) {
            val definition = CompetitionDefinitions.byId(choice.competitionId)!!
            assertEquals(definition.expectedClubCount, choice.clubs.size)
        }
    }

    @Test
    fun `transicoes invalidas nao mutam o rascunho`() {
        val started = success(CareerCreationEngine.start(fixture.input))

        // Pular etapas é recusado e o rascunho segue intacto e utilizável.
        assertTrue(
            failure(
                CareerCreationEngine.selectClub(started, fixture.englishClubId),
            ) is CareerCreationError.InvalidTransition,
        )
        assertTrue(
            failure(CareerCreationEngine.confirm(started))
                is CareerCreationError.InvalidTransition,
        )
        assertTrue(
            failure(CareerCreationEngine.back(started))
                is CareerCreationError.InvalidTransition,
        )
        assertEquals(CareerCreationStep.MANAGER_PROFILE, started.step)
        assertNull(started.managerName)

        val profile = success(
            CareerCreationEngine.submitManagerProfile(
                started,
                "Kaiser",
                ManagerAvatarCatalog.defaultSelection,
                VisualThemes.default.id,
            ),
        )
        // Repetir a etapa anterior sem voltar é inválido.
        assertTrue(
            failure(
                CareerCreationEngine.submitManagerProfile(
                    profile,
                    "Outro",
                    ManagerAvatarCatalog.defaultSelection.copy(outfitId = "outfit-club-tracksuit"),
                    VisualThemes.all[1].id,
                ),
            ) is CareerCreationError.InvalidTransition,
        )
        assertEquals("Kaiser", profile.managerName)

        // Confirmar antes da entrevista é inválido; nada é gerado.
        val atInterview = success(
            CareerCreationEngine.selectClub(profile, fixture.englishClubId),
        )
        assertTrue(
            failure(CareerCreationEngine.confirm(atInterview))
                is CareerCreationError.InvalidTransition,
        )
        assertEquals(CareerCreationStep.PRESIDENT_INTERVIEW, atInterview.step)

        // Depois de concluída, nenhum comando é aceito no rascunho final.
        val completed = fixture.createdEnglish.completedDraft
        assertTrue(
            failure(CareerCreationEngine.confirm(completed))
                is CareerCreationError.InvalidTransition,
        )
        assertTrue(
            failure(CareerCreationEngine.back(completed))
                is CareerCreationError.InvalidTransition,
        )
    }

    @Test
    fun `nome avatar e tema invalidos sao recusados com motivo`() {
        val started = success(CareerCreationEngine.start(fixture.input))

        for (badName in listOf("", "   ", "K", "12345", "a".repeat(41))) {
            val error = failure(
                CareerCreationEngine.submitManagerProfile(
                    started,
                    badName,
                    ManagerAvatarCatalog.defaultSelection,
                    VisualThemes.default.id,
                ),
            )
            assertTrue(
                "nome '$badName' deveria falhar: ${error.message}",
                error is CareerCreationError.InvalidManagerName,
            )
            assertTrue(error.message.isNotBlank())
        }
        assertTrue(
            failure(
                CareerCreationEngine.submitManagerProfile(
                    started,
                    "Kaiser",
                    ManagerAvatarCatalog.defaultSelection.copy(skinToneId = "skin-que-nao-existe"),
                    VisualThemes.default.id,
                ),
            ) is CareerCreationError.InvalidAvatar,
        )
        assertTrue(
            failure(
                CareerCreationEngine.submitManagerProfile(
                    started,
                    "Kaiser",
                    ManagerAvatarCatalog.defaultSelection,
                    "tema-que-nao-existe",
                ),
            ) is CareerCreationError.UnknownTheme,
        )
        // Nome é normalizado (espaços) sem perder o preenchido.
        val profile = success(
            CareerCreationEngine.submitManagerProfile(
                started,
                "  Kaiser   Soccer ",
                ManagerAvatarCatalog.defaultSelection.copy(outfitId = "outfit-club-tracksuit"),
                VisualThemes.all[7].id,
            ),
        )
        assertEquals("Kaiser Soccer", profile.managerName)
    }

    @Test
    fun `clube inexistente ou nao jogavel e recusado`() {
        val started = success(CareerCreationEngine.start(fixture.input))
        val profile = success(
            CareerCreationEngine.submitManagerProfile(
                started,
                "Kaiser",
                ManagerAvatarCatalog.defaultSelection,
                VisualThemes.default.id,
            ),
        )
        assertTrue(
            failure(CareerCreationEngine.selectClub(profile, ClubId(999_999L)))
                is CareerCreationError.ClubNotFound,
        )
        val notPlayable = failure(
            CareerCreationEngine.selectClub(profile, fixture.estadualOnlyClubId),
        )
        assertTrue(notPlayable is CareerCreationError.ClubNotPlayable)
        assertTrue(notPlayable.message.contains("8 ligas jogáveis"))
        assertEquals(CareerCreationStep.CLUB_SELECTION, profile.step)
        assertNull(profile.selectedClubId)
    }

    @Test
    fun `entrevista incompleta ou invalida e recusada sem avancar`() {
        val draft = fixture.draftAtInterview(fixture.englishClubId)
        val answers = fixture.answersFor(fixture.englishClubId)

        val incomplete = failure(
            CareerCreationEngine.submitInterviewAnswers(
                draft,
                answers - answers.keys.first(),
            ),
        )
        assertTrue(incomplete is CareerCreationError.InterviewIncomplete)
        assertEquals(
            1,
            (incomplete as CareerCreationError.InterviewIncomplete)
                .missingQuestionIds.size,
        )

        assertTrue(
            failure(
                CareerCreationEngine.submitInterviewAnswers(
                    draft,
                    answers + ("pergunta-inventada" to "x"),
                ),
            ) is CareerCreationError.InterviewUnknownQuestion,
        )
        val firstQuestion = answers.keys.first()
        assertTrue(
            failure(
                CareerCreationEngine.submitInterviewAnswers(
                    draft,
                    answers + (firstQuestion to "opcao-inventada"),
                ),
            ) is CareerCreationError.InterviewUnknownOption,
        )
        assertEquals(CareerCreationStep.PRESIDENT_INTERVIEW, draft.step)
        assertTrue(draft.interviewAnswers.isEmpty())
    }

    @Test
    fun `voltar preserva preenchido e trocar de clube limpa entrevista`() {
        val draft = fixture.draftAtInterview(fixture.englishClubId)
        val answers = fixture.answersFor(fixture.englishClubId)
        val answered = success(
            CareerCreationEngine.submitInterviewAnswers(draft, answers),
        )

        // Confirmação -> entrevista -> clube: tudo continua preenchido.
        val backToInterview = success(CareerCreationEngine.back(answered))
        assertEquals(answers, backToInterview.interviewAnswers)
        val backToClub = success(CareerCreationEngine.back(backToInterview))
        assertEquals(fixture.englishClubId, backToClub.selectedClubId)
        assertEquals("Kaiser", backToClub.managerName)

        // Reselecionar o mesmo clube mantém as respostas.
        val sameClub = success(
            CareerCreationEngine.selectClub(backToClub, fixture.englishClubId),
        )
        assertEquals(answers, sameClub.interviewAnswers)

        // Trocar de clube limpa as respostas (outro presidente, outra conversa).
        val backAgain = success(CareerCreationEngine.back(sameClub))
        val otherClub = fixture.input.leagueMemberships
            .getValue(CompetitionDefinitions.CHAMPIONSHIP.id)
            .first { it != fixture.englishClubId }
        val switched = success(
            CareerCreationEngine.selectClub(backAgain, otherClub),
        )
        assertEquals(otherClub, switched.selectedClubId)
        assertTrue(switched.interviewAnswers.isEmpty())

        // Voltar até o treinador mantém perfil para edição.
        val backToProfile = success(
            CareerCreationEngine.back(
                success(CareerCreationEngine.back(switched)),
            ),
        )
        assertEquals(CareerCreationStep.MANAGER_PROFILE, backToProfile.step)
        assertEquals("Kaiser", backToProfile.managerName)
        assertEquals(ManagerAvatarCatalog.defaultSelection, backToProfile.avatar)
        assertEquals(VisualThemes.default.id, backToProfile.themeId)
    }

    @Test
    fun `entrada invalida e recusada na abertura do fluxo`() {
        val input = fixture.input

        val missingLeague = failure(
            CareerCreationEngine.start(
                input.copy(
                    leagueMemberships = input.leagueMemberships -
                        CompetitionDefinitions.MLS.id,
                ),
            ),
        )
        assertTrue(missingLeague is CareerCreationError.InvalidInput)
        assertTrue(missingLeague.message.contains("8 ligas"))

        val missingContract = failure(
            CareerCreationEngine.start(
                input.copy(
                    contractUntilSeasonYearByPlayer =
                        input.contractUntilSeasonYearByPlayer -
                            input.contractUntilSeasonYearByPlayer.keys.first(),
                ),
            ),
        )
        assertTrue(missingContract is CareerCreationError.InvalidInput)
        assertTrue(missingContract.message.contains("contrato"))
    }
}
