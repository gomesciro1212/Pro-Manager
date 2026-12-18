package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.rng.DeterministicRng
import com.kaiser.promanager.core.save.SaveCodec
import com.kaiser.promanager.core.save.SaveDecodeResult
import com.kaiser.promanager.core.save.SaveError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveContentCompatibilityTest {

    /** Carreira gravada contra o conteúdo v1 da fixture. */
    private fun careerOnFixture(): CareerState {
        val alpha = DataIdMapping.clubId("alpha")
        val beta = DataIdMapping.clubId("beta")
        val messi = DataIdMapping.playerId("mls_messi")
        val alphaPlayer = DataIdMapping.playerId("alpha_p10")
        return CareerState(
            careerId = "slot-1",
            managerName = "Kaiser",
            currentClubId = alpha,
            seasonYear = 2027,
            currentDayIndex = 10,
            players = mapOf(
                messi to PlayerCareerState(
                    playerId = messi,
                    clubId = alpha,
                    currentOverall = 87,
                    currentPotential = 87,
                ),
                alphaPlayer to PlayerCareerState(
                    playerId = alphaPlayer,
                    clubId = alpha,
                    currentOverall = 80,
                    currentPotential = 88,
                ),
            ),
            clubs = mapOf(
                alpha to ClubCareerState(
                    clubId = alpha,
                    balanceEur = 10_000_000L,
                    lastStartingXi = listOf(messi, alphaPlayer),
                ),
                beta to ClubCareerState(clubId = beta, balanceEur = 5_000_000L),
            ),
            rng = DeterministicRng(424242L).snapshot(),
        )
    }

    @Test
    fun `save antigo continua valido com pacote novo sem ser forcado`() {
        val state = careerOnFixture()
        val encodedV1 = SaveCodec.encode(state, contentVersion = 1)
        val newPackage = TestDataPackage.validPackage().copy(contentVersion = 2)

        // Avaliação: save antigo mantém o conteúdo gravado.
        assertEquals(
            SaveContentAssessment.OlderSaveKeepsRecordedContent(
                saveContentVersion = 1,
                packageContentVersion = 2,
            ),
            SaveContentCompatibility.assess(saveContentVersion = 1, dataPackage = newPackage),
        )
        assertEquals(
            2,
            SaveContentCompatibility.contentVersionForNewCareer(newPackage),
        )

        // Decode com o pacote v2 instalado aceita o save v1 e preserva a
        // versão gravada; o estado volta igual.
        val decoded = SaveCodec.decode(encodedV1, maxSupportedContentVersion = 2)
        assertTrue(decoded is SaveDecodeResult.Success)
        val success = decoded as SaveDecodeResult.Success
        assertEquals(1, success.versions.contentVersion)
        assertEquals(state, success.state)
    }

    @Test
    fun `save de conteudo futuro continua recusado`() {
        val encodedFuture = SaveCodec.encode(careerOnFixture(), contentVersion = 99)
        val decoded = SaveCodec.decode(encodedFuture, maxSupportedContentVersion = 2)
        assertTrue(decoded is SaveDecodeResult.Failure)
        val error = (decoded as SaveDecodeResult.Failure).error
        assertTrue(error is SaveError.UnsupportedVersion)
        assertEquals("contentVersion", (error as SaveError.UnsupportedVersion).field)
        assertEquals(99, error.found)
        assertEquals(2, error.supported)

        assertEquals(
            SaveContentAssessment.SaveNewerThanPackage(99, 2),
            SaveContentCompatibility.assess(
                saveContentVersion = 99,
                dataPackage = TestDataPackage.validPackage().copy(contentVersion = 2),
            ),
        )
    }

    @Test
    fun `migracao explicita valida quando todo id existe no pacote novo`() {
        val state = careerOnFixture()
        val newPackage = TestDataPackage.validPackage().copy(contentVersion = 2)
        val result = SaveContentCompatibility.migrateSaveContent(
            state = state,
            saveContentVersion = 1,
            newPackage = newPackage,
        )
        assertTrue(result is SaveContentMigrationResult.Success)
        val success = result as SaveContentMigrationResult.Success
        assertEquals(state, success.state)
        assertEquals(2, success.newContentVersion)
        assertEquals(emptyMap<Any, Any>(), success.remappedPlayerIds)
    }

    @Test
    fun `migracao recusada por jogador sumido sem aposentadoria`() {
        val state = careerOnFixture()
        // alpha_p10 some e um substituto de mesmo nível entra: pacote novo
        // continua válido, mas o save referencia quem sumiu.
        val base = TestDataPackage.validPackage()
        val newPackage = base.copy(
            contentVersion = 2,
            players = base.players.map { player ->
                if (player.id == "alpha_p10") {
                    player.copy(id = "alpha_substituto")
                } else {
                    player
                }
            },
        )
        val result = SaveContentCompatibility.migrateSaveContent(
            state = state,
            saveContentVersion = 1,
            newPackage = newPackage,
        )
        assertTrue(result is SaveContentMigrationResult.Failure)
        val error = (result as SaveContentMigrationResult.Failure).error
        assertTrue(error is SaveContentMigrationError.MissingPlayers)
        assertEquals(
            listOf(DataIdMapping.playerId("alpha_p10")),
            (error as SaveContentMigrationError.MissingPlayers).playerIds,
        )
        // Estado original intacto.
        assertEquals(careerOnFixture(), state)
    }

    @Test
    fun `aposentado sem destino recusa e com destino remapeia`() {
        val state = careerOnFixture()
        val base = TestDataPackage.validPackage()
        val newPackage = base.copy(
            contentVersion = 2,
            retiredPlayerIds = listOf("alpha_p10"),
            players = base.players.map { player ->
                if (player.id == "alpha_p10") {
                    player.copy(id = "alpha_substituto")
                } else {
                    player
                }
            },
        )

        val withoutDestination = SaveContentCompatibility.migrateSaveContent(
            state = state,
            saveContentVersion = 1,
            newPackage = newPackage,
        )
        assertTrue(withoutDestination is SaveContentMigrationResult.Failure)
        assertEquals(
            SaveContentMigrationError.RetiredPlayerWithoutDestination("alpha_p10"),
            (withoutDestination as SaveContentMigrationResult.Failure).error,
        )

        val withDestination = SaveContentCompatibility.migrateSaveContent(
            state = state,
            saveContentVersion = 1,
            newPackage = newPackage,
            retiredDestinations = mapOf("alpha_p10" to "alpha_substituto"),
        )
        assertTrue(withDestination is SaveContentMigrationResult.Success)
        val success = withDestination as SaveContentMigrationResult.Success
        val oldId = DataIdMapping.playerId("alpha_p10")
        val newId = DataIdMapping.playerId("alpha_substituto")
        assertEquals(mapOf(oldId to newId), success.remappedPlayerIds)
        assertTrue(newId in success.state.players)
        assertTrue(oldId !in success.state.players)
        assertEquals(newId, success.state.players.getValue(newId).playerId)
        val alpha = DataIdMapping.clubId("alpha")
        assertTrue(newId in success.state.clubs.getValue(alpha).lastStartingXi)
        // Original continua com o ID antigo.
        assertTrue(oldId in state.players)
    }

    @Test
    fun `migracao recusada por clube sumido e por retrocesso`() {
        val state = careerOnFixture()
        val base = TestDataPackage.validPackage()
        // Beta some do pacote novo (jogadores dele viram agentes livres e a
        // liga perde o clube): pacote válido, save referencia clube sumido.
        val withoutBeta = base.copy(
            contentVersion = 2,
            leagues = listOf(base.leagues.single().copy(clubIds = listOf("alpha"))),
            clubs = base.clubs.filter { it.id == "alpha" },
            players = base.players.map { player ->
                if (player.clubId == "beta") player.copy(clubId = null) else player
            },
        )
        // Pacote continua válido (jogadores do beta viram agentes livres,
        // elite/calibração intactas), mas o save referencia o clube sumido.
        val missingClubResult = SaveContentCompatibility.migrateSaveContent(
            state = state,
            saveContentVersion = 1,
            newPackage = withoutBeta,
        )
        assertTrue(missingClubResult is SaveContentMigrationResult.Failure)
        val missingClubError =
            (missingClubResult as SaveContentMigrationResult.Failure).error
        assertTrue(missingClubError is SaveContentMigrationError.MissingClubs)
        assertEquals(
            listOf(DataIdMapping.clubId("beta")),
            (missingClubError as SaveContentMigrationError.MissingClubs).clubIds,
        )

        val downgrade = SaveContentCompatibility.migrateSaveContent(
            state = state,
            saveContentVersion = 3,
            newPackage = base.copy(contentVersion = 2),
        )
        assertTrue(downgrade is SaveContentMigrationResult.Failure)
        assertTrue(
            (downgrade as SaveContentMigrationResult.Failure).error
                is SaveContentMigrationError.DowngradeNotAllowed,
        )
    }
}
