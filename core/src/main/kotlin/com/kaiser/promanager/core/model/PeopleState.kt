package com.kaiser.promanager.core.model

/**
 * Estado de pessoas: papel no elenco, suspensão e empréstimo.
 *
 * Fonte única de verdade: lesão vive em [InjuryState], suspensão em
 * [SuspensionState], forma/moral/fadiga em [PlayerCareerState]. Nenhum
 * outro sistema guarda cópia dessas informações — motor, progressão,
 * mercado e UI leem daqui.
 */

/** Papel prometido/esperado do jogador no elenco. Alimenta moral e minutos. */
enum class SquadRole {
    KEY_PLAYER,
    FIRST_TEAM,
    ROTATION,
    BACKUP,
    YOUTH,
    ;

    /** Nome do papel em PT-BR para texto voltado ao usuário. */
    val labelPt: String
        get() = when (this) {
            KEY_PLAYER -> "jogador-chave"
            FIRST_TEAM -> "titular"
            ROTATION -> "rotação"
            BACKUP -> "reserva"
            YOUTH -> "base sub-20"
        }

    /**
     * Minutos por jogo que o papel normalmente implica na hierarquia
     * real do elenco (réplica sobre a base v1: peça-chave ~76, titular
     * ~54 porque são 14 para 11 vagas, rotação ~23, reserva ~6, base
     * ~2). Expectativa acima do realizável cobrava moral de todo o
     * elenco a cada jogo.
     */
    val expectedMinutesPerMatch: Int
        get() = when (this) {
            KEY_PLAYER -> 78
            FIRST_TEAM -> 56
            ROTATION -> 24
            BACKUP -> 8
            YOUTH -> 4
        }
}

/**
 * Suspensão e cartões acumulados numa competição específica.
 *
 * Suspensão só é cumprida em jogo da [competitionId] pelo clube do
 * jogador; trocar de competição não cumpre nem apaga. Amarelos acumulados
 * também são por competição e zeram ao gerar suspensão por acúmulo ou no
 * fim da temporada da competição.
 */
data class SuspensionState(
    val competitionId: CompetitionId,
    /** Jogos da competição ainda a cumprir. 0 = pode jogar. */
    val matchesRemaining: Int = 0,
    /** Amarelos acumulados nesta competição rumo à suspensão automática. */
    val accumulatedYellowCards: Int = 0,
    /** Motivo legível da suspensão vigente (expulsão, acúmulo). */
    val reason: String = "",
) {
    init {
        require(matchesRemaining >= 0) {
            "SuspensionState.matchesRemaining negativo: $matchesRemaining"
        }
        require(accumulatedYellowCards >= 0) {
            "SuspensionState.accumulatedYellowCards negativo: $accumulatedYellowCards"
        }
    }

    val isSuspended: Boolean get() = matchesRemaining > 0
}

/**
 * Empréstimo vigente. O jogador joga pelo clube em
 * [PlayerCareerState.clubId]; [parentClubId] é o dono do contrato.
 * A folha é dividida por [wageSharePercent] (percentual pago pelo clube
 * que recebe). No retorno, o empréstimo some e a folha volta inteira ao
 * clube de origem — sem campo espelhado para divergir.
 */
data class LoanState(
    val parentClubId: ClubId,
    /** Ano de término da temporada do retorno (ex.: 2027 = fim de 2026/27). */
    val untilSeasonYear: Int,
    /** Percentual do salário pago pelo clube que recebe, 0..100. */
    val wageSharePercent: Int = 100,
    /** Taxa de empréstimo paga ao clube de origem na assinatura. */
    val loanFeeEur: Long = 0L,
    /** Opção de compra ao fim do empréstimo, se negociada. */
    val buyOptionEur: Long? = null,
    /** Obrigação de compra se atingir os minutos combinados. */
    val buyObligationMinutes: Int? = null,
    /** Pode ser chamado de volta na janela de janeiro. */
    val recallAllowed: Boolean = false,
) {
    init {
        require(untilSeasonYear in 2000..2100) {
            "LoanState.untilSeasonYear fora de 2000..2100: $untilSeasonYear"
        }
        require(wageSharePercent in 0..100) {
            "LoanState.wageSharePercent fora de 0..100: $wageSharePercent"
        }
        require(loanFeeEur >= 0L) { "LoanState.loanFeeEur negativo: $loanFeeEur" }
        if (buyOptionEur != null) {
            require(buyOptionEur >= 0L) { "LoanState.buyOptionEur negativo: $buyOptionEur" }
        }
        if (buyObligationMinutes != null) {
            require(buyObligationMinutes > 0) {
                "LoanState.buyObligationMinutes deve ser positivo: $buyObligationMinutes"
            }
        }
    }
}
