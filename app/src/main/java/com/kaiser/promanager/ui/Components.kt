package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.presentation.readmodel.BadgeSeverity
import com.kaiser.promanager.core.presentation.readmodel.NavigationBadge
import com.kaiser.promanager.core.presentation.readmodel.ScreenContent
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/**
 * Componentes únicos do scaffold (inventário fechado da skill UI premium):
 * card, vazio honesto, badge, linha de jogador, iniciais de escudo/rosto.
 * Componente novo só com prova de que nenhum destes serve. Estados:
 * normal, selecionado, desabilitado com motivo, vazio honesto, erro —
 * carregando é o rótulo de ocupação do holder, sem dado falso.
 */

@Composable
fun PmCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val tokens = LocalTokens.current
    val shape = RoundedCornerShape(PmLayout.cardRadius)
    var cardModifier = modifier
        .clip(shape)
        .background(
            if (highlight) {
                tokens.surfaceElevated.toComposeColor()
            } else {
                tokens.surface.toComposeColor()
            },
        )
        .border(1.dp, tokens.border.toComposeColor(), shape)
    if (onClick != null) cardModifier = cardModifier.clickable(onClick = onClick)
    Column(
        modifier = cardModifier.padding(
            if (highlight) PmLayout.cardPaddingHighlight else PmLayout.cardPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) {
            Text(
                text = title,
                style = PmType.blockTitle,
                color = tokens.textPrimary.toComposeColor(),
            )
        }
        content()
    }
}

/** Vazio honesto: motivo vindo do modelo, nunca lista muda nem exemplo. */
@Composable
fun EmptyState(reasonPt: String, modifier: Modifier = Modifier) {
    val tokens = LocalTokens.current
    Text(
        text = reasonPt,
        style = PmType.body,
        color = tokens.textSecondary.toComposeColor(),
        modifier = modifier.padding(vertical = 8.dp),
    )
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
fun PmBadge(badge: NavigationBadge) {
    val tokens = LocalTokens.current
    val background = when (badge.severity) {
        BadgeSeverity.INFO -> tokens.accent.toComposeColor()
        BadgeSeverity.WARNING -> tokens.warning.toComposeColor()
        BadgeSeverity.URGENT -> tokens.error.toComposeColor()
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics { contentDescription = badge.labelPt },
    ) {
        Text(
            text = badge.count.toString(),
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
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Column {
        Button(
            onClick = onClick,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.accent.toComposeColor(),
                contentColor = tokens.textOnAccent.toComposeColor(),
                disabledContainerColor =
                    tokens.disabledBackground.toComposeColor(),
                disabledContentColor = tokens.disabledText.toComposeColor(),
            ),
            modifier = Modifier.heightIn(min = PmLayout.minTouchTarget),
        ) {
            Text(label, style = PmType.button)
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
fun SecondaryButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val tokens = LocalTokens.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = PmLayout.minTouchTarget),
    ) {
        Text(
            label,
            style = PmType.button,
            color = tokens.textPrimary.toComposeColor(),
        )
    }
}

/**
 * Iniciais como fallback de escudo/miniface enquanto o transporte auditado
 * de assets não existe. Nunca rosto/escudo de outro: iniciais do próprio
 * nome sobre superfície elevada, idêntico em todo o app.
 */
@Composable
fun InitialsAvatar(name: String?, size: androidx.compose.ui.unit.Dp) {
    val tokens = LocalTokens.current
    val initials = name?.trim()?.split(Regex("\\s+"))
        ?.filter { it.isNotEmpty() }
        ?.take(2)?.joinToString("") { it.first().uppercase() }
        ?: "?"
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(tokens.surfaceElevated.toComposeColor())
            .border(1.dp, tokens.border.toComposeColor(), CircleShape)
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
            color = tokens.textPrimary.toComposeColor(),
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
    onClick: () -> Unit,
) {
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier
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
        if (selected) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(36.dp)
                    .background(tokens.accent.toComposeColor()),
            )
            Spacer(Modifier.width(8.dp))
        }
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
    }
}

/** Linha chave/valor de detalhe e perfil. Valor ausente não vira zero. */
@Composable
fun DetailLine(label: String, value: String?) {
    if (value == null) return
    val tokens = LocalTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
        )
        Text(
            value,
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
        )
    }
}

fun eur(amountEur: Long): String = PtBrFormat.eur(amountEur)

fun signedEur(amountEur: Long): String =
    if (amountEur > 0) "+${PtBrFormat.eur(amountEur)}" else PtBrFormat.eur(amountEur)

/** Valor do conteúdo ou `null` quando ausente (motivo fica na seção). */
fun <T> ScreenContent<T>.valueOrNull(): T? =
    (this as? ScreenContent.Available<T>)?.value
