package com.kaiser.promanager.core.training

/**
 * Constantes de calibração do treino — TODAS ainda não medidas em harness
 * executado (sem Java local; o CI é o primeiro compile/execução).
 *
 * Os valores foram desenhados por ordem de grandeza e conferidos numa
 * réplica analítica em Python do modelo de carga/risco (controle moderado
 * ~0,4% de lesão por jogador-semana; overload sustentado uma ordem de
 * grandeza acima). Constante só muda com antes/depois medido no harness de
 * temporadas, como manda a skill de sistemas.
 *
 * Modelo de carga único (treino + partida), em pontos:
 * - [com.kaiser.promanager.core.model.TrainingIntensity.loadPoints] é a
 *   carga semanal coletiva (35..110); partida de 90 min a 100% vale 90.
 * - Carga aguda ([com.kaiser.promanager.core.model.PlayerCareerState.acuteLoadMilli])
 *   recebe a carga cheia e decai 10%/dia; a crônica recebe
 *   [CHRONIC_LOAD_SHARE_MILLI]/1000 da carga e decai 2,5%/dia. Com essa
 *   combinação, uma semana normal repetida (treino moderado + 1 jogo)
 *   estabiliza a razão aguda/crônica perto de 1,0 logo após a carga da
 *   semana; semana dobrada empurra a razão para ~1,3.
 * - [CHRONIC_FLOOR_MILLI] evita razão explosiva no arranque da carreira
 *   (crônica ainda perto de zero): é o piso do denominador, não um valor
 *   gravado no estado.
 */
object TrainingCalibration {

    /** Fração da carga que alimenta a crônica, em milésimos (310 = 0,31). */
    const val CHRONIC_LOAD_SHARE_MILLI: Int = 310

    /** Piso do denominador da razão aguda/crônica, em pontos*1000. */
    const val CHRONIC_FLOOR_MILLI: Int = 260_000

    /** Decaimento diário da carga aguda, em milésimos retidos (900 = 0,90). */
    const val ACUTE_DAILY_RETENTION_MILLI: Int = 900

    /** Decaimento diário da carga crônica, em milésimos retidos (975 = 0,975). */
    const val CHRONIC_DAILY_RETENTION_MILLI: Int = 975

    /** Carga de uma semana de reabilitação de jogador lesionado, em pontos. */
    const val REHAB_WEEKLY_LOAD_POINTS: Int = 15

    /**
     * Fadiga acumulada gerada por ponto de carga de treino, em milésimos
     * (220 = 0,22): semana moderada soma ~13, muito alta ~24. A recuperação
     * diária total (treino aqui + [com.kaiser.promanager.core.people.PeopleEngine])
     * é calibrada para limpar a semana normal e não limpar a congestionada.
     */
    const val FATIGUE_PER_LOAD_POINT_MILLI: Int = 220

    /** Recuperação diária de fadiga da frente de treino, base (antes da comissão). */
    const val DAILY_FATIGUE_RECOVERY_BASE: Int = 2

    /** Razão aguda/crônica a partir da qual o risco de lesão sobe. */
    const val INJURY_RATIO_THRESHOLD_MILLI: Int = 1_150

    /** Probabilidade semanal base de lesão de treino, em milésimos (4 = 0,4%). */
    const val INJURY_BASE_RISK_MILLI: Int = 4

    /** Teto da probabilidade semanal de lesão de treino, em milésimos (180 = 18%). */
    const val INJURY_MAX_RISK_MILLI: Int = 180

    /** Risco semanal (milésimos) a partir do qual o relatório marca INJURY_RISK. */
    const val INJURY_RISK_FLAG_MILLI: Int = 30

    /**
     * Pontos de atributo por ponto de overall: o progresso fracionário
     * ([com.kaiser.promanager.core.model.PlayerCareerState.developmentProgressMilli])
     * é em milésimos de overall; cada overall inteiro distribui ~7 pontos de
     * atributo nos atributos do foco, o que move o score ponderado por
     * posição em ~1,0 — overall e atributos andam juntos, sem salto.
     */
    const val ATTRIBUTE_POINTS_PER_OVERALL: Int = 7

    /** Relatórios semanais retidos por clube em DevelopmentState. */
    const val REPORT_RETENTION_PER_CLUB: Int = 8

    /** Focos individuais máximos que o auxiliar prepara por semana. */
    const val ASSISTANT_MAX_INDIVIDUAL_FOCUSES: Int = 14
}
