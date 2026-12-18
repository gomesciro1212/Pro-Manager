package com.kaiser.promanager.core.presentation.saves

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.data.DataIdMapping
import com.kaiser.promanager.core.data.DataPackage
import com.kaiser.promanager.core.data.TestDataPackage
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.VisualThemes
import com.kaiser.promanager.core.rng.DeterministicRng
import com.kaiser.promanager.core.season.CompetitionSeasonState
import com.kaiser.promanager.core.season.MatchOutcome
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.season.SeasonWorldState

/**
 * Fixture mínima de mundo/carreira com tipos reais, alinhada ao pacote de
 * dados de teste existente ([TestDataPackage]: clubes `alpha`/`beta`,
 * conteúdo v1). Os IDs do núcleo vêm da ponte real [DataIdMapping], então
 * nome de clube, compatibilidade de conteúdo e metadados resolvem pelo
 * mesmo caminho do jogo — nada de ID inventado que o pacote desconhece,
 * exceto quando o teste quer exatamente isso.
 */
object SaveSlotTestFixture {
    val alphaId: ClubId = DataIdMapping.clubId("alpha")
    val betaId: ClubId = DataIdMapping.clubId("beta")

    fun dataPackage(contentVersion: Int = 1): DataPackage =
        TestDataPackage.validPackage().copy(contentVersion = contentVersion)

    fun service(
        storage: SaveSlotStorage = InMemorySaveSlotStorage(),
        dataPackage: DataPackage = dataPackage(),
    ): SaveSlotService = SaveSlotService(storage, dataPackage)

    fun world(
        careerId: String = "carreira-kaiser",
        managerName: String = "Kaiser",
        currentClubId: ClubId? = alphaId,
        seasonYear: Int = 2027,
        currentDate: GameDate = GameDate(2027, 5, 10),
    ): SeasonWorldState {
        val rng = DeterministicRng(987654321L)
        repeat(7) { rng.stream("match").nextLong() }
        val messiId = DataIdMapping.playerId("mls_messi")
        val alphaPlayerId = DataIdMapping.playerId("alpha_p10")
        val career = CareerState(
            careerId = careerId,
            managerName = managerName,
            managerAvatar = ManagerAvatarCatalog.defaultSelection.encode(),
            managerThemeId = VisualThemes.default.id,
            currentClubId = currentClubId,
            seasonYear = seasonYear,
            currentDayIndex = 300,
            players = mapOf(
                messiId to PlayerCareerState(
                    playerId = messiId,
                    clubId = alphaId,
                    currentOverall = 87,
                    currentPotential = 87,
                ),
                alphaPlayerId to PlayerCareerState(
                    playerId = alphaPlayerId,
                    clubId = alphaId,
                    currentOverall = 80,
                    currentPotential = 88,
                ),
            ),
            clubs = mapOf(
                alphaId to ClubCareerState(
                    clubId = alphaId,
                    balanceEur = 10_000_000L,
                    lastStartingXi = listOf(messiId, alphaPlayerId),
                ),
                betaId to ClubCareerState(
                    clubId = betaId,
                    balanceEur = 5_000_000L,
                ),
            ),
            rng = rng.snapshot(),
        )
        val premierLeagueId = CompetitionDefinitions.PREMIER_LEAGUE.id
        val competition = CompetitionSeasonState(
            competitionId = premierLeagueId,
            seasonYear = seasonYear,
            clubIds = listOf(alphaId, betaId),
            matches = listOf(
                ScheduledMatch(
                    id = "1:$seasonYear:league:1:alpha-beta",
                    competitionId = premierLeagueId,
                    seasonYear = seasonYear,
                    stage = MatchStage.LEAGUE,
                    round = 1,
                    date = GameDate(2026, 8, 15),
                    homeClubId = alphaId,
                    awayClubId = betaId,
                    outcome = MatchOutcome(homeGoals = 2, awayGoals = 1),
                ),
            ),
        )
        return SeasonWorldState(
            career = career,
            currentDate = currentDate,
            competitions = mapOf(premierLeagueId to competition),
            leagueMemberships = mapOf(
                premierLeagueId to listOf(alphaId, betaId),
            ),
            playerAges = mapOf(messiId to 38, alphaPlayerId to 22),
        )
    }

    /** Envelope válido exportado pelo serviço real, ou falha o teste. */
    fun exportedEnvelope(
        service: SaveSlotService = SaveSlotTestFixture.service(),
        world: SeasonWorldState = world(),
        contentVersion: Int = 1,
    ): String = when (val result = service.exportWorld(world, contentVersion)) {
        is ExportSaveResult.Success -> result.envelopeText
        is ExportSaveResult.Failure ->
            throw AssertionError("exportação deveria funcionar: ${result.error}")
    }
}
