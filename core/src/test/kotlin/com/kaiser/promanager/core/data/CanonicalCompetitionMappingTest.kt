package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.presentation.career.CareerCreationEngine
import com.kaiser.promanager.core.presentation.career.CareerCreationResult
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.VisualThemes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mapeamento canônico pacote -> competições e criação de carreira ponta a
 * ponta com a base v1 real: ninguém declara composição, academia vem do
 * pacote e ausência de fonte é declarada, nunca disfarçada.
 */
class CanonicalCompetitionMappingTest {

    @Test
    fun `ligas vem do pacote e ausencias sao declaradas sem inventar`() {
        val composition = successComposition(syntheticLoaded())

        assertEquals(
            CompetitionDefinitions.LEAGUES.map { it.id }.toSet(),
            composition.leagueMemberships.keys,
        )
        for (definition in CompetitionDefinitions.LEAGUES) {
            assertEquals(
                definition.expectedClubCount,
                composition.leagueMemberships.getValue(definition.id).size,
            )
        }
        assertEquals(8, composition.estadualMemberships.size)
        assertTrue(composition.estadualMemberships.values.all { it.size == 6 })
        assertTrue(
            composition.estadualMemberships.values.all {
                it.size == it.distinct().size
            },
        )
        assertEquals(5, composition.mlsDivisionClubIds.size)
        assertTrue(composition.mlsDivisionClubIds.all { it.size == 6 })
        assertEquals(
            composition.leagueMemberships
                .getValue(CompetitionDefinitions.MLS.id).toSet(),
            composition.mlsDivisionClubIds.flatten().toSet(),
        )
        val absenceCodes = composition.absences.map { it.code }.toSet()
        assertTrue(
            CanonicalCompetitionMapping.ABSENCE_MLS_DIVISIONS in absenceCodes,
        )
        assertTrue(
            CanonicalCompetitionMapping.ABSENCE_ESTADUAIS in absenceCodes,
        )
        assertTrue(
            CanonicalCompetitionMapping.ABSENCE_PLAYER_LOYALTY in absenceCodes,
        )
        assertTrue(composition.academyLevelByClub.values.all { it in 1..5 })
        assertEquals(170, composition.academyLevelByClub.size)
    }

    @Test
    fun `divisoes e estaduais reais do pacote vencem o provisorio`() {
        val loaded = syntheticLoaded(withRealGroups = true)
        val composition = successComposition(loaded)
        val absenceCodes = composition.absences.map { it.code }.toSet()
        assertTrue(
            CanonicalCompetitionMapping.ABSENCE_MLS_DIVISIONS !in absenceCodes,
        )
        assertTrue(
            CanonicalCompetitionMapping.ABSENCE_ESTADUAIS !in absenceCodes,
        )
        assertTrue(
            CanonicalCompetitionMapping.RULE_MLS_REAL_DIVISIONS in
                composition.rulesApplied,
        )
        assertTrue(
            CanonicalCompetitionMapping.RULE_ESTADUAL_REAL in
                composition.rulesApplied,
        )
    }

    @Test
    fun `pacote incompativel falha com todos os problemas`() {
        val loaded = syntheticLoaded()
        val broken = loaded.copy(
            dataPackage = loaded.dataPackage.copy(
                leagues = loaded.dataPackage.leagues.drop(1) + LeagueRecord(
                    id = "liga_inventada",
                    name = "Liga Inventada",
                    countryCode = "XXX",
                    countryName = "Nowhere",
                    tier = 1,
                    totalRounds = 38,
                    clubIds = emptyList(),
                ),
            ),
        )
        val result = CanonicalCompetitionMapping.derive(broken)
        assertTrue(result is CanonicalMappingResult.Failure)
        val errors = (result as CanonicalMappingResult.Failure).errors
        assertTrue(errors.any { "liga_inventada" in it })
        assertTrue(errors.size >= 2)
    }

    @Test
    fun `criacao ponta a ponta com a base v1 real sem declarar composicao`() {
        val loaded = loadRealPackageV1()
        val input = when (
            val result = CareerCreationEngine.inputFromLoadedPackageCanonical(
                loaded = loaded,
                careerId = "canonica-v1",
                seed = 20261217L,
                startDate = GameDate(2026, 7, 1),
            )
        ) {
            is CareerCreationResult.Success -> result.value
            is CareerCreationResult.Failure ->
                throw AssertionError("entrada canônica recusada: ${result.error.message}")
        }
        assertEquals(170, input.clubBases.size)
        assertEquals(4456, input.playerBases.size)
        assertTrue(
            CanonicalCompetitionMapping.ABSENCE_PLAYER_LOYALTY in
                input.declaredAbsenceCodes,
        )

        val middlesbrough = loaded.clubIdsByPackageId.getValue("middlesbrough")
        var draft = success(CareerCreationEngine.start(input))
        draft = success(
            CareerCreationEngine.submitManagerProfile(
                draft,
                name = "Kaiser",
                avatar = ManagerAvatarCatalog.defaultSelection,
                themeId = VisualThemes.default.id,
            ),
        )
        draft = success(CareerCreationEngine.selectClub(draft, middlesbrough))
        val questions = success(CareerCreationEngine.interviewQuestions(draft))
        draft = success(
            CareerCreationEngine.submitInterviewAnswers(
                draft,
                questions.associate { it.id to it.options.first().id },
            ),
        )
        val created = success(CareerCreationEngine.confirm(draft))
        assertEquals(middlesbrough, created.clubId)
        assertEquals(16, created.world.competitions.size)
        // Academia do pacote (Middlesbrough nível 4) semeia a estrutura,
        // mesmo com reputação 64 derivando nível menor pela reputação.
        assertEquals(
            4,
            created.world.career.development.clubs[middlesbrough]?.academyLevel,
        )
        assertEquals(
            170,
            created.world.career.development.clubs.size,
        )
    }

    // ------------------------------------------------------------- apoio

    private fun <T> success(result: CareerCreationResult<T>): T = when (result) {
        is CareerCreationResult.Success -> result.value
        is CareerCreationResult.Failure ->
            throw AssertionError("criação falhou: ${result.error.message}")
    }

    private fun successComposition(
        loaded: LoadedDataPackage,
    ): CanonicalWorldComposition =
        when (val result = CanonicalCompetitionMapping.derive(loaded)) {
            is CanonicalMappingResult.Success -> result.composition
            is CanonicalMappingResult.Failure ->
                throw AssertionError("mapeamento falhou: ${result.errors}")
        }

    private fun loadRealPackageV1(): LoadedDataPackage {
        val candidates = listOf(
            "../../dados/pacote-v1.json",
            "../dados/pacote-v1.json",
            "dados/pacote-v1.json",
            "repo/../dados/pacote-v1.json",
        )
        val file = candidates.map { File(it) }.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "pacote-v1.json não encontrado a partir de " +
                    File(".").absolutePath,
            )
        val decoded = when (
            val result = DataPackageCodec.decode(file.readText())
        ) {
            is DataPackageDecodeResult.Success -> result.dataPackage
            is DataPackageDecodeResult.Failure ->
                throw AssertionError("decode do pacote v1 falhou: ${result.errors}")
        }
        return when (val result = DataPackageLoader.load(decoded)) {
            is DataPackageLoadResult.Success -> result.loaded
            is DataPackageLoadResult.Failure ->
                throw AssertionError("carga do pacote v1 falhou: ${result.violations}")
        }
    }

    /**
     * Pacote sintético só de registros (sem jogadores): o mapeamento lê
     * ligas/clubes, não elencos. Tamanhos reais das 8 ligas.
     */
    private fun syntheticLoaded(
        withRealGroups: Boolean = false,
    ): LoadedDataPackage {
        val leagueSizes = listOf(
            "premier_league" to 20,
            "championship" to 24,
            "la_liga" to 20,
            "bundesliga" to 18,
            "serie_a" to 20,
            "ligue_1" to 18,
            "brasileirao" to 20,
            "mls" to 30,
        )
        val leagues = mutableListOf<LeagueRecord>()
        val clubs = mutableListOf<ClubRecord>()
        for ((leagueId, size) in leagueSizes) {
            val clubIds = (1..size).map { index ->
                "${leagueId}_club_$index"
            }
            leagues += LeagueRecord(
                id = leagueId,
                name = leagueId,
                countryCode = "XXX",
                countryName = "Teste",
                tier = 1,
                totalRounds = 38,
                clubIds = clubIds,
            )
            for ((index, clubId) in clubIds.withIndex()) {
                val extras = mutableMapOf<String, JsonValue>()
                if (withRealGroups && leagueId == "mls") {
                    extras["mlsDivision"] =
                        JsonValue.JsonString("div_${index / 6 + 1}")
                }
                if (withRealGroups && leagueId == "brasileirao" && index < 8) {
                    // 8 grupos reais exigem 48 clubes declarados; aqui só o
                    // Brasileirão declara 1 por grupo, então o teste de
                    // grupo real usa clubes extras abaixo.
                    extras["estadualId"] =
                        JsonValue.JsonString("est_${index + 1}")
                }
                clubs += ClubRecord(
                    id = clubId,
                    name = clubId,
                    shortName = "TST",
                    leagueId = leagueId,
                    countryName = "Teste",
                    reputation = 60,
                    primaryColorArgb = "#FF000000",
                    secondaryColorArgb = "#FFFFFFFF",
                    stadiumName = null,
                    stadiumCapacity = null,
                    transferBudgetEur = 0L,
                    weeklyWageBudgetEur = 0L,
                    fanLoyalty = 70,
                    academyLevel = 3,
                    sponsorName = null,
                    sponsorWeeklyIncomeEur = 0L,
                    ticketPriceEur = 0L,
                    foundedYear = null,
                    conference = if (leagueId == "mls") {
                        if (index < 15) "Eastern" else "Western"
                    } else {
                        null
                    },
                    extras = extras,
                )
            }
        }
        if (withRealGroups) {
            // 40 clubes só de Estadual completam 8 grupos de 6 com os 8 do
            // Brasileirão declarados acima.
            for (group in 1..8) {
                for (slot in 1..5) {
                    clubs += ClubRecord(
                        id = "estadual_${group}_club_$slot",
                        name = "estadual_${group}_club_$slot",
                        shortName = "EST",
                        leagueId = "brasileirao",
                        countryName = "Teste",
                        reputation = 40,
                        primaryColorArgb = "#FF000000",
                        secondaryColorArgb = "#FFFFFFFF",
                        stadiumName = null,
                        stadiumCapacity = null,
                        transferBudgetEur = 0L,
                        weeklyWageBudgetEur = 0L,
                        fanLoyalty = 60,
                        academyLevel = 2,
                        sponsorName = null,
                        sponsorWeeklyIncomeEur = 0L,
                        ticketPriceEur = 0L,
                        foundedYear = null,
                        conference = null,
                        extras = mapOf(
                            "estadualId" to JsonValue.JsonString("est_$group"),
                        ),
                    )
                }
            }
        }
        val clubIdsByPackageId = clubs.associate {
            it.id to DataIdMapping.clubId(it.id)
        }
        val leagueIdsByPackageId = leagues.associate {
            it.id to DataIdMapping.leagueId(it.id)
        }
        return LoadedDataPackage(
            dataPackage = DataPackage(
                schemaVersion = 1,
                contentVersion = 1,
                packageId = "sintetico",
                season = "2026/27",
                changelog = emptyList(),
                retiredPlayerIds = emptyList(),
                squadExceptions = emptyList(),
                leagues = leagues,
                clubs = clubs,
                players = emptyList(),
                checksumSha256 = "",
            ),
            leagues = emptyMap(),
            clubs = emptyMap(),
            players = emptyMap(),
            leagueRecords = leagues.associateBy {
                leagueIdsByPackageId.getValue(it.id)
            },
            clubRecords = clubs.associateBy {
                clubIdsByPackageId.getValue(it.id)
            },
            playerRecords = emptyMap(),
            leagueIdsByPackageId = leagueIdsByPackageId,
            clubIdsByPackageId = clubIdsByPackageId,
            playerIdsByPackageId = emptyMap(),
        )
    }
}
