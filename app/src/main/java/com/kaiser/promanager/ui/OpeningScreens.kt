package com.kaiser.promanager.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.model.BoardInterviewQuestion
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.presentation.career.CareerCreationDraft
import com.kaiser.promanager.core.presentation.career.CareerCreationEngine
import com.kaiser.promanager.core.presentation.career.CareerCreationResult
import com.kaiser.promanager.core.presentation.career.CareerCreationStep
import com.kaiser.promanager.core.presentation.career.ClubSummary
import com.kaiser.promanager.core.presentation.saves.SaveMetadata
import com.kaiser.promanager.core.presentation.saves.SaveSlotId
import com.kaiser.promanager.core.presentation.saves.SaveSlotState
import com.kaiser.promanager.core.presentation.theme.AvatarAxis
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarSelection
import com.kaiser.promanager.core.presentation.theme.VisualThemes
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Fora da carreira: menu, slots (jogar/exportar/importar/apagar via SAF)
 * e criação. Premium com um foco por tela, sem drawer, sem botão morto.
 */

@Composable
fun MenuScreen(holder: AppHolder) {
    val tokens = LocalTokens.current
    val recent = holder.mostRecentOccupiedSlot()
    val meta = recent?.metadata
    val pkg = holder.dataPackage
    // Cor real do clube do save mais recente (pacote instalado); sem save
    // ou sem clube resolvido, o tint é o accent do tema — nunca cor inventada.
    val clubBase = meta?.userClubId?.let { pkg?.clubs?.get(it) }
    val primary = clubBase?.primaryColorArgb?.let { Color(it) }
        ?: tokens.accent.toComposeColor()
    var aboutSection by remember { mutableStateOf<String?>(null) }

    ClubTintBackground(primary = primary, modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(PmLayout.edgeInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Hero: marca desenhada + nome + fatos reais do pacote instalado.
            Column(Modifier.weight(1f)) {
                PitchMark(width = 320.dp)
                Spacer(Modifier.height(20.dp))
                Text(
                    "Pro Manager",
                    style = PmType.display,
                    color = tokens.textPrimary.toComposeColor(),
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .width(56.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(tokens.accent.toComposeColor()),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Manager de futebol horizontal: presets táticos que " +
                        "pesam na partida, base, treino e scout.",
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                )
                if (pkg != null) {
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        MenuFact(
                            Icons.Filled.EmojiEvents,
                            "${pkg.leagues.size} ligas",
                        )
                        MenuFact(
                            Icons.Filled.Shield,
                            "${pkg.clubs.size} clubes",
                        )
                        MenuFact(
                            Icons.Filled.Groups,
                            "${PtBrFormat.integer(pkg.players.size.toLong())} jogadores",
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.width(380.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (recent != null && meta != null) {
                    // Card Continuar: só metadados reais do save decodificado.
                    GlassSurface(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader(
                            title = "Continuar carreira",
                            icon = Icons.Filled.PlayArrow,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CrestSlot(
                                name = meta.userClubName ?: meta.managerName,
                                primaryColor = primary,
                                size = 56.dp,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    meta.userClubName ?: when {
                                        meta.isUnemployed -> "Sem clube"
                                        else -> "Clube sem nome no pacote"
                                    },
                                    style = PmType.blockTitle,
                                    color = tokens.textPrimary.toComposeColor(),
                                    maxLines = 1,
                                )
                                Text(
                                    "${meta.managerName} · temporada " +
                                        meta.seasonLabel,
                                    style = PmType.meta,
                                    color = tokens.textSecondary.toComposeColor(),
                                )
                            }
                        }
                        DetailLine("Data no jogo", meta.gameDate.toString())
                        DetailLine("Slot", recent.slot.labelPtBr)
                        PrimaryButton(
                            label = "Continuar",
                            enabled = !holder.isBusy,
                        ) { holder.loadSlot(recent.slot) }
                    }
                    PrimaryButton(
                        label = "Nova carreira",
                        enabled = !holder.isBusy,
                        onClick = holder::startCreation,
                    )
                } else {
                    // Sem save: card honesto, sem carreira de exemplo.
                    GlassSurface(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader(
                            title = "Comece sua carreira",
                            icon = Icons.Filled.SportsSoccer,
                        )
                        Text(
                            "Nenhuma carreira salva ainda. Crie seu " +
                                "treinador, escolha um clube e passe pela " +
                                "entrevista com o presidente.",
                            style = PmType.body,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        PrimaryButton(
                            label = "Nova carreira",
                            enabled = !holder.isBusy,
                            onClick = holder::startCreation,
                        )
                    }
                }
                SecondaryButton(
                    "Carreiras",
                    enabled = !holder.isBusy,
                    onClick = holder::openSlots,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PmChip(
                        label = "Sobre",
                        selected = aboutSection == "sobre",
                        icon = Icons.Filled.Info,
                        onClick = { aboutSection = "sobre" },
                    )
                    PmChip(
                        label = "Créditos",
                        selected = aboutSection == "creditos",
                        icon = Icons.Filled.Star,
                        onClick = { aboutSection = "creditos" },
                    )
                }
            }
        }
    }

    aboutSection?.let { section ->
        PmSheet(onDismiss = { aboutSection = null }) {
                PitchMark(width = 200.dp)
                Text(
                    if (section == "sobre") "Sobre o Pro Manager"
                    else "Créditos",
                    style = PmType.screenTitle,
                    color = tokens.textPrimary.toComposeColor(),
                )
                if (section == "sobre") {
                    Text(
                        "Manager de futebol em tela horizontal: você " +
                            "assume um clube, monta o elenco, define " +
                            "presets táticos que pesam na partida 2D, " +
                            "cuida da base sub-20, do treino e do scout, " +
                            "e responde à diretoria.",
                        style = PmType.body,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                    if (pkg != null) {
                        DetailLine("Ligas no pacote", pkg.leagues.size.toString())
                        DetailLine("Clubes no pacote", pkg.clubs.size.toString())
                        DetailLine(
                            "Jogadores no pacote",
                            PtBrFormat.integer(pkg.players.size.toLong()),
                        )
                        DetailLine(
                            "Versão do conteúdo",
                            pkg.contentVersion.toString(),
                        )
                    }
                    DetailLine("Versão do app", "1.0.0")
                    Text(
                        "Saves ficam neste aparelho, em slots com " +
                            "exportar/importar por arquivo.",
                        style = PmType.body,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                } else {
                    Text(
                        "Projeto pessoal do Kaiser: remaster horizontal " +
                            "do Pro Manager, reaproveitando as mecânicas " +
                            "do jogo original com núcleo, dados e " +
                            "interface refeitos.",
                        style = PmType.body,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                    DetailLine("Desenho e direção", "Kaiser")
                    DetailLine("Versão do app", "1.0.0")
                    if (pkg != null) {
                        DetailLine(
                            "Versão do conteúdo",
                            pkg.contentVersion.toString(),
                        )
                    }
                }
            PrimaryButton(label = "Fechar") { aboutSection = null }
        }
    }
}

/** Fato do pacote instalado no hero: ícone + número real, sem clique. */
@Composable
private fun MenuFact(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
) {
    val tokens = LocalTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.accent.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
        Text(
            label,
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
        )
    }
}

/**
 * Stepper visual da criação (Treinador → Clube → Entrevista →
 * Confirmação). Só apresentação: quem valida a ordem é o
 * CareerCreationEngine, como antes.
 */
@Composable
private fun CreationStepper(current: Int) {
    val tokens = LocalTokens.current
    val steps = listOf(
        "Treinador" to Icons.Filled.Person,
        "Clube" to Icons.Filled.Shield,
        "Entrevista" to Icons.Filled.Handshake,
        "Confirmação" to Icons.Filled.CheckCircle,
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        steps.forEachIndexed { index, (label, icon) ->
            val done = index < current
            val active = index == current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        when {
                            active -> tokens.accent.toComposeColor()
                            done -> tokens.surfaceElevated.toComposeColor()
                            else -> tokens.surface.toComposeColor()
                        },
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = if (done) Icons.Filled.Check else icon,
                    contentDescription = null,
                    tint = if (active) {
                        tokens.textOnAccent.toComposeColor()
                    } else {
                        tokens.textSecondary.toComposeColor()
                    },
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    label,
                    style = PmType.meta,
                    color = if (active) {
                        tokens.textOnAccent.toComposeColor()
                    } else {
                        tokens.textSecondary.toComposeColor()
                    },
                )
            }
            if (index < steps.lastIndex) {
                Box(
                    Modifier
                        .width(14.dp)
                        .height(2.dp)
                        .background(tokens.border.toComposeColor()),
                )
            }
        }
    }
}


/**
 * Sinal do campo horizontal em Canvas, mesma geometria do ícone
 * (campo deitado, linha do meio, círculo central, bola accent
 * deslocada). [progress] 0..1 desenha as linhas; 1 é o sinal fechado.
 */
@Composable
fun PitchMark(width: Dp = 260.dp, progress: Float = 1f) {
    val tokens = LocalTokens.current
    val pitch = tokens.pitch.toComposeColor()
    val line = tokens.pitchLine.toComposeColor()
    val accent = tokens.accent.toComposeColor()
    val p = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = Modifier
            .width(width)
            .height(width * 0.44f),
    ) {
        val stroke = size.height * 0.045f
        val inset = stroke / 2f
        val fieldSize = Size(size.width - stroke, size.height - stroke)
        val corner = CornerRadius(size.height * 0.09f)
        drawRoundRect(
            color = pitch.copy(alpha = p),
            topLeft = Offset(inset, inset),
            size = fieldSize,
            cornerRadius = corner,
        )
        drawRoundRect(
            color = line.copy(alpha = (p * 1.6f).coerceAtMost(1f)),
            topLeft = Offset(inset, inset),
            size = fieldSize,
            cornerRadius = corner,
            style = Stroke(width = stroke),
        )
        // Linha do meio, crescendo do centro.
        val halfLine = (size.height / 2f - inset) * p
        drawLine(
            color = line,
            start = Offset(size.width / 2f, size.height / 2f - halfLine),
            end = Offset(size.width / 2f, size.height / 2f + halfLine),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        // Círculo central desenhando-se.
        val radius = size.height * 0.30f
        drawArc(
            color = line,
            startAngle = -90f,
            sweepAngle = 360f * p,
            useCenter = false,
            topLeft = Offset(size.width / 2f - radius, size.height / 2f - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        // Bola accent deslocada, entra no fim do desenho.
        val ballAlpha = ((p - 0.65f) / 0.35f).coerceIn(0f, 1f)
        if (ballAlpha > 0f) {
            drawCircle(
                color = accent.copy(alpha = ballAlpha),
                radius = size.height * 0.075f,
                center = Offset(size.width * 0.675f, size.height * 0.35f),
            )
        }
    }
}

/**
 * Abertura premium: o sinal desenha-se em ~900 ms, nome abaixo, sem
 * slogan. Toque pula a animação; nunca atrasa o carregamento real —
 * quem decide sair daqui é o fim do boot, não o relógio.
 */
@Composable
fun SplashScreen(busyLabel: String?) {
    val tokens = LocalTokens.current
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 900,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        tokens.surfaceElevated.toComposeColor(),
                        tokens.background.toComposeColor(),
                    ),
                ),
            )
            .clickable { scope.launch { progress.snapTo(1f) } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            PitchMark(width = 340.dp, progress = progress.value)
            Spacer(Modifier.height(24.dp))
            Text(
                "Pro Manager",
                style = PmType.display,
                color = tokens.textPrimary.toComposeColor()
                    .copy(alpha = progress.value),
            )
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .width((56f * progress.value).dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.accent.toComposeColor()),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                busyLabel ?: "Carregando…",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
    }
}

@Composable
fun SlotsScreen(holder: AppHolder) {
    val tokens = LocalTokens.current
    val context = LocalContext.current
    var deleteCandidate by remember { mutableStateOf<SaveSlotState.Occupied?>(null) }
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    var importTargetSlot by remember { mutableStateOf<SaveSlotId?>(null) }
    var importPreview by remember {
        mutableStateOf<Pair<String, SaveMetadata>?>(null)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        val pending = pendingExport
        pendingExport = null
        if (uri != null && pending != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(pending.first.toByteArray(Charsets.UTF_8))
                }
                holder.noticeMessage = "Save exportado: ${pending.second}"
            } catch (failure: Exception) {
                holder.errorMessage =
                    "Não foi possível gravar o arquivo: ${failure.message}"
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                if (text == null) {
                    holder.errorMessage = "Não foi possível ler o arquivo."
                } else {
                    holder.previewImport(text) { metadata ->
                        importPreview = text to metadata
                    }
                }
            } catch (failure: Exception) {
                holder.errorMessage =
                    "Não foi possível ler o arquivo: ${failure.message}"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(PmLayout.edgeInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Carreiras",
                style = PmType.screenTitle,
                color = tokens.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
            SecondaryButton("Voltar", onClick = holder::backToMenu)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(holder.slots, key = { it.slot.number }) { slot ->
                when (slot) {
                    is SaveSlotState.Empty -> PmCard {
                        Text(
                            "${slot.slot.labelPtBr} · vazio",
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryButton(
                                "Nova carreira neste slot",
                                onClick = holder::startCreation,
                            )
                            SecondaryButton(
                                "Importar para este slot",
                                enabled = !holder.isBusy,
                            ) {
                                importTargetSlot = slot.slot
                                importLauncher.launch(arrayOf("*/*"))
                            }
                        }
                    }
                    is SaveSlotState.Occupied -> PmCard(highlight = true) {
                        Text(
                            slot.metadata.summaryPtBr(),
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        Text(
                            "${slot.slot.labelPtBr} · " +
                                "${slot.metadata.clubCount} clubes · " +
                                "${slot.metadata.playerCount} jogadores",
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton("Jogar") { holder.loadSlot(slot.slot) }
                            SecondaryButton(
                                "Exportar",
                                enabled = !holder.isBusy,
                            ) {
                                holder.exportSlot(slot.slot) { text, name ->
                                    pendingExport = text to name
                                    exportLauncher.launch(name)
                                }
                            }
                            SecondaryButton(
                                "Importar por cima",
                                enabled = !holder.isBusy,
                            ) {
                                importTargetSlot = slot.slot
                                importLauncher.launch(arrayOf("*/*"))
                            }
                            SecondaryButton("Apagar") { deleteCandidate = slot }
                        }
                    }
                    is SaveSlotState.Unreadable -> PmCard {
                        Text(
                            "${slot.slot.labelPtBr} · save ilegível",
                            style = PmType.bodyStrong,
                            color = tokens.error.toComposeColor(),
                        )
                        Text(
                            slot.error.messagePtBr,
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                        )
                        SecondaryButton(
                            "Importar por cima",
                            enabled = !holder.isBusy,
                        ) {
                            importTargetSlot = slot.slot
                            importLauncher.launch(arrayOf("*/*"))
                        }
                    }
                }
            }
        }
    }
    deleteCandidate?.let { candidate ->
        DecisionDialog(
            title = "Apagar esta carreira?",
            body = candidate.metadata.summaryPtBr() +
                "\nO save sai do slot e não volta.",
            confirmLabel = "Apagar save",
            onConfirm = {
                holder.deleteSlot(candidate.slot)
                deleteCandidate = null
            },
            onDismiss = { deleteCandidate = null },
        )
    }
    importPreview?.let { (text, metadata) ->
        val target = importTargetSlot
        val existing = holder.slots.firstOrNull { it.slot == target }
        DecisionDialog(
            title = "Importar para ${target?.labelPtBr ?: "slot"}?",
            body = "Entra: " + metadata.summaryPtBr() +
                when (existing) {
                    is SaveSlotState.Occupied ->
                        "\nSai (sobrescreve): " +
                            existing.metadata.summaryPtBr()
                    is SaveSlotState.Unreadable ->
                        "\nSai (sobrescreve): save ilegível atual."
                    else -> "\nO slot está vazio."
                },
            confirmLabel = "Importar",
            onConfirm = {
                importPreview = null
                if (target != null) {
                    holder.importToSlot(
                        target,
                        text,
                        confirmOverwrite =
                            existing !is SaveSlotState.Empty,
                    )
                }
            },
            onDismiss = { importPreview = null },
        )
    }
}

@Composable
fun DecisionDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalTokens.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated.toComposeColor(),
        title = {
            Text(title, style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor())
        },
        text = {
            Text(body, style = PmType.body,
                color = tokens.textSecondary.toComposeColor())
        },
        confirmButton = { PrimaryButton(confirmLabel, onClick = onConfirm) },
        dismissButton = { SecondaryButton("Cancelar", onClick = onDismiss) },
    )
}

// ---------------------------------------------------------- nova carreira

@Composable
fun CreationScreen(holder: AppHolder) {
    val draft = holder.draft ?: return
    AnimatedScreen(key = draft.step) {
    when (draft.step) {
        CareerCreationStep.MANAGER_PROFILE -> ManagerProfileStep(holder, draft)
        CareerCreationStep.CLUB_SELECTION -> ClubSelectionStep(holder, draft)
        CareerCreationStep.PRESIDENT_INTERVIEW -> InterviewStep(holder, draft)
        CareerCreationStep.CONFIRMATION -> ConfirmationStep(holder, draft)
        CareerCreationStep.COMPLETED -> Unit
    }
    }
}

private fun defaultAvatar(): ManagerAvatarSelection = ManagerAvatarSelection(
    skinToneId = ManagerAvatarCatalog.options(AvatarAxis.SKIN_TONE).first().id,
    hairStyleId = ManagerAvatarCatalog.options(AvatarAxis.HAIR_STYLE).first().id,
    hairColorId = ManagerAvatarCatalog.options(AvatarAxis.HAIR_COLOR).first().id,
    facialHairId = ManagerAvatarCatalog.options(AvatarAxis.FACIAL_HAIR).first().id,
    outfitId = ManagerAvatarCatalog.options(AvatarAxis.OUTFIT).first().id,
    outfitColorId = ManagerAvatarCatalog.options(AvatarAxis.OUTFIT_COLOR)
        .firstOrNull()?.id ?: "outfit-color-charcoal",
    accessoryId = ManagerAvatarCatalog.options(AvatarAxis.ACCESSORY).first().id,
)

private fun ManagerAvatarSelection.withOption(
    axis: AvatarAxis,
    optionId: String,
): ManagerAvatarSelection = when (axis) {
    AvatarAxis.SKIN_TONE -> copy(skinToneId = optionId)
    AvatarAxis.HAIR_STYLE -> copy(hairStyleId = optionId)
    AvatarAxis.HAIR_COLOR -> copy(hairColorId = optionId)
    AvatarAxis.FACIAL_HAIR -> copy(facialHairId = optionId)
    AvatarAxis.OUTFIT -> copy(outfitId = optionId)
    AvatarAxis.OUTFIT_COLOR -> copy(outfitColorId = optionId)
    AvatarAxis.ACCESSORY -> copy(accessoryId = optionId)
}

@Composable
private fun ManagerProfileStep(holder: AppHolder, draft: CareerCreationDraft) {
    val tokens = LocalTokens.current
    var name by remember(draft) { mutableStateOf(draft.managerName ?: "") }
    var avatar by remember(draft) {
        mutableStateOf(draft.avatar ?: defaultAvatar())
    }
    var themeId by remember(draft) {
        mutableStateOf(draft.themeId ?: VisualThemes.default.id)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(PmLayout.edgeInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Quem você é",
                style = PmType.screenTitle,
                color = tokens.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
            CreationStepper(current = 0)
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GlassSurface(modifier = Modifier.width(300.dp).fillMaxHeight()) {
                SectionHeader(
                    title = "Identidade",
                    icon = Icons.Filled.Person,
                )
                InitialsAvatar(name.ifBlank { null }, PmLayout.minifaceLargeSize)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do treinador") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SectionHeader(
                    title = "Tema",
                    icon = Icons.Filled.Palette,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(VisualThemes.all, key = { it.id }) { theme ->
                        val selected = theme.id == themeId
                        Box(
                            modifier = Modifier
                                .width(72.dp)
                                .height(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(theme.tokens.surface.toComposeColor())
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) {
                                        theme.tokens.accent.toComposeColor()
                                    } else {
                                        theme.tokens.border.toComposeColor()
                                    },
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable {
                                    themeId = theme.id
                                    // Prévia aplicada na hora, na própria tela.
                                    holder.selectTheme(theme)
                                }
                                .padding(6.dp),
                        ) {
                            Column {
                                Text(
                                    theme.displayName,
                                    style = PmType.meta,
                                    color = theme.tokens.textPrimary
                                        .toComposeColor(),
                                    maxLines = 2,
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Tema selecionado",
                                        tint = theme.tokens.accent
                                            .toComposeColor(),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    "O tema vale na hora e fica gravado na carreira.",
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassSurface(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    SectionHeader(
                        title = "Aparência",
                        icon = Icons.Filled.Face,
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            AvatarAxis.values().toList(),
                            key = { it.key },
                        ) { axis ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    axis.displayName,
                                    style = PmType.bodyStrong,
                                    color = tokens.textPrimary.toComposeColor(),
                                )
                                LazyRow(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp),
                                ) {
                                    items(
                                        ManagerAvatarCatalog.options(axis),
                                        key = { it.id },
                                    ) { option ->
                                        val selected =
                                            avatar.idFor(axis) == option.id
                                        PmChip(
                                            label = option.displayName,
                                            selected = selected,
                                            icon = if (selected) {
                                                Icons.Filled.CheckCircle
                                            } else {
                                                Icons.Filled.RadioButtonUnchecked
                                            },
                                            onClick = {
                                                avatar = avatar.withOption(
                                                    axis, option.id,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SecondaryButton("Cancelar", onClick = holder::cancelCreation)
                    PrimaryButton(
                        label = "Continuar",
                        enabled = name.isNotBlank(),
                        disabledReason = if (name.isBlank()) {
                            "Informe o nome do treinador para continuar."
                        } else {
                            null
                        },
                    ) {
                        when (val result =
                            CareerCreationEngine.submitManagerProfile(
                                draft, name, avatar, themeId,
                            )) {
                            is CareerCreationResult.Success ->
                                holder.updateDraft(result.value)
                            is CareerCreationResult.Failure ->
                                holder.errorMessage = result.error.message
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun ClubSelectionStep(holder: AppHolder, draft: CareerCreationDraft) {
    val tokens = LocalTokens.current
    val leagues = remember(draft.input) {
        CareerCreationEngine.leagueChoices(draft.input)
    }
    var leagueIndex by remember { mutableStateOf(0) }
    var selectedClub by remember(draft) { mutableStateOf<ClubSummary?>(null) }
    var panelTab by remember { mutableStateOf(0) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(PmLayout.edgeInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Onde você começa",
                style = PmType.screenTitle,
                color = tokens.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
            CreationStepper(current = 1)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(leagues.indices.toList()) { index ->
                PmChip(
                    label = leagues[index].name,
                    selected = index == leagueIndex,
                    icon = Icons.Filled.EmojiEvents,
                    onClick = { leagueIndex = index },
                )
            }
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassSurface(modifier = Modifier.weight(1f).fillMaxHeight()) {
                SectionHeader(
                    title = leagues[leagueIndex].name,
                    icon = Icons.Filled.EmojiEvents,
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(
                        leagues[leagueIndex].clubs,
                        key = { it.clubId.value },
                    ) { club ->
                        val selected = selectedClub?.clubId == club.clubId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selected) {
                                        tokens.surfaceElevated.toComposeColor()
                                    } else {
                                        tokens.surface.toComposeColor()
                                    },
                                )
                                .border(
                                    if (selected) 1.dp else 0.dp,
                                    if (selected) {
                                        Color(club.primaryColorArgb)
                                    } else {
                                        Color.Transparent
                                    },
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable {
                                    selectedClub = club
                                    panelTab = 0
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CrestSlot(
                                name = club.name,
                                primaryColor = Color(club.primaryColorArgb),
                                size = 40.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    club.name,
                                    style = PmType.bodyStrong,
                                    color = tokens.textPrimary.toComposeColor(),
                                    maxLines = 1,
                                )
                                Text(
                                    club.expectationLabel
                                        ?: "expectativa não declarada",
                                    style = PmType.meta,
                                    color = tokens.textSecondary.toComposeColor(),
                                    maxLines = 1,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    club.bestElevenStrengthTenths
                                        ?.let { PtBrFormat.decimal1(it / 10.0) }
                                        ?: "—",
                                    style = PmType.blockTitle,
                                    color = tokens.textPrimary.toComposeColor(),
                                )
                                Text(
                                    "melhor XI",
                                    style = PmType.meta,
                                    color = tokens.textSecondary.toComposeColor(),
                                )
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.width(380.dp).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val club = selectedClub
                if (club == null) {
                    GlassSurface(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        SectionHeader(
                            title = "Resumo do clube",
                            icon = Icons.Filled.Shield,
                        )
                        EmptyState(
                            "Escolha um clube para ver o resumo honesto dele.",
                        )
                    }
                } else {
                    // Elenco real do pacote (draft.input), sem dado inventado:
                    // aba sem elenco não entra.
                    val squad = remember(draft.input, club.clubId) {
                        draft.input.playerBases.values
                            .filter { it.clubId == club.clubId }
                            .sortedWith(
                                compareByDescending<
                                    com.kaiser.promanager.core.model.PlayerBase,
                                > { it.overall }.thenBy { it.name },
                            )
                    }
                    val tabs = buildList {
                        add("Visão")
                        if (squad.isNotEmpty()) add("Elenco")
                        if (squad.isNotEmpty()) add("Destaques")
                    }
                    val tab = panelTab.coerceIn(0, tabs.lastIndex)
                    ClubTintBackground(
                        primary = Color(club.primaryColorArgb),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                            .clip(RoundedCornerShape(PmLayout.cardRadius)),
                    ) {
                        GlassSurface(
                            modifier = Modifier.fillMaxSize()
                                .padding(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(12.dp),
                            ) {
                                CrestSlot(
                                    name = club.name,
                                    primaryColor =
                                        Color(club.primaryColorArgb),
                                    size = 60.dp,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        club.name,
                                        style = PmType.blockTitle,
                                        color = tokens.textPrimary
                                            .toComposeColor(),
                                        maxLines = 2,
                                    )
                                    Text(
                                        club.leagueName +
                                            (club.expectationLabel
                                                ?.let { " · $it" } ?: ""),
                                        style = PmType.meta,
                                        color = tokens.textSecondary
                                            .toComposeColor(),
                                        maxLines = 2,
                                    )
                                }
                                club.bestElevenStrengthTenths?.let { tenths ->
                                    RingGauge(
                                        fraction = (tenths / 1000f)
                                            .coerceIn(0f, 1f),
                                        centerLabel =
                                            PtBrFormat.decimal1(tenths / 10.0),
                                        size = 64.dp,
                                    )
                                }
                            }
                            GaugeBar(
                                label = "Reputação",
                                fraction = (club.reputation / 100f)
                                    .coerceIn(0f, 1f),
                                valueLabel = club.reputation.toString(),
                            )
                            // Orçamento relativo ao maior da mesma liga
                            // (dado real dos pares); sem orçamento
                            // declarado, gauge não entra.
                            val leagueMaxBudget = leagues[leagueIndex].clubs
                                .mapNotNull { it.transferBudgetEur }
                                .maxOrNull()
                            val transferBudgetEur = club.transferBudgetEur
                            if (transferBudgetEur != null &&
                                leagueMaxBudget != null &&
                                leagueMaxBudget > 0L
                            ) {
                                GaugeBar(
                                    label = "Orçamento de transferência",
                                    fraction = (transferBudgetEur
                                        .toFloat() / leagueMaxBudget.toFloat())
                                        .coerceIn(0f, 1f),
                                    valueLabel = eur(transferBudgetEur),
                                )
                            }
                            val wageBudgetWeeklyEur =
                                club.wageBudgetWeeklyEur
                            if (wageBudgetWeeklyEur != null &&
                                wageBudgetWeeklyEur > 0L
                            ) {
                                GaugeBar(
                                    label = "Folha semanal / teto",
                                    fraction = (club.wageBillWeeklyEur
                                        .toFloat() /
                                        wageBudgetWeeklyEur.toFloat())
                                        .coerceIn(0f, 1f),
                                    valueLabel = eur(club.wageBillWeeklyEur),
                                )
                            }
                            if (tabs.size > 1) {
                                PmTabs(
                                    labels = tabs,
                                    selectedIndex = tab,
                                    onSelect = { panelTab = it },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            when (tabs[tab]) {
                                "Elenco" -> LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement =
                                        Arrangement.spacedBy(2.dp),
                                ) {
                                    items(squad, key = { it.id.value }) { p ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth()
                                                .padding(vertical = 3.dp),
                                            verticalAlignment =
                                                Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                p.primaryPosition.labelPt,
                                                style = PmType.meta,
                                                color = tokens.textSecondary
                                                    .toComposeColor(),
                                                modifier = Modifier.width(36.dp),
                                            )
                                            Text(
                                                p.name,
                                                style = PmType.body,
                                                color = tokens.textPrimary
                                                    .toComposeColor(),
                                                maxLines = 1,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                "${p.age} anos",
                                                style = PmType.meta,
                                                color = tokens.textSecondary
                                                    .toComposeColor(),
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                p.overall.toString(),
                                                style = PmType.bodyStrong,
                                                color = tokens.textPrimary
                                                    .toComposeColor(),
                                            )
                                        }
                                    }
                                }
                                "Destaques" -> Column(
                                    modifier = Modifier.weight(1f)
                                        .verticalScroll(
                                            rememberScrollState(),
                                        ),
                                    verticalArrangement =
                                        Arrangement.spacedBy(6.dp),
                                ) {
                                    SectionHeader(
                                        title = "Melhores do elenco",
                                        icon = Icons.Filled.Star,
                                    )
                                    squad.take(5).forEach { p ->
                                        DetailLine(
                                            "${p.name} · " +
                                                p.primaryPosition.labelPt,
                                            "OVR ${p.overall} · " +
                                                eur(p.marketValueEur),
                                        )
                                    }
                                    squad.filter { it.age <= 21 }
                                        .maxByOrNull { it.potential }
                                        ?.let { prospect ->
                                            SectionHeader(
                                                title = "Promessa da base",
                                                icon = Icons.Filled.TrendingUp,
                                            )
                                            DetailLine(
                                                "${prospect.name} · " +
                                                    "${prospect.age} anos",
                                                "OVR ${prospect.overall} → " +
                                                    "pot. ${prospect.potential}",
                                            )
                                        }
                                }
                                else -> Column(
                                    modifier = Modifier.weight(1f)
                                        .verticalScroll(
                                            rememberScrollState(),
                                        ),
                                    verticalArrangement =
                                        Arrangement.spacedBy(2.dp),
                                ) {
                                    DetailLine(
                                        "Elenco",
                                        "${club.squadSize} jogadores",
                                    )
                                    DetailLine(
                                        "Média do elenco",
                                        club.squadAverageOverallTenths
                                            ?.let {
                                                PtBrFormat.decimal1(it / 10.0)
                                            },
                                    )
                                    DetailLine(
                                        "Idade média",
                                        club.averageAgeTenths
                                            ?.let {
                                                PtBrFormat.decimal1(it / 10.0)
                                            },
                                    )
                                    DetailLine(
                                        "Folha semanal",
                                        eur(club.wageBillWeeklyEur),
                                    )
                                    DetailLine(
                                        "Orçamento de transferência",
                                        club.transferBudgetEur
                                            ?.let { eur(it) },
                                    )
                                    DetailLine(
                                        "Margem de folha",
                                        club.wageMarginWeeklyEur
                                            ?.let { signedEur(it) },
                                    )
                                    DetailLine(
                                        "Posição esperada",
                                        club.expectedLeaguePosition
                                            ?.toString(),
                                    )
                                    DetailLine("Expectativa", club.expectationLabel)
                                    DetailLine(
                                        "Estadual",
                                        club.stateChampionshipName,
                                    )
                                    DetailLine(
                                        "Estádio",
                                        club.stadiumName?.let { name ->
                                            club.stadiumCapacity
                                                ?.let { capacity ->
                                                    "$name · " +
                                                        PtBrFormat.integer(
                                                            capacity.toLong(),
                                                        )
                                                } ?: name
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SecondaryButton("Voltar") {
                        when (val result = CareerCreationEngine.back(draft)) {
                            is CareerCreationResult.Success ->
                                holder.updateDraft(result.value)
                            is CareerCreationResult.Failure ->
                                holder.errorMessage = result.error.message
                        }
                    }
                    PrimaryButton(
                        label = selectedClub?.let { "Assumir o ${it.name}" }
                            ?: "Assumir clube",
                        enabled = selectedClub != null,
                        disabledReason = if (selectedClub == null) {
                            "Escolha um clube primeiro."
                        } else {
                            null
                        },
                    ) {
                        val clubId: ClubId = selectedClub!!.clubId
                        when (val result =
                            CareerCreationEngine.selectClub(draft, clubId)) {
                            is CareerCreationResult.Success ->
                                holder.updateDraft(result.value)
                            is CareerCreationResult.Failure ->
                                holder.errorMessage = result.error.message
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun InterviewStep(holder: AppHolder, draft: CareerCreationDraft) {
    val tokens = LocalTokens.current
    // Mesmas perguntas/opções/comando do núcleo — só a encenação muda.
    val questions: List<BoardInterviewQuestion> = remember(draft) {
        when (val result = CareerCreationEngine.interviewQuestions(draft)) {
            is CareerCreationResult.Success -> result.value
            is CareerCreationResult.Failure -> {
                holder.errorMessage = result.error.message
                emptyList()
            }
        }
    }
    var index by remember(draft.selectedClubId) { mutableStateOf(0) }
    var answers by remember(draft.selectedClubId) {
        mutableStateOf(draft.interviewAnswers)
    }
    var typing by remember(draft.selectedClubId) { mutableStateOf(true) }
    var showSummary by remember(draft.selectedClubId) { mutableStateOf(false) }
    val club = draft.selectedClubId?.let {
        CareerCreationEngine.clubSummary(draft.input, it)
    }
    val clubName = club?.name
        ?: draft.selectedClubId?.let { draft.input.clubBases[it]?.name }
    val managerName = draft.managerName ?: "Você"

    // "Digitando" breve antes de cada pergunta do presidente.
    LaunchedEffect(index, showSummary) {
        if (!showSummary && questions.isNotEmpty()) {
            typing = true
            delay(650)
            typing = false
        }
    }
    val listState = rememberLazyListState()
    val answeredCount = questions.count { answers[it.id] != null }
    LaunchedEffect(index, typing, showSummary, answeredCount) {
        val target = listState.layoutInfo.totalItemsCount - 1
        if (target >= 0) listState.animateScrollToItem(target)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(PmLayout.edgeInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Entrevista com o presidente" +
                    (clubName?.let { " · $it" } ?: ""),
                style = PmType.screenTitle,
                color = tokens.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
            CreationStepper(current = 2)
        }
        if (questions.isEmpty()) {
            EmptyState("Nenhuma pergunta de entrevista para este clube.")
        } else {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Conversa: bolhas do presidente (esquerda) e do
                // treinador (direita), histórico das já respondidas.
                GlassSurface(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    GaugeBar(
                        label = if (showSummary) {
                            "Entrevista concluída"
                        } else {
                            "Pergunta ${index + 1} de ${questions.size}"
                        },
                        fraction = if (questions.isEmpty()) {
                            0f
                        } else {
                            answeredCount.toFloat() / questions.size
                        },
                        valueLabel = "$answeredCount/${questions.size}",
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val visible = if (showSummary) {
                            questions
                        } else {
                            questions.take(index + 1)
                        }
                        items(visible, key = { it.id }) { question ->
                            val answerId = answers[question.id]
                            val isCurrent = !showSummary &&
                                question == questions[index]
                            Column(
                                verticalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                if (!(isCurrent && typing)) {
                                    ChatBubble(
                                        author = "Presidente" +
                                            (clubName?.let { " · $it" } ?: ""),
                                        text = question.prompt,
                                        fromPresident = true,
                                    )
                                }
                                if (answerId != null && !isCurrent) {
                                    question.options
                                        .firstOrNull { it.id == answerId }
                                        ?.let { option ->
                                            ChatBubble(
                                                author = managerName,
                                                text = option.label,
                                                fromPresident = false,
                                            )
                                        }
                                }
                            }
                        }
                        if (typing && !showSummary) {
                            item(key = "typing") { TypingBubble(clubName) }
                        }
                        if (showSummary) {
                            item(key = "summary") {
                                GlassSurface(
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    SectionHeader(
                                        title = "Resumo do acordo",
                                        icon = Icons.Filled.Handshake,
                                    )
                                    DetailLine("Clube", clubName)
                                    DetailLine("Treinador", draft.managerName)
                                    DetailLine(
                                        "Expectativa",
                                        club?.expectationLabel,
                                    )
                                    DetailLine(
                                        "Posição esperada",
                                        club?.expectedLeaguePosition
                                            ?.toString(),
                                    )
                                    Text(
                                        "Suas respostas viram o acordo com " +
                                            "a diretoria ao enviar: confiança, " +
                                            "paciência, ambição e orçamento " +
                                            "reagem a elas no núcleo.",
                                        style = PmType.meta,
                                        color = tokens.textSecondary
                                            .toComposeColor(),
                                    )
                                }
                            }
                        }
                    }
                }
                // Painel lateral: presidente + respostas da pergunta atual.
                Column(
                    modifier = Modifier.width(340.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassSurface(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (club != null) {
                                CrestSlot(
                                    name = club.name,
                                    primaryColor =
                                        Color(club.primaryColorArgb),
                                    size = 48.dp,
                                )
                            } else {
                                InitialsAvatar(
                                    clubName, PmLayout.minifaceSize,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Presidente" +
                                        (clubName?.let { " do $it" } ?: ""),
                                    style = PmType.bodyStrong,
                                    color = tokens.textPrimary.toComposeColor(),
                                    maxLines = 2,
                                )
                                Text(
                                    club?.expectationLabel
                                        ?: "expectativa não declarada",
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                    if (!showSummary) {
                        val question = questions[index]
                        SectionHeader(
                            title = "Sua resposta",
                            icon = Icons.Filled.BusinessCenter,
                        )
                        Column(
                            modifier = Modifier.weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            question.options.forEach { option ->
                                val selected =
                                    answers[question.id] == option.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(
                                            min = PmLayout.minTouchTarget,
                                        )
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (selected) {
                                                tokens.accent.toComposeColor()
                                            } else {
                                                tokens.surface.toComposeColor()
                                            },
                                        )
                                        .border(
                                            1.dp,
                                            tokens.border.toComposeColor(),
                                            RoundedCornerShape(12.dp),
                                        )
                                        .clickable(enabled = !typing) {
                                            answers = answers +
                                                (question.id to option.id)
                                            if (index < questions.lastIndex) {
                                                index++
                                            } else {
                                                showSummary = true
                                            }
                                        }
                                        .padding(12.dp),
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                    horizontalArrangement =
                                        Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = if (selected) {
                                            Icons.Filled.CheckCircle
                                        } else {
                                            Icons.Filled.RadioButtonUnchecked
                                        },
                                        contentDescription = null,
                                        tint = if (selected) {
                                            tokens.textOnAccent
                                                .toComposeColor()
                                        } else {
                                            tokens.textSecondary
                                                .toComposeColor()
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        option.label,
                                        style = PmType.bodyStrong,
                                        color = if (selected) {
                                            tokens.textOnAccent
                                                .toComposeColor()
                                        } else {
                                            tokens.textPrimary
                                                .toComposeColor()
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (typing) {
                                Text(
                                    "O presidente está digitando…",
                                    style = PmType.meta,
                                    color = tokens.textSecondary
                                        .toComposeColor(),
                                )
                            }
                        }
                    } else {
                        GlassSurface(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        ) {
                            SectionHeader(
                                title = "Acordo fechado?",
                                icon = Icons.Filled.CheckCircle,
                            )
                            Text(
                                "Revise a conversa ao lado. Enviar grava " +
                                    "as ${questions.size} respostas e leva " +
                                    "à confirmação da carreira.",
                                style = PmType.body,
                                color = tokens.textSecondary.toComposeColor(),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (showSummary) {
                            SecondaryButton("Revisar respostas") {
                                showSummary = false
                                index = 0
                            }
                        } else {
                            SecondaryButton(
                                "Pergunta anterior",
                                enabled = index > 0,
                            ) { if (index > 0) index-- }
                        }
                        PrimaryButton(
                            label = "Enviar respostas",
                            enabled = answers.size == questions.size &&
                                !typing,
                            disabledReason = when {
                                typing -> "Aguarde a pergunta do presidente."
                                answers.size < questions.size ->
                                    "Faltam ${questions.size - answers.size} " +
                                        "resposta(s)."
                                else -> null
                            },
                        ) {
                            when (val result = CareerCreationEngine
                                .submitInterviewAnswers(draft, answers)) {
                                is CareerCreationResult.Success ->
                                    holder.updateDraft(result.value)
                                is CareerCreationResult.Failure ->
                                    holder.errorMessage = result.error.message
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Bolha de chat: presidente à esquerda, treinador à direita (accent). */
@Composable
private fun ChatBubble(author: String, text: String, fromPresident: Boolean) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (fromPresident) {
            Arrangement.Start
        } else {
            Arrangement.End
        },
    ) {
        if (fromPresident) {
            InitialsAvatar(author, 36.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .clip(
                    RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = if (fromPresident) 4.dp else 14.dp,
                        bottomEnd = if (fromPresident) 14.dp else 4.dp,
                    ),
                )
                .background(
                    if (fromPresident) {
                        tokens.surfaceElevated.toComposeColor()
                    } else {
                        tokens.accent.toComposeColor()
                    },
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                author,
                style = PmType.meta,
                color = if (fromPresident) {
                    tokens.textSecondary.toComposeColor()
                } else {
                    tokens.textOnAccent.toComposeColor()
                },
            )
            Text(
                text,
                style = PmType.body,
                color = if (fromPresident) {
                    tokens.textPrimary.toComposeColor()
                } else {
                    tokens.textOnAccent.toComposeColor()
                },
            )
        }
        if (!fromPresident) {
            Spacer(Modifier.width(8.dp))
            InitialsAvatar(author, 36.dp)
        }
    }
}

/** Indicador "digitando" do presidente, com pontos pulsando. */
@Composable
private fun TypingBubble(clubName: String?) {
    val tokens = LocalTokens.current
    val pulse = remember { Animatable(0.35f) }
    LaunchedEffect(Unit) {
        while (true) {
            pulse.animateTo(1f, tween(durationMillis = 420))
            pulse.animateTo(0.35f, tween(durationMillis = 420))
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InitialsAvatar("Presidente", 36.dp)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(tokens.surfaceElevated.toComposeColor())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { dot ->
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            tokens.textSecondary.toComposeColor().copy(
                                alpha = if (dot == 1) {
                                    pulse.value
                                } else {
                                    1.35f - pulse.value
                                }.coerceIn(0.2f, 1f),
                            ),
                        ),
                )
            }
        }
        Text(
            "Presidente" + (clubName?.let { " do $it" } ?: "") +
                " está digitando…",
            style = PmType.meta,
            color = tokens.textSecondary.toComposeColor(),
        )
    }
}


@Composable
private fun ConfirmationStep(holder: AppHolder, draft: CareerCreationDraft) {
    val tokens = LocalTokens.current
    val profile = draft.profile
    val club = draft.selectedClubId?.let {
        CareerCreationEngine.clubSummary(draft.input, it)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(PmLayout.edgeInset),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Pronto para começar",
                style = PmType.screenTitle,
                color = tokens.textPrimary.toComposeColor(),
                modifier = Modifier.weight(1f),
            )
            CreationStepper(current = 3)
        }
        GlassSurface(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(
                title = "Resumo da carreira",
                icon = Icons.Filled.CheckCircle,
            )
            DetailLine("Treinador", profile?.name)
            DetailLine(
                "Tema",
                profile?.themeId?.let { VisualThemes.byId(it)?.displayName },
            )
            DetailLine("Clube", club?.name)
            DetailLine("Liga", club?.leagueName)
            DetailLine("Expectativa", club?.expectationLabel)
            DetailLine(
                "Posição esperada",
                club?.expectedLeaguePosition?.toString(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton("Voltar") {
                when (val result = CareerCreationEngine.back(draft)) {
                    is CareerCreationResult.Success ->
                        holder.updateDraft(result.value)
                    is CareerCreationResult.Failure ->
                        holder.errorMessage = result.error.message
                }
            }
            PrimaryButton(
                label = "Começar carreira",
                enabled = !holder.isBusy,
            ) {
                // Confirmar gera o mundo inteiro: fora da thread de UI.
                holder.confirmFromDraft(draft)
            }
        }
    }
}
