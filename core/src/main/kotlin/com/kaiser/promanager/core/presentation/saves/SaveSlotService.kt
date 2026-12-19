package com.kaiser.promanager.core.presentation.saves

import com.kaiser.promanager.core.data.DataIdMapping
import com.kaiser.promanager.core.data.DataPackage
import com.kaiser.promanager.core.data.SaveContentAssessment
import com.kaiser.promanager.core.data.SaveContentCompatibility
import com.kaiser.promanager.core.data.Sha256
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.save.AtomicWriteStep
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import com.kaiser.promanager.core.save.SaveError
import com.kaiser.promanager.core.save.SaveVersions
import com.kaiser.promanager.core.season.SeasonWorldState

/**
 * Serviço de slots de save: listar, salvar, carregar, apagar, exportar e
 * importar, sobre a porta [SaveSlotStorage] e o pacote de dados instalado.
 *
 * Regras que este serviço garante (documento-mestre §3.1, §6 e §8):
 *
 * - **Nunca sobrescrever sem comando explícito.** Salvar ou importar para
 *   slot ocupado (inclusive ilegível) exige `confirmOverwrite` declarado
 *   no comando; apagar é comando próprio com confirmação própria.
 *   Operação recusada não muta nada: toda a validação acontece antes de
 *   qualquer escrita, e a escrita em si é o plano atômico
 *   (temporário + fsync + backup + rename + fsync do diretório) executado
 *   pela camada de dados — ver [SlotWritePlan].
 * - **Importação valida tudo antes de aceitar**, nesta ordem: envelope
 *   (cabeçalho identificável, versão do envelope, app, tamanho declarado e
 *   checksum próprio), compatibilidade do conteúdo declarado com o pacote
 *   instalado, decode completo do save pelo [SaveCodec] (checksum interno
 *   e invariantes inclusos), conferência das versões declaradas contra as
 *   decodificadas e presença do mundo. Arquivo corrompido, truncado ou de
 *   outro app é recusado com motivo legível em PT-BR e sem tocar em slot
 *   algum — inclusive sem pedir confirmação de sobrescrita antes de saber
 *   que o arquivo é válido.
 * - **Compatibilidade de conteúdo** é a de [SaveContentCompatibility]:
 *   save de conteúdo mais novo que o pacote instalado é recusado; save
 *   antigo continua válido com o conteúdo gravado e nunca é forçado ao
 *   pacote novo pela importação (migrar conteúdo é comando explícito e
 *   separado, fora desta frente). A avaliação acompanha os metadados para
 *   a UI mostrar a situação sem inventar nada.
 * - **Metadados derivados do save real**: clube do usuário, data do jogo,
 *   temporada, versões e treinador saem do estado decodificado. O nome do
 *   clube resolve pelo pacote instalado e, na falta dele, pela passagem
 *   vigente no histórico do treinador; sem nenhuma das duas fontes, fica
 *   ausente (`null`), nunca inventado.
 * - **Slot guarda mundo completo.** Save só de carreira (formato antigo
 *   migrado, mundo `null`) não ocupa slot nem é importado direto:
 *   reconstruir o mundo é decisão de quem carrega a carreira migrada.
 * - **Nunca crash por dado ruim**: arquivo inválido vira erro tipado com
 *   motivo em PT-BR; falha do armazenamento idem.
 */
class SaveSlotService(
    private val storage: SaveSlotStorage,
    private val dataPackage: DataPackage,
) {
    /** Nome do clube por ID do núcleo, a partir do pacote instalado. */
    private val clubNamesById: Map<ClubId, String> =
        dataPackage.clubs.associate { record ->
            DataIdMapping.clubId(record.id) to record.name
        }

    /** Os [SaveSlots.SLOT_COUNT] slots, em ordem, vazios inclusos. */
    fun listSlots(): List<SaveSlotState> = SaveSlots.all.map { slotState(it) }

    fun slotState(slot: SaveSlotId): SaveSlotState {
        val raw = try {
            storage.read(slot)
        } catch (e: SaveStorageException) {
            return SaveSlotState.Unreadable(
                slot = slot,
                error = SaveSlotError.StorageFailure(e.message ?: "leitura falhou"),
            )
        } ?: return SaveSlotState.Empty(slot)
        return when (val validated = validateInnerSave(raw, declaredVersions = null)) {
            is Validation.Ok -> SaveSlotState.Occupied(slot, validated.save.metadata)
            is Validation.Rejected -> SaveSlotState.Unreadable(
                slot = slot,
                error = slotContentError(slot, validated.error),
            )
        }
    }

    /** Carrega o mundo de um slot para começar/continuar a carreira. */
    fun load(slot: SaveSlotId): LoadSlotResult {
        val text = when (val read = readSlot(slot)) {
            is ReadOutcome.Failed -> return LoadSlotResult.Failure(read.error)
            is ReadOutcome.Text -> read.value
            ReadOutcome.Empty ->
                return LoadSlotResult.Failure(SaveSlotError.SlotEmpty(slot))
        }
        return when (val validated = validateInnerSave(text, declaredVersions = null)) {
            is Validation.Ok -> LoadSlotResult.Success(
                world = validated.save.world,
                metadata = validated.save.metadata,
            )
            is Validation.Rejected -> LoadSlotResult.Failure(
                slotContentError(slot, validated.error),
            )
        }
    }

    /**
     * Salva [SaveWorldToSlotCommand.world] no slot. O plano atômico vem do
     * codec ([SaveCodec.planAtomicWrite]); esta camada só acrescenta a
     * regra de confirmação, os metadados e a execução pela porta.
     */
    fun save(command: SaveWorldToSlotCommand): SaveToSlotResult {
        if (command.contentVersion < 1) {
            return SaveToSlotResult.Failure(
                SaveSlotError.InvalidContentVersion(command.contentVersion),
            )
        }
        val assessment = SaveContentCompatibility.assess(
            saveContentVersion = command.contentVersion,
            dataPackage = dataPackage,
        )
        if (assessment is SaveContentAssessment.SaveNewerThanPackage) {
            return SaveToSlotResult.Failure(
                SaveSlotError.IncompatibleContent(
                    saveContentVersion = assessment.saveContentVersion,
                    packageContentVersion = assessment.packageContentVersion,
                ),
            )
        }
        val existing = when (val read = readSlot(command.slot)) {
            is ReadOutcome.Failed -> return SaveToSlotResult.Failure(read.error)
            is ReadOutcome.Text -> read.value
            ReadOutcome.Empty -> null
        }
        if (existing != null && !command.confirmOverwrite) {
            return SaveToSlotResult.Failure(
                SaveSlotError.SlotOccupiedNeedsConfirmation(
                    slot = command.slot,
                    existingSummaryPtBr = existingSummary(existing),
                ),
            )
        }
        val atomicPlan = try {
            SaveCodec.planAtomicWrite(
                slotName = command.slot.storageKey,
                world = command.world,
                contentVersion = command.contentVersion,
            )
        } catch (e: IllegalArgumentException) {
            return SaveToSlotResult.Failure(
                SaveSlotError.InvalidWorld(e.message ?: "mundo inválido"),
            )
        }
        val plan = SlotWritePlan(
            slot = command.slot,
            tempFileName = atomicPlan.tempFileName,
            finalFileName = atomicPlan.finalFileName,
            backupFileName = atomicPlan.backupFileName,
            content = atomicPlan.content,
            contentChecksumSha256 = Sha256.hexDigestUtf8(atomicPlan.content),
            steps = atomicPlan.steps,
            replacedExisting = existing != null,
        )
        val metadata = when (
            val validated = validateInnerSave(plan.content, declaredVersions = null)
        ) {
            is Validation.Ok -> validated.save.metadata
            is Validation.Rejected -> return SaveToSlotResult.Failure(
                SaveSlotError.InvalidWorld(
                    "o save gerado não passou na própria validação: " +
                        validated.error.messagePtBr,
                ),
            )
        }
        executeWrite(plan)?.let { return SaveToSlotResult.Failure(it) }
        return SaveToSlotResult.Success(metadata = metadata, plan = plan)
    }

    /** Apaga um slot. Slot vazio e falta de confirmação são recusas. */
    fun delete(command: DeleteSlotCommand): DeleteSlotResult {
        val existing = when (val read = readSlot(command.slot)) {
            is ReadOutcome.Failed -> return DeleteSlotResult.Failure(read.error)
            is ReadOutcome.Text -> read.value
            ReadOutcome.Empty -> null
        } ?: return DeleteSlotResult.Failure(SaveSlotError.SlotEmpty(command.slot))
        if (!command.confirmDeletion) {
            return DeleteSlotResult.Failure(
                SaveSlotError.DeleteNeedsConfirmation(
                    slot = command.slot,
                    existingSummaryPtBr = existingSummary(existing),
                ),
            )
        }
        val plan = SlotDeletePlan(
            slot = command.slot,
            finalFileName = command.slot.finalFileName,
            backupFileName = command.slot.backupFileName,
            steps = SlotDeleteStep.values().toList(),
        )
        try {
            storage.executeDelete(plan)
        } catch (e: SaveStorageException) {
            return DeleteSlotResult.Failure(
                SaveSlotError.StorageFailure(e.message ?: "exclusão falhou"),
            )
        }
        return DeleteSlotResult.Success(slot = command.slot, plan = plan)
    }

    /**
     * Exporta o save de um slot no envelope de transporte, preservando o
     * texto interno byte a byte (versões originais inclusas).
     */
    fun exportSlot(slot: SaveSlotId): ExportSaveResult {
        val raw = when (val read = readSlot(slot)) {
            is ReadOutcome.Failed -> return ExportSaveResult.Failure(read.error)
            is ReadOutcome.Text -> read.value
            ReadOutcome.Empty ->
                return ExportSaveResult.Failure(SaveSlotError.SlotEmpty(slot))
        }
        val validated = when (val result = validateInnerSave(raw, null)) {
            is Validation.Ok -> result.save
            is Validation.Rejected -> return ExportSaveResult.Failure(
                slotContentError(slot, result.error),
            )
        }
        return ExportSaveResult.Success(
            envelopeText = SaveExportEnvelope.encode(raw, validated.metadata.versions),
            suggestedFileName = suggestedFileName(validated.metadata),
            metadata = validated.metadata,
        )
    }

    /** Exporta o mundo atual direto, sem passar por slot. */
    fun exportWorld(world: SeasonWorldState, contentVersion: Int): ExportSaveResult {
        if (contentVersion < 1) {
            return ExportSaveResult.Failure(
                SaveSlotError.InvalidContentVersion(contentVersion),
            )
        }
        val assessment = SaveContentCompatibility.assess(
            saveContentVersion = contentVersion,
            dataPackage = dataPackage,
        )
        if (assessment is SaveContentAssessment.SaveNewerThanPackage) {
            return ExportSaveResult.Failure(
                SaveSlotError.IncompatibleContent(
                    saveContentVersion = assessment.saveContentVersion,
                    packageContentVersion = assessment.packageContentVersion,
                ),
            )
        }
        val innerText = try {
            SaveCodec.encodeWorld(world, contentVersion = contentVersion)
        } catch (e: IllegalArgumentException) {
            return ExportSaveResult.Failure(
                SaveSlotError.InvalidWorld(e.message ?: "mundo inválido"),
            )
        }
        val validated = when (val result = validateInnerSave(innerText, null)) {
            is Validation.Ok -> result.save
            is Validation.Rejected -> return ExportSaveResult.Failure(
                SaveSlotError.InvalidWorld(
                    "o save gerado não passou na própria validação: " +
                        result.error.messagePtBr,
                ),
            )
        }
        return ExportSaveResult.Success(
            envelopeText = SaveExportEnvelope.encode(
                innerText,
                validated.metadata.versions,
            ),
            suggestedFileName = suggestedFileName(validated.metadata),
            metadata = validated.metadata,
        )
    }

    /**
     * Valida um arquivo de exportação e devolve os metadados para a tela de
     * confirmação, sem tocar em slot algum.
     */
    fun previewImport(envelopeText: String): ImportPreviewResult =
        when (val validated = validateEnvelope(envelopeText)) {
            is Validation.Ok -> ImportPreviewResult.Success(validated.save.metadata)
            is Validation.Rejected -> ImportPreviewResult.Failure(validated.error)
        }

    /**
     * Importa o envelope para o slot, gravando o save interno byte a byte
     * como exportado. Validação completa antes de qualquer escrita; slot
     * ocupado exige confirmação declarada.
     */
    fun importToSlot(command: ImportSaveToSlotCommand): ImportToSlotResult {
        val validated = when (val result = validateEnvelope(command.envelopeText)) {
            is Validation.Ok -> result.save
            is Validation.Rejected -> return ImportToSlotResult.Failure(result.error)
        }
        val existing = when (val read = readSlot(command.slot)) {
            is ReadOutcome.Failed -> return ImportToSlotResult.Failure(read.error)
            is ReadOutcome.Text -> read.value
            ReadOutcome.Empty -> null
        }
        if (existing != null && !command.confirmOverwrite) {
            return ImportToSlotResult.Failure(
                SaveSlotError.SlotOccupiedNeedsConfirmation(
                    slot = command.slot,
                    existingSummaryPtBr = existingSummary(existing),
                ),
            )
        }
        val plan = SlotWritePlan(
            slot = command.slot,
            tempFileName = command.slot.tempFileName,
            finalFileName = command.slot.finalFileName,
            backupFileName = command.slot.backupFileName,
            content = validated.innerSaveText,
            contentChecksumSha256 = Sha256.hexDigestUtf8(validated.innerSaveText),
            steps = AtomicWriteStep.values().toList(),
            replacedExisting = existing != null,
        )
        executeWrite(plan)?.let { return ImportToSlotResult.Failure(it) }
        return ImportToSlotResult.Success(metadata = validated.metadata, plan = plan)
    }

    // ------------------------------------------------------------ validação

    private data class ValidatedSave(
        val innerSaveText: String,
        val world: SeasonWorldState,
        val metadata: SaveMetadata,
    )

    private sealed interface Validation {
        data class Ok(val save: ValidatedSave) : Validation
        data class Rejected(val error: SaveSlotError) : Validation
    }

    /** Envelope inteiro + save interno, na ordem documentada na classe. */
    private fun validateEnvelope(envelopeText: String): Validation {
        val envelope = when (val result = SaveExportEnvelope.decode(envelopeText)) {
            is SaveExportEnvelope.DecodeResult.Success -> result
            is SaveExportEnvelope.DecodeResult.Failure -> return Validation.Rejected(
                SaveSlotError.EnvelopeRejected(result.error),
            )
        }
        // Compatibilidade do conteúdo declarado antes do decode: save de
        // conteúdo mais novo que o pacote é recusado pelo motivo certo,
        // não como erro genérico de versão do codec.
        val declaredAssessment = SaveContentCompatibility.assess(
            saveContentVersion = envelope.declaredVersions.contentVersion,
            dataPackage = dataPackage,
        )
        if (declaredAssessment is SaveContentAssessment.SaveNewerThanPackage) {
            return Validation.Rejected(
                SaveSlotError.IncompatibleContent(
                    saveContentVersion = declaredAssessment.saveContentVersion,
                    packageContentVersion = declaredAssessment.packageContentVersion,
                ),
            )
        }
        return validateInnerSave(
            innerSaveText = envelope.innerSaveText,
            declaredVersions = envelope.declaredVersions,
        )
    }

    /**
     * Decode completo do save interno + compatibilidade real + mundo
     * presente + versões declaradas conferindo, quando há envelope.
     */
    private fun validateInnerSave(
        innerSaveText: String,
        declaredVersions: SaveVersions?,
    ): Validation {
        val decoded = SaveCodec.decode(
            text = innerSaveText,
            maxSupportedContentVersion = dataPackage.contentVersion,
        )
        val success = when (decoded) {
            is SaveDecodeResult.Success -> decoded
            is SaveDecodeResult.Failure -> return Validation.Rejected(
                decodeError(decoded.error),
            )
        }
        if (declaredVersions != null && declaredVersions != success.versions) {
            return Validation.Rejected(
                SaveSlotError.EnvelopeRejected(
                    SaveExportError.DeclaredVersionsMismatch(
                        detail = "declarado schema=${declaredVersions.schemaVersion}, " +
                            "conteúdo=${declaredVersions.contentVersion}, " +
                            "engine=${declaredVersions.engineVersion}, " +
                            "rng=${declaredVersions.rngVersion}; save interno " +
                            "schema=${success.versions.schemaVersion}, " +
                            "conteúdo=${success.versions.contentVersion}, " +
                            "engine=${success.versions.engineVersion}, " +
                            "rng=${success.versions.rngVersion}",
                    ),
                ),
            )
        }
        val assessment = SaveContentCompatibility.assess(
            saveContentVersion = success.versions.contentVersion,
            dataPackage = dataPackage,
        )
        if (assessment is SaveContentAssessment.SaveNewerThanPackage) {
            return Validation.Rejected(
                SaveSlotError.IncompatibleContent(
                    saveContentVersion = assessment.saveContentVersion,
                    packageContentVersion = assessment.packageContentVersion,
                ),
            )
        }
        val world = success.world ?: return Validation.Rejected(
            SaveSlotError.SaveWithoutWorld(
                detail = "schema ${success.versions.schemaVersion}" +
                    (success.migratedFromSchemaVersion?.let {
                        ", migrado do schema $it"
                    } ?: ""),
            ),
        )
        return Validation.Ok(
            ValidatedSave(
                innerSaveText = innerSaveText,
                world = world,
                metadata = metadataOf(
                    world = world,
                    versions = success.versions,
                    migratedFromSchemaVersion = success.migratedFromSchemaVersion,
                    assessment = assessment,
                ),
            ),
        )
    }

    /**
     * Erro de decode traduzido: conteúdo mais novo que o pacote é
     * incompatibilidade nomeada; o resto é save interno recusado (quem lê
     * de um slot embrulha com o slot de origem em [slotContentError]).
     */
    private fun decodeError(error: SaveError): SaveSlotError =
        if (error is SaveError.UnsupportedVersion &&
            error.field == "contentVersion"
        ) {
            SaveSlotError.IncompatibleContent(
                saveContentVersion = error.found,
                packageContentVersion = dataPackage.contentVersion,
            )
        } else {
            SaveSlotError.EnvelopeRejected(
                SaveExportError.InnerSaveRejected(error),
            )
        }

    /**
     * Erro de conteúdo de slot: decode recusado vira [SaveSlotError
     * .CorruptedSlotContent] com o slot nomeado; incompatibilidade e save
     * sem mundo já têm motivo próprio e passam como estão.
     */
    private fun slotContentError(
        slot: SaveSlotId,
        error: SaveSlotError,
    ): SaveSlotError = when (error) {
        is SaveSlotError.EnvelopeRejected -> {
            val inner = error.error
            if (inner is SaveExportError.InnerSaveRejected) {
                SaveSlotError.CorruptedSlotContent(slot, inner.saveError)
            } else {
                error
            }
        }
        else -> error
    }

    private fun metadataOf(
        world: SeasonWorldState,
        versions: SaveVersions,
        migratedFromSchemaVersion: Int?,
        assessment: SaveContentAssessment,
    ): SaveMetadata {
        val career = world.career
        val userClubId = career.currentClubId
        val userClubName = userClubId?.let { clubId ->
            clubNamesById[clubId]
                ?: career.management.managerHistory?.tenures
                    ?.firstOrNull { it.isOngoing && it.clubId == clubId }
                    ?.clubName
        }
        return SaveMetadata(
            careerId = career.careerId,
            managerName = career.managerName,
            managerAvatar = career.managerAvatar,
            managerThemeId = career.managerThemeId,
            userClubId = userClubId,
            userClubName = userClubName,
            gameDate = world.currentDate,
            seasonYear = career.seasonYear,
            seasonLabel = seasonLabel(career.seasonYear),
            versions = versions,
            migratedFromSchemaVersion = migratedFromSchemaVersion,
            contentAssessment = assessment,
            playerCount = career.players.size,
            clubCount = career.clubs.size,
            competitionCount = world.competitions.size,
        )
    }

    /** 2027 -> `2026/27` (ano de término da temporada, convenção da carreira). */
    private fun seasonLabel(seasonYear: Int): String =
        "${seasonYear - 1}/${(seasonYear % 100).toString().padStart(2, '0')}"

    private fun suggestedFileName(metadata: SaveMetadata): String {
        val safeCareerId = metadata.careerId
            .map { char ->
                if (char.isLetterOrDigit() || char == '-' || char == '_') {
                    char
                } else {
                    '-'
                }
            }
            .joinToString("")
            .trim('-')
            .ifBlank { "carreira" }
        return "pro-manager-$safeCareerId-${metadata.gameDate}.pmexport"
    }

    /** Resumo do save existente para confirmação; `null` se ilegível. */
    private fun existingSummary(existingText: String): String? =
        when (val validated = validateInnerSave(existingText, null)) {
            is Validation.Ok -> validated.save.metadata.summaryPtBr()
            is Validation.Rejected -> null
        }

    // ------------------------------------------------------------ armazenamento

    private sealed interface ReadOutcome {
        data class Text(val value: String) : ReadOutcome
        object Empty : ReadOutcome
        data class Failed(val error: SaveSlotError) : ReadOutcome
    }

    private fun readSlot(slot: SaveSlotId): ReadOutcome = try {
        val raw = storage.read(slot)
        if (raw == null) ReadOutcome.Empty else ReadOutcome.Text(raw)
    } catch (e: SaveStorageException) {
        ReadOutcome.Failed(
            SaveSlotError.StorageFailure(e.message ?: "leitura falhou"),
        )
    }

    /** Executa o plano; devolve o erro tipado, ou `null` se escreveu. */
    private fun executeWrite(plan: SlotWritePlan): SaveSlotError? = try {
        storage.executeWrite(plan)
        null
    } catch (e: SaveStorageException) {
        SaveSlotError.StorageFailure(e.message ?: "escrita falhou")
    }
}
