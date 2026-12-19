package com.kaiser.promanager.core.presentation.saves

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.data.SaveContentAssessment
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.save.AtomicWriteStep
import com.kaiser.promanager.core.save.SaveError
import com.kaiser.promanager.core.save.SaveVersions
import com.kaiser.promanager.core.season.SeasonWorldState

/**
 * Slots de save, metadados, comandos e erros da tela de saves.
 *
 * Desenho (documento-mestre §3.1, §6 e §8: criação de carreira e saves são
 * identidade a manter; saves entram também na lista de corrigir/refazer;
 * a entrega completa exige saves com exportar/importar):
 *
 * - Número fixo de slots ([SaveSlots.SLOT_COUNT] = 8). Slot vazio é estado
 *   explícito ([SaveSlotState.Empty]), nunca ausência silenciosa na lista.
 * - Metadado é sempre derivado do save real decodificado pelo
 *   [com.kaiser.promanager.core.save.SaveCodec]: clube do usuário, data do
 *   jogo, temporada, versões e treinador vêm do estado gravado. O que o
 *   save não contém (ex.: nome do clube quando o pacote instalado não tem
 *   o clube e não há passagem vigente no histórico) aparece como `null`
 *   (ausente), nunca inventado.
 * - Slot com arquivo ilegível é [SaveSlotState.Unreadable], nunca "vazio":
 *   tratar save corrompido como vazio permitiria sobrescrever sem
 *   confirmação justamente o arquivo que talvez ainda dê para recuperar.
 * - Nenhuma operação sobrescreve slot ocupado sem confirmação declarada no
 *   comando (`confirmOverwrite`); apagar é comando próprio com confirmação
 *   própria. Operação recusada não muta nada — a validação inteira acontece
 *   antes de qualquer escrita no armazenamento.
 *
 * Esta frente é núcleo Kotlin puro: nenhum I/O real aqui. O armazenamento
 * é a porta [SaveSlotStorage]; a camada de dados (Android) executa os
 * planos de escrita atômica sobre arquivos de verdade.
 */

/** Quantidade fixa de slots e a lista deles, em ordem de exibição. */
object SaveSlots {
    const val SLOT_COUNT: Int = 8

    val all: List<SaveSlotId> = (1..SLOT_COUNT).map { SaveSlotId(it) }
}

/**
 * Identidade de um slot, 1..[SaveSlots.SLOT_COUNT]. O nome de arquivo é
 * derivado daqui e é o mesmo que o plano atômico do codec usa
 * (`slot-1.pmsave`, `slot-1.pmsave.tmp`, `slot-1.pmsave.bak`).
 */
@JvmInline
value class SaveSlotId(val number: Int) {
    init {
        require(number in 1..SaveSlots.SLOT_COUNT) {
            "SaveSlotId fora de 1..${SaveSlots.SLOT_COUNT}: $number"
        }
    }

    /** Chave estável de armazenamento, ex.: `slot-1`. */
    val storageKey: String get() = "slot-$number"

    /** Rótulo curto para a UI, ex.: `Slot 1`. */
    val labelPtBr: String get() = "Slot $number"

    val finalFileName: String get() = "$storageKey.pmsave"
    val tempFileName: String get() = "$storageKey.pmsave.tmp"
    val backupFileName: String get() = "$storageKey.pmsave.bak"
}

/**
 * Metadados de um save, derivados do conteúdo real decodificado.
 *
 * [userClubId] `null` = treinador desempregado no save (estado válido, não
 * dado faltante). [userClubName] `null` com [userClubId] presente = o nome
 * não pôde ser resolvido (clube fora do pacote instalado e sem passagem
 * vigente no histórico): a UI mostra o clube como ausente, não inventa.
 */
data class SaveMetadata(
    val careerId: String,
    /** Nome do treinador gravado na carreira. */
    val managerName: String,
    /** Avatar codificado gravado na carreira; `null` em save migrado. */
    val managerAvatar: String?,
    /** Tema gravado na carreira; `null` em save migrado. */
    val managerThemeId: String?,
    val userClubId: ClubId?,
    val userClubName: String?,
    /** Data atual do mundo gravado. */
    val gameDate: GameDate,
    /** Ano em que a temporada da carreira termina (2027 = 2026/27). */
    val seasonYear: Int,
    /** Rótulo derivado de [seasonYear], ex.: `2026/27`. */
    val seasonLabel: String,
    /** Versões gravadas no cabeçalho do save (schema/conteúdo/engine/RNG). */
    val versions: SaveVersions,
    /** Schema de origem se o save foi migrado na leitura; `null` se atual. */
    val migratedFromSchemaVersion: Int?,
    /** Relação do conteúdo do save com o pacote de dados instalado. */
    val contentAssessment: SaveContentAssessment,
    val playerCount: Int,
    val clubCount: Int,
    val competitionCount: Int,
) {
    val isUnemployed: Boolean get() = userClubId == null

    /** Resumo de uma linha para confirmações, só com o que o save contém. */
    fun summaryPtBr(): String {
        val club = when {
            userClubId == null -> "sem clube"
            userClubName != null -> userClubName
            else -> "clube sem nome no pacote instalado"
        }
        return "$managerName · $club · $gameDate · temporada $seasonLabel"
    }
}

/** Estado de um slot na listagem: vazio, ocupado ou ilegível. */
sealed interface SaveSlotState {
    val slot: SaveSlotId

    data class Empty(override val slot: SaveSlotId) : SaveSlotState

    data class Occupied(
        override val slot: SaveSlotId,
        val metadata: SaveMetadata,
    ) : SaveSlotState

    /**
     * Há arquivo no slot, mas ele não decodifica (corrompido, de conteúdo
     * mais novo que o pacote, só de carreira sem mundo etc.). Ocupa o slot
     * para todos os efeitos: sobrescrever exige a mesma confirmação.
     */
    data class Unreadable(
        override val slot: SaveSlotId,
        val error: SaveSlotError,
    ) : SaveSlotState
}

/** Erro tipado de comando de slot, com motivo legível em PT-BR. */
sealed interface SaveSlotError {
    val messagePtBr: String

    /** Slot ocupado (ou ilegível) e o comando não declarou confirmação. */
    data class SlotOccupiedNeedsConfirmation(
        val slot: SaveSlotId,
        /** Resumo do save existente, ou `null` se ele está ilegível. */
        val existingSummaryPtBr: String?,
    ) : SaveSlotError {
        override val messagePtBr: String
            get() = if (existingSummaryPtBr != null) {
                "O ${slot.labelPtBr} já tem um save ($existingSummaryPtBr). " +
                    "Confirme para substituir; nada foi alterado."
            } else {
                "O ${slot.labelPtBr} tem um arquivo ilegível. " +
                    "Confirme para substituir; nada foi alterado."
            }
    }

    data class SlotEmpty(val slot: SaveSlotId) : SaveSlotError {
        override val messagePtBr: String
            get() = "O ${slot.labelPtBr} está vazio."
    }

    data class DeleteNeedsConfirmation(
        val slot: SaveSlotId,
        val existingSummaryPtBr: String?,
    ) : SaveSlotError {
        override val messagePtBr: String
            get() = if (existingSummaryPtBr != null) {
                "Confirme para apagar o save do ${slot.labelPtBr} " +
                    "($existingSummaryPtBr}); nada foi apagado."
            } else {
                "Confirme para apagar o arquivo ilegível do " +
                    "${slot.labelPtBr}; nada foi apagado."
            }
    }

    /** Arquivo do slot não decodifica; o erro do codec vem junto. */
    data class CorruptedSlotContent(
        val slot: SaveSlotId,
        val saveError: SaveError,
    ) : SaveSlotError {
        override val messagePtBr: String
            get() = "O save do ${slot.labelPtBr} não pôde ser lido: " +
                saveError.messagePtBr()
    }

    /**
     * Save só de carreira, sem o mundo (formato antigo migrado). Slot do
     * jogo guarda mundo completo; reconstruir o mundo a partir da carreira
     * é decisão de quem carrega, nunca invenção desta camada.
     */
    data class SaveWithoutWorld(val detail: String) : SaveSlotError {
        override val messagePtBr: String
            get() = "Este save é só da carreira, sem o mundo do jogo " +
                "($detail). Ele não pode ocupar um slot nem ser importado " +
                "direto; nada foi alterado."
    }

    /** Conteúdo do save mais novo que o pacote de dados instalado. */
    data class IncompatibleContent(
        val saveContentVersion: Int,
        val packageContentVersion: Int,
    ) : SaveSlotError {
        override val messagePtBr: String
            get() = "Este save usa a versão de conteúdo $saveContentVersion, " +
                "mais nova que a do pacote de dados instalado " +
                "($packageContentVersion). Atualize o jogo/pacote antes de " +
                "usar este save; nada foi alterado."
    }

    data class InvalidContentVersion(val contentVersion: Int) : SaveSlotError {
        override val messagePtBr: String
            get() = "Versão de conteúdo inválida: $contentVersion."
    }

    /** Mundo que o codec recusou serializar (ex.: competição desconhecida). */
    data class InvalidWorld(val detail: String) : SaveSlotError {
        override val messagePtBr: String
            get() = "O mundo atual não pôde ser salvo: $detail. " +
                "Nada foi alterado."
    }

    /** Arquivo de exportação recusado; o motivo detalhado vem junto. */
    data class EnvelopeRejected(val error: SaveExportError) : SaveSlotError {
        override val messagePtBr: String get() = error.messagePtBr
    }

    /** Falha da camada de armazenamento ao executar o plano. */
    data class StorageFailure(val detail: String) : SaveSlotError {
        override val messagePtBr: String
            get() = "Falha ao acessar o armazenamento de saves: $detail. " +
                "O save anterior, se existia, continua válido."
    }
}

/** Erro tipado do envelope de exportação, com motivo legível em PT-BR. */
sealed interface SaveExportError {
    val messagePtBr: String

    /** Nem é arquivo de exportação do Pro Manager (cabeçalho errado). */
    data class NotAnExportFile(val foundFirstLine: String?) : SaveExportError {
        override val messagePtBr: String
            get() = "Este arquivo não é uma exportação de save do " +
                "Pro Manager" +
                (foundFirstLine?.let { " (começa com \"$it\")" } ?: "") +
                ". Nada foi importado."
    }

    /** Envelope identificável, mas de outro app. */
    data class WrongApp(val appId: String) : SaveExportError {
        override val messagePtBr: String
            get() = "Este arquivo de exportação é de outro app " +
                "(\"$appId\"), não do Pro Manager. Nada foi importado."
    }

    data class UnsupportedEnvelopeVersion(
        val found: Int,
        val supported: Int,
    ) : SaveExportError {
        override val messagePtBr: String
            get() = "Este arquivo usa a versão $found do formato de " +
                "exportação, mais nova que a suportada ($supported). " +
                "Atualize o jogo antes de importar; nada foi importado."
    }

    data class UnsupportedExportKind(val kind: String) : SaveExportError {
        override val messagePtBr: String
            get() = "Tipo de exportação desconhecido: \"$kind\". " +
                "Nada foi importado."
    }

    data class MalformedHeader(val detail: String) : SaveExportError {
        override val messagePtBr: String
            get() = "Cabeçalho do arquivo de exportação inválido: " +
                "$detail. Nada foi importado."
    }

    data class MissingHeaderField(val field: String) : SaveExportError {
        override val messagePtBr: String
            get() = "Arquivo de exportação incompleto: falta o campo " +
                "\"${this.field}\" no cabeçalho. Nada foi importado."
    }

    /**
     * Tamanho do payload diferente do declarado: arquivo truncado no
     * caminho (download/cópia incompleta) ou com dados extras no fim.
     */
    data class PayloadLengthMismatch(
        val expectedBytes: Int,
        val actualBytes: Int,
    ) : SaveExportError {
        override val messagePtBr: String
            get() = if (actualBytes < expectedBytes) {
                "Arquivo de exportação truncado: esperados $expectedBytes " +
                    "bytes de save, encontrados $actualBytes. " +
                    "Nada foi importado."
            } else {
                "Arquivo de exportação com dados extras no fim: esperados " +
                    "$expectedBytes bytes de save, encontrados $actualBytes. " +
                    "Nada foi importado."
            }
    }

    data class PayloadTooLarge(val actualBytes: Int, val maxBytes: Int) :
        SaveExportError {
        override val messagePtBr: String
            get() = "Arquivo de exportação grande demais " +
                "($actualBytes bytes; limite $maxBytes). Nada foi importado."
    }

    /** Checksum do envelope não bate: arquivo corrompido ou adulterado. */
    data class EnvelopeChecksumMismatch(
        val expected: String,
        val actual: String,
    ) : SaveExportError {
        override val messagePtBr: String
            get() = "Arquivo de exportação corrompido: a conferência de " +
                "integridade não bate. Nada foi importado."
    }

    /** Envelope íntegro, mas o save dentro dele foi recusado pelo codec. */
    data class InnerSaveRejected(val saveError: SaveError) : SaveExportError {
        override val messagePtBr: String
            get() = "O save dentro do arquivo de exportação foi recusado: " +
                saveError.messagePtBr() + " Nada foi importado."
    }

    /** Versões declaradas no envelope divergem das do save interno. */
    data class DeclaredVersionsMismatch(val detail: String) : SaveExportError {
        override val messagePtBr: String
            get() = "O cabeçalho da exportação não corresponde ao save " +
                "interno ($detail). Nada foi importado."
    }
}

/** Motivo legível em PT-BR para cada erro do codec de save. */
fun SaveError.messagePtBr(): String = when (this) {
    SaveError.NotASave -> "o conteúdo não é um save do Pro Manager."
    is SaveError.CorruptedChecksum ->
        "a conferência de integridade do save não bate (arquivo corrompido)."
    is SaveError.UnsupportedVersion ->
        "versão $found de \"$field\" mais nova que a suportada ($supported)."
    is SaveError.Malformed -> "save malformado ($detail)."
    is SaveError.MissingField -> "save incompleto, falta o campo \"$field\"."
    is SaveError.OutOfBounds ->
        "valor fora da faixa válida em \"$field\": $value."
}

/**
 * Plano de escrita atômica de um slot, para a camada de dados executar.
 *
 * Contrato de execução (a ordem é [steps], os mesmos passos do plano do
 * codec): escrever [content] inteiro em [tempFileName] no MESMO diretório
 * do destino, fsync do temporário, rotacionar o [finalFileName] atual para
 * [backupFileName] (se existir), renomear o temporário para
 * [finalFileName] (rename no mesmo diretório é atômico: ou o save novo
 * existe inteiro, ou o antigo continua lá) e fsync do diretório. Nunca
 * truncar o arquivo final no lugar. Em falha no meio, o save anterior ou
 * o backup continua válido e o temporário é descartado. Na abertura, se o
 * final estiver ausente/ilegível e o backup decodificar, a camada de
 * dados oferece a restauração — nunca sobrescreve em silêncio.
 */
data class SlotWritePlan(
    val slot: SaveSlotId,
    val tempFileName: String,
    val finalFileName: String,
    val backupFileName: String,
    /** Texto do save no formato do codec, pronto para gravar em UTF-8. */
    val content: String,
    /** SHA-256 hex de [content] em UTF-8, para conferência pós-escrita. */
    val contentChecksumSha256: String,
    val steps: List<AtomicWriteStep>,
    /** Verdadeiro quando havia arquivo anterior (que vira backup). */
    val replacedExisting: Boolean,
)

/** Passos da exclusão de um slot, na ordem de execução da camada de dados. */
enum class SlotDeleteStep {
    /** Move o arquivo final para o backup (recuperável até o passo final). */
    RENAME_FINAL_TO_BACKUP,
    FSYNC_DIRECTORY,
    DELETE_BACKUP,
    FSYNC_DIRECTORY_AFTER_DELETE,
}

/**
 * Plano de exclusão de um slot: o arquivo final nunca é apagado direto;
 * ele vira backup, o diretório é sincronizado e só então o backup é
 * removido. Falha no meio deixa o save recuperável no backup.
 */
data class SlotDeletePlan(
    val slot: SaveSlotId,
    val finalFileName: String,
    val backupFileName: String,
    val steps: List<SlotDeleteStep>,
)

/** Comando de salvar o mundo num slot. Sobrescrever exige confirmação. */
data class SaveWorldToSlotCommand(
    val slot: SaveSlotId,
    val world: SeasonWorldState,
    /** Versão de conteúdo contra a qual esta carreira está gravando. */
    val contentVersion: Int,
    val confirmOverwrite: Boolean = false,
)

/** Comando de importar um envelope de exportação para um slot. */
data class ImportSaveToSlotCommand(
    val slot: SaveSlotId,
    val envelopeText: String,
    val confirmOverwrite: Boolean = false,
)

/** Comando de apagar um slot. Exclusão sempre exige confirmação. */
data class DeleteSlotCommand(
    val slot: SaveSlotId,
    val confirmDeletion: Boolean = false,
)

sealed interface SaveToSlotResult {
    data class Success(
        val metadata: SaveMetadata,
        val plan: SlotWritePlan,
    ) : SaveToSlotResult

    data class Failure(val error: SaveSlotError) : SaveToSlotResult
}

sealed interface ImportToSlotResult {
    data class Success(
        val metadata: SaveMetadata,
        val plan: SlotWritePlan,
    ) : ImportToSlotResult

    data class Failure(val error: SaveSlotError) : ImportToSlotResult
}

sealed interface DeleteSlotResult {
    data class Success(
        val slot: SaveSlotId,
        val plan: SlotDeletePlan,
    ) : DeleteSlotResult

    data class Failure(val error: SaveSlotError) : DeleteSlotResult
}

sealed interface ExportSaveResult {
    data class Success(
        /** Texto completo do envelope, pronto para gravar/compartilhar. */
        val envelopeText: String,
        /** Nome de arquivo sugerido, ex.: `pro-manager-slot-1-2027-05-10.pmexport`. */
        val suggestedFileName: String,
        val metadata: SaveMetadata,
    ) : ExportSaveResult

    data class Failure(val error: SaveSlotError) : ExportSaveResult
}

/**
 * Prévia de importação: metadados validados do arquivo, sem tocar em slot
 * algum. A importação de verdade revalida o texto inteiro — a prévia não
 * é um passe livre.
 */
sealed interface ImportPreviewResult {
    data class Success(val metadata: SaveMetadata) : ImportPreviewResult

    data class Failure(val error: SaveSlotError) : ImportPreviewResult
}

sealed interface LoadSlotResult {
    data class Success(
        val world: SeasonWorldState,
        val metadata: SaveMetadata,
    ) : LoadSlotResult

    data class Failure(val error: SaveSlotError) : LoadSlotResult
}
