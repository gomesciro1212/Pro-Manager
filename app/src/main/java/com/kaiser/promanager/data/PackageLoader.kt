package com.kaiser.promanager.data

import android.content.Context
import com.kaiser.promanager.core.data.DataPackageCodec
import com.kaiser.promanager.core.data.DataPackageDecodeResult
import com.kaiser.promanager.core.data.DataPackageLoadResult
import com.kaiser.promanager.core.data.DataPackageLoader
import com.kaiser.promanager.core.data.LoadedDataPackage
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream

/**
 * Carga do pacote de dados.
 *
 * Fonte primária: o asset `dados/pacote-v1.json` do APK. Na integração,
 * copiar `~/workspace/pro-manager-remaster/dados/pacote-v1.json` (6,0 MB)
 * para `app/src/main/assets/dados/pacote-v1.json` — o JSON não mora no
 * staging. Sem o asset, a abertura mostra erro honesto e nenhum dado de
 * exemplo entra no lugar.
 *
 * Pacote editado no editor do jogo (`filesDir/dados/pacote-editado.json`,
 * versionado e validado pelo núcleo) tem preferência na abertura. Se o
 * arquivo editado estiver inválido, cai para o asset com aviso visível —
 * nunca trava o usuário fora do jogo nem toca em save algum.
 */
object PackageLoader {

    const val ASSET_PATH: String = "dados/pacote-v1.json.gz"
    const val ASSET_FALLBACK_PATH: String = "dados/pacote-v1.json"
    const val EDITED_RELATIVE_PATH: String = "dados/pacote-editado.json"

    sealed interface Result {
        data class Success(
            val loaded: LoadedDataPackage,
            val editedPackage: Boolean = false,
            val warningPt: String? = null,
        ) : Result

        data class Failure(val messagePt: String) : Result
    }

    fun load(context: Context): Result {
        val editedFile = File(context.filesDir, EDITED_RELATIVE_PATH)
        var warning: String? = null
        if (editedFile.isFile) {
            when (val edited = decodeAndLoad(editedFile.readText(Charsets.UTF_8))) {
                is Result.Success -> return edited.copy(editedPackage = true)
                is Result.Failure -> warning =
                    "O pacote editado estava inválido e foi ignorado; " +
                        "vale o pacote original instalado. Seus saves " +
                        "não foram alterados."
            }
        }
        // Asset gzip descomprimido em fluxo: o APK não carrega os
        // 6,2 MB crus e a leitura não materializa o arquivo comprimido
        // inteiro além do texto final que o codec consome.
        val text = try {
            GZIPInputStream(context.assets.open(ASSET_PATH))
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        } catch (failure: IOException) {
            try {
                context.assets.open(ASSET_FALLBACK_PATH)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            } catch (fallbackFailure: IOException) {
                return Result.Failure(
                    "O pacote de dados ($ASSET_PATH) não está instalado " +
                        "neste build. Sem ele não há carreira para abrir " +
                        "nem criar — nenhum dado de exemplo foi carregado " +
                        "no lugar.",
                )
            }
        }
        return when (val result = decodeAndLoad(text)) {
            is Result.Success -> result.copy(warningPt = warning)
            is Result.Failure -> result
        }
    }

    private fun decodeAndLoad(text: String): Result {
        val decoded = when (val result = DataPackageCodec.decode(text)) {
            is DataPackageDecodeResult.Success -> result.dataPackage
            is DataPackageDecodeResult.Failure -> return Result.Failure(
                "O pacote de dados está inválido " +
                    "(${result.errors.size} problema(s) de leitura). " +
                    "Seus saves não foram alterados.",
            )
        }
        return when (val result = DataPackageLoader.load(decoded)) {
            is DataPackageLoadResult.Success -> Result.Success(result.loaded)
            is DataPackageLoadResult.Failure -> Result.Failure(
                "O pacote de dados não passou na validação " +
                    "(${result.violations.size} violação(ões)). " +
                    "Seus saves não foram alterados.",
            )
        }
    }
}
