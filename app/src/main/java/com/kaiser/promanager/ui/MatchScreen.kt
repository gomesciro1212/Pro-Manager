package com.kaiser.promanager.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.match.ChanceOutcome
import com.kaiser.promanager.core.match.MatchCommand
import com.kaiser.promanager.core.match.MatchEvent
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.presentation.commentary.CommentaryEngine
import com.kaiser.promanager.core.presentation.commentary.CommentaryMatchInfo
import com.kaiser.promanager.core.presentation.match.AgentStatus
import com.kaiser.promanager.core.presentation.match.EventMarkerKind
import com.kaiser.promanager.core.presentation.match.MatchPeriod
import com.kaiser.promanager.core.presentation.match.MatchPlaybackClock
import com.kaiser.promanager.core.presentation.match.MatchPresentationInput
import com.kaiser.promanager.core.presentation.match.MatchSceneDirector
import com.kaiser.promanager.core.presentation.match.PlaybackSpeed
import com.kaiser.promanager.core.presentation.match.SceneSnapshot
import com.kaiser.promanager.core.presentation.theme.ArgbColor
import com.kaiser.promanager.core.presentation.theme.ClubAccentRule
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.state.LiveMatch
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor
import kotlin.math.floor

/**
 * Partida assistida: campo 2D da cena determinística do núcleo, narração
 * dos eventos reais, velocidades do [MatchPlaybackClock] e ajustes
 * (substituição/preset) pela sessão assistida. Pausar/acelerar/saltar é
 * apresentação e nunca chama o motor; placar e relógio vêm sempre do
 * [SceneSnapshot], nunca de contador da UI.
 */

private enum class MatchTab { PITCH, STATS, LINEUPS, EVENTS, ADJUST }

@Composable
fun MatchScreen(holder: AppHolder, live: LiveMatch) {
    val tokens = LocalTokens.current
    val detail = live.session.detail
    var director by remember(live.match.id) {
        mutableStateOf(
            MatchSceneDirector(
                MatchPresentationInput(live.session.input, detail.events),
            ),
        )
    }
    val clock = remember(live.match.id) { director.createPlaybackClock() }
    var timeMinute by remember(live.match.id) { mutableStateOf(0.0) }
    var playing by remember(live.match.id) { mutableStateOf(false) }
    var speed by remember(live.match.id) { mutableStateOf(PlaybackSpeed.NORMAL) }
    var tab by remember(live.match.id) { mutableStateOf(MatchTab.PITCH) }
    var autoPause by remember(live.match.id) { mutableStateOf(true) }
    var adjustError by remember(live.match.id) { mutableStateOf<String?>(null) }

    // Ajuste aceito: reconstrói cena/narração mantendo o instante assistido.
    LaunchedEffect(live.detailVersion) {
        if (live.detailVersion == 0) return@LaunchedEffect
        val keptTime = clock.timeMinute
        director = MatchSceneDirector(
            MatchPresentationInput(
                live.session.input,
                live.session.detail.events,
            ),
        )
        clock.seekTo(keptTime)
        timeMinute = clock.timeMinute
    }

    // Reprodução: delta real de quadro alimenta o relógio do núcleo.
    LaunchedEffect(live.match.id) {
        var lastFrameMs: Long? = null
        while (true) {
            withFrameMillis { frameMs ->
                val previous = lastFrameMs
                lastFrameMs = frameMs
                if (clock.playing && previous != null) {
                    val before = clock.timeMinute
                    clock.advance((frameMs - previous) / 1000.0)
                    timeMinute = clock.timeMinute
                    if (autoPause && clock.playing) {
                        val hitDecision = director.markers.any { marker ->
                            marker.culminationMinute > before &&
                                marker.culminationMinute <= clock.timeMinute &&
                                marker.kind in DECISION_KINDS
                        }
                        if (hitDecision) {
                            clock.pause()
                            playing = false
                        }
                    }
                    if (clock.finished) playing = false
                }
            }
        }
    }

    val scene = director.sceneAt(timeMinute)
    val commentaryInfo = remember(live.match.id, live.detailVersion) {
        val names = (live.session.input.home.starters +
            live.session.input.home.bench +
            live.session.input.away.starters +
            live.session.input.away.bench)
            .associate { it.playerId to it.base.name }
        CommentaryMatchInfo(
            homeClubName = live.homeName,
            awayClubName = live.awayName,
            playerNames = names,
            homePresetId = live.session.input.home.preset.id,
            awayPresetId = live.session.input.away.preset.id,
            homePresetName = live.session.input.home.preset.name,
            awayPresetName = live.session.input.away.preset.name,
        )
    }
    val lines = remember(live.match.id, live.detailVersion) {
        CommentaryEngine.generate(commentaryInfo, live.session.detail.events)
    }
    val visibleLines = lines.filter { line ->
        director.markers.getOrNull(line.eventIndex)
            ?.let { it.culminationMinute <= timeMinute } == true
    }
    val finished = clock.finished

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(horizontal = PmLayout.edgeInset, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Barra superior: competição, siglas, placar e relógio da cena.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    listOfNotNull(
                        live.competitionName,
                        if (live.match.stage.name == "PLAYOFF") {
                            "mata-mata"
                        } else {
                            "rodada ${live.match.round}"
                        },
                    ).joinToString(" · "),
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                )
                Text(
                    "${live.homeName} × ${live.awayName}",
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                "${live.homeShortName} ${scene.homeGoals} × " +
                    "${scene.awayGoals} ${live.awayShortName}",
                style = PmType.bigNumber,
                color = tokens.textPrimary.toComposeColor(),
            )
            Text(
                clockLabel(scene),
                style = PmType.bodyStrong,
                color = tokens.accent.toComposeColor(),
            )
        }
        if (scene.homeShootoutGoals != null && scene.awayShootoutGoals != null) {
            Text(
                "Pênaltis: ${live.homeShortName} " +
                    "${scene.homeShootoutGoals} × " +
                    "${scene.awayShootoutGoals} ${live.awayShortName}",
                style = PmType.bodyStrong,
                color = tokens.warning.toComposeColor(),
            )
        }

        ChipRow(
            options = MatchTab.entries,
            selected = tab,
            label = { item ->
                when (item) {
                    MatchTab.PITCH -> "Campo"
                    MatchTab.STATS -> "Estatísticas"
                    MatchTab.LINEUPS -> "Escalações"
                    MatchTab.EVENTS -> "Eventos"
                    MatchTab.ADJUST -> "Ajustes"
                }
            },
            onSelect = { tab = it },
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                MatchTab.PITCH -> PitchView(holder, live, scene)
                MatchTab.STATS -> MatchStatsView(live, scene, director, timeMinute)
                MatchTab.LINEUPS -> MatchLineupsView(live, scene, director, timeMinute)
                MatchTab.EVENTS -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(lines, key = { it.eventIndex }) { line ->
                        val reached = director.markers
                            .getOrNull(line.eventIndex)
                            ?.let { it.culminationMinute <= timeMinute } == true
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (reached) {
                                        tokens.surfaceElevated.toComposeColor()
                                    } else {
                                        tokens.surface.toComposeColor()
                                    },
                                )
                                .clickable {
                                    clock.pause()
                                    playing = false
                                    clock.seekToEvent(line.eventIndex)
                                    timeMinute = clock.timeMinute
                                    tab = MatchTab.PITCH
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                "${line.minute}'  ${line.text}",
                                style = PmType.body,
                                color = if (reached) {
                                    tokens.textPrimary.toComposeColor()
                                } else {
                                    tokens.textSecondary.toComposeColor()
                                },
                            )
                        }
                    }
                }
                MatchTab.ADJUST -> MatchAdjustView(
                    live = live,
                    scene = scene,
                    autoPause = autoPause,
                    onAutoPause = { autoPause = it },
                    error = adjustError,
                    onCommand = { command ->
                        clock.pause()
                        playing = false
                        adjustError = live.applyCommand(command)
                        if (adjustError == null) tab = MatchTab.PITCH
                    },
                )
            }
        }

        // Faixa de narração: última linha + duas anteriores esmaecidas.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .clip(RoundedCornerShape(PmLayout.cardRadius))
                .background(tokens.surface.toComposeColor())
                .clickable { tab = MatchTab.EVENTS }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val lastThree = visibleLines.takeLast(3)
            if (lastThree.isEmpty()) {
                Text(
                    "A partida vai começar. Toque em reproduzir.",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            lastThree.forEachIndexed { index, line ->
                Text(
                    "${line.minute}'  ${line.text}",
                    style = if (index == lastThree.lastIndex) {
                        PmType.bodyStrong
                    } else {
                        PmType.meta
                    },
                    color = if (index == lastThree.lastIndex) {
                        tokens.textPrimary.toComposeColor()
                    } else {
                        tokens.textSecondary.toComposeColor()
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Controles de reprodução + encerramento.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (finished) {
                Text(
                    "Fim de jogo: ${live.homeName} " +
                        "${live.session.detail.homeGoals} × " +
                        "${live.session.detail.awayGoals} ${live.awayName}" +
                        penaltySuffix(live),
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(
                    label = if (live.applyingResult) {
                        "Aplicando resultado…"
                    } else {
                        "Voltar ao Painel"
                    },
                    enabled = !live.applyingResult,
                    onClick = { live.finish() },
                )
            } else {
                SecondaryButton(if (playing) "Pausar" else "Reproduzir") {
                    clock.toggle()
                    playing = clock.playing
                }
                ChipRow(
                    options = PlaybackSpeed.entries,
                    selected = speed,
                    label = { it.label },
                    onSelect = {
                        speed = it
                        clock.speed = it
                    },
                )
                Spacer(Modifier.weight(1f))
                SecondaryButton("Próximo lance") {
                    val next = director.markers.firstOrNull {
                        it.culminationMinute > clock.timeMinute + 0.001
                    }
                    if (next != null) {
                        clock.seekToEvent(next.eventIndex)
                        timeMinute = clock.timeMinute
                    }
                }
                SecondaryButton("Fim do jogo") {
                    clock.pause()
                    playing = false
                    clock.seekTo(clock.durationMinute)
                    timeMinute = clock.timeMinute
                }
            }
        }
    }
}

private val DECISION_KINDS = setOf(
    EventMarkerKind.GOAL,
    EventMarkerKind.RED_CARD,
    EventMarkerKind.INJURY,
    EventMarkerKind.HALF_TIME,
    EventMarkerKind.PENALTY_SHOOTOUT,
)

private fun penaltySuffix(live: LiveMatch): String {
    val detail = live.session.detail
    if (detail.penaltyWinnerSide == null) return ""
    val winner = if (detail.penaltyWinnerSide == MatchSide.HOME) {
        live.homeShortName
    } else {
        live.awayShortName
    }
    return " · pênaltis ${detail.homePenaltyGoals}×" +
        "${detail.awayPenaltyGoals} ($winner)"
}

private fun clockLabel(scene: SceneSnapshot): String = when (scene.period) {
    MatchPeriod.HALF_TIME -> "Intervalo"
    MatchPeriod.FULL_TIME -> "Fim de jogo"
    MatchPeriod.PENALTY_SHOOTOUT -> "Pênaltis"
    MatchPeriod.EXTRA_TIME -> "${scene.clockMinute}' · prorrogação"
    else -> "${scene.clockMinute}'"
}

@Composable
private fun PitchView(holder: AppHolder, live: LiveMatch, scene: SceneSnapshot) {
    val tokens = LocalTokens.current
    val homeColor = remember(live.match.id, holder.theme.id) {
        clubColor(live.homeColorArgb, holder)
    }
    val awayColor = remember(live.match.id, holder.theme.id) {
        clubColor(live.awayColorArgb, holder)
    }
    val names = remember(live.match.id) {
        (live.session.input.home.starters + live.session.input.home.bench +
            live.session.input.away.starters + live.session.input.away.bench)
            .associate { it.playerId to it.base.name }
    }
    var tappedName by remember(live.match.id) { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(PmLayout.cardRadius))
                .semantics {
                    contentDescription =
                        "Campo 2D: ${live.homeName} ${scene.homeGoals} a " +
                            "${scene.awayGoals} ${live.awayName}, " +
                            "minuto ${scene.clockMinute}"
                },
        ) {
            val pitch = tokens.pitch.toComposeColor()
            val line = tokens.pitchLine.toComposeColor()
            drawRect(pitch)
            val margin = 18f
            val fieldW = size.width - margin * 2
            val fieldH = size.height - margin * 2
            fun px(x: Double) = (margin + x * fieldW).toFloat()
            fun py(y: Double) = (margin + y * fieldH).toFloat()
            // Marcações
            drawRect(
                line,
                topLeft = Offset(margin, margin),
                size = Size(fieldW, fieldH),
                style = Stroke(width = 2f),
            )
            drawLine(
                line,
                Offset(px(0.5), margin),
                Offset(px(0.5), margin + fieldH),
                strokeWidth = 2f,
            )
            drawCircle(
                line,
                radius = fieldH * 0.16f,
                center = Offset(px(0.5), py(0.5)),
                style = Stroke(width = 2f),
            )
            // Áreas
            drawRect(
                line,
                topLeft = Offset(margin, py(0.22)),
                size = Size(fieldW * 0.14f, fieldH * 0.56f),
                style = Stroke(width = 2f),
            )
            drawRect(
                line,
                topLeft = Offset(px(0.86), py(0.22)),
                size = Size(fieldW * 0.14f, fieldH * 0.56f),
                style = Stroke(width = 2f),
            )
            // Agentes: cor do clube ajustada; fora de jogo esmaecido com X.
            scene.agents.forEach { agent ->
                val center = Offset(px(agent.position.x), py(agent.position.y))
                val baseColor = if (agent.side == MatchSide.HOME) {
                    homeColor
                } else {
                    awayColor
                }
                val radius = if (agent.hasBall) 13f else 11f
                if (agent.isOnPitch) {
                    drawCircle(baseColor, radius = radius, center = center)
                    drawCircle(
                        Color.White,
                        radius = radius,
                        center = center,
                        style = Stroke(width = if (agent.hasBall) 3f else 1.5f),
                    )
                    if (agent.isDown) {
                        drawLine(
                            tokens.warning.toComposeColor(),
                            Offset(center.x - radius, center.y + radius + 4f),
                            Offset(center.x + radius, center.y + radius + 4f),
                            strokeWidth = 3f,
                        )
                    }
                } else {
                    drawCircle(
                        baseColor.copy(alpha = 0.35f),
                        radius = radius,
                        center = center,
                    )
                    val mark = tokens.error.toComposeColor()
                    drawLine(
                        mark,
                        Offset(center.x - 7f, center.y - 7f),
                        Offset(center.x + 7f, center.y + 7f),
                        strokeWidth = 2.5f,
                    )
                    drawLine(
                        mark,
                        Offset(center.x - 7f, center.y + 7f),
                        Offset(center.x + 7f, center.y - 7f),
                        strokeWidth = 2.5f,
                    )
                }
            }
            // Bola com sombra de altura.
            val ballCenter = Offset(
                px(scene.ball.position.x),
                py(scene.ball.position.y),
            )
            drawCircle(
                Color.Black.copy(alpha = 0.35f),
                radius = 6f,
                center = ballCenter + Offset(3f, 5f),
            )
            drawCircle(
                Color.White,
                radius = 5f + (scene.ball.height * 4.0).toFloat(),
                center = ballCenter - Offset(0f, (scene.ball.height * 14.0).toFloat()),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                tappedName ?: scene.ball.ownerPlayerId?.let { names[it] }
                    ?.let { "Com a bola: $it" }
                    ?: "Bola em disputa",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Toque rápido: quem está em campo pelo seu time, pelo nome.
            val userAgents = scene.agents.filter {
                it.side == live.userSide && it.isOnPitch
            }
            SecondaryButton("Meu time em campo") {
                tappedName = userAgents.joinToString(", ") {
                    names[it.playerId] ?: it.assignedPosition.labelPt
                }
            }
        }
    }
}

private fun clubColor(argb: Int, holder: AppHolder): Color {
    if (argb == 0) return holder.theme.tokens.accent.toComposeColor()
    return ClubAccentRule.detailFor(ArgbColor(argb), holder.theme)
        .detail.toComposeColor()
}

@Composable
private fun MatchStatsView(
    live: LiveMatch,
    scene: SceneSnapshot,
    director: MatchSceneDirector,
    timeMinute: Double,
) {
    val detail = live.session.detail
    val tokens = LocalTokens.current
    // Estatística só do prefixo assistido: eventos culminados até o instante.
    val events = detail.events.filterIndexed { index, _ ->
        director.markers[index].culminationMinute <= timeMinute
    }
    fun sideStats(side: MatchSide): Triple<Int, Int, Double> {
        val chances = events.filterIsInstance<MatchEvent.Chance>()
            .filter { it.side == side }
        return Triple(
            chances.size,
            chances.count {
                it.outcome == ChanceOutcome.GOAL || it.outcome == ChanceOutcome.SAVED
            },
            chances.sumOf { it.xg },
        )
    }
    val home = sideStats(MatchSide.HOME)
    val away = sideStats(MatchSide.AWAY)
    fun cards(side: MatchSide): Pair<Int, Int> =
        events.filterIsInstance<MatchEvent.YellowCard>()
            .count { it.side == side } to
            events.filterIsInstance<MatchEvent.RedCard>()
                .count { it.side == side }
    val homeCards = cards(MatchSide.HOME)
    val awayCards = cards(MatchSide.AWAY)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Até o minuto ${scene.clockMinute} · presets: " +
                "${live.homeShortName} ${live.session.input.home.preset.name} × " +
                "${live.awayShortName} ${live.session.input.away.preset.name}",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
        )
        StatLine("Chutes", home.first, away.first)
        StatLine("No alvo (gol/defesa)", home.second, away.second)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "xG ${formatDecimal(home.third)}",
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
            )
            Text(
                "xG acumulado",
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
            )
            Text(
                "xG ${formatDecimal(away.third)}",
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
            )
        }
        StatLine("Amarelos", homeCards.first, awayCards.first)
        StatLine("Vermelhos", homeCards.second, awayCards.second)
        if (scene.period == MatchPeriod.FULL_TIME) {
            Text(
                "Números finais do motor: posse " +
                    "${formatDecimal(detail.homeStats.possessionPercent)}% × " +
                    "${formatDecimal(detail.awayStats.possessionPercent)}% · " +
                    "passes ${detail.homeStats.passes} × " +
                    "${detail.awayStats.passes} · escanteios " +
                    "${detail.homeStats.corners} × ${detail.awayStats.corners} · " +
                    "faltas ${detail.homeStats.fouls} × " +
                    "${detail.awayStats.fouls}",
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
            )
        } else {
            Text(
                "Posse, passes, escanteios e faltas fecham no apito final " +
                    "(o motor entrega o total da partida).",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
    }
}

@Composable
private fun StatLine(label: String, home: Int, away: Int) {
    val tokens = LocalTokens.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            home.toString(),
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
        )
        Text(
            label,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
        )
        Text(
            away.toString(),
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
        )
    }
}

private fun formatDecimal(value: Double): String {
    val rounded = floor(value * 100.0 + 0.5) / 100.0
    return rounded.toString().replace('.', ',')
}

@Composable
private fun MatchLineupsView(
    live: LiveMatch,
    scene: SceneSnapshot,
    director: MatchSceneDirector,
    timeMinute: Double,
) {
    val detail = live.session.detail
    val tokens = LocalTokens.current
    val names = (live.session.input.home.starters +
        live.session.input.home.bench +
        live.session.input.away.starters + live.session.input.away.bench)
        .associate { it.playerId to (it.base.name to it.assignedPosition) }
    val outcomes = detail.playerOutcomes.associateBy { it.playerId }
    val events = detail.events.filterIndexed { index, _ ->
        director.markers[index].culminationMinute <= timeMinute
    }
    fun goalsOf(playerId: PlayerId): Int = events
        .filterIsInstance<MatchEvent.Chance>()
        .count { it.shooterId == playerId && it.outcome == ChanceOutcome.GOAL }
    fun assistsOf(playerId: PlayerId): Int = events
        .filterIsInstance<MatchEvent.Chance>()
        .count { it.assistId == playerId && it.outcome == ChanceOutcome.GOAL }
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        listOf(
            live.homeName to MatchSide.HOME,
            live.awayName to MatchSide.AWAY,
        ).forEach { (clubName, side) ->
            Column(Modifier.weight(1f)) {
                Text(
                    clubName,
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val onPitch = scene.agents.filter { it.side == side }
                    items(onPitch, key = { it.slotIndex }) { agent ->
                        val (name, _) = names[agent.playerId]
                            ?: (agent.playerId.value.toString() to agent.assignedPosition)
                        val outcome = outcomes[agent.playerId]
                        val stateLabel = when (agent.status) {
                            AgentStatus.ON_PITCH -> ""
                            AgentStatus.SENT_OFF -> " · expulso"
                            AgentStatus.INJURED_OFF -> " · lesionado"
                        }
                        val finalNote = if (
                            scene.period == MatchPeriod.FULL_TIME &&
                            outcome != null
                        ) {
                            " · nota ${formatDecimal(outcome.rating)}"
                        } else {
                            ""
                        }
                        Text(
                            "${agent.assignedPosition.labelPt}  $name · " +
                                "${goalsOf(agent.playerId)}G " +
                                "${assistsOf(agent.playerId)}A" +
                                stateLabel + finalNote,
                            style = PmType.body,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                    item {
                        val bench = if (side == MatchSide.HOME) {
                            live.session.input.home.bench
                        } else {
                            live.session.input.away.bench
                        }
                        val benchNames = bench
                            .filter { candidate ->
                                scene.agents.none {
                                    it.playerId == candidate.playerId &&
                                        it.isOnPitch
                                }
                            }
                            .joinToString(", ") { it.base.name }
                        Text(
                            "Banco: ${benchNames.ifEmpty { "—" }}",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchAdjustView(
    live: LiveMatch,
    scene: SceneSnapshot,
    autoPause: Boolean,
    onAutoPause: (Boolean) -> Unit,
    error: String?,
    onCommand: (MatchCommand) -> Unit,
) {
    val tokens = LocalTokens.current
    val minute = scene.clockMinute.coerceAtLeast(1)
    val userTeam = if (live.userSide == MatchSide.HOME) {
        live.session.input.home
    } else {
        live.session.input.away
    }
    val names = (userTeam.starters + userTeam.bench)
        .associate { it.playerId to it.base.name }
    var playerOff by remember(live.match.id) { mutableStateOf<PlayerId?>(null) }
    var playerOn by remember(live.match.id) { mutableStateOf<PlayerId?>(null) }
    val onPitchIds = scene.agents
        .filter { it.side == live.userSide && it.isOnPitch }
        .map { it.playerId }
    val benchAvailable = userTeam.bench.filter { it.playerId !in onPitchIds }
    val subsUsed = live.session.commands
        .count { it is MatchCommand.Substitution && it.side == live.userSide }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(
                "Ajustes valem do minuto $minute em diante e nunca " +
                    "reescrevem o que já foi assistido. Substituições suas " +
                    "até aqui: $subsUsed.",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
            if (error != null) {
                Text(
                    error,
                    style = PmType.bodyStrong,
                    color = tokens.error.toComposeColor(),
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        item {
            Text(
                "Quem sai",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
            ChipRow(
                options = onPitchIds,
                selected = playerOff,
                label = { names[it] ?: it.value.toString() },
                onSelect = { playerOff = it },
            )
        }
        item {
            Text(
                "Quem entra",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
            if (benchAvailable.isEmpty()) {
                EmptyState("Banco vazio: ninguém disponível para entrar.")
            } else {
                ChipRow(
                    options = benchAvailable.map { it.playerId },
                    selected = playerOn,
                    label = { names[it] ?: it.value.toString() },
                    onSelect = { playerOn = it },
                )
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton(
                label = "Fazer substituição",
                enabled = playerOff != null && playerOn != null &&
                    scene.period != MatchPeriod.FULL_TIME,
                disabledReason = if (playerOff == null || playerOn == null) {
                    "Escolha quem sai e quem entra."
                } else {
                    null
                },
                onClick = {
                    val off = playerOff
                    val on = playerOn
                    if (off != null && on != null) {
                        onCommand(
                            MatchCommand.Substitution(
                                minute = minute,
                                side = live.userSide,
                                playerOffId = off,
                                playerOnId = on,
                            ),
                        )
                        playerOff = null
                        playerOn = null
                    }
                },
            )
        }
        item {
            Text(
                "Trocar preset (custo vale daqui em diante)",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TacticalPresets.ALL.forEach { preset ->
                    val isCurrent = preset.id == currentPresetId(live, scene)
                    PmCard(
                        title = preset.name +
                            if (isCurrent) " · atual" else "",
                        highlight = isCurrent,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (!isCurrent &&
                                scene.period != MatchPeriod.FULL_TIME
                            ) {
                                onCommand(
                                    MatchCommand.ChangePreset(
                                        minute = minute,
                                        side = live.userSide,
                                        newPreset = preset,
                                    ),
                                )
                            }
                        },
                    ) {
                        Text(
                            presetCostPt(preset),
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                    }
                }
            }
        }
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Pausar em gol, expulsão, lesão e intervalo",
                    style = PmType.body,
                    color = tokens.textPrimary.toComposeColor(),
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(if (autoPause) "Ligado" else "Desligado") {
                    onAutoPause(!autoPause)
                }
            }
        }
    }
}

/** Preset vigente do usuário no prefixo assistido (inicial + trocas). */
private fun currentPresetId(live: LiveMatch, scene: SceneSnapshot): String {
    var presetId = if (live.userSide == MatchSide.HOME) {
        live.session.input.home.preset.id
    } else {
        live.session.input.away.preset.id
    }
    live.session.detail.events
        .filterIsInstance<MatchEvent.PresetChanged>()
        .filter { it.side == live.userSide && it.minute <= scene.clockMinute }
        .forEach { presetId = it.newPresetId }
    return presetId
}
