package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kaiser.promanager.core.presentation.readmodel.BadgeSeverity
import com.kaiser.promanager.core.presentation.readmodel.NavigationBadge
import com.kaiser.promanager.core.presentation.readmodel.ScreenContent
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/**
 * Componentes compartilhados (scaffold + mega transporte de 19 dez 2026):
 * card, vazio honesto desenhado, badge, botões com ícone/loading, linha de
 * jogador, iniciais — e os compostos que viviam privados por tela no
 * antigo/remaster: banner/alerta, card KPI, linha de lista genérica, campo
 * de busca e diálogo largo horizontal. Primitivos (pill, tendência,
 * skeleton, stepper, opção, ícone) vivem em Foundation.kt sobre [PmTone].
 * Estados: normal, selecionado, desabilitado com motivo, vazio honesto,
 * erro, carregando nomeado — sem dado falso nem botão morto.
 *
 * Frente A (19 dez 2026, noite): sheet de confirmação (com variante
 * destrutiva de verdade), snackbar de cena e estado de erro com retry —
 * famílias do antigo que viviam privadas (`DecisionDialog` da abertura,
 * Snackbar de estoque na MainActivity) ou só como texto de erro solto.
 */

@Composable
fun PmCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    subtitle: String? = null,
    icon: ImageVector? = null,
    selected: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(PmLayout.cardRadius)
    var cardModifier = modifier
        .clip(shape)
        .background(
            if (highlight || selected) {
                tokens.surfaceElevated.toComposeColor()
            } else {
                tokens.surface.toComposeColor()
            },
        )
        .border(
            if (selected) 1.5.dp else 1.dp,
            if (selected) {
                tokens.accent.toComposeColor()
            } else {
                tokens.border.toComposeColor()
            },
            shape,
        )
    if (onClick != null) {
        cardModifier = cardModifier.clickable(role = Role.Button, onClick = onClick)
    }
    Column(
        modifier = cardModifier.padding(
            if (highlight) PmLayout.cardPaddingHighlight else PmLayout.cardPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null || trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tokens.accent.toComposeColor(),
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (title != null) {
                        Text(
                            text = title,
                            style = PmType.blockTitle,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = PmType.meta,
                            color = tokens.textSecondary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (trailing != null) trailing()
            }
        }
        content()
    }
}

/** Vazio honesto: motivo vindo do modelo, nunca lista muda nem exemplo. */
@Composable
fun EmptyState(
    reasonPt: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    // Vazio desenhado do antigo, compacto p/ horizontal: ícone em círculo
    // de 36dp + motivo real; ação só quando existe caminho real.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics { contentDescription = listOfNotNull(title, reasonPt).joinToString(". ") },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(tokens.surfaceElevated.toComposeColor())
                .border(1.dp, tokens.border.toComposeColor(), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon ?: Icons.Filled.Info,
                contentDescription = null,
                tint = tokens.accent.toComposeColor(),
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (title != null) {
                Text(
                    text = title,
                    style = PmType.bodyStrong,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = reasonPt,
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(10.dp))
            SecondaryButton(label = actionLabel, onClick = onAction)
        }
    }
}

/** Seção de tela: conteúdo real ou ausência declarada do núcleo. */
@Composable
fun <T> ScreenSection(
    content: ScreenContent<T>,
    modifier: Modifier = Modifier,
    available: @Composable (T) -> Unit,
) {
    when (content) {
        is ScreenContent.Available<T> ->
            Box(modifier) { available(content.value) }
        is ScreenContent.Absent -> EmptyState(content.reasonPt, modifier)
    }
}

@Composable
fun PmBadge(badge: NavigationBadge, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    val background = when (badge.severity) {
        BadgeSeverity.INFO -> tokens.accent.toComposeColor()
        BadgeSeverity.WARNING -> tokens.warning.toComposeColor()
        BadgeSeverity.URGENT -> tokens.error.toComposeColor()
    }
    Box(
        modifier = modifier
            .heightIn(min = 20.dp)
            .widthIn(min = 20.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .semantics { contentDescription = badge.labelPt },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (badge.count > 99) "99+" else badge.count.toString(),
            style = PmType.meta,
            color = tokens.textOnAccent.toComposeColor(),
        )
    }
}

@Composable
fun PrimaryButton(
    label: String,
    enabled: Boolean = true,
    disabledReason: String? = null,
    icon: ImageVector? = null,
    loading: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Column(modifier = modifier) {
        Button(
            onClick = onClick,
            enabled = enabled && !loading,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.accent.toComposeColor(),
                contentColor = tokens.textOnAccent.toComposeColor(),
                disabledContainerColor =
                    tokens.disabledBackground.toComposeColor(),
                disabledContentColor = tokens.disabledText.toComposeColor(),
            ),
            modifier = Modifier.heightIn(min = PmLayout.minTouchTarget),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = tokens.textOnAccent.toComposeColor(),
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(label, style = PmType.button, maxLines = 1)
        }
        if (!enabled && disabledReason != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = disabledReason,
                style = PmType.meta,
                color = tokens.warning.toComposeColor(),
            )
        }
    }
}

@Composable
fun SecondaryButton(
    label: String,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    disabledReason: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    val contentColor = when {
        !enabled -> tokens.disabledText.toComposeColor()
        destructive -> tokens.error.toComposeColor()
        else -> tokens.textPrimary.toComposeColor()
    }
    Column(modifier = modifier) {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                when {
                    !enabled -> tokens.disabledBackground.toComposeColor()
                    destructive -> tokens.error.toComposeColor()
                    else -> tokens.border.toComposeColor()
                },
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = contentColor,
                disabledContentColor = tokens.disabledText.toComposeColor(),
            ),
            modifier = Modifier.heightIn(min = PmLayout.minTouchTarget),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(label, style = PmType.button, color = contentColor, maxLines = 1)
        }
        if (!enabled && disabledReason != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = disabledReason,
                style = PmType.meta,
                color = tokens.warning.toComposeColor(),
            )
        }
    }
}

/**
 * Iniciais como fallback de escudo/miniface enquanto o transporte auditado
 * de assets não existe. Nunca rosto/escudo de outro: iniciais do próprio
 * nome sobre superfície elevada, idêntico em todo o app.
 */
@Composable
fun InitialsAvatar(
    name: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    backgroundColor: Color? = null,
    highlighted: Boolean = false,
) {
    val tokens = LocalTokens.current
    val words = name?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }
    val initials = if (words.isNullOrEmpty()) {
        "?"
    } else {
        words.take(2).joinToString("") { it.first().uppercase() }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                backgroundColor ?: tokens.surfaceElevated.toComposeColor(),
            )
            .border(
                if (highlighted) 1.5.dp else 1.dp,
                if (highlighted) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.border.toComposeColor()
                },
                CircleShape,
            )
            .semantics { contentDescription = name ?: "sem nome" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials,
            style = if (size >= PmLayout.minifaceLargeSize) {
                PmType.blockTitle
            } else {
                PmType.meta
            },
            color = if (
                backgroundColor != null && backgroundColor.luminance() > 0.55f
            ) {
                tokens.background.toComposeColor()
            } else {
                tokens.textPrimary.toComposeColor()
            },
        )
    }
}

/**
 * Linha de jogador (padrão lista+perfil): rosto/iniciais, nome, metadado
 * de uma linha e no máximo dois números à direita. Linha com mais número
 * é densidade proibida pela especificação.
 */
@Composable
fun PlayerRow(
    name: String,
    meta: String,
    overall: Int,
    secondNumberLabel: String?,
    secondNumber: Int?,
    selected: Boolean,
    unavailableReason: String?,
    modifier: Modifier = Modifier,
    showChevron: Boolean = false,
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = PmLayout.listRowHeight)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) {
                    tokens.surfaceElevated.toComposeColor()
                } else {
                    Color.Transparent
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .semantics {
                contentDescription = "$name, $meta, overall $overall" +
                    (unavailableReason?.let { ", $it" } ?: "")
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Barra sempre reservada: selecionar não desloca a linha.
        Box(
            Modifier
                .width(3.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    if (selected) {
                        tokens.accent.toComposeColor()
                    } else {
                        Color.Transparent
                    },
                ),
        )
        Spacer(Modifier.width(8.dp))
        InitialsAvatar(name, PmLayout.minifaceSize)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = unavailableReason ?: meta,
                style = PmType.meta,
                color = if (unavailableReason != null) {
                    tokens.warning.toComposeColor()
                } else {
                    tokens.textSecondary.toComposeColor()
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (secondNumber != null && secondNumberLabel != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = secondNumber.toString(),
                    style = PmType.tableNumber,
                    color = tokens.textSecondary.toComposeColor(),
                )
                Text(
                    text = secondNumberLabel,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                )
            }
            Spacer(Modifier.width(16.dp))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = overall.toString(),
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
            Text(
                text = "OVR",
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
        if (showChevron) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = tokens.textSecondary.toComposeColor(),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Linha chave/valor de detalhe e perfil. Valor ausente não vira zero. */
@Composable
fun DetailLine(
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    emphasize: Boolean = false,
    showDivider: Boolean = false,
) {
    if (value == null) return
    val tokens = LocalTokens.current
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                value,
                style = if (emphasize) PmType.blockTitle else PmType.bodyStrong,
                color = if (emphasize) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.textPrimary.toComposeColor()
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showDivider) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(tokens.border.toComposeColor()),
            )
        }
    }
}

fun eur(amountEur: Long): String = PtBrFormat.eur(amountEur)

fun signedEur(amountEur: Long): String =
    if (amountEur > 0) "+${PtBrFormat.eur(amountEur)}" else PtBrFormat.eur(amountEur)

/** Valor do conteúdo ou `null` quando ausente (motivo fica na seção). */
fun <T> ScreenContent<T>.valueOrNull(): T? =
    (this as? ScreenContent.Available<T>)?.value

// ------------------------------------------- compostos transportados
// Banner/KPI/linha genérica/busca/diálogo largo: no antigo eram famílias
// próprias; no remaster viviam privados por tela (WideDialog 6 refs,
// MiniStatCard/ProfileTilePm/SummaryTilePm, SimpleRow, SquadSearchField).
// Nomes Pm* para não colidir com as cópias privadas até a migração.

/**
 * Banner/alerta inline: barra de tom à esquerda, fundo tingido do tom,
 * título + mensagem real e ação/fechar só quando existem. Para aviso de
 * janela fechando, objetivo em risco, proposta expirando, erro de comando.
 */
@Composable
fun PmBanner(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    tone: PmTone = PmTone.ACCENT,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val toneColor = tone.containerColor()
    val shape = RoundedCornerShape(PmLayout.cardRadius)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(toneColor.copy(alpha = 0.14f))
            .border(1.dp, toneColor.copy(alpha = 0.45f), shape)
            .semantics {
                contentDescription =
                    listOfNotNull(title, message).joinToString(". ")
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(toneColor),
        )
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = icon ?: tone.defaultIcon(),
            contentDescription = null,
            tint = toneColor,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (message != null) {
                Text(
                    text = message,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            SecondaryButton(label = actionLabel, onClick = onAction)
            Spacer(Modifier.width(8.dp))
        }
        if (onDismiss != null) {
            PmCloseButton(contentDescription = "Fechar aviso", onClick = onDismiss)
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}

/**
 * Card KPI compacto (antigo `ClubOverviewStatCard`/tiles de perfil/base):
 * rótulo, valor grande, e no máximo um extra — tendência, nota ou barra.
 * Altura ~68dp: fileira de 3–4 cabe sem roubar a tela horizontal.
 */
@Composable
fun KpiCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    delta: Int? = null,
    deltaSuffix: String = "",
    invertDelta: Boolean = false,
    fraction: Float? = null,
    tone: PmTone? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(PmLayout.cardRadius)
    var cardModifier = modifier
        .clip(shape)
        .background(tokens.surface.toComposeColor())
        .border(1.dp, tokens.border.toComposeColor(), shape)
    if (onClick != null) {
        cardModifier = cardModifier.clickable(role = Role.Button, onClick = onClick)
    }
    Column(
        modifier = cardModifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics {
                contentDescription = "$label: $value" +
                    (note?.let { ", $it" } ?: "")
            },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tokens.accent.toComposeColor(),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label.uppercase(),
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (delta != null) {
                TrendPill(
                    delta = delta,
                    suffix = deltaSuffix,
                    invert = invertDelta,
                )
            }
        }
        Text(
            text = value,
            style = PmType.bigNumber,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (fraction != null) {
            val clamped = fraction.coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.surfaceElevated.toComposeColor()),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(clamped)
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            tone?.containerColor()
                                ?: tokens.accent.toComposeColor(),
                        ),
                )
            }
        } else if (note != null) {
            Text(
                text = note,
                style = PmType.meta,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Linha de lista genérica (mensagem, evento, objetivo, clube, save):
 * slot inicial opcional (escudo/miniface/ícone), título + metadado e no
 * máximo um valor à direita. 52dp, selecionada com barra de acento.
 */
@Composable
fun PmListRow(
    title: String,
    modifier: Modifier = Modifier,
    meta: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailingText: String? = null,
    trailingLabel: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    var rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(
            if (selected) {
                tokens.surfaceElevated.toComposeColor()
            } else {
                tokens.surface.toComposeColor()
            },
        )
    if (onClick != null) {
        rowModifier = rowModifier.clickable(
            role = Role.Button,
            enabled = enabled,
            onClick = onClick,
        )
    }
    Row(
        modifier = rowModifier
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics {
                contentDescription = listOfNotNull(title, meta, trailingText)
                    .joinToString(", ")
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    if (selected) {
                        tokens.accent.toComposeColor()
                    } else {
                        Color.Transparent
                    },
                ),
        )
        Spacer(Modifier.width(8.dp))
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = PmType.bodyStrong,
                color = if (enabled) {
                    tokens.textPrimary.toComposeColor()
                } else {
                    tokens.disabledText.toComposeColor()
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta != null) {
                Text(
                    text = meta,
                    style = PmType.meta,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingText != null) {
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = trailingText,
                    style = PmType.tableNumber,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 1,
                )
                if (trailingLabel != null) {
                    Text(
                        text = trailingLabel,
                        style = PmType.meta,
                        color = tokens.textSecondary.toComposeColor(),
                        maxLines = 1,
                    )
                }
            }
        }
        if (showChevron && onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = tokens.textSecondary.toComposeColor(),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Campo de busca compacto de 44dp (elenco, mercado, editor, busca global):
 * lupa, placeholder, limpar com alvo de 44dp e borda em acento no foco.
 * Filtro é estado de UI sobre a lista real — quem chama filtra.
 */
@Composable
fun PmSearchField(
    query: String,
    onQuery: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Buscar",
    onSearch: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .height(PmLayout.minTouchTarget)
            .clip(shape)
            .background(tokens.surface.toComposeColor())
            .border(
                1.dp,
                if (focused) {
                    tokens.accent.toComposeColor()
                } else {
                    tokens.border.toComposeColor()
                },
                shape,
            )
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = PmType.body.copy(
                    color = tokens.textPrimary.toComposeColor(),
                ),
                cursorBrush = SolidColor(tokens.accent.toComposeColor()),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { onSearch?.invoke() },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = placeholder },
            )
        }
        if (query.isNotEmpty()) {
            PmCloseButton(
                contentDescription = "Limpar busca",
                onClick = { onQuery("") },
            )
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

/**
 * Diálogo largo horizontal sobre vidro (proposta, contratação, renovação):
 * teto de 360dp de altura para os ~393dp úteis do Redmi, conteúdo rola,
 * ações fixas embaixo, fechar real no título. Substitui o `WideDialog`
 * privado do Mercado e os AlertDialog estreitos de retrato.
 */
@Composable
fun PmWideDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val tokens = LocalTokens.current
    // Rolagem dimensionada: 360 teto - padding - título/subtítulo - ações.
    val scrollMax: Dp = when {
        actions != null && subtitle != null -> 216.dp
        actions != null -> 236.dp
        subtitle != null -> 268.dp
        else -> 288.dp
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            GlassSurface(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                contentPadding = 16.dp,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = PmType.blockTitle,
                            color = tokens.textPrimary.toComposeColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                style = PmType.meta,
                                color = tokens.textSecondary.toComposeColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    PmCloseButton(
                        contentDescription = "Fechar",
                        onClick = onDismiss,
                    )
                }
                Column(
                    modifier = Modifier
                        .heightIn(max = scrollMax)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    content()
                }
                if (actions != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(
                            10.dp,
                            Alignment.End,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }
            }
        }
    }
}

// ------------------------------------------- compostos do antigo (frente A)
// Confirmação destrutiva, snackbar de cena e erro com retry: promovem a
// cópia privada DecisionDialog (9 usos em abertura/base/mercado/diretoria,
// confirmar sempre em acento mesmo para apagar/dispensar/demitir), o
// Snackbar de estoque da MainActivity e os textos de erro sem caminho.

/**
 * Sheet de confirmação horizontal: ícone em círculo, título + consequência
 * real à esquerda e ações empilhadas à direita (~110dp de altura, cabe
 * nos 393dp sem rolagem). [destructive] pinta confirmar em erro cheio —
 * apagar save, dispensar, demitir, pedir demissão; sem ele, confirmar é
 * a ação primária comum (salvar e sair, importar, aceitar proposta).
 * [detail] opcional sob o corpo para custo/consequência em linhas
 * (rescisão, o que sai/entra no slot). Cancelar sempre existe e é o
 * caminho seguro; dispensar o sheet equivale a cancelar.
 */
@Composable
fun PmConfirmSheet(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    cancelLabel: String = "Cancelar",
    icon: ImageVector? = null,
    detail: (@Composable () -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val tone = if (destructive) PmTone.ERROR else PmTone.ACCENT
    val toneColor = tone.containerColor()
    PmSheet(onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(toneColor.copy(alpha = 0.16f))
                    .border(1.dp, toneColor.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon ?: if (destructive) {
                        Icons.Filled.WarningAmber
                    } else {
                        Icons.Filled.Info
                    },
                    contentDescription = null,
                    tint = toneColor,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = PmType.blockTitle,
                    color = tokens.textPrimary.toComposeColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = body,
                    style = PmType.body,
                    color = tokens.textSecondary.toComposeColor(),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail != null) detail()
            }
            Column(
                modifier = Modifier.widthIn(min = 152.dp, max = 208.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = toneColor,
                        contentColor = tone.contentColor(),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PmLayout.minTouchTarget),
                ) {
                    Text(
                        text = confirmLabel,
                        style = PmType.button,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        tokens.border.toComposeColor(),
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = tokens.textPrimary.toComposeColor(),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PmLayout.minTouchTarget),
                ) {
                    Text(
                        text = cancelLabel,
                        style = PmType.button,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Snackbar/toast de cena: aviso transitório sobre a tela (resultado de
 * comando, save gravado, recusa do núcleo) com tom, ação opcional e
 * fechar de 44dp — substitui o Snackbar de estoque com botão outlined
 * da MainActivity. Só apresentação: quem chama decide quando mostrar,
 * quando some e o que a ação faz; largura máxima de 560dp para não
 * atravessar a tela horizontal inteira.
 */
@Composable
fun PmSnackbar(
    message: String,
    modifier: Modifier = Modifier,
    tone: PmTone = PmTone.ACCENT,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val toneColor = tone.containerColor()
    val shape = RoundedCornerShape(PmLayout.cardRadius)
    Row(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(tokens.surfaceElevated.toComposeColor())
            .border(1.dp, toneColor.copy(alpha = 0.55f), shape)
            .padding(start = 12.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = message
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon ?: tone.defaultIcon(),
            contentDescription = null,
            tint = toneColor,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = message,
            style = PmType.body,
            color = tokens.textPrimary.toComposeColor(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .heightIn(min = PmLayout.minTouchTarget)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    style = PmType.bodyStrong,
                    color = tokens.accent.toComposeColor(),
                    maxLines = 1,
                )
            }
        }
        if (onDismiss != null) {
            PmCloseButton(
                contentDescription = "Fechar aviso",
                onClick = onDismiss,
            )
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

/**
 * Estado de erro com caminho de volta: título + motivo real do núcleo e
 * retry só quando repetir faz sentido (carregar save, importar arquivo,
 * comando recusado por estado transitório). Diferente de [EmptyState]
 * (ausência legítima) e de [PmBanner] (aviso inline sem bloquear a
 * seção): aqui a seção falhou e a tela declara isso em tom de erro.
 */
@Composable
fun ErrorState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    retryLabel: String = "Tentar de novo",
    onRetry: (() -> Unit)? = null,
) {
    val tokens = LocalTokens.current
    val errorColor = tokens.error.toComposeColor()
    val shape = RoundedCornerShape(PmLayout.cardRadius)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(errorColor.copy(alpha = 0.10f))
            .border(1.dp, errorColor.copy(alpha = 0.45f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics {
                contentDescription = "$title. $message"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(errorColor.copy(alpha = 0.16f))
                .border(1.dp, errorColor.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = errorColor,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = PmType.bodyStrong,
                color = tokens.textPrimary.toComposeColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = message,
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRetry != null) {
            Spacer(Modifier.width(10.dp))
            PrimaryButton(
                label = retryLabel,
                icon = Icons.Filled.Refresh,
                onClick = onRetry,
            )
        }
    }
}
