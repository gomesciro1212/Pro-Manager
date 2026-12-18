package com.kaiser.promanager.core.presentation.career

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.InboxMessage
import com.kaiser.promanager.core.model.InboxState
import com.kaiser.promanager.core.model.MessageDecision
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessageDecisionOption
import com.kaiser.promanager.core.model.MessageEffect
import com.kaiser.promanager.core.model.MessageEffectKind
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.TransferRecord
import com.kaiser.promanager.core.season.MatchOutcome
import com.kaiser.promanager.core.season.SeasonWorldState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Painel principal como leitura do estado real: próximo jogo do calendário,
 * tabela completa da liga, mensagens/alertas coerentes e movimentações —
 * com ausência honesta representada como estado vazio explícito.
 */
class HomeDashboardTest {

    private val fixture = CareerCreationFixture

    private fun dashboard(world: SeasonWorldState): HomeDashboard =
        HomeDashboardModel.from(
            world = world,
            clubBases = fixture.input.clubBases,
            playerBases = fixture.input.playerBases,
        )

    @Test
    fun `painel inicial coerente com clube calendario tabela e caixa`() {
        val created = fixture.createdEnglish
        val world = created.world
        val clubId = fixture.englishClubId
        val panel = dashboard(world)

        assertEquals(world.currentDate, panel.date)
        assertEquals(clubId, panel.club?.clubId)
        assertEquals(
            fixture.input.clubBases.getValue(clubId).name,
            panel.club?.name,
        )

        // Próximo jogo é o primeiro jogo real do clube no calendário.
        val expectedNext = world.competitions.values
            .flatMap { it.matches }
            .filter { match ->
                !match.isPlayed &&
                    match.date >= world.currentDate &&
                    (match.homeClubId == clubId || match.awayClubId == clubId)
            }
            .minWithOrNull(
                compareBy({ it.date }, { it.competitionId.value }, { it.id }),
            )
        assertNotNull(expectedNext)
        val nextSection = panel.nextMatch
        assertTrue(nextSection is DashboardNextMatchSection.Scheduled)
        val next = (nextSection as DashboardNextMatchSection.Scheduled).match
        assertEquals(expectedNext!!.id, next.matchId)
        assertEquals(expectedNext.date, next.date)
        assertEquals(expectedNext.homeClubId, next.home.clubId)
        assertEquals(expectedNext.awayClubId, next.away.clubId)
        assertEquals(expectedNext.homeClubId == clubId, next.userIsHome)
        assertEquals(
            world.currentDate.daysUntil(expectedNext.date),
            next.daysUntil,
        )
        // Sem jogo disputado, a forma é ausência explícita dos dois lados.
        assertTrue(next.homeForm is DashboardFormSection.NoneYet)
        assertTrue(next.awayForm is DashboardFormSection.NoneYet)

        // Tabela com todos os clubes da liga, zerada, usuário marcado.
        val tableSection = panel.table
        assertTrue(tableSection is DashboardTableSection.Available)
        val table = tableSection as DashboardTableSection.Available
        assertEquals(CompetitionDefinitions.CHAMPIONSHIP.id, table.competitionId)
        assertEquals("Championship", table.competitionName)
        assertEquals(24, table.rows.size)
        assertEquals(
            fixture.input.leagueMemberships
                .getValue(CompetitionDefinitions.CHAMPIONSHIP.id)
                .toSet(),
            table.rows.map { it.club.clubId }.toSet(),
        )
        assertTrue(table.rows.all { it.played == 0 && it.points == 0 })
        assertEquals((1..24).toList(), table.rows.map { it.position })
        val userRow = table.rows.first { it.isUserClub }
        assertEquals(clubId, userRow.club.clubId)
        assertEquals(userRow.position, table.userPosition)
        assertEquals(1, table.rows.count { it.isUserClub })

        // Caixa coerente com o estado: entrevista não lida, sem decisão.
        val inboxSection = panel.inbox
        assertTrue(inboxSection is DashboardInboxSection.Available)
        val inbox = inboxSection as DashboardInboxSection.Available
        val stateInbox = world.career.management.inbox
        assertEquals(stateInbox.unreadCount, inbox.unreadCount)
        assertTrue(inbox.unreadCount >= 1)
        assertEquals(0, inbox.pendingDecisionCount)
        assertTrue(inbox.highlights.isNotEmpty())
        assertTrue(
            inbox.highlights.all { highlight ->
                stateInbox.messages.any { it.sourceKey == highlight.sourceKey }
            },
        )

        // Mercado vazio no início: estado vazio explícito.
        assertTrue(panel.market is DashboardMarketSection.Empty)
    }

    @Test
    fun `forma recente deriva dos resultados reais do clube`() {
        val created = fixture.createdEnglish
        val world = created.world
        val clubId = fixture.englishClubId
        val championshipId = CompetitionDefinitions.CHAMPIONSHIP.id
        val championship = world.competitions.getValue(championshipId)
        val userMatches = championship.matches
            .filter { it.homeClubId == clubId || it.awayClubId == clubId }
            .sortedBy { it.date }
        // Três primeiros jogos do clube já disputados: vitória, empate, derrota
        // do ponto de vista do usuário, seja ele mandante ou visitante.
        val outcomes = listOf(2 to 0, 1 to 1, 0 to 3)
        val playedIds = userMatches.take(3).map { it.id }.toSet()
        val updatedMatches = championship.matches.map { match ->
            val index = userMatches.indexOfFirst { it.id == match.id }
            if (match.id !in playedIds) {
                match
            } else {
                val (goalsFor, goalsAgainst) = outcomes[index]
                val userHome = match.homeClubId == clubId
                match.copy(
                    outcome = MatchOutcome(
                        homeGoals = if (userHome) goalsFor else goalsAgainst,
                        awayGoals = if (userHome) goalsAgainst else goalsFor,
                    ),
                )
            }
        }
        val worldAfter = world.copy(
            currentDate = userMatches[2].date.plusDays(1),
            competitions = world.competitions +
                (championshipId to championship.copy(matches = updatedMatches)),
        )

        val panel = dashboard(worldAfter)
        val next = (panel.nextMatch as DashboardNextMatchSection.Scheduled).match
        // O próximo jogo passa a ser o quarto do clube no calendário.
        assertEquals(userMatches[3].id, next.matchId)
        val userForm = if (next.userIsHome) next.homeForm else next.awayForm
        assertTrue(userForm is DashboardFormSection.Available)
        val entries = (userForm as DashboardFormSection.Available).entries
        assertEquals(3, entries.size)
        assertEquals(
            listOf(
                DashboardFormResult.WIN,
                DashboardFormResult.DRAW,
                DashboardFormResult.LOSS,
            ),
            entries.map { it.result },
        )
        assertEquals(listOf(2, 1, 0), entries.map { it.goalsFor })
        assertEquals(listOf(0, 1, 3), entries.map { it.goalsAgainst })

        // A tabela reflete os três jogos: 4 pontos para o clube do usuário.
        val table = panel.table as DashboardTableSection.Available
        val userRow = table.rows.first { it.isUserClub }
        assertEquals(3, userRow.played)
        assertEquals(1, userRow.won)
        assertEquals(1, userRow.drawn)
        assertEquals(1, userRow.lost)
        assertEquals(4, userRow.points)
    }

    @Test
    fun `alertas ordenam decisao pendente e contam nao lidas`() {
        val created = fixture.createdEnglish
        val world = created.world
        val clubId = fixture.englishClubId
        val epoch = world.currentDate.epochDay
        val decisionMessage = InboxMessage(
            sourceKey = "teste:decisao:1",
            sourceKind = MessageSourceKind.DECISION,
            title = "Imprensa quer resposta",
            body = "A imprensa aguarda sua resposta sobre o elenco.",
            createdEpochDay = epoch,
            expiresEpochDay = epoch + 7,
            priority = MessagePriority.URGENT,
            read = false,
            clubId = clubId,
            decision = MessageDecision(
                kind = MessageDecisionKind.PRESS_RESPONSE,
                options = listOf(
                    MessageDecisionOption(
                        id = "responder",
                        label = "Responder com calma",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                delta = 2,
                                clubId = clubId,
                            ),
                        ),
                    ),
                    MessageDecisionOption(
                        id = "ignorar",
                        label = "Não comentar",
                        effects = listOf(
                            MessageEffect(
                                kind = MessageEffectKind.CLUB_MORALE,
                                delta = -2,
                                clubId = clubId,
                            ),
                        ),
                    ),
                ),
                expiresEpochDay = epoch + 3,
            ),
        )
        val readMessage = InboxMessage(
            sourceKey = "teste:noticia:1",
            sourceKind = MessageSourceKind.MATCH,
            title = "Notícia já lida",
            body = "Resumo já lido pelo treinador.",
            createdEpochDay = epoch,
            expiresEpochDay = epoch + 7,
            priority = MessagePriority.NORMAL,
            read = true,
            clubId = clubId,
        )
        val worldWithInbox = world.copy(
            career = world.career.copy(
                management = world.career.management.copy(
                    inbox = InboxState(
                        messages = listOf(readMessage, decisionMessage),
                    ),
                ),
            ),
        )

        val inbox = dashboard(worldWithInbox).inbox
            as DashboardInboxSection.Available
        assertEquals(1, inbox.unreadCount)
        assertEquals(1, inbox.pendingDecisionCount)
        assertEquals(1, inbox.urgentUnreadCount)
        // Decisão pendente vem primeiro, mesmo com a outra mensagem na caixa.
        assertEquals("teste:decisao:1", inbox.highlights.first().sourceKey)
        assertEquals(
            MessageDecisionKind.PRESS_RESPONSE,
            inbox.highlights.first().pendingDecisionKind,
        )
        assertNotNull(inbox.highlights.first().decisionExpiresDate)
        assertFalse(inbox.highlights.first().read)
    }

    @Test
    fun `movimentacoes recentes vem do historico do mercado`() {
        val created = fixture.createdEnglish
        val world = created.world
        val clubId = fixture.englishClubId
        val otherClubId = fixture.input.leagueMemberships
            .getValue(CompetitionDefinitions.CHAMPIONSHIP.id)
            .first { it != clubId }
        val boughtPlayer = fixture.input.playerBases.values
            .first { it.clubId == otherClubId }
        val epoch = world.currentDate.epochDay
        val history = listOf(
            TransferRecord(
                epochDay = epoch + 2,
                kind = NegotiationKind.TRANSFER,
                playerId = boughtPlayer.id,
                fromClubId = otherClubId,
                toClubId = clubId,
                feeEur = 5_000_000L,
                weeklyWageEur = 20_000L,
            ),
            TransferRecord(
                epochDay = epoch + 5,
                kind = NegotiationKind.FREE_AGENT,
                playerId = PlayerId(999_001L),
                fromClubId = null,
                toClubId = otherClubId,
                feeEur = 0L,
                weeklyWageEur = 8_000L,
            ),
        )
        val worldWithMarket = world.copy(
            career = world.career.copy(
                market = world.career.market.copy(history = history),
            ),
        )

        val market = dashboard(worldWithMarket).market
            as DashboardMarketSection.Movements
        assertEquals(2, market.entries.size)
        // Mais recente primeiro; agente livre sem clube de origem.
        val latest = market.entries.first()
        assertEquals(NegotiationKind.FREE_AGENT, latest.kind)
        assertNull(latest.fromClub)
        assertEquals(otherClubId, latest.toClub.clubId)
        assertFalse(latest.involvesUserClub)
        // Jogador fora da base: nome ausente, nunca inventado.
        assertNull(latest.playerName)
        val purchase = market.entries[1]
        assertEquals(boughtPlayer.name, purchase.playerName)
        assertEquals(otherClubId, purchase.fromClub?.clubId)
        assertEquals(clubId, purchase.toClub.clubId)
        assertEquals(5_000_000L, purchase.feeEur)
        assertTrue(purchase.involvesUserClub)
    }

    @Test
    fun `ausencias honestas sem clube sem calendario e caixa vazia`() {
        val created = fixture.createdEnglish
        val world = created.world

        // Treinador sem clube: blocos viram ausência explícita.
        val unemployed = world.copy(
            career = world.career.copy(currentClubId = null),
        )
        val unemployedPanel = dashboard(unemployed)
        assertNull(unemployedPanel.club)
        assertTrue(
            unemployedPanel.nextMatch is DashboardNextMatchSection.NoneScheduled,
        )
        assertTrue(unemployedPanel.table is DashboardTableSection.Unavailable)

        // Sem competições agendadas: sem próximo jogo e sem tabela.
        val noCalendar = world.copy(competitions = emptyMap())
        val noCalendarPanel = dashboard(noCalendar)
        val noneScheduled = noCalendarPanel.nextMatch
        assertTrue(noneScheduled is DashboardNextMatchSection.NoneScheduled)
        assertTrue(
            (noneScheduled as DashboardNextMatchSection.NoneScheduled)
                .message.isNotBlank(),
        )
        assertTrue(noCalendarPanel.table is DashboardTableSection.Unavailable)

        // Caixa vazia é estado vazio explícito, não lista inventada.
        val emptyInbox = world.copy(
            career = world.career.copy(
                management = world.career.management.copy(inbox = InboxState()),
            ),
        )
        assertTrue(dashboard(emptyInbox).inbox is DashboardInboxSection.Empty)
        // E o mercado continua vazio no mundo recém-criado.
        assertTrue(dashboard(emptyInbox).market is DashboardMarketSection.Empty)
        assertEquals(
            ClubId(fixture.englishClubId.value),
            dashboard(emptyInbox).club?.clubId,
        )
    }
}
