package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.Position

/**
 * Erro tipado de leitura do pacote. Dado ruim vira isto, nunca exceção e
 * nunca correção silenciosa: campo obrigatório ausente ou com tipo errado
 * é recusado nomeando o caminho (`players[12].overall`).
 */
sealed interface DataPackageError {
    /** JSON ilegível, fora dos limites do parser ou com chave duplicada. */
    data class MalformedJson(val detail: String, val position: Int) : DataPackageError

    object RootNotObject : DataPackageError

    data class MissingField(val path: String) : DataPackageError

    data class WrongType(val path: String, val expected: String, val found: String) :
        DataPackageError

    /** String legível, mas fora do conjunto fechado do esquema (posição/pé). */
    data class InvalidEnumValue(val path: String, val value: String) : DataPackageError

    data class UnsupportedSchemaVersion(val found: Int, val supported: Int) : DataPackageError

    /** Checksum declarado diverge do JSON canônico sem o campo de checksum. */
    data class ChecksumMismatch(val declared: String, val computed: String) : DataPackageError
}

sealed interface DataPackageDecodeResult {
    data class Success(val dataPackage: DataPackage) : DataPackageDecodeResult

    /** Todas as violações de leitura encontradas, não só a primeira. */
    data class Failure(val errors: List<DataPackageError>) : DataPackageDecodeResult
}

/**
 * Codec JSON do pacote de dados, sem dependência externa.
 *
 * Contrato de leitura (o esquema que a frente de dados gera):
 * - campo conhecido obrigatório ausente ou com tipo errado = erro tipado,
 *   coletado com todos os outros erros do arquivo;
 * - campo desconhecido dentro de registro é proveniência: preservado em
 *   `extras`, sem interpretação, e volta no encode;
 * - campo anulável do esquema (`stadiumName`, `clubId`, bloco de goleiro
 *   etc.) aceita `null` ou ausência, que significam a mesma coisa — nenhum
 *   valor é inventado;
 * - `checksumSha256` é conferido sobre o JSON canônico do arquivo sem esse
 *   campo (chaves ordenadas, separadores compactos, UTF-8, SHA-256 hex
 *   minúsculo), incluindo os extras de proveniência.
 *
 * Encode é determinístico e sempre grava o checksum recalculado do
 * conteúdo: `decode(encode(p)) == p` para pacote com checksum em dia
 * ([withRecomputedChecksum]); pacote com checksum velho codifica com o
 * checksum certo e decodifica com ele corrigido, conteúdo intacto.
 *
 * Decode valida estrutura e integridade; conteúdo (referências, elencos,
 * calibração) é do [DataPackageValidator], aplicado no carregamento e no
 * editor. Um pacote pode decodificar e ainda assim ser recusado ao carregar.
 */
object DataPackageCodec {
    private const val CHECKSUM_FIELD: String = "checksumSha256"

    // ---------------------------------------------------------------- encode

    /** Checksum que o conteúdo atual do pacote deveria declarar. */
    fun checksumOf(dataPackage: DataPackage): String =
        Sha256.hexDigestUtf8(JsonCodec.writeCanonical(packageToJson(dataPackage, checksum = null)))

    /** Cópia do pacote com [DataPackage.checksumSha256] recalculado. */
    fun withRecomputedChecksum(dataPackage: DataPackage): DataPackage =
        dataPackage.copy(checksumSha256 = checksumOf(dataPackage))

    /** JSON canônico completo, com checksum recalculado. */
    fun encode(dataPackage: DataPackage): String {
        val checksum = checksumOf(dataPackage)
        return JsonCodec.writeCanonical(packageToJson(dataPackage, checksum = checksum))
    }

    private fun packageToJson(dataPackage: DataPackage, checksum: String?): JsonValue.JsonObject {
        val fields = LinkedHashMap<String, JsonValue>()
        fields.putAll(dataPackage.extras)
        fields["schemaVersion"] = number(dataPackage.schemaVersion)
        fields["contentVersion"] = number(dataPackage.contentVersion)
        fields["packageId"] = JsonValue.JsonString(dataPackage.packageId)
        fields["season"] = JsonValue.JsonString(dataPackage.season)
        fields["changelog"] = stringArray(dataPackage.changelog)
        fields["retiredPlayerIds"] = stringArray(dataPackage.retiredPlayerIds)
        fields["squadExceptions"] = JsonValue.JsonArray(
            dataPackage.squadExceptions.map { squadExceptionToJson(it) },
        )
        fields["leagues"] = JsonValue.JsonArray(dataPackage.leagues.map { leagueToJson(it) })
        fields["clubs"] = JsonValue.JsonArray(dataPackage.clubs.map { clubToJson(it) })
        fields["players"] = JsonValue.JsonArray(dataPackage.players.map { playerToJson(it) })
        if (checksum != null) fields[CHECKSUM_FIELD] = JsonValue.JsonString(checksum)
        return JsonValue.JsonObject(fields)
    }

    private fun squadExceptionToJson(exception: SquadExceptionRecord): JsonValue {
        val fields = LinkedHashMap<String, JsonValue>()
        fields.putAll(exception.extras)
        fields["clubId"] = JsonValue.JsonString(exception.clubId)
        fields["size"] = number(exception.size)
        fields["reason"] = JsonValue.JsonString(exception.reason)
        fields["source"] = JsonValue.JsonString(exception.source)
        return JsonValue.JsonObject(fields)
    }

    private fun leagueToJson(league: LeagueRecord): JsonValue {
        val fields = LinkedHashMap<String, JsonValue>()
        fields.putAll(league.extras)
        fields["id"] = JsonValue.JsonString(league.id)
        fields["name"] = JsonValue.JsonString(league.name)
        fields["countryCode"] = JsonValue.JsonString(league.countryCode)
        fields["countryName"] = JsonValue.JsonString(league.countryName)
        fields["tier"] = number(league.tier)
        fields["totalRounds"] = number(league.totalRounds)
        fields["clubIds"] = stringArray(league.clubIds)
        return JsonValue.JsonObject(fields)
    }

    private fun clubToJson(club: ClubRecord): JsonValue {
        val fields = LinkedHashMap<String, JsonValue>()
        fields.putAll(club.extras)
        fields["id"] = JsonValue.JsonString(club.id)
        fields["name"] = JsonValue.JsonString(club.name)
        fields["shortName"] = JsonValue.JsonString(club.shortName)
        fields["leagueId"] = JsonValue.JsonString(club.leagueId)
        fields["countryName"] = JsonValue.JsonString(club.countryName)
        fields["reputation"] = number(club.reputation)
        fields["primaryColorArgb"] = JsonValue.JsonString(club.primaryColorArgb)
        fields["secondaryColorArgb"] = JsonValue.JsonString(club.secondaryColorArgb)
        fields["stadiumName"] = nullableString(club.stadiumName)
        fields["stadiumCapacity"] = nullableNumber(club.stadiumCapacity)
        fields["transferBudgetEur"] = number(club.transferBudgetEur)
        fields["initialCashEur"] = number(club.initialCashEur)
        fields["operatingCostWeeklyEur"] = number(club.operatingCostWeeklyEur)
        fields["weeklyWageBudgetEur"] = number(club.weeklyWageBudgetEur)
        fields["fanLoyalty"] = number(club.fanLoyalty)
        fields["academyLevel"] = number(club.academyLevel)
        fields["sponsorName"] = nullableString(club.sponsorName)
        fields["sponsorWeeklyIncomeEur"] = number(club.sponsorWeeklyIncomeEur)
        fields["ticketPriceEur"] = number(club.ticketPriceEur)
        fields["foundedYear"] = nullableNumber(club.foundedYear)
        fields["conference"] = nullableString(club.conference)
        return JsonValue.JsonObject(fields)
    }

    private fun playerToJson(player: PlayerRecord): JsonValue {
        val fields = LinkedHashMap<String, JsonValue>()
        fields.putAll(player.extras)
        fields["id"] = JsonValue.JsonString(player.id)
        fields["name"] = JsonValue.JsonString(player.name)
        fields["shortName"] = JsonValue.JsonString(player.shortName)
        fields["age"] = number(player.age)
        fields["nationality"] = JsonValue.JsonString(player.nationality)
        fields["clubId"] = nullableString(player.clubId)
        fields["primaryPosition"] = JsonValue.JsonString(player.primaryPosition.name)
        fields["secondaryPositions"] = stringArray(player.secondaryPositions.map { it.name })
        fields["overall"] = number(player.overall)
        fields["potential"] = number(player.potential)
        fields["marketValueEur"] = number(player.marketValueEur)
        fields["weeklyWageEur"] = number(player.weeklyWageEur)
        fields["heightCm"] = number(player.heightCm)
        fields["weightKg"] = number(player.weightKg)
        fields["preferredFoot"] = JsonValue.JsonString(player.preferredFoot.name)
        fields["contractUntilSeasonYear"] = number(player.contractUntilSeasonYear)
        fields["contractYearsRemaining"] = number(player.contractYearsRemaining)
        fields["attributes"] = attributesToJson(player.attributes)
        return JsonValue.JsonObject(fields)
    }

    private fun attributesToJson(attributes: PlayerAttributesRecord): JsonValue {
        val fields = LinkedHashMap<String, JsonValue>()
        fields.putAll(attributes.extras)

        val technical = LinkedHashMap<String, JsonValue>()
        technical.putAll(attributes.technical.extras)
        technical["finishing"] = number(attributes.technical.finishing)
        technical["passing"] = number(attributes.technical.passing)
        technical["dribbling"] = number(attributes.technical.dribbling)
        technical["tackling"] = number(attributes.technical.tackling)
        technical["heading"] = number(attributes.technical.heading)
        technical["crossing"] = number(attributes.technical.crossing)
        technical["technique"] = number(attributes.technical.technique)
        fields["technical"] = JsonValue.JsonObject(technical)

        val physical = LinkedHashMap<String, JsonValue>()
        physical.putAll(attributes.physical.extras)
        physical["pace"] = number(attributes.physical.pace)
        physical["stamina"] = number(attributes.physical.stamina)
        physical["strength"] = number(attributes.physical.strength)
        physical["agility"] = number(attributes.physical.agility)
        physical["jumping"] = number(attributes.physical.jumping)
        fields["physical"] = JsonValue.JsonObject(physical)

        val mental = LinkedHashMap<String, JsonValue>()
        mental.putAll(attributes.mental.extras)
        mental["vision"] = number(attributes.mental.vision)
        mental["positioning"] = number(attributes.mental.positioning)
        mental["composure"] = number(attributes.mental.composure)
        mental["workRate"] = number(attributes.mental.workRate)
        mental["leadership"] = number(attributes.mental.leadership)
        mental["decisionMaking"] = number(attributes.mental.decisionMaking)
        fields["mental"] = JsonValue.JsonObject(mental)

        val goalkeeper = attributes.goalkeeper
        fields["goalkeeper"] = if (goalkeeper == null) {
            JsonValue.JsonNull
        } else {
            val gk = LinkedHashMap<String, JsonValue>()
            gk.putAll(goalkeeper.extras)
            gk["reflexes"] = number(goalkeeper.reflexes)
            gk["handling"] = number(goalkeeper.handling)
            gk["aerialReach"] = number(goalkeeper.aerialReach)
            gk["oneOnOne"] = number(goalkeeper.oneOnOne)
            gk["distribution"] = number(goalkeeper.distribution)
            JsonValue.JsonObject(gk)
        }
        return JsonValue.JsonObject(fields)
    }

    private fun number(value: Int): JsonValue = JsonValue.JsonNumber(value.toString())

    private fun number(value: Long): JsonValue = JsonValue.JsonNumber(value.toString())

    private fun nullableNumber(value: Int?): JsonValue =
        if (value == null) JsonValue.JsonNull else number(value)

    private fun nullableString(value: String?): JsonValue =
        if (value == null) JsonValue.JsonNull else JsonValue.JsonString(value)

    private fun stringArray(values: List<String>): JsonValue =
        JsonValue.JsonArray(values.map { JsonValue.JsonString(it) })

    // ---------------------------------------------------------------- decode

    fun decode(text: String): DataPackageDecodeResult {
        val parsed = when (val result = JsonCodec.parse(text)) {
            is JsonCodec.JsonParseResult.Success -> result.value
            is JsonCodec.JsonParseResult.Failure -> return DataPackageDecodeResult.Failure(
                listOf(DataPackageError.MalformedJson(result.detail, result.position)),
            )
        }
        if (parsed !is JsonValue.JsonObject) {
            return DataPackageDecodeResult.Failure(listOf(DataPackageError.RootNotObject))
        }

        val errors = mutableListOf<DataPackageError>()

        // Integridade primeiro: checksum sobre o arquivo como veio (sem o
        // campo), incluindo extras que o modelo não interpreta.
        val declaredChecksum = when (val raw = parsed.fields[CHECKSUM_FIELD]) {
            null -> {
                errors += DataPackageError.MissingField(CHECKSUM_FIELD)
                null
            }
            is JsonValue.JsonString -> raw.value
            else -> {
                errors += DataPackageError.WrongType(CHECKSUM_FIELD, "string", typeName(raw))
                null
            }
        }
        if (declaredChecksum != null) {
            val withoutChecksum = JsonValue.JsonObject(parsed.fields - CHECKSUM_FIELD)
            val computed = Sha256.hexDigestUtf8(JsonCodec.writeCanonical(withoutChecksum))
            if (declaredChecksum != computed) {
                errors += DataPackageError.ChecksumMismatch(
                    declared = declaredChecksum,
                    computed = computed,
                )
            }
        }

        // Schema desconhecido: o layout pode ser outro; não tentamos ler
        // campo a campo um formato que não conhecemos.
        val schemaRaw = parsed.fields["schemaVersion"]
        val schemaVersion = (schemaRaw as? JsonValue.JsonNumber)?.toLongOrNull()
        if (schemaVersion != null &&
            schemaVersion != DataPackageCalibration.SUPPORTED_SCHEMA_VERSION.toLong()
        ) {
            errors += DataPackageError.UnsupportedSchemaVersion(
                found = schemaVersion.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
                supported = DataPackageCalibration.SUPPORTED_SCHEMA_VERSION,
            )
            return DataPackageDecodeResult.Failure(errors)
        }

        val reader = FieldReader(parsed, path = "", errors = errors)
        val dataPackage = DataPackage(
            schemaVersion = reader.requiredInt("schemaVersion"),
            contentVersion = reader.requiredInt("contentVersion"),
            packageId = reader.requiredString("packageId"),
            season = reader.requiredString("season"),
            changelog = reader.requiredStringList("changelog"),
            retiredPlayerIds = reader.requiredStringList("retiredPlayerIds"),
            squadExceptions = reader.requiredObjectList("squadExceptions") { item, path ->
                readSquadException(item, path, errors)
            },
            leagues = reader.requiredObjectList("leagues") { item, path ->
                readLeague(item, path, errors)
            },
            clubs = reader.requiredObjectList("clubs") { item, path ->
                readClub(item, path, errors)
            },
            players = reader.requiredObjectList("players") { item, path ->
                readPlayer(item, path, errors)
            },
            checksumSha256 = declaredChecksum ?: "",
            extras = reader.extras(),
        )
        return if (errors.isEmpty()) {
            DataPackageDecodeResult.Success(dataPackage)
        } else {
            DataPackageDecodeResult.Failure(errors)
        }
    }

    private fun readSquadException(
        obj: JsonValue.JsonObject,
        path: String,
        errors: MutableList<DataPackageError>,
    ): SquadExceptionRecord {
        val reader = FieldReader(obj, path, errors)
        return SquadExceptionRecord(
            clubId = reader.requiredString("clubId"),
            size = reader.requiredInt("size"),
            reason = reader.requiredString("reason"),
            source = reader.requiredString("source"),
            extras = reader.extras(),
        )
    }

    private fun readLeague(
        obj: JsonValue.JsonObject,
        path: String,
        errors: MutableList<DataPackageError>,
    ): LeagueRecord {
        val reader = FieldReader(obj, path, errors)
        return LeagueRecord(
            id = reader.requiredString("id"),
            name = reader.requiredString("name"),
            countryCode = reader.requiredString("countryCode"),
            countryName = reader.requiredString("countryName"),
            tier = reader.requiredInt("tier"),
            totalRounds = reader.requiredInt("totalRounds"),
            clubIds = reader.requiredStringList("clubIds"),
            extras = reader.extras(),
        )
    }

    private fun readClub(
        obj: JsonValue.JsonObject,
        path: String,
        errors: MutableList<DataPackageError>,
    ): ClubRecord {
        val reader = FieldReader(obj, path, errors)
        return ClubRecord(
            id = reader.requiredString("id"),
            name = reader.requiredString("name"),
            shortName = reader.requiredString("shortName"),
            leagueId = reader.requiredString("leagueId"),
            countryName = reader.requiredString("countryName"),
            reputation = reader.requiredInt("reputation"),
            primaryColorArgb = reader.requiredString("primaryColorArgb"),
            secondaryColorArgb = reader.requiredString("secondaryColorArgb"),
            stadiumName = reader.nullableString("stadiumName"),
            stadiumCapacity = reader.nullableInt("stadiumCapacity"),
            transferBudgetEur = reader.requiredLong("transferBudgetEur"),
            initialCashEur = reader.optionalLong("initialCashEur"),
            operatingCostWeeklyEur = reader.optionalLong("operatingCostWeeklyEur"),
            weeklyWageBudgetEur = reader.requiredLong("weeklyWageBudgetEur"),
            fanLoyalty = reader.requiredInt("fanLoyalty"),
            academyLevel = reader.requiredInt("academyLevel"),
            sponsorName = reader.nullableString("sponsorName"),
            sponsorWeeklyIncomeEur = reader.requiredLong("sponsorWeeklyIncomeEur"),
            ticketPriceEur = reader.requiredLong("ticketPriceEur"),
            foundedYear = reader.nullableInt("foundedYear"),
            conference = reader.nullableString("conference"),
            extras = reader.extras(),
        )
    }

    private fun readPlayer(
        obj: JsonValue.JsonObject,
        path: String,
        errors: MutableList<DataPackageError>,
    ): PlayerRecord {
        val reader = FieldReader(obj, path, errors)
        val primaryPosition = reader.requiredPosition("primaryPosition")
        val secondaryPositions = reader.requiredPositionList("secondaryPositions")
        val preferredFoot = reader.requiredPreferredFoot("preferredFoot")
        val attributesObj = reader.requiredObject("attributes")
        return PlayerRecord(
            id = reader.requiredString("id"),
            name = reader.requiredString("name"),
            shortName = reader.requiredString("shortName"),
            age = reader.requiredInt("age"),
            nationality = reader.requiredString("nationality"),
            clubId = reader.nullableString("clubId"),
            primaryPosition = primaryPosition,
            secondaryPositions = secondaryPositions,
            overall = reader.requiredInt("overall"),
            potential = reader.requiredInt("potential"),
            marketValueEur = reader.requiredLong("marketValueEur"),
            weeklyWageEur = reader.requiredLong("weeklyWageEur"),
            heightCm = reader.requiredInt("heightCm"),
            weightKg = reader.requiredInt("weightKg"),
            preferredFoot = preferredFoot,
            contractUntilSeasonYear = reader.requiredInt("contractUntilSeasonYear"),
            contractYearsRemaining = reader.requiredInt("contractYearsRemaining"),
            attributes = readAttributes(attributesObj, "$path.attributes", errors),
            extras = reader.extras(),
        )
    }

    private fun readAttributes(
        obj: JsonValue.JsonObject?,
        path: String,
        errors: MutableList<DataPackageError>,
    ): PlayerAttributesRecord {
        if (obj == null) {
            // Erro já registrado pelo leitor do jogador; registro vazio só
            // para continuar coletando os demais erros do arquivo.
            return PlayerAttributesRecord(
                technical = TechnicalAttributesRecord(0, 0, 0, 0, 0, 0, 0),
                physical = PhysicalAttributesRecord(0, 0, 0, 0, 0),
                mental = MentalAttributesRecord(0, 0, 0, 0, 0, 0),
                goalkeeper = null,
            )
        }
        val reader = FieldReader(obj, path, errors)
        val technicalObj = reader.requiredObject("technical")
        val physicalObj = reader.requiredObject("physical")
        val mentalObj = reader.requiredObject("mental")
        val goalkeeperObj = reader.nullableObject("goalkeeper")
        return PlayerAttributesRecord(
            technical = readTechnical(technicalObj, "$path.technical", errors),
            physical = readPhysical(physicalObj, "$path.physical", errors),
            mental = readMental(mentalObj, "$path.mental", errors),
            goalkeeper = goalkeeperObj?.let { readGoalkeeper(it, "$path.goalkeeper", errors) },
            extras = reader.extras(),
        )
    }

    private fun readTechnical(
        obj: JsonValue.JsonObject?,
        path: String,
        errors: MutableList<DataPackageError>,
    ): TechnicalAttributesRecord {
        if (obj == null) return TechnicalAttributesRecord(0, 0, 0, 0, 0, 0, 0)
        val reader = FieldReader(obj, path, errors)
        return TechnicalAttributesRecord(
            finishing = reader.requiredInt("finishing"),
            passing = reader.requiredInt("passing"),
            dribbling = reader.requiredInt("dribbling"),
            tackling = reader.requiredInt("tackling"),
            heading = reader.requiredInt("heading"),
            crossing = reader.requiredInt("crossing"),
            technique = reader.requiredInt("technique"),
            extras = reader.extras(),
        )
    }

    private fun readPhysical(
        obj: JsonValue.JsonObject?,
        path: String,
        errors: MutableList<DataPackageError>,
    ): PhysicalAttributesRecord {
        if (obj == null) return PhysicalAttributesRecord(0, 0, 0, 0, 0)
        val reader = FieldReader(obj, path, errors)
        return PhysicalAttributesRecord(
            pace = reader.requiredInt("pace"),
            stamina = reader.requiredInt("stamina"),
            strength = reader.requiredInt("strength"),
            agility = reader.requiredInt("agility"),
            jumping = reader.requiredInt("jumping"),
            extras = reader.extras(),
        )
    }

    private fun readMental(
        obj: JsonValue.JsonObject?,
        path: String,
        errors: MutableList<DataPackageError>,
    ): MentalAttributesRecord {
        if (obj == null) return MentalAttributesRecord(0, 0, 0, 0, 0, 0)
        val reader = FieldReader(obj, path, errors)
        return MentalAttributesRecord(
            vision = reader.requiredInt("vision"),
            positioning = reader.requiredInt("positioning"),
            composure = reader.requiredInt("composure"),
            workRate = reader.requiredInt("workRate"),
            leadership = reader.requiredInt("leadership"),
            decisionMaking = reader.requiredInt("decisionMaking"),
            extras = reader.extras(),
        )
    }

    private fun readGoalkeeper(
        obj: JsonValue.JsonObject,
        path: String,
        errors: MutableList<DataPackageError>,
    ): GoalkeeperAttributesRecord {
        val reader = FieldReader(obj, path, errors)
        return GoalkeeperAttributesRecord(
            reflexes = reader.requiredInt("reflexes"),
            handling = reader.requiredInt("handling"),
            aerialReach = reader.requiredInt("aerialReach"),
            oneOnOne = reader.requiredInt("oneOnOne"),
            distribution = reader.requiredInt("distribution"),
            extras = reader.extras(),
        )
    }

    private fun typeName(value: JsonValue): String = when (value) {
        JsonValue.JsonNull -> "null"
        is JsonValue.JsonBool -> "boolean"
        is JsonValue.JsonNumber -> "number(${value.raw})"
        is JsonValue.JsonString -> "string"
        is JsonValue.JsonArray -> "array"
        is JsonValue.JsonObject -> "object"
    }

    /**
     * Leitor de um objeto do esquema: cada campo conhecido é consumido uma
     * vez, erro é coletado (nunca lançado) e o que sobra é `extras`.
     * Valor de reserva em erro só existe para continuar a coleta; com
     * qualquer erro o decode inteiro falha e nenhum registro é entregue.
     */
    private class FieldReader(
        private val obj: JsonValue.JsonObject,
        private val path: String,
        private val errors: MutableList<DataPackageError>,
    ) {
        private val consumed = mutableSetOf<String>()

        private fun fieldPath(name: String): String =
            if (path.isEmpty()) name else "$path.$name"

        private fun raw(name: String): JsonValue? {
            consumed += name
            return obj.fields[name]
        }

        fun extras(): Map<String, JsonValue> = obj.fields.filterKeys { key ->
            // Só na raiz o checksum é campo do esquema; num registro, uma
            // chave com esse nome é proveniência como qualquer outra.
            key !in consumed && (path.isNotEmpty() || key != CHECKSUM_FIELD)
        }

        fun requiredString(name: String): String = when (val value = raw(name)) {
            null -> {
                errors += DataPackageError.MissingField(fieldPath(name))
                ""
            }
            is JsonValue.JsonString -> value.value
            else -> {
                errors += DataPackageError.WrongType(fieldPath(name), "string", typeName(value))
                ""
            }
        }

        /** Anulável do esquema: ausência e `null` significam o mesmo. */
        fun nullableString(name: String): String? = when (val value = raw(name)) {
            null, JsonValue.JsonNull -> null
            is JsonValue.JsonString -> value.value
            else -> {
                errors += DataPackageError.WrongType(
                    fieldPath(name), "string|null", typeName(value),
                )
                null
            }
        }

        fun requiredInt(name: String): Int {
            val value = requiredLong(name)
            if (value < Int.MIN_VALUE.toLong() || value > Int.MAX_VALUE.toLong()) {
                errors += DataPackageError.WrongType(
                    fieldPath(name), "int", "number($value)",
                )
                return 0
            }
            return value.toInt()
        }

        fun nullableInt(name: String): Int? = when (val value = raw(name)) {
            null, JsonValue.JsonNull -> null
            is JsonValue.JsonNumber -> {
                val long = value.toLongOrNull()
                if (long == null || long < Int.MIN_VALUE.toLong() || long > Int.MAX_VALUE.toLong()) {
                    errors += DataPackageError.WrongType(
                        fieldPath(name), "int|null", typeName(value),
                    )
                    null
                } else {
                    long.toInt()
                }
            }
            else -> {
                errors += DataPackageError.WrongType(
                    fieldPath(name), "int|null", typeName(value),
                )
                null
            }
        }

        /** Campo opcional de pacote antigo: ausente = 0, presente errado = erro. */
        fun optionalLong(name: String): Long = when (val value = raw(name)) {
            null -> 0L
            is JsonValue.JsonNumber -> {
                val long = value.toLongOrNull()
                if (long == null) {
                    errors += DataPackageError.WrongType(
                        fieldPath(name), "integer", typeName(value),
                    )
                    0L
                } else {
                    long
                }
            }
            else -> {
                errors += DataPackageError.WrongType(
                    fieldPath(name), "integer", typeName(value),
                )
                0L
            }
        }

        fun requiredLong(name: String): Long = when (val value = raw(name)) {
            null -> {
                errors += DataPackageError.MissingField(fieldPath(name))
                0L
            }
            is JsonValue.JsonNumber -> {
                val long = value.toLongOrNull()
                if (long == null) {
                    errors += DataPackageError.WrongType(
                        fieldPath(name), "integer", typeName(value),
                    )
                    0L
                } else {
                    long
                }
            }
            else -> {
                errors += DataPackageError.WrongType(
                    fieldPath(name), "integer", typeName(value),
                )
                0L
            }
        }

        fun requiredStringList(name: String): List<String> = when (val value = raw(name)) {
            null -> {
                errors += DataPackageError.MissingField(fieldPath(name))
                emptyList()
            }
            is JsonValue.JsonArray -> value.items.mapIndexed { index, item ->
                if (item is JsonValue.JsonString) {
                    item.value
                } else {
                    errors += DataPackageError.WrongType(
                        "${fieldPath(name)}[$index]", "string", typeName(item),
                    )
                    ""
                }
            }
            else -> {
                errors += DataPackageError.WrongType(
                    fieldPath(name), "array", typeName(value),
                )
                emptyList()
            }
        }

        fun requiredPosition(name: String): Position {
            val errorsBefore = errors.size
            val text = requiredString(name)
            // "" com erro já registrado é campo ausente/tipo errado; ""
            // presente no arquivo é valor fora do conjunto fechado.
            if (text.isEmpty() && errors.size > errorsBefore) return Position.GK
            return Position.values().firstOrNull { it.name == text } ?: run {
                errors += DataPackageError.InvalidEnumValue(fieldPath(name), text)
                Position.GK
            }
        }

        fun requiredPositionList(name: String): List<Position> {
            val texts = requiredStringList(name)
            return texts.mapIndexed { index, text ->
                Position.values().firstOrNull { it.name == text } ?: run {
                    errors += DataPackageError.InvalidEnumValue(
                        "${fieldPath(name)}[$index]", text,
                    )
                    Position.GK
                }
            }
        }

        fun requiredPreferredFoot(name: String): PreferredFoot {
            val errorsBefore = errors.size
            val text = requiredString(name)
            if (text.isEmpty() && errors.size > errorsBefore) return PreferredFoot.RIGHT
            return PreferredFoot.values().firstOrNull { it.name == text } ?: run {
                errors += DataPackageError.InvalidEnumValue(fieldPath(name), text)
                PreferredFoot.RIGHT
            }
        }

        fun requiredObject(name: String): JsonValue.JsonObject? = when (val value = raw(name)) {
            null -> {
                errors += DataPackageError.MissingField(fieldPath(name))
                null
            }
            is JsonValue.JsonObject -> value
            else -> {
                errors += DataPackageError.WrongType(
                    fieldPath(name), "object", typeName(value),
                )
                null
            }
        }

        fun nullableObject(name: String): JsonValue.JsonObject? = when (val value = raw(name)) {
            null, JsonValue.JsonNull -> null
            is JsonValue.JsonObject -> value
            else -> {
                errors += DataPackageError.WrongType(
                    fieldPath(name), "object|null", typeName(value),
                )
                null
            }
        }

        fun <T> requiredObjectList(
            name: String,
            read: (JsonValue.JsonObject, String) -> T,
        ): List<T> = when (val value = raw(name)) {
            null -> {
                errors += DataPackageError.MissingField(fieldPath(name))
                emptyList()
            }
            is JsonValue.JsonArray -> value.items.mapIndexedNotNull { index, item ->
                if (item is JsonValue.JsonObject) {
                    read(item, "${fieldPath(name)}[$index]")
                } else {
                    errors += DataPackageError.WrongType(
                        "${fieldPath(name)}[$index]", "object", typeName(item),
                    )
                    null
                }
            }
            else -> {
                errors += DataPackageError.WrongType(
                    fieldPath(name), "array", typeName(value),
                )
                emptyList()
            }
        }
    }
}
