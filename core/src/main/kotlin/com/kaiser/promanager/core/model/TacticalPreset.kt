package com.kaiser.promanager.core.model

/**
 * Preset tático como DADO: estilo de jogo + parâmetros de impacto.
 *
 * Aqui mora só o modelo. Quem traduz estes parâmetros em comportamento de
 * partida (chances, xG, estatísticas, campo 2D) é o motor de partida, em
 * outra frente — mas o contrato é este: todo parâmetro é 0..100, 50 é o
 * neutro, e o impacto precisa ser legível no resultado (identidade do jogo).
 */

enum class PlayingStyle {
    BALANCED,
    POSSESSION,
    HIGH_PRESS,
    COUNTER_ATTACK,
    LOW_BLOCK,
    DIRECT,
    WING_PLAY,
}

/**
 * Parâmetros de impacto do estilo, todos 0..100 (50 = neutro):
 * - [tempo]: ritmo de circulação e de transição.
 * - [pressingIntensity]: altura e agressividade da pressão sem bola.
 * - [defensiveLineHeight]: altura da linha defensiva (0 = bloco baixo).
 * - [width]: largura do time com bola (0 = estreito/central).
 * - [riskTaking]: risco no passe e no posicionamento (mais chance dos dois lados).
 * - [passingDirectness]: 0 = posse curta, 100 = jogo direto/vertical.
 * - [counterPressing]: pressão imediata pós-perda.
 */
data class TacticalParameters(
    val tempo: Int = 50,
    val pressingIntensity: Int = 50,
    val defensiveLineHeight: Int = 50,
    val width: Int = 50,
    val riskTaking: Int = 50,
    val passingDirectness: Int = 50,
    val counterPressing: Int = 50,
) {
    init {
        requireAllInRange(
            "TacticalParameters", 0, 100,
            tempo, pressingIntensity, defensiveLineHeight, width,
            riskTaking, passingDirectness, counterPressing,
        )
    }
}

data class TacticalPreset(
    /** ID estável do preset (ex.: "pressao_alta"); gravado no save do clube. */
    val id: String,
    val name: String,
    val style: PlayingStyle,
    /** Formação base do preset, ex.: "4-3-3". Dado de exibição/estrutura. */
    val formation: String,
    val parameters: TacticalParameters,
) {
    init {
        require(id.isNotBlank()) { "TacticalPreset.id vazio" }
        require(name.isNotBlank()) { "TacticalPreset.name vazio (id=$id)" }
        require(formation.isNotBlank()) { "TacticalPreset.formation vazia (id=$id)" }
    }
}

/**
 * Presets padrão de fábrica. São dado inicial: o jogador pode ajustar os
 * parâmetros e o save guarda o preset em uso por clube (ver
 * [ClubCareerState.tacticalPresetId]).
 */
object TacticalPresets {
    val BALANCED: TacticalPreset = TacticalPreset(
        id = "equilibrado",
        name = "Equilibrado",
        style = PlayingStyle.BALANCED,
        formation = "4-4-2",
        parameters = TacticalParameters(),
    )

    val HIGH_PRESS: TacticalPreset = TacticalPreset(
        id = "pressao_alta",
        name = "Pressão alta",
        style = PlayingStyle.HIGH_PRESS,
        formation = "4-3-3",
        parameters = TacticalParameters(
            tempo = 75,
            pressingIntensity = 90,
            defensiveLineHeight = 80,
            width = 65,
            riskTaking = 65,
            passingDirectness = 55,
            counterPressing = 90,
        ),
    )

    val POSSESSION: TacticalPreset = TacticalPreset(
        id = "posse_de_bola",
        name = "Posse de bola",
        style = PlayingStyle.POSSESSION,
        formation = "4-3-3",
        parameters = TacticalParameters(
            tempo = 45,
            pressingIntensity = 60,
            defensiveLineHeight = 65,
            width = 70,
            riskTaking = 40,
            passingDirectness = 20,
            counterPressing = 65,
        ),
    )

    val COUNTER_ATTACK: TacticalPreset = TacticalPreset(
        id = "contra_ataque",
        name = "Contra-ataque",
        style = PlayingStyle.COUNTER_ATTACK,
        formation = "4-2-3-1",
        parameters = TacticalParameters(
            tempo = 70,
            pressingIntensity = 35,
            defensiveLineHeight = 30,
            width = 55,
            riskTaking = 55,
            passingDirectness = 80,
            counterPressing = 25,
        ),
    )

    val LOW_BLOCK: TacticalPreset = TacticalPreset(
        id = "bloco_baixo",
        name = "Bloco baixo",
        style = PlayingStyle.LOW_BLOCK,
        formation = "5-3-2",
        parameters = TacticalParameters(
            tempo = 35,
            pressingIntensity = 20,
            defensiveLineHeight = 15,
            width = 40,
            riskTaking = 30,
            passingDirectness = 70,
            counterPressing = 15,
        ),
    )

    val ALL: List<TacticalPreset> = listOf(BALANCED, HIGH_PRESS, POSSESSION, COUNTER_ATTACK, LOW_BLOCK)

    fun byId(id: String): TacticalPreset? = ALL.firstOrNull { it.id == id }
}
