package com.kaiser.promanager.core.presentation.assets

import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.presentation.theme.ArgbColor

/**
 * Resolução de escudo/miniface por ID exato, com fallback premium gerado.
 *
 * Regras da entrega (documento mestre, assets): a fonte única do asset real
 * é o Pro Manager atual, transportado e auditado pelo gate
 * (`assets-pipeline/`); resolução é por ID exato do pacote, sem alias e sem
 * registro manual — alias foi a causa de rosto errado no jogo atual. Quem
 * não tem asset real no manifesto final usa fallback procedural premium:
 * iniciais do clube nas cores reais para escudo; silhueta e iniciais com a
 * cor do clube para jogador. Nunca rosto de outro jogador, nunca imagem de
 * corpo inteiro (o gate quarentena enquadramento que não seja só
 * rosto/cabeça e ombros antes de o asset entrar no manifesto).
 *
 * O fallback é apresentação derivada dos dados: nenhum arquivo é inventado
 * e nada dele entra no save. A referência ([AssetReference]) é estável —
 * mesmo tipo, mesmo ID, mesmo caminho canônico — com ou sem asset real;
 * quando o transporte auditado entregar o arquivo, ele assume a mesma
 * referência sem mudar ID nem save.
 */

enum class AssetKind(val folder: String) {
    CREST("escudos"),
    MINIFACE("minifaces"),
}

/** Direito do asset transportado; fallback gerado não carrega direito de terceiro. */
enum class AssetRightsTier {
    /** Foto/escudo de terceiro: só no build pessoal do Kaiser. */
    PERSONAL_ONLY,

    /** Fallback procedural derivado dos dados do jogo. */
    GENERATED,
}

/**
 * Referência estável a um asset: tipo + ID exato do pacote.
 *
 * Jogador gerado na carreira e clube sem ID de pacote usam ID sintético
 * `core:<id numérico>`, que nunca casa com o manifesto transportado (o
 * manifesto só aceita ID de pacote) e portanto sempre resolve para
 * fallback — jovem da fornada não ganha o rosto de ninguém.
 */
data class AssetReference(
    val kind: AssetKind,
    val assetId: String,
) {
    init {
        require(assetId.isNotBlank()) { "AssetReference.assetId vazio (kind=$kind)" }
        require('/' !in assetId && '\\' !in assetId && ".." !in assetId) {
            "AssetReference.assetId não pode ser caminho: '$assetId'"
        }
    }

    /** Destino canônico do transporte: `assets/<tipo>/<id>.png`. */
    val canonicalPath: String get() = "assets/${kind.folder}/$assetId.png"

    /** Verdadeiro para ID sintético de entidade sem ID de pacote. */
    val isSynthetic: Boolean get() = assetId.startsWith(SYNTHETIC_PREFIX)

    companion object {
        const val SYNTHETIC_PREFIX: String = "core:"

        fun crest(packageClubId: String): AssetReference =
            AssetReference(AssetKind.CREST, packageClubId)

        fun miniface(packagePlayerId: String): AssetReference =
            AssetReference(AssetKind.MINIFACE, packagePlayerId)
    }
}

/**
 * Manifesto final do transporte auditado: só os IDs exatos que passaram
 * pelo gate (arquivo presente, hash conferindo, enquadramento de rosto
 * aceito). É dado de apresentação, fora do save; trocar o manifesto troca
 * fallback por asset real sem tocar em carreira nenhuma.
 */
data class TransportedAssetManifest(
    val crestIds: Set<String> = emptySet(),
    val minifaceIds: Set<String> = emptySet(),
) {
    init {
        for (id in crestIds + minifaceIds) {
            require(PACKAGE_ID_PATTERN.matches(id)) {
                "ID fora do padrão do pacote no manifesto de assets: '$id'"
            }
        }
    }

    val transportedCount: Int get() = crestIds.size + minifaceIds.size

    /** Casa só o ID exato do tipo certo; ID parecido é ausência, não alias. */
    fun contains(reference: AssetReference): Boolean = when (reference.kind) {
        AssetKind.CREST -> reference.assetId in crestIds
        AssetKind.MINIFACE -> reference.assetId in minifaceIds
    }

    /** Novo manifesto com um asset a mais, como após um transporte auditado. */
    fun withTransported(reference: AssetReference): TransportedAssetManifest {
        require(!reference.isSynthetic) {
            "ID sintético nunca entra no manifesto transportado: '${reference.assetId}'"
        }
        return when (reference.kind) {
            AssetKind.CREST -> copy(crestIds = crestIds + reference.assetId)
            AssetKind.MINIFACE -> copy(minifaceIds = minifaceIds + reference.assetId)
        }
    }

    companion object {
        /** Antes do transporte: tudo resolve para fallback, declarado. */
        val EMPTY: TransportedAssetManifest = TransportedAssetManifest()

        private val PACKAGE_ID_PATTERN: Regex = Regex("[A-Za-z0-9._-]+")
    }
}

/** Desenho do escudo gerado; variante determinística a partir do ID. */
enum class CrestFallbackPattern {
    DIAGONAL_BAND,
    VERTICAL_SPLIT,
    HORIZONTAL_BAND,
    RING,
}

/**
 * Especificação completa do fallback, como dados: a UI desenha a partir
 * disto sem decidir cor, inicial ou padrão. Texto das iniciais é preto ou
 * branco, o de maior contraste sobre o fundo — para qualquer cor de fundo
 * esse máximo é sempre ≥ 4,5:1 (WCAG), então inicial nunca fica ilegível.
 */
sealed interface AssetFallbackSpec {
    val initials: String
    val background: ArgbColor
    val initialsText: ArgbColor

    /** Escudo gerado: iniciais do clube sobre a cor primária real, faixa na secundária. */
    data class Crest(
        override val initials: String,
        override val background: ArgbColor,
        override val initialsText: ArgbColor,
        /** Cor da faixa/anel; secundária real quando ela se distingue do fundo. */
        val band: ArgbColor,
        val pattern: CrestFallbackPattern,
    ) : AssetFallbackSpec

    /** Miniface gerada: silhueta e iniciais com a cor do clube, sem rosto. */
    data class Player(
        override val initials: String,
        override val background: ArgbColor,
        override val initialsText: ArgbColor,
        /** Cor da silhueta (cabeça e ombros); nunca uma foto. */
        val silhouette: ArgbColor,
        /** Anel de destaque; secundária do clube quando legível sobre o fundo. */
        val ring: ArgbColor,
    ) : AssetFallbackSpec
}

/** Resultado da resolução: asset real transportado ou fallback gerado. */
sealed interface ResolvedAsset {
    val reference: AssetReference
    val rightsTier: AssetRightsTier

    /**
     * Arquivo real do transporte auditado, no caminho canônico da
     * referência. Miniface aqui já passou pelo gate de enquadramento
     * (só rosto/cabeça e ombros); o núcleo não reabre essa decisão.
     */
    data class Transported(
        override val reference: AssetReference,
    ) : ResolvedAsset {
        override val rightsTier: AssetRightsTier = AssetRightsTier.PERSONAL_ONLY
        val path: String get() = reference.canonicalPath
    }

    /** Sem arquivo: apresentação derivada dos dados, desenhada pela UI. */
    data class Fallback(
        override val reference: AssetReference,
        val spec: AssetFallbackSpec,
    ) : ResolvedAsset {
        override val rightsTier: AssetRightsTier = AssetRightsTier.GENERATED
    }
}

object AssetResolver {

    /** Contraste mínimo para a cor secundária aparecer sobre a primária. */
    private const val SECONDARY_MIN_CONTRAST: Double = 1.6

    /** Contraste mínimo da silhueta/anel sobre o fundo do retrato gerado. */
    private const val SILHOUETTE_MIN_CONTRAST: Double = 3.0

    /** Fundo neutro do agente livre; variante determinística pelo ID. */
    private val FREE_AGENT_BACKGROUNDS: List<ArgbColor> = listOf(
        ArgbColor.opaque(0x2B3440),
        ArgbColor.opaque(0x33302B),
        ArgbColor.opaque(0x26333A),
        ArgbColor.opaque(0x322B38),
    )

    /**
     * Escudo do clube: transportado se o ID exato do pacote estiver no
     * manifesto; senão fallback com iniciais e cores reais do clube.
     * [packageClubId] nulo (clube sem ID de pacote) é sempre fallback.
     */
    fun resolveCrest(
        club: ClubBase,
        packageClubId: String?,
        manifest: TransportedAssetManifest,
    ): ResolvedAsset {
        val reference = if (packageClubId != null) {
            AssetReference.crest(packageClubId)
        } else {
            AssetReference(AssetKind.CREST, AssetReference.SYNTHETIC_PREFIX + club.id.value)
        }
        if (manifest.contains(reference)) return ResolvedAsset.Transported(reference)
        val background = ArgbColor(club.primaryColorArgb).asOpaque()
        val secondary = ArgbColor(club.secondaryColorArgb).asOpaque()
        val text = legibleTextOn(background)
        return ResolvedAsset.Fallback(
            reference = reference,
            spec = AssetFallbackSpec.Crest(
                initials = clubInitials(club),
                background = background,
                initialsText = text,
                band = if (secondary.contrastRatio(background) >= SECONDARY_MIN_CONTRAST) {
                    secondary
                } else {
                    text
                },
                pattern = patternFor(reference.assetId),
            ),
        )
    }

    /**
     * Miniface do jogador: transportada se o ID exato do pacote estiver no
     * manifesto; senão silhueta e iniciais com a cor do clube atual (ou
     * fundo neutro para agente livre). Jogador gerado, sem ID de pacote,
     * é sempre fallback.
     */
    fun resolvePlayer(
        player: PlayerBase,
        packagePlayerId: String?,
        club: ClubBase?,
        manifest: TransportedAssetManifest,
    ): ResolvedAsset {
        val reference = if (packagePlayerId != null) {
            AssetReference.miniface(packagePlayerId)
        } else {
            AssetReference(AssetKind.MINIFACE, AssetReference.SYNTHETIC_PREFIX + player.id.value)
        }
        if (manifest.contains(reference)) return ResolvedAsset.Transported(reference)
        val background = club?.let { ArgbColor(it.primaryColorArgb).asOpaque() }
            ?: FREE_AGENT_BACKGROUNDS[stableIndex(reference.assetId, FREE_AGENT_BACKGROUNDS.size)]
        val secondary = club?.let { ArgbColor(it.secondaryColorArgb).asOpaque() }
        val text = legibleTextOn(background)
        val accent = if (
            secondary != null && secondary.contrastRatio(background) >= SILHOUETTE_MIN_CONTRAST
        ) {
            secondary
        } else {
            text
        }
        return ResolvedAsset.Fallback(
            reference = reference,
            spec = AssetFallbackSpec.Player(
                initials = personInitials(player.name),
                background = background,
                initialsText = text,
                silhouette = accent,
                ring = accent,
            ),
        )
    }

    /** Preto ou branco, o de maior contraste sobre [background] (sempre ≥ 4,5:1). */
    fun legibleTextOn(background: ArgbColor): ArgbColor =
        if (ArgbColor.WHITE.contrastRatio(background) >= ArgbColor.BLACK.contrastRatio(background)) {
            ArgbColor.WHITE
        } else {
            ArgbColor.BLACK
        }

    /**
     * Iniciais do clube: sigla curta quando ela já é inicial (até 3
     * caracteres); senão a inicial de até 3 palavras significativas do nome.
     */
    fun clubInitials(club: ClubBase): String {
        val short = club.shortName.trim().uppercase()
        if (short.length in 1..3) return short
        val words = club.name.split(' ', '-')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.lowercase() !in NAME_CONNECTORS }
        val initials = words.take(3).mapNotNull { word -> word.firstOrNull { it.isLetter() } }
            .joinToString("") { it.uppercaseChar().toString() }
        return initials.ifEmpty { short.take(3) }
    }

    /** Iniciais da pessoa: primeiro e último nome; nome único usa duas letras. */
    fun personInitials(name: String): String {
        val words = name.split(' ', '-').map { it.trim() }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return "?"
        if (words.size == 1) {
            return words[0].filter { it.isLetter() }.take(2).uppercase().ifEmpty { "?" }
        }
        val first = words.first().firstOrNull { it.isLetter() }
        val last = words.last().firstOrNull { it.isLetter() }
        return listOfNotNull(first, last)
            .joinToString("") { it.uppercaseChar().toString() }
            .ifEmpty { "?" }
    }

    private val NAME_CONNECTORS: Set<String> = setOf(
        "de", "da", "do", "das", "dos", "e", "fc", "cf", "sc", "ac", "the", "of",
    )

    private fun patternFor(assetId: String): CrestFallbackPattern =
        CrestFallbackPattern.entries[stableIndex(assetId, CrestFallbackPattern.entries.size)]

    /**
     * Índice determinístico e estável entre versões (FNV-1a sobre o ID):
     * o mesmo clube/jogador sempre gera o mesmo fallback, sem RNG do mundo.
     */
    private fun stableIndex(assetId: String, size: Int): Int {
        var hash = -3750763034362895579L // offset basis FNV-1a 64
        val prime = 1099511628211L
        for (byte in assetId.encodeToByteArray()) {
            hash = hash xor (byte.toLong() and 0xFFL)
            hash *= prime
        }
        return ((hash and Long.MAX_VALUE) % size).toInt()
    }
}
