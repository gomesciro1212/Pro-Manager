package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataPackageValidatorTest {

    private fun violations(dataPackage: DataPackage): List<DataPackageViolation> =
        DataPackageValidator.validate(dataPackage)

    private fun DataPackage.withPlayer(player: PlayerRecord): DataPackage =
        copy(players = players.map { if (it.id == player.id) player else it })

    @Test
    fun `pacote fixture e valido`() {
        assertEquals(emptyList<DataPackageViolation>(), violations(TestDataPackage.validPackage()))
    }

    @Test
    fun `ids duplicados de liga clube e jogador sao listados`() {
        val base = TestDataPackage.validPackage()
        val broken = base.copy(
            leagues = base.leagues + base.leagues.single(),
            clubs = base.clubs + base.clubs.first(),
            players = base.players + base.players.first(),
        )
        val found = violations(broken)
        assertTrue("violações=$found", found.any { it is DataPackageViolation.DuplicateLeagueId })
        assertTrue("violações=$found", found.any { it is DataPackageViolation.DuplicateClubId })
        assertTrue("violações=$found", found.any { it is DataPackageViolation.DuplicatePlayerId })
    }

    @Test
    fun `referencias quebradas sao listadas`() {
        val base = TestDataPackage.validPackage()
        val broken = base.copy(
            leagues = listOf(
                base.leagues.single().copy(clubIds = listOf("alpha", "beta", "fantasma")),
            ),
            clubs = base.clubs.map {
                if (it.id == "beta") it.copy(leagueId = "liga_que_nao_existe") else it
            },
            players = base.players.map {
                if (it.id == "alpha_p10") it.copy(clubId = "clube_que_nao_existe") else it
            },
        )
        val found = violations(broken)
        val brokenRefs = found.filterIsInstance<DataPackageViolation.BrokenReference>()
        assertTrue(
            "violações=$found",
            brokenRefs.any { it.referencedId == "fantasma" },
        )
        assertTrue(
            "violações=$found",
            brokenRefs.any { it.referencedId == "liga_que_nao_existe" },
        )
        assertTrue(
            "violações=$found",
            brokenRefs.any { it.referencedId == "clube_que_nao_existe" },
        )
    }

    @Test
    fun `clube fora da lista da propria liga e violacao`() {
        val base = TestDataPackage.validPackage()
        val broken = base.copy(
            leagues = listOf(base.leagues.single().copy(clubIds = listOf("alpha"))),
        )
        val found = violations(broken)
        assertTrue(
            "violações=$found",
            found.any {
                it is DataPackageViolation.LeagueMembershipMismatch && it.clubId == "beta"
            },
        )
    }

    @Test
    fun `elenco fora da faixa sem excecao exata e violacao e com excecao passa`() {
        val short = TestDataPackage.validPackage(alphaSquadSize = 22)
        val found = violations(short)
        assertTrue(
            "violações=$found",
            found.any {
                it is DataPackageViolation.SquadSizeOutOfRange &&
                    it.clubId == "alpha" && it.size == 22 && it.exceptionSize == null
            },
        )

        val withException = short.copy(
            squadExceptions = listOf(
                SquadExceptionRecord("alpha", 22, "elenco curto auditado", "auditoria"),
            ),
        )
        assertEquals(emptyList<DataPackageViolation>(), violations(withException))

        // Exceção com tamanho errado não cobre o elenco real.
        val wrongException = short.copy(
            squadExceptions = listOf(
                SquadExceptionRecord("alpha", 23, "elenco curto auditado", "auditoria"),
            ),
        )
        assertTrue(
            violations(wrongException).any {
                it is DataPackageViolation.SquadSizeOutOfRange && it.exceptionSize == 23
            },
        )
    }

    @Test
    fun `calibracao teto elite potenciais e messi`() {
        val base = TestDataPackage.validPackage()

        val aboveCap = base.withPlayer(
            base.playerById("alpha_p10")!!.copy(overall = 93, potential = 93),
        )
        assertTrue(
            violations(aboveCap).any { it is DataPackageViolation.OverallAboveCap },
        )

        // Oitavo jogador 90+ quebra a contagem exata de elite.
        val eighthElite = base.withPlayer(
            base.playerById("alpha_p10")!!.copy(overall = 90, potential = 90),
        )
        assertTrue(
            violations(eighthElite).any {
                it is DataPackageViolation.EliteOverallCountMismatch && it.found == 8
            },
        )

        // Potencial 90+ acima de 12 e 88+ acima de 45.
        val inflated = base.copy(
            players = base.players.mapIndexed { index, player ->
                when {
                    index < 13 -> player.copy(potential = 90)
                    index < 46 -> player.copy(potential = 88)
                    else -> player
                }
            },
        )
        val inflatedViolations = violations(inflated)
        assertTrue(
            "violações=$inflatedViolations",
            inflatedViolations.any {
                it is DataPackageViolation.PotentialCountAboveLimit &&
                    it.threshold == 90 && it.found > 12
            },
        )
        assertTrue(
            "violações=$inflatedViolations",
            inflatedViolations.any {
                it is DataPackageViolation.PotentialCountAboveLimit &&
                    it.threshold == 88 && it.found > 45
            },
        )

        val messiWrong = base.withPlayer(
            base.playerById("mls_messi")!!.copy(overall = 91, potential = 91),
        )
        assertTrue(
            violations(messiWrong).any {
                it is DataPackageViolation.MessiCalibrationMismatch
            },
        )
    }

    @Test
    fun `potencial abaixo do overall ate os 30 e violacao veterano nao`() {
        val base = TestDataPackage.validPackage()
        val young = base.withPlayer(
            base.playerById("alpha_p10")!!.copy(age = 24, overall = 80, potential = 78),
        )
        assertTrue(
            violations(young).any { it is DataPackageViolation.PotentialBelowOverall },
        )
        val veteran = base.withPlayer(
            base.playerById("alpha_p10")!!.copy(age = 34, overall = 80, potential = 78),
        )
        assertEquals(emptyList<DataPackageViolation>(), violations(veteran))
    }

    @Test
    fun `atributo fora da faixa e bloco de goleiro cobrado dos dois lados`() {
        val base = TestDataPackage.validPackage()
        val goalkeeper = base.playerById("alpha_p01")!!
        val outfield = base.playerById("alpha_p10")!!

        val attributeOut = base.withPlayer(
            outfield.copy(
                attributes = outfield.attributes.copy(
                    technical = outfield.attributes.technical.copy(finishing = 100),
                    physical = outfield.attributes.physical.copy(pace = 0),
                ),
            ),
        )
        val attributeViolations = violations(attributeOut)
            .filterIsInstance<DataPackageViolation.AttributeOutOfRange>()
        assertEquals(2, attributeViolations.size)

        val gkWithoutBlock = base.withPlayer(
            goalkeeper.copy(attributes = goalkeeper.attributes.copy(goalkeeper = null)),
        )
        assertTrue(
            violations(gkWithoutBlock).any {
                it is DataPackageViolation.GoalkeeperWithoutBlock
            },
        )

        val outfieldWithBlock = base.withPlayer(
            outfield.copy(
                attributes = outfield.attributes.copy(
                    goalkeeper = GoalkeeperAttributesRecord(60, 60, 60, 60, 60),
                ),
            ),
        )
        assertTrue(
            violations(outfieldWithBlock).any {
                it is DataPackageViolation.OutfieldWithGoalkeeperBlock
            },
        )
    }

    @Test
    fun `campos estruturais invalidos sao listados juntos`() {
        val base = TestDataPackage.validPackage()
        val broken = base.copy(
            schemaVersion = 2,
            contentVersion = 0,
            packageId = " ",
            season = "2026/28",
            clubs = base.clubs.map {
                if (it.id == "alpha") {
                    it.copy(
                        reputation = 101,
                        primaryColorArgb = "azul",
                        transferBudgetEur = -1L,
                        shortName = "ALPHAA",
                    )
                } else {
                    it
                }
            },
            players = base.players.map {
                if (it.id == "alpha_p10") {
                    it.copy(
                        age = 9,
                        marketValueEur = -5L,
                        secondaryPositions = listOf(Position.CM, Position.CM),
                    )
                } else {
                    it
                }
            },
        )
        val found = violations(broken)
        assertTrue("violações=$found", found.any { it is DataPackageViolation.UnsupportedSchemaVersion })
        assertTrue("violações=$found", found.any { it is DataPackageViolation.InvalidContentVersion })
        assertTrue("violações=$found", found.any { it is DataPackageViolation.BlankField })
        assertTrue("violações=$found", found.any { it is DataPackageViolation.InvalidSeasonFormat })
        assertTrue("violações=$found", found.any { it is DataPackageViolation.InvalidColorFormat })
        assertTrue(
            "violações=$found",
            found.filterIsInstance<DataPackageViolation.FieldOutOfRange>().size >= 4,
        )
        assertTrue(
            "violações=$found",
            found.any { it is DataPackageViolation.SecondaryPositionConflict },
        )
    }

    @Test
    fun `aposentado presente duplicado e excecao sem motivo sao violacao`() {
        val base = TestDataPackage.validPackage()
        val broken = base.copy(
            retiredPlayerIds = listOf("mls_messi", "bra_bah_kanu", "bra_bah_kanu"),
            squadExceptions = listOf(
                SquadExceptionRecord("alpha", 25, "", ""),
                SquadExceptionRecord("alpha", 25, "motivo", "fonte"),
                SquadExceptionRecord("fantasma", 10, "motivo", "fonte"),
            ),
        )
        val found = violations(broken)
        assertTrue("violações=$found", found.any { it is DataPackageViolation.RetiredPlayerStillPresent })
        assertTrue("violações=$found", found.any { it is DataPackageViolation.DuplicateRetiredPlayerId })
        assertTrue("violações=$found", found.any { it is DataPackageViolation.DuplicateSquadException })
        assertTrue(
            "violações=$found",
            found.any { it is DataPackageViolation.SquadExceptionMissingReasonOrSource },
        )
        assertTrue("violações=$found", found.any { it is DataPackageViolation.BrokenReference })
    }

    @Test
    fun `extras com chave conhecida nao sombreia campo`() {
        val base = TestDataPackage.validPackage()
        val broken = base.withPlayer(
            base.playerById("alpha_p10")!!.copy(
                extras = mapOf("overall" to JsonValue.JsonNumber("99")),
            ),
        )
        assertTrue(
            violations(broken).any {
                it is DataPackageViolation.ReservedKeyInExtras && it.key == "overall"
            },
        )
    }
}
