package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.CompetitionKind
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.management.ManagementCommandResult
import com.kaiser.promanager.core.management.ManagementEngine
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.presentation.readmodel.MessageRow
import com.kaiser.promanager.core.presentation.readmodel.ReadModelContext
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.presentation.readmodel.ScreenReadModelBuilder
import com.kaiser.promanager.core.presentation.readmodel.TableZone
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.season.SeasonEventType
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.state.CareerCommandOutcome
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/**
 * Calendário, Tabela e Mensagens transportados do Pro Manager antigo
 * (itens 12-15 do relatório de playtest), adaptados ao horizontal:
 * agenda com modos Lista/Mês, timeline, legenda e resumo; tabela com
 * navegação entre ligas e abas Tabela/Calendário/Gols/Assistências;
 * caixa de entrada com filtros, seções não lidas/lidas e detalhe.
 *
 * Dados: read models do núcleo + projeções de leitura do app sobre o
 * mundo (todos os jogos das competições, forma por clube, líderes de
 * gols/assistências da temporada, marcos reais do ledger e prazos de
 * objetivos). Nada é fabricado: marco sem dado no núcleo (janela de
 * transferências, peneira) não aparece como evento inventado.
 */

// ------------------------------------------------------------ projeções

private fun clubNamePm(context: ReadModelContext, clubId: ClubId): String =
    context.clubBases[clubId]?.name
        ?: context.clubBases[clubId]?.shortName
        ?: "Clube sem nome na base"

private fun clubShortPm(context: ReadModelContext, clubId: ClubId): String =
    context.clubBases[clubId]?.shortName
        ?: context.clubBases[clubId]?.name
        ?: "—"

private fun competitionNamePm(competitionId: CompetitionId): String =
    CompetitionDefinitions.byId(competitionId)?.name ?: "Competição"

private fun allMatchesPm(context: ReadModelContext): List<ScheduledMatch> =
    context.world.competitions.values
        .flatMap { it.matches }
        .sortedWith(compareBy<ScheduledMatch> { it.date }.thenBy { it.id })

private fun userMatchesPm(context: ReadModelContext): List<ScheduledMatch> {
    val clubId = context.userClubId ?: return emptyList()
    return allMatchesPm(context).filter {
        it.homeClubId == clubId || it.awayClubId == clubId
    }
}

/** Forma recente (V/E/D) do clube, do jogo mais antigo ao mais novo. */
private fun clubFormPm(
    matches: List<ScheduledMatch>,
    clubId: ClubId,
    limit: Int = 5,
): List<Char> = matches
    .filter { it.isPlayed && (it.homeClubId == clubId || it.awayClubId == clubId) }
    .sortedWith(compareBy<ScheduledMatch> { it.date }.thenBy { it.id })
    .takeLast(limit)
    .map { match ->
        val outcome = match.outcome!!
        val goalsFor = if (match.homeClubId == clubId) {
            outcome.homeGoals
        } else {
            outcome.awayGoals
        }
        val goalsAgainst = if (match.homeClubId == clubId) {
            outcome.awayGoals
        } else {
            outcome.homeGoals
        }
        when {
            goalsFor > goalsAgainst -> 'V'
            goalsFor < goalsAgainst -> 'D'
            else -> 'E'
        }
    }

/** Marco real do calendário: ledger do mundo + prazo de objetivo. */
private data class CalendarEventPm(
    val key: String,
    val date: GameDate,
    val title: String,
    val detail: String,
    val icon: ImageVector,
)

private fun calendarEventsPm(
    context: ReadModelContext,
    holder: AppHolder,
): List<CalendarEventPm> {
    val userClubId = context.userClubId
    val events = mutableListOf<CalendarEventPm>()
    context.world.eventLedger
        .filter { it.type != SeasonEventType.MATCH_PLAYED }
        .filter { it.clubId == null || it.clubId == userClubId }
        .forEach { event ->
            val (title, icon) = when (event.type) {
                SeasonEventType.PLAYOFFS_STARTED ->
                    "Playoffs começaram" to Icons.Filled.EmojiEvents
                SeasonEventType.SEASON_COMPLETED ->
                    "Temporada encerrada" to Icons.Filled.Flag
                SeasonEventType.PRIZE_PAID ->
                    "Premiação paga" to Icons.Filled.Payments
                SeasonEventType.PROMOTION_RELEGATION ->
                    "Acesso e rebaixamento" to Icons.Filled.Flag
                SeasonEventType.ANNUAL_ROLLOVER ->
                    "Virada de temporada" to Icons.Filled.CalendarMonth
                SeasonEventType.CONTRACT_EXPIRED ->
                    "Contrato encerrado" to Icons.Filled.Event
                SeasonEventType.COMPETITION_SCHEDULED ->
                    "Competição agendada" to Icons.Filled.CalendarMonth
                SeasonEventType.MATCH_PLAYED ->
                    "Jogo disputado" to Icons.Filled.SportsSoccer
            }
            val detail = listOfNotNull(
                event.competitionId?.let { competitionNamePm(it) },
                event.detail.ifBlank { null },
                if (event.amountEur != 0L) eur(event.amountEur) else null,
            ).joinToString(" · ")
            events += CalendarEventPm(
                key = "ledger-" + event.key,
                date = event.date,
                title = title,
                detail = detail,
                icon = icon,
            )
        }
    // Prazos reais dos objetivos da diretoria (read model da Diretoria).
    val board = boardObjectivesPm(holder)
    board.forEach { objective ->
        events += CalendarEventPm(
            key = "objective-" + objective.first,
            date = objective.third,
            title = "Prazo de objetivo",
            detail = objective.second,
            icon = Icons.Filled.AccountBalance,
        )
    }
    return events.sortedWith(
        compareBy<CalendarEventPm> { it.date }.thenBy { it.key },
    )
}

/** (id, título, prazo) dos objetivos; vazio sem diretoria inicializada. */
private fun boardObjectivesPm(
    holder: AppHolder,
): List<Triple<String, String, GameDate>> {
    val context = holder.readContext() ?: return emptyList()
    val board = ScreenReadModelBuilder.board(context).board.valueOrNull()
        ?: return emptyList()
    return board.objectives.map {
        Triple(it.objectiveId, it.title, it.deadlineDate)
    }
}

private val monthNamesPm = listOf(
    "janeiro", "fevereiro", "março", "abril", "maio", "junho",
    "julho", "agosto", "setembro", "outubro", "novembro", "dezembro",
)

private fun monthLabelPm(year: Int, month: Int): String =
    monthNamesPm[month - 1].replaceFirstChar { it.uppercase() } + " de " + year

private fun weekdayLabelPm(date: GameDate): String = when (date.dayOfWeek) {
    0 -> "domingo"
    1 -> "segunda-feira"
    2 -> "terça-feira"
    3 -> "quarta-feira"
    4 -> "quinta-feira"
    5 -> "sexta-feira"
    else -> "sábado"
}

private fun stageLabelPm(match: ScheduledMatch): String =
    if (match.stage == MatchStage.PLAYOFF) {
        "playoff · rodada ${match.round}" +
            if (match.leg == 2) " · volta" else ""
    } else {
        "rodada ${match.round}"
    }

// ------------------------------------------------------------- calendário

private enum class CalendarViewPm(val label: String) {
    LIST("Lista"),
    MONTH("Mês"),
}

private enum class CalendarFilterPm(val label: String) {
    ALL("Todas"),
    MATCHES("Jogos"),
    EVENTS("Eventos"),
}

/**
 * Calendário do antigo adaptado (item 12): cabeçalho com navegação de
 * mês e modos Lista/Mês, timeline cronológica com filtros, grade
 * mensal com legenda, painel do dia e resumo (último jogo e próximas
 * competições). O próximo jogo não ocupa a tela (item 13): só abre em
 * tela cheia quando acionado pelo botão ou tocando num jogo futuro.
 */
@Composable
fun CalendarBoardScreen(holder: AppHolder) {
    val context = holder.readContext()
    if (context == null) {
        EmptyState("Sem carreira aberta.")
        return
    }
    val tokens = LocalTokens.current
    val world = context.world
    val userClubId = context.userClubId
    val userMatches = remember(world) { userMatchesPm(context) }
    val allMatches = remember(world) { allMatchesPm(context) }
    val events = remember(world) { calendarEventsPm(context, holder) }
    val today = world.currentDate
    val nextMatch = userMatches.firstOrNull { !it.isPlayed && it.date >= today }
    var fullMatchId by remember(world.career.careerId) {
        mutableStateOf<String?>(null)
    }
    val fullMatch = fullMatchId?.let { id ->
        allMatches.firstOrNull { it.id == id }
    }
    if (fullMatch != null) {
        MatchFullScreenPm(
            holder = holder,
            context = context,
            match = fullMatch,
            isNext = fullMatch.id == nextMatch?.id,
            onBack = { fullMatchId = null },
        )
        return
    }

    // Meses cobertos por jogos do clube e marcos reais, contíguos.
    val months = remember(world) {
        val dates = userMatches.map { it.date } + events.map { it.date } + today
        val first = dates.min()
        val last = dates.max()
        val list = mutableListOf<Pair<Int, Int>>()
        var year = first.year
        var month = first.month
        while (year < last.year || (year == last.year && month <= last.month)) {
            list += year to month
            month += 1
            if (month > 12) {
                month = 1
                year += 1
            }
        }
        list
    }
    var monthIndex by remember(world.career.careerId) {
        mutableStateOf(
            months.indexOf(today.year to today.month).coerceAtLeast(0),
        )
    }
    val safeMonthIndex = monthIndex.coerceIn(0, months.lastIndex)
    val (selYear, selMonth) = months[safeMonthIndex]
    var view by remember { mutableStateOf(CalendarViewPm.LIST) }
    var filter by remember { mutableStateOf(CalendarFilterPm.ALL) }
    var allCompetitions by remember { mutableStateOf(false) }
    var selectedDay by remember(world.career.careerId) {
        mutableStateOf(today)
    }

    val monthMatches = (if (allCompetitions) allMatches else userMatches)
        .filter { it.date.year == selYear && it.date.month == selMonth }
    val monthEvents = events.filter {
        it.date.year == selYear && it.date.month == selMonth
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PmChip(
                label = "‹",
                enabled = safeMonthIndex > 0,
                onClick = { monthIndex = safeMonthIndex - 1 },
            )
            Text(
                monthLabelPm(selYear, selMonth),
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
            )
            PmChip(
                label = "›",
                enabled = safeMonthIndex < months.lastIndex,
                onClick = { monthIndex = safeMonthIndex + 1 },
            )
            PmTabs(
                labels = CalendarViewPm.entries.map { it.label },
                selectedIndex = view.ordinal,
                onSelect = { view = CalendarViewPm.entries[it] },
                modifier = Modifier.weight(1f),
            )
            if (nextMatch != null) {
                PmChip(
                    label = "Próximo jogo",
                    selected = true,
                    onClick = { fullMatchId = nextMatch.id },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CalendarFilterPm.entries.forEach { option ->
                PmChip(
                    label = option.label,
                    selected = filter == option,
                    onClick = { filter = option },
                )
            }
            PmChip(
                label = "Todas as competições",
                selected = allCompetitions,
                onClick = { allCompetitions = !allCompetitions },
            )
        }
        val showMatches = filter != CalendarFilterPm.EVENTS
        val showEvents = filter != CalendarFilterPm.MATCHES
        if (view == CalendarViewPm.LIST) {
            val items = mutableListOf<Pair<GameDate, Any>>()
            if (showMatches) monthMatches.forEach { items += it.date to it }
            if (showEvents) monthEvents.forEach { items += it.date to it }
            items.sortBy { it.first }
            if (items.isEmpty()) {
                EmptyState("Nada neste mês com o filtro atual.")
            } else {
                LazyColumn(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(items, key = { item ->
                        when (val v = item.second) {
                            is ScheduledMatch -> "m-" + v.id
                            is CalendarEventPm -> "e-" + v.key
                            else -> item.first.toString()
                        }
                    }) { item ->
                        when (val v = item.second) {
                            is ScheduledMatch -> MatchRowPm(
                                holder, context, v,
                            ) { fullMatchId = v.id }
                            is CalendarEventPm -> Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        tokens.surface.toComposeColor(),
                                    )
                                    .padding(
                                        horizontal = 12.dp, vertical = 8.dp,
                                    ),
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = v.icon,
                                    contentDescription = null,
                                    tint = tokens.accent.toComposeColor(),
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        v.title,
                                        style = PmType.bodyStrong,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (v.detail.isNotBlank()) {
                                        Text(
                                            v.detail,
                                            style = PmType.meta,
                                            color = tokens.textSecondary
                                                .toComposeColor(),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    PtBrFormat.date(v.date),
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                )
                            }
                            else -> Unit
                        }
                    }
                }
            }
        } else {
            val daysInMonth = when (selMonth) {
                2 -> if ((selYear % 4 == 0 && selYear % 100 != 0) ||
                    selYear % 400 == 0
                ) {
                    29
                } else {
                    28
                }
                4, 6, 9, 11 -> 30
                else -> 31
            }
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    Modifier.weight(1.4f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    (1..daysInMonth).chunked(7).forEach { week ->
                        Row(
                            horizontalArrangement =
                                Arrangement.spacedBy(4.dp),
                        ) {
                            week.forEach { day ->
                                val date = GameDate(selYear, selMonth, day)
                                val hasMatch = monthMatches.any {
                                    it.date == date
                                }
                                val hasEvent = monthEvents.any {
                                    it.date == date
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            when {
                                                date == selectedDay ->
                                                    tokens.accent
                                                        .toComposeColor()
                                                date == today ->
                                                    tokens.surfaceElevated
                                                        .toComposeColor()
                                                else -> tokens.surface
                                                    .toComposeColor()
                                            },
                                        )
                                        .clickable { selectedDay = date },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment =
                                            Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            day.toString(),
                                            style = PmType.bodyStrong,
                                            color = if (
                                                date == selectedDay
                                            ) {
                                                tokens.textOnAccent
                                                    .toComposeColor()
                                            } else {
                                                tokens.textPrimary
                                                    .toComposeColor()
                                            },
                                        )
                                        Text(
                                            when {
                                                hasMatch && hasEvent -> "● ◆"
                                                hasMatch -> "●"
                                                hasEvent -> "◆"
                                                else -> " "
                                            },
                                            style = PmType.meta,
                                            color = if (
                                                date == selectedDay
                                            ) {
                                                tokens.textOnAccent
                                                    .toComposeColor()
                                            } else {
                                                tokens.accent
                                                    .toComposeColor()
                                            },
                                        )
                                    }
                                }
                            }
                            repeat(7 - week.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        weekdayLabelPm(selectedDay) + " · " +
                            PtBrFormat.date(selectedDay),
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                    )
                    val dayMatches = if (showMatches) {
                        monthMatches.filter { it.date == selectedDay }
                    } else {
                        emptyList()
                    }
                    val dayEvents = if (showEvents) {
                        monthEvents.filter { it.date == selectedDay }
                    } else {
                        emptyList()
                    }
                    if (dayMatches.isEmpty() && dayEvents.isEmpty()) {
                        EmptyState("Nada neste dia.")
                    }
                    dayMatches.forEach { match ->
                        MatchRowPm(holder, context, match) {
                            fullMatchId = match.id
                        }
                    }
                    dayEvents.forEach { event ->
                        Text(
                            "◆ " + event.title +
                                if (event.detail.isBlank()) {
                                    ""
                                } else {
                                    " · " + event.detail
                                },
                            style = PmType.body,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                    }
                }
            }
        }
    }
}

private enum class TableTabPm(val label: String) {
    TABLE("Tabela"),
    CALENDAR("Calendário"),
    GOALS("Gols"),
    ASSISTS("Assistências"),
}

/** Tabela no padrão do mockup aprovado: abas + seletor de liga. */
@Composable
fun TableBoardScreen(holder: AppHolder) {
    val context = holder.readContext()
    if (context == null) {
        EmptyState("Sem carreira aberta.")
        return
    }
    val tokens = LocalTokens.current
    val world = context.world
    val competitions = remember(world) {
        world.competitions.values.sortedBy {
            competitionNamePm(it.competitionId)
        }
    }
    if (competitions.isEmpty()) {
        EmptyState("Nenhuma competição agendada nesta carreira.")
        return
    }
    var selectedId by remember(world.career.careerId) {
        mutableStateOf<CompetitionId?>(null)
    }
    val competition = competitions.firstOrNull {
        it.competitionId == selectedId
    } ?: competitions.firstOrNull {
        context.userClubId != null && context.userClubId in it.clubIds
    } ?: competitions.first()
    val definition = CompetitionDefinitions.byId(competition.competitionId)
    var tab by remember(world.career.careerId) {
        mutableStateOf(TableTabPm.TABLE)
    }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Estrutura do mockup aprovado (19/12): abas grandes à
        // esquerda e seletor de liga em pílula à direita, numa linha.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PmTabs(
                labels = TableTabPm.entries.map { it.label },
                selectedIndex = tab.ordinal,
                onSelect = { tab = TableTabPm.entries[it] },
                modifier = Modifier.weight(1.5f),
            )
            var leagueMenuOpen by remember { mutableStateOf(false) }
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(tokens.surface.toComposeColor())
                        .border(
                            1.dp, tokens.border.toComposeColor(),
                            RoundedCornerShape(999.dp),
                        )
                        .clickable { leagueMenuOpen = true }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        definition?.name
                            ?: competitionNamePm(competition.competitionId),
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = "Escolher liga",
                        tint = tokens.textSecondary.toComposeColor(),
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = leagueMenuOpen,
                    onDismissRequest = { leagueMenuOpen = false },
                ) {
                    competitions.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    competitionNamePm(option.competitionId),
                                    style = if (
                                        option.competitionId ==
                                        competition.competitionId
                                    ) {
                                        PmType.bodyStrong
                                    } else {
                                        PmType.body
                                    },
                                )
                            },
                            onClick = {
                                selectedId = option.competitionId
                                leagueMenuOpen = false
                            },
                        )
                    }
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when (tab) {
                TableTabPm.TABLE -> StandingsTabPm(
                    holder = holder,
                    context = context,
                    competitionId = competition.competitionId,
                )
                TableTabPm.CALENDAR -> LeagueCalendarTabPm(
                    holder = holder,
                    context = context,
                    competitionId = competition.competitionId,
                )
                TableTabPm.GOALS -> LeadersTabPm(
                    holder = holder,
                    context = context,
                    competitionId = competition.competitionId,
                    goals = true,
                )
                TableTabPm.ASSISTS -> LeadersTabPm(
                    holder = holder,
                    context = context,
                    competitionId = competition.competitionId,
                    goals = false,
                )
            }
        }
    }
}

/** Linha de jogo compartilhada (Calendário e aba Calendário da Tabela). */
@Composable
private fun MatchRowPm(
    holder: AppHolder,
    context: ReadModelContext,
    match: ScheduledMatch,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val isUserMatch = match.homeClubId == context.userClubId ||
        match.awayClubId == context.userClubId
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isUserMatch) {
                    tokens.accent.toComposeColor().copy(alpha = 0.14f)
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.width(86.dp)) {
            Text(
                PtBrFormat.date(match.date),
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
            )
            Text(
                competitionNamePm(match.competitionId),
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CrestSlot(
            name = clubNamePm(context, match.homeClubId),
            primaryColor = clubPrimaryColor(holder, match.homeClubId),
            size = 26.dp,
        )
        Text(
            clubShortPm(context, match.homeClubId),
            style = if (match.homeClubId == context.userClubId) {
                PmType.bodyStrong
            } else {
                PmType.body
            },
            color = tokens.textPrimary.toComposeColor(),
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            match.outcome?.let { "${it.homeGoals} – ${it.awayGoals}" }
                ?: "×",
            style = PmType.bodyStrong,
            color = tokens.accent.toComposeColor(),
            modifier = Modifier.width(64.dp),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Text(
            clubShortPm(context, match.awayClubId),
            style = if (match.awayClubId == context.userClubId) {
                PmType.bodyStrong
            } else {
                PmType.body
            },
            color = tokens.textPrimary.toComposeColor(),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        CrestSlot(
            name = clubNamePm(context, match.awayClubId),
            primaryColor = clubPrimaryColor(holder, match.awayClubId),
            size = 26.dp,
        )
        Text(
            stageLabelPm(match),
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.width(110.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Jogo em tela cheia na área de conteúdo (item 13). */
@Composable
private fun MatchFullScreenPm(
    holder: AppHolder,
    context: ReadModelContext,
    match: ScheduledMatch,
    isNext: Boolean,
    onBack: () -> Unit,
) {
    val tokens = LocalTokens.current
    val all = remember(context.world) { allMatchesPm(context) }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PmChip(label = "‹ Voltar", onClick = onBack)
            Text(
                competitionNamePm(match.competitionId) + " · " +
                    stageLabelPm(match),
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isNext) {
                PmChip(label = "Próximo jogo", selected = true)
            }
        }
        GlassSurface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = 18.dp,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CrestSlot(
                        name = clubNamePm(context, match.homeClubId),
                        primaryColor = clubPrimaryColor(
                            holder, match.homeClubId,
                        ),
                        size = 72.dp,
                    )
                    Text(
                        clubNamePm(context, match.homeClubId),
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FormDots(
                        clubFormPm(all, match.homeClubId),
                        dotSize = 18.dp,
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        match.outcome?.let {
                            "${it.homeGoals} – ${it.awayGoals}"
                        } ?: "×",
                        style = PmType.bodyStrong,
                        color = tokens.accent.toComposeColor(),
                    )
                    Text(
                        weekdayLabelPm(match.date),
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                    Text(
                        PtBrFormat.date(match.date),
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                    if (!match.isPlayed) {
                        Text(
                            "Ainda não disputado",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                    }
                }
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CrestSlot(
                        name = clubNamePm(context, match.awayClubId),
                        primaryColor = clubPrimaryColor(
                            holder, match.awayClubId,
                        ),
                        size = 72.dp,
                    )
                    Text(
                        clubNamePm(context, match.awayClubId),
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FormDots(
                        clubFormPm(all, match.awayClubId),
                        dotSize = 18.dp,
                    )
                }
            }
        }
    }
}


// ------------------------------------------- cena da Tabela (frente E)
// Só a Tabela muda aqui: Calendário e Mensagens (exceções de
// redimensionamento) não são tocados, nem o MatchRowPm compartilhado.

/** Vazio de cena da Tabela: ícone em selo + título + caminho. */
@Composable
private fun TableEmptyPm(
    icon: ImageVector,
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surface.toComposeColor())
            .border(
                1.dp, tokens.border.toComposeColor(),
                RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    tokens.accent.toComposeColor().copy(alpha = 0.16f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(24.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                hint,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Medalha de posição: ouro/prata/bronze no pódio, acento no clube do
 * usuário, neutra no resto — mesma largura da célula antiga (30dp).
 */
@Composable
private fun PositionMedalPm(position: Int, isUserClub: Boolean) {
    val tokens = LocalTokens.current
    val fill = when {
        position == 1 -> tokens.warning.toComposeColor()
        position == 2 -> tokens.textSecondary.toComposeColor()
        position == 3 -> tokens.error.toComposeColor()
            .copy(alpha = 0.75f)
        isUserClub -> tokens.accent.toComposeColor()
        else -> Color.Transparent
    }
    Box(
        modifier = Modifier.width(30.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(fill),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                position.toString(),
                style = PmType.tableNumber,
                color = if (fill == Color.Transparent) {
                    tokens.textSecondary.toComposeColor()
                } else {
                    tokens.textOnAccent.toComposeColor()
                },
                maxLines = 1,
            )
        }
    }
}

/** Pontos em selo: destaque sem crescer a linha de 38dp. */
@Composable
private fun PointsSealPm(points: Int, isUserClub: Boolean) {
    val tokens = LocalTokens.current
    Box(
        modifier = Modifier.width(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(
                    if (isUserClub) {
                        tokens.accent.toComposeColor()
                    } else {
                        tokens.surfaceElevated.toComposeColor()
                    },
                )
                .padding(horizontal = 9.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                points.toString(),
                style = PmType.bodyStrong,
                color = if (isUserClub) {
                    tokens.textOnAccent.toComposeColor()
                } else {
                    tokens.textPrimary.toComposeColor()
                },
                maxLines = 1,
            )
        }
    }
}

/**
 * Classificação na estrutura do mockup aprovado por Kaiser (19/12):
 * card glass único, legenda de zonas em pílulas + "Seu clube",
 * posição preenchida pela cor da zona, PTS em volt logo após o
 * clube, J V E D GP GC SG, forma V/E/D e linha do usuário com
 * borda volt e selo VOCÊ. Zonas e faixas vêm da definição real da
 * competição — nada de Champions/Europa inventado.
 */
@Composable
private fun StandingsTabPm(
    holder: AppHolder,
    context: ReadModelContext,
    competitionId: CompetitionId,
) {
    val tokens = LocalTokens.current
    val world = context.world
    val table = remember(world, competitionId) {
        ScreenReadModelBuilder.table(context, competitionId)
    }
    val competitionMatches = remember(world, competitionId) {
        world.competitions[competitionId]?.matches.orEmpty()
    }
    val definition = CompetitionDefinitions.byId(competitionId)
    val userClubName = context.userClubId?.let { clubNamePm(context, it) }

    fun zoneColor(zone: TableZone): Color = when (zone) {
        TableZone.PROMOTION -> tokens.success.toComposeColor()
        TableZone.PLAYOFF -> tokens.accent.toComposeColor()
        TableZone.RELEGATION -> tokens.error.toComposeColor()
        TableZone.NONE -> Color.Transparent
    }

    GlassSurface(
        modifier = Modifier.fillMaxSize(),
        contentPadding = 10.dp,
    ) {
        // Legenda de zonas (só as que a liga tem) + seu clube.
        val legend = mutableListOf<Pair<String, Color>>()
        if (definition != null && definition.directPromotionSlots > 0) {
            legend += "Acesso direto 1–${definition.directPromotionSlots}" to
                tokens.success.toComposeColor()
        }
        val playoffSlots = definition?.playoffFormat?.playoffSpots ?: 0
        if (definition != null && definition.playoffPromotionSlots > 0) {
            legend += "Playoff de acesso (${definition.playoffPromotionSlots})" to
                tokens.accent.toComposeColor()
        } else if (playoffSlots > 0) {
            legend += "Playoffs ($playoffSlots classificados)" to
                tokens.accent.toComposeColor()
        }
        if (definition != null && definition.relegationSlots > 0) {
            val total = definition.expectedClubCount
            legend += "Rebaixamento " +
                "${total - definition.relegationSlots + 1}–$total" to
                tokens.error.toComposeColor()
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            legend.forEach { (label, color) ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(color.copy(alpha = 0.22f))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Text(
                        label,
                        style = PmType.meta,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (userClubName != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(tokens.surfaceElevated.toComposeColor())
                        .border(
                            1.dp,
                            tokens.accent.toComposeColor().copy(alpha = 0.6f),
                            RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = tokens.accent.toComposeColor(),
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        "Seu clube: $userClubName" +
                            (table.userPosition?.let { " · ${it}º" } ?: ""),
                        style = PmType.meta,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        StandingsHeaderPm()
        ScreenSection(table.rows, Modifier.weight(1f)) { rows ->
            LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(rows, key = { it.club.clubId.value }) { row ->
                    val zColor = zoneColor(row.zone)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (row.club.isUserClub) {
                                    tokens.accent.toComposeColor()
                                        .copy(alpha = 0.14f)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .border(
                                width = if (row.club.isUserClub) 1.5.dp else 0.dp,
                                color = if (row.club.isUserClub) {
                                    tokens.accent.toComposeColor()
                                } else {
                                    Color.Transparent
                                },
                                shape = RoundedCornerShape(8.dp),
                            )
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Posição preenchida pela cor da zona.
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(34.dp)
                                .background(
                                    if (zColor == Color.Transparent) {
                                        tokens.surfaceElevated
                                            .toComposeColor()
                                            .copy(alpha = 0.55f)
                                    } else {
                                        zColor.copy(alpha = 0.85f)
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                row.position.toString(),
                                style = PmType.bodyStrong,
                                color = if (zColor == Color.Transparent) {
                                    tokens.textSecondary.toComposeColor()
                                } else {
                                    tokens.textOnAccent.toComposeColor()
                                },
                                maxLines = 1,
                            )
                        }
                        CrestSlot(
                            name = row.club.name ?: row.club.shortName
                                ?: "Clube",
                            primaryColor = clubPrimaryColor(
                                holder,
                                row.club.clubId,
                            ),
                            size = 24.dp,
                            modifier = Modifier,
                        )
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                row.club.name ?: "—",
                                style = if (row.club.isUserClub) {
                                    PmType.bodyStrong
                                } else {
                                    PmType.body
                                },
                                color = tokens.textPrimary.toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (row.club.isUserClub) {
                                Text(
                                    "VOCÊ",
                                    style = PmType.meta,
                                    color = tokens.textOnAccent
                                        .toComposeColor(),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            tokens.accent.toComposeColor(),
                                        )
                                        .padding(
                                            horizontal = 6.dp,
                                            vertical = 1.dp,
                                        ),
                                    maxLines = 1,
                                )
                            }
                        }
                        // PTS em volt, logo após o clube (mockup).
                        Text(
                            row.points.toString(),
                            style = PmType.bodyStrong,
                            color = tokens.accent.toComposeColor(),
                            modifier = Modifier.width(44.dp),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                        StandingNumberPm(row.played)
                        StandingNumberPm(row.won)
                        StandingNumberPm(row.drawn)
                        StandingNumberPm(row.lost)
                        StandingNumberPm(row.goalsFor)
                        StandingNumberPm(row.goalsAgainst)
                        StandingNumberPm(row.goalDifference, signed = true)
                        Box(Modifier.width(124.dp)) {
                            val form = clubFormPm(
                                competitionMatches,
                                row.club.clubId,
                            )
                            if (form.isEmpty()) {
                                Text(
                                    "—",
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                )
                            } else {
                                FormDots(
                                    results = form,
                                    modifier = Modifier,
                                    dotSize = 20.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
        // Rodapé do mockup: temporada e campeão quando houver.
        val footer = listOfNotNull(
            definition?.countryCode,
            table.seasonYear?.let { "temporada $it" },
            table.champion?.name?.let { "campeão: $it" },
        ).joinToString(" · ")
        if (footer.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                footer,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StandingsHeaderPm() {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HeaderCellTablePm("POS", 36.dp)
        Spacer(Modifier.width(24.dp))
        Text(
            "CLUBE",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.weight(1f),
        )
        HeaderCellTablePm("PTS", 44.dp)
        listOf("J", "V", "E", "D", "GP", "GC", "SG").forEach { label ->
            HeaderCellTablePm(label, 34.dp)
        }
        Text(
            "FORMA",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.width(124.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HeaderCellTablePm(label: String, width: androidx.compose.ui.unit.Dp) {
    Text(
        label,
        style = PmType.meta,
        color = LocalTokens.current.textSecondary.toComposeColor(),
        modifier = Modifier.width(width),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun StandingNumberPm(value: Int, signed: Boolean = false) {
    Text(
        if (signed && value > 0) "+$value" else value.toString(),
        style = PmType.tableNumber,
        color = LocalTokens.current.textPrimary.toComposeColor(),
        modifier = Modifier.width(34.dp),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun LeagueCalendarTabPm(
    holder: AppHolder,
    context: ReadModelContext,
    competitionId: CompetitionId,
) {
    val tokens = LocalTokens.current
    val world = context.world
    val matches = remember(world, competitionId) {
        world.competitions[competitionId]?.matches.orEmpty()
            .sortedWith(
                compareBy<ScheduledMatch> { it.stage.ordinal }
                    .thenBy { it.round }
                    .thenBy { it.date }
                    .thenBy { it.id },
            )
    }
    if (matches.isEmpty()) {
        TableEmptyPm(
            icon = Icons.Filled.CalendarMonth,
            title = "Sem jogos agendados",
            hint = "O calendário desta competição ainda " +
                "não foi gerado.",
        )
        return
    }
    val rounds = remember(matches) {
        matches.map { it.stage to it.round }.distinct()
    }
    val currentRound = rounds.firstOrNull { (stage, round) ->
        matches.any {
            it.stage == stage && it.round == round && !it.isPlayed
        }
    } ?: rounds.last()
    var selectedRound by remember(world.career.careerId, competitionId) {
        mutableStateOf<Pair<MatchStage, Int>?>(null)
    }
    val round = selectedRound?.takeIf { it in rounds } ?: currentRound
    val roundMatches = matches.filter {
        it.stage == round.first && it.round == round.second
    }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(
                    rounds,
                    key = { it.first.name + "-" + it.second },
                ) { option ->
                    PmChip(
                        label = if (option.first == MatchStage.PLAYOFF) {
                            "Playoff ${option.second}"
                        } else {
                            "Rodada ${option.second}"
                        },
                        selected = option == round,
                        onClick = { selectedRound = option },
                    )
                }
            }
            val playedInRound = roundMatches.count { it.isPlayed }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (playedInRound == roundMatches.size &&
                            roundMatches.isNotEmpty()
                        ) {
                            tokens.success.toComposeColor()
                        } else {
                            tokens.surfaceElevated.toComposeColor()
                        },
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    "$playedInRound/${roundMatches.size} jogados",
                    style = PmType.meta,
                    color = if (playedInRound == roundMatches.size &&
                        roundMatches.isNotEmpty()
                    ) {
                        tokens.textOnAccent.toComposeColor()
                    } else {
                        tokens.textSecondary.toComposeColor()
                    },
                    maxLines = 1,
                )
            }
            Text(
                (if (round.first == MatchStage.PLAYOFF) {
                    "Playoffs · rodada ${round.second}"
                } else {
                    "Rodada ${round.second}"
                }) + " · " + roundMatches.size + " jogo(s)" +
                    roundMatches.minOfOrNull { it.date }?.let {
                        " · a partir de " + PtBrFormat.date(it)
                    }.orEmpty(),
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(roundMatches, key = { it.id }) { match ->
                MatchRowPm(holder, context, match) {
                    // Sem destino próprio aqui: o detalhe completo do
                    // jogo mora no Calendário (item 13).
                    holder.destination = ScreenDestination.CALENDAR
                }
            }
        }
    }
}

private data class LeaderRowPm(
    val playerId: PlayerId,
    val name: String,
    val clubId: ClubId,
    val positionLabel: String,
    val appearances: Int,
    val goals: Int,
    val assists: Int,
    val overall: Int,
)

@Composable
private fun LeadersTabPm(
    holder: AppHolder,
    context: ReadModelContext,
    competitionId: CompetitionId,
    goals: Boolean,
) {
    val tokens = LocalTokens.current
    val world = context.world
    val leaders = remember(world, competitionId, goals) {
        val clubIds = world.competitions[competitionId]?.clubIds.orEmpty()
            .toSet()
        val bases = context.effectivePlayerBases
        world.career.players.values
            .filter { it.clubId != null && it.clubId in clubIds }
            .filter { if (goals) it.stats.goals > 0 else it.stats.assists > 0 }
            .mapNotNull { state ->
                val base = bases[state.playerId] ?: return@mapNotNull null
                LeaderRowPm(
                    playerId = state.playerId,
                    name = base.name,
                    clubId = state.clubId!!,
                    positionLabel = base.primaryPosition.labelPt,
                    appearances = state.stats.appearances,
                    goals = state.stats.goals,
                    assists = state.stats.assists,
                    overall = state.currentOverall,
                )
            }
            .sortedWith(
                compareByDescending<LeaderRowPm> {
                    if (goals) it.goals else it.assists
                }.thenByDescending {
                    if (goals) it.assists else it.goals
                }.thenBy { it.appearances }
                    .thenBy { it.name },
            )
            .take(30)
    }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (goals) {
                "Artilheiros da temporada entre os jogadores dos clubes " +
                    "desta liga. Empates dividem a posição na lista."
            } else {
                "Garçons da temporada entre os jogadores dos clubes " +
                    "desta liga. Empates dividem a posição na lista."
            },
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (leaders.isEmpty()) {
            TableEmptyPm(
                icon = Icons.Filled.SportsSoccer,
                title = if (goals) {
                    "Nenhum gol registrado ainda"
                } else {
                    "Nenhuma assistência registrada ainda"
                },
                hint = "A lista nasce dos jogos desta liga, " +
                    "rodada a rodada.",
            )
            return@Column
        }
        // Pódio da artilharia/garçons (cena do antigo): os três
        // primeiros em degraus, o resto segue na lista abaixo. Com
        // menos de três líderes não há pódio fingido — só a lista.
        val podium = if (leaders.size >= 3) leaders.take(3) else emptyList()
        if (podium.isNotEmpty()) {
            LeadersPodiumPm(
                holder = holder,
                context = context,
                podium = podium,
                goals = goals,
                rankOf = { leader ->
                    leaders.count {
                        (if (goals) it.goals else it.assists) >
                            (if (goals) leader.goals else leader.assists)
                    } + 1
                },
            )
        }
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            items(
                leaders.drop(podium.size),
                key = { it.playerId.value },
            ) { leader ->
                val rank = leaders.count {
                    (if (goals) it.goals else it.assists) >
                        (if (goals) leader.goals else leader.assists)
                } + 1
                val isUserPlayer = leader.clubId == context.userClubId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isUserPlayer) {
                                tokens.surfaceElevated.toComposeColor()
                            } else {
                                tokens.surface.toComposeColor()
                            },
                        )
                        .border(
                            1.dp,
                            tokens.border.toComposeColor(),
                            RoundedCornerShape(10.dp),
                        )
                        .clickable {
                            holder.fullProfilePlayerId = leader.playerId
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier.width(36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        PositionMedalPm(
                            position = rank,
                            isUserClub = isUserPlayer,
                        )
                    }
                    GeneratedMiniface(leader.name, 36.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            leader.name,
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            clubNamePm(context, leader.clubId) + " · " +
                                leader.positionLabel + " · OVR " +
                                leader.overall,
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CrestSlot(
                        name = clubNamePm(context, leader.clubId),
                        primaryColor = clubPrimaryColor(holder, leader.clubId),
                        size = 28.dp,
                        modifier = Modifier,
                    )
                    LeaderStatPm("jogos", leader.appearances)
                    LeaderStatPm(
                        if (goals) "gols" else "assist.",
                        if (goals) leader.goals else leader.assists,
                        highlight = true,
                        fraction = run {
                            val best = leaders.maxOf {
                                if (goals) it.goals else it.assists
                            }.coerceAtLeast(1)
                            (if (goals) {
                                leader.goals
                            } else {
                                leader.assists
                            }).toFloat() / best.toFloat()
                        },
                    )
                    LeaderStatPm(
                        if (goals) "assist." else "gols",
                        if (goals) leader.assists else leader.goals,
                    )
                }
            }
        }
    }
}

/**
 * Pódio em degraus (2º · 1º · 3º) com miniface, escudo, clube e o
 * número que manda na aba; empate mantém a posição real da lista na
 * medalha, sem reordenar ninguém. Toque abre o perfil, como na lista.
 * Altura contida (~140dp) para a lista continuar visível nos 393dp.
 */
@Composable
private fun LeadersPodiumPm(
    holder: AppHolder,
    context: ReadModelContext,
    podium: List<LeaderRowPm>,
    goals: Boolean,
    rankOf: (LeaderRowPm) -> Int,
) {
    val tokens = LocalTokens.current
    val order = listOf(1, 0, 2) // índices: prata, ouro, bronze
    val stepHeights = listOf(22.dp, 34.dp, 16.dp)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        order.forEachIndexed { slot, index ->
            val leader = podium[index]
            val isUserPlayer = leader.clubId == context.userClubId
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (index == 0) {
                            tokens.warning.toComposeColor()
                                .copy(alpha = 0.16f)
                        } else {
                            tokens.surface.toComposeColor()
                        },
                    )
                    .border(
                        1.dp,
                        if (isUserPlayer) {
                            tokens.accent.toComposeColor()
                        } else {
                            tokens.border.toComposeColor()
                        },
                        RoundedCornerShape(12.dp),
                    )
                    .clickable {
                        holder.fullProfilePlayerId = leader.playerId
                    }
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GeneratedMiniface(
                        leader.name,
                        if (index == 0) 38.dp else 32.dp,
                        clubColor = clubPrimaryColor(
                            holder, leader.clubId,
                        ),
                    )
                    PositionMedalPm(
                        position = rankOf(leader),
                        isUserClub = isUserPlayer,
                    )
                }
                Text(
                    leader.name,
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${if (goals) leader.goals else leader.assists} " +
                        if (goals) "gols" else "assistências",
                    style = PmType.bigNumber,
                    color = if (index == 0) {
                        tokens.warning.toComposeColor()
                    } else {
                        tokens.accent.toComposeColor()
                    },
                    maxLines = 1,
                )
                Text(
                    clubNamePm(context, leader.clubId) + " · " +
                        leader.positionLabel + " · " +
                        "${leader.appearances} jogos · OVR ${leader.overall}" +
                        " · ${if (goals) {
                            leader.assists
                        } else {
                            leader.goals
                        }} ${if (goals) "assist." else "gols"}",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(stepHeights[slot])
                        .background(
                            when (index) {
                                0 -> tokens.warning.toComposeColor()
                                    .copy(alpha = 0.45f)
                                1 -> tokens.textSecondary
                                    .toComposeColor()
                                    .copy(alpha = 0.35f)
                                else -> tokens.error.toComposeColor()
                                    .copy(alpha = 0.30f)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        rankOf(leader).toString(),
                        style = PmType.screenTitle,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun LeaderStatPm(
    label: String,
    value: Int,
    highlight: Boolean = false,
    fraction: Float? = null,
) {
    val tokens = LocalTokens.current
    Column(
        Modifier.width(58.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            value.toString(),
            style = if (highlight) PmType.bigNumber else PmType.bodyStrong,
            color = if (highlight) {
                tokens.accent.toComposeColor()
            } else {
                tokens.textPrimary.toComposeColor()
            },
        )
        Text(
            label,
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
        )
        if (fraction != null) {
            Box(
                Modifier
                    .width(46.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.surfaceElevated.toComposeColor()),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(
                            fraction.coerceIn(0.04f, 1f),
                        )
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(tokens.accent.toComposeColor()),
                )
            }
        }
    }
}

// -------------------------------------------------------------- mensagens

private enum class MessageFilterPm(val label: String) {
    ALL("Todas"),
    DECISIONS("Decisões"),
    BOARD("Diretoria"),
    SQUAD("Elenco"),
    MARKET("Mercado"),
    COMPETITION("Competição"),
    FINANCE("Finanças"),
    CAREER("Carreira"),
}

private fun messageMatchesFilterPm(
    row: MessageRow,
    filter: MessageFilterPm,
): Boolean = when (filter) {
    MessageFilterPm.ALL -> true
    MessageFilterPm.DECISIONS ->
        row.pendingDecisionKind != null ||
            row.sourceKind == MessageSourceKind.DECISION
    MessageFilterPm.BOARD -> row.sourceKind == MessageSourceKind.BOARD
    MessageFilterPm.SQUAD ->
        row.sourceKind == MessageSourceKind.ACADEMY ||
            row.sourceKind == MessageSourceKind.INJURY
    MessageFilterPm.MARKET -> row.sourceKind == MessageSourceKind.MARKET
    MessageFilterPm.COMPETITION -> row.sourceKind == MessageSourceKind.MATCH
    MessageFilterPm.FINANCE -> row.sourceKind == MessageSourceKind.FINANCE
    MessageFilterPm.CAREER -> row.sourceKind == MessageSourceKind.EMPLOYMENT
}

private fun messageSourceLabelPm(kind: MessageSourceKind): String =
    when (kind) {
        MessageSourceKind.MATCH -> "Competição"
        MessageSourceKind.MARKET -> "Mercado"
        MessageSourceKind.BOARD -> "Diretoria"
        MessageSourceKind.ACADEMY -> "Base"
        MessageSourceKind.INJURY -> "Departamento médico"
        MessageSourceKind.FINANCE -> "Finanças"
        MessageSourceKind.EMPLOYMENT -> "Carreira"
        MessageSourceKind.DECISION -> "Decisão"
    }

private fun messageSourceIconPm(kind: MessageSourceKind): ImageVector =
    when (kind) {
        MessageSourceKind.MATCH -> Icons.Filled.SportsSoccer
        MessageSourceKind.MARKET -> Icons.Filled.Storefront
        MessageSourceKind.BOARD -> Icons.Filled.AccountBalance
        MessageSourceKind.ACADEMY -> Icons.Filled.School
        MessageSourceKind.INJURY -> Icons.Filled.Healing
        MessageSourceKind.FINANCE -> Icons.Filled.Payments
        MessageSourceKind.EMPLOYMENT -> Icons.Filled.Work
        MessageSourceKind.DECISION -> Icons.Filled.Gavel
    }

/**
 * Mensagens do antigo adaptadas ao horizontal (item 15): cabeçalho com
 * contadores e "ler todas", chips de filtro por área com contagem,
 * seções Não lidas/Lidas e card com ícone da fonte, prioridade e
 * decisão pendente. Sem painel lateral: tocar numa mensagem abre a
 * leitura (com a decisão) em área cheia dentro da própria tela, com
 * Voltar para a lista — como a sheet do antigo.
 */
@Composable
fun MessagesBoardScreen(holder: AppHolder) {
    val context = holder.readContext()
    if (context == null) {
        EmptyState("Sem carreira aberta.")
        return
    }
    val tokens = LocalTokens.current
    val world = context.world
    val screen = remember(world) { ScreenReadModelBuilder.messages(context) }
    val rows = screen.messages.valueOrNull().orEmpty()
    var filter by remember { mutableStateOf(MessageFilterPm.ALL) }
    var selectedKey by remember { mutableStateOf<String?>(null) }
    val filtered = rows.filter { messageMatchesFilterPm(it, filter) }
    val unread = filtered.filter { !it.read }
    val read = filtered.filter { it.read }
    val selected = rows.firstOrNull { it.sourceKey == selectedKey }
    if (selected != null) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton("Voltar às mensagens") {
                    selectedKey = null
                }
            }
            Box(Modifier.weight(1f)) {
                MessageDetailBoard(holder, selected)
            }
        }
        return
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Filled.Mail,
                contentDescription = null,
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(24.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    "Comunicados oficiais do clube",
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Text(
                    "${screen.pendingDecisionCount} decisão(ões) " +
                        "pendente(s) · ${screen.urgentUnreadCount} " +
                        "urgente(s) · ${screen.unreadCount} não lida(s) " +
                        "de ${rows.size}",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            SecondaryButton(
                label = "Ler todas",
                enabled = screen.unreadCount > 0 && !holder.isBusy,
            ) { holder.markAllMessagesRead() }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(MessageFilterPm.entries, key = { it.name }) { option ->
                val count = rows.count { messageMatchesFilterPm(it, option) }
                PmChip(
                    label = option.label + " · " + count,
                    selected = filter == option,
                    onClick = { filter = option },
                )
            }
        }
        if (rows.isEmpty()) {
            EmptyState(
                screen.messages.let {
                    (it as? com.kaiser.promanager.core.presentation
                        .readmodel.ScreenContent.Absent)?.reasonPt
                } ?: "Nenhuma mensagem na caixa de entrada.",
            )
        } else if (filtered.isEmpty()) {
            EmptyState("Nenhuma mensagem neste filtro.")
        } else {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (unread.isNotEmpty()) {
                    item(key = "section-unread") {
                        MessageSectionHeaderPm(
                            "Não lidas (${unread.size})",
                        )
                    }
                    items(unread, key = { it.sourceKey }) { row ->
                        MessageCardPm(
                            row = row,
                            selected = row.sourceKey == selectedKey,
                            onClick = {
                                selectedKey = row.sourceKey
                                if (!row.read) {
                                    holder.markMessageRead(row.sourceKey)
                                }
                            },
                        )
                    }
                }
                if (read.isNotEmpty()) {
                    item(key = "section-read") {
                        MessageSectionHeaderPm("Lidas (${read.size})")
                    }
                    items(read, key = { it.sourceKey }) { row ->
                        MessageCardPm(
                            row = row,
                            selected = row.sourceKey == selectedKey,
                            onClick = { selectedKey = row.sourceKey },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageSectionHeaderPm(label: String) {
    Text(
        label.uppercase(),
        style = PmType.meta,
        color = LocalTokens.current.textSecondary.toComposeColor(),
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

@Composable
private fun MessageCardPm(
    row: MessageRow,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val accent = tokens.accent.toComposeColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) {
                    tokens.surfaceElevated.toComposeColor()
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .border(
                1.dp,
                if (selected) {
                    accent.copy(alpha = 0.6f)
                } else {
                    tokens.border.toComposeColor()
                },
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                messageSourceIconPm(row.sourceKind),
                contentDescription = messageSourceLabelPm(row.sourceKind),
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                row.title,
                style = if (row.read) PmType.body else PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    messageSourceLabelPm(row.sourceKind),
                    PtBrFormat.date(row.createdDate),
                    row.club?.name,
                    row.playerName,
                    if (row.amountEur != 0L) eur(row.amountEur) else null,
                ).joinToString(" · "),
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.pendingDecisionKind != null) {
            MessagePillPm(
                label = "Decisão" + (row.decisionExpiresDate?.let {
                    " até " + PtBrFormat.date(it).substring(0, 5)
                } ?: ""),
                color = tokens.warning.toComposeColor(),
            )
        }
        when (row.priority) {
            MessagePriority.URGENT -> MessagePillPm(
                "Urgente",
                tokens.error.toComposeColor(),
            )
            MessagePriority.HIGH -> MessagePillPm(
                "Alta",
                tokens.warning.toComposeColor(),
            )
            else -> Unit
        }
        if (!row.read) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(accent),
            )
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun MessagePillPm(label: String, color: Color) {
    val tokens = LocalTokens.current
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(label, style = PmType.meta, color = tokens.textPrimary.toComposeColor())
    }
}

/** Detalhe da mensagem com decisão pelos ids expostos no modelo. */
@Composable
fun MessageDetailBoard(holder: AppHolder, row: MessageRow?) {
    val tokens = LocalTokens.current
    if (row == null) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(
                title = "Mensagem",
                icon = Icons.Filled.Mail,
                modifier = Modifier,
            )
            EmptyState("Selecione uma mensagem para ler.")
        }
        return
    }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tokens.accent.toComposeColor().copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    messageSourceIconPm(row.sourceKind),
                    contentDescription = null,
                    tint = tokens.accent.toComposeColor(),
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    messageSourceLabelPm(row.sourceKind),
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Text(
                    PtBrFormat.date(row.createdDate) +
                        if (row.read) " · lida" else " · não lida",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            if (row.read) {
                Icon(
                    Icons.Filled.MarkEmailRead,
                    contentDescription = "Lida",
                    tint = tokens.success.toComposeColor(),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Text(
            row.title,
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        row.club?.name?.let { DetailLine("Clube", it) }
        val playerId = row.playerId
        if (playerId != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    DetailLine("Jogador", row.playerName ?: "—")
                }
                SecondaryButton("Perfil") {
                    holder.fullProfilePlayerId = playerId
                }
            }
        } else if (row.playerName != null) {
            DetailLine("Jogador", row.playerName)
        }
        if (row.amountEur != 0L) {
            DetailLine("Valor envolvido", eur(row.amountEur))
        }
        when (row.priority) {
            MessagePriority.URGENT ->
                DetailLine("Prioridade", "urgente")
            MessagePriority.HIGH -> DetailLine("Prioridade", "alta")
            else -> Unit
        }
        LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    row.body,
                    style = PmType.body,
                    color = tokens.textPrimary.toComposeColor(),
                )
            }
        }
        if (row.decisionOptions.isNotEmpty()) {
            Text(
                "Decisão" + (row.decisionExpiresDate?.let {
                    " · expira em ${PtBrFormat.date(it)}"
                } ?: ""),
                style = PmType.bodyStrong,
                color = tokens.warning.toComposeColor(),
            )
            row.decisionOptions.forEach { option ->
                PrimaryButton(option.label, enabled = !holder.isBusy) {
                    holder.careerCommand("Registrando a decisão…") {
                            career, context, _ ->
                        when (
                            val result = ManagementEngine.decideInbox(
                                career, context, row.sourceKey, option.id,
                            )
                        ) {
                            is ManagementCommandResult.Success ->
                                CareerCommandOutcome.Success(
                                    result.career,
                                    result.detail.ifBlank {
                                        "Decisão registrada: ${option.label}"
                                    },
                                )
                            is ManagementCommandResult.Failure ->
                                CareerCommandOutcome.Failure(
                                    result.error.message,
                                )
                        }
                    }
                }
            }
        }
    }
}
