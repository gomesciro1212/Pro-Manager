package com.kaiser.promanager.core.presentation.career

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubFinanceState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.presentation.theme.ManagerAvatarCatalog
import com.kaiser.promanager.core.presentation.theme.VisualThemes

/**
 * Fixture sintética pequena no elenco (18 por clube), mas completa na
 * composição: 8 ligas + 8 Estaduais (20 brasileiros + 28 clubes só de
 * Estadual) + 5 divisões da MLS, como `createWorld` exige. Forças variam por
 * clube para o resumo e a posição esperada serem conferíveis contra os dados.
 */
internal object CareerCreationFixture {


    private var englishClub: ClubId? = null
    private var brazilianClub: ClubId? = null
    private var estadualOnlyClub: ClubId? = null

    /** Clube inglês de teste: 8º da Championship (perfil do 1º playtest). */
    val englishClubId: ClubId
        get() {
            input
            return requireNotNull(englishClub)
        }

    /** Clube brasileiro de teste: 1º do Brasileirão, disputa o Estadual 1. */
    val brazilianClubId: ClubId
        get() {
            input
            return requireNotNull(brazilianClub)
        }

    /** Clube que só existe no Estadual: não pode ser escolhido. */
    val estadualOnlyClubId: ClubId
        get() {
            input
            return requireNotNull(estadualOnlyClub)
        }

    val input: CareerCreationInput by lazy { buildInput() }

    val createdEnglish: CreatedCareer by lazy {
        createCareer(englishClubId, answersFor(englishClubId))
    }

    val createdBrazilian: CreatedCareer by lazy {
        createCareer(brazilianClubId, answersFor(brazilianClubId))
    }

    /** Rascunho já na etapa da entrevista para o clube dado. */
    fun draftAtInterview(clubId: ClubId): CareerCreationDraft {
        val started = success(CareerCreationEngine.start(input))
        val profile = success(
            CareerCreationEngine.submitManagerProfile(
                started,
                name = "Kaiser",
                avatar = ManagerAvatarCatalog.defaultSelection,
                themeId = VisualThemes.default.id,
            ),
        )
        return success(CareerCreationEngine.selectClub(profile, clubId))
    }

    /** Respostas válidas (primeira opção de cada pergunta) para o clube. */
    fun answersFor(clubId: ClubId): Map<String, String> {
        val draft = draftAtInterview(clubId)
        val questions = success(CareerCreationEngine.interviewQuestions(draft))
        return questions.associate { it.id to it.options.first().id }
    }

    fun <T> success(result: CareerCreationResult<T>): T = when (result) {
        is CareerCreationResult.Success -> result.value
        is CareerCreationResult.Failure ->
            throw AssertionError("criação falhou: ${result.error.message}")
    }

    private fun createCareer(
        clubId: ClubId,
        answers: Map<String, String>,
    ): CreatedCareer {
        val draft = draftAtInterview(clubId)
        val answered = success(
            CareerCreationEngine.submitInterviewAnswers(draft, answers),
        )
        return success(CareerCreationEngine.confirm(answered))
    }

    private fun buildInput(): CareerCreationInput {
        var nextClubId = 1L
        val leagueClubs = LinkedHashMap<CompetitionId, List<ClubId>>()
        val clubStrength = mutableMapOf<ClubId, Int>()
        val leagueStrength = mapOf(
            CompetitionDefinitions.PREMIER_LEAGUE.id to 80,
            CompetitionDefinitions.CHAMPIONSHIP.id to 72,
            CompetitionDefinitions.LA_LIGA.id to 79,
            CompetitionDefinitions.BUNDESLIGA.id to 78,
            CompetitionDefinitions.SERIE_A.id to 78,
            CompetitionDefinitions.LIGUE_1.id to 76,
            CompetitionDefinitions.BRASILEIRAO.id to 74,
            CompetitionDefinitions.MLS.id to 72,
        )
        for (definition in CompetitionDefinitions.LEAGUES) {
            val clubs = (0 until definition.expectedClubCount).map { index ->
                val clubId = ClubId(nextClubId++)
                clubStrength[clubId] =
                    leagueStrength.getValue(definition.id) + (index % 5) - 2
                clubId
            }
            leagueClubs[definition.id] = clubs
        }
        val english = leagueClubs
            .getValue(CompetitionDefinitions.CHAMPIONSHIP.id)[7]
        englishClub = english
        // Clube inglês forte e conhecido: força-base 74, reputação 78.
        clubStrength[english] = 74
        val brazilianClubs = leagueClubs
            .getValue(CompetitionDefinitions.BRASILEIRAO.id)
        val brazilian = brazilianClubs.first()
        brazilianClub = brazilian
        clubStrength[brazilian] = 78

        val lowerClubs = (0 until 28).map {
            val clubId = ClubId(nextClubId++)
            clubStrength[clubId] = 64
            clubId
        }
        estadualOnlyClub = lowerClubs.first()
        val estadualClubs = LinkedHashMap<CompetitionId, List<ClubId>>()
        var lowerCursor = 0
        for ((estadualIndex, definition) in
            CompetitionDefinitions.ESTADUAIS.withIndex()) {
            val fromBrasileirao = brazilianClubs.filterIndexed { index, _ ->
                index % CompetitionDefinitions.ESTADUAIS.size == estadualIndex
            }
            val needed = definition.expectedClubCount - fromBrasileirao.size
            estadualClubs[definition.id] =
                fromBrasileirao + lowerClubs.subList(lowerCursor, lowerCursor + needed)
            lowerCursor += needed
        }
        val allClubs = (leagueClubs.values.flatten() + lowerClubs).distinct()

        val positions = listOf(
            Position.GK, Position.GK,
            Position.RB, Position.CB, Position.CB, Position.CB, Position.LB,
            Position.DM, Position.CM, Position.CM, Position.CM, Position.AM,
            Position.RM, Position.LM, Position.RW, Position.LW,
            Position.ST, Position.ST,
        )
        val playerBases = LinkedHashMap<PlayerId, PlayerBase>()
        val contracts = LinkedHashMap<PlayerId, Int>()
        var nextPlayerId = 1L
        for (clubId in allClubs) {
            val strength = clubStrength.getValue(clubId)
            for ((index, position) in positions.withIndex()) {
                val playerId = PlayerId(nextPlayerId++)
                val overall = (strength + (index % 7) - 3).coerceIn(50, 92)
                val age = 20 + (index * 3 + clubId.value.toInt()) % 15
                val wage = (overall - 50).toLong() * (overall - 50) * 60L
                playerBases[playerId] = PlayerBase(
                    id = playerId,
                    name = "Jogador ${playerId.value}",
                    age = age,
                    nationalityCode = "BRA",
                    clubId = clubId,
                    primaryPosition = position,
                    overall = overall,
                    potential = minOf(92, overall + if (age <= 23) 5 else 1),
                    marketValueEur = (overall - 50).toLong() *
                        (overall - 50) * 20_000L,
                    weeklyWageEur = wage,
                    attributes = attributes(overall, position == Position.GK),
                )
                contracts[playerId] = 2028 + index % 3
            }
        }

        val countryByLeague = mapOf(
            CompetitionDefinitions.PREMIER_LEAGUE.id to "ENG",
            CompetitionDefinitions.CHAMPIONSHIP.id to "ENG",
            CompetitionDefinitions.LA_LIGA.id to "ESP",
            CompetitionDefinitions.BUNDESLIGA.id to "GER",
            CompetitionDefinitions.SERIE_A.id to "ITA",
            CompetitionDefinitions.LIGUE_1.id to "FRA",
            CompetitionDefinitions.BRASILEIRAO.id to "BRA",
            CompetitionDefinitions.MLS.id to "USA",
        )
        val leagueBases = CompetitionDefinitions.LEAGUES.associate { definition ->
            val leagueId = LeagueId(definition.id.value)
            leagueId to LeagueBase(
                id = leagueId,
                name = definition.name,
                countryCode = countryByLeague.getValue(definition.id),
                tier = if (definition.id == CompetitionDefinitions.CHAMPIONSHIP.id) {
                    2
                } else {
                    1
                },
                clubIds = leagueClubs.getValue(definition.id),
            )
        }
        val clubBases = allClubs.associateWith { clubId ->
            ClubBase(
                id = clubId,
                name = "Clube ${clubId.value}",
                shortName = "C${clubId.value}",
                leagueId = LeagueId(
                    leagueClubs.entries
                        .firstOrNull { clubId in it.value }?.key?.value
                        ?: CompetitionDefinitions.BRASILEIRAO.id.value,
                ),
                reputation = if (clubId == englishClub) {
                    78
                } else {
                    clubStrength.getValue(clubId)
                },
                primaryColorArgb = 0xFF204060.toInt(),
                secondaryColorArgb = 0xFFFFFFFF.toInt(),
                stadiumName = "Estádio ${clubId.value}",
                stadiumCapacity = 30_000,
            )
        }
        return CareerCreationInput(
            careerId = "carreira-teste",
            seed = 20261217L,
            startDate = GameDate(2026, 7, 1),
            leagueBases = leagueBases,
            clubBases = clubBases,
            playerBases = playerBases,
            leagueMemberships = leagueClubs,
            estadualMemberships = estadualClubs,
            mlsDivisionClubIds = leagueClubs
                .getValue(CompetitionDefinitions.MLS.id)
                .chunked(6),
            contractUntilSeasonYearByPlayer = contracts,
            initialFinanceByClub = mapOf(
                requireNotNull(englishClub) to ClubFinanceState(
                    transferBudgetEur = 12_000_000L,
                    wageBudgetWeeklyEur = 400_000L,
                    sponsorWeeklyIncomeEur = 300_000L,
                    ticketPriceEur = 25L,
                ),
            ),
            initialBalanceEurByClub = allClubs.associateWith { 80_000_000L },
        )
    }

    private fun attributes(value: Int, goalkeeper: Boolean): PlayerAttributes =
        PlayerAttributes(
            technical = TechnicalAttributes(
                finishing = value,
                passing = value,
                dribbling = value,
                tackling = value,
                heading = value,
                crossing = value,
                technique = value,
            ),
            physical = PhysicalAttributes(
                pace = value,
                stamina = value,
                strength = value,
                agility = value,
                jumping = value,
            ),
            mental = MentalAttributes(
                vision = value,
                positioning = value,
                composure = value,
                workRate = value,
                leadership = value,
                decisionMaking = value,
            ),
            goalkeeper = if (goalkeeper) {
                GoalkeeperAttributes(
                    reflexes = value,
                    handling = value,
                    aerialReach = value,
                    oneOnOne = value,
                    distribution = value,
                )
            } else {
                null
            },
        )
}
