package com.kaiser.promanager.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import com.kaiser.promanager.core.presentation.match.FormationLayout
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
 * Redimensionamento Redmi horizontal: chrome em duas faixas (placar 52dp
 * + abas/controles 44dp na mesma linha) e cada aba desenhada para caber
 * nos ~279dp de conteúdo sem rolagem de chrome — só listas inerentemente
 * longas (eventos, sai/entra, faixa do banco) rolam.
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
    var preMatchDismissed by remember(live.match.id) {
        mutableStateOf(false)
    }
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

    // Orçamento de altura do Redmi horizontal (~393dp úteis, barras do
    // sistema ocultas): placar 52 + abas/controles 44 + respiros 18 = 114dp
    // de chrome; o conteúdo fica com ~279dp. Antes eram três faixas
    // empilhadas (placar + abas + reprodução) comendo ~188dp e achatando
    // o campo. Reprodução mora na mesma linha das abas; o pause, no placar.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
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
        Row(
            modifier = Modifier.fillMaxWidth().height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MatchTabs(
                labels = listOf(
                    "Campo", "Resumo", "Estatísticas", "Escalações", "Táticas",
                ),
                selectedIndex = tab.ordinal,
                onSelect = { tab = MatchTab.entries[it] },
                modifier = Modifier.weight(1f),
            )
            if (finished) {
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
                SpeedSelector(speed = speed, onSpeed = {
                    speed = it
                    clock.speed = it
                })
                CompactActionButton(
                    label = "Lance",
                    icon = Icons.Filled.SkipNext,
                    description = "Próximo lance",
                ) {
                    val next = director.markers.firstOrNull {
                        it.culminationMinute > clock.timeMinute + 0.001
                    }
                    if (next != null) {
                        clock.seekToEvent(next.eventIndex)
                        timeMinute = clock.timeMinute
                    }
                }
                CompactActionButton(
                    label = "Fim",
                    icon = Icons.Filled.FastForward,
                    description = "Saltar para o fim do jogo",
                ) {
                    clock.pause()
                    playing = false
                    clock.seekTo(clock.durationMinute)
                    timeMinute = clock.timeMinute
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                MatchTab.PITCH -> PitchView(
                    live = live,
                    scene = scene,
                    director = director,
                    timeMinute = timeMinute,
                    homeColor = homeColor,
                    awayColor = awayColor,
                    visibleLines = visibleLines,
                    showPreMatch = !preMatchDismissed && !playing &&
                        timeMinute <= 0.0 &&
                        scene.period == MatchPeriod.FIRST_HALF,
                    onStartMatch = {
                        preMatchDismissed = true
                        if (!playing) togglePlay()
                    },
                    onDismissPreMatch = { preMatchDismissed = true },
                    onResume = { if (!playing) togglePlay() },
                    onOpenEvents = { tab = MatchTab.OVERVIEW },
                    onOpenTactics = { tab = MatchTab.TACTICS },
                )
                MatchTab.OVERVIEW -> OverviewView(
                    live = live,
                    scene = scene,
                    director = director,
                    timeMinute = timeMinute,
                    durationMinute = clock.durationMinute,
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
 * Placar no topo, padrão FM Mobile, em 52dp: competição e nomes completos
 * à esquerda, escudos/siglas/placar no centro, relógio em pílula e pause
 * à direita. Pênaltis entram ao lado do relógio, nunca numa segunda linha
 * que empurre o campo para baixo.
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
    val shootoutHome = scene.homeShootoutGoals
    val shootoutAway = scene.awayShootoutGoals
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(PmLayout.cardRadius))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        homeColor.copy(alpha = 0.30f),
                        tokens.surface.toComposeColor(),
                        tokens.surface.toComposeColor(),
                        awayColor.copy(alpha = 0.30f),
                    ),
                ),
            )
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(PmLayout.cardRadius))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
        CrestSlot(name = live.homeName, primaryColor = homeColor, size = 34.dp)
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
        CrestSlot(name = live.awayName, primaryColor = awayColor, size = 34.dp)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (shootoutHome != null && shootoutAway != null) {
                    Text(
                        "pênaltis $shootoutHome×$shootoutAway",
                        style = PmType.meta,
                        color = tokens.warning.toComposeColor(),
                        maxLines = 1,
                    )
                }
                val clockTransition = rememberInfiniteTransition(
                    label = "clockPulse",
                )
                val clockAlpha by clockTransition.animateFloat(
                    initialValue = 0.72f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(700),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "clockPulseAlpha",
                )
                val clockPulse =
                    if (playing && !finished) clockAlpha else 1f
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            tokens.accent.toComposeColor()
                                .copy(alpha = clockPulse),
                        )
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(
                        clockLabel(scene),
                        style = PmType.bodyStrong,
                        color = tokens.textOnAccent.toComposeColor(),
                        maxLines = 1,
                    )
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
                                contentDescription =
                                    if (playing) "Pausar" else "Reproduzir"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (playing) {
                                Icons.Filled.Pause
                            } else {
                                Icons.Filled.PlayArrow
                            },
                            contentDescription = null,
                            tint = tokens.textPrimary.toComposeColor(),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Abas da partida na linha dos controles: 44dp de altura e rótulo em 12sp
 * semibold para "Estatísticas"/"Escalações" caberem inteiras ao lado das
 * velocidades, sem reticências nem segunda faixa.
 */
@Composable
private fun MatchTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val railShape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(railShape)
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), railShape)
            .padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(railShape)
                    .background(
                        if (isSelected) {
                            tokens.accent.toComposeColor()
                        } else {
                            Color.Transparent
                        },
                    )
                    .clickable { onSelect(index) }
                    .semantics { selected = isSelected }
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = PmType.meta.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) {
                        tokens.textOnAccent.toComposeColor()
                    } else {
                        tokens.textSecondary.toComposeColor()
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Velocidades 0,5x–8x segmentadas: cinco alvos de 44×44dp, sempre visíveis. */
@Composable
private fun SpeedSelector(
    speed: PlaybackSpeed,
    onSpeed: (PlaybackSpeed) -> Unit,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(shape)
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaybackSpeed.entries.forEach { option ->
            val isSelected = option == speed
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(shape)
                    .background(
                        if (isSelected) {
                            tokens.accent.toComposeColor()
                        } else {
                            Color.Transparent
                        },
                    )
                    .clickable { onSpeed(option) }
                    .semantics {
                        contentDescription = "Velocidade ${option.label}"
                        selected = isSelected
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    style = PmType.meta.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) {
                        tokens.textOnAccent.toComposeColor()
                    } else {
                        tokens.textSecondary.toComposeColor()
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

/** Ação compacta da linha de controles (ícone + rótulo curto, 44dp). */
@Composable
private fun CompactActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(shape)
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.textPrimary.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
    }
}

/**
 * Pré-jogo em cena (fluxo do antigo que faltava): os dois times frente
 * a frente com formação/preset, força média dos 11 titulares (overall
 * atual real), coesão, capitão e maior overall em campo. Nada de
 * previsão inventada: é a entrada da partida, lida antes do apito.
 */
@Composable
private fun PreMatchScene(
    live: LiveMatch,
    homeColor: Color,
    awayColor: Color,
    onStartMatch: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(PmLayout.cardRadius))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        homeColor.copy(alpha = 0.34f),
                        tokens.background.toComposeColor()
                            .copy(alpha = 0.94f),
                        tokens.background.toComposeColor()
                            .copy(alpha = 0.94f),
                        awayColor.copy(alpha = 0.34f),
                    ),
                ),
            )
            .border(
                1.dp, tokens.border.toComposeColor(),
                RoundedCornerShape(PmLayout.cardRadius),
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.EmojiEvents,
                contentDescription = null,
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(20.dp),
            )
            Text(
                (live.competitionName ?: "Partida") + " · pré-jogo",
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Seu time: " + if (live.userSide == MatchSide.HOME) {
                    live.homeName
                } else {
                    live.awayName
                },
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PreMatchTeamColumn(
                live = live,
                side = MatchSide.HOME,
                teamColor = homeColor,
                modifier = Modifier.weight(1f),
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "×",
                    style = PmType.display,
                    color = tokens.accent.toComposeColor(),
                    maxLines = 1,
                )
                PrimaryButton(
                    label = "Apitar o início",
                    icon = Icons.Filled.PlayArrow,
                    onClick = onStartMatch,
                )
                SecondaryButton(
                    label = "Ver o campo",
                    onClick = onDismiss,
                )
            }
            PreMatchTeamColumn(
                live = live,
                side = MatchSide.AWAY,
                teamColor = awayColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PreMatchTeamColumn(
    live: LiveMatch,
    side: MatchSide,
    teamColor: Color,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalTokens.current
    val team = if (side == MatchSide.HOME) {
        live.session.input.home
    } else {
        live.session.input.away
    }
    val clubName = if (side == MatchSide.HOME) live.homeName else live.awayName
    val average = team.starters
        .map { it.state.currentOverall }.average()
    val star = team.starters.maxByOrNull { it.state.currentOverall }
    val captain = team.captainId?.let { captainId ->
        (team.starters + team.bench)
            .firstOrNull { it.playerId == captainId }
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        CrestSlot(clubName, teamColor, size = 42.dp)
        Text(
            clubName,
            style = PmType.blockTitle,
            color = tokens.textPrimary.toComposeColor(),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${team.preset.formation} · ${team.preset.name}",
            style = PmType.bodyStrong,
            color = teamColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "Força média dos titulares " +
                formatDecimal(average) +
                " · coesão ${team.cohesion}",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (star != null) {
            Text(
                "Destaque: ${star.base.name} " +
                    "(${star.assignedPosition.labelPt} · OVR " +
                    "${star.state.currentOverall})",
                style = PmType.meta,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            (captain?.let { "Capitão: ${it.base.name} · " } ?: "") +
                "banco com ${team.bench.size}",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Intervalo em cena: painel lateral com placar do prefixo, quem fez os
 * gols, finalizações/xG/cartões até aqui e a leitura do treinador
 * derivada do estado real (placar do seu lado, amarelos em risco,
 * substituições já usadas). Ajustar continua na aba Táticas.
 */
@Composable
private fun HalfTimeScenePanel(
    live: LiveMatch,
    scene: SceneSnapshot,
    director: MatchSceneDirector,
    timeMinute: Double,
    onResume: () -> Unit,
    onOpenTactics: () -> Unit,
    modifier: Modifier = Modifier,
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
    val userGoals = if (live.userSide == MatchSide.HOME) {
        scene.homeGoals
    } else {
        scene.awayGoals
    }
    val rivalGoals = if (live.userSide == MatchSide.HOME) {
        scene.awayGoals
    } else {
        scene.homeGoals
    }
    val userPrefix = if (live.userSide == MatchSide.HOME) home else away
    val booked = events.filterIsInstance<MatchEvent.YellowCard>()
        .filter { it.side == live.userSide }
        .mapNotNull { names[it.playerId] }
        .distinct()
    val reading = when {
        userGoals > rivalGoals ->
            "Você vai para o vestiário vencendo: segurar o ritmo " +
                "sem recuar demais protege o resultado."
        userGoals < rivalGoals ->
            "Você vai para o vestiário atrás: o segundo tempo pede " +
                "mais presença no ataque ou troca de mentalidade."
        scorers.isEmpty() ->
            "Sem gols até aqui: quem ajustar primeiro tende a " +
                "destravar o jogo."
        else ->
            "Tudo igual no placar: o detalhe do ajuste pode decidir " +
                "o segundo tempo."
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(PmLayout.cardRadius))
            .background(
                tokens.background.toComposeColor().copy(alpha = 0.94f),
            )
            .border(
                1.dp, tokens.border.toComposeColor(),
                RoundedCornerShape(PmLayout.cardRadius),
            )
            .heightIn(max = 212.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "INTERVALO",
                style = PmType.bodyStrong,
                color = tokens.accent.toComposeColor(),
                maxLines = 1,
            )
            Text(
                "${live.homeShortName} ${scene.homeGoals} × " +
                    "${scene.awayGoals} ${live.awayShortName}",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
            )
        }
        Text(
            if (scorers.isEmpty()) {
                "Sem gols no primeiro tempo."
            } else {
                scorers.joinToString(" · ") { goal ->
                    "${goal.minute}' ${surnameOf(
                        names[goal.shooterId] ?: "—",
                    )} (${if (goal.side == MatchSide.HOME) {
                        live.homeShortName
                    } else {
                        live.awayShortName
                    }})"
                }
            },
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "Finalizações ${home.shots} × ${away.shots} · no alvo " +
                "${home.onTarget} × ${away.onTarget} · xG " +
                "${formatDecimal(home.xg)} × ${formatDecimal(away.xg)}" +
                " · cartões ${home.yellow + home.red} × " +
                "${away.yellow + away.red}",
            style = PmType.meta,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            reading,
            style = PmType.body,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (booked.isNotEmpty()) {
            Text(
                "Amarelados do seu time: " +
                    booked.joinToString(", ") { surnameOf(it) } +
                    " — um segundo amarelo expulsa.",
                style = PmType.meta,
                color = tokens.warning.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            "Substituições do seu time até aqui: ${userPrefix.subs}.",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
                label = "2º tempo",
                icon = Icons.Filled.PlayArrow,
                onClick = onResume,
            )
            SecondaryButton(
                label = "Táticas",
                onClick = onOpenTactics,
            )
        }
    }
}

/**
 * Aba Campo no padrão FM Mobile: gramado em faixas ocupando a tela,
 * jogadores numerados nas cores dos times sobre a cena determinística,
 * comentários em faixa inferior de 60dp e substituição/mentalidade no
 * canto logo acima dela. O retângulo do campo e os jogadores são mapeados
 * só na área acima da faixa — ninguém joga escondido atrás do comentário —
 * e o diâmetro do marcador escala com a altura real (24–32dp), para o
 * campo não achatar no Redmi horizontal.
 */
@Composable
private fun PitchView(
    live: LiveMatch,
    scene: SceneSnapshot,
    director: MatchSceneDirector,
    timeMinute: Double,
    homeColor: Color,
    awayColor: Color,
    visibleLines: List<CommentaryLine>,
    showPreMatch: Boolean,
    onStartMatch: () -> Unit,
    onDismissPreMatch: () -> Unit,
    onResume: () -> Unit,
    onOpenEvents: () -> Unit,
    onOpenTactics: () -> Unit,
) {
    val tokens = LocalTokens.current
    val names = remember(live.match.id) {
        allInputs(live).associate { it.playerId to it.base.name }
    }
    val preset = currentPreset(live, scene)
    val commentaryHeight = 60.dp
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
        val playHeight = (maxHeight - commentaryHeight).coerceAtLeast(80.dp)
        val diameter = (playHeight.value * 0.135f).coerceIn(24f, 32f).dp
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
            // Linhas só na área jogável, acima da faixa de comentários.
            val playH = size.height - commentaryHeight.toPx()
            val marginX = (size.width * PITCH_MARGIN_X).toFloat()
            val marginY = (playH * PITCH_MARGIN_Y).toFloat()
            val fieldW = size.width - marginX * 2
            val fieldH = playH - marginY * 2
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
        // Só quem está com a bola ganha nome embaixo, como no FM Mobile:
        // 22 nomes permanentes virariam densidade, não informação.
        scene.agents.forEach { agent ->
            val marker = if (agent.hasBall) diameter + 4.dp else diameter
            val baseColor = if (agent.side == MatchSide.HOME) homeColor else awayColor
            val fx = (PITCH_MARGIN_X + agent.position.x * (1.0 - 2 * PITCH_MARGIN_X)).toFloat()
            val fy = (PITCH_MARGIN_Y + agent.position.y * (1.0 - 2 * PITCH_MARGIN_Y)).toFloat()
            Column(
                modifier = Modifier.offset(
                    x = (maxWidth * fx - marker / 2)
                        .coerceIn(0.dp, (maxWidth - marker).coerceAtLeast(0.dp)),
                    y = (playHeight * fy - marker / 2)
                        .coerceIn(0.dp, (playHeight - marker).coerceAtLeast(0.dp)),
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(marker)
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
                        style = PmType.meta.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                    )
                }
                if (agent.isDown || !agent.isOnPitch) {
                    Box(
                        Modifier
                            .width(marker)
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
                if (agent.hasBall) {
                    val ownerName = names[agent.playerId]
                    if (ownerName != null) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 110.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    tokens.background.toComposeColor()
                                        .copy(alpha = 0.82f),
                                )
                                .padding(horizontal = 8.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = surnameOf(ownerName),
                                style = PmType.meta,
                                color = tokens.textPrimary.toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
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
                    y = playHeight * ballFy - ballSize / 2 + 5.dp,
                )
                .size(ballSize)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f)),
        )
        Box(
            Modifier
                .offset(
                    x = maxWidth * ballFx - ballSize / 2,
                    y = playHeight * ballFy - ballSize / 2 -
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
                .padding(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.background.toComposeColor().copy(alpha = 0.82f))
                .padding(horizontal = 12.dp, vertical = 5.dp),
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

        // Intervalo em cena (sheet do antigo virando painel lateral,
        // sem cobrir o campo inteiro): placar, prefixo e leitura do
        // treinador derivada só do que já foi assistido.
        if (scene.period == MatchPeriod.HALF_TIME) {
            HalfTimeScenePanel(
                live = live,
                scene = scene,
                director = director,
                timeMinute = timeMinute,
                onResume = onResume,
                onOpenTactics = onOpenTactics,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .width(308.dp),
            )
        }

        // Pré-jogo em cena: confronto, formações/presets, força média
        // dos titulares, coesão, capitães e destaques — tudo da
        // entrada real da partida, antes do apito.
        if (showPreMatch) {
            PreMatchScene(
                live = live,
                homeColor = homeColor,
                awayColor = awayColor,
                onStartMatch = onStartMatch,
                onDismiss = onDismissPreMatch,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(8.dp)
                    .fillMaxWidth()
                    .height(playHeight - 16.dp),
            )
        }

        // Controles de canto (FM Mobile): substituição e mentalidade,
        // logo acima da faixa de comentários, sem sobrepor o texto.
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = commentaryHeight + 8.dp),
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

        // Faixa inferior de comentários: última linha em destaque (até 2
        // linhas) e anterior esmaecida em 1 linha, dentro dos 60dp.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(commentaryHeight)
                .background(tokens.background.toComposeColor().copy(alpha = 0.90f))
                .clickable(onClick = onOpenEvents)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val lastTwo = visibleLines.takeLast(2)
            if (lastTwo.isEmpty()) {
                Text(
                    "A partida vai começar. Toque em reproduzir.",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                )
            }
            lastTwo.forEachIndexed { index, line ->
                val isLast = index == lastTwo.lastIndex
                Text(
                    "${line.minute}'  ${line.text}",
                    style = if (isLast) PmType.bodyStrong else PmType.meta,
                    color = if (isLast) {
                        tokens.textPrimary.toComposeColor()
                    } else {
                        tokens.textSecondary.toComposeColor()
                    },
                    maxLines = if (isLast) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Sobrenome para rótulo curto no campo/escalação (nome cheio vai na semântica). */
private fun surnameOf(name: String): String =
    name.trim().split(Regex("\\s+")).lastOrNull()?.takeIf { it.isNotEmpty() }
        ?: name

private const val PITCH_MARGIN_X = 0.03
private const val PITCH_MARGIN_Y = 0.05

/**
 * Resumo do antigo, horizontal: quatro mini estatísticas numa linha só
 * (54dp), gols à esquerda e linha do tempo de eventos à direita ocupando
 * o resto da altura. Lance ainda não assistido não vaza o texto; tocar
 * num evento salta para ele no campo. Só as listas rolam — é o conteúdo
 * inerentemente longo da aba, não o chrome.
 */
@Composable
private fun OverviewView(
    live: LiveMatch,
    scene: SceneSnapshot,
    director: MatchSceneDirector,
    timeMinute: Double,
    durationMinute: Double,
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
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStatCard(
                "Finalizações (${live.homeShortName} × ${live.awayShortName})",
                "${home.shots} × ${away.shots}",
                Modifier.weight(1f),
                homeFraction = tugFraction(
                    home.shots.toFloat(), away.shots.toFloat(),
                ),
                homeColor = homeColor,
                awayColor = awayColor,
            )
            MiniStatCard(
                "No alvo", "${home.onTarget} × ${away.onTarget}",
                Modifier.weight(1f),
                homeFraction = tugFraction(
                    home.onTarget.toFloat(), away.onTarget.toFloat(),
                ),
                homeColor = homeColor,
                awayColor = awayColor,
            )
            MiniStatCard(
                "xG",
                "${formatDecimal(home.xg)} × ${formatDecimal(away.xg)}",
                Modifier.weight(1f),
                homeFraction = tugFraction(
                    home.xg.toFloat(), away.xg.toFloat(),
                ),
                homeColor = homeColor,
                awayColor = awayColor,
            )
            MiniStatCard(
                "Cartões",
                "${home.yellow + home.red} × ${away.yellow + away.red}",
                Modifier.weight(1f),
                homeFraction = tugFraction(
                    (home.yellow + home.red).toFloat(),
                    (away.yellow + away.red).toFloat(),
                ),
                homeColor = homeColor,
                awayColor = awayColor,
            )
        }
        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PmCard(
                title = "Gols",
                modifier = Modifier.weight(0.9f).fillMaxHeight(),
            ) {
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
            Column(Modifier.weight(1.5f).fillMaxHeight()) {
                SectionHeader(title = "Eventos")
                Spacer(Modifier.height(4.dp))
                EventTimelineStrip(
                    director = director,
                    timeMinute = timeMinute,
                    durationMinute = durationMinute,
                    homeColor = homeColor,
                    awayColor = awayColor,
                    live = live,
                    onSeekEvent = onSeekEvent,
                )
                Spacer(Modifier.height(4.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(lines, key = { it.eventIndex }) { line ->
                        val marker = director.markers
                            .getOrNull(line.eventIndex)
                        val reached = marker
                            ?.let { it.culminationMinute <= timeMinute } == true
                        val previous = lines
                            .getOrNull(lines.indexOf(line) - 1)
                        Column {
                            if (previous == null ||
                                periodLabelOf(previous.minute) !=
                                periodLabelOf(line.minute)
                            ) {
                                Text(
                                    periodLabelOf(line.minute),
                                    style = PmType.meta.copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                    modifier = Modifier.padding(
                                        start = 4.dp, top = 2.dp,
                                        bottom = 2.dp,
                                    ),
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(
                                        min = PmLayout.minTouchTarget,
                                    )
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (reached) {
                                            tokens.surfaceElevated
                                                .toComposeColor()
                                        } else {
                                            tokens.surface
                                                .toComposeColor()
                                        },
                                    )
                                    .clickable {
                                        onSeekEvent(line.eventIndex)
                                    }
                                    .padding(
                                        horizontal = 10.dp,
                                        vertical = 6.dp,
                                    ),
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(10.dp),
                            ) {
                                EventKindBadge(
                                    kind = marker?.kind,
                                    reached = reached,
                                )
                                Text(
                                    "${line.minute}'",
                                    style = PmType.bodyStrong,
                                    color = tokens.accent.toComposeColor(),
                                    modifier = Modifier.width(40.dp),
                                    textAlign = TextAlign.End,
                                )
                                Text(
                                    if (reached) {
                                        line.text
                                    } else {
                                        "Lance ainda não assistido"
                                    },
                                    style = PmType.body,
                                    color = if (reached) {
                                        tokens.textPrimary
                                            .toComposeColor()
                                    } else {
                                        tokens.textSecondary
                                            .toComposeColor()
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun periodLabelOf(minute: Int): String = when {
    minute <= 45 -> "1º tempo"
    minute <= 90 -> "2º tempo"
    else -> "Prorrogação"
}

/** Selo do tipo de lance na timeline; futuro fica neutro (sem spoiler). */
@Composable
private fun EventKindBadge(kind: EventMarkerKind?, reached: Boolean) {
    val tokens = LocalTokens.current
    val tint = if (!reached) {
        tokens.border.toComposeColor()
    } else {
        when (kind) {
            EventMarkerKind.GOAL -> tokens.success.toComposeColor()
            EventMarkerKind.RED_CARD -> tokens.error.toComposeColor()
            EventMarkerKind.YELLOW_CARD,
            EventMarkerKind.INJURY -> tokens.warning.toComposeColor()
            else -> tokens.accent.toComposeColor()
        }
    }
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.18f))
            .border(1.dp, tint.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            reached && kind == EventMarkerKind.YELLOW_CARD ->
                Box(
                    Modifier
                        .size(width = 9.dp, height = 13.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tokens.warning.toComposeColor()),
                )
            reached && kind == EventMarkerKind.RED_CARD ->
                Box(
                    Modifier
                        .size(width = 9.dp, height = 13.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tokens.error.toComposeColor()),
                )
            else -> Icon(
                imageVector = when {
                    !reached -> Icons.Filled.Flag
                    kind == EventMarkerKind.GOAL ||
                        kind == EventMarkerKind.CHANCE ->
                        Icons.Filled.SportsSoccer
                    kind == EventMarkerKind.INJURY ->
                        Icons.Filled.Healing
                    kind == EventMarkerKind.SUBSTITUTION ->
                        Icons.Filled.SwapHoriz
                    kind == EventMarkerKind.PRESET_CHANGE ->
                        Icons.Filled.Settings
                    kind == EventMarkerKind.HALF_TIME ||
                        kind == EventMarkerKind.FULL_TIME ->
                        Icons.Filled.CheckCircle
                    else -> Icons.Filled.Flag
                },
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/**
 * Timeline horizontal dos lances já assistidos: progresso até o
 * instante atual, marcos de 0/45/90 e um ponto por evento culminado
 * (gol maior, na cor do time). Lance futuro não é plotado — posição e
 * tipo adiantariam o jogo. Tocar num ponto salta para o lance.
 */
@Composable
private fun EventTimelineStrip(
    live: LiveMatch,
    director: MatchSceneDirector,
    timeMinute: Double,
    durationMinute: Double,
    homeColor: Color,
    awayColor: Color,
    onSeekEvent: (Int) -> Unit,
) {
    val tokens = LocalTokens.current
    val duration = durationMinute.coerceAtLeast(1.0)
    val reachedMarkers = director.markers.filter {
        it.culminationMinute <= timeMinute &&
            it.kind != EventMarkerKind.KICK_OFF
    }
    fun sideOf(eventIndex: Int): MatchSide? =
        when (val event = live.session.detail.events
            .getOrNull(eventIndex)) {
            is MatchEvent.Chance -> event.side
            is MatchEvent.YellowCard -> event.side
            is MatchEvent.RedCard -> event.side
            is MatchEvent.Injury -> event.side
            is MatchEvent.SubstitutionMade -> event.side
            is MatchEvent.PresetChanged -> event.side
            else -> null
        }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(tokens.surface.toComposeColor())
                .border(
                    1.dp, tokens.border.toComposeColor(),
                    RoundedCornerShape(8.dp),
                )
                .semantics {
                    contentDescription = "Timeline: " +
                        "${reachedMarkers.size} lance(s) assistido(s) " +
                        "até o minuto ${timeMinute.toInt()}"
                },
        ) {
            val trackWidth = maxWidth - 24.dp
            Box(
                Modifier
                    .offset(x = 12.dp, y = 14.dp)
                    .width(trackWidth)
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.surfaceElevated.toComposeColor()),
            )
            Box(
                Modifier
                    .offset(x = 12.dp, y = 14.dp)
                    .width(
                        trackWidth *
                            (timeMinute / duration).toFloat()
                                .coerceIn(0f, 1f),
                    )
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.accent.toComposeColor()),
            )
            listOf(0, 45, 90).forEach { tick ->
                if (tick.toDouble() <= duration) {
                    Box(
                        Modifier
                            .offset(
                                x = 12.dp + trackWidth *
                                    (tick / duration).toFloat() - 1.dp,
                                y = 10.dp,
                            )
                            .width(2.dp)
                            .height(11.dp)
                            .background(
                                tokens.textSecondary.toComposeColor(),
                            ),
                    )
                }
            }
            reachedMarkers.forEach { marker ->
                val isGoal = marker.kind == EventMarkerKind.GOAL
                val dotSize = if (isGoal) 16.dp else 10.dp
                val color = when (sideOf(marker.eventIndex)) {
                    MatchSide.HOME -> homeColor
                    MatchSide.AWAY -> awayColor
                    null -> tokens.accent.toComposeColor()
                }
                Box(
                    modifier = Modifier
                        .offset(
                            x = 12.dp + trackWidth *
                                (marker.minute / duration).toFloat() -
                                dotSize / 2,
                            y = 15.dp - dotSize / 2,
                        )
                        .size(dotSize)
                        .clip(CircleShape)
                        .background(color)
                        .border(2.dp, Color.White, CircleShape)
                        .clickable { onSeekEvent(marker.eventIndex) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "0'",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
            Text(
                "45'",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
            Text(
                "${duration.toInt()}'",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
    }
}

/** Fração do mandante numa disputa casa×visitante; 0,5 sem dado. */
private fun tugFraction(home: Float, away: Float): Float {
    val total = home + away
    return if (total > 0f) (home / total).coerceIn(0.04f, 0.96f) else 0.5f
}

@Composable
private fun MiniStatCard(
    label: String,
    value: String,
    modifier: Modifier,
    homeFraction: Float = 0.5f,
    homeColor: Color? = null,
    awayColor: Color? = null,
) {
    val tokens = LocalTokens.current
    Column(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(PmLayout.cardRadius))
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(PmLayout.cardRadius))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            label.uppercase(),
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            value,
            style = PmType.screenTitle,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
        if (homeColor != null && awayColor != null) {
            val animated by animateFloatAsState(
                targetValue = homeFraction,
                animationSpec = tween(550),
                label = "miniStatTug",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp)),
            ) {
                Box(
                    Modifier.weight(animated.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .background(homeColor),
                )
                Box(
                    Modifier.weight((1f - animated).coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .background(awayColor),
                )
            }
        }
    }
}

/**
 * Estatísticas do antigo em duas colunas (ataque+disciplina | gerais+
 * eficiência), barras comparadas espelhadas numa linha só por estatística:
 * tudo cabe nos ~279dp de conteúdo sem rolagem. Só o prefixo assistido;
 * posse/passes/escanteios/faltas são total do motor e só aparecem no apito
 * final — antes disso a coluna mostra eficiência derivada do prefixo
 * (xG por finalização e conversão), nunca número adiantado.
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
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            Modifier.weight(1f).fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MatchSectionLabel("Ataque · ${live.homeShortName} × ${live.awayShortName}")
            StatComparisonRow(
                "Gols", home.goals.toFloat(), away.goals.toFloat(),
                homeColor, awayColor,
            )
            StatComparisonRow(
                "Finalizações", home.shots.toFloat(), away.shots.toFloat(),
                homeColor, awayColor,
            )
            StatComparisonRow(
                "No alvo",
                home.onTarget.toFloat(), away.onTarget.toFloat(),
                homeColor, awayColor,
            )
            StatComparisonRow(
                "xG", home.xg.toFloat(), away.xg.toFloat(),
                homeColor, awayColor, decimal = true,
            )
            StatComparisonRow(
                "Defesas", home.saves.toFloat(), away.saves.toFloat(),
                homeColor, awayColor,
            )
            MatchSectionLabel("Disciplina")
            StatComparisonRow(
                "Amarelos", home.yellow.toFloat(), away.yellow.toFloat(),
                homeColor, awayColor,
            )
            StatComparisonRow(
                "Vermelhos", home.red.toFloat(), away.red.toFloat(),
                homeColor, awayColor,
            )
            StatComparisonRow(
                "Substituições", home.subs.toFloat(), away.subs.toFloat(),
                homeColor, awayColor,
            )
        }
        Column(
            Modifier.weight(1f).fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MatchSectionLabel("Gerais e passes · até o minuto ${scene.clockMinute}")
            if (fullTime) {
                StatComparisonRow(
                    "Posse de bola",
                    detail.homeStats.possessionPercent.toFloat(),
                    detail.awayStats.possessionPercent.toFloat(),
                    homeColor, awayColor, suffix = "%",
                )
                StatComparisonRow(
                    "Passes",
                    detail.homeStats.passes.toFloat(),
                    detail.awayStats.passes.toFloat(),
                    homeColor, awayColor,
                )
                StatComparisonRow(
                    "Precisão de passe",
                    detail.homeStats.passAccuracyPercent.toFloat(),
                    detail.awayStats.passAccuracyPercent.toFloat(),
                    homeColor, awayColor, suffix = "%",
                )
                StatComparisonRow(
                    "Escanteios",
                    detail.homeStats.corners.toFloat(),
                    detail.awayStats.corners.toFloat(),
                    homeColor, awayColor,
                )
                StatComparisonRow(
                    "Faltas",
                    detail.homeStats.fouls.toFloat(),
                    detail.awayStats.fouls.toFloat(),
                    homeColor, awayColor,
                )
            } else {
                Text(
                    "Posse, passes, escanteios e faltas fecham no apito " +
                        "final: o motor entrega o total da partida, e " +
                        "mostrar antes adiantaria o que ainda não foi " +
                        "assistido. Estilos em campo: " +
                        "${live.session.input.home.preset.name} × " +
                        "${live.session.input.away.preset.name}.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            MatchSectionLabel("Eficiência do prefixo assistido")
            StatComparisonRow(
                "xG por finalização",
                if (home.shots > 0) (home.xg / home.shots).toFloat() else 0f,
                if (away.shots > 0) (away.xg / away.shots).toFloat() else 0f,
                homeColor, awayColor, decimal = true,
            )
            StatComparisonRow(
                "Conversão",
                if (home.shots > 0) home.goals * 100f / home.shots else 0f,
                if (away.shots > 0) away.goals * 100f / away.shots else 0f,
                homeColor, awayColor, suffix = "%",
            )
        }
    }
}

/** Rótulo de seção compacto das abas da partida (18dp, não empurra conteúdo). */
@Composable
private fun MatchSectionLabel(title: String) {
    val tokens = LocalTokens.current
    Text(
        text = title.uppercase(),
        style = PmType.meta.copy(fontWeight = FontWeight.SemiBold),
        color = tokens.accent.toComposeColor(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

/**
 * Barra comparada espelhada do antigo numa linha só (25dp): valor, barra,
 * rótulo central, barra, valor — nas cores dos dois times.
 */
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
    val homeTarget = if (maxValue > 0f) homeValue / maxValue else 0f
    val awayTarget = if (maxValue > 0f) awayValue / maxValue else 0f
    val homeRatio by animateFloatAsState(
        targetValue = homeTarget,
        animationSpec = tween(550),
        label = "statHomeBar",
    )
    val awayRatio by animateFloatAsState(
        targetValue = awayTarget,
        animationSpec = tween(550),
        label = "statAwayBar",
    )
    fun display(value: Float): String =
        (if (decimal) formatDecimal(value.toDouble()) else value.toInt().toString()) + suffix
    Row(
        Modifier.fillMaxWidth().height(25.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            display(homeValue),
            style = PmType.bodyStrong,
            color = if (homeValue > awayValue) {
                homeColor
            } else {
                tokens.textPrimary.toComposeColor()
            },
            modifier = Modifier.width(44.dp),
            textAlign = TextAlign.End,
            maxLines = 1,
        )
        Box(
            Modifier.weight(1f).height(6.dp)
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
        Text(
            label,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.width(132.dp),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            Modifier.weight(1f).height(6.dp)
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
        Text(
            display(awayValue),
            style = PmType.bodyStrong,
            color = if (awayValue > homeValue) {
                awayColor
            } else {
                tokens.textPrimary.toComposeColor()
            },
            modifier = Modifier.width(44.dp),
            maxLines = 1,
        )
    }
}

/**
 * Escalações do antigo como campo de formação (o `FormationPitch` dele):
 * os dois times lado a lado, titulares numerados na posição-base da vaga
 * (`FormationLayout` do núcleo, espelhado para o visitante), sobrenome e
 * overall embaixo, gols/assistências/cartões do prefixo assistido e banco
 * em faixa de chips. Os 22 titulares cabem sem rolagem; só a faixa do
 * banco rola na horizontal se houver mais reservas que largura. Nota só
 * no apito final.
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
    val byPosition = agents.groupBy { it.assignedPosition }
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
            CrestSlot(clubName, teamColor, size = 30.dp)
            Text(
                clubName,
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(teamColor.copy(alpha = 0.22f))
                    .border(
                        1.dp, teamColor.copy(alpha = 0.55f),
                        RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    "${team.preset.formation} · ${team.preset.name}",
                    style = PmType.meta.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(PmLayout.cardRadius)),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val pitch = tokens.pitch.toComposeColor()
                val line = tokens.pitchLine.toComposeColor()
                drawRect(pitch)
                val bands = 6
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
                val marginX = size.width * 0.02f
                val marginY = size.height * 0.04f
                val fieldW = size.width - marginX * 2
                val fieldH = size.height - marginY * 2
                val stroke = 2f
                drawRect(
                    line,
                    topLeft = Offset(marginX, marginY),
                    size = Size(fieldW, fieldH),
                    style = Stroke(width = stroke),
                )
                // Área do próprio gol (esquerda do mandante, direita do
                // visitante) e semicírculo do meio-campo na borda de ataque.
                val homeSide = side == MatchSide.HOME
                val boxX = if (homeSide) marginX else marginX + fieldW * 0.84f
                drawRect(
                    line,
                    topLeft = Offset(boxX, marginY + fieldH * 0.24f),
                    size = Size(fieldW * 0.16f, fieldH * 0.52f),
                    style = Stroke(width = stroke),
                )
                drawCircle(
                    line,
                    radius = fieldH * 0.20f,
                    center = Offset(
                        if (homeSide) marginX + fieldW else marginX,
                        marginY + fieldH / 2,
                    ),
                    style = Stroke(width = stroke),
                )
                val goalX = if (homeSide) marginX - 6f else marginX + fieldW
                drawRect(
                    Color.White.copy(alpha = 0.85f),
                    topLeft = Offset(goalX, marginY + fieldH * 0.44f),
                    size = Size(6f, fieldH * 0.12f),
                )
            }
            agents.forEach { agent ->
                val group = byPosition[agent.assignedPosition].orEmpty()
                val base = FormationLayout.baseRelative(
                    position = agent.assignedPosition,
                    duplicateIndex = group.indexOf(agent).coerceAtLeast(0),
                    duplicateCount = group.size.coerceAtLeast(1),
                    preset = team.preset,
                )
                // Profundidade canônica vai de ~0,05 (goleiro) a ~0,76
                // (centroavante): reescala para usar o meio-campo inteiro.
                val depth = ((base.x - 0.02) / 0.78).coerceIn(0.04, 0.96)
                val point = FormationLayout.toPitch(side, depth, base.y)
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
                val detail = listOfNotNull(
                    goalsOf(agent.playerId).takeIf { it > 0 }?.let { "${it}G" },
                    assistsOf(agent.playerId).takeIf { it > 0 }?.let { "${it}A" },
                    statusLabel.ifEmpty { null },
                    rating,
                ).joinToString(" · ")
                val markerWidth = 84.dp
                Column(
                    modifier = Modifier
                        .width(markerWidth)
                        .offset(
                            x = (maxWidth * point.x.toFloat() - markerWidth / 2)
                                .coerceIn(
                                    0.dp,
                                    (maxWidth - markerWidth).coerceAtLeast(0.dp),
                                ),
                            y = (maxHeight * point.y.toFloat() - 20.dp)
                                .coerceIn(
                                    0.dp,
                                    (maxHeight - 56.dp).coerceAtLeast(0.dp),
                                ),
                        )
                        .alpha(if (agent.isOnPitch) 1f else 0.55f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Box(
                            modifier = Modifier
                                .size(27.dp)
                                .clip(CircleShape)
                                .background(teamColor)
                                .border(2.dp, Color.White, CircleShape)
                                .semantics {
                                    contentDescription =
                                        (input?.base?.name ?: "jogador") +
                                            ", ${agent.assignedPosition.labelPt}" +
                                            (input?.state?.currentOverall
                                                ?.let { ", overall $it" } ?: "")
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                ((agent.slotIndex % 11) + 1).toString(),
                                style = PmType.meta.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                        if (red > 0 || yellow > 0) {
                            Box(
                                Modifier.size(width = 9.dp, height = 12.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (red > 0) {
                                            tokens.error.toComposeColor()
                                        } else {
                                            tokens.warning.toComposeColor()
                                        },
                                    ),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                tokens.background.toComposeColor()
                                    .copy(alpha = 0.82f),
                            )
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = surnameOf(
                                input?.base?.name
                                    ?: agent.playerId.value.toString(),
                            ) + (input?.state?.currentOverall
                                ?.let { " $it" } ?: ""),
                            style = PmType.meta,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (detail.isNotEmpty()) {
                        Text(
                            text = detail,
                            style = PmType.meta.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = tokens.warning.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Banco (${bench.size})",
                style = PmType.meta.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
            )
            if (bench.isEmpty() && subbedOff.isEmpty()) {
                Text(
                    "vazio neste momento",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                )
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(bench, key = { it.playerId.value }) { candidate ->
                    BenchChip(
                        label = "${candidate.assignedPosition.labelPt} " +
                            surnameOf(candidate.base.name) +
                            " ${candidate.state.currentOverall}",
                        teamColor = teamColor,
                        dimmed = false,
                    )
                }
                items(subbedOff) { sub ->
                    BenchChip(
                        label = "saiu ${sub.minute}' " + surnameOf(
                            inputsById[sub.playerOffId]?.base?.name ?: "—",
                        ),
                        teamColor = teamColor,
                        dimmed = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun BenchChip(label: String, teamColor: Color, dimmed: Boolean) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(tokens.surface.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), RoundedCornerShape(999.dp))
            .alpha(if (dimmed) 0.6f else 1f)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(10.dp).clip(CircleShape).background(teamColor),
        )
        Text(
            text = label,
            style = PmType.meta,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
        )
    }
}

/**
 * Táticas do antigo em três colunas que cabem sem rolagem de chrome:
 * ajustes ativos com gauges de uma linha (parâmetro real do preset, não
 * slider fingido) e auto-pause; substituição com sai|entra lado a lado e
 * confirmar fixo embaixo (antes o botão morava no fim da lista e exigia
 * rolar até ele); mentalidade com os 5 presets em linhas de 44dp e custo
 * curto visível antes do toque. Só as listas de jogadores rolam.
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
    val errorText = error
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
        Column(
            Modifier.weight(1.05f).fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            MatchSectionLabel("Ajustes táticos ativos")
            Text(
                "Mentalidade: ${preset.name} · formação ${preset.formation}",
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                presetCostPt(preset) +
                    ". Vale do minuto $minute, sem reescrever o assistido.",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
            if (errorText != null) {
                Text(
                    errorText,
                    style = PmType.bodyStrong,
                    color = tokens.error.toComposeColor(),
                )
            }
            // Grade 2 colunas: sete gauges em lista estouravam a altura.
            listOf(
                "Pressão" to params.pressingIntensity,
                "Linha defensiva" to params.defensiveLineHeight,
                "Largura" to params.width,
                "Ritmo" to params.tempo,
                "Risco" to params.riskTaking,
                "Passe direto" to params.passingDirectness,
                "Contrapressão" to params.counterPressing,
            ).chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (label, percent) ->
                        CompactGaugeCell(label, percent, Modifier.weight(1f))
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    "Pausar em gol, expulsão, lesão e intervalo",
                    style = PmType.body,
                    color = tokens.textPrimary.toComposeColor(),
                    modifier = Modifier.weight(1f),
                )
                PmChip(
                    label = if (autoPause) "Ligado" else "Desligado",
                    selected = autoPause,
                    onClick = { onAutoPause(!autoPause) },
                )
            }
        }

        // Coluna 2: substituição sai|entra, confirmar sempre visível.
        Column(
            Modifier.weight(1.4f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MatchSectionLabel("Substituição · suas até aqui: $subsUsed")
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        "Sai (em campo)",
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(onPitch, key = { it.slotIndex }) { agent ->
                            SelectablePlayerRow(
                                label = "${agent.assignedPosition.labelPt}  " +
                                    (inputsById[agent.playerId]?.base?.name
                                        ?: "—"),
                                overall = inputsById[agent.playerId]
                                    ?.state?.currentOverall,
                                selected = playerOff == agent.playerId,
                                onClick = { playerOff = agent.playerId },
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        "Entra (banco)",
                        style = PmType.bodyStrong,
                        color = tokens.textPrimary.toComposeColor(),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (benchAvailable.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(tokens.surface.toComposeColor())
                                .border(
                                    1.dp,
                                    tokens.border.toComposeColor(),
                                    RoundedCornerShape(10.dp),
                                )
                                .padding(
                                    horizontal = 12.dp, vertical = 10.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SwapHoriz,
                                contentDescription = null,
                                tint = tokens.accent.toComposeColor(),
                                modifier = Modifier.size(22.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Banco vazio",
                                    style = PmType.bodyStrong,
                                    color = tokens.textPrimary
                                        .toComposeColor(),
                                )
                                Text(
                                    "Ninguém disponível para entrar.",
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(
                                benchAvailable,
                                key = { it.playerId.value },
                            ) { candidate ->
                                SelectablePlayerRow(
                                    label =
                                        "${candidate.assignedPosition.labelPt}  " +
                                            candidate.base.name,
                                    overall = candidate.state.currentOverall,
                                    selected = playerOn == candidate.playerId,
                                    onClick = { playerOn = candidate.playerId },
                                )
                            }
                        }
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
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

        // Coluna 3: mentalidade (preset) com custo curto visível.
        Column(
            Modifier.weight(1.05f).fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MatchSectionLabel("Mentalidade")
            TacticalPresets.ALL.forEach { option ->
                val isCurrent = option.id == preset.id
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PmLayout.minTouchTarget)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isCurrent) {
                                tokens.surfaceElevated.toComposeColor()
                            } else {
                                tokens.surface.toComposeColor()
                            },
                        )
                        .border(
                            1.dp,
                            if (isCurrent) {
                                tokens.accent.toComposeColor()
                            } else {
                                tokens.border.toComposeColor()
                            },
                            RoundedCornerShape(10.dp),
                        )
                        .alpha(if (matchOver && !isCurrent) 0.55f else 1f)
                        .clickable {
                            if (!isCurrent && !matchOver) {
                                onCommand(
                                    MatchCommand.ChangePreset(
                                        minute = minute,
                                        side = live.userSide,
                                        newPreset = option,
                                    ),
                                )
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Mentalidade atual",
                                tint = tokens.accent.toComposeColor(),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        Text(
                            option.name +
                                if (isCurrent) " · atual" else "",
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        presetShortCostPt(option),
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (matchOver) {
                Text(
                    "A partida já terminou: mentalidade não muda mais.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
        }
    }
}

/** Gauge compacto em célula de grade: rótulo+valor, barra embaixo (32dp). */
@Composable
private fun CompactGaugeCell(label: String, percent: Int, modifier: Modifier) {
    val tokens = LocalTokens.current
    val fraction by animateFloatAsState(
        targetValue = (percent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(550),
        label = "compactGauge",
    )
    Column(
        modifier = modifier.height(32.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$percent%",
                style = PmType.tableNumber,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
            )
        }
        Box(
            Modifier.fillMaxWidth().height(7.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.surfaceElevated.toComposeColor()),
        ) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(fraction)
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.accent.toComposeColor()),
            )
        }
    }
}

/** Custo do preset em uma linha curta, dos mesmos parâmetros reais. */
private fun presetShortCostPt(preset: TacticalPreset): String {
    val p = preset.parameters
    val pressure = when {
        p.pressingIntensity >= 75 -> "pressão alta, cobra fadiga"
        p.pressingIntensity <= 35 -> "bloco baixo, poupa perna"
        else -> "pressão média"
    }
    val risk = when {
        p.riskTaking >= 70 -> "risco alto"
        p.riskTaking <= 35 -> "risco baixo"
        else -> "risco equilibrado"
    }
    return "$pressure · $risk · ${preset.formation}"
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
            .height(PmLayout.minTouchTarget)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.surface.toComposeColor()
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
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
        if (selected) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Selecionado",
                tint = tokens.textOnAccent.toComposeColor(),
                modifier = Modifier.size(18.dp),
            )
        }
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
