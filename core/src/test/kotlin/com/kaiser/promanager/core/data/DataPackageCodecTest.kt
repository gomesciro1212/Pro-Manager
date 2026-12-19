package com.kaiser.promanager.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataPackageCodecTest {

    private fun decodeSuccess(text: String): DataPackage =
        when (val result = DataPackageCodec.decode(text)) {
            is DataPackageDecodeResult.Success -> result.dataPackage
            is DataPackageDecodeResult.Failure ->
                throw AssertionError("decode deveria funcionar, erros: ${result.errors}")
        }

    private fun decodeFailure(text: String): List<DataPackageError> =
        when (val result = DataPackageCodec.decode(text)) {
            is DataPackageDecodeResult.Success ->
                throw AssertionError("decode deveria falhar, pacote: ${result.dataPackage}")
            is DataPackageDecodeResult.Failure -> result.errors
        }

    @Test
    fun `round trip do pacote valido preserva tudo e checksum confere`() {
        val dataPackage = TestDataPackage.validPackage()
        val encoded = DataPackageCodec.encode(dataPackage)
        val decoded = decodeSuccess(encoded)
        assertEquals(dataPackage, decoded)
        assertEquals(dataPackage.checksumSha256, DataPackageCodec.checksumOf(decoded))
        // Encode determinístico: mesmo pacote, mesmo texto byte a byte.
        assertEquals(encoded, DataPackageCodec.encode(decoded))
    }

    @Test
    fun `checksum divergente e erro tipado`() {
        val encoded = DataPackageCodec.encode(TestDataPackage.validPackage())
        val tampered = encoded.replace("\"contentVersion\":1", "\"contentVersion\":2")
        val errors = decodeFailure(tampered)
        assertTrue("erros=$errors", errors.any { it is DataPackageError.ChecksumMismatch })
    }

    @Test
    fun `checksum calculado fora confere - json canonico da frente de dados`() {
        // JSON e checksum gerados fora do Kotlin (json.dumps sort_keys,
        // separadores compactos, ensure_ascii=False + SHA-256): o decode
        // precisa aceitar exatamente o que a frente de dados produz,
        // incluindo extra de proveniência, número fracionário em extra e
        // os campos financeiros do clube (initialCashEur/
        // operatingCostWeeklyEur, emitidos para todo clube no pacote v1).
        val json = """{"changelog":["base inicial"],"checksumSha256":"7b9180536d23e83f0e03dd49368dfdbbc41ecc7153913aa191ec31bc2eed968e","clubs":[{"academyLevel":3,"conference":null,"countryName":"Inglaterra","fanLoyalty":80,"fonte":"base atual","foundedYear":1878,"id":"everton","initialCashEur":44600000,"leagueId":"premier_league","name":"Everton","operatingCostWeeklyEur":85000,"primaryColorArgb":"#FF003399","reputation":78,"secondaryColorArgb":"#FFFFFFFF","shortName":"EVE","sponsorName":null,"sponsorWeeklyIncomeEur":0,"stadiumCapacity":52888,"stadiumName":null,"ticketPriceEur":45,"transferBudgetEur":40000000,"weeklyWageBudgetEur":1800000}],"contentVersion":3,"leagues":[{"clubIds":["everton"],"countryCode":"ENG","countryName":"Inglaterra","id":"premier_league","name":"Premier League","tier":1,"totalRounds":38}],"packageId":"pro-manager-base","players":[{"age":38,"attributes":{"goalkeeper":null,"mental":{"composure":94,"decisionMaking":93,"leadership":80,"positioning":90,"vision":95,"workRate":60},"physical":{"agility":92,"jumping":62,"pace":78,"stamina":70,"strength":65},"technical":{"crossing":85,"dribbling":95,"finishing":90,"heading":60,"passing":92,"tackling":35,"technique":96}},"clubId":null,"confiancaFonte":0.95,"contractUntilSeasonYear":2028,"contractYearsRemaining":2,"heightCm":170,"id":"mls_messi","marketValueEur":25000000,"name":"Lionel Messi Çãõ","nationality":"ARG","overall":87,"potential":87,"preferredFoot":"LEFT","primaryPosition":"CF","secondaryPositions":["RW","AM"],"shortName":"Messi","weeklyWageEur":900000,"weightKg":72}],"retiredPlayerIds":["bra_bah_kanu"],"schemaVersion":1,"season":"2026/27","squadExceptions":[{"clubId":"everton","reason":"elenco curto","size":22,"source":"auditoria"}]}"""
        val decoded = decodeSuccess(json)
        assertEquals(3, decoded.contentVersion)
        assertEquals(listOf("bra_bah_kanu"), decoded.retiredPlayerIds)
        assertEquals("Lionel Messi Çãõ", decoded.players.single().name)
        // Extras de proveniência preservados sem interpretação.
        assertEquals(
            JsonValue.JsonString("base atual"),
            decoded.clubs.single().extras["fonte"],
        )
        assertEquals(
            JsonValue.JsonNumber("0.95"),
            decoded.players.single().extras["confiancaFonte"],
        )
        // Re-encode reproduz o arquivo canônico, checksum incluído.
        assertEquals(json, DataPackageCodec.encode(decoded))
    }

    @Test
    fun `campo obrigatorio ausente e tipo errado sao coletados juntos`() {
        val encoded = DataPackageCodec.encode(TestDataPackage.validPackage())
        val broken = encoded
            .replace("\"packageId\":\"pro-manager-base\",", "")
            .replaceFirst("\"overall\":92", "\"overall\":\"noventa\"")
            .replaceFirst("\"age\":27", "\"age\":27.5")
        val errors = decodeFailure(broken)
        assertTrue(
            "erros=$errors",
            errors.contains(DataPackageError.MissingField("packageId")),
        )
        assertTrue(
            "erros=$errors",
            errors.any { it is DataPackageError.WrongType && it.path == "players[0].overall" },
        )
        assertTrue(
            "erros=$errors",
            errors.any { it is DataPackageError.WrongType && it.path == "players[0].age" },
        )
    }

    @Test
    fun `posicao e pe fora do conjunto fechado sao erro tipado`() {
        val encoded = DataPackageCodec.encode(TestDataPackage.validPackage())
        val broken = encoded
            .replaceFirst("\"primaryPosition\":\"GK\"", "\"primaryPosition\":\"GOLEIRO\"")
            .replaceFirst("\"preferredFoot\":\"RIGHT\"", "\"preferredFoot\":\"AMBOS\"")
        val errors = decodeFailure(broken)
        assertTrue(
            "erros=$errors",
            errors.any {
                it is DataPackageError.InvalidEnumValue && it.value == "GOLEIRO"
            },
        )
        assertTrue(
            "erros=$errors",
            errors.any {
                it is DataPackageError.InvalidEnumValue && it.value == "AMBOS"
            },
        )
    }

    @Test
    fun `schema futuro e recusado sem ler o layout desconhecido`() {
        val encoded = DataPackageCodec.encode(TestDataPackage.validPackage())
        val future = encoded.replace("\"schemaVersion\":1", "\"schemaVersion\":99")
        val errors = decodeFailure(future)
        assertTrue(
            "erros=$errors",
            errors.any {
                it is DataPackageError.UnsupportedSchemaVersion && it.found == 99
            },
        )
    }

    @Test
    fun `json malformado duplicado e profundo demais nao crasha`() {
        assertTrue(decodeFailure("{nao e json").single() is DataPackageError.MalformedJson)
        assertTrue(decodeFailure("[1,2,3]").single() is DataPackageError.RootNotObject)
        assertTrue(
            decodeFailure("""{"a":1,"a":2}""").single() is DataPackageError.MalformedJson,
        )
        val deep = "[".repeat(200) + "]".repeat(200)
        assertTrue(decodeFailure(deep).single() is DataPackageError.MalformedJson)
        assertTrue(decodeFailure("").single() is DataPackageError.MalformedJson)
    }

    @Test
    fun `sem checksum e campo ausente`() {
        val encoded = DataPackageCodec.encode(TestDataPackage.validPackage())
        val withoutChecksum = encoded.replace(
            Regex("\"checksumSha256\":\"[0-9a-f]{64}\","),
            "",
        )
        val errors = decodeFailure(withoutChecksum)
        assertTrue(
            "erros=$errors",
            errors.contains(DataPackageError.MissingField("checksumSha256")),
        )
    }

    @Test
    fun `encode recalcula checksum velho sem mudar o conteudo`() {
        val stale = TestDataPackage.validPackage().copy(checksumSha256 = "0".repeat(64))
        val decoded = decodeSuccess(DataPackageCodec.encode(stale))
        assertEquals(
            TestDataPackage.validPackage().checksumSha256,
            decoded.checksumSha256,
        )
        assertEquals(stale.copy(checksumSha256 = decoded.checksumSha256), decoded)
    }
}
