package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId

/**
 * Relação entre um save existente e o pacote de dados instalado.
 *
 * Regra do documento-mestre (§6): pacote novo (janela, nova temporada,
 * editor) não quebra save existente. Save antigo continua válido com o
 * conteúdo gravado e NÃO é forçado ao pacote novo; pacote novo vale para
 * carreira nova. Passar um save para o pacote novo é migração explícita,
 * comando validado ([SaveContentCompatibility.migrateSaveContent]).
 */
sealed interface SaveContentAssessment {
    /** Save e pacote na mesma versão de conteúdo. */
    data class SameContentVersion(val contentVersion: Int) : SaveContentAssessment

    /**
     * Save mais antigo que o pacote: continua jogando com o conteúdo
     * gravado. Nada é migrado sem o comando explícito.
     */
    data class OlderSaveKeepsRecordedContent(
        val saveContentVersion: Int,
        val packageContentVersion: Int,
    ) : SaveContentAssessment

    /** Save criado com conteúdo mais novo que o pacote instalado: recusado. */
    data class SaveNewerThanPackage(
        val saveContentVersion: Int,
        val packageContentVersion: Int,
    ) : SaveContentAssessment
}

/** Erro tipado da migração explícita de conteúdo. Em erro, nada muda. */
sealed interface SaveContentMigrationError {
    /** Pacote de destino inválido; migração nem começa. */
    data class InvalidTargetPackage(val violations: List<DataPackageViolation>) :
        SaveContentMigrationError

    /** Migrar para conteúdo mais antigo não é migração, é retrocesso. */
    data class DowngradeNotAllowed(
        val saveContentVersion: Int,
        val packageContentVersion: Int,
    ) : SaveContentMigrationError

    /**
     * Jogadores referenciados pelo save que não existem no pacote novo nem
     * estão aposentados nele. IDs numéricos do núcleo (o save não conhece
     * o ID string de quem sumiu sem aposentadoria declarada).
     */
    data class MissingPlayers(val playerIds: List<PlayerId>) : SaveContentMigrationError

    /** Clubes referenciados pelo save que não existem no pacote novo. */
    data class MissingClubs(val clubIds: List<ClubId>) : SaveContentMigrationError

    /**
     * Jogador aposentado referenciado pelo save, sem destino declarado no
     * comando de migração. Aposentar sem destino não apaga ninguém de um
     * save em silêncio.
     */
    data class RetiredPlayerWithoutDestination(val retiredPlayerId: String) :
        SaveContentMigrationError

    /** Destino declarado não existe como jogador do pacote novo. */
    data class RetiredDestinationMissing(
        val retiredPlayerId: String,
        val destinationPlayerId: String,
    ) : SaveContentMigrationError

    /**
     * Destino já existe no save como outro jogador: fundir duas carreiras
     * numa identidade só não é decisão que a migração toma sozinha.
     */
    data class DestinationAlreadyInSave(
        val retiredPlayerId: String,
        val destinationPlayerId: String,
    ) : SaveContentMigrationError
}

sealed interface SaveContentMigrationResult {
    data class Success(
        /** Estado migrado (igual ao original se nenhum aposentado foi remapeado). */
        val state: CareerState,
        /** Versão de conteúdo que o save passa a declarar ao gravar. */
        val newContentVersion: Int,
        /** Remapeamento aplicado: ID numérico antigo -> ID numérico do destino. */
        val remappedPlayerIds: Map<PlayerId, PlayerId>,
    ) : SaveContentMigrationResult

    data class Failure(val error: SaveContentMigrationError) : SaveContentMigrationResult
}

/**
 * Compatibilidade save x pacote e migração explícita de conteúdo.
 *
 * IDs referenciados pelo save conferidos na migração: jogadores e clubes
 * do estado de carreira, clube atual do treinador, clube/empréstimo/
 * sell-on de cada jogador e o último XI de cada clube — as referências
 * vivas que precisam resolver contra a base do pacote novo. Jogador gerado
 * na carreira ([CareerState.generatedPlayers]) carrega a própria base no
 * save e não precisa existir no pacote. Histórico (ledger, mensagens,
 * negociações encerradas) não é referência viva e não bloqueia migração.
 */
object SaveContentCompatibility {
    fun assess(saveContentVersion: Int, dataPackage: DataPackage): SaveContentAssessment =
        when {
            saveContentVersion == dataPackage.contentVersion ->
                SaveContentAssessment.SameContentVersion(saveContentVersion)
            saveContentVersion < dataPackage.contentVersion ->
                SaveContentAssessment.OlderSaveKeepsRecordedContent(
                    saveContentVersion = saveContentVersion,
                    packageContentVersion = dataPackage.contentVersion,
                )
            else -> SaveContentAssessment.SaveNewerThanPackage(
                saveContentVersion = saveContentVersion,
                packageContentVersion = dataPackage.contentVersion,
            )
        }

    /** Carreira nova nasce no conteúdo do pacote instalado. */
    fun contentVersionForNewCareer(dataPackage: DataPackage): Int = dataPackage.contentVersion

    /**
     * Migra explicitamente [state] (gravado em [saveContentVersion]) para
     * [newPackage]. Só aceita se todo jogador/clube referenciado existir no
     * pacote novo, ou for jogador aposentado nele com destino declarado em
     * [retiredDestinations] (ID string aposentado -> ID string do jogador
     * que o substitui no pacote novo). Qualquer falha é erro tipado e o
     * estado original fica intacto — a função nunca muta a entrada.
     */
    fun migrateSaveContent(
        state: CareerState,
        saveContentVersion: Int,
        newPackage: DataPackage,
        retiredDestinations: Map<String, String> = emptyMap(),
    ): SaveContentMigrationResult {
        val violations = DataPackageValidator.validate(newPackage)
        if (violations.isNotEmpty()) {
            return SaveContentMigrationResult.Failure(
                SaveContentMigrationError.InvalidTargetPackage(violations),
            )
        }
        if (newPackage.contentVersion < saveContentVersion) {
            return SaveContentMigrationResult.Failure(
                SaveContentMigrationError.DowngradeNotAllowed(
                    saveContentVersion = saveContentVersion,
                    packageContentVersion = newPackage.contentVersion,
                ),
            )
        }

        val packagePlayerNumericIds = newPackage.players
            .map { DataIdMapping.playerId(it.id) }
            .toSet()
        val packageClubNumericIds = newPackage.clubs
            .map { DataIdMapping.clubId(it.id) }
            .toSet()
        val retiredByNumericId = newPackage.retiredPlayerIds
            .associateBy { DataIdMapping.playerId(it) }

        val referencedPlayers = referencedPlayerIds(state)
        val referencedClubs = referencedClubIds(state)

        val missingClubs = referencedClubs
            .filter { it !in packageClubNumericIds }
            .sortedBy { it.value }
        if (missingClubs.isNotEmpty()) {
            return SaveContentMigrationResult.Failure(
                SaveContentMigrationError.MissingClubs(missingClubs),
            )
        }

        val remap = LinkedHashMap<PlayerId, PlayerId>()
        val missingPlayers = mutableListOf<PlayerId>()
        for (playerId in referencedPlayers.sortedBy { it.value }) {
            if (playerId in packagePlayerNumericIds) continue
            if (playerId in state.generatedPlayers) continue
            val retiredId = retiredByNumericId[playerId]
            if (retiredId == null) {
                missingPlayers += playerId
                continue
            }
            val destinationId = retiredDestinations[retiredId]
                ?: return SaveContentMigrationResult.Failure(
                    SaveContentMigrationError.RetiredPlayerWithoutDestination(retiredId),
                )
            if (newPackage.playerById(destinationId) == null) {
                return SaveContentMigrationResult.Failure(
                    SaveContentMigrationError.RetiredDestinationMissing(
                        retiredPlayerId = retiredId,
                        destinationPlayerId = destinationId,
                    ),
                )
            }
            val destinationNumericId = DataIdMapping.playerId(destinationId)
            if (destinationNumericId in state.players && destinationNumericId != playerId) {
                return SaveContentMigrationResult.Failure(
                    SaveContentMigrationError.DestinationAlreadyInSave(
                        retiredPlayerId = retiredId,
                        destinationPlayerId = destinationId,
                    ),
                )
            }
            remap[playerId] = destinationNumericId
        }
        if (missingPlayers.isNotEmpty()) {
            return SaveContentMigrationResult.Failure(
                SaveContentMigrationError.MissingPlayers(missingPlayers),
            )
        }

        return SaveContentMigrationResult.Success(
            state = if (remap.isEmpty()) state else applyPlayerRemap(state, remap),
            newContentVersion = newPackage.contentVersion,
            remappedPlayerIds = remap,
        )
    }

    /** Jogadores vivos referenciados pelo estado (ver escopo no objeto). */
    fun referencedPlayerIds(state: CareerState): Set<PlayerId> {
        val ids = LinkedHashSet<PlayerId>()
        ids += state.players.keys
        for (club in state.clubs.values) {
            ids += club.lastStartingXi
        }
        return ids
    }

    /** Clubes vivos referenciados pelo estado (ver escopo no objeto). */
    fun referencedClubIds(state: CareerState): Set<ClubId> {
        val ids = LinkedHashSet<ClubId>()
        ids += state.clubs.keys
        state.currentClubId?.let { ids += it }
        for (player in state.players.values) {
            player.clubId?.let { ids += it }
            player.loan?.parentClubId?.let { ids += it }
            player.contract?.sellOnClubId?.let { ids += it }
        }
        return ids
    }

    /**
     * Aplica o remapeamento de aposentado nas referências vivas do estado:
     * mapa de jogadores (chave e ID interno) e último XI dos clubes.
     */
    private fun applyPlayerRemap(
        state: CareerState,
        remap: Map<PlayerId, PlayerId>,
    ): CareerState {
        val players = LinkedHashMap<PlayerId, PlayerCareerState>()
        for ((playerId, playerState) in state.players) {
            val newId = remap[playerId] ?: playerId
            players[newId] = if (newId == playerId) {
                playerState
            } else {
                playerState.copy(playerId = newId)
            }
        }
        val clubs = state.clubs.mapValues { (_, clubState) ->
            if (clubState.lastStartingXi.any { it in remap }) {
                clubState.copy(
                    lastStartingXi = clubState.lastStartingXi.map { remap[it] ?: it },
                )
            } else {
                clubState
            }
        }
        return state.copy(players = players, clubs = clubs)
    }
}
