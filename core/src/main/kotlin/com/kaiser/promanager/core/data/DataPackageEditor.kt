package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.Position

/**
 * Editor simples do pacote como comandos validados.
 *
 * Cada comando aplicado com sucesso gera um pacote NOVO: `contentVersion+1`,
 * entrada de changelog e checksum recalculado, validado pelo mesmo
 * [DataPackageValidator] do carregamento. Edição que quebra calibração,
 * elenco ou referência é recusada com erro tipado e o pacote original fica
 * intacto (nada aqui muta a entrada). Save existente nunca é tocado pelo
 * editor: pacote editado é conteúdo novo, vale para carreira nova e para
 * migração explícita — a regra de [SaveContentCompatibility].
 *
 * Elenco e exceção: clube com exceção declarada continua coberto quando o
 * editor muda o tamanho do elenco dele (a exceção é atualizada para o novo
 * tamanho exato, e some quando o elenco volta à faixa 25..27). Clube sem
 * exceção não ganha uma em silêncio: edição que o tira da faixa é recusada.
 * Clube criado pelo editor nasce com exceção declarada de elenco vazio,
 * com motivo/fonte do comando, até montar elenco na faixa.
 */

/** Mudança de clube de um jogador; ausência no comando = não mexer. */
sealed interface PlayerClubChange {
    /** Vira agente livre. */
    object FreeAgent : PlayerClubChange

    data class ToClub(val clubId: String) : PlayerClubChange
}

sealed interface DataPackageEditCommand {
    /**
     * Edita jogador existente. Campo `null` = manter o valor atual;
     * [clubChange] distingue "não mexer" de "agente livre".
     */
    data class EditPlayer(
        val playerId: String,
        val clubChange: PlayerClubChange? = null,
        val primaryPosition: Position? = null,
        val secondaryPositions: List<Position>? = null,
        val overall: Int? = null,
        val potential: Int? = null,
        val marketValueEur: Long? = null,
        val weeklyWageEur: Long? = null,
        val contractUntilSeasonYear: Int? = null,
        val contractYearsRemaining: Int? = null,
    ) : DataPackageEditCommand

    /** Edita clube existente. Campo `null` = manter o valor atual. */
    data class EditClub(
        val clubId: String,
        val name: String? = null,
        val primaryColorArgb: String? = null,
        val secondaryColorArgb: String? = null,
        val transferBudgetEur: Long? = null,
        val initialCashEur: Long? = null,
        val operatingCostWeeklyEur: Long? = null,
        val reputation: Int? = null,
    ) : DataPackageEditCommand

    /** Cria jogador com ID único no pacote. */
    data class CreatePlayer(val player: PlayerRecord) : DataPackageEditCommand

    /**
     * Cria clube com ID único, entrando na liga indicada e na lista de
     * clubes dela. Nasce com exceção de elenco vazio declarada com
     * [squadExceptionReason]/[squadExceptionSource].
     */
    data class CreateClub(
        val club: ClubRecord,
        val squadExceptionReason: String = "clube criado no editor, elenco a montar",
        val squadExceptionSource: String = "editor do Pro Manager",
    ) : DataPackageEditCommand
}

/** Erro tipado do editor. Em erro, o pacote original fica intacto. */
sealed interface DataPackageEditError {
    data class PlayerNotFound(val playerId: String) : DataPackageEditError
    data class ClubNotFound(val clubId: String) : DataPackageEditError
    data class LeagueNotFound(val leagueId: String) : DataPackageEditError
    data class DuplicatePlayerId(val playerId: String) : DataPackageEditError
    data class DuplicateClubId(val clubId: String) : DataPackageEditError

    /** Comando sem nenhum campo para mudar não gera versão nova à toa. */
    object NoChanges : DataPackageEditError

    /** A edição quebraria o pacote; violações completas do validador. */
    data class ValidationFailed(val violations: List<DataPackageViolation>) :
        DataPackageEditError
}

sealed interface DataPackageEditResult {
    data class Success(
        val dataPackage: DataPackage,
        val changelogEntry: String,
    ) : DataPackageEditResult

    data class Failure(val error: DataPackageEditError) : DataPackageEditResult
}

object DataPackageEditor {
    /**
     * Aplica [command] sobre [dataPackage]. [changelogEntry] personaliza a
     * entrada gravada; sem ela, uma descrição determinística da edição é
     * gerada. O pacote de entrada nunca é mutado.
     */
    fun apply(
        dataPackage: DataPackage,
        command: DataPackageEditCommand,
        changelogEntry: String? = null,
    ): DataPackageEditResult {
        val candidate = when (command) {
            is DataPackageEditCommand.EditPlayer -> editPlayer(dataPackage, command)
            is DataPackageEditCommand.EditClub -> editClub(dataPackage, command)
            is DataPackageEditCommand.CreatePlayer -> createPlayer(dataPackage, command)
            is DataPackageEditCommand.CreateClub -> createClub(dataPackage, command)
        }
        val edited = when (candidate) {
            is CandidateResult.Failure -> return DataPackageEditResult.Failure(candidate.error)
            is CandidateResult.Success -> candidate
        }

        val entry = changelogEntry?.takeIf { it.isNotBlank() } ?: edited.defaultChangelogEntry
        val versioned = edited.dataPackage.copy(
            contentVersion = dataPackage.contentVersion + 1,
            changelog = dataPackage.changelog + entry,
        )
        val violations = DataPackageValidator.validate(versioned)
        if (violations.isNotEmpty()) {
            return DataPackageEditResult.Failure(
                DataPackageEditError.ValidationFailed(violations),
            )
        }
        return DataPackageEditResult.Success(
            dataPackage = DataPackageCodec.withRecomputedChecksum(versioned),
            changelogEntry = entry,
        )
    }

    private sealed interface CandidateResult {
        data class Success(
            val dataPackage: DataPackage,
            val defaultChangelogEntry: String,
        ) : CandidateResult

        data class Failure(val error: DataPackageEditError) : CandidateResult
    }

    private fun editPlayer(
        dataPackage: DataPackage,
        command: DataPackageEditCommand.EditPlayer,
    ): CandidateResult {
        val current = dataPackage.playerById(command.playerId)
            ?: return CandidateResult.Failure(
                DataPackageEditError.PlayerNotFound(command.playerId),
            )
        val hasChange = command.clubChange != null ||
            command.primaryPosition != null ||
            command.secondaryPositions != null ||
            command.overall != null ||
            command.potential != null ||
            command.marketValueEur != null ||
            command.weeklyWageEur != null ||
            command.contractUntilSeasonYear != null ||
            command.contractYearsRemaining != null
        if (!hasChange) return CandidateResult.Failure(DataPackageEditError.NoChanges)

        val newClubId = when (val change = command.clubChange) {
            null -> current.clubId
            PlayerClubChange.FreeAgent -> null
            is PlayerClubChange.ToClub -> {
                if (dataPackage.clubById(change.clubId) == null) {
                    return CandidateResult.Failure(
                        DataPackageEditError.ClubNotFound(change.clubId),
                    )
                }
                change.clubId
            }
        }
        val edited = current.copy(
            clubId = newClubId,
            primaryPosition = command.primaryPosition ?: current.primaryPosition,
            secondaryPositions = command.secondaryPositions ?: current.secondaryPositions,
            overall = command.overall ?: current.overall,
            potential = command.potential ?: current.potential,
            marketValueEur = command.marketValueEur ?: current.marketValueEur,
            weeklyWageEur = command.weeklyWageEur ?: current.weeklyWageEur,
            contractUntilSeasonYear = command.contractUntilSeasonYear
                ?: current.contractUntilSeasonYear,
            contractYearsRemaining = command.contractYearsRemaining
                ?: current.contractYearsRemaining,
        )
        val players = dataPackage.players.map { if (it.id == edited.id) edited else it }
        val withPlayers = dataPackage.copy(players = players)
        return CandidateResult.Success(
            dataPackage = maintainSquadExceptions(withPlayers),
            defaultChangelogEntry = "Editor: jogador ${edited.id} editado",
        )
    }

    private fun editClub(
        dataPackage: DataPackage,
        command: DataPackageEditCommand.EditClub,
    ): CandidateResult {
        val current = dataPackage.clubById(command.clubId)
            ?: return CandidateResult.Failure(DataPackageEditError.ClubNotFound(command.clubId))
        val hasChange = command.name != null ||
            command.primaryColorArgb != null ||
            command.secondaryColorArgb != null ||
            command.transferBudgetEur != null ||
            command.initialCashEur != null ||
            command.operatingCostWeeklyEur != null ||
            command.reputation != null
        if (!hasChange) return CandidateResult.Failure(DataPackageEditError.NoChanges)

        val edited = current.copy(
            name = command.name ?: current.name,
            primaryColorArgb = command.primaryColorArgb ?: current.primaryColorArgb,
            secondaryColorArgb = command.secondaryColorArgb ?: current.secondaryColorArgb,
            transferBudgetEur = command.transferBudgetEur ?: current.transferBudgetEur,
            initialCashEur = command.initialCashEur ?: current.initialCashEur,
            operatingCostWeeklyEur = command.operatingCostWeeklyEur
                ?: current.operatingCostWeeklyEur,
            reputation = command.reputation ?: current.reputation,
        )
        return CandidateResult.Success(
            dataPackage = dataPackage.copy(
                clubs = dataPackage.clubs.map { if (it.id == edited.id) edited else it },
            ),
            defaultChangelogEntry = "Editor: clube ${edited.id} editado",
        )
    }

    private fun createPlayer(
        dataPackage: DataPackage,
        command: DataPackageEditCommand.CreatePlayer,
    ): CandidateResult {
        if (dataPackage.playerById(command.player.id) != null) {
            return CandidateResult.Failure(
                DataPackageEditError.DuplicatePlayerId(command.player.id),
            )
        }
        val clubId = command.player.clubId
        if (clubId != null && dataPackage.clubById(clubId) == null) {
            return CandidateResult.Failure(DataPackageEditError.ClubNotFound(clubId))
        }
        val withPlayer = dataPackage.copy(players = dataPackage.players + command.player)
        return CandidateResult.Success(
            dataPackage = maintainSquadExceptions(withPlayer),
            defaultChangelogEntry = "Editor: jogador ${command.player.id} criado",
        )
    }

    private fun createClub(
        dataPackage: DataPackage,
        command: DataPackageEditCommand.CreateClub,
    ): CandidateResult {
        if (dataPackage.clubById(command.club.id) != null) {
            return CandidateResult.Failure(
                DataPackageEditError.DuplicateClubId(command.club.id),
            )
        }
        val league = dataPackage.leagueById(command.club.leagueId)
            ?: return CandidateResult.Failure(
                DataPackageEditError.LeagueNotFound(command.club.leagueId),
            )
        val leagues = dataPackage.leagues.map { current ->
            if (current.id == league.id) {
                current.copy(clubIds = current.clubIds + command.club.id)
            } else {
                current
            }
        }
        val exception = SquadExceptionRecord(
            clubId = command.club.id,
            size = 0,
            reason = command.squadExceptionReason,
            source = command.squadExceptionSource,
        )
        return CandidateResult.Success(
            dataPackage = dataPackage.copy(
                leagues = leagues,
                clubs = dataPackage.clubs + command.club,
                squadExceptions = dataPackage.squadExceptions + exception,
            ),
            defaultChangelogEntry = "Editor: clube ${command.club.id} criado",
        )
    }

    /**
     * Mantém exceção declarada coerente após mudança de elenco: tamanho
     * exato atualizado; exceção some quando o elenco volta a 25..27.
     * Clube sem exceção não ganha uma aqui — quem tira clube da faixa sem
     * exceção declarada é recusado pelo validador.
     */
    private fun maintainSquadExceptions(dataPackage: DataPackage): DataPackage {
        if (dataPackage.squadExceptions.isEmpty()) return dataPackage
        val squadSizes = dataPackage.squadSizes()
        val maintained = dataPackage.squadExceptions.mapNotNull { exception ->
            val size = squadSizes[exception.clubId] ?: return@mapNotNull exception
            val inRange = size in
                DataPackageCalibration.SQUAD_MIN_SIZE..DataPackageCalibration.SQUAD_MAX_SIZE
            if (inRange) null else exception.copy(size = size)
        }
        return dataPackage.copy(squadExceptions = maintained)
    }
}
