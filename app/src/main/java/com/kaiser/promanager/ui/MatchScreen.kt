package com.kaiser.promanager.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.match.ChanceOutcome
import com.kaiser.promanager.core.match.MatchCommand
import com.kaiser.promanager.core.match.MatchEvent
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.match.PlayerMatchInput
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.presentation.commentary.CommentaryEngine
import com.kaiser.promanager.core.presentation.commentary.CommentaryLine
import com.kaiser.promanager.core.presentation.commentary.CommentaryMatchInfo
import com.kaiser.promanager.core.presentation.match.AgentStatus
import com.kaiser.promanager.core.presentation.match.EventMarkerKind
import com.kaiser.promanager.core.presentation.match.MatchPeriod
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
 * Partida assistida (item 27 do relatório do Kaiser).
 *
 * Aba Campo: campo 2D da cena determinística do núcleo (linhagem Pro
 * Soccer) encenado no padrão Football Manager Mobile do print dele —
 * placar no topo com relógio e pause, campo ocupando a tela com jogadores
 * numerados nas cores dos times, comentários em faixa inferior e controles
 * de substituição/mentalidade no canto. O número do jogador é o da vaga
 * (1–11): o pacote de dados não traz número de camisa.
 *
 * Demais abas transportadas do Pro Manager antigo, adaptadas ao
 * horizontal: Resumo (mini estatísticas + eventos), Estatísticas (barras
 * comparadas espelhadas), Escalações (titulares e banco dos dois times) e
 * Táticas (ajustes ativos, substituição e mentalidade/preset). A aba
 * "Outros Jogos" do antigo não veio: a sessão assistida não expõe os
 * outros resultados da rodada, e aba sem dado seria placeholder.
 *
 * Pausar/acelerar/saltar é apresentação e nunca chama o motor; placar,
 * relógio e estatísticas vêm sempre do prefixo de eventos já culminado no
 * instante assistido, nunca de contador da UI nem do total final.
 */

private enum class MatchTab { PITCH, OVERVIEW, STATS, LINEUPS, TACTICS }

@Composable
fun MatchScreen(holder: AppHolder, live: LiveMatch) {
    val tokens = LocalTokens.current
    var director by remember(live.match.id) {
        mutableStateOf(
            MatchSceneDirector(
                MatchPresentationInput(live.session.input, live.session.detail.events),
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
        val names = allInputs(live).associate { it.playerId to it.base.name }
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
    val homeColor = remember(live.match.id, holder.theme.id) {
        clubColor(live.homeColorArgb, holder)
    }
    val awayColor = remember(live.match.id, holder.theme.id) {
        clubColor(live.awayColorArgb, holder)
    }

    fun togglePlay() {
        clock.toggle()
        playing = clock.playing
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(horizontal = PmLayout.edgeInset, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScoreBar(
            live = live,
            scene = scene,
            homeColor = homeColor,
            awayColor = awayColor,
            playing = playing,
            finished = finished,
            onTogglePlay = { togglePlay() },
        )
        PmTabs(
            labels = listOf(
                "Campo", "Resumo", "Estatísticas", "Escalações", "Táticas",
            ),
            selectedIndex = tab.ordinal,
            onSelect = { tab = MatchTab.entries[it] },
            modifier = Modifier.fillMaxWidth(),
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                MatchTab.PITCH -> PitchView(
                    live = live,
                    scene = scene,
                    homeColor = homeColor,
                    awayColor = awayColor,
                    visibleLines = visibleLines,
                    onOpenEvents = { tab = MatchTab.OVERVIEW },
                    onOpenTactics = { tab = MatchTab.TACTICS },
                )
                MatchTab.OVERVIEW -> OverviewView(
                    live = live,
                    scene = scene,
                    director = director,
                    timeMinute = timeMinute,
                    lines = lines,
                    homeColor = homeColor,
                    awayColor = awayColor,
                    onSeekEvent = { eventIndex ->
                        clock.pause()
                        playing = false
                        clock.seekToEvent(eventIndex)
                        timeMinute = clock.timeMinute
                        tab = MatchTab.PITCH
                    },
                )
                MatchTab.STATS -> StatsView(
                    live = live,
                    scene = scene,
                    director = director,
                    timeMinute = timeMinute,
                    homeColor = homeColor,
                    awayColor = awayColor,
                )
                MatchTab.LINEUPS -> LineupsView(
                    live = live,
                    scene = scene,
                    director = director,
                    timeMinute = timeMinute,
                    homeColor = homeColor,
                    awayColor = awayColor,
                )
                MatchTab.TACTICS -> TacticsView(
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

        PlaybackControls(
            live = live,
            finished = finished,
            playing = playing,
            speed = speed,
            onTogglePlay = { togglePlay() },
            onSpeed = {
                speed = it
                clock.speed = it
            },
            onNextEvent = {
                val next = director.markers.firstOrNull {
                    it.culminationMinute > clock.timeMinute + 0.001
                }
                if (next != null) {
                    clock.seekToEvent(next.eventIndex)
                    timeMinute = clock.timeMinute
                }
            },
            onSkipToEnd = {
                clock.pause()
                playing = false
                clock.seekTo(clock.durationMinute)
                timeMinute = clock.timeMinute
            },
        )
    }
}

private val DECISION_KINDS = setOf(
    EventMarkerKind.GOAL,
    EventMarkerKind.RED_CARD,
    EventMarkerKind.INJURY,
    EventMarkerKind.HALF_TIME,
    EventMarkerKind.PENALTY_SHOOTOUT,
)

private fun allInputs(live: LiveMatch): List<PlayerMatchInput> =
    live.session.input.home.starters + live.session.input.home.bench +
        live.session.input.away.starters + live.session.input.away.bench

private fun clubColor(argb: Int, holder: AppHolder): Color {
    if (argb == 0) return holder.theme.tokens.accent.toComposeColor()
    return ClubAccentRule.detailFor(ArgbColor(argb), holder.theme)
        .detail.toComposeColor()
}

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

private fun formatDecimal(value: Double): String {
    val rounded = floor(value * 100.0 + 0.5) / 100.0
    return rounded.toString().replace('.', ',')
}

/** Estatísticas de um lado só do prefixo assistido. */
private data class SidePrefix(
    val goals: Int,
    val shots: Int,
    val onTarget: Int,
    val xg: Double,
    val yellow: Int,
    val red: Int,
    val saves: Int,
    val subs: Int,
)

private fun prefixEvents(
    live: LiveMatch,
    director: MatchSceneDirector,
    timeMinute: Double,
): List<MatchEvent> = live.session.detail.events.filterIndexed { index, _ ->
    director.markers[index].culminationMinute <= timeMinute
}

private fun sidePrefix(events: List<MatchEvent>, side: MatchSide): SidePrefix {
    val chances = events.filterIsInstance<MatchEvent.Chance>()
        .filter { it.side == side }
    val opponentChances = events.filterIsInstance<MatchEvent.Chance>()
        .filter { it.side != side }
    return SidePrefix(
        goals = chances.count { it.outcome == ChanceOutcome.GOAL },
        shots = chances.size,
        onTarget = chances.count {
            it.outcome == ChanceOutcome.GOAL || it.outcome == ChanceOutcome.SAVED
        },
        xg = chances.sumOf { it.xg },
        yellow = events.filterIsInstance<MatchEvent.YellowCard>()
            .count { it.side == side },
        red = events.filterIsInstance<MatchEvent.RedCard>()
            .count { it.side == side },
        saves = opponentChances.count { it.outcome == ChanceOutcome.SAVED },
        subs = events.filterIsInstance<MatchEvent.SubstitutionMade>()
            .count { it.side == side },
    )
}

/** Preset vigente do usuário no prefixo assistido (inicial + trocas). */
private fun currentPreset(live: LiveMatch, scene: SceneSnapshot): TacticalPreset {
    val initial = if (live.userSide == MatchSide.HOME) {
        live.session.input.home.preset
    } else {
        live.session.input.away.preset
    }
    var preset = initial
    live.session.detail.events
        .filterIsInstance<MatchEvent.PresetChanged>()
        .filter { it.side == live.userSide && it.minute <= scene.clockMinute }
        .forEach { event ->
            TacticalPresets.byId(event.newPresetId)?.let { preset = it }
        }
    return preset
}

/**
 * Placar no topo, padrão FM Mobile: escudos e siglas dos dois lados,
 * placar grande no centro, relógio em pílula e pause ao lado.
 */
@Composable
private fun ScoreBar(
    live: LiveMatch,
    scene: SceneSnapshot,
    homeColor: Color,
    awayColor: Color,
    playing: Boolean,
    finished: Boolean,
    onTogglePlay: () -> Unit,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PmLayout.cardRadius))
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(PmLayout.cardRadius))
            .padding(horizontal = 14.dp, vertical = 8.dp),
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
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${live.homeName} × ${live.awayName}",
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CrestSlot(name = live.homeName, primaryColor = homeColor, size = 40.dp)
        Text(
            live.homeShortName,
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
        Text(
            "${scene.homeGoals} × ${scene.awayGoals}",
            style = PmType.bigNumber,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
        Text(
            live.awayShortName,
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
        CrestSlot(name = live.awayName, primaryColor = awayColor, size = 40.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.accent.toComposeColor())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    clockLabel(scene),
                    style = PmType.bodyStrong,
                    color = tokens.textOnAccent.toComposeColor(),
                    maxLines = 1,
                )
            }
            if (scene.homeShootoutGoals != null && scene.awayShootoutGoals != null) {
                Text(
                    "pênaltis ${scene.homeShootoutGoals}×${scene.awayShootoutGoals}",
                    style = PmType.meta,
                    color = tokens.warning.toComposeColor(),
                    maxLines = 1,
                )
            }
        }
        if (!finished) {
            Box(
                modifier = Modifier
                    .size(PmLayout.minTouchTarget)
                    .clip(CircleShape)
                    .background(tokens.surfaceElevated.toComposeColor())
                    .border(1.dp, tokens.border.toComposeColor(), CircleShape)
                    .clickable(onClick = onTogglePlay)
                    .semantics {
                        contentDescription = if (playing) "Pausar" else "Reproduzir"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = tokens.textPrimary.toComposeColor(),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** Controles de reprodução (velocidades e auto-pause mantidos) + fim. */
@Composable
private fun PlaybackControls(
    live: LiveMatch,
    finished: Boolean,
    playing: Boolean,
    speed: PlaybackSpeed,
    onTogglePlay: () -> Unit,
    onSpeed: (PlaybackSpeed) -> Unit,
    onNextEvent: () -> Unit,
    onSkipToEnd: () -> Unit,
) {
    val tokens = LocalTokens.current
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
                onTogglePlay()
            }
            ChipRow(
                options = PlaybackSpeed.entries,
                selected = speed,
                label = { it.label },
                onSelect = onSpeed,
            )
            Spacer(Modifier.weight(1f))
            SecondaryButton("Próximo lance") { onNextEvent() }
            SecondaryButton("Fim do jogo") { onSkipToEnd() }
        }
    }
}

/**
 * Aba Campo no padrão FM Mobile: gramado em faixas ocupando a tela,
 * jogadores numerados nas cores dos times sobre a cena determinística,
 * comentários em faixa inferior e substituição/mentalidade no canto.
 */
@Composable
private fun PitchView(
    live: LiveMatch,
    scene: SceneSnapshot,
    homeColor: Color,
    awayColor: Color,
    visibleLines: List<CommentaryLine>,
    onOpenEvents: () -> Unit,
    onOpenTactics: () -> Unit,
) {
    val tokens = LocalTokens.current
    val names = remember(live.match.id) {
        allInputs(live).associate { it.playerId to it.base.name }
    }
    val preset = currentPreset(live, scene)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(PmLayout.cardRadius))
            .semantics {
                contentDescription =
                    "Campo 2D: ${live.homeName} ${scene.homeGoals} a " +
                        "${scene.awayGoals} ${live.awayName}, " +
                        "minuto ${scene.clockMinute}"
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pitch = tokens.pitch.toComposeColor()
            val line = tokens.pitchLine.toComposeColor()
            drawRect(pitch)
            // Faixas do gramado, como no FM Mobile.
            val bands = 12
            val bandW = size.width / bands
            for (band in 0 until bands) {
                if (band % 2 == 1) {
                    drawRect(
                        Color.Black.copy(alpha = 0.10f),
                        topLeft = Offset(band * bandW, 0f),
                        size = Size(bandW, size.height),
                    )
                }
            }
            val marginX = (size.width * PITCH_MARGIN_X).toFloat()
            val marginY = (size.height * PITCH_MARGIN_Y).toFloat()
            val fieldW = size.width - marginX * 2
            val fieldH = size.height - marginY * 2
            fun px(x: Double) = (marginX + x * fieldW).toFloat()
            fun py(y: Double) = (marginY + y * fieldH).toFloat()
            val stroke = 2f
            drawRect(
                line,
                topLeft = Offset(marginX, marginY),
                size = Size(fieldW, fieldH),
                style = Stroke(width = stroke),
            )
            drawLine(line, Offset(px(0.5), marginY), Offset(px(0.5), marginY + fieldH), stroke)
            drawCircle(
                line,
                radius = fieldH * 0.16f,
                center = Offset(px(0.5), py(0.5)),
                style = Stroke(width = stroke),
            )
            drawCircle(line, radius = 3f, center = Offset(px(0.5), py(0.5)))
            // Áreas grande e pequena, marcas de pênalti e gols.
            listOf(0.0, 1.0).forEach { end ->
                val boxX = if (end == 0.0) marginX else px(0.86)
                drawRect(
                    line,
                    topLeft = Offset(boxX, py(0.22)),
                    size = Size(fieldW * 0.14f, fieldH * 0.56f),
                    style = Stroke(width = stroke),
                )
                val smallX = if (end == 0.0) marginX else px(0.945)
                drawRect(
                    line,
                    topLeft = Offset(smallX, py(0.36)),
                    size = Size(fieldW * 0.055f, fieldH * 0.28f),
                    style = Stroke(width = stroke),
                )
                drawCircle(
                    line,
                    radius = 3f,
                    center = Offset(px(if (end == 0.0) 0.095 else 0.905), py(0.5)),
                )
                val goalX = if (end == 0.0) marginX - 8f else marginX + fieldW
                drawRect(
                    Color.White.copy(alpha = 0.85f),
                    topLeft = Offset(goalX, py(0.44)),
                    size = Size(8f, fieldH * 0.12f),
                )
            }
        }

        // Jogadores numerados nas cores dos times (número = vaga 1–11).
        scene.agents.forEach { agent ->
            val diameter = if (agent.hasBall) 34.dp else 30.dp
            val baseColor = if (agent.side == MatchSide.HOME) homeColor else awayColor
            val fx = (PITCH_MARGIN_X + agent.position.x * (1.0 - 2 * PITCH_MARGIN_X)).toFloat()
            val fy = (PITCH_MARGIN_Y + agent.position.y * (1.0 - 2 * PITCH_MARGIN_Y)).toFloat()
            Column(
                modifier = Modifier.offset(
                    x = maxWidth * fx - diameter / 2,
                    y = maxHeight * fy - diameter / 2,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(diameter)
                        .clip(CircleShape)
                        .background(
                            if (agent.isOnPitch) baseColor else baseColor.copy(alpha = 0.35f),
                        )
                        .border(
                            if (agent.hasBall) 3.dp else 2.dp,
                            Color.White,
                            CircleShape,
                        )
                        .semantics {
                            contentDescription =
                                names[agent.playerId] ?: agent.assignedPosition.labelPt
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = ((agent.slotIndex % 11) + 1).toString(),
                        style = PmType.meta,
                        color = Color.White,
                        maxLines = 1,
                    )
                }
                if (agent.isDown || !agent.isOnPitch) {
                    Box(
                        Modifier
                            .width(diameter)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (agent.isDown) {
                                    tokens.warning.toComposeColor()
                                } else {
                                    tokens.error.toComposeColor()
                                },
                            ),
                    )
                }
            }
        }

        // Bola com sombra de altura.
        val ballFx = (PITCH_MARGIN_X +
            scene.ball.position.x * (1.0 - 2 * PITCH_MARGIN_X)).toFloat()
        val ballFy = (PITCH_MARGIN_Y +
            scene.ball.position.y * (1.0 - 2 * PITCH_MARGIN_Y)).toFloat()
        val ballSize = (10 + scene.ball.height * 6).dp
        Box(
            Modifier
                .offset(
                    x = maxWidth * ballFx - ballSize / 2 + 3.dp,
                    y = maxHeight * ballFy - ballSize / 2 + 5.dp,
                )
                .size(ballSize)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f)),
        )
        Box(
            Modifier
                .offset(
                    x = maxWidth * ballFx - ballSize / 2,
                    y = maxHeight * ballFy - ballSize / 2 -
                        (scene.ball.height * 14).dp,
                )
                .size(ballSize)
                .clip(CircleShape)
                .background(Color.White)
                .border(1.dp, Color.Black.copy(alpha = 0.4f), CircleShape),
        )

        // Quem está com a bola, canto superior esquerdo do campo.
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.background.toComposeColor().copy(alpha = 0.82f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                scene.ball.ownerPlayerId?.let { names[it] }
                    ?.let { "Com a bola: $it" }
                    ?: "Bola em disputa",
                style = PmType.meta,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Controles de canto (FM Mobile): substituição e mentalidade.
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 86.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PmChip(
                label = "Substituição",
                icon = Icons.Filled.SwapHoriz,
                onClick = onOpenTactics,
            )
            PmChip(
                label = "Mentalidade: ${preset.name}",
                icon = Icons.Filled.Settings,
                onClick = onOpenTactics,
            )
        }

        // Faixa inferior de comentários: última linha + anterior esmaecida.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(76.dp)
                .background(tokens.background.toComposeColor().copy(alpha = 0.90f))
                .clickable(onClick = onOpenEvents)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val lastTwo = visibleLines.takeLast(2)
            if (lastTwo.isEmpty()) {
                Text(
                    "A partida vai começar. Toque em reproduzir.",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            lastTwo.forEachIndexed { index, line ->
                Text(
                    "${line.minute}'  ${line.text}",
                    style = if (index == lastTwo.lastIndex) {
                        PmType.bodyStrong
                    } else {
                        PmType.meta
                    },
                    color = if (index == lastTwo.lastIndex) {
                        tokens.textPrimary.toComposeColor()
                    } else {
                        tokens.textSecondary.toComposeColor()
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private const val PITCH_MARGIN_X = 0.03
private const val PITCH_MARGIN_Y = 0.05

/**
 * Resumo do antigo, horizontal: mini estatísticas e artilheiros à
 * esquerda, linha do tempo de eventos à direita. Lance ainda não
 * assistido não vaza o texto; tocar num evento salta para ele no campo.
 */
@Composable
private fun OverviewView(
    live: LiveMatch,
    scene: SceneSnapshot,
    director: MatchSceneDirector,
    timeMinute: Double,
    lines: List<CommentaryLine>,
    homeColor: Color,
    awayColor: Color,
    onSeekEvent: (Int) -> Unit,
) {
    val tokens = LocalTokens.current
    val events = prefixEvents(live, director, timeMinute)
    val home = sidePrefix(events, MatchSide.HOME)
    val away = sidePrefix(events, MatchSide.AWAY)
    val names = remember(live.match.id) {
        allInputs(live).associate { it.playerId to it.base.name }
    }
    val scorers = events.filterIsInstance<MatchEvent.Chance>()
        .filter { it.outcome == ChanceOutcome.GOAL }
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.weight(0.9f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStatCard(
                    "Finalizações", "${home.shots} × ${away.shots}",
                    Modifier.weight(1f),
                )
                MiniStatCard(
                    "No alvo", "${home.onTarget} × ${away.onTarget}",
                    Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStatCard(
                    "xG",
                    "${formatDecimal(home.xg)} × ${formatDecimal(away.xg)}",
                    Modifier.weight(1f),
                )
                MiniStatCard(
                    "Cartões",
                    "${home.yellow + home.red} × ${away.yellow + away.red}",
                    Modifier.weight(1f),
                )
            }
            PmCard(title = "Gols", modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (scorers.isEmpty()) {
                    Text(
                        "Sem gols até o minuto ${scene.clockMinute}.",
                        style = PmType.body,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(scorers) { goal ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Filled.SportsSoccer,
                                    contentDescription = null,
                                    tint = if (goal.side == MatchSide.HOME) {
                                        homeColor
                                    } else {
                                        awayColor
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    "${goal.minute}'  " +
                                        (names[goal.shooterId] ?: "—") +
                                        " (${if (goal.side == MatchSide.HOME) {
                                            live.homeShortName
                                        } else {
                                            live.awayShortName
                                        }})" +
                                        (goal.assistId?.let {
                                            " · assistência de ${names[it] ?: "—"}"
                                        } ?: ""),
                                    style = PmType.body,
                                    color = tokens.textPrimary.toComposeColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1.4f).fillMaxHeight()) {
            SectionHeader(title = "Eventos")
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(lines, key = { it.eventIndex }) { line ->
                    val reached = director.markers
                        .getOrNull(line.eventIndex)
                        ?.let { it.culminationMinute <= timeMinute } == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = PmLayout.minTouchTarget)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (reached) {
                                    tokens.surfaceElevated.toComposeColor()
                                } else {
                                    tokens.surface.toComposeColor()
                                },
                            )
                            .clickable { onSeekEvent(line.eventIndex) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "${line.minute}'",
                            style = PmType.bodyStrong,
                            color = tokens.accent.toComposeColor(),
                            modifier = Modifier.width(44.dp),
                            textAlign = TextAlign.End,
                        )
                        Text(
                            if (reached) line.text else "Lance ainda não assistido",
                            style = PmType.body,
                            color = if (reached) {
                                tokens.textPrimary.toComposeColor()
                            } else {
                                tokens.textSecondary.toComposeColor()
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniStatCard(label: String, value: String, modifier: Modifier) {
    val tokens = LocalTokens.current
    PmCard(modifier = modifier) {
        Text(
            label.uppercase(),
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
        )
        Text(
            value,
            style = PmType.bigNumber,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
    }
}

/**
 * Estatísticas do antigo: seções com barras comparadas espelhadas nas
 * cores dos times. Só o prefixo assistido; posse/passes/escanteios/
 * faltas são total do motor e só aparecem no apito final.
 */
@Composable
private fun StatsView(
    live: LiveMatch,
    scene: SceneSnapshot,
    director: MatchSceneDirector,
    timeMinute: Double,
    homeColor: Color,
    awayColor: Color,
) {
    val tokens = LocalTokens.current
    val detail = live.session.detail
    val events = prefixEvents(live, director, timeMinute)
    val home = sidePrefix(events, MatchSide.HOME)
    val away = sidePrefix(events, MatchSide.AWAY)
    val fullTime = scene.period == MatchPeriod.FULL_TIME
    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CrestSlot(live.homeName, homeColor, size = 32.dp)
                    Text(
                        live.homeShortName,
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                    )
                }
                Text(
                    "Até o minuto ${scene.clockMinute} · " +
                        "${live.session.input.home.preset.name} × " +
                        live.session.input.away.preset.name,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        live.awayShortName,
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                    )
                    CrestSlot(live.awayName, awayColor, size = 32.dp)
                }
            }
        }
        item { SectionHeader(title = "Ataque") }
        item {
            StatComparisonRow(
                "Gols marcados", home.goals.toFloat(), away.goals.toFloat(),
                homeColor, awayColor,
            )
        }
        item {
            StatComparisonRow(
                "Finalizações totais", home.shots.toFloat(), away.shots.toFloat(),
                homeColor, awayColor,
            )
        }
        item {
            StatComparisonRow(
                "Finalizações no alvo",
                home.onTarget.toFloat(), away.onTarget.toFloat(),
                homeColor, awayColor,
            )
        }
        item {
            StatComparisonRow(
                "xG acumulado", home.xg.toFloat(), away.xg.toFloat(),
                homeColor, awayColor, decimal = true,
            )
        }
        item {
            StatComparisonRow(
                "Defesas do goleiro", home.saves.toFloat(), away.saves.toFloat(),
                homeColor, awayColor,
            )
        }
        item { SectionHeader(title = "Disciplina") }
        item {
            StatComparisonRow(
                "Cartões amarelos", home.yellow.toFloat(), away.yellow.toFloat(),
                homeColor, awayColor,
            )
        }
        item {
            StatComparisonRow(
                "Cartões vermelhos", home.red.toFloat(), away.red.toFloat(),
                homeColor, awayColor,
            )
        }
        item {
            StatComparisonRow(
                "Substituições", home.subs.toFloat(), away.subs.toFloat(),
                homeColor, awayColor,
            )
        }
        item { SectionHeader(title = "Gerais e passes") }
        if (fullTime) {
            item {
                StatComparisonRow(
                    "Posse de bola",
                    detail.homeStats.possessionPercent.toFloat(),
                    detail.awayStats.possessionPercent.toFloat(),
                    homeColor, awayColor, suffix = "%",
                )
            }
            item {
                StatComparisonRow(
                    "Passes",
                    detail.homeStats.passes.toFloat(),
                    detail.awayStats.passes.toFloat(),
                    homeColor, awayColor,
                )
            }
            item {
                StatComparisonRow(
                    "Precisão de passe",
                    detail.homeStats.passAccuracyPercent.toFloat(),
                    detail.awayStats.passAccuracyPercent.toFloat(),
                    homeColor, awayColor, suffix = "%",
                )
            }
            item {
                StatComparisonRow(
                    "Escanteios",
                    detail.homeStats.corners.toFloat(),
                    detail.awayStats.corners.toFloat(),
                    homeColor, awayColor,
                )
            }
            item {
                StatComparisonRow(
                    "Faltas cometidas",
                    detail.homeStats.fouls.toFloat(),
                    detail.awayStats.fouls.toFloat(),
                    homeColor, awayColor,
                )
            }
        } else {
            item {
                Text(
                    "Posse, passes, escanteios e faltas fecham no apito " +
                        "final: o motor entrega o total da partida, e " +
                        "mostrar antes adiantaria o que ainda não foi " +
                        "assistido.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        }
    }
}

/** Barra comparada espelhada do antigo, nas cores dos dois times. */
@Composable
private fun StatComparisonRow(
    label: String,
    homeValue: Float,
    awayValue: Float,
    homeColor: Color,
    awayColor: Color,
    decimal: Boolean = false,
    suffix: String = "",
) {
    val tokens = LocalTokens.current
    val maxValue = maxOf(homeValue, awayValue)
    val homeRatio = if (maxValue > 0f) homeValue / maxValue else 0f
    val awayRatio = if (maxValue > 0f) awayValue / maxValue else 0f
    fun display(value: Float): String =
        (if (decimal) formatDecimal(value.toDouble()) else value.toInt().toString()) + suffix
    Column(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                display(homeValue),
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
            Text(
                label,
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
                modifier = Modifier.weight(2f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                display(awayValue),
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.End,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                Modifier.weight(1f).height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(tokens.surfaceElevated.toComposeColor()),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (homeRatio > 0f) {
                    Box(
                        Modifier.fillMaxHeight().fillMaxWidth(homeRatio)
                            .clip(RoundedCornerShape(3.dp))
                            .background(homeColor),
                    )
                }
            }
            Box(
                Modifier.weight(1f).height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(tokens.surfaceElevated.toComposeColor()),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (awayRatio > 0f) {
                    Box(
                        Modifier.fillMaxHeight().fillMaxWidth(awayRatio)
                            .clip(RoundedCornerShape(3.dp))
                            .background(awayColor),
                    )
                }
            }
        }
    }
}

/**
 * Escalações do antigo, horizontal: os dois times lado a lado, titulares
 * numerados com posição, overall, gols/assistências e cartões do prefixo
 * assistido, banco de reservas e quem já saiu. Nota só no apito final.
 */
@Composable
private fun LineupsView(
    live: LiveMatch,
    scene: SceneSnapshot,
    director: MatchSceneDirector,
    timeMinute: Double,
    homeColor: Color,
    awayColor: Color,
) {
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LineupColumn(
            live, scene, director, timeMinute, MatchSide.HOME, homeColor,
            Modifier.weight(1f),
        )
        LineupColumn(
            live, scene, director, timeMinute, MatchSide.AWAY, awayColor,
            Modifier.weight(1f),
        )
    }
}

@Composable
private fun LineupColumn(
    live: LiveMatch,
    scene: SceneSnapshot,
    director: MatchSceneDirector,
    timeMinute: Double,
    side: MatchSide,
    teamColor: Color,
    modifier: Modifier,
) {
    val tokens = LocalTokens.current
    val team = if (side == MatchSide.HOME) {
        live.session.input.home
    } else {
        live.session.input.away
    }
    val clubName = if (side == MatchSide.HOME) live.homeName else live.awayName
    val inputsById = remember(live.match.id) {
        allInputs(live).associateBy { it.playerId }
    }
    val events = prefixEvents(live, director, timeMinute)
    val outcomes = live.session.detail.playerOutcomes.associateBy { it.playerId }
    val agents = scene.agents.filter { it.side == side }
    val onPitchIds = agents.filter { it.isOnPitch }.map { it.playerId }.toSet()
    val bench = team.bench.filter { it.playerId !in onPitchIds }
    val subbedOff = events.filterIsInstance<MatchEvent.SubstitutionMade>()
        .filter { it.side == side }
    fun goalsOf(playerId: PlayerId): Int = events
        .filterIsInstance<MatchEvent.Chance>()
        .count { it.shooterId == playerId && it.outcome == ChanceOutcome.GOAL }
    fun assistsOf(playerId: PlayerId): Int = events
        .filterIsInstance<MatchEvent.Chance>()
        .count { it.assistId == playerId && it.outcome == ChanceOutcome.GOAL }
    fun cardsOf(playerId: PlayerId): Pair<Int, Int> =
        events.filterIsInstance<MatchEvent.YellowCard>()
            .count { it.playerId == playerId } to
            events.filterIsInstance<MatchEvent.RedCard>()
                .count { it.playerId == playerId }

    Column(modifier.fillMaxHeight()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CrestSlot(clubName, teamColor, size = 36.dp)
            Column {
                Text(
                    clubName,
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${team.preset.formation} · ${team.preset.name}",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f),
        ) {
            item { SectionHeader(title = "Titulares (${agents.size})") }
            items(agents, key = { it.slotIndex }) { agent ->
                val input = inputsById[agent.playerId]
                val (yellow, red) = cardsOf(agent.playerId)
                val statusLabel = when (agent.status) {
                    AgentStatus.ON_PITCH -> ""
                    AgentStatus.SENT_OFF -> "expulso"
                    AgentStatus.INJURED_OFF -> "lesionado"
                }
                val rating = if (scene.period == MatchPeriod.FULL_TIME) {
                    outcomes[agent.playerId]?.let {
                        "nota ${formatDecimal(it.rating)}"
                    }
                } else {
                    null
                }
                PlayerMatchRow(
                    number = (agent.slotIndex % 11) + 1,
                    teamColor = teamColor,
                    positionLabel = agent.assignedPosition.labelPt,
                    name = input?.base?.name ?: agent.playerId.value.toString(),
                    overall = input?.state?.currentOverall,
                    detail = listOfNotNull(
                        goalsOf(agent.playerId).takeIf { it > 0 }
                            ?.let { "${it}G" },
                        assistsOf(agent.playerId).takeIf { it > 0 }
                            ?.let { "${it}A" },
                        statusLabel.ifEmpty { null },
                        rating,
                    ).joinToString(" · "),
                    yellowCards = yellow,
                    redCards = red,
                    dimmed = !agent.isOnPitch,
                )
            }
            item {
                Spacer(Modifier.height(6.dp))
                SectionHeader(title = "Banco de reservas (${bench.size})")
            }
            if (bench.isEmpty()) {
                item {
                    Text(
                        "Banco vazio neste momento.",
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                }
            }
            items(bench, key = { it.playerId.value }) { candidate ->
                PlayerMatchRow(
                    number = null,
                    teamColor = teamColor,
                    positionLabel = candidate.assignedPosition.labelPt,
                    name = candidate.base.name,
                    overall = candidate.state.currentOverall,
                    detail = "",
                    yellowCards = 0,
                    redCards = 0,
                    dimmed = false,
                )
            }
            if (subbedOff.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    SectionHeader(title = "Substituições feitas")
                }
                items(subbedOff) { sub ->
                    Text(
                        "${sub.minute}'  " +
                            (inputsById[sub.playerOnId]?.base?.name ?: "—") +
                            " entrou no lugar de " +
                            (inputsById[sub.playerOffId]?.base?.name ?: "—") +
                            if (sub.forced) " (forçada)" else "",
                        style = PmType.body,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerMatchRow(
    number: Int?,
    teamColor: Color,
    positionLabel: String,
    name: String,
    overall: Int?,
    detail: String,
    yellowCards: Int,
    redCards: Int,
    dimmed: Boolean,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(tokens.surface.toComposeColor())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(
                    if (dimmed) teamColor.copy(alpha = 0.35f) else teamColor,
                )
                .border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                number?.toString() ?: "–",
                style = PmType.meta,
                color = Color.White,
                maxLines = 1,
            )
        }
        Text(
            positionLabel,
            style = PmType.bodyStrong,
            color = tokens.accent.toComposeColor(),
            modifier = Modifier.width(44.dp),
            maxLines = 1,
        )
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = PmType.body,
                color = if (dimmed) {
                    tokens.textSecondary.toComposeColor()
                } else {
                    tokens.textPrimary.toComposeColor()
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        repeat(yellowCards) {
            Box(
                Modifier.size(width = 10.dp, height = 14.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(tokens.warning.toComposeColor()),
            )
        }
        repeat(redCards) {
            Box(
                Modifier.size(width = 10.dp, height = 14.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(tokens.error.toComposeColor()),
            )
        }
        if (overall != null) {
            Text(
                overall.toString(),
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
            )
        }
    }
}

/**
 * Táticas do antigo, horizontal em três colunas: ajustes ativos (preset
 * vigente e seus parâmetros reais), substituição (sai/entra, como no
 * antigo) e mentalidade (troca de preset com o custo visível). Os únicos
 * comandos são os da sessão assistida; parâmetro é leitura, não slider
 * fingido.
 */
@Composable
private fun TacticsView(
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
    val preset = currentPreset(live, scene)
    val params = preset.parameters
    var playerOff by remember(live.match.id) { mutableStateOf<PlayerId?>(null) }
    var playerOn by remember(live.match.id) { mutableStateOf<PlayerId?>(null) }
    val onPitch = scene.agents.filter { it.side == live.userSide && it.isOnPitch }
    val onPitchIds = onPitch.map { it.playerId }.toSet()
    val inputsById = remember(live.match.id) {
        allInputs(live).associateBy { it.playerId }
    }
    val benchAvailable = userTeam.bench.filter { it.playerId !in onPitchIds }
    val subsUsed = live.session.commands
        .count { it is MatchCommand.Substitution && it.side == live.userSide }
    val matchOver = scene.period == MatchPeriod.FULL_TIME

    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Coluna 1: ajustes táticos ativos.
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionHeader(title = "Ajustes táticos ativos") }
            item {
                Text(
                    "Mentalidade: ${preset.name} · formação ${preset.formation}",
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Text(
                    "Ajustes valem do minuto $minute em diante e nunca " +
                        "reescrevem o que já foi assistido. " +
                        "Substituições suas até aqui: $subsUsed.",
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
                GaugeBar("Pressão", params.pressingIntensity / 100f,
                    "${params.pressingIntensity}%")
            }
            item {
                GaugeBar("Linha defensiva", params.defensiveLineHeight / 100f,
                    "${params.defensiveLineHeight}%")
            }
            item {
                GaugeBar("Largura", params.width / 100f, "${params.width}%")
            }
            item {
                GaugeBar("Ritmo", params.tempo / 100f, "${params.tempo}%")
            }
            item {
                GaugeBar("Risco", params.riskTaking / 100f,
                    "${params.riskTaking}%")
            }
            item {
                GaugeBar("Passe direto", params.passingDirectness / 100f,
                    "${params.passingDirectness}%")
            }
            item {
                GaugeBar("Contrapressão", params.counterPressing / 100f,
                    "${params.counterPressing}%")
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

        // Coluna 2: substituição sai/entra.
        LazyColumn(
            Modifier.weight(1.1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item { SectionHeader(title = "Substituição") }
            item {
                Text(
                    "Sai (em campo)",
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                )
            }
            items(onPitch, key = { it.slotIndex }) { agent ->
                SelectablePlayerRow(
                    label = "${agent.assignedPosition.labelPt}  " +
                        (inputsById[agent.playerId]?.base?.name ?: "—"),
                    overall = inputsById[agent.playerId]?.state?.currentOverall,
                    selected = playerOff == agent.playerId,
                    onClick = { playerOff = agent.playerId },
                )
            }
            item {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Entra (banco)",
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                )
            }
            if (benchAvailable.isEmpty()) {
                item {
                    EmptyState("Banco vazio: ninguém disponível para entrar.")
                }
            }
            items(benchAvailable, key = { it.playerId.value }) { candidate ->
                SelectablePlayerRow(
                    label = "${candidate.assignedPosition.labelPt}  " +
                        candidate.base.name,
                    overall = candidate.state.currentOverall,
                    selected = playerOn == candidate.playerId,
                    onClick = { playerOn = candidate.playerId },
                )
            }
            item {
                Spacer(Modifier.height(8.dp))
                PrimaryButton(
                    label = "Confirmar substituição",
                    enabled = playerOff != null && playerOn != null && !matchOver,
                    disabledReason = when {
                        matchOver -> "A partida já terminou."
                        playerOff == null || playerOn == null ->
                            "Escolha quem sai e quem entra."
                        else -> null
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
        }

        // Coluna 3: mentalidade (preset) com custo visível.
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { SectionHeader(title = "Mentalidade") }
            items(TacticalPresets.ALL, key = { it.id }) { option ->
                val isCurrent = option.id == preset.id
                PmCard(
                    title = option.name + if (isCurrent) " · atual" else "",
                    highlight = isCurrent,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (!isCurrent && !matchOver) {
                            onCommand(
                                MatchCommand.ChangePreset(
                                    minute = minute,
                                    side = live.userSide,
                                    newPreset = option,
                                ),
                            )
                        }
                    },
                ) {
                    Text(
                        presetCostPt(option),
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectablePlayerRow(
    label: String,
    overall: Int?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PmLayout.minTouchTarget)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = PmType.body,
            color = if (selected) {
                tokens.textOnAccent.toComposeColor()
            } else {
                tokens.textPrimary.toComposeColor()
            },
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (overall != null) {
            Text(
                overall.toString(),
                style = PmType.bodyStrong,
                color = if (selected) {
                    tokens.textOnAccent.toComposeColor()
                } else {
                    tokens.textPrimary.toComposeColor()
                },
            )
        }
    }
}
