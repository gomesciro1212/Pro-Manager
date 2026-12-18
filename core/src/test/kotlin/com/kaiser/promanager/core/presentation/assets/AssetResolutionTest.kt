package com.kaiser.promanager.core.presentation.assets

import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.presentation.theme.ArgbColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Asset real só por ID exato do manifesto transportado; o resto é fallback
 * premium derivado dos dados, determinístico e legível. Nunca alias, nunca
 * rosto de outro, e a troca fallback→real não muda a referência.
 */
class AssetResolutionTest {

    private fun club(
        primary: Int = 0xFFDA291C.toInt(),
        secondary: Int = 0xFFFFFFFF.toInt(),
        name: String = "Middlesbrough",
        shortName: String = "MID",
    ): ClubBase = ClubBase(
        id = ClubId(7L),
        name = name,
        shortName = shortName,
        leagueId = LeagueId(3L),
        reputation = 72,
        primaryColorArgb = primary,
        secondaryColorArgb = secondary,
    )

    private fun player(name: String = "Erling Haaland", clubId: Long? = 7L): PlayerBase {
        val level = 80
        return PlayerBase(
            id = PlayerId(11L),
            name = name,
            age = 25,
            nationalityCode = "NOR",
            clubId = clubId?.let { ClubId(it) },
            primaryPosition = Position.ST,
            overall = level,
            potential = level,
            marketValueEur = 100_000_000L,
            weeklyWageEur = 300_000L,
            attributes = PlayerAttributes(
                technical = TechnicalAttributes(
                    finishing = level, passing = level, dribbling = level,
                    tackling = level, heading = level, crossing = level,
                    technique = level,
                ),
                physical = PhysicalAttributes(
                    pace = level, stamina = level, strength = level,
                    agility = level, jumping = level,
                ),
                mental = MentalAttributes(
                    vision = level, positioning = level, composure = level,
                    workRate = level, leadership = level, decisionMaking = level,
                ),
                goalkeeper = null,
            ),
        )
    }

    @Test
    fun `asset transportado resolve pelo ID exato no caminho canonico`() {
        val manifest = TransportedAssetManifest(
            crestIds = setOf("middlesbrough"),
            minifaceIds = setOf("city_haaland"),
        )
        val crest = AssetResolver.resolveCrest(club(), "middlesbrough", manifest)
        assertTrue(crest is ResolvedAsset.Transported)
        crest as ResolvedAsset.Transported
        assertEquals("assets/escudos/middlesbrough.png", crest.path)
        assertEquals(AssetRightsTier.PERSONAL_ONLY, crest.rightsTier)

        val face = AssetResolver.resolvePlayer(player(), "city_haaland", club(), manifest)
        assertTrue(face is ResolvedAsset.Transported)
        face as ResolvedAsset.Transported
        assertEquals("assets/minifaces/city_haaland.png", face.path)
    }

    @Test
    fun `ID parecido ou do tipo errado nao e alias e cai no fallback`() {
        val manifest = TransportedAssetManifest(
            crestIds = setOf("city_haaland"),
            minifaceIds = setOf("middlesbrough", "haaland"),
        )
        val crest = AssetResolver.resolveCrest(club(), "middlesbrough", manifest)
        assertTrue(crest is ResolvedAsset.Fallback)
        val face = AssetResolver.resolvePlayer(player(), "city_haaland", club(), manifest)
        assertTrue(face is ResolvedAsset.Fallback)
        assertEquals(AssetRightsTier.GENERATED, face.rightsTier)
    }

    @Test
    fun `fallback de escudo usa iniciais e cores reais e e deterministico`() {
        val first = AssetResolver.resolveCrest(club(), "middlesbrough", TransportedAssetManifest.EMPTY)
        val second = AssetResolver.resolveCrest(club(), "middlesbrough", TransportedAssetManifest.EMPTY)
        assertEquals(first, second)
        val spec = (first as ResolvedAsset.Fallback).spec as AssetFallbackSpec.Crest
        assertEquals("MID", spec.initials)
        assertEquals(ArgbColor.opaque(0xDA291C), spec.background)
        assertEquals(ArgbColor.WHITE, spec.band)
        assertTrue(spec.initialsText.contrastRatio(spec.background) >= 4.5)
    }

    @Test
    fun `padrao do escudo gerado varia por ID mas cobre o catalogo`() {
        val patterns = (1..200).map { index ->
            val resolved = AssetResolver.resolveCrest(
                club(), "clube_$index", TransportedAssetManifest.EMPTY,
            )
            ((resolved as ResolvedAsset.Fallback).spec as AssetFallbackSpec.Crest).pattern
        }.toSet()
        assertEquals(CrestFallbackPattern.entries.toSet(), patterns)
    }

    @Test
    fun `fallback de jogador usa silhueta e iniciais na cor do clube`() {
        val resolved = AssetResolver.resolvePlayer(
            player(), "city_haaland", club(), TransportedAssetManifest.EMPTY,
        )
        val again = AssetResolver.resolvePlayer(
            player(), "city_haaland", club(), TransportedAssetManifest.EMPTY,
        )
        assertEquals(resolved, again)
        val spec = (resolved as ResolvedAsset.Fallback).spec as AssetFallbackSpec.Player
        assertEquals("EH", spec.initials)
        assertEquals(ArgbColor.opaque(0xDA291C), spec.background)
        assertTrue(spec.initialsText.contrastRatio(spec.background) >= 4.5)
        assertTrue(spec.silhouette.contrastRatio(spec.background) >= 3.0)
        assertEquals(spec.silhouette, spec.ring)
    }

    @Test
    fun `agente livre e jogador gerado usam fallback neutro deterministico`() {
        val freeAgent = AssetResolver.resolvePlayer(
            player(clubId = null), "livre_1", null, TransportedAssetManifest.EMPTY,
        )
        val freeAgain = AssetResolver.resolvePlayer(
            player(clubId = null), "livre_1", null, TransportedAssetManifest.EMPTY,
        )
        assertEquals(freeAgent, freeAgain)
        val freeSpec = (freeAgent as ResolvedAsset.Fallback).spec as AssetFallbackSpec.Player
        assertTrue(freeSpec.initialsText.contrastRatio(freeSpec.background) >= 4.5)

        // Gerado na carreira: sem ID de pacote, referência sintética, nunca
        // casa com manifesto — mesmo um manifesto cheio não lhe dá rosto.
        val manifest = TransportedAssetManifest(minifaceIds = setOf("city_haaland"))
        val generated = AssetResolver.resolvePlayer(player(), null, club(), manifest)
        assertTrue(generated is ResolvedAsset.Fallback)
        assertTrue(generated.reference.isSynthetic)
        try {
            manifest.withTransported(generated.reference)
            fail("ID sintético não pode entrar no manifesto transportado")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }

    @Test
    fun `iniciais tem contraste legivel sobre qualquer cor de clube`() {
        val steps = listOf(0, 51, 102, 153, 204, 255)
        for (red in steps) for (green in steps) for (blue in steps) {
            val background = ArgbColor.rgb(red, green, blue)
            val text = AssetResolver.legibleTextOn(background)
            val ratio = text.contrastRatio(background)
            assertTrue("fundo $red/$green/$blue: contraste $ratio", ratio >= 4.5)
            assertTrue(text == ArgbColor.BLACK || text == ArgbColor.WHITE)
        }
        // Secundária igual à primária não some: faixa/silhueta viram o texto.
        val mono = club(primary = 0xFF123456.toInt(), secondary = 0xFF123456.toInt())
        val crest = AssetResolver.resolveCrest(mono, "mono", TransportedAssetManifest.EMPTY)
        val crestSpec = (crest as ResolvedAsset.Fallback).spec as AssetFallbackSpec.Crest
        assertEquals(crestSpec.initialsText, crestSpec.band)
        val face = AssetResolver.resolvePlayer(player(), "mono_1", mono, TransportedAssetManifest.EMPTY)
        val faceSpec = (face as ResolvedAsset.Fallback).spec as AssetFallbackSpec.Player
        assertTrue(faceSpec.silhouette.contrastRatio(faceSpec.background) >= 3.0)
    }

    @Test
    fun `transporte assume a mesma referencia sem mudar ID nem caminho`() {
        val before = AssetResolver.resolvePlayer(
            player(), "city_haaland", club(), TransportedAssetManifest.EMPTY,
        )
        assertTrue(before is ResolvedAsset.Fallback)
        val manifest = TransportedAssetManifest.EMPTY.withTransported(before.reference)
        val after = AssetResolver.resolvePlayer(player(), "city_haaland", club(), manifest)
        assertTrue(after is ResolvedAsset.Transported)
        assertEquals(before.reference, after.reference)
        assertEquals(
            before.reference.canonicalPath,
            (after as ResolvedAsset.Transported).path,
        )
        assertEquals(1, manifest.transportedCount)
    }

    @Test
    fun `iniciais de clube e pessoa seguem regra legivel`() {
        assertEquals(
            "RMA",
            AssetResolver.clubInitials(club(name = "Real Madrid", shortName = "RMA")),
        )
        assertEquals(
            "RM",
            AssetResolver.clubInitials(club(name = "Real Madrid", shortName = "REALM")),
        )
        assertEquals(
            "EH",
            AssetResolver.personInitials("Erling Haaland"),
        )
        assertEquals("NE", AssetResolver.personInitials("Neymar"))
        assertEquals("VS", AssetResolver.personInitials("Vinícius Júnior dos Santos"))
    }

    @Test
    fun `manifesto e referencia recusam ID que nao e ID de pacote`() {
        try {
            TransportedAssetManifest(crestIds = setOf("core:7"))
            fail("ID sintético no manifesto deveria ser recusado")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
        try {
            AssetReference.crest("../segredo")
            fail("caminho disfarçado de ID deveria ser recusado")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
        assertFalse(AssetReference.crest("arsenal").isSynthetic)
    }
}
