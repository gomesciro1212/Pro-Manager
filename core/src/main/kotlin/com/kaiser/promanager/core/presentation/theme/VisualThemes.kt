package com.kaiser.promanager.core.presentation.theme

/**
 * Os 8 temas visuais reais do Pro Manager atual, reconciliados de fonte
 * local verificável (17 dez 2026): `ThemeRegistry.kt` em
 * `~/workspace/pro-manager-27/github-upload/atual/.../core/theme/`
 * (cópias `old/` e `clean/` idênticas, mesmo md5). Ids, nomes e valores
 * de fundo/superfície/elevada/texto/texto secundário/acento/gramado são
 * os do jogo atual, sem renomear. Todos os 8 são escuros, como lá.
 *
 * Mapeamento: background=bg, surface=surface, surfaceElevated=elevated,
 * textPrimary=text, textSecondary=textSecondary, accent=accent,
 * textOnAccent=onAccent, pitch=pitchGrassLight, pitchLine=branco.
 * Sucesso/alerta vêm das constantes semânticas do jogo atual
 * (`Color.kt`: BrandSuccess 0x10B981, BrandYellow 0xF59E0B).
 *
 * Ajustes mínimos de contraste, calculados por luminância WCAG e
 * cobrados por [ThemeContrastValidator] (registrados um a um):
 * - Deep Purple: accent 0x9D4EDD dava 4,22:1 como texto sobre a
 *   superfície elevada (< 4,5); clareado 6% rumo ao branco para
 *   0xA359DF (4,67:1) e textOnAccent trocado do branco (4,16:1 sobre o
 *   novo acento) para o próprio fundo 0x100020 (4,84:1).
 * - Erro: BrandRed 0xEF4444 reprovava em 4 temas (pior 3,75:1 no
 *   Emerald Turf); usado 0xF87171 em todos (pior 5,10:1).
 * - Borda: o highlight real ficava entre 1,04:1 e 1,27:1 sobre a
 *   elevada (< 1,8); cada borda é o highlight misturado ao texto
 *   secundário até ~1,85:1, preservando o matiz do tema.
 * - Desabilitado (não existe no jogo atual): fundo é o highlight
 *   clareado 12% rumo ao texto secundário e o texto é o secundário
 *   escurecido até ~3,66:1 — legível, apagado e distinguível.
 * - Foco = acento do tema (já ajustado no Deep Purple).
 */
object VisualThemes {

    private fun c(rgb: Int): ArgbColor = ArgbColor.opaque(rgb)

    val DARK_VOLT: VisualTheme = VisualTheme(
        id = "dark_volt",
        displayName = "Dark Volt (Padrão)",
        isDark = true,
        tokens = ThemeTokens(
            background = c(0x090909),
            surface = c(0x151515),
            surfaceElevated = c(0x1F1F23),
            textPrimary = c(0xFFFFFF),
            textSecondary = c(0xC7C7C7),
            accent = c(0xE8FF2A),
            textOnAccent = c(0x090909),
            border = c(0x4A4A4A),
            success = c(0x10B981),
            warning = c(0xF59E0B),
            error = c(0xF87171),
            pitch = c(0x172920),
            pitchLine = c(0xFFFFFF),
            disabledBackground = c(0x3E3E3E),
            disabledText = c(0x979797),
            focus = c(0xE8FF2A),
        ),
    )

    val VOLT_FIELD: VisualTheme = VisualTheme(
        id = "volt_field",
        displayName = "Volt Field",
        isDark = true,
        tokens = ThemeTokens(
            background = c(0x08120C),
            surface = c(0x0A1E12),
            surfaceElevated = c(0x0B2314),
            textPrimary = c(0xFDFFF5),
            textSecondary = c(0xC4CCC4),
            accent = c(0xCCFF00),
            textOnAccent = c(0x090909),
            border = c(0x33513E),
            success = c(0x10B981),
            warning = c(0xF59E0B),
            error = c(0xF87171),
            pitch = c(0x1E3828),
            pitchLine = c(0xFFFFFF),
            disabledBackground = c(0x23432F),
            disabledText = c(0x88998D),
            focus = c(0xCCFF00),
        ),
    )

    val NIGHT_STADIUM: VisualTheme = VisualTheme(
        id = "night_stadium",
        displayName = "Night Stadium",
        isDark = true,
        tokens = ThemeTokens(
            background = c(0x0A0E1A),
            surface = c(0x101624),
            surfaceElevated = c(0x121928),
            textPrimary = c(0xFEFEFE),
            textSecondary = c(0xC6CBD2),
            accent = c(0xE2E8F0),
            textOnAccent = c(0x090909),
            border = c(0x3F4756),
            success = c(0x10B981),
            warning = c(0xF59E0B),
            error = c(0xF87171),
            pitch = c(0x232B39),
            pitchLine = c(0xFFFFFF),
            disabledBackground = c(0x2E3646),
            disabledText = c(0x888E99),
            focus = c(0xE2E8F0),
        ),
    )

    val ELECTRIC_BLUE: VisualTheme = VisualTheme(
        id = "electric_blue",
        displayName = "Electric Blue",
        isDark = true,
        tokens = ThemeTokens(
            background = c(0x050E18),
            surface = c(0x061524),
            surfaceElevated = c(0x071829),
            textPrimary = c(0xF5FEFF),
            textSecondary = c(0xB8CBD3),
            accent = c(0x00E5FF),
            textOnAccent = c(0x090909),
            border = c(0x31475A),
            success = c(0x10B981),
            warning = c(0xF59E0B),
            error = c(0xF87171),
            pitch = c(0x17293B),
            pitchLine = c(0xFFFFFF),
            disabledBackground = c(0x1E3449),
            disabledText = c(0x778C99),
            focus = c(0x00E5FF),
        ),
    )

    val CRIMSON_FIRE: VisualTheme = VisualTheme(
        id = "crimson_fire",
        displayName = "Crimson Fire",
        isDark = true,
        tokens = ThemeTokens(
            background = c(0x150407),
            surface = c(0x25070C),
            surfaceElevated = c(0x2B080E),
            textPrimary = c(0xFFF7F9),
            textSecondary = c(0xC8C0CA),
            accent = c(0xFF3366),
            textOnAccent = c(0x090909),
            border = c(0x603941),
            success = c(0x10B981),
            warning = c(0xF59E0B),
            error = c(0xF87171),
            pitch = c(0x3E191E),
            pitchLine = c(0xFFFFFF),
            disabledBackground = c(0x4E2229),
            disabledText = c(0x97818A),
            focus = c(0xFF3366),
        ),
    )

    val GOLD_CHAMPION: VisualTheme = VisualTheme(
        id = "gold_champion",
        displayName = "Gold Champion",
        isDark = true,
        tokens = ThemeTokens(
            background = c(0x140D00),
            surface = c(0x291C00),
            surfaceElevated = c(0x312200),
            textPrimary = c(0xFFFCF5),
            textSecondary = c(0xC8C8C4),
            accent = c(0xFFB703),
            textOnAccent = c(0x090909),
            border = c(0x5E4C21),
            success = c(0x10B981),
            warning = c(0xF59E0B),
            error = c(0xF87171),
            pitch = c(0x47350F),
            pitchLine = c(0xFFFFFF),
            disabledBackground = c(0x574418),
            disabledText = c(0xA7A292),
            focus = c(0xFFB703),
        ),
    )

    val DEEP_PURPLE: VisualTheme = VisualTheme(
        id = "deep_purple",
        displayName = "Deep Purple",
        isDark = true,
        tokens = ThemeTokens(
            background = c(0x100020),
            surface = c(0x16002B),
            surfaceElevated = c(0x180030),
            textPrimary = c(0xFBF8FE),
            textSecondary = c(0xC2C2D1),
            accent = c(0xA359DF),
            textOnAccent = c(0x100020),
            border = c(0x4D3666),
            success = c(0x10B981),
            warning = c(0xF59E0B),
            error = c(0xF87171),
            pitch = c(0x290F41),
            pitchLine = c(0xFFFFFF),
            disabledBackground = c(0x33174E),
            disabledText = c(0x837797),
            focus = c(0xA359DF),
        ),
    )

    val EMERALD_TURF: VisualTheme = VisualTheme(
        id = "emerald_turf",
        displayName = "Emerald Turf",
        isDark = true,
        tokens = ThemeTokens(
            background = c(0x021E17),
            surface = c(0x032C22),
            surfaceElevated = c(0x043226),
            textPrimary = c(0xF5FCFA),
            textSecondary = c(0xB9C8CB),
            accent = c(0x10B981),
            textOnAccent = c(0x090909),
            border = c(0x295D51),
            success = c(0x10B981),
            warning = c(0xF59E0B),
            error = c(0xF87171),
            pitch = c(0x1B3F2E),
            pitchLine = c(0xFFFFFF),
            disabledBackground = c(0x1B5244),
            disabledText = c(0x92AAA9),
            focus = c(0x10B981),
        ),
    )

    /** Os 8 temas, na ordem do registro do jogo atual. */
    val all: List<VisualTheme> = listOf(
        DARK_VOLT,
        VOLT_FIELD,
        NIGHT_STADIUM,
        ELECTRIC_BLUE,
        CRIMSON_FIRE,
        GOLD_CHAMPION,
        DEEP_PURPLE,
        EMERALD_TURF,
    )

    /** Tema padrão: o Dark Volt, padrão também no jogo atual. */
    val default: VisualTheme = DARK_VOLT

    /** Busca por id estável; id desconhecido devolve `null`, nunca chute. */
    fun byId(id: String): VisualTheme? = all.firstOrNull { it.id == id }

    init {
        require(all.size == 8) { "o remaster tem exatamente 8 temas, há ${all.size}" }
        require(all.map { it.id }.distinct().size == all.size) { "id de tema duplicado" }
        require(all.map { it.displayName }.distinct().size == all.size) {
            "nome de tema duplicado"
        }
    }
}
