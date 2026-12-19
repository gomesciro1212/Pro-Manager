package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataPackageEditorTest {

    private fun editSuccess(
        dataPackage: DataPackage,
        command: DataPackageEditCommand,
    ): DataPackageEditResult.Success =
        when (val result = DataPackageEditor.apply(dataPackage, command)) {
            is DataPackageEditResult.Success -> result
            is DataPackageEditResult.Failure ->
                throw AssertionError("edição deveria funcionar, erro: ${result.error}")
        }

    private fun editFailure(
        dataPackage: DataPackage,
        command: DataPackageEditCommand,
    ): DataPackageEditError =
        when (val result = DataPackageEditor.apply(dataPackage, command)) {
            is DataPackageEditResult.Success ->
                throw AssertionError("edição deveria falhar, pacote: ${result.dataPackage}")
            is DataPackageEditResult.Failure -> result.error
        }

    @Test
    fun `editar jogador gera versao nova com changelog e checksum recalculado`() {
        val original = TestDataPackage.validPackage()
        val result = editSuccess(
            original,
            DataPackageEditCommand.EditPlayer(
                playerId = "alpha_p10",
                overall = 81,
                marketValueEur = 9_000_000L,
                weeklyWageEur = 30_000L,
                contractUntilSeasonYear = 2030,
                contractYearsRemaining = 4,
            ),
        )
        val edited = result.dataPackage
        assertEquals(original.contentVersion + 1, edited.contentVersion)
        assertEquals(original.changelog.size + 1, edited.changelog.size)
        assertEquals(result.changelogEntry, edited.changelog.last())
        assertEquals(81, edited.playerById("alpha_p10")!!.overall)
        assertEquals(edited.checksumSha256, DataPackageCodec.checksumOf(edited))
        // O pacote editado decodifica e valida como qualquer pacote novo.
        val decoded = DataPackageCodec.decode(DataPackageCodec.encode(edited))
        assertTrue(decoded is DataPackageDecodeResult.Success)
        assertEquals(
            edited,
            (decoded as DataPackageDecodeResult.Success).dataPackage,
        )
        // Original intacto.
        assertEquals(80, original.playerById("alpha_p10")!!.overall)
        assertEquals(1, original.contentVersion)
    }

    @Test
    fun `mover jogador entre clubes e para agente livre dentro da faixa`() {
        val original = TestDataPackage.validPackage(alphaSquadSize = 26, betaSquadSize = 25)
        val moved = editSuccess(
            original,
            DataPackageEditCommand.EditPlayer(
                playerId = "alpha_p20",
                clubChange = PlayerClubChange.ToClub("beta"),
                primaryPosition = Position.RW,
                secondaryPositions = listOf(Position.LW),
            ),
        ).dataPackage
        assertEquals("beta", moved.playerById("alpha_p20")!!.clubId)
        assertEquals(25, moved.squadSizes().getValue("alpha"))
        assertEquals(26, moved.squadSizes().getValue("beta"))

        val freeAgent = editSuccess(
            original,
            DataPackageEditCommand.EditPlayer(
                playerId = "alpha_p20",
                clubChange = PlayerClubChange.FreeAgent,
            ),
        ).dataPackage
        assertEquals(null, freeAgent.playerById("alpha_p20")!!.clubId)
        assertEquals(25, freeAgent.squadSizes().getValue("alpha"))
    }

    @Test
    fun `edicao que quebra elenco ou calibracao e recusada sem mutar`() {
        val original = TestDataPackage.validPackage()

        // Alpha cairia para 24 sem exceção declarada.
        val squadError = editFailure(
            original,
            DataPackageEditCommand.EditPlayer(
                playerId = "alpha_p20",
                clubChange = PlayerClubChange.FreeAgent,
            ),
        )
        assertTrue(squadError is DataPackageEditError.ValidationFailed)
        assertTrue(
            (squadError as DataPackageEditError.ValidationFailed).violations
                .any { it is DataPackageViolation.SquadSizeOutOfRange },
        )

        // Oitavo jogador 90+ quebra a calibração.
        val calibrationError = editFailure(
            original,
            DataPackageEditCommand.EditPlayer(playerId = "alpha_p10", overall = 90, potential = 90),
        )
        assertTrue(calibrationError is DataPackageEditError.ValidationFailed)
        assertTrue(
            (calibrationError as DataPackageEditError.ValidationFailed).violations
                .any { it is DataPackageViolation.EliteOverallCountMismatch },
        )

        assertEquals(TestDataPackage.validPackage(), original)
    }

    @Test
    fun `editar clube valido e invalido`() {
        val original = TestDataPackage.validPackage()
        val edited = editSuccess(
            original,
            DataPackageEditCommand.EditClub(
                clubId = "alpha",
                name = "Alpha Renomeado",
                primaryColorArgb = "#FFAA0000",
                transferBudgetEur = 50_000_000L,
                reputation = 82,
            ),
        ).dataPackage
        assertEquals("Alpha Renomeado", edited.clubById("alpha")!!.name)
        assertEquals(82, edited.clubById("alpha")!!.reputation)
        assertEquals(original.contentVersion + 1, edited.contentVersion)

        val error = editFailure(
            original,
            DataPackageEditCommand.EditClub(clubId = "alpha", reputation = 101),
        )
        assertTrue(error is DataPackageEditError.ValidationFailed)
        assertEquals("Clube alpha", original.clubById("alpha")!!.name)
    }

    @Test
    fun `criar jogador agente livre e com id duplicado recusado`() {
        val original = TestDataPackage.validPackage()
        val created = editSuccess(
            original,
            DataPackageEditCommand.CreatePlayer(
                TestDataPackage.player(id = "novo_jogador", clubId = null),
            ),
        ).dataPackage
        assertEquals(51, created.players.size)
        assertEquals(null, created.playerById("novo_jogador")!!.clubId)

        val duplicate = editFailure(
            original,
            DataPackageEditCommand.CreatePlayer(
                TestDataPackage.player(id = "mls_messi", clubId = null),
            ),
        )
        assertEquals(DataPackageEditError.DuplicatePlayerId("mls_messi"), duplicate)
        assertEquals(50, original.players.size)
    }

    @Test
    fun `criar clube entra na liga com excecao e recebe jogador`() {
        val original = TestDataPackage.validPackage(alphaSquadSize = 26)
        val created = editSuccess(
            original,
            DataPackageEditCommand.CreateClub(
                club = TestDataPackage.club("gama", "GAM"),
            ),
        ).dataPackage
        assertTrue("gama" in created.leagueById("liga_teste")!!.clubIds)
        assertEquals(
            0,
            created.squadExceptions.single { it.clubId == "gama" }.size,
        )

        // Jogador do alpha (26 -> 25) entra no gama; exceção acompanha o tamanho.
        val withPlayer = editSuccess(
            created,
            DataPackageEditCommand.EditPlayer(
                playerId = "alpha_p20",
                clubChange = PlayerClubChange.ToClub("gama"),
            ),
        ).dataPackage
        assertEquals("gama", withPlayer.playerById("alpha_p20")!!.clubId)
        assertEquals(
            1,
            withPlayer.squadExceptions.single { it.clubId == "gama" }.size,
        )
        assertEquals(created.contentVersion + 1, withPlayer.contentVersion)
    }

    @Test
    fun `criar clube duplicado ou em liga inexistente e recusado`() {
        val original = TestDataPackage.validPackage()
        assertEquals(
            DataPackageEditError.DuplicateClubId("alpha"),
            editFailure(
                original,
                DataPackageEditCommand.CreateClub(TestDataPackage.club("alpha", "ALP")),
            ),
        )
        assertEquals(
            DataPackageEditError.LeagueNotFound("liga_fantasma"),
            editFailure(
                original,
                DataPackageEditCommand.CreateClub(
                    TestDataPackage.club("gama", "GAM", leagueId = "liga_fantasma"),
                ),
            ),
        )
        assertEquals(2, original.clubs.size)
    }

    @Test
    fun `comando sem mudanca e alvo inexistente sao erro tipado`() {
        val original = TestDataPackage.validPackage()
        assertEquals(
            DataPackageEditError.NoChanges,
            editFailure(original, DataPackageEditCommand.EditPlayer(playerId = "alpha_p10")),
        )
        assertEquals(
            DataPackageEditError.PlayerNotFound("fantasma"),
            editFailure(
                original,
                DataPackageEditCommand.EditPlayer(playerId = "fantasma", overall = 80),
            ),
        )
        assertEquals(
            DataPackageEditError.ClubNotFound("fantasma"),
            editFailure(
                original,
                DataPackageEditCommand.EditPlayer(
                    playerId = "alpha_p10",
                    clubChange = PlayerClubChange.ToClub("fantasma"),
                ),
            ),
        )
    }
}
