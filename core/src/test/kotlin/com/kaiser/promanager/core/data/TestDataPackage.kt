package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.Position

/**
 * Fixture pequena construída em código: pacote válido de verdade (elencos
 * 25..27, exatamente 7 jogadores 90+, Messi 87/87, potenciais dentro dos
 * tetos) sem depender do arquivo real da base.
 */
object TestDataPackage {
    fun validPackage(alphaSquadSize: Int = 25, betaSquadSize: Int = 25): DataPackage {
        val players = mutableListOf<PlayerRecord>()
        players += clubPlayers("alpha", alphaSquadSize, eliteOveralls = listOf(92, 91, 90, 90))
        players += clubPlayers("beta", betaSquadSize, eliteOveralls = listOf(92, 91, 90))
        // Messi entra no alpha substituindo um jogador comum (elenco igual).
        val messiIndex = players.indexOfFirst { it.clubId == "alpha" && it.overall == 70 }
        players[messiIndex] = messi()
        val dataPackage = DataPackage(
            schemaVersion = 1,
            contentVersion = 1,
            packageId = "pro-manager-base",
            season = "2026/27",
            changelog = listOf("base inicial"),
            retiredPlayerIds = emptyList(),
            squadExceptions = emptyList(),
            leagues = listOf(
                LeagueRecord(
                    id = "liga_teste",
                    name = "Liga Teste",
                    countryCode = "BRA",
                    countryName = "Brasil",
                    tier = 1,
                    totalRounds = 38,
                    clubIds = listOf("alpha", "beta"),
                ),
            ),
            clubs = listOf(club("alpha", "ALP"), club("beta", "BET")),
            players = players,
            checksumSha256 = "",
        )
        return DataPackageCodec.withRecomputedChecksum(dataPackage)
    }

    fun club(id: String, shortName: String, leagueId: String = "liga_teste"): ClubRecord =
        ClubRecord(
            id = id,
            name = "Clube $id",
            shortName = shortName,
            leagueId = leagueId,
            countryName = "Brasil",
            reputation = 75,
            primaryColorArgb = "#FF112233",
            secondaryColorArgb = "#FFFFFFFF",
            stadiumName = "Arena $id",
            stadiumCapacity = 30_000,
            transferBudgetEur = 20_000_000L,
            initialCashEur = 24_000_000L,
            operatingCostWeeklyEur = 45_000L,
            weeklyWageBudgetEur = 900_000L,
            fanLoyalty = 70,
            academyLevel = 3,
            sponsorName = "Patrocinador $id",
            sponsorWeeklyIncomeEur = 100_000L,
            ticketPriceEur = 40L,
            foundedYear = 1950,
            conference = null,
        )

    fun player(
        id: String,
        clubId: String?,
        overall: Int = 70,
        potential: Int = 75,
        age: Int = 25,
        primaryPosition: Position = Position.CM,
    ): PlayerRecord = PlayerRecord(
        id = id,
        name = "Jogador $id",
        shortName = id,
        age = age,
        nationality = "BRA",
        clubId = clubId,
        primaryPosition = primaryPosition,
        secondaryPositions = emptyList(),
        overall = overall,
        potential = potential,
        marketValueEur = 5_000_000L,
        weeklyWageEur = 20_000L,
        heightCm = 180,
        weightKg = 75,
        preferredFoot = PreferredFoot.RIGHT,
        contractUntilSeasonYear = 2029,
        contractYearsRemaining = 3,
        attributes = attributes(goalkeeper = primaryPosition == Position.GK),
    )

    fun attributes(goalkeeper: Boolean): PlayerAttributesRecord = PlayerAttributesRecord(
        technical = TechnicalAttributesRecord(60, 60, 60, 60, 60, 60, 60),
        physical = PhysicalAttributesRecord(60, 60, 60, 60, 60),
        mental = MentalAttributesRecord(60, 60, 60, 60, 60, 60),
        goalkeeper = if (goalkeeper) {
            GoalkeeperAttributesRecord(60, 60, 60, 60, 60)
        } else {
            null
        },
    )

    private fun messi(): PlayerRecord = player(
        id = "mls_messi",
        clubId = "alpha",
        overall = 87,
        potential = 87,
        age = 38,
        primaryPosition = Position.CF,
    ).copy(name = "Lionel Messi", shortName = "Messi", nationality = "ARG")

    private fun clubPlayers(
        clubId: String,
        squadSize: Int,
        eliteOveralls: List<Int>,
    ): List<PlayerRecord> {
        val players = mutableListOf<PlayerRecord>()
        for (index in 1..squadSize) {
            val id = "${clubId}_p${index.toString().padStart(2, '0')}"
            players += when {
                index == 1 -> player(
                    id = id,
                    clubId = clubId,
                    overall = eliteOveralls[0],
                    potential = eliteOveralls[0],
                    age = 27,
                    primaryPosition = Position.GK,
                )
                index - 1 < eliteOveralls.size -> player(
                    id = id,
                    clubId = clubId,
                    overall = eliteOveralls[index - 1],
                    potential = eliteOveralls[index - 1],
                    age = 27,
                    primaryPosition = Position.ST,
                )
                // Alguns potenciais 88 (dentro do teto de 45), sem passar de 12 em 90+.
                index in 6..10 -> player(
                    id = id,
                    clubId = clubId,
                    overall = 80,
                    potential = 88,
                    age = 22,
                )
                else -> player(id = id, clubId = clubId)
            }
        }
        return players
    }
}
