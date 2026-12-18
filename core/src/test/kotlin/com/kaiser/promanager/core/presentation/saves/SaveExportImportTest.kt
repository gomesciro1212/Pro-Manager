package com.kaiser.promanager.core.presentation.saves

import com.kaiser.promanager.core.data.SaveContentAssessment
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import com.kaiser.promanager.core.save.SaveError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exportação/importação do save: envelope com cabeçalho identificável,
 * versão própria e checksum próprio além do interno do codec; importação
 * valida envelope, checksum, decode e compatibilidade de conteúdo antes
 * de aceitar, e arquivo recusado não toca em slot algum.
 */
class SaveExportImportTest {

    private fun exportSuccess(result: ExportSaveResult): ExportSaveResult.Success =
        when (result) {
            is ExportSaveResult.Success -> result
            is ExportSaveResult.Failure ->
                throw AssertionError("exportar deveria funcionar: ${result.error}")
        }

    private fun importSuccess(result: ImportToSlotResult): ImportToSlotResult.Success =
        when (result) {
            is ImportToSlotResult.Success -> result
            is ImportToSlotResult.Failure ->
                throw AssertionError("importar deveria funcionar: ${result.error}")
        }

    private fun importFailure(result: ImportToSlotResult): SaveSlotError =
        when (result) {
            is ImportToSlotResult.Success ->
                throw AssertionError("importar deveria falhar, mas gravou")
            is ImportToSlotResult.Failure -> result.error
        }

    private fun loadSuccess(result: LoadSlotResult): LoadSlotResult.Success =
        when (result) {
            is LoadSlotResult.Success -> result
            is LoadSlotResult.Failure ->
                throw AssertionError("carregar deveria funcionar: ${result.error}")
        }

    @Test
    fun `export import round trip preserva o mundo e o texto do save`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val world = SaveSlotTestFixture.world()
        val source = SaveSlotId(1)
        val target = SaveSlotId(2)
        val saved = service.save(SaveWorldToSlotCommand(source, world, 1))
        assertTrue(saved is SaveToSlotResult.Success)

        val exported = exportSuccess(service.exportSlot(source))
        assertTrue(exported.envelopeText.startsWith("PM-EXPORT\n"))
        assertTrue(exported.envelopeText.contains("\napp=pro-manager\n"))
        assertTrue(exported.envelopeText.contains("\nenvelopeVersion=1\n"))
        assertTrue(exported.suggestedFileName.endsWith(".pmexport"))
        assertTrue(exported.suggestedFileName.contains("2027-05-10"))

        val imported = importSuccess(
            service.importToSlot(
                ImportSaveToSlotCommand(target, exported.envelopeText),
            ),
        )
        assertEquals(exported.metadata, imported.metadata)
        assertTrue(!imported.plan.replacedExisting)
        // O save interno volta byte a byte; o mundo carregado é o original.
        assertEquals(storage.read(source), storage.read(target))
        assertEquals(world, loadSuccess(service.load(target)).world)
    }

    @Test
    fun `previa valida metadados sem tocar em slot algum`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val envelope = SaveSlotTestFixture.exportedEnvelope(service)

        val preview = service.previewImport(envelope)
        assertTrue(preview is ImportPreviewResult.Success)
        val metadata = (preview as ImportPreviewResult.Success).metadata
        assertEquals("Kaiser", metadata.managerName)
        assertEquals("Clube alpha", metadata.userClubName)
        assertEquals("2026/27", metadata.seasonLabel)
        assertTrue(service.listSlots().all { it is SaveSlotState.Empty })
    }

    @Test
    fun `payload corrompido quebra o checksum do envelope e nao toca no slot`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val target = SaveSlotId(1)
        // Slot alvo ocupado de propósito: mesmo com confirmação, arquivo
        // corrompido não pode encostar nele.
        val occupant = SaveSlotTestFixture.world(careerId = "ocupante")
        assertTrue(
            service.save(SaveWorldToSlotCommand(target, occupant, 1))
                is SaveToSlotResult.Success,
        )
        val rawBefore = storage.read(target)

        val envelope = SaveSlotTestFixture.exportedEnvelope(service)
        val corrupted = envelope.replace(
            "career.currentDayIndex=300",
            "career.currentDayIndex=301",
        )
        assertTrue(corrupted != envelope)
        val error = importFailure(
            service.importToSlot(
                ImportSaveToSlotCommand(
                    slot = target,
                    envelopeText = corrupted,
                    confirmOverwrite = true,
                ),
            ),
        )
        assertTrue(error is SaveSlotError.EnvelopeRejected)
        assertTrue(
            (error as SaveSlotError.EnvelopeRejected).error
                is SaveExportError.EnvelopeChecksumMismatch,
        )
        assertTrue(error.messagePtBr.contains("corrompido"))
        assertEquals(rawBefore, storage.read(target))
        assertNull(storage.readBackup(target))
        assertEquals(occupant, loadSuccess(service.load(target)).world)
    }

    @Test
    fun `arquivo truncado e com dados extras sao recusados pelo tamanho`() {
        val service = SaveSlotTestFixture.service()
        val envelope = SaveSlotTestFixture.exportedEnvelope(service)

        val truncated = envelope.dropLast(80)
        val truncatedError = importFailure(
            service.importToSlot(
                ImportSaveToSlotCommand(SaveSlotId(1), truncated),
            ),
        )
        assertTrue(truncatedError is SaveSlotError.EnvelopeRejected)
        val lengthError =
            (truncatedError as SaveSlotError.EnvelopeRejected).error
        assertTrue(lengthError is SaveExportError.PayloadLengthMismatch)
        assertTrue(
            (lengthError as SaveExportError.PayloadLengthMismatch)
                .actualBytes < lengthError.expectedBytes,
        )
        assertTrue(truncatedError.messagePtBr.contains("truncado"))

        val withExtra = envelope + "\nlixo-no-fim"
        val extraError = importFailure(
            service.importToSlot(
                ImportSaveToSlotCommand(SaveSlotId(1), withExtra),
            ),
        )
        assertTrue(
            (extraError as SaveSlotError.EnvelopeRejected).error
                is SaveExportError.PayloadLengthMismatch,
        )
        assertTrue(extraError.messagePtBr.contains("dados extras"))
        assertTrue(service.listSlots().all { it is SaveSlotState.Empty })
    }

    @Test
    fun `cabecalho errado vazio e de outro app sao recusados`() {
        val service = SaveSlotTestFixture.service()
        val envelope = SaveSlotTestFixture.exportedEnvelope(service)

        val wrongHeader = envelope.replaceFirst("PM-EXPORT", "OUTRO-FORMATO")
        val headerError = importFailure(
            service.importToSlot(
                ImportSaveToSlotCommand(SaveSlotId(1), wrongHeader),
            ),
        )
        assertTrue(
            (headerError as SaveSlotError.EnvelopeRejected).error
                is SaveExportError.NotAnExportFile,
        )
        assertTrue(headerError.messagePtBr.contains("não é uma exportação"))

        val emptyError = importFailure(
            service.importToSlot(ImportSaveToSlotCommand(SaveSlotId(1), "")),
        )
        assertTrue(
            (emptyError as SaveSlotError.EnvelopeRejected).error
                is SaveExportError.NotAnExportFile,
        )

        val otherApp = envelope.replace("app=pro-manager", "app=outro-jogo")
        val appError = importFailure(
            service.importToSlot(
                ImportSaveToSlotCommand(SaveSlotId(1), otherApp),
            ),
        )
        assertEquals(
            SaveExportError.WrongApp("outro-jogo"),
            (appError as SaveSlotError.EnvelopeRejected).error,
        )
        assertTrue(appError.messagePtBr.contains("outro app"))
        assertTrue(service.listSlots().all { it is SaveSlotState.Empty })
    }

    @Test
    fun `versao futura do envelope e recusada sem ler pela metade`() {
        val service = SaveSlotTestFixture.service()
        val envelope = SaveSlotTestFixture.exportedEnvelope(service)
        val future = envelope.replace("envelopeVersion=1", "envelopeVersion=99")
        val error = importFailure(
            service.importToSlot(ImportSaveToSlotCommand(SaveSlotId(1), future)),
        )
        assertEquals(
            SaveExportError.UnsupportedEnvelopeVersion(found = 99, supported = 1),
            (error as SaveSlotError.EnvelopeRejected).error,
        )
        assertTrue(error.messagePtBr.contains("Atualize o jogo"))
        assertTrue(service.listSlots().all { it is SaveSlotState.Empty })
    }

    @Test
    fun `conteudo mais novo que o pacote instalado e incompativel`() {
        // Exportado de uma instalação com pacote de conteúdo v2...
        val serviceV2 = SaveSlotTestFixture.service(
            dataPackage = SaveSlotTestFixture.dataPackage(contentVersion = 2),
        )
        val envelopeV2 = SaveSlotTestFixture.exportedEnvelope(
            service = serviceV2,
            contentVersion = 2,
        )
        // ...importado numa instalação ainda no pacote v1: recusado.
        val storage = InMemorySaveSlotStorage()
        val serviceV1 = SaveSlotTestFixture.service(storage)
        val error = importFailure(
            serviceV1.importToSlot(
                ImportSaveToSlotCommand(SaveSlotId(1), envelopeV2),
            ),
        )
        assertEquals(
            SaveSlotError.IncompatibleContent(
                saveContentVersion = 2,
                packageContentVersion = 1,
            ),
            error,
        )
        assertTrue(error.messagePtBr.contains("mais nova"))
        assertTrue(serviceV1.listSlots().all { it is SaveSlotState.Empty })
        assertNull(storage.read(SaveSlotId(1)))
    }

    @Test
    fun `conteudo antigo importa mantendo o gravado sem forcar pacote novo`() {
        val envelopeV1 = SaveSlotTestFixture.exportedEnvelope(contentVersion = 1)
        val serviceV2 = SaveSlotTestFixture.service(
            dataPackage = SaveSlotTestFixture.dataPackage(contentVersion = 2),
        )
        val imported = importSuccess(
            serviceV2.importToSlot(
                ImportSaveToSlotCommand(SaveSlotId(1), envelopeV1),
            ),
        )
        assertEquals(1, imported.metadata.versions.contentVersion)
        assertEquals(
            SaveContentAssessment.OlderSaveKeepsRecordedContent(
                saveContentVersion = 1,
                packageContentVersion = 2,
            ),
            imported.metadata.contentAssessment,
        )
        assertEquals(
            SaveSlotTestFixture.world(),
            loadSuccess(serviceV2.load(SaveSlotId(1))).world,
        )
    }

    @Test
    fun `importar para slot ocupado exige confirmacao declarada`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val slot = SaveSlotId(3)
        val occupant = SaveSlotTestFixture.world(careerId = "ocupante")
        assertTrue(
            service.save(SaveWorldToSlotCommand(slot, occupant, 1))
                is SaveToSlotResult.Success,
        )
        val rawBefore = storage.read(slot)
        val envelope = SaveSlotTestFixture.exportedEnvelope(
            service = service,
            world = SaveSlotTestFixture.world(careerId = "importada"),
        )

        val refused = importFailure(
            service.importToSlot(
                ImportSaveToSlotCommand(slot, envelope, confirmOverwrite = false),
            ),
        )
        assertTrue(refused is SaveSlotError.SlotOccupiedNeedsConfirmation)
        assertEquals(rawBefore, storage.read(slot))
        assertNull(storage.readBackup(slot))

        val imported = importSuccess(
            service.importToSlot(
                ImportSaveToSlotCommand(slot, envelope, confirmOverwrite = true),
            ),
        )
        assertTrue(imported.plan.replacedExisting)
        assertEquals("importada", imported.metadata.careerId)
        assertEquals(rawBefore, storage.readBackup(slot))
        assertEquals(
            "importada",
            loadSuccess(service.load(slot)).metadata.careerId,
        )
    }

    @Test
    fun `save so de carreira nao e importado direto`() {
        val service = SaveSlotTestFixture.service()
        val careerOnlyText = SaveCodec.encode(
            SaveSlotTestFixture.world().career,
            contentVersion = 1,
        )
        val decoded = SaveCodec.decode(careerOnlyText)
        assertTrue(decoded is SaveDecodeResult.Success)
        val versions =
            (decoded as SaveDecodeResult.Success)
                .versions
        val envelope = SaveExportEnvelope.encode(careerOnlyText, versions)

        val preview = service.previewImport(envelope)
        assertTrue(preview is ImportPreviewResult.Failure)
        assertTrue(
            (preview as ImportPreviewResult.Failure).error
                is SaveSlotError.SaveWithoutWorld,
        )
        val error = importFailure(
            service.importToSlot(ImportSaveToSlotCommand(SaveSlotId(1), envelope)),
        )
        assertTrue(error is SaveSlotError.SaveWithoutWorld)
        assertTrue(error.messagePtBr.contains("sem o mundo"))
        assertTrue(service.listSlots().all { it is SaveSlotState.Empty })
    }

    @Test
    fun `versoes declaradas divergentes do save interno sao recusadas`() {
        val service = SaveSlotTestFixture.service()
        val world = SaveSlotTestFixture.world()
        val innerText = SaveCodec.encodeWorld(world, contentVersion = 1)
        val decoded = SaveCodec.decode(innerText)
        assertTrue(decoded is SaveDecodeResult.Success)
        val realVersions =
            (decoded as SaveDecodeResult.Success)
                .versions
        // Envelope íntegro por fora (checksum recalculado), mas declarando
        // engine errada: a conferência contra o decode recusa.
        val lyingEnvelope = SaveExportEnvelope.encode(
            innerText,
            realVersions.copy(engineVersion = realVersions.engineVersion - 1),
        )
        val error = importFailure(
            service.importToSlot(
                ImportSaveToSlotCommand(SaveSlotId(1), lyingEnvelope),
            ),
        )
        assertTrue(
            (error as SaveSlotError.EnvelopeRejected).error
                is SaveExportError.DeclaredVersionsMismatch,
        )
        assertTrue(service.listSlots().all { it is SaveSlotState.Empty })
    }

    @Test
    fun `save interno corrompido com envelope recalculado e recusado pelo codec`() {
        val service = SaveSlotTestFixture.service()
        val world = SaveSlotTestFixture.world()
        val innerText = SaveCodec.encodeWorld(world, contentVersion = 1)
        val decoded = SaveCodec.decode(innerText)
        assertTrue(decoded is SaveDecodeResult.Success)
        val versions =
            (decoded as SaveDecodeResult.Success)
                .versions
        val tamperedInner = innerText.replace(
            "career.currentDayIndex=300",
            "career.currentDayIndex=301",
        )
        assertTrue(tamperedInner != innerText)
        val envelope = SaveExportEnvelope.encode(tamperedInner, versions)

        val error = importFailure(
            service.importToSlot(ImportSaveToSlotCommand(SaveSlotId(1), envelope)),
        )
        val innerError = (error as SaveSlotError.EnvelopeRejected).error
        assertTrue(innerError is SaveExportError.InnerSaveRejected)
        assertTrue(
            (innerError as SaveExportError.InnerSaveRejected).saveError
                is SaveError.CorruptedChecksum,
        )
        assertTrue(service.listSlots().all { it is SaveSlotState.Empty })
    }

    @Test
    fun `exportar slot corrompido e recusado com o slot nomeado`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        storage.putRaw(SaveSlotId(2), "PM-SAVE\nlixo")
        val result = service.exportSlot(SaveSlotId(2))
        assertTrue(result is ExportSaveResult.Failure)
        val error = (result as ExportSaveResult.Failure).error
        assertTrue(error is SaveSlotError.CorruptedSlotContent)
        assertTrue(error.messagePtBr.contains("Slot 2"))
    }

    @Test
    fun `envelope tolera bom crlf e newline final de editor`() {
        val service = SaveSlotTestFixture.service()
        val envelope = SaveSlotTestFixture.exportedEnvelope(service)
        val edited = "\uFEFF" + envelope.replace("\n", "\r\n") + "\r\n"
        val imported = importSuccess(
            service.importToSlot(ImportSaveToSlotCommand(SaveSlotId(1), edited)),
        )
        assertEquals("carreira-kaiser", imported.metadata.careerId)
        assertEquals(
            SaveSlotTestFixture.world(),
            loadSuccess(service.load(SaveSlotId(1))).world,
        )
    }
}
