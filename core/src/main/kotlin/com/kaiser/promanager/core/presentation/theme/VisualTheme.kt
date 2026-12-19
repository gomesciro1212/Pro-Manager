package com.kaiser.promanager.core.presentation.theme

/**
 * Tokens de cor de um tema, nomeados por função — nunca por valor.
 *
 * Só entram tokens com uso previsto nas telas do documento-mestre
 * (seções 2 e 4): painel principal, lista+perfil de Elenco/Mercado/
 * Scout/Base, Táticas em abas, partida com campo 2D e telas fora da
 * carreira (menu, nova carreira, entrevista, saves, avatar), tudo em
 * horizontal com drawer lateral + painel de detalhe no Redmi 12.
 *
 * Regra de uso que a UI deve respeitar: sucesso/alerta/erro e cor de
 * clube nunca são a única identificação — sempre acompanham texto,
 * ícone ou forma (forma V/E/D, selo, rótulo).
 */
data class ThemeTokens(
    /** Fundo geral: atrás do drawer, do painel e das telas fora da carreira. */
    val background: ArgbColor,

    /** Superfície de card e de linha de lista (painel, elenco, mercado). */
    val surface: ArgbColor,

    /** Superfície elevada: painel de detalhe, menu, diálogo, aba ativa. */
    val surfaceElevated: ArgbColor,

    /** Texto principal sobre fundo e superfícies. */
    val textPrimary: ArgbColor,

    /** Texto secundário: metadado, legenda, coluna de apoio em tabela. */
    val textSecondary: ArgbColor,

    /** Acento do tema: ação primária, seleção, link, indicador ativo. */
    val accent: ArgbColor,

    /** Texto/ícone sobre fundo preenchido de [accent]. */
    val textOnAccent: ArgbColor,

    /** Separador de card/tabela; a identidade do card também vem da elevação. */
    val border: ArgbColor,

    /** Sucesso: vitória na forma, objetivo cumprido, saldo positivo. */
    val success: ArgbColor,

    /** Alerta: prazo, risco de lesão, objetivo em perigo. */
    val warning: ArgbColor,

    /** Erro: derrota na forma, falha, objetivo perdido. */
    val error: ArgbColor,

    /** Gramado do campo 2D da aba principal da partida. */
    val pitch: ArgbColor,

    /** Linhas e marcações sobre o gramado 2D. */
    val pitchLine: ArgbColor,

    /** Fundo de controle desabilitado; distinguível da superfície ativa. */
    val disabledBackground: ArgbColor,

    /** Texto desabilitado: legível no mínimo declarado, visivelmente apagado. */
    val disabledText: ArgbColor,

    /** Anel de foco (teclado/acessibilidade), visível sobre fundo e superfícies. */
    val focus: ArgbColor,
) {
    /** Todos os tokens com nome estável, para validação e diagnóstico. */
    fun namedTokens(): List<Pair<String, ArgbColor>> = listOf(
        "background" to background,
        "surface" to surface,
        "surfaceElevated" to surfaceElevated,
        "textPrimary" to textPrimary,
        "textSecondary" to textSecondary,
        "accent" to accent,
        "textOnAccent" to textOnAccent,
        "border" to border,
        "success" to success,
        "warning" to warning,
        "error" to error,
        "pitch" to pitch,
        "pitchLine" to pitchLine,
        "disabledBackground" to disabledBackground,
        "disabledText" to disabledText,
        "focus" to focus,
    )
}

/**
 * Um tema visual como dado puro.
 *
 * [id] é estável e serializável (save/preferência guardam o id, nunca o
 * índice na lista). [isDark] declara a polaridade para regras derivadas,
 * como o ajuste de luminosidade da cor do clube. Construir um tema não
 * valida contraste de propósito: quem reprova é [ThemeContrastValidator],
 * para tema ruim ser diagnosticável em vez de impossível de representar.
 */
data class VisualTheme(
    val id: String,
    val displayName: String,
    val isDark: Boolean,
    val tokens: ThemeTokens,
) {
    init {
        require(id.isNotBlank()) { "id de tema vazio" }
        require(displayName.isNotBlank()) { "nome de tema vazio: $id" }
    }
}
