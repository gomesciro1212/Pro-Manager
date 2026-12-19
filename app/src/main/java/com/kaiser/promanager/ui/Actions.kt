package com.kaiser.promanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.StaffSpecialty
import com.kaiser.promanager.core.model.TacticalPreset
import com.kaiser.promanager.core.model.TrainingFocus
import com.kaiser.promanager.core.model.TrainingIntensity
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.toComposeColor

/** Peças de ação compartilhadas: chip de escolha, stepper e campo. */

@Composable
fun <T> ChipRow(
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    val tokens = LocalTokens.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isSelected) {
                            tokens.accent.toComposeColor()
                        } else {
                            tokens.surface.toComposeColor()
                        },
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    label(option),
                    style = PmType.bodyStrong,
                    color = if (isSelected) {
                        tokens.textOnAccent.toComposeColor()
                    } else {
                        tokens.textPrimary.toComposeColor()
                    },
                )
            }
        }
    }
}

@Composable
fun StepperField(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val tokens = LocalTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = PmType.body,
            color = tokens.textSecondary.toComposeColor(),
            modifier = Modifier.weight(1f),
        )
        SecondaryButton("−", onClick = onMinus)
        Text(
            valueText,
            style = PmType.bodyStrong,
            color = tokens.textPrimary.toComposeColor(),
        )
        SecondaryButton("+", onClick = onPlus)
    }
}

@Composable
fun PmTextField(
    label: String,
    value: String,
    numeric: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, style = PmType.meta) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
        ),
        textStyle = PmType.body,
    )
}

@Composable
fun ActionColumn(content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

// ------------------------------------------------------------ rótulos PT

fun trainingFocusPt(focus: TrainingFocus): String = when (focus) {
    TrainingFocus.BALANCED -> "Equilibrado"
    TrainingFocus.TACTICAL_PRESET -> "Preset tático"
    TrainingFocus.TECHNICAL -> "Técnico"
    TrainingFocus.PHYSICAL -> "Físico"
    TrainingFocus.MENTAL -> "Mental"
    TrainingFocus.FINISHING -> "Finalização"
    TrainingFocus.DEFENDING -> "Defesa"
    TrainingFocus.GOALKEEPING -> "Goleiros"
    TrainingFocus.RECOVERY -> "Recuperação"
}

fun trainingIntensityPt(intensity: TrainingIntensity): String = when (intensity) {
    TrainingIntensity.LOW -> "Baixa"
    TrainingIntensity.MODERATE -> "Moderada"
    TrainingIntensity.HIGH -> "Alta"
    TrainingIntensity.VERY_HIGH -> "Muito alta"
}

fun staffRolePt(role: StaffRole): String = when (role) {
    StaffRole.ASSISTANT -> "Auxiliar"
    StaffRole.FITNESS_COACH -> "Preparador físico"
    StaffRole.MEDICAL -> "Médico"
    StaffRole.GOALKEEPER_COACH -> "Treinador de goleiros"
    StaffRole.ACADEMY_DIRECTOR -> "Diretor de base"
    StaffRole.SCOUT -> "Olheiro"
}

fun scoutSpecialtyPt(specialty: ScoutSpecialty): String = when (specialty) {
    ScoutSpecialty.GENERAL -> "Geral"
    ScoutSpecialty.YOUTH -> "Base"
    ScoutSpecialty.GOALKEEPERS -> "Goleiros"
    ScoutSpecialty.DEFENDERS -> "Defensores"
    ScoutSpecialty.MIDFIELDERS -> "Meio-campistas"
    ScoutSpecialty.ATTACKERS -> "Atacantes"
    ScoutSpecialty.TACTICAL_FIT -> "Encaixe tático"
}

fun staffSpecialtyPt(specialty: StaffSpecialty): String =
    specialty.name.lowercase().replace('_', ' ')
        .replaceFirstChar { it.uppercase() }

fun negotiationKindPt(kind: NegotiationKind): String = when (kind) {
    NegotiationKind.TRANSFER -> "Transferência"
    NegotiationKind.LOAN -> "Empréstimo"
    NegotiationKind.FREE_AGENT -> "Agente livre"
    NegotiationKind.RENEWAL -> "Renovação"
}

fun negotiationStatusPt(status: NegotiationStatus): String = when (status) {
    NegotiationStatus.OPEN -> "aberta"
    NegotiationStatus.COUNTERED -> "contraproposta na mesa"
    NegotiationStatus.ACCEPTED -> "aceita, executando"
    NegotiationStatus.REJECTED -> "recusada"
    NegotiationStatus.EXPIRED -> "expirada"
    NegotiationStatus.WITHDRAWN -> "retirada"
    NegotiationStatus.COMPLETED -> "concluída"
}

fun youthStatusPt(status: YouthStatus): String = when (status) {
    YouthStatus.ACADEMY -> "na base"
    YouthStatus.PROMOTED -> "promovido"
    YouthStatus.LOANED -> "emprestado"
    YouthStatus.RELEASED -> "dispensado"
}

/** O que o preset cobra, em linguagem de futebol, dos parâmetros reais. */
fun presetCostPt(preset: TacticalPreset): String {
    val p = preset.parameters
    val parts = mutableListOf<String>()
    parts += when {
        p.pressingIntensity >= 75 -> "pressão alta cobra fadiga e expõe as costas"
        p.pressingIntensity <= 35 -> "bloco baixo poupa perna e cede a bola"
        else -> "pressão média, sem custo extremo"
    }
    parts += when {
        p.riskTaking >= 70 -> "risco alto: mais chances dos dois lados"
        p.riskTaking <= 35 -> "risco baixo: jogo mais fechado"
        else -> "risco equilibrado"
    }
    parts += "formação ${preset.formation}"
    return parts.joinToString(" · ")
}
