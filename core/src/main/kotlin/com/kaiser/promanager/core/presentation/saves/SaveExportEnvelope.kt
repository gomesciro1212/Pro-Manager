package com.kaiser.promanager.core.presentation.saves

import com.kaiser.promanager.core.data.Sha256
import com.kaiser.promanager.core.save.SaveVersions

/**
 * Envelope de exportação de um save: o arquivo que sai do jogo (backup,
 * troca de aparelho, compartilhar) e volta pela importação.
 *
 * Formato (v1), texto UTF-8 com linhas `\n`:
 * ```
 * PM-EXPORT
 * envelopeVersion=1
 * app=pro-manager
 * exportKind=world-save
 * saveSchemaVersion=6
 * saveContentVersion=1
 * saveEngineVersion=5
 * saveRngVersion=1
 * payloadBytes=<tamanho do save interno em bytes UTF-8>
 * payloadChecksumSha256=<SHA-256 hex do cabeçalho + payload>
 * payload:
 * <save interno exatamente como o SaveCodec gravou, começando PM-SAVE>
 * ```
 *
 * Por que envelope em volta do save, em vez de exportar o save cru:
 * - cabeçalho identificável ([MAGIC] + [APP_ID]): arquivo de outro app, ou
 *   texto qualquer renomeado, é recusado com motivo legível antes de
 *   qualquer tentativa de leitura do save;
 * - versão própria do envelope, separada das versões do save: o formato de
 *   transporte pode evoluir sem mexer no schema do save, e envelope mais
 *   novo que o suportado é recusado sem ler pela metade;
 * - checksum próprio (SHA-256) além do checksum interno do codec,
 *   cobrindo cabeçalho e payload: adulterar as versões declaradas ou um
 *   byte do save quebra a conferência. É detecção de corrupção, não
 *   assinatura — quem tem o arquivo pode recalcular o checksum, e é por
 *   isso que a importação ainda decodifica o save inteiro e confere a
 *   compatibilidade de conteúdo antes de aceitar;
 * - tamanho declarado do payload: arquivo truncado no caminho (cópia ou
 *   download incompleto) é detectado como truncamento, não como save
 *   malformado genérico.
 *
 * A leitura é estrita e nunca lança por entrada ruim: campos do cabeçalho
 * em ordem fixa, sem campo desconhecido/duplicado/ausente, inteiros
 * legíveis e dentro da faixa. Um `\r\n` de editor Windows e um BOM inicial
 * são tolerados na leitura; a escrita é sempre `\n` sem BOM. Um único
 * `\n` final depois do payload também é tolerado (editor de texto); o
 * payload em si é devolvido byte a byte como foi exportado.
 */
object SaveExportEnvelope {
    const val MAGIC: String = "PM-EXPORT"
    const val APP_ID: String = "pro-manager"
    const val EXPORT_KIND_WORLD_SAVE: String = "world-save"
    const val CURRENT_ENVELOPE_VERSION: Int = 1

    /** Teto do payload: save de mundo real fica muito abaixo disto. */
    const val MAX_PAYLOAD_BYTES: Int = 64 * 1024 * 1024

    private const val PAYLOAD_MARKER: String = "payload:"

    /** Campos do cabeçalho, na ordem fixa em que são gravados e lidos. */
    private val HEADER_FIELDS: List<String> = listOf(
        "envelopeVersion",
        "app",
        "exportKind",
        "saveSchemaVersion",
        "saveContentVersion",
        "saveEngineVersion",
        "saveRngVersion",
        "payloadBytes",
        "payloadChecksumSha256",
    )

    sealed interface DecodeResult {
        data class Success(
            /** Save interno, byte a byte como exportado. */
            val innerSaveText: String,
            /** Versões declaradas no cabeçalho; conferir contra o decode. */
            val declaredVersions: SaveVersions,
            val envelopeVersion: Int,
        ) : DecodeResult

        data class Failure(val error: SaveExportError) : DecodeResult
    }

    /**
     * Monta o envelope em volta de [innerSaveText] (texto do codec).
     * [versions] são as versões reais desse save, declaradas no cabeçalho
     * para a importação conferir contra o decode — declarar errado aqui é
     * erro de programação e a importação recusa o arquivo.
     */
    fun encode(innerSaveText: String, versions: SaveVersions): String {
        require(innerSaveText.isNotBlank()) { "encode: save interno vazio" }
        val payloadBytes = innerSaveText.encodeToByteArray().size
        require(payloadBytes <= MAX_PAYLOAD_BYTES) {
            "encode: save interno grande demais: $payloadBytes bytes"
        }
        val headerWithoutChecksum = headerLines(
            versions = versions,
            payloadBytes = payloadBytes,
            checksumSha256 = null,
        )
        val checksum = checksumOf(headerWithoutChecksum, innerSaveText)
        val header = headerLines(
            versions = versions,
            payloadBytes = payloadBytes,
            checksumSha256 = checksum,
        )
        return (header + PAYLOAD_MARKER).joinToString("\n") + "\n" + innerSaveText
    }

    /** Valida o envelope inteiro; entrada ruim vira erro tipado. */
    fun decode(text: String): DecodeResult {
        val normalized = text
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .removeSuffix("\n")
        if (normalized.isBlank()) {
            return failure(SaveExportError.NotAnExportFile(foundFirstLine = null))
        }
        val lines = normalized.split("\n")
        if (lines.first() != MAGIC) {
            return failure(
                SaveExportError.NotAnExportFile(
                    foundFirstLine = lines.first().take(40),
                ),
            )
        }

        // Cabeçalho estrito: exatamente os campos esperados, nesta ordem.
        val headerLineCount = 1 + HEADER_FIELDS.size
        if (lines.size < headerLineCount + 1) {
            val present = lines.drop(1).map { it.substringBefore('=') }
            val missing = HEADER_FIELDS.firstOrNull { it !in present }
                ?: PAYLOAD_MARKER
            return failure(SaveExportError.MissingHeaderField(missing))
        }
        val header = LinkedHashMap<String, String>()
        for ((index, field) in HEADER_FIELDS.withIndex()) {
            val line = lines[1 + index]
            val eq = line.indexOf('=')
            if (eq <= 0) {
                return failure(
                    SaveExportError.MalformedHeader(
                        "linha sem '=' onde era esperado \"$field\": " +
                            "\"${line.take(40)}\"",
                    ),
                )
            }
            val key = line.substring(0, eq)
            if (key != field) {
                return failure(
                    if (key in HEADER_FIELDS) {
                        SaveExportError.MalformedHeader(
                            "campo \"$key\" fora de ordem; esperado \"$field\"",
                        )
                    } else {
                        SaveExportError.MalformedHeader(
                            "campo desconhecido no cabeçalho: \"$key\"",
                        )
                    },
                )
            }
            header[field] = line.substring(eq + 1)
        }
        if (lines[headerLineCount] != PAYLOAD_MARKER) {
            return failure(
                SaveExportError.MalformedHeader(
                    "esperado \"$PAYLOAD_MARKER\" depois do cabeçalho, " +
                        "encontrado \"${lines[headerLineCount].take(40)}\"",
                ),
            )
        }
        val innerSaveText = lines.drop(headerLineCount + 1).joinToString("\n")

        val envelopeVersion = headerInt(header, "envelopeVersion")
            ?: return failure(
                SaveExportError.MalformedHeader(
                    "envelopeVersion ilegível: \"${header["envelopeVersion"]}\"",
                ),
            )
        if (envelopeVersion != CURRENT_ENVELOPE_VERSION) {
            return failure(
                SaveExportError.UnsupportedEnvelopeVersion(
                    found = envelopeVersion,
                    supported = CURRENT_ENVELOPE_VERSION,
                ),
            )
        }
        val appId = header.getValue("app")
        if (appId != APP_ID) {
            return failure(SaveExportError.WrongApp(appId))
        }
        val exportKind = header.getValue("exportKind")
        if (exportKind != EXPORT_KIND_WORLD_SAVE) {
            return failure(SaveExportError.UnsupportedExportKind(exportKind))
        }

        val declaredVersions = SaveVersions(
            schemaVersion = headerInt(header, "saveSchemaVersion")
                ?: return malformedInt("saveSchemaVersion", header),
            contentVersion = headerInt(header, "saveContentVersion")
                ?: return malformedInt("saveContentVersion", header),
            engineVersion = headerInt(header, "saveEngineVersion")
                ?: return malformedInt("saveEngineVersion", header),
            rngVersion = headerInt(header, "saveRngVersion")
                ?: return malformedInt("saveRngVersion", header),
        )
        val payloadBytes = headerInt(header, "payloadBytes")
            ?: return malformedInt("payloadBytes", header)
        if (payloadBytes < 0) {
            return failure(
                SaveExportError.MalformedHeader(
                    "payloadBytes negativo: $payloadBytes",
                ),
            )
        }
        if (payloadBytes > MAX_PAYLOAD_BYTES) {
            return failure(
                SaveExportError.PayloadTooLarge(
                    actualBytes = payloadBytes,
                    maxBytes = MAX_PAYLOAD_BYTES,
                ),
            )
        }
        val actualBytes = innerSaveText.encodeToByteArray().size
        if (actualBytes > MAX_PAYLOAD_BYTES) {
            return failure(
                SaveExportError.PayloadTooLarge(
                    actualBytes = actualBytes,
                    maxBytes = MAX_PAYLOAD_BYTES,
                ),
            )
        }
        if (actualBytes != payloadBytes) {
            return failure(
                SaveExportError.PayloadLengthMismatch(
                    expectedBytes = payloadBytes,
                    actualBytes = actualBytes,
                ),
            )
        }

        val declaredChecksum = header.getValue("payloadChecksumSha256")
        val headerWithoutChecksum = headerLines(
            versions = declaredVersions,
            payloadBytes = payloadBytes,
            checksumSha256 = null,
        )
        val actualChecksum = checksumOf(headerWithoutChecksum, innerSaveText)
        if (actualChecksum != declaredChecksum) {
            return failure(
                SaveExportError.EnvelopeChecksumMismatch(
                    expected = declaredChecksum,
                    actual = actualChecksum,
                ),
            )
        }

        return DecodeResult.Success(
            innerSaveText = innerSaveText,
            declaredVersions = declaredVersions,
            envelopeVersion = envelopeVersion,
        )
    }

    private fun headerLines(
        versions: SaveVersions,
        payloadBytes: Int,
        checksumSha256: String?,
    ): List<String> {
        val lines = mutableListOf(
            MAGIC,
            "envelopeVersion=$CURRENT_ENVELOPE_VERSION",
            "app=$APP_ID",
            "exportKind=$EXPORT_KIND_WORLD_SAVE",
            "saveSchemaVersion=${versions.schemaVersion}",
            "saveContentVersion=${versions.contentVersion}",
            "saveEngineVersion=${versions.engineVersion}",
            "saveRngVersion=${versions.rngVersion}",
            "payloadBytes=$payloadBytes",
        )
        if (checksumSha256 != null) {
            lines += "payloadChecksumSha256=$checksumSha256"
        }
        return lines
    }

    /**
     * SHA-256 sobre o cabeçalho sem a linha do checksum, o marcador e o
     * payload: mexer em qualquer versão declarada quebra a conferência.
     */
    private fun checksumOf(
        headerWithoutChecksum: List<String>,
        innerSaveText: String,
    ): String = Sha256.hexDigestUtf8(
        (headerWithoutChecksum + PAYLOAD_MARKER).joinToString("\n") +
            "\n" + innerSaveText,
    )

    private fun headerInt(header: Map<String, String>, field: String): Int? =
        header[field]?.toIntOrNull()

    private fun malformedInt(
        field: String,
        header: Map<String, String>,
    ): DecodeResult = failure(
        SaveExportError.MalformedHeader(
            "$field ilegível: \"${header[field]}\"",
        ),
    )

    private fun failure(error: SaveExportError): DecodeResult =
        DecodeResult.Failure(error)
}
