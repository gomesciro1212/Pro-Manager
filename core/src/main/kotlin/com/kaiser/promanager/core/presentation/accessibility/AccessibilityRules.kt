package com.kaiser.promanager.core.presentation.accessibility

import com.kaiser.promanager.core.presentation.match.PlaybackSpeed
import com.kaiser.promanager.core.presentation.readmodel.DetailPanelKind
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.presentation.theme.ThemeContrastValidator
import com.kaiser.promanager.core.presentation.theme.VisualTheme

/**
 * Acessibilidade e legibilidade como dados verificáveis do núcleo.
 *
 * A UI horizontal (especificação, seções 1.1–1.4 e 5) consome estas
 * regras; nenhuma tela inventa piso próprio. O que aqui é número é
 * piso ou teto cobrado em teste sobre temas, navegação e cena — não é
 * medição no aparelho: legibilidade real no Redmi 12 continua sendo
 * prova de playtest.
 */
object AccessibilityFloors {
    /** Alvo de toque mínimo de qualquer ação, em dp. */
    const val MIN_TOUCH_TARGET_DP: Int = 44

    /** Altura mínima de linha de lista tocável, em dp. */
    const val MIN_LIST_ROW_DP: Int = 48

    /** Fonte mínima de leitura (metadado), em sp. Nunca encolhe. */
    const val MIN_FONT_SP: Int = 12

    /** Corpo de texto principal, em sp. */
    const val BODY_FONT_SP: Int = 14

    /** No máximo três tamanhos de fonte por tela. */
    const val MAX_FONT_SIZES_PER_SCREEN: Int = 3

    /** Inset mínimo do conteúdo interativo nas bordas laterais, em dp. */
    const val MIN_EDGE_INSET_DP: Int = 16

    /** Maior escala de texto do sistema que o layout precisa absorver. */
    const val MAX_SUPPORTED_FONT_SCALE: Double = 1.3
}

/** Papel tipográfico da especificação (seção 1.2) como dado. */
enum class TypeRole(
    val sizeSp: Int,
    val weight: Int,
    /** Número tabular: tabela e placar não dançam ao trocar dígito. */
    val tabularNumbers: Boolean,
    /** Papel que exibe número essencial (nunca cortado, ver abaixo). */
    val essentialNumber: Boolean,
) {
    DISPLAY(28, 600, tabularNumbers = true, essentialNumber = true),
    SCREEN_TITLE(20, 600, tabularNumbers = false, essentialNumber = false),
    BLOCK_TITLE(16, 600, tabularNumbers = false, essentialNumber = false),
    BODY(14, 400, tabularNumbers = false, essentialNumber = false),
    BODY_STRONG(14, 500, tabularNumbers = true, essentialNumber = false),
    METADATA(12, 400, tabularNumbers = true, essentialNumber = false),
    BIG_NUMBER(24, 600, tabularNumbers = true, essentialNumber = true),
    BUTTON(14, 500, tabularNumbers = false, essentialNumber = false),
}

/**
 * Estado nunca identificado só por cor: cada estado carrega rótulo de
 * texto e ícone nomeado além do token de cor. Cor reforça, texto decide
 * (especificação, seção 1.4). O nome do ícone é dado para a UI mapear
 * ao desenho; o núcleo não desenha.
 */
enum class StateIndicator(
    val labelPt: String,
    val iconName: String,
    /** Token de [com.kaiser.promanager.core.presentation.theme.ThemeTokens]. */
    val colorToken: String,
) {
    FORM_WIN("Vitória", "check", "success"),
    FORM_DRAW("Empate", "minus", "warning"),
    FORM_LOSS("Derrota", "cross", "error"),
    OBJECTIVE_MET("Objetivo cumprido", "check-circle", "success"),
    OBJECTIVE_AT_RISK("Objetivo em risco", "alert-triangle", "warning"),
    OBJECTIVE_FAILED("Objetivo perdido", "cross-circle", "error"),
    BALANCE_POSITIVE("Saldo positivo", "arrow-up", "success"),
    BALANCE_NEGATIVE("Saldo negativo", "arrow-down", "error"),
    BADGE_INFO("Informação", "info", "accent"),
    BADGE_WARNING("Atenção", "alert-triangle", "warning"),
    BADGE_URGENT("Urgente", "alert-octagon", "error"),
    SELECTED("Selecionado", "check", "accent"),
    DISABLED("Indisponível", "slash", "disabledText"),
    INJURED("Lesionado", "medical-cross", "error"),
    SUSPENDED("Suspenso", "pause-circle", "warning"),
}

/** Preferência de movimento do usuário/sistema, respeitada pela UI. */
enum class MotionPreference { FULL, REDUCED }

/**
 * Política de movimento derivada da preferência. Com movimento
 * reduzido: abertura sem coreografia, transições instantâneas, cena 2D
 * sem balanço ambiente e velocidade de reprodução limitada ao normal —
 * o resultado da partida nunca muda, só a apresentação.
 */
data class MotionPolicy(
    val openingAnimationMs: Int,
    val transitionMs: Int,
    /** Multiplicador do movimento ambiente dos agentes (1 = cheio). */
    val ambientMotionScale: Double,
    val maxPlaybackSpeed: PlaybackSpeed,
) {
    companion object {
        fun forPreference(preference: MotionPreference): MotionPolicy =
            when (preference) {
                MotionPreference.FULL -> MotionPolicy(
                    openingAnimationMs = 900,
                    transitionMs = 200,
                    ambientMotionScale = 1.0,
                    maxPlaybackSpeed = PlaybackSpeed.TURBO,
                )
                MotionPreference.REDUCED -> MotionPolicy(
                    openingAnimationMs = 0,
                    transitionMs = 0,
                    ambientMotionScale = 0.0,
                    maxPlaybackSpeed = PlaybackSpeed.NORMAL,
                )
            }
    }

    /** Velocidade efetiva: pedido acima do teto da política é limitado. */
    fun effectiveSpeed(requested: PlaybackSpeed): PlaybackSpeed =
        if (requested.matchMinutesPerRealSecond >
            maxPlaybackSpeed.matchMinutesPerRealSecond
        ) {
            maxPlaybackSpeed
        } else {
            requested
        }
}

/** O que o layout faz quando o texto escalado não cabe no bloco. */
enum class TextOverflowResponse {
    /** Quebra em mais linhas dentro do bloco. */
    WRAP,

    /** Bloco sai para o painel de detalhe ou aba. */
    MOVE_TO_DETAIL,

    /** Área de conteúdo rola; número essencial nunca é cortado. */
    SCROLL_CONTENT,
}

/**
 * Regra de texto escalável: número essencial (placar, overall, saldo,
 * confiança) nunca é truncado nem encolhido abaixo do piso; se não
 * couber na escala do sistema, o layout responde com quebra, detalhe
 * ou rolagem — nessa ordem de preferência.
 */
object ScalableTextRule {
    val overflowPreference: List<TextOverflowResponse> = listOf(
        TextOverflowResponse.WRAP,
        TextOverflowResponse.MOVE_TO_DETAIL,
        TextOverflowResponse.SCROLL_CONTENT,
    )

    /** Truncar número essencial é proibido em qualquer escala. */
    const val ESSENTIAL_NUMBER_TRUNCATION_ALLOWED: Boolean = false

    /**
     * Tamanho efetivo de um papel na escala do sistema, limitado à
     * escala suportada e nunca abaixo do piso de leitura.
     */
    fun effectiveSizeSp(role: TypeRole, fontScale: Double): Double {
        val scale = fontScale.coerceIn(1.0, AccessibilityFloors.MAX_SUPPORTED_FONT_SCALE)
        return maxOf(
            AccessibilityFloors.MIN_FONT_SP.toDouble(),
            role.sizeSp * scale,
        )
    }
}

/** Região focável da tela, na ordem de leitura. */
enum class FocusRegion(val labelPt: String) {
    DRAWER("Menu lateral"),
    SCREEN_TITLE("Título da tela"),
    PRIMARY_ACTION("Ação principal"),
    CONTENT("Conteúdo"),
    DETAIL_PANEL("Painel de detalhe"),
}

/**
 * Ordem de foco/leitura por destino do drawer: menu, título, conteúdo,
 * detalhe (quando o destino tem painel) e ação principal por último —
 * quem navega por foco ou leitor de tela ouve o contexto antes de ser
 * levado a agir. Destino sem painel não declara região de detalhe.
 */
object FocusOrder {
    fun forDestination(destination: ScreenDestination): List<FocusRegion> {
        val regions = mutableListOf(
            FocusRegion.DRAWER,
            FocusRegion.SCREEN_TITLE,
            FocusRegion.CONTENT,
        )
        if (destination.detailPanel != DetailPanelKind.NONE) {
            regions += FocusRegion.DETAIL_PANEL
        }
        regions += FocusRegion.PRIMARY_ACTION
        return regions
    }
}

/** Uma reprovação de acessibilidade, legível para teste e diagnóstico. */
data class AccessibilityViolation(val rule: String, val detail: String)

/**
 * Auditoria única: temas (contraste já validado por token), escala
 * tipográfica, indicadores de estado e ordem de foco. Lista vazia
 * aprova; qualquer item reprova a entrada no catálogo/UI.
 */
object AccessibilityAudit {

    fun auditThemes(themes: List<VisualTheme>): List<AccessibilityViolation> =
        themes.flatMap { theme ->
            ThemeContrastValidator.validate(theme).map { violation ->
                AccessibilityViolation(
                    rule = "contraste de tema",
                    detail = "${theme.id}: $violation",
                )
            }
        }

    fun auditTypeScale(roles: List<TypeRole> = TypeRole.values().toList()):
        List<AccessibilityViolation> {
        val violations = mutableListOf<AccessibilityViolation>()
        for (role in roles) {
            if (role.sizeSp < AccessibilityFloors.MIN_FONT_SP) {
                violations += AccessibilityViolation(
                    rule = "piso de fonte",
                    detail = "$role tem ${role.sizeSp} sp, abaixo de " +
                        "${AccessibilityFloors.MIN_FONT_SP} sp",
                )
            }
            if (role.essentialNumber && !role.tabularNumbers) {
                violations += AccessibilityViolation(
                    rule = "número essencial tabular",
                    detail = "$role exibe número essencial sem tabular",
                )
            }
        }
        val body = roles.firstOrNull { it == TypeRole.BODY }
        if (body != null && body.sizeSp != AccessibilityFloors.BODY_FONT_SP) {
            violations += AccessibilityViolation(
                rule = "corpo de texto",
                detail = "BODY tem ${body.sizeSp} sp, esperado " +
                    "${AccessibilityFloors.BODY_FONT_SP} sp",
            )
        }
        return violations
    }

    fun auditStateIndicators(
        indicators: List<StateIndicator> = StateIndicator.values().toList(),
    ): List<AccessibilityViolation> {
        val violations = mutableListOf<AccessibilityViolation>()
        for (indicator in indicators) {
            if (indicator.labelPt.isBlank() || indicator.iconName.isBlank()) {
                violations += AccessibilityViolation(
                    rule = "estado nunca só por cor",
                    detail = "$indicator sem rótulo ou ícone",
                )
            }
        }
        // Estados opostos não podem compartilhar o mesmo par rótulo+ícone:
        // quem não distingue a cor precisa distinguir o estado.
        val pairs = indicators.map { it.labelPt to it.iconName }
        if (pairs.distinct().size != pairs.size) {
            violations += AccessibilityViolation(
                rule = "estado nunca só por cor",
                detail = "dois estados compartilham rótulo e ícone",
            )
        }
        return violations
    }

    fun auditFocusOrder(
        destinations: List<ScreenDestination> =
            ScreenDestination.values().toList(),
    ): List<AccessibilityViolation> {
        val violations = mutableListOf<AccessibilityViolation>()
        for (destination in destinations) {
            val order = FocusOrder.forDestination(destination)
            if (order.distinct().size != order.size) {
                violations += AccessibilityViolation(
                    rule = "ordem de foco",
                    detail = "$destination repete região na ordem de leitura",
                )
            }
            val hasDetail = FocusRegion.DETAIL_PANEL in order
            val expectsDetail =
                destination.detailPanel != DetailPanelKind.NONE
            if (hasDetail != expectsDetail) {
                violations += AccessibilityViolation(
                    rule = "ordem de foco",
                    detail = "$destination declara detalhe=$hasDetail, " +
                        "esperado $expectsDetail",
                )
            }
            if (order.lastOrNull() != FocusRegion.PRIMARY_ACTION) {
                violations += AccessibilityViolation(
                    rule = "ordem de foco",
                    detail = "$destination não termina na ação principal",
                )
            }
        }
        return violations
    }
}
