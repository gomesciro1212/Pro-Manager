package com.kaiser.promanager.core.presentation.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Catálogo do avatar sem opção quebrada/duplicada e seleção com id
 * estável: o que o save grava hoje desenha o mesmo treinador amanhã.
 */
class ManagerAvatarTest {

    @Test
    fun `catalogo tem eixos completos e ids unicos`() {
        assertEquals(5, ManagerAvatarCatalog.skinTones.size)
        assertEquals(6, ManagerAvatarCatalog.hairStyles.size)
        assertEquals(6, ManagerAvatarCatalog.hairColors.size)
        assertEquals(5, ManagerAvatarCatalog.facialHair.size)
        assertEquals(4, ManagerAvatarCatalog.outfits.size)
        assertEquals(6, ManagerAvatarCatalog.outfitColors.size)
        assertEquals(3, ManagerAvatarCatalog.accessories.size)
        assertEquals(64_800, ManagerAvatarCatalog.combinationCount())

        val allOptions = AvatarAxis.values().flatMap { ManagerAvatarCatalog.options(it) }
        assertEquals(allOptions.size, allOptions.map { it.id }.distinct().size)
        assertTrue(allOptions.all { it.id.isNotBlank() && it.displayName.isNotBlank() })
        assertTrue(ManagerAvatarCatalog.skinTones.all { it.color != null })
        assertTrue(ManagerAvatarCatalog.hairColors.all { it.color != null })
        assertTrue(ManagerAvatarCatalog.outfitColors.all { it.color != null })
        assertNull(ManagerAvatarCatalog.find(AvatarAxis.OUTFIT, "outfit-que-nao-existe"))
    }

    @Test
    fun `idFor e options cobrem todos os eixos incluindo cor da roupa`() {
        val selection = ManagerAvatarSelection(
            skinToneId = "skin-03",
            hairStyleId = "hair-raspado",
            hairColorId = "hair-color-red",
            facialHairId = "facial-beard",
            outfitId = "outfit-casual",
            outfitColorId = "outfit-color-navy",
            accessoryId = "accessory-cap-tactical",
        )
        val expected = mapOf(
            AvatarAxis.SKIN_TONE to "skin-03",
            AvatarAxis.HAIR_STYLE to "hair-raspado",
            AvatarAxis.HAIR_COLOR to "hair-color-red",
            AvatarAxis.FACIAL_HAIR to "facial-beard",
            AvatarAxis.OUTFIT to "outfit-casual",
            AvatarAxis.OUTFIT_COLOR to "outfit-color-navy",
            AvatarAxis.ACCESSORY to "accessory-cap-tactical",
        )
        assertEquals(AvatarAxis.values().toSet(), expected.keys)
        for ((axis, id) in expected) {
            assertEquals(axis.toString(), id, selection.idFor(axis))
            assertTrue(
                "$axis sem a opcao selecionada no catalogo",
                ManagerAvatarCatalog.options(axis).any { it.id == id },
            )
        }
        assertEquals(
            ManagerAvatarCatalog.outfitColors,
            ManagerAvatarCatalog.options(AvatarAxis.OUTFIT_COLOR),
        )
    }

    @Test
    fun `ids conhecidos continuam existindo`() {
        // Trava contra renomear id que save antigo já gravou.
        val known = listOf(
            AvatarAxis.SKIN_TONE to "skin-01",
            AvatarAxis.SKIN_TONE to "skin-05",
            AvatarAxis.HAIR_STYLE to "hair-raspado",
            AvatarAxis.HAIR_STYLE to "hair-comprido",
            AvatarAxis.HAIR_COLOR to "hair-color-gray",
            AvatarAxis.FACIAL_HAIR to "facial-beard",
            AvatarAxis.OUTFIT to "outfit-club-tracksuit",
            AvatarAxis.OUTFIT_COLOR to "outfit-color-navy",
            AvatarAxis.ACCESSORY to "accessory-glasses-elegant",
        )
        for ((axis, id) in known) {
            assertTrue("$axis/$id sumiu do catalogo", ManagerAvatarCatalog.find(axis, id) != null)
        }
    }

    @Test
    fun `selecao padrao e valida e codifica no formato estavel`() {
        val selection = ManagerAvatarCatalog.defaultSelection
        assertTrue(ManagerAvatarCatalog.validate(selection).isEmpty())
        assertEquals(
            "avatar:v1:skin=skin-02;hair=hair-classico-tatico;" +
                "hairColor=hair-color-dark-brown;facial=facial-stubble;" +
                "outfit=outfit-suit-tie;outfitColor=outfit-color-charcoal;" +
                "accessory=accessory-none",
            selection.encode(),
        )
    }

    @Test
    fun `codifica e decodifica de volta a mesma selecao`() {
        val samples = listOf(
            ManagerAvatarCatalog.defaultSelection,
            ManagerAvatarSelection(
                skinToneId = "skin-05",
                hairStyleId = "hair-grisalho-calvo",
                hairColorId = "hair-color-gray",
                facialHairId = "facial-beard",
                outfitId = "outfit-shirt-vest",
                outfitColorId = "outfit-color-bordeaux",
                accessoryId = "accessory-glasses-elegant",
            ),
            ManagerAvatarSelection(
                skinToneId = "skin-01",
                hairStyleId = "hair-comprido",
                hairColorId = "hair-color-red",
                facialHairId = "facial-none",
                outfitId = "outfit-club-tracksuit",
                outfitColorId = "outfit-color-forest",
                accessoryId = "accessory-cap-tactical",
            ),
        )
        for (selection in samples) {
            val decoded = ManagerAvatarSelection.decode(selection.encode())
            assertEquals(AvatarDecodeResult.Success(selection), decoded)
        }
    }

    @Test
    fun `todas as combinacoes codificam de forma unica`() {
        val encoded = HashSet<String>()
        for (skin in ManagerAvatarCatalog.skinTones) {
            for (hair in ManagerAvatarCatalog.hairStyles) {
                for (hairColor in ManagerAvatarCatalog.hairColors) {
                    for (facial in ManagerAvatarCatalog.facialHair) {
                        for (outfit in ManagerAvatarCatalog.outfits) {
                          for (outfitColor in ManagerAvatarCatalog.outfitColors) {
                            for (accessory in ManagerAvatarCatalog.accessories) {
                                encoded += ManagerAvatarSelection(
                                    skinToneId = skin.id,
                                    hairStyleId = hair.id,
                                    hairColorId = hairColor.id,
                                    facialHairId = facial.id,
                                    outfitId = outfit.id,
                                    outfitColorId = outfitColor.id,
                                    accessoryId = accessory.id,
                                ).encode()
                            }
                          }
                        }
                    }
                }
            }
        }
        assertEquals(ManagerAvatarCatalog.combinationCount(), encoded.size)
    }

    @Test
    fun `opcao desconhecida vira erro tipado nomeando eixo e id`() {
        val invalid = ManagerAvatarCatalog.defaultSelection.copy(outfitId = "outfit-terno-x")
        val errors = ManagerAvatarCatalog.validate(invalid)
        assertEquals(
            listOf(
                AvatarSelectionError.UnknownOption(
                    axis = AvatarAxis.OUTFIT,
                    optionId = "outfit-terno-x",
                )
            ),
            errors,
        )

        val decoded = ManagerAvatarSelection.decode(
            "avatar:v1:skin=skin-99;hair=hair-classico-tatico;hairColor=hair-color-black;" +
                "facial=facial-none;outfit=outfit-suit-tie;accessory=accessory-none"
        )
        assertTrue(decoded is AvatarDecodeResult.Failure)
        val error = (decoded as AvatarDecodeResult.Failure).error
        assertTrue(error is AvatarDecodeError.UnknownOptions)
        assertEquals(
            listOf(
                AvatarSelectionError.UnknownOption(
                    axis = AvatarAxis.SKIN_TONE,
                    optionId = "skin-99",
                )
            ),
            (error as AvatarDecodeError.UnknownOptions).errors,
        )
    }

    @Test
    fun `selecao invalida nao codifica`() {
        val invalid = ManagerAvatarCatalog.defaultSelection.copy(skinToneId = "skin-x")
        try {
            invalid.encode()
            fail("selecao invalida deveria rejeitar ao codificar")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }

    @Test
    fun `texto quebrado e versao desconhecida sao erro tipado sem excecao`() {
        val malformed = listOf(
            "",
            "avatar",
            "outra-coisa:v1:skin=skin-03",
            "avatar:v1:skin=skin-03",
            "avatar:v1:skin=skin-03;skin=skin-04;hair=hair-classico-tatico;" +
                "hairColor=hair-color-black;facial=facial-none;" +
                "outfit=outfit-suit-tie;accessory=accessory-none",
            "avatar:v1:skin;hair=hair-classico-tatico;hairColor=hair-color-black;" +
                "facial=facial-none;outfit=outfit-suit-tie;accessory=accessory-none",
            "avatar:v1:skin=;hair=hair-classico-tatico;hairColor=hair-color-black;" +
                "facial=facial-none;outfit=outfit-suit-tie;accessory=accessory-none",
        )
        for (text in malformed) {
            val decoded = ManagerAvatarSelection.decode(text)
            assertTrue("'$text' deveria ser Malformed", decoded is AvatarDecodeResult.Failure)
            assertTrue(
                (decoded as AvatarDecodeResult.Failure).error
                    is AvatarDecodeError.Malformed
            )
        }

        val future = ManagerAvatarSelection.decode(
            "avatar:v2:skin=skin-03;hair=hair-classico-tatico;hairColor=hair-color-black;" +
                "facial=facial-none;outfit=outfit-suit-tie;accessory=accessory-none"
        )
        assertTrue(future is AvatarDecodeResult.Failure)
        assertEquals(
            AvatarDecodeError.UnsupportedVersion(found = "v2"),
            (future as AvatarDecodeResult.Failure).error,
        )
    }
    @Test
    fun `selecao legada sem cor da roupa decodifica com o padrao`() {
        val decoded = ManagerAvatarSelection.decode(
            "avatar:v1:skin=skin-02;hair=hair-classico-tatico;" +
                "hairColor=hair-color-dark-brown;facial=facial-stubble;" +
                "outfit=outfit-suit-tie;accessory=accessory-none"
        )
        assertEquals(
            AvatarDecodeResult.Success(ManagerAvatarCatalog.defaultSelection),
            decoded,
        )
    }
}
