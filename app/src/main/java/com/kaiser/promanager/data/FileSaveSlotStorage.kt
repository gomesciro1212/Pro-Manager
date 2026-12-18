package com.kaiser.promanager.data

import com.kaiser.promanager.core.presentation.saves.SaveSlotId
import com.kaiser.promanager.core.presentation.saves.SaveSlotStorage
import com.kaiser.promanager.core.presentation.saves.SaveStorageException
import com.kaiser.promanager.core.presentation.saves.SlotDeletePlan
import com.kaiser.promanager.core.presentation.saves.SlotDeleteStep
import com.kaiser.promanager.core.presentation.saves.SlotWritePlan
import com.kaiser.promanager.core.save.AtomicWriteStep
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Porta de armazenamento dos slots sobre arquivos no diretório privado do
 * app (`filesDir/saves`). Executa o plano atômico do núcleo passo a passo,
 * na ordem declarada: temporário + fsync + backup + rename + fsync do
 * diretório. Nunca trunca o arquivo final no lugar; em falha, o save
 * anterior ou o backup continua válido e o temporário é descartado.
 *
 * Sem permissão de storage: diretório privado não pede nenhuma.
 */
class FileSaveSlotStorage(
    private val directory: File,
) : SaveSlotStorage {

    init {
        if (!directory.exists()) directory.mkdirs()
    }

    override fun read(slot: SaveSlotId): String? = readFile(slot.finalFileName)

    override fun readBackup(slot: SaveSlotId): String? =
        readFile(slot.backupFileName)

    private fun readFile(name: String): String? {
        val file = File(directory, name)
        if (!file.exists()) return null
        return try {
            file.readText(Charsets.UTF_8)
        } catch (failure: IOException) {
            throw SaveStorageException(
                "não foi possível ler o save (${failure.message})",
                failure,
            )
        }
    }

    override fun executeWrite(plan: SlotWritePlan) {
        val temp = File(directory, plan.tempFileName)
        val final = File(directory, plan.finalFileName)
        val backup = File(directory, plan.backupFileName)
        try {
            for (step in plan.steps) {
                when (step) {
                    AtomicWriteStep.WRITE_TEMP_FILE -> {
                        FileOutputStream(temp).use { stream ->
                            stream.write(plan.content.toByteArray(Charsets.UTF_8))
                            stream.flush()
                        }
                    }
                    AtomicWriteStep.FSYNC_TEMP_FILE -> {
                        FileOutputStream(temp, true).use { stream ->
                            stream.fd.sync()
                        }
                    }
                    AtomicWriteStep.ROTATE_CURRENT_TO_BACKUP -> {
                        if (final.exists()) {
                            if (backup.exists()) backup.delete()
                            check(final.renameTo(backup)) {
                                "não foi possível rotacionar o save atual " +
                                    "para backup"
                            }
                        }
                    }
                    AtomicWriteStep.RENAME_TEMP_TO_FINAL -> {
                        check(temp.renameTo(final)) {
                            "não foi possível concluir a gravação do save"
                        }
                    }
                    AtomicWriteStep.FSYNC_DIRECTORY -> fsyncDirectory()
                }
            }
        } catch (failure: Exception) {
            // Temporário nunca sobra; final/backup anteriores ficam como
            // estavam para a recuperação decidir, sem sobrescrita silenciosa.
            if (temp.exists()) temp.delete()
            if (failure is SaveStorageException) throw failure
            throw SaveStorageException(
                "falha ao gravar o save: ${failure.message}",
                failure,
            )
        }
    }

    override fun executeDelete(plan: SlotDeletePlan) {
        val final = File(directory, plan.finalFileName)
        val backup = File(directory, plan.backupFileName)
        try {
            for (step in plan.steps) {
                when (step) {
                    SlotDeleteStep.RENAME_FINAL_TO_BACKUP -> {
                        if (final.exists()) {
                            if (backup.exists()) backup.delete()
                            check(final.renameTo(backup)) {
                                "não foi possível mover o save para backup"
                            }
                        }
                    }
                    SlotDeleteStep.FSYNC_DIRECTORY,
                    SlotDeleteStep.FSYNC_DIRECTORY_AFTER_DELETE,
                    -> fsyncDirectory()
                    SlotDeleteStep.DELETE_BACKUP -> {
                        if (backup.exists()) {
                            check(backup.delete()) {
                                "não foi possível apagar o backup do save"
                            }
                        }
                    }
                }
            }
        } catch (failure: Exception) {
            if (failure is SaveStorageException) throw failure
            throw SaveStorageException(
                "falha ao apagar o save: ${failure.message}",
                failure,
            )
        }
    }

    private fun fsyncDirectory() {
        // fsync de diretório via FileOutputStream não é portável em toda
        // JVM, mas no Android/Linux abrir o diretório e sincronizar o fd
        // é o caminho usual; falha aqui não invalida o rename já feito,
        // então é melhor esforço declarado, não erro do save.
        try {
            FileOutputStream(directory, true).use { it.fd.sync() }
        } catch (_: IOException) {
            // Melhor esforço: ver comentário acima.
        }
    }
}
