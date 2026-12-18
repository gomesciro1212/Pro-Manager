package com.kaiser.promanager.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataPackageLoaderTest {

    private fun loadSuccess(dataPackage: DataPackage): LoadedDataPackage =
        when (val result = DataPackageLoader.load(dataPackage)) {
            is DataPackageLoadResult.Success -> result.loaded
            is DataPackageLoadResult.Failure ->
                throw AssertionError("load deveria funcionar, violações: ${result.violations}")
        }

    @Test
    fun `carrega bases do nucleo sem perder campo financeiro nem contrato`() {
        val dataPackage = TestDataPackage.validPackage()
        val loaded = loadSuccess(dataPackage)

        assertEquals(1, loaded.leagues.size)
        assertEquals(2, loaded.clubs.size)
        assertEquals(50, loaded.players.size)
        assertEquals(1, loaded.contentVersion)

        val alphaId = loaded.clubIdsByPackageId.getValue("alpha")
        val alphaBase = loaded.clubs.getValue(alphaId)
        assertEquals("ALP", alphaBase.shortName)
        assertEquals(0xFF112233.toInt(), alphaBase.primaryColorArgb)
        assertEquals(
            listOf(alphaId, loaded.clubIdsByPackageId.getValue("beta")),
            loaded.leagues.values.single().clubIds,
        )
        // Finanças do clube sobrevivem no registro indexado pelo ID do núcleo.
        val alphaRecord = loaded.clubRecords.getValue(alphaId)
        assertEquals(20_000_000L, alphaRecord.transferBudgetEur)
        assertEquals(900_000L, alphaRecord.weeklyWageBudgetEur)
        assertEquals("alpha", loaded.packageClubId(alphaId))

        val messiId = loaded.playerIdsByPackageId.getValue("mls_messi")
        val messiBase = loaded.players.getValue(messiId)
        assertEquals(87, messiBase.overall)
        assertEquals(alphaId, messiBase.clubId)
        // Contrato/altura/peso/pé sobrevivem no registro do jogador.
        val messiRecord = loaded.playerRecords.getValue(messiId)
        assertEquals(2029, messiRecord.contractUntilSeasonYear)
        assertEquals(180, messiRecord.heightCm)
        assertEquals(PreferredFoot.RIGHT, messiRecord.preferredFoot)
        assertEquals("mls_messi", loaded.packagePlayerId(messiId))
    }

    @Test
    fun `id numerico e estavel entre versoes de conteudo`() {
        val before = DataIdMapping.playerId("bra_bah_kanu")
        val edited = TestDataPackage.validPackage().copy(contentVersion = 7)
        val loaded = loadSuccess(edited)
        assertEquals(before, DataIdMapping.playerId("bra_bah_kanu"))
        assertEquals(
            DataIdMapping.clubId("alpha"),
            loaded.clubIdsByPackageId.getValue("alpha"),
        )
        assertTrue(before.value > 0L)
    }

    @Test
    fun `pacote invalido nao carrega pela metade`() {
        val broken = TestDataPackage.validPackage(alphaSquadSize = 22)
        val result = DataPackageLoader.load(broken)
        assertTrue(result is DataPackageLoadResult.Failure)
        val violations = (result as DataPackageLoadResult.Failure).violations
        assertTrue(
            "violações=$violations",
            violations.any { it is DataPackageViolation.SquadSizeOutOfRange },
        )
    }
}
