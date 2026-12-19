package com.kaiser.promanager.core.presentation.saves

import com.kaiser.promanager.core.save.AtomicWriteStep

/**
 * Porta de armazenamento dos slots de save.
 *
 * O núcleo não faz I/O: quem implementa esta porta é a camada de dados
 * (Android, arquivos no diretório do app). O contrato é o plano atômico:
 *
 * - [executeWrite] executa [SlotWritePlan.steps] na ordem, sobre os
 *   arquivos nomeados no plano, todos no mesmo diretório: escreve o
 *   conteúdo inteiro no temporário, fsync, rotaciona o final atual para
 *   backup (se existir), renomeia o temporário para final e fsync do
 *   diretório. Nunca truncar o final no lugar. Em qualquer falha, lança
 *   [SaveStorageException] deixando o save anterior ou o backup válido e
 *   descartando o temporário — nunca um final pela metade.
 * - [executeDelete] executa [SlotDeletePlan.steps]: final vira backup,
 *   fsync, backup é removido, fsync. Falha no meio deixa o save
 *   recuperável no backup.
 * - [read] devolve o texto do arquivo final, ou `null` se o slot está
 *   vazio. Arquivo presente mas ilegível volta como texto mesmo assim:
 *   quem decide que está corrompido é o codec, não o armazenamento.
 * - [readBackup] existe para a recuperação na abertura (final
 *   ausente/ilegível com backup válido vira oferta de restauração na UI,
 *   nunca sobrescrita silenciosa).
 */
interface SaveSlotStorage {
    fun read(slot: SaveSlotId): String?

    fun readBackup(slot: SaveSlotId): String?

    fun executeWrite(plan: SlotWritePlan)

    fun executeDelete(plan: SlotDeletePlan)
}

/** Falha da camada de armazenamento; o serviço traduz para erro tipado. */
class SaveStorageException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/**
 * Armazenamento em memória, para testes e pré-visualização.
 *
 * Executa os planos de verdade sobre mapas temporário/final/backup, na
 * ordem dos passos, para o comportamento observável (backup do anterior,
 * slot vazio após apagar, temporário nunca sobrando) ser o mesmo que a
 * camada de dados deve entregar com arquivos. Não persiste nada: fechar
 * o processo apaga os slots. Não é substituto do armazenamento real.
 */
class InMemorySaveSlotStorage : SaveSlotStorage {
    private val lock = Any()
    private val finalContents = mutableMapOf<SaveSlotId, String>()
    private val backupContents = mutableMapOf<SaveSlotId, String>()
    private val tempContents = mutableMapOf<SaveSlotId, String>()

    override fun read(slot: SaveSlotId): String? =
        synchronized(lock) { finalContents[slot] }

    override fun readBackup(slot: SaveSlotId): String? =
        synchronized(lock) { backupContents[slot] }

    override fun executeWrite(plan: SlotWritePlan) {
        synchronized(lock) {
            validateWritePlan(plan)
            for (step in plan.steps) {
                when (step) {
                    AtomicWriteStep.WRITE_TEMP_FILE ->
                        tempContents[plan.slot] = plan.content
                    AtomicWriteStep.FSYNC_TEMP_FILE ->
                        Unit // Em memória não há o que sincronizar.
                    AtomicWriteStep.ROTATE_CURRENT_TO_BACKUP -> {
                        val current = finalContents.remove(plan.slot)
                        if (current != null) {
                            backupContents[plan.slot] = current
                        }
                    }
                    AtomicWriteStep.RENAME_TEMP_TO_FINAL -> {
                        val temp = tempContents.remove(plan.slot)
                            ?: throw SaveStorageException(
                                "temporário ausente ao renomear o ${plan.slot.labelPtBr}",
                            )
                        finalContents[plan.slot] = temp
                    }
                    AtomicWriteStep.FSYNC_DIRECTORY ->
                        Unit
                }
            }
        }
    }

    override fun executeDelete(plan: SlotDeletePlan) {
        synchronized(lock) {
            if (plan.finalFileName != plan.slot.finalFileName ||
                plan.backupFileName != plan.slot.backupFileName
            ) {
                throw SaveStorageException(
                    "plano de exclusão com arquivos divergentes do ${plan.slot.labelPtBr}",
                )
            }
            for (step in plan.steps) {
                when (step) {
                    SlotDeleteStep.RENAME_FINAL_TO_BACKUP -> {
                        val current = finalContents.remove(plan.slot)
                        if (current != null) {
                            backupContents[plan.slot] = current
                        }
                    }
                    SlotDeleteStep.FSYNC_DIRECTORY -> Unit
                    SlotDeleteStep.DELETE_BACKUP -> backupContents.remove(plan.slot)
                    SlotDeleteStep.FSYNC_DIRECTORY_AFTER_DELETE -> Unit
                }
            }
            tempContents.remove(plan.slot)
        }
    }

    /**
     * Coloca texto cru direto no slot, sem passar por comando. Serve para
     * simular arquivo já existente no disco (inclusive corrompido) em
     * testes e pré-visualização; o jogo de verdade nunca escreve assim.
     */
    fun putRaw(slot: SaveSlotId, content: String?) {
        synchronized(lock) {
            if (content == null) {
                finalContents.remove(slot)
            } else {
                finalContents[slot] = content
            }
        }
    }

    /** Temporário pendente do slot; deve ser sempre `null` fora da escrita. */
    fun readTemp(slot: SaveSlotId): String? =
        synchronized(lock) { tempContents[slot] }

    private fun validateWritePlan(plan: SlotWritePlan) {
        if (plan.tempFileName != plan.slot.tempFileName ||
            plan.finalFileName != plan.slot.finalFileName ||
            plan.backupFileName != plan.slot.backupFileName
        ) {
            throw SaveStorageException(
                "plano de escrita com arquivos divergentes do ${plan.slot.labelPtBr}",
            )
        }
        val expectedSteps =
            AtomicWriteStep.values().toList()
        if (plan.steps != expectedSteps) {
            throw SaveStorageException(
                "plano de escrita fora da ordem atômica: ${plan.steps}",
            )
        }
    }
}
