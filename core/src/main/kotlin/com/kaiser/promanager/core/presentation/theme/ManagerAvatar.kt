package com.kaiser.promanager.core.presentation.theme

/**
 * Avatar do treinador como dados (documento-mestre, seções 2 e 4:
 * avatar fica, aprimorado; tela de avatar fora da carreira).
 *
 * O núcleo guarda só o catálogo de opções e a seleção por ids estáveis;
 * desenhar o avatar (vetor/camada) é da UI. A seleção codifica numa
 * string versionada para o save e a criação de carreira consumirem sem
 * conhecer o catálogo inteiro: id desconhecido é erro tipado, nunca
 * crash nem troca silenciosa de aparência.
 */

/** Eixo de personalização do avatar, com a chave usada na codificação. */
enum class AvatarAxis(val key: String, val displayName: String) {
    SKIN_TONE("skin", "Tom de pele"),
    HAIR_STYLE("hair", "Cabelo"),
    HAIR_COLOR("hairColor", "Cor do cabelo"),
    FACIAL_HAIR("facial", "Barba"),
    OUTFIT("outfit", "Traje à beira do campo"),
    OUTFIT_COLOR("outfitColor", "Cor da roupa"),
    ACCESSORY("accessory", "Acessório"),
}

/**
 * Uma opção do catálogo. [id] é estável e nunca reutilizado; [color] é a
 * cor-base de renderização quando o eixo é cromático (pele, cabelo) e
 * `null` quando a UI desenha a forma pela identidade da opção.
 */
data class AvatarOption(
    val id: String,
    val displayName: String,
    val color: ArgbColor? = null,
) {
    init {
        require(id.isNotBlank()) { "id de opção de avatar vazio" }
        require(displayName.isNotBlank()) { "nome de opção de avatar vazio: $id" }
    }
}

/** Erro de validação de uma seleção: opção que não existe no catálogo. */
sealed interface AvatarSelectionError {
    data class UnknownOption(val axis: AvatarAxis, val optionId: String) :
        AvatarSelectionError
}

/** Erro tipado ao decodificar a seleção gravada; nunca exceção. */
sealed interface AvatarDecodeError {
    /** Texto fora do formato `avatar:v1:chave=id;...`. */
    data class Malformed(val reason: String) : AvatarDecodeError

    /** Versão de formato que este núcleo não conhece. */
    data class UnsupportedVersion(val found: String) : AvatarDecodeError

    /** Formato certo, mas alguma opção não existe mais no catálogo. */
    data class UnknownOptions(val errors: List<AvatarSelectionError>) : AvatarDecodeError
}

/** Resultado de decodificar a seleção do avatar. */
sealed interface AvatarDecodeResult {
    data class Success(val selection: ManagerAvatarSelection) : AvatarDecodeResult
    data class Failure(val error: AvatarDecodeError) : AvatarDecodeResult
}

/**
 * Seleção completa do avatar: um id por eixo. Todas as combinações do
 * catálogo são válidas entre si (careca com cor de cabelo gravada apenas
 * não desenha cabelo; boné sobre coque é decisão de desenho da UI) — a
 * validação cobra existência da opção, não gosto.
 */
data class ManagerAvatarSelection(
    val skinToneId: String,
    val hairStyleId: String,
    val hairColorId: String,
    val facialHairId: String,
    val outfitId: String,
    val outfitColorId: String = "outfit-color-charcoal",
    val accessoryId: String,
) {
    /** Id escolhido num eixo. */
    fun idFor(axis: AvatarAxis): String = when (axis) {
        AvatarAxis.SKIN_TONE -> skinToneId
        AvatarAxis.HAIR_STYLE -> hairStyleId
        AvatarAxis.HAIR_COLOR -> hairColorId
        AvatarAxis.FACIAL_HAIR -> facialHairId
        AvatarAxis.OUTFIT -> outfitId
        AvatarAxis.OUTFIT_COLOR -> outfitColorId
        AvatarAxis.ACCESSORY -> accessoryId
    }

    /**
     * Codifica para o save: `avatar:v1:skin=...;hair=...;...`, na ordem
     * dos eixos. Seleção inválida é erro de programação e é rejeitada —
     * quem lê dado externo usa [decode], que devolve erro tipado.
     */
    fun encode(): String {
        val errors = ManagerAvatarCatalog.validate(this)
        require(errors.isEmpty()) { "seleção de avatar inválida não codifica: $errors" }
        val pairs = AvatarAxis.values().joinToString(separator = ";") { axis ->
            "${axis.key}=${idFor(axis)}"
        }
        return "$FORMAT_PREFIX:$FORMAT_VERSION:$pairs"
    }

    companion object {
        private const val FORMAT_PREFIX: String = "avatar"
        private const val FORMAT_VERSION: String = "v1"

        /**
         * Decodifica a seleção gravada. Formato quebrado, versão
         * desconhecida e opção inexistente viram [AvatarDecodeResult.Failure]
         * tipado; nada aqui lança exceção por dado ruim.
         */
        fun decode(encoded: String): AvatarDecodeResult {
            val parts = encoded.split(":")
            if (parts.size != 3 || parts[0] != FORMAT_PREFIX) {
                return failure(
                    AvatarDecodeError.Malformed(
                        "esperado '$FORMAT_PREFIX:$FORMAT_VERSION:chave=id;...'"
                    )
                )
            }
            if (parts[1] != FORMAT_VERSION) {
                return failure(AvatarDecodeError.UnsupportedVersion(found = parts[1]))
            }
            val byKey = mutableMapOf<String, String>()
            for (pair in parts[2].split(";")) {
                val keyValue = pair.split("=", limit = 2)
                if (keyValue.size != 2 || keyValue[0].isBlank() || keyValue[1].isBlank()) {
                    return failure(AvatarDecodeError.Malformed("par inválido: '$pair'"))
                }
                if (byKey.put(keyValue[0], keyValue[1]) != null) {
                    return failure(
                        AvatarDecodeError.Malformed("chave repetida: '${keyValue[0]}'")
                    )
                }
            }
            val expectedKeys = AvatarAxis.values().map { it.key }.toSet()
            val legacyKeys = expectedKeys - AvatarAxis.OUTFIT_COLOR.key
            if (byKey.keys != expectedKeys && byKey.keys != legacyKeys) {
                return failure(
                    AvatarDecodeError.Malformed(
                        "chaves esperadas $expectedKeys, encontradas ${byKey.keys}"
                    )
                )
            }
            val selection = ManagerAvatarSelection(
                skinToneId = byKey.getValue(AvatarAxis.SKIN_TONE.key),
                hairStyleId = byKey.getValue(AvatarAxis.HAIR_STYLE.key),
                hairColorId = byKey.getValue(AvatarAxis.HAIR_COLOR.key),
                facialHairId = byKey.getValue(AvatarAxis.FACIAL_HAIR.key),
                outfitId = byKey.getValue(AvatarAxis.OUTFIT.key),
                outfitColorId = byKey[AvatarAxis.OUTFIT_COLOR.key]
                    ?: ManagerAvatarCatalog.defaultSelection.outfitColorId,
                accessoryId = byKey.getValue(AvatarAxis.ACCESSORY.key),
            )
            val errors = ManagerAvatarCatalog.validate(selection)
            return if (errors.isEmpty()) {
                AvatarDecodeResult.Success(selection)
            } else {
                failure(AvatarDecodeError.UnknownOptions(errors))
            }
        }

        private fun failure(error: AvatarDecodeError): AvatarDecodeResult =
            AvatarDecodeResult.Failure(error)
    }
}

/**
 * Catálogo fechado de opções do avatar. Opção nova entra com id novo;
 * id existente nunca muda de significado, para save antigo continuar
 * desenhando o mesmo treinador.
 */
object ManagerAvatarCatalog {

    private fun c(rgb: Int): ArgbColor = ArgbColor.opaque(rgb)

    /**
     * Catálogo real do jogo atual, reconciliado de fonte local
     * (17 dez 2026): opções e ordem de `TrainerOptions.kt` /
     * `NewCareerScreen.kt` e cores de `TrainerAvatarVisualizer.kt` em
     * `~/workspace/pro-manager-27/github-upload/atual/...`. São 7 eixos
     * — o provisório tinha 6 e faltava a cor da roupa. Nomes e valores
     * são os do jogo atual; ids são slugs estáveis novos do remaster.
     */
    val skinTones: List<AvatarOption> = listOf(
        AvatarOption("skin-01", "Muito Claro", c(0xFDDFCB)),
        AvatarOption("skin-02", "Claro / Trigo", c(0xF1C27D)),
        AvatarOption("skin-03", "Médio / Pardo", c(0xC68642)),
        AvatarOption("skin-04", "Moreno / Bronze", c(0x8D5524)),
        AvatarOption("skin-05", "Escuro / Retinto", c(0x49281A)),
    )

    val hairStyles: List<AvatarOption> = listOf(
        AvatarOption("hair-curto-militar", "Curto Militar"),
        AvatarOption("hair-classico-tatico", "Clássico Tático"),
        AvatarOption("hair-ondulado-moderno", "Ondulado Moderno"),
        AvatarOption("hair-raspado", "Raspado"),
        AvatarOption("hair-grisalho-calvo", "Grisalho / Calvo"),
        AvatarOption("hair-comprido", "Comprido"),
    )

    val hairColors: List<AvatarOption> = listOf(
        AvatarOption("hair-color-black", "Preto Ônix", c(0x1E1E1E)),
        AvatarOption("hair-color-dark-brown", "Castanho Escuro", c(0x4E2F1D)),
        AvatarOption("hair-color-light-brown", "Castanho Claro", c(0x8B5A2B)),
        AvatarOption("hair-color-blond", "Loiro Areia", c(0xD4AF37)),
        AvatarOption("hair-color-gray", "Grisalho Prateado", c(0xA0AEC0)),
        AvatarOption("hair-color-red", "Ruivo", c(0xB91C1C)),
    )

    val facialHair: List<AvatarOption> = listOf(
        AvatarOption("facial-none", "Sem Barba"),
        AvatarOption("facial-stubble", "Barba por Fazer"),
        AvatarOption("facial-beard", "Barba Cheia"),
        AvatarOption("facial-goatee", "Cavanhaque"),
        AvatarOption("facial-mustache", "Bigode"),
    )

    val outfits: List<AvatarOption> = listOf(
        AvatarOption("outfit-suit-tie", "Terno & Gravata"),
        AvatarOption("outfit-club-tracksuit", "Agasalho do Clube"),
        AvatarOption("outfit-shirt-vest", "Camisa & Colete"),
        AvatarOption("outfit-casual", "Casual Moderno"),
    )

    val outfitColors: List<AvatarOption> = listOf(
        AvatarOption("outfit-color-charcoal", "Preto / Carvão", c(0x1E293B)),
        AvatarOption("outfit-color-navy", "Azul Marinho", c(0x0F172A)),
        AvatarOption("outfit-color-gray", "Cinza Chumbo", c(0x334155)),
        AvatarOption("outfit-color-forest", "Verde Floresta", c(0x064E3B)),
        AvatarOption("outfit-color-bordeaux", "Bordô Clássico", c(0x4C0519)),
        AvatarOption("outfit-color-leather", "Marrom Couro", c(0x7C2D12)),
    )

    val accessories: List<AvatarOption> = listOf(
        AvatarOption("accessory-none", "Nenhum"),
        AvatarOption("accessory-glasses-elegant", "Óculos Elegantes"),
        AvatarOption("accessory-cap-tactical", "Boné Tático"),
    )

    /** Opções de um eixo, na ordem de apresentação. */
    fun options(axis: AvatarAxis): List<AvatarOption> = when (axis) {
        AvatarAxis.SKIN_TONE -> skinTones
        AvatarAxis.HAIR_STYLE -> hairStyles
        AvatarAxis.HAIR_COLOR -> hairColors
        AvatarAxis.FACIAL_HAIR -> facialHair
        AvatarAxis.OUTFIT -> outfits
        AvatarAxis.OUTFIT_COLOR -> outfitColors
        AvatarAxis.ACCESSORY -> accessories
    }

    /** Opção por eixo e id; id desconhecido devolve `null`. */
    fun find(axis: AvatarAxis, optionId: String): AvatarOption? =
        options(axis).firstOrNull { it.id == optionId }

    /**
     * Seleção inicial: os mesmos índices padrão do jogo atual
     * (`CareerSetup.kt`: pele 1, cabelo 1, cor 1, barba 1, traje 0,
     * cor da roupa 0, acessório 0).
     */
    val defaultSelection: ManagerAvatarSelection = ManagerAvatarSelection(
        skinToneId = "skin-02",
        hairStyleId = "hair-classico-tatico",
        hairColorId = "hair-color-dark-brown",
        facialHairId = "facial-stubble",
        outfitId = "outfit-suit-tie",
        outfitColorId = "outfit-color-charcoal",
        accessoryId = "accessory-none",
    )

    /**
     * Valida a seleção contra o catálogo: lista vazia aprova; cada opção
     * inexistente vira um [AvatarSelectionError.UnknownOption] nomeando
     * eixo e id, para a tela de criação apontar o campo certo.
     */
    fun validate(selection: ManagerAvatarSelection): List<AvatarSelectionError> =
        AvatarAxis.values().mapNotNull { axis ->
            val optionId = selection.idFor(axis)
            if (find(axis, optionId) == null) {
                AvatarSelectionError.UnknownOption(axis = axis, optionId = optionId)
            } else {
                null
            }
        }

    /** Total de combinações possíveis do catálogo. */
    fun combinationCount(): Int =
        AvatarAxis.values().fold(1) { total, axis -> total * options(axis).size }

    init {
        // Nenhuma opção quebrada ou duplicada entra no catálogo.
        val allIds = AvatarAxis.values().flatMap { axis -> options(axis).map { it.id } }
        require(allIds.distinct().size == allIds.size) { "id de avatar duplicado" }
        for (axis in AvatarAxis.values()) {
            require(options(axis).isNotEmpty()) { "eixo de avatar vazio: $axis" }
        }
        require(skinTones.all { it.color != null }) { "tom de pele sem cor-base" }
        require(hairColors.all { it.color != null }) { "cor de cabelo sem cor-base" }
        require(outfitColors.all { it.color != null }) { "cor de roupa sem cor-base" }
        require(validate(defaultSelection).isEmpty()) { "avatar padrão inválido" }
    }
}
