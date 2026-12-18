package com.kaiser.promanager.core.model

/**
 * Estado agregado de gestão: diretoria/presidente, comissão técnica,
 * caixa de entrada e carreira do treinador.
 *
 * Vive dentro de [CareerState] e no mesmo save. Save antigo migra com
 * este estado vazio — nenhum objetivo, funcionário, mensagem ou histórico
 * é fabricado na migração; a inicialização acontece na progressão quando
 * o sistema de gestão está ligado e as bases do pacote de dados existem.
 *
 * Espelhos que a integração mantém coerentes:
 * - [boards] confidence <-> [ClubCareerState.boardConfidence];
 * - qualidades de auxiliar/diretor de base/preparador em
 *   [ClubDevelopmentState] <-> membros de [staff];
 * - olheiros de [staff] <-> [ScoutingState.scouts];
 * - [managerMarket] userClubId <-> [CareerState.currentClubId] e passagem
 *   vigente de [managerHistory].
 */
data class ManagementState(
    /** Diretoria de cada clube, com objetivos-contrato da temporada. */
    val boards: Map<ClubId, BoardState> = emptyMap(),
    /** Comissão técnica completa de todos os clubes. */
    val staff: StaffState = StaffState(),
    /** Caixa de entrada do usuário; só mensagem com evento-fonte. */
    val inbox: InboxState = InboxState(),
    /** Histórico do treinador do usuário; null até a inicialização. */
    val managerHistory: ManagerCareerHistory? = null,
    /** Mercado de treinadores; null até a inicialização. */
    val managerMarket: ManagerMarketState? = null,
    /** Reputação dinâmica por clube; ausente = reputação da base. */
    val dynamicReputation: Map<ClubId, Int> = emptyMap(),
    /** Último dia em que a gestão diária foi processada. */
    val lastProcessedEpochDay: Long = -1L,
    /** Chaves de efeitos de gestão já aplicados (idempotência). */
    val processedEffectKeys: Set<String> = emptySet(),
) {
    init {
        boardsCache.check(boards, boards.size) {
            for ((key, value) in boards) {
                require(key == value.clubId) {
                    "ManagementState.boards chave ${key.value} != clubId ${value.clubId.value}"
                }
            }
        }
        reputationCache.check(dynamicReputation, dynamicReputation.size) {
            for ((clubId, reputation) in dynamicReputation) {
                require(reputation in 1..100) {
                    "ManagementState.dynamicReputation fora de 1..100: " +
                        "$reputation (clube ${clubId.value})"
                }
            }
        }
        processedKeysCache.check(processedEffectKeys, processedEffectKeys.size) {
            require(processedEffectKeys.all { it.isNotBlank() }) {
                "ManagementState.processedEffectKeys com chave vazia"
            }
        }
    }

    private companion object {
        val boardsCache = ValidationCache()
        val reputationCache = ValidationCache()
        val processedKeysCache = ValidationCache()
    }

    /** Verdadeiro quando a gestão já foi inicializada para o mundo. */
    val isInitialized: Boolean
        get() = boards.isNotEmpty() && managerHistory != null &&
            managerMarket != null
}
