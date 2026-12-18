package com.kaiser.promanager.core.presentation.readmodel

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.data.DataPackage
import com.kaiser.promanager.core.data.LeagueRecord
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.InboxMessage
import com.kaiser.promanager.core.model.InboxState
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.JobObjective
import com.kaiser.promanager.core.model.JobOffer
import com.kaiser.promanager.core.model.MessageDecision
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessageDecisionOption
import com.kaiser.promanager.core.model.MessageEffect
import com.kaiser.promanager.core.model.MessageEffectKind
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.PlayerKnowledgeState
import com.kaiser.promanager.core.presentation.career.CareerCreationFixture
import com.kaiser.promanager.core.season.SeasonWorldState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Navegação e telas como leitura do estado real: badge só nasce de fato
 * do mundo, ausência é declarada e jogador alheio só aparece com overall
 * exato + estimativa do scout.
 */
class ScreenReadModelsTest {

    private val fixture = CareerCreationFixture

    private fun context(world: SeasonWorldState): ReadModelContext =
        ReadModelContext(
            world = world,
            clubBases = fixture.input.clubBases,
            playerBases = fixture.input.playerBases,
            leagueBases = fixture.input.leagueBases,
        )

    @Test
    fun `drawer agrupado destino inicial painel e detalhe por destino`() {
        val navigation = NavigationModel.from(fixture.createdEnglish.world)

        assertEquals(ScreenDestination.HOME, navigation.initialDestination)
        assertEquals(ScreenDestination.HOME, navigation.selected)
        assertEquals(DetailPanelKind.NONE, navigation.detailPanel)
        assertEquals(
            listOf(
                DrawerGroup.DAILY,
                DrawerGroup.TEAM,
                DrawerGroup.MARKET,
                DrawerGroup.CLUB,
            ),
            navigation.sections.map { it.group },
        )
        assertEquals(
            ScreenDestination.values().toList().toSet(),
            navigation.sections.flatMap { it.entries }
                .map { it.destination }
                .toSet(),
        )
        assertEquals(
            DetailPanelKind.PLAYER_PROFILE,
            navigation.select(ScreenDestination.SQUAD).detailPanel,
        )
        assertEquals(
            DetailPanelKind.NEGOTIATION,
            navigation.select(ScreenDestination.MARKET).detailPanel,
        )
    }

    @Test
    fun `sem fato real nenhum badge aparece`() {
        val navigation = NavigationModel.from(fixture.createdEnglish.world)

        val badges = navigation.sections.flatMap { it.entries }
            .flatMap { it.badges }
        assertTrue("badges inesperados: $badges", badges.isEmpty())
    }

    @Test
    fun `badges derivam de mensagem decisao lesao negociacao proposta e objetivo`() {
        val world = fixture.createdEnglish.world
        val career = world.career
        val clubId = fixture.englishClubId
        val today = world.currentDate.epochDay
        val ownPlayerId = career.players.values
            .first { it.clubId == clubId }
            .playerId
        val otherClubId = career.clubs.keys.first { it != clubId }
        val targetPlayerId = career.players.values
            .first { it.clubId == otherClubId }
            .playerId

        val urgent = InboxMessage(
            sourceKey = "test:urgent",
            sourceKind = MessageSourceKind.BOARD,
            title = "Urgente",
            body = "Corpo",
            createdEpochDay = today,
            expiresEpochDay = today + 7,
            priority = MessagePriority.URGENT,
            read = false,
            decision = MessageDecision(
                kind = MessageDecisionKind.BOARD_RESPONSE,
                options = listOf(
                    MessageDecisionOption(
                        id = "a",
                        label = "Aceitar",
                        effects = listOf(
                            MessageEffect(
                                MessageEffectKind.BOARD_CONFIDENCE, 1,
                                clubId = clubId,
                            ),
                        ),
                    ),
                    MessageDecisionOption(
                        id = "b",
                        label = "Recusar",
                        effects = listOf(
                            MessageEffect(
                                MessageEffectKind.BOARD_CONFIDENCE, -1,
                                clubId = clubId,
                            ),
                        ),
                    ),
                ),
                expiresEpochDay = today + 3,
            ),
        )
        val board = career.management.boards.getValue(clubId)
        val riskyBoard = board.copy(
            objectives = board.objectives.mapIndexed { index, objective ->
                if (index == 0) {
                    objective.copy(deadlineEpochDay = today + 10)
                } else {
                    objective
                }
            },
        )
        val market = career.management.managerMarket!!
        val offer = JobOffer(
            id = "offer-test",
            clubId = otherClubId,
            clubName = "Outro clube",
            offeredEpochDay = today,
            expiresEpochDay = today + 5,
            weeklySalaryEur = 10_000L,
            contractYears = 2,
            objective = JobObjective.MID_TABLE,
            objectiveSummary = "Meio de tabela",
            clubReputation = 50,
        )
        val negotiation = NegotiationState(
            id = 999_001L,
            kind = NegotiationKind.TRANSFER,
            playerId = targetPlayerId,
            buyerClubId = clubId,
            sellerClubId = otherClubId,
            status = NegotiationStatus.OPEN,
            terms = NegotiationTerms(
                feeEur = 1_000_000L,
                upfrontEur = 1_000_000L,
                weeklyWageEur = 20_000L,
                contractYears = 3,
            ),
            openedEpochDay = today,
            expiresEpochDay = today + 2,
            lastOfferFromClubId = clubId,
        )
        val mutated = world.copy(
            career = career.copy(
                players = career.players + (
                    ownPlayerId to career.players.getValue(ownPlayerId).copy(
                        injury = InjuryState(
                            type = "lesão muscular",
                            daysRemaining = 14,
                            cause = "carga",
                        ),
                    )
                    ),
                market = career.market.copy(
                    negotiations = career.market.negotiations + negotiation,
                ),
                management = career.management.copy(
                    boards = career.management.boards + (clubId to riskyBoard),
                    inbox = InboxState(
                        messages = career.management.inbox.messages + urgent,
                    ),
                    managerMarket = market.copy(
                        // Proposta pendente só existe para clube vago:
                        // demite o treinador da CPU do clube alvo.
                        clubs = market.clubs.map { employment ->
                            if (employment.clubId == otherClubId) {
                                employment.copy(
                                    managerId = null,
                                    vacancySinceEpochDay = today,
                                    lastManagerChangeEpochDay = today,
                                )
                            } else {
                                employment
                            }
                        },
                        cpuManagers = market.cpuManagers.map { cpu ->
                            if (cpu.currentClubId == otherClubId) {
                                cpu.copy(
                                    currentClubId = null,
                                    unemployedSinceEpochDay = today,
                                )
                            } else {
                                cpu
                            }
                        },
                        userOffers = market.userOffers + offer,
                    ),
                ),
            ),
        )

        val navigation = NavigationModel.from(mutated)
        fun kinds(destination: ScreenDestination): Set<BadgeKind> =
            navigation.badgesFor(destination).map { it.kind }.toSet()

        assertEquals(
            setOf(BadgeKind.URGENT_MESSAGE, BadgeKind.PENDING_DECISION),
            kinds(ScreenDestination.MESSAGES),
        )
        assertEquals(
            setOf(BadgeKind.INJURED_PLAYER),
            kinds(ScreenDestination.SQUAD),
        )
        assertEquals(
            setOf(BadgeKind.EXPIRING_NEGOTIATION),
            kinds(ScreenDestination.MARKET),
        )
        assertEquals(
            setOf(BadgeKind.EXPIRING_JOB_OFFER),
            kinds(ScreenDestination.MANAGER_HISTORY),
        )
        assertEquals(
            setOf(BadgeKind.OBJECTIVE_AT_RISK),
            kinds(ScreenDestination.BOARD),
        )
        assertTrue(
            navigation.sections.flatMap { it.entries }
                .flatMap { it.badges }
                .all { it.count >= 1 },
        )
    }

    @Test
    fun `mensagem expoe ids das opcoes de decisao pareados com rotulos`() {
        val world = fixture.createdEnglish.world
        val today = world.currentDate.epochDay
        val pending = InboxMessage(
            sourceKey = "test:decision-ids",
            sourceKind = MessageSourceKind.BOARD,
            title = "Decida",
            body = "Corpo",
            createdEpochDay = today,
            expiresEpochDay = today + 7,
            priority = MessagePriority.URGENT,
            read = false,
            decision = MessageDecision(
                kind = MessageDecisionKind.BOARD_RESPONSE,
                options = listOf(
                    MessageDecisionOption(
                        id = "aceitar-meta",
                        label = "Aceitar a meta",
                        effects = listOf(
                            MessageEffect(
                                MessageEffectKind.BOARD_CONFIDENCE, 1,
                                clubId = fixture.englishClubId,
                            ),
                        ),
                    ),
                    MessageDecisionOption(
                        id = "recusar-meta",
                        label = "Recusar a meta",
                        effects = listOf(
                            MessageEffect(
                                MessageEffectKind.BOARD_CONFIDENCE, -1,
                                clubId = fixture.englishClubId,
                            ),
                        ),
                    ),
                ),
                expiresEpochDay = today + 3,
            ),
        )
        val mutated = world.copy(
            career = world.career.copy(
                management = world.career.management.copy(
                    inbox = InboxState(
                        messages = world.career.management.inbox.messages + pending,
                    ),
                ),
            ),
        )

        val screen = ScreenReadModelBuilder.messages(context(mutated))
        val rows = (screen.messages as ScreenContent.Available).value
        val row = rows.first { it.sourceKey == "test:decision-ids" }

        // Ids na ordem das opções: é o que decideInbox(sourceKey, optionId) consome.
        assertEquals(
            listOf(
                MessageDecisionOptionRow("aceitar-meta", "Aceitar a meta"),
                MessageDecisionOptionRow("recusar-meta", "Recusar a meta"),
            ),
            row.decisionOptions,
        )
        assertEquals(
            listOf("Aceitar a meta", "Recusar a meta"),
            row.decisionOptionLabels,
        )
        // Sem decisão pendente, nenhuma opção vaza.
        assertTrue(
            rows.filter { it.pendingDecisionKind == null }
                .all { it.decisionOptions.isEmpty() && it.decisionOptionLabels.isEmpty() },
        )
    }

    @Test
    fun `telas do mundo criado sao coerentes com o estado`() {
        val world = fixture.createdEnglish.world
        val ctx = context(world)
        val clubId = fixture.englishClubId

        val calendar = ScreenReadModelBuilder.calendar(ctx)
        assertEquals(clubId, calendar.club?.clubId)
        val upcoming = calendar.upcoming as ScreenContent.Available
        assertTrue(upcoming.value.isNotEmpty())
        assertTrue(upcoming.value.all { it.date >= world.currentDate })
        assertTrue(upcoming.value.all { it.homeGoals == null })
        assertTrue(calendar.results is ScreenContent.Absent)

        val table = ScreenReadModelBuilder.table(ctx)
        assertEquals(CompetitionDefinitions.CHAMPIONSHIP.id, table.competitionId)
        val rows = (table.rows as ScreenContent.Available).value
        assertEquals(24, rows.size)
        assertEquals((1..24).toList(), rows.map { it.position })
        assertEquals(
            rows.first { it.club.isUserClub }.position,
            table.userPosition,
        )
        // Championship: 2 acessos diretos, playoff 3º-6º, sem rebaixamento.
        assertEquals(TableZone.PROMOTION, rows[0].zone)
        assertEquals(TableZone.PLAYOFF, rows[2].zone)
        assertTrue(rows.none { it.zone == TableZone.RELEGATION })

        val academy = ScreenReadModelBuilder.academy(ctx)
        assertNotNull(academy.academyLevel)
        val youth = (academy.youth as ScreenContent.Available).value
        assertTrue(youth.isNotEmpty())
        assertTrue(
            youth.all {
                it.estimatedPotential.high >= it.estimatedPotential.low
            },
        )

        val training = ScreenReadModelBuilder.training(ctx)
        // Plano só existe se o estado já o preparou; sem plano, ausência.
        assertEquals(
            world.career.development.trainingPlans.containsKey(clubId),
            training.plan is ScreenContent.Available,
        )
        assertTrue(training.lastReport is ScreenContent.Absent)

        val finances = ScreenReadModelBuilder.finances(ctx)
        val view = (finances.finances as ScreenContent.Available).value
        assertEquals(
            world.career.clubs.getValue(clubId).balanceEur,
            view.balanceEur,
        )
        assertEquals(
            view.wageBudgetWeeklyEur - view.currentWeeklyWageBillEur,
            view.wageMarginWeeklyEur,
        )

        val board = ScreenReadModelBuilder.board(ctx)
        val boardView = (board.board as ScreenContent.Available).value
        assertEquals(
            world.career.management.boards.getValue(clubId).confidence,
            boardView.confidence,
        )
        assertTrue(boardView.objectives.isNotEmpty())

        val staff = ScreenReadModelBuilder.staff(ctx)
        val members = (staff.members as ScreenContent.Available).value
        assertTrue(members.isNotEmpty())
        assertEquals(
            members.sumOf { it.weeklyWageEur },
            staff.totalWeeklyWageEur,
        )

        val messages = ScreenReadModelBuilder.messages(ctx)
        assertEquals(
            world.career.management.inbox.unreadCount,
            messages.unreadCount,
        )
        assertTrue(messages.messages is ScreenContent.Available)

        val history = ScreenReadModelBuilder.managerHistory(ctx)
        val historyView = (history.history as ScreenContent.Available).value
        assertEquals(clubId, historyView.currentClub?.clubId)
        assertTrue(history.pendingOffers is ScreenContent.Absent)

        val scouting = ScreenReadModelBuilder.scouting(ctx)
        assertEquals(clubId, scouting.club?.clubId)
    }

    @Test
    fun `sem clube as telas declaram ausencia em vez de placeholder`() {
        val world = fixture.createdEnglish.world
        val unemployed = world.copy(
            career = world.career.copy(currentClubId = null),
        )
        val ctx = context(unemployed)

        assertTrue(
            ScreenReadModelBuilder.calendar(ctx).upcoming
                is ScreenContent.Absent,
        )
        assertTrue(
            ScreenReadModelBuilder.table(ctx).rows is ScreenContent.Absent,
        )
        assertTrue(
            ScreenReadModelBuilder.scouting(ctx).scouts
                is ScreenContent.Absent,
        )
        assertTrue(
            ScreenReadModelBuilder.academy(ctx).youth
                is ScreenContent.Absent,
        )
        assertTrue(
            ScreenReadModelBuilder.training(ctx).plan
                is ScreenContent.Absent,
        )
        assertTrue(
            ScreenReadModelBuilder.finances(ctx).finances
                is ScreenContent.Absent,
        )
        assertTrue(
            ScreenReadModelBuilder.board(ctx).board is ScreenContent.Absent,
        )
        assertTrue(
            ScreenReadModelBuilder.staff(ctx).members
                is ScreenContent.Absent,
        )
        val market = ScreenReadModelBuilder.market(ctx)
        assertTrue(market.negotiations is ScreenContent.Absent)
        assertTrue(market.shortlist is ScreenContent.Absent)
        // Busca pública continua existindo sem clube: só informação pública.
        assertTrue(market.search is ScreenContent.Available)
    }

    @Test
    fun `ausencias pontuais sao explicitas`() {
        val world = fixture.createdEnglish.world
        val emptyInbox = world.copy(
            career = world.career.copy(
                management = world.career.management.copy(
                    inbox = InboxState(),
                ),
            ),
        )
        val messages = ScreenReadModelBuilder.messages(context(emptyInbox))
        assertEquals(0, messages.unreadCount)
        val absent = messages.messages as ScreenContent.Absent
        assertTrue(absent.reasonPt.isNotBlank())

        val unknownTable = ScreenReadModelBuilder.table(
            context(world),
            competitionId = CompetitionId(999_999L),
        )
        assertTrue(unknownTable.rows is ScreenContent.Absent)
        assertNull(unknownTable.userPosition)
    }

    @Test
    fun `mercado sem observacao mostra so overall exato e informacao publica`() {
        val world = fixture.createdEnglish.world
        val market = ScreenReadModelBuilder.market(context(world), limit = 20)
        val rows = (market.search as ScreenContent.Available).value

        assertTrue(rows.isNotEmpty())
        assertTrue(rows.none { it.public.clubId == fixture.englishClubId })
        for (row in rows) {
            assertNull(row.estimate)
            assertNotNull(row.estimateAbsencePt)
            assertEquals(
                world.career.players.getValue(row.public.playerId)
                    .currentOverall,
                row.public.overall,
            )
        }
        // O tipo público não carrega potencial nem atributos verdadeiros.
        val publicFields = rows.first().public.javaClass.declaredFields
            .map { it.name }
            .toSet()
        assertFalse("potential" in publicFields)
        assertFalse("attributes" in publicFields)
        assertFalse("currentPotential" in publicFields)
    }

    @Test
    fun `com conhecimento do scout a estimativa aparece em faixa`() {
        val world = fixture.createdEnglish.world
        val career = world.career
        val clubId = fixture.englishClubId
        val target = career.players.values
            .filter { it.clubId != null && it.clubId != clubId }
            .maxByOrNull { it.currentOverall }!!
        val knowledge = PlayerKnowledgeState(
            clubId = clubId,
            playerId = target.playerId,
            knowledgeMilli = 600,
            observations = 6,
            lastObservedEpochDay = world.currentDate.epochDay,
            estimatedPotential = EstimateRange(78, 86),
            estimatedAttributes = mapOf(
                "finishing" to EstimateRange(70, 80),
            ),
            confidence = 60,
        )
        val mutated = world.copy(
            career = career.copy(
                development = career.development.copy(
                    scouting = career.development.scouting.copy(
                        knowledge = career.development.scouting.knowledge +
                            (knowledge.key to knowledge),
                    ),
                ),
            ),
        )

        val market = ScreenReadModelBuilder.market(
            context(mutated),
            limit = 50,
        )
        val rows = (market.search as ScreenContent.Available).value
        val row = rows.firstOrNull { it.public.playerId == target.playerId }
        assertNotNull("alvo observado deveria estar na busca", row)
        val estimate = row!!.estimate
        assertNotNull(estimate)
        assertNull(row.estimateAbsencePt)
        assertEquals(target.currentOverall, estimate!!.overall)
        assertTrue(estimate.estimatedPotential.width >= 2)
        assertTrue(estimate.knowledgeMilli > 0)
        // Os demais continuam sem estimativa: conhecimento é por jogador.
        assertTrue(
            rows.filter { it.public.playerId != target.playerId }
                .all { it.estimate == null },
        )
    }

    @Test
    fun `configuracoes trazem temas avatar e slots sem inventar escolha`() {
        val world = fixture.createdEnglish.world
        val settings = ScreenReadModelBuilder.settings(
            context(world),
            slots = emptyList(),
        )

        assertEquals(8, settings.availableThemes.size)
        assertNotNull(settings.selectedTheme)
        assertNotNull(settings.selectedAvatar)
        assertEquals(
            com.kaiser.promanager.core.presentation.theme.AvatarAxis.values().toList()
                .toSet(),
            settings.avatarOptionsByAxis.keys,
        )
        assertTrue(settings.avatarOptionsByAxis.values.all { it.isNotEmpty() })
        assertTrue(settings.slots.isEmpty())

        val migrated = world.copy(
            career = world.career.copy(
                managerAvatar = null,
                managerThemeId = null,
            ),
        )
        val migratedSettings = ScreenReadModelBuilder.settings(
            context(migrated),
            slots = emptyList(),
        )
        assertNull(migratedSettings.selectedTheme)
        assertNull(migratedSettings.selectedAvatar)
        assertEquals(8, migratedSettings.availableThemes.size)
    }

    @Test
    fun `editor resume o pacote sem esconder contagens`() {
        val dataPackage = DataPackage(
            schemaVersion = 1,
            contentVersion = 1,
            packageId = "test",
            season = "2026/27",
            changelog = listOf("base inicial"),
            retiredPlayerIds = listOf("aposentado"),
            squadExceptions = emptyList(),
            leagues = listOf(
                LeagueRecord(
                    id = "liga",
                    name = "Liga",
                    countryCode = "ENG",
                    countryName = "Inglaterra",
                    tier = 1,
                    totalRounds = 38,
                    clubIds = listOf("clube"),
                ),
            ),
            clubs = emptyList(),
            players = emptyList(),
            checksumSha256 = "0".repeat(64),
        )

        val editor = EditorScreen.from(dataPackage)
        assertEquals(0, editor.clubCount)
        assertEquals(0, editor.playerCount)
        assertEquals(0, editor.freeAgentCount)
        assertEquals(1, editor.retiredPlayerCount)
        val leagues = (editor.leagues as ScreenContent.Available).value
        assertEquals(1, leagues.size)
        assertEquals(1, leagues.first().clubCount)
        assertEquals(0, leagues.first().playerCount)
    }
}
