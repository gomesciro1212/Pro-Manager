package com.kaiser.promanager.core.presentation.saves

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.VisualThemes
import com.kaiser.promanager.core.data.SaveContentAssessment
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.save.AtomicWriteStep
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.season.CompetitionSeasonState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Slots de save: listagem com vazio explícito, metadados derivados do
 * save real, sobrescrita só com confirmação declarada, exclusão como
 * comando próprio e slot ilegível nunca tratado como vazio. Codec e
 * armazenamento em memória são os reais desta frente; nada é executado
 * sem Java local, o CI é a primeira execução.
 */
class SaveSlotServiceTest {

    private fun saveSuccess(result: SaveToSlotResult): SaveToSlotResult.Success =
        when (result) {
            is SaveToSlotResult.Success -> result
            is SaveToSlotResult.Failure ->
                throw AssertionError("salvar deveria funcionar: ${result.error}")
        }

    private fun loadSuccess(result: LoadSlotResult): LoadSlotResult.Success =
        when (result) {
            is LoadSlotResult.Success -> result
            is LoadSlotResult.Failure ->
                throw AssertionError("carregar deveria funcionar: ${result.error}")
        }

    @Test
    fun `listagem traz os 8 slots com vazio explicito`() {
        val service = SaveSlotTestFixture.service()
        val slots = service.listSlots()
        assertEquals(SaveSlots.SLOT_COUNT, slots.size)
        assertEquals(8, slots.size)
        assertEquals((1..8).toList(), slots.map { it.slot.number })
        assertTrue(slots.all { it is SaveSlotState.Empty })
    }

    @Test
    fun `slot fora da faixa e recusado na construcao`() {
        try {
            SaveSlotId(0)
            fail("SaveSlotId(0) deveria ser recusado")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("1..8"))
        }
        try {
            SaveSlotId(9)
            fail("SaveSlotId(9) deveria ser recusado")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("1..8"))
        }
    }

    @Test
    fun `salvar em slot vazio deriva metadados coerentes do save real`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val world = SaveSlotTestFixture.world()

        val saved = saveSuccess(
            service.save(
                SaveWorldToSlotCommand(
                    slot = SaveSlotId(1),
                    world = world,
                    contentVersion = 1,
                ),
            ),
        )
        val metadata = saved.metadata
        assertEquals("carreira-kaiser", metadata.careerId)
        assertEquals("Kaiser", metadata.managerName)
        assertEquals(
            ManagerAvatarCatalog.defaultSelection.encode(),
            metadata.managerAvatar,
        )
        assertEquals(
            VisualThemes.default.id,
            metadata.managerThemeId,
        )
        assertEquals(SaveSlotTestFixture.alphaId, metadata.userClubId)
        // Nome resolvido pelo pacote instalado, não gravado no save.
        assertEquals("Clube alpha", metadata.userClubName)
        assertEquals(GameDate(2027, 5, 10), metadata.gameDate)
        assertEquals(2027, metadata.seasonYear)
        assertEquals("2026/27", metadata.seasonLabel)
        assertEquals(SaveCodec.CURRENT_SCHEMA_VERSION, metadata.versions.schemaVersion)
        assertEquals(1, metadata.versions.contentVersion)
        assertEquals(SaveCodec.CURRENT_ENGINE_VERSION, metadata.versions.engineVersion)
        assertNull(metadata.migratedFromSchemaVersion)
        assertEquals(
            SaveContentAssessment.SameContentVersion(1),
            metadata.contentAssessment,
        )
        assertEquals(2, metadata.playerCount)
        assertEquals(2, metadata.clubCount)
        assertEquals(1, metadata.competitionCount)
        assertTrue(!saved.plan.replacedExisting)

        val state = service.slotState(SaveSlotId(1))
        assertTrue(state is SaveSlotState.Occupied)
        assertEquals(metadata, (state as SaveSlotState.Occupied).metadata)

        // Round-trip pelo slot: o mundo carregado é o mundo salvo.
        assertEquals(world, loadSuccess(service.load(SaveSlotId(1))).world)
        assertNull(storage.readTemp(SaveSlotId(1)))
        assertNull(storage.readBackup(SaveSlotId(1)))
    }

    @Test
    fun `sobrescrever sem confirmacao e recusado e nao muta nada`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val slot = SaveSlotId(2)
        saveSuccess(
            service.save(
                SaveWorldToSlotCommand(slot, SaveSlotTestFixture.world(), 1),
            ),
        )
        val rawBefore = storage.read(slot)

        val refused = service.save(
            SaveWorldToSlotCommand(
                slot = slot,
                world = SaveSlotTestFixture.world(
                    careerId = "outra-carreira",
                    currentDate = GameDate(2027, 6, 1),
                ),
                contentVersion = 1,
                confirmOverwrite = false,
            ),
        )
        assertTrue(refused is SaveToSlotResult.Failure)
        val error = (refused as SaveToSlotResult.Failure).error
        assertTrue(error is SaveSlotError.SlotOccupiedNeedsConfirmation)
        assertTrue(error.messagePtBr.contains("Confirme para substituir"))
        assertTrue(
            (error as SaveSlotError.SlotOccupiedNeedsConfirmation)
                .existingSummaryPtBr!!.contains("Clube alpha"),
        )
        // Nada mutou: texto cru, backup e mundo carregado são os de antes.
        assertEquals(rawBefore, storage.read(slot))
        assertNull(storage.readBackup(slot))
        assertEquals(
            "carreira-kaiser",
            loadSuccess(service.load(slot)).metadata.careerId,
        )
    }

    @Test
    fun `sobrescrever com confirmacao aceita e guarda backup do anterior`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val slot = SaveSlotId(3)
        saveSuccess(
            service.save(
                SaveWorldToSlotCommand(slot, SaveSlotTestFixture.world(), 1),
            ),
        )
        val rawBefore = storage.read(slot)

        val replacement = SaveSlotTestFixture.world(
            careerId = "carreira-nova",
            currentClubId = SaveSlotTestFixture.betaId,
            currentDate = GameDate(2027, 8, 20),
            seasonYear = 2028,
        )
        val saved = saveSuccess(
            service.save(
                SaveWorldToSlotCommand(
                    slot = slot,
                    world = replacement,
                    contentVersion = 1,
                    confirmOverwrite = true,
                ),
            ),
        )
        assertTrue(saved.plan.replacedExisting)
        assertEquals("slot-3.pmsave.tmp", saved.plan.tempFileName)
        assertEquals("slot-3.pmsave", saved.plan.finalFileName)
        assertEquals("slot-3.pmsave.bak", saved.plan.backupFileName)
        assertEquals(
            listOf(
                AtomicWriteStep.WRITE_TEMP_FILE,
                AtomicWriteStep.FSYNC_TEMP_FILE,
                AtomicWriteStep.ROTATE_CURRENT_TO_BACKUP,
                AtomicWriteStep.RENAME_TEMP_TO_FINAL,
                AtomicWriteStep.FSYNC_DIRECTORY,
            ),
            saved.plan.steps,
        )
        assertEquals(64, saved.plan.contentChecksumSha256.length)
        // Backup é o save anterior inteiro; temporário não sobra.
        assertEquals(rawBefore, storage.readBackup(slot))
        assertNull(storage.readTemp(slot))
        val loaded = loadSuccess(service.load(slot))
        assertEquals(replacement, loaded.world)
        assertEquals("Clube beta", loaded.metadata.userClubName)
        assertEquals("2027/28", loaded.metadata.seasonLabel)
    }

    @Test
    fun `apagar exige confirmacao propria e slot vazio e recusado`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val slot = SaveSlotId(4)
        saveSuccess(
            service.save(
                SaveWorldToSlotCommand(slot, SaveSlotTestFixture.world(), 1),
            ),
        )
        val rawBefore = storage.read(slot)

        val refused = service.delete(DeleteSlotCommand(slot, confirmDeletion = false))
        assertTrue(refused is DeleteSlotResult.Failure)
        assertTrue(
            (refused as DeleteSlotResult.Failure).error
                is SaveSlotError.DeleteNeedsConfirmation,
        )
        assertEquals(rawBefore, storage.read(slot))

        val deleted = service.delete(DeleteSlotCommand(slot, confirmDeletion = true))
        assertTrue(deleted is DeleteSlotResult.Success)
        assertEquals(
            SlotDeleteStep.values().toList(),
            (deleted as DeleteSlotResult.Success).plan.steps,
        )
        assertTrue(service.slotState(slot) is SaveSlotState.Empty)
        assertNull(storage.read(slot))
        assertNull(storage.readBackup(slot))

        val again = service.delete(DeleteSlotCommand(slot, confirmDeletion = true))
        assertTrue(again is DeleteSlotResult.Failure)
        assertTrue(
            (again as DeleteSlotResult.Failure).error is SaveSlotError.SlotEmpty,
        )
    }

    @Test
    fun `slot corrompido e ilegivel nunca vazio e exige confirmacao`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val slot = SaveSlotId(5)
        storage.putRaw(slot, "isto nao e um save")

        val state = service.slotState(slot)
        assertTrue(state is SaveSlotState.Unreadable)
        val error = (state as SaveSlotState.Unreadable).error
        assertTrue(error is SaveSlotError.CorruptedSlotContent)
        assertTrue(error.messagePtBr.contains("não pôde ser lido"))

        val load = service.load(slot)
        assertTrue(load is LoadSlotResult.Failure)
        assertTrue(
            (load as LoadSlotResult.Failure).error
                is SaveSlotError.CorruptedSlotContent,
        )

        // Sobrescrever o ilegível sem confirmação: recusado, arquivo intacto.
        val refused = service.save(
            SaveWorldToSlotCommand(slot, SaveSlotTestFixture.world(), 1),
        )
        assertTrue(refused is SaveToSlotResult.Failure)
        assertEquals("isto nao e um save", storage.read(slot))

        // Com confirmação, substitui e o ilegível vira backup recuperável.
        saveSuccess(
            service.save(
                SaveWorldToSlotCommand(
                    slot = slot,
                    world = SaveSlotTestFixture.world(),
                    contentVersion = 1,
                    confirmOverwrite = true,
                ),
            ),
        )
        assertEquals("isto nao e um save", storage.readBackup(slot))
        assertTrue(service.slotState(slot) is SaveSlotState.Occupied)
    }

    @Test
    fun `metadado ausente aparece ausente e desempregado e explicito`() {
        val service = SaveSlotTestFixture.service()
        // Clube fora do pacote instalado e sem histórico: nome ausente.
        val unknownClubWorld = SaveSlotTestFixture.world(
            currentClubId = ClubId(999_999L),
        )
        val saved = saveSuccess(
            service.save(
                SaveWorldToSlotCommand(SaveSlotId(6), unknownClubWorld, 1),
            ),
        )
        assertEquals(ClubId(999_999L), saved.metadata.userClubId)
        assertNull(saved.metadata.userClubName)
        assertTrue(!saved.metadata.isUnemployed)
        assertTrue(
            saved.metadata.summaryPtBr()
                .contains("clube sem nome no pacote instalado"),
        )

        val unemployed = saveSuccess(
            service.save(
                SaveWorldToSlotCommand(
                    SaveSlotId(7),
                    SaveSlotTestFixture.world(currentClubId = null),
                    1,
                ),
            ),
        )
        assertNull(unemployed.metadata.userClubId)
        assertNull(unemployed.metadata.userClubName)
        assertTrue(unemployed.metadata.isUnemployed)
        assertTrue(unemployed.metadata.summaryPtBr().contains("sem clube"))
    }

    @Test
    fun `conteudo mais novo que o pacote e recusado e antigo mantem gravado`() {
        val storage = InMemorySaveSlotStorage()
        val serviceV1 = SaveSlotTestFixture.service(storage)
        val refused = serviceV1.save(
            SaveWorldToSlotCommand(
                slot = SaveSlotId(1),
                world = SaveSlotTestFixture.world(),
                contentVersion = 2,
            ),
        )
        assertTrue(refused is SaveToSlotResult.Failure)
        val error = (refused as SaveToSlotResult.Failure).error
        assertEquals(
            SaveSlotError.IncompatibleContent(
                saveContentVersion = 2,
                packageContentVersion = 1,
            ),
            error,
        )
        assertTrue(serviceV1.slotState(SaveSlotId(1)) is SaveSlotState.Empty)

        // Com pacote v2 instalado, gravar conteúdo v1 continua válido e a
        // avaliação diz que o save mantém o conteúdo gravado.
        val serviceV2 = SaveSlotTestFixture.service(
            storage = storage,
            dataPackage = SaveSlotTestFixture.dataPackage(contentVersion = 2),
        )
        val saved = saveSuccess(
            serviceV2.save(
                SaveWorldToSlotCommand(
                    slot = SaveSlotId(1),
                    world = SaveSlotTestFixture.world(),
                    contentVersion = 1,
                ),
            ),
        )
        assertEquals(1, saved.metadata.versions.contentVersion)
        assertEquals(
            SaveContentAssessment.OlderSaveKeepsRecordedContent(
                saveContentVersion = 1,
                packageContentVersion = 2,
            ),
            saved.metadata.contentAssessment,
        )
    }

    @Test
    fun `carregar e exportar slot vazio sao recusas tipadas`() {
        val service = SaveSlotTestFixture.service()
        val load = service.load(SaveSlotId(8))
        assertTrue(load is LoadSlotResult.Failure)
        assertTrue(
            (load as LoadSlotResult.Failure).error is SaveSlotError.SlotEmpty,
        )
        val export = service.exportSlot(SaveSlotId(8))
        assertTrue(export is ExportSaveResult.Failure)
        assertTrue(
            (export as ExportSaveResult.Failure).error is SaveSlotError.SlotEmpty,
        )
    }

    @Test
    fun `mundo invalido nao grava nada`() {
        val storage = InMemorySaveSlotStorage()
        val service = SaveSlotTestFixture.service(storage)
        val base = SaveSlotTestFixture.world()
        val invalid = base.copy(
            competitions = mapOf(
                CompetitionId(999L) to CompetitionSeasonState(
                    competitionId = CompetitionId(999L),
                    seasonYear = 2027,
                    clubIds = listOf(SaveSlotTestFixture.alphaId),
                ),
            ),
        )
        val result = service.save(
            SaveWorldToSlotCommand(SaveSlotId(1), invalid, 1),
        )
        assertTrue(result is SaveToSlotResult.Failure)
        assertTrue(
            (result as SaveToSlotResult.Failure).error
                is SaveSlotError.InvalidWorld,
        )
        assertTrue(service.slotState(SaveSlotId(1)) is SaveSlotState.Empty)
        assertNull(storage.read(SaveSlotId(1)))
    }

    @Test
    fun `falha de armazenamento vira erro tipado e preserva o anterior`() {
        val backing = InMemorySaveSlotStorage()
        val slot = SaveSlotId(1)
        saveSuccess(
            SaveSlotTestFixture.service(backing).save(
                SaveWorldToSlotCommand(slot, SaveSlotTestFixture.world(), 1),
            ),
        )
        val rawBefore = backing.read(slot)
        val failing = object : SaveSlotStorage {
            override fun read(slot: SaveSlotId): String? = backing.read(slot)
            override fun readBackup(slot: SaveSlotId): String? =
                backing.readBackup(slot)

            override fun executeWrite(plan: SlotWritePlan) {
                throw SaveStorageException("disco cheio simulado")
            }

            override fun executeDelete(plan: SlotDeletePlan) {
                throw SaveStorageException("disco cheio simulado")
            }
        }
        val service = SaveSlotTestFixture.service(failing)
        val result = service.save(
            SaveWorldToSlotCommand(
                slot = slot,
                world = SaveSlotTestFixture.world(careerId = "nova"),
                contentVersion = 1,
                confirmOverwrite = true,
            ),
        )
        assertTrue(result is SaveToSlotResult.Failure)
        val error = (result as SaveToSlotResult.Failure).error
        assertTrue(error is SaveSlotError.StorageFailure)
        assertTrue(error.messagePtBr.contains("continua válido"))
        assertEquals(rawBefore, backing.read(slot))
    }
}
