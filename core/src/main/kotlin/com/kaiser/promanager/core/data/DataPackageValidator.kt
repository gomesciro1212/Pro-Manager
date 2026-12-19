package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.Position

/**
 * Calibração conservadora do balanceamento (documento-mestre §6), num só
 * lugar: teto 92, só 7 jogadores 90+, Messi 87/87, potencial 88+ raro e
 * 90+ quase nunca. Mudar calibração é mudar aqui, com o harness medindo
 * antes/depois — nunca número solto espalhado pelo validador/editor.
 */
object DataPackageCalibration {
    const val SUPPORTED_SCHEMA_VERSION: Int = 1

    const val SQUAD_MIN_SIZE: Int = 25
    const val SQUAD_MAX_SIZE: Int = 27

    const val MAX_OVERALL: Int = 92
    const val ELITE_OVERALL_THRESHOLD: Int = 90

    /** Exatamente este número de jogadores com overall >= 90 na base inteira. */
    const val ELITE_OVERALL_COUNT: Int = 7

    const val POTENTIAL_90_THRESHOLD: Int = 90
    const val MAX_POTENTIAL_90_COUNT: Int = 12
    const val POTENTIAL_88_THRESHOLD: Int = 88
    const val MAX_POTENTIAL_88_COUNT: Int = 45

    const val MESSI_PLAYER_ID: String = "mls_messi"
    const val MESSI_OVERALL: Int = 87
    const val MESSI_POTENTIAL: Int = 87

    /** Até esta idade, potencial abaixo do overall é erro de base. */
    const val POTENTIAL_RULE_MAX_AGE: Int = 30

    const val ATTRIBUTE_MIN: Int = 1
    const val ATTRIBUTE_MAX: Int = 99
    const val OVERALL_MIN: Int = 1
    const val OVERALL_MAX: Int = 99
    const val REPUTATION_MIN: Int = 1
    const val REPUTATION_MAX: Int = 100

    /** Faixas estruturais que as bases do núcleo exigem na conversão. */
    const val AGE_MIN: Int = 14
    const val AGE_MAX: Int = 60
    const val CLUB_SHORT_NAME_MAX_LENGTH: Int = 5
}

/**
 * Violação tipada de pacote. O validador devolve a lista completa — nunca
 * só a primeira — para a frente de dados corrigir tudo numa passada e para
 * o editor recusar edição mostrando exatamente o que quebrou.
 */
sealed interface DataPackageViolation {
    data class UnsupportedSchemaVersion(val found: Int, val supported: Int) : DataPackageViolation
    data class InvalidContentVersion(val found: Int) : DataPackageViolation
    data class BlankField(val path: String) : DataPackageViolation
    data class InvalidSeasonFormat(val season: String) : DataPackageViolation
    data class InvalidIdFormat(val kind: String, val id: String) : DataPackageViolation

    data class DuplicateLeagueId(val id: String) : DataPackageViolation
    data class DuplicateClubId(val id: String) : DataPackageViolation
    data class DuplicatePlayerId(val id: String) : DataPackageViolation

    /** Dois IDs string do mesmo tipo caem no mesmo ID numérico do núcleo. */
    data class NumericIdCollision(
        val kind: String,
        val firstId: String,
        val secondId: String,
        val numericId: Long,
    ) : DataPackageViolation

    /** Referência para entidade que não existe no pacote. */
    data class BrokenReference(val path: String, val referencedId: String) : DataPackageViolation

    /** Clube fora da lista da própria liga, ou listado em liga que não é a dele. */
    data class LeagueMembershipMismatch(
        val clubId: String,
        val clubLeagueId: String,
        val listedInLeagueId: String?,
    ) : DataPackageViolation

    data class DuplicateLeagueClubEntry(val leagueId: String, val clubId: String) : DataPackageViolation

    /** Elenco fora de 25..27 sem exceção declarada com o tamanho exato. */
    data class SquadSizeOutOfRange(
        val clubId: String,
        val size: Int,
        val exceptionSize: Int?,
    ) : DataPackageViolation

    data class DuplicateSquadException(val clubId: String) : DataPackageViolation
    data class SquadExceptionMissingReasonOrSource(val clubId: String) : DataPackageViolation

    data class DuplicateRetiredPlayerId(val id: String) : DataPackageViolation

    /** Aposentado que continua presente como jogador do pacote. */
    data class RetiredPlayerStillPresent(val id: String) : DataPackageViolation

    /** Campo fora da faixa estrutural (nome do campo, valor, faixa legível). */
    data class FieldOutOfRange(
        val path: String,
        val value: String,
        val expected: String,
    ) : DataPackageViolation

    data class InvalidColorFormat(val path: String, val value: String) : DataPackageViolation

    /** `extras` guardando chave conhecida: proveniência não pode sombrear campo. */
    data class ReservedKeyInExtras(val path: String, val key: String) : DataPackageViolation

    // ------------------------------------------------------------ calibração

    data class OverallAboveCap(val playerId: String, val overall: Int, val cap: Int) :
        DataPackageViolation

    data class EliteOverallCountMismatch(
        val found: Int,
        val expected: Int,
        val threshold: Int,
    ) : DataPackageViolation

    data class PotentialCountAboveLimit(
        val threshold: Int,
        val found: Int,
        val limit: Int,
    ) : DataPackageViolation

    data class MessiCalibrationMismatch(
        val overall: Int,
        val potential: Int,
        val expectedOverall: Int,
        val expectedPotential: Int,
    ) : DataPackageViolation

    data class PotentialBelowOverall(
        val playerId: String,
        val age: Int,
        val overall: Int,
        val potential: Int,
    ) : DataPackageViolation

    data class AttributeOutOfRange(
        val playerId: String,
        val attribute: String,
        val value: Int,
    ) : DataPackageViolation

    data class GoalkeeperWithoutBlock(val playerId: String) : DataPackageViolation
    data class OutfieldWithGoalkeeperBlock(val playerId: String) : DataPackageViolation

    data class SecondaryPositionConflict(val playerId: String, val detail: String) :
        DataPackageViolation
}

/**
 * Validador completo do pacote: estrutura, referências, elencos e
 * calibração. Não confere checksum (integridade do arquivo é do codec) e
 * não corrige nada em silêncio — dado ruim vira violação listada.
 *
 * Campo obrigatório ausente/tipo errado é cobrado antes, no decode
 * ([DataPackageCodec]), porque sem o campo nem registro existe para
 * validar; aqui entram os campos presentes mas inválidos (vazio, fora da
 * faixa, referência quebrada etc.).
 */
object DataPackageValidator {
    private val ID_PATTERN: Regex = Regex("[A-Za-z0-9._-]+")
    private val SEASON_PATTERN: Regex = Regex("(\\d{4})/(\\d{2})")
    private val COLOR_PATTERN: Regex = Regex("#[0-9A-Fa-f]{8}")

    private val PACKAGE_KEYS: Set<String> = setOf(
        "schemaVersion", "contentVersion", "packageId", "season", "changelog",
        "retiredPlayerIds", "squadExceptions", "leagues", "clubs", "players",
        "checksumSha256",
    )
    private val SQUAD_EXCEPTION_KEYS: Set<String> = setOf("clubId", "size", "reason", "source")
    private val LEAGUE_KEYS: Set<String> = setOf(
        "id", "name", "countryCode", "countryName", "tier", "totalRounds", "clubIds",
    )
    private val CLUB_KEYS: Set<String> = setOf(
        "id", "name", "shortName", "leagueId", "countryName", "reputation",
        "primaryColorArgb", "secondaryColorArgb", "stadiumName", "stadiumCapacity",
        "transferBudgetEur", "initialCashEur", "operatingCostWeeklyEur",
        "weeklyWageBudgetEur", "fanLoyalty",
        "academyLevel",
        "sponsorName", "sponsorWeeklyIncomeEur", "ticketPriceEur", "foundedYear",
        "conference",
    )
    private val PLAYER_KEYS: Set<String> = setOf(
        "id", "name", "shortName", "age", "nationality", "clubId", "primaryPosition",
        "secondaryPositions", "overall", "potential", "marketValueEur", "weeklyWageEur",
        "heightCm", "weightKg", "preferredFoot", "contractUntilSeasonYear",
        "contractYearsRemaining", "attributes",
    )
    private val ATTRIBUTES_KEYS: Set<String> = setOf("technical", "physical", "mental", "goalkeeper")
    private val TECHNICAL_KEYS: Set<String> = setOf(
        "finishing", "passing", "dribbling", "tackling", "heading", "crossing", "technique",
    )
    private val PHYSICAL_KEYS: Set<String> = setOf("pace", "stamina", "strength", "agility", "jumping")
    private val MENTAL_KEYS: Set<String> = setOf(
        "vision", "positioning", "composure", "workRate", "leadership", "decisionMaking",
    )
    private val GOALKEEPER_KEYS: Set<String> = setOf(
        "reflexes", "handling", "aerialReach", "oneOnOne", "distribution",
    )

    fun validate(dataPackage: DataPackage): List<DataPackageViolation> {
        val violations = mutableListOf<DataPackageViolation>()
        validateHeader(dataPackage, violations)
        validateLeagues(dataPackage, violations)
        validateClubs(dataPackage, violations)
        validatePlayers(dataPackage, violations)
        validateReferencesAndSquads(dataPackage, violations)
        validateCalibration(dataPackage, violations)
        return violations
    }

    fun isValid(dataPackage: DataPackage): Boolean = validate(dataPackage).isEmpty()

    // ---------------------------------------------------------------- header

    private fun validateHeader(
        dataPackage: DataPackage,
        violations: MutableList<DataPackageViolation>,
    ) {
        if (dataPackage.schemaVersion != DataPackageCalibration.SUPPORTED_SCHEMA_VERSION) {
            violations += DataPackageViolation.UnsupportedSchemaVersion(
                found = dataPackage.schemaVersion,
                supported = DataPackageCalibration.SUPPORTED_SCHEMA_VERSION,
            )
        }
        if (dataPackage.contentVersion < 1) {
            violations += DataPackageViolation.InvalidContentVersion(dataPackage.contentVersion)
        }
        if (dataPackage.packageId.isBlank()) {
            violations += DataPackageViolation.BlankField("packageId")
        }
        val seasonMatch = SEASON_PATTERN.matchEntire(dataPackage.season)
        if (seasonMatch == null) {
            violations += DataPackageViolation.InvalidSeasonFormat(dataPackage.season)
        } else {
            val startYear = seasonMatch.groupValues[1].toInt()
            val endYear = seasonMatch.groupValues[2].toInt()
            if (endYear != (startYear + 1) % 100) {
                violations += DataPackageViolation.InvalidSeasonFormat(dataPackage.season)
            }
        }
        dataPackage.changelog.forEachIndexed { index, entry ->
            if (entry.isBlank()) violations += DataPackageViolation.BlankField("changelog[$index]")
        }
        checkExtras("package", dataPackage.extras, PACKAGE_KEYS, violations)

        val retiredSeen = mutableSetOf<String>()
        for (retiredId in dataPackage.retiredPlayerIds) {
            if (retiredId.isBlank()) {
                violations += DataPackageViolation.BlankField("retiredPlayerIds")
            } else if (!ID_PATTERN.matches(retiredId)) {
                violations += DataPackageViolation.InvalidIdFormat("player", retiredId)
            }
            if (!retiredSeen.add(retiredId)) {
                violations += DataPackageViolation.DuplicateRetiredPlayerId(retiredId)
            }
        }
        val playerIds = dataPackage.players.map { it.id }.toSet()
        for (retiredId in dataPackage.retiredPlayerIds.distinct()) {
            if (retiredId in playerIds) {
                violations += DataPackageViolation.RetiredPlayerStillPresent(retiredId)
            }
        }
    }

    // ---------------------------------------------------------------- ligas

    private fun validateLeagues(
        dataPackage: DataPackage,
        violations: MutableList<DataPackageViolation>,
    ) {
        checkDuplicates(
            ids = dataPackage.leagues.map { it.id },
            violations = violations,
        ) { DataPackageViolation.DuplicateLeagueId(it) }
        checkNumericCollisions(
            kind = "league",
            ids = dataPackage.leagues.map { it.id },
            numeric = { DataIdMapping.leagueId(it).value },
            violations = violations,
        )
        for (league in dataPackage.leagues) {
            val path = "leagues[${league.id}]"
            checkId("league", league.id, violations)
            if (league.name.isBlank()) violations += DataPackageViolation.BlankField("$path.name")
            if (league.countryCode.isBlank()) {
                violations += DataPackageViolation.BlankField("$path.countryCode")
            }
            if (league.countryName.isBlank()) {
                violations += DataPackageViolation.BlankField("$path.countryName")
            }
            if (league.tier < 1) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.tier", league.tier.toString(), ">= 1",
                )
            }
            if (league.totalRounds < 1) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.totalRounds", league.totalRounds.toString(), ">= 1",
                )
            }
            val seenClubs = mutableSetOf<String>()
            for (clubId in league.clubIds) {
                if (!seenClubs.add(clubId)) {
                    violations += DataPackageViolation.DuplicateLeagueClubEntry(league.id, clubId)
                }
            }
            checkExtras(path, league.extras, LEAGUE_KEYS, violations)
        }
    }

    // ---------------------------------------------------------------- clubes

    private fun validateClubs(
        dataPackage: DataPackage,
        violations: MutableList<DataPackageViolation>,
    ) {
        checkDuplicates(
            ids = dataPackage.clubs.map { it.id },
            violations = violations,
        ) { DataPackageViolation.DuplicateClubId(it) }
        checkNumericCollisions(
            kind = "club",
            ids = dataPackage.clubs.map { it.id },
            numeric = { DataIdMapping.clubId(it).value },
            violations = violations,
        )
        for (club in dataPackage.clubs) {
            val path = "clubs[${club.id}]"
            checkId("club", club.id, violations)
            if (club.name.isBlank()) violations += DataPackageViolation.BlankField("$path.name")
            if (club.shortName.isBlank()) {
                violations += DataPackageViolation.BlankField("$path.shortName")
            } else if (club.shortName.length > DataPackageCalibration.CLUB_SHORT_NAME_MAX_LENGTH) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.shortName",
                    club.shortName,
                    "1..${DataPackageCalibration.CLUB_SHORT_NAME_MAX_LENGTH} caracteres",
                )
            }
            if (club.countryName.isBlank()) {
                violations += DataPackageViolation.BlankField("$path.countryName")
            }
            if (club.reputation !in
                DataPackageCalibration.REPUTATION_MIN..DataPackageCalibration.REPUTATION_MAX
            ) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.reputation",
                    club.reputation.toString(),
                    "${DataPackageCalibration.REPUTATION_MIN}..${DataPackageCalibration.REPUTATION_MAX}",
                )
            }
            if (!COLOR_PATTERN.matches(club.primaryColorArgb)) {
                violations += DataPackageViolation.InvalidColorFormat(
                    "$path.primaryColorArgb", club.primaryColorArgb,
                )
            }
            if (!COLOR_PATTERN.matches(club.secondaryColorArgb)) {
                violations += DataPackageViolation.InvalidColorFormat(
                    "$path.secondaryColorArgb", club.secondaryColorArgb,
                )
            }
            if (club.stadiumName != null && club.stadiumName.isBlank()) {
                violations += DataPackageViolation.BlankField("$path.stadiumName")
            }
            if (club.stadiumCapacity != null && club.stadiumCapacity <= 0) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.stadiumCapacity", club.stadiumCapacity.toString(), "> 0",
                )
            }
            checkNonNegative("$path.transferBudgetEur", club.transferBudgetEur, violations)
            checkNonNegative("$path.initialCashEur", club.initialCashEur, violations)
            checkNonNegative(
                "$path.operatingCostWeeklyEur", club.operatingCostWeeklyEur, violations,
            )
            checkNonNegative("$path.weeklyWageBudgetEur", club.weeklyWageBudgetEur, violations)
            checkNonNegative("$path.fanLoyalty", club.fanLoyalty.toLong(), violations)
            checkNonNegative("$path.academyLevel", club.academyLevel.toLong(), violations)
            if (club.sponsorName != null && club.sponsorName.isBlank()) {
                violations += DataPackageViolation.BlankField("$path.sponsorName")
            }
            checkNonNegative("$path.sponsorWeeklyIncomeEur", club.sponsorWeeklyIncomeEur, violations)
            checkNonNegative("$path.ticketPriceEur", club.ticketPriceEur, violations)
            if (club.foundedYear != null && club.foundedYear !in 1800..2100) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.foundedYear", club.foundedYear.toString(), "1800..2100",
                )
            }
            if (club.conference != null && club.conference.isBlank()) {
                violations += DataPackageViolation.BlankField("$path.conference")
            }
            checkExtras(path, club.extras, CLUB_KEYS, violations)
        }
    }

    // ------------------------------------------------------------- jogadores

    private fun validatePlayers(
        dataPackage: DataPackage,
        violations: MutableList<DataPackageViolation>,
    ) {
        checkDuplicates(
            ids = dataPackage.players.map { it.id },
            violations = violations,
        ) { DataPackageViolation.DuplicatePlayerId(it) }
        checkNumericCollisions(
            kind = "player",
            ids = dataPackage.players.map { it.id },
            numeric = { DataIdMapping.playerId(it).value },
            violations = violations,
        )
        for (player in dataPackage.players) {
            val path = "players[${player.id}]"
            checkId("player", player.id, violations)
            if (player.name.isBlank()) violations += DataPackageViolation.BlankField("$path.name")
            if (player.shortName.isBlank()) {
                violations += DataPackageViolation.BlankField("$path.shortName")
            }
            if (player.age !in DataPackageCalibration.AGE_MIN..DataPackageCalibration.AGE_MAX) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.age",
                    player.age.toString(),
                    "${DataPackageCalibration.AGE_MIN}..${DataPackageCalibration.AGE_MAX}",
                )
            }
            if (player.nationality.isBlank()) {
                violations += DataPackageViolation.BlankField("$path.nationality")
            }
            if (player.secondaryPositions.size != player.secondaryPositions.distinct().size) {
                violations += DataPackageViolation.SecondaryPositionConflict(
                    player.id, "posição secundária duplicada",
                )
            }
            if (player.primaryPosition in player.secondaryPositions) {
                violations += DataPackageViolation.SecondaryPositionConflict(
                    player.id, "posição primária repetida nas secundárias",
                )
            }
            if (player.overall !in
                DataPackageCalibration.OVERALL_MIN..DataPackageCalibration.OVERALL_MAX
            ) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.overall",
                    player.overall.toString(),
                    "${DataPackageCalibration.OVERALL_MIN}..${DataPackageCalibration.OVERALL_MAX}",
                )
            }
            if (player.potential !in
                DataPackageCalibration.OVERALL_MIN..DataPackageCalibration.OVERALL_MAX
            ) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.potential",
                    player.potential.toString(),
                    "${DataPackageCalibration.OVERALL_MIN}..${DataPackageCalibration.OVERALL_MAX}",
                )
            }
            checkNonNegative("$path.marketValueEur", player.marketValueEur, violations)
            checkNonNegative("$path.weeklyWageEur", player.weeklyWageEur, violations)
            if (player.heightCm <= 0) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.heightCm", player.heightCm.toString(), "> 0",
                )
            }
            if (player.weightKg <= 0) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.weightKg", player.weightKg.toString(), "> 0",
                )
            }
            if (player.contractUntilSeasonYear !in 2000..2100) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.contractUntilSeasonYear",
                    player.contractUntilSeasonYear.toString(),
                    "2000..2100",
                )
            }
            if (player.contractYearsRemaining < 0) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.contractYearsRemaining",
                    player.contractYearsRemaining.toString(),
                    ">= 0",
                )
            }
            validateAttributes(player, violations)
            checkExtras(path, player.extras, PLAYER_KEYS, violations)
        }
    }

    private fun validateAttributes(
        player: PlayerRecord,
        violations: MutableList<DataPackageViolation>,
    ) {
        val attributes = player.attributes
        val named = mutableListOf<Pair<String, Int>>()
        named += "technical.finishing" to attributes.technical.finishing
        named += "technical.passing" to attributes.technical.passing
        named += "technical.dribbling" to attributes.technical.dribbling
        named += "technical.tackling" to attributes.technical.tackling
        named += "technical.heading" to attributes.technical.heading
        named += "technical.crossing" to attributes.technical.crossing
        named += "technical.technique" to attributes.technical.technique
        named += "physical.pace" to attributes.physical.pace
        named += "physical.stamina" to attributes.physical.stamina
        named += "physical.strength" to attributes.physical.strength
        named += "physical.agility" to attributes.physical.agility
        named += "physical.jumping" to attributes.physical.jumping
        named += "mental.vision" to attributes.mental.vision
        named += "mental.positioning" to attributes.mental.positioning
        named += "mental.composure" to attributes.mental.composure
        named += "mental.workRate" to attributes.mental.workRate
        named += "mental.leadership" to attributes.mental.leadership
        named += "mental.decisionMaking" to attributes.mental.decisionMaking
        attributes.goalkeeper?.let { gk ->
            named += "goalkeeper.reflexes" to gk.reflexes
            named += "goalkeeper.handling" to gk.handling
            named += "goalkeeper.aerialReach" to gk.aerialReach
            named += "goalkeeper.oneOnOne" to gk.oneOnOne
            named += "goalkeeper.distribution" to gk.distribution
        }
        for ((name, value) in named) {
            if (value !in DataPackageCalibration.ATTRIBUTE_MIN..DataPackageCalibration.ATTRIBUTE_MAX) {
                violations += DataPackageViolation.AttributeOutOfRange(player.id, name, value)
            }
        }
        if (player.primaryPosition == Position.GK && attributes.goalkeeper == null) {
            violations += DataPackageViolation.GoalkeeperWithoutBlock(player.id)
        }
        if (player.primaryPosition != Position.GK && attributes.goalkeeper != null) {
            violations += DataPackageViolation.OutfieldWithGoalkeeperBlock(player.id)
        }
        val path = "players[${player.id}].attributes"
        checkExtras(path, attributes.extras, ATTRIBUTES_KEYS, violations)
        checkExtras("$path.technical", attributes.technical.extras, TECHNICAL_KEYS, violations)
        checkExtras("$path.physical", attributes.physical.extras, PHYSICAL_KEYS, violations)
        checkExtras("$path.mental", attributes.mental.extras, MENTAL_KEYS, violations)
        attributes.goalkeeper?.let { gk ->
            checkExtras("$path.goalkeeper", gk.extras, GOALKEEPER_KEYS, violations)
        }
    }

    // ---------------------------------------------- referências e elencos

    private fun validateReferencesAndSquads(
        dataPackage: DataPackage,
        violations: MutableList<DataPackageViolation>,
    ) {
        val leagueIds = dataPackage.leagues.map { it.id }.toSet()
        val clubIds = dataPackage.clubs.map { it.id }.toSet()

        for (league in dataPackage.leagues) {
            for (clubId in league.clubIds.distinct()) {
                if (clubId !in clubIds) {
                    violations += DataPackageViolation.BrokenReference(
                        "leagues[${league.id}].clubIds", clubId,
                    )
                }
            }
        }

        // Clube listado em cada liga (para conferir os dois sentidos).
        val listedIn = mutableMapOf<String, MutableList<String>>()
        for (league in dataPackage.leagues) {
            for (clubId in league.clubIds.distinct()) {
                listedIn.getOrPut(clubId) { mutableListOf() } += league.id
            }
        }
        for (club in dataPackage.clubs) {
            if (club.leagueId !in leagueIds) {
                violations += DataPackageViolation.BrokenReference(
                    "clubs[${club.id}].leagueId", club.leagueId,
                )
                continue
            }
            val listings = listedIn[club.id].orEmpty()
            if (club.leagueId !in listings) {
                violations += DataPackageViolation.LeagueMembershipMismatch(
                    clubId = club.id,
                    clubLeagueId = club.leagueId,
                    listedInLeagueId = listings.firstOrNull(),
                )
            }
            for (leagueId in listings) {
                if (leagueId != club.leagueId) {
                    violations += DataPackageViolation.LeagueMembershipMismatch(
                        clubId = club.id,
                        clubLeagueId = club.leagueId,
                        listedInLeagueId = leagueId,
                    )
                }
            }
        }

        for (player in dataPackage.players) {
            val clubId = player.clubId ?: continue
            if (clubId !in clubIds) {
                violations += DataPackageViolation.BrokenReference(
                    "players[${player.id}].clubId", clubId,
                )
            }
        }

        val exceptionByClub = mutableMapOf<String, SquadExceptionRecord>()
        for (exception in dataPackage.squadExceptions) {
            val path = "squadExceptions[${exception.clubId}]"
            if (exception.clubId !in clubIds) {
                violations += DataPackageViolation.BrokenReference(path, exception.clubId)
            }
            if (exceptionByClub.put(exception.clubId, exception) != null) {
                violations += DataPackageViolation.DuplicateSquadException(exception.clubId)
            }
            if (exception.reason.isBlank() || exception.source.isBlank()) {
                violations += DataPackageViolation.SquadExceptionMissingReasonOrSource(
                    exception.clubId,
                )
            }
            if (exception.size < 0) {
                violations += DataPackageViolation.FieldOutOfRange(
                    "$path.size", exception.size.toString(), ">= 0",
                )
            }
            checkExtras(path, exception.extras, SQUAD_EXCEPTION_KEYS, violations)
        }

        val squadSizes = dataPackage.squadSizes()
        for (club in dataPackage.clubs) {
            val size = squadSizes[club.id] ?: 0
            val exception = exceptionByClub[club.id]
            val inRange = size in
                DataPackageCalibration.SQUAD_MIN_SIZE..DataPackageCalibration.SQUAD_MAX_SIZE
            val coveredByException = exception != null && exception.size == size
            if (!inRange && !coveredByException) {
                violations += DataPackageViolation.SquadSizeOutOfRange(
                    clubId = club.id,
                    size = size,
                    exceptionSize = exception?.size,
                )
            }
        }
    }

    // ------------------------------------------------------------ calibração

    private fun validateCalibration(
        dataPackage: DataPackage,
        violations: MutableList<DataPackageViolation>,
    ) {
        var eliteCount = 0
        var potential90Count = 0
        var potential88Count = 0
        for (player in dataPackage.players) {
            if (player.overall > DataPackageCalibration.MAX_OVERALL) {
                violations += DataPackageViolation.OverallAboveCap(
                    playerId = player.id,
                    overall = player.overall,
                    cap = DataPackageCalibration.MAX_OVERALL,
                )
            }
            if (player.overall >= DataPackageCalibration.ELITE_OVERALL_THRESHOLD) eliteCount++
            if (player.potential >= DataPackageCalibration.POTENTIAL_90_THRESHOLD) {
                potential90Count++
            }
            if (player.potential >= DataPackageCalibration.POTENTIAL_88_THRESHOLD) {
                potential88Count++
            }
            if (player.age <= DataPackageCalibration.POTENTIAL_RULE_MAX_AGE &&
                player.potential < player.overall
            ) {
                violations += DataPackageViolation.PotentialBelowOverall(
                    playerId = player.id,
                    age = player.age,
                    overall = player.overall,
                    potential = player.potential,
                )
            }
            if (player.id == DataPackageCalibration.MESSI_PLAYER_ID &&
                (player.overall != DataPackageCalibration.MESSI_OVERALL ||
                    player.potential != DataPackageCalibration.MESSI_POTENTIAL)
            ) {
                violations += DataPackageViolation.MessiCalibrationMismatch(
                    overall = player.overall,
                    potential = player.potential,
                    expectedOverall = DataPackageCalibration.MESSI_OVERALL,
                    expectedPotential = DataPackageCalibration.MESSI_POTENTIAL,
                )
            }
        }
        if (eliteCount != DataPackageCalibration.ELITE_OVERALL_COUNT) {
            violations += DataPackageViolation.EliteOverallCountMismatch(
                found = eliteCount,
                expected = DataPackageCalibration.ELITE_OVERALL_COUNT,
                threshold = DataPackageCalibration.ELITE_OVERALL_THRESHOLD,
            )
        }
        if (potential90Count > DataPackageCalibration.MAX_POTENTIAL_90_COUNT) {
            violations += DataPackageViolation.PotentialCountAboveLimit(
                threshold = DataPackageCalibration.POTENTIAL_90_THRESHOLD,
                found = potential90Count,
                limit = DataPackageCalibration.MAX_POTENTIAL_90_COUNT,
            )
        }
        if (potential88Count > DataPackageCalibration.MAX_POTENTIAL_88_COUNT) {
            violations += DataPackageViolation.PotentialCountAboveLimit(
                threshold = DataPackageCalibration.POTENTIAL_88_THRESHOLD,
                found = potential88Count,
                limit = DataPackageCalibration.MAX_POTENTIAL_88_COUNT,
            )
        }
    }

    // --------------------------------------------------------------- helpers

    private fun checkId(
        kind: String,
        id: String,
        violations: MutableList<DataPackageViolation>,
    ) {
        if (id.isBlank() || !ID_PATTERN.matches(id)) {
            violations += DataPackageViolation.InvalidIdFormat(kind, id)
        }
    }

    private fun checkDuplicates(
        ids: List<String>,
        violations: MutableList<DataPackageViolation>,
        violation: (String) -> DataPackageViolation,
    ) {
        val seen = mutableSetOf<String>()
        val reported = mutableSetOf<String>()
        for (id in ids) {
            if (!seen.add(id) && reported.add(id)) {
                violations += violation(id)
            }
        }
    }

    private fun checkNumericCollisions(
        kind: String,
        ids: List<String>,
        numeric: (String) -> Long,
        violations: MutableList<DataPackageViolation>,
    ) {
        val byNumeric = mutableMapOf<Long, String>()
        for (id in ids.distinct()) {
            val value = numeric(id)
            val previous = byNumeric.put(value, id)
            if (previous != null) {
                violations += DataPackageViolation.NumericIdCollision(
                    kind = kind,
                    firstId = previous,
                    secondId = id,
                    numericId = value,
                )
            }
        }
    }

    private fun checkNonNegative(
        path: String,
        value: Long,
        violations: MutableList<DataPackageViolation>,
    ) {
        if (value < 0L) {
            violations += DataPackageViolation.FieldOutOfRange(path, value.toString(), ">= 0")
        }
    }

    private fun checkExtras(
        path: String,
        extras: Map<String, JsonValue>,
        knownKeys: Set<String>,
        violations: MutableList<DataPackageViolation>,
    ) {
        for (key in extras.keys.sorted()) {
            if (key in knownKeys) {
                violations += DataPackageViolation.ReservedKeyInExtras(path, key)
            }
        }
    }
}
