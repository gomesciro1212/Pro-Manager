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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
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
import kotlinx.coroutines.launch

/**
 * Fora da carreira: menu, slots (jogar/exportar/importar/apagar via SAF)
 * e criação. Premium com um foco por tela, sem drawer, sem botão morto.
 */

@Composable
fun MenuScreen(holder: AppHolder) {
    val tokens = LocalTokens.current
    val recent = holder.mostRecentOccupiedSlot()
    Row(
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
            .padding(PmLayout.edgeInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            // Sinal do campo horizontal, mesma geometria do ícone.
            PitchMark()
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
                "Manager de futebol horizontal: 8 ligas, presets táticos " +
                    "que pesam na partida, base, treino e scout.",
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
        Column(
            modifier = Modifier.width(360.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (recent != null) {
                PmCard(highlight = true, onClick = {
                    holder.loadSlot(recent.slot)
                }) {
                    Text(
                        "Continuar",
                        style = PmType.blockTitle,
                        color = tokens.textPrimary.toComposeColor(),
                    )
                    Text(
                        recent.metadata.summaryPtBr(),
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                    )
                }
            }
            PrimaryButton(
                label = "Nova carreira",
                enabled = !holder.isBusy,
                onClick = holder::startCreation,
            )
            SecondaryButton("Carreiras", onClick = holder::openSlots)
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
    when (draft.step) {
        CareerCreationStep.MANAGER_PROFILE -> ManagerProfileStep(holder, draft)
        CareerCreationStep.CLUB_SELECTION -> ClubSelectionStep(holder, draft)
        CareerCreationStep.PRESIDENT_INTERVIEW -> InterviewStep(holder, draft)
        CareerCreationStep.CONFIRMATION -> ConfirmationStep(holder, draft)
        CareerCreationStep.COMPLETED -> Unit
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
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(PmLayout.edgeInset),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier.width(280.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Quem você é",
                style = PmType.screenTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
            InitialsAvatar(name.ifBlank { null }, PmLayout.minifaceLargeSize)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nome do treinador") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Tema",
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VisualThemes.all, key = { it.id }) { theme ->
                    val selected = theme.id == themeId
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(44.dp)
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
                        Text(
                            theme.displayName,
                            style = PmType.meta,
                            color = theme.tokens.textPrimary.toComposeColor(),
                            maxLines = 2,
                        )
                    }
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(AvatarAxis.values().toList(), key = { it.key }) { axis ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            axis.displayName,
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                ManagerAvatarCatalog.options(axis),
                                key = { it.id },
                            ) { option ->
                                val selected = avatar.idFor(axis) == option.id
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            if (selected) {
                                                tokens.accent.toComposeColor()
                                            } else {
                                                tokens.surface.toComposeColor()
                                            },
                                        )
                                        .clickable {
                                            avatar = avatar.withOption(axis, option.id)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        option.displayName,
                                        style = PmType.body,
                                        color = if (selected) {
                                            tokens.textOnAccent.toComposeColor()
                                        } else {
                                            tokens.textPrimary.toComposeColor()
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
                    when (val result = CareerCreationEngine.submitManagerProfile(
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

@Composable
private fun ClubSelectionStep(holder: AppHolder, draft: CareerCreationDraft) {
    val tokens = LocalTokens.current
    val leagues = remember(draft.input) {
        CareerCreationEngine.leagueChoices(draft.input)
    }
    var leagueIndex by remember { mutableStateOf(0) }
    var selectedClub by remember(draft) { mutableStateOf<ClubSummary?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(PmLayout.edgeInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Onde você começa",
            style = PmType.screenTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(leagues.indices.toList()) { index ->
                val selected = index == leagueIndex
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (selected) {
                                tokens.accent.toComposeColor()
                            } else {
                                tokens.surface.toComposeColor()
                            },
                        )
                        .clickable { leagueIndex = index }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        leagues[index].name,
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
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                            .clickable { selectedClub = club }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InitialsAvatar(club.name, PmLayout.minifaceSize)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                club.name,
                                style = PmType.bodyStrong,
                                color = tokens.textPrimary.toComposeColor(),
                            )
                            Text(
                                club.expectationLabel
                                    ?: "expectativa não declarada",
                                style = PmType.meta,
                                color = tokens.textSecondary.toComposeColor(),
                            )
                        }
                        Text(
                            club.bestElevenStrengthTenths
                                ?.let { PtBrFormat.decimal1(it / 10.0) } ?: "—",
                            style = PmType.blockTitle,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.width(PmLayout.detailPanelWidth),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val club = selectedClub
                if (club == null) {
                    EmptyState("Escolha um clube para ver o resumo honesto dele.")
                } else {
                    PmCard(title = club.name, highlight = true) {
                        DetailLine("Liga", club.leagueName)
                        DetailLine("Reputação", club.reputation.toString())
                        DetailLine("Elenco", "${club.squadSize} jogadores")
                        DetailLine(
                            "Melhor XI",
                            club.bestElevenStrengthTenths
                                ?.let { PtBrFormat.decimal1(it / 10.0) },
                        )
                        DetailLine(
                            "Idade média",
                            club.averageAgeTenths
                                ?.let { PtBrFormat.decimal1(it / 10.0) },
                        )
                        DetailLine("Folha semanal", eur(club.wageBillWeeklyEur))
                        DetailLine(
                            "Orçamento de transferência",
                            club.transferBudgetEur?.let { eur(it) },
                        )
                        DetailLine(
                            "Margem de folha",
                            club.wageMarginWeeklyEur?.let { signedEur(it) },
                        )
                        DetailLine(
                            "Posição esperada",
                            club.expectedLeaguePosition?.toString(),
                        )
                        DetailLine("Expectativa", club.expectationLabel)
                        DetailLine("Estadual", club.stateChampionshipName)
                        DetailLine(
                            "Estádio",
                            club.stadiumName?.let { name ->
                                club.stadiumCapacity?.let { capacity ->
                                    "$name · ${PtBrFormat.integer(capacity.toLong())}"
                                } ?: name
                            },
                        )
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
    val clubName = draft.selectedClubId
        ?.let { draft.input.clubBases[it]?.name }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor())
            .padding(PmLayout.edgeInset),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Entrevista com o presidente" +
                (clubName?.let { " · $it" } ?: ""),
            style = PmType.screenTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        if (questions.isEmpty()) {
            EmptyState("Nenhuma pergunta de entrevista para este clube.")
        } else {
            val question = questions[index.coerceIn(0, questions.lastIndex)]
            Text(
                "Pergunta ${index + 1} de ${questions.size}",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
            Text(
                question.prompt,
                style = PmType.display,
                color = tokens.textPrimary.toComposeColor(),
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                question.options.forEach { option ->
                    val selected = answers[question.id] == option.id
                    PmCard(
                        highlight = selected,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            answers = answers + (question.id to option.id)
                            if (index < questions.lastIndex) index++
                        },
                    ) {
                        Text(
                            option.label,
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(
                    "Pergunta anterior",
                    enabled = index > 0,
                ) { if (index > 0) index-- }
                PrimaryButton(
                    label = "Enviar respostas",
                    enabled = answers.size == questions.size,
                    disabledReason = if (answers.size < questions.size) {
                        "Faltam ${questions.size - answers.size} resposta(s)."
                    } else {
                        null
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
        Text(
            "Pronto para começar",
            style = PmType.screenTitle,
            color = tokens.textPrimary.toComposeColor(),
        )
        PmCard(highlight = true, modifier = Modifier.fillMaxWidth()) {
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
