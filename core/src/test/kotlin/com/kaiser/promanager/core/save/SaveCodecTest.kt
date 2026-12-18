package com.kaiser.promanager.core.save

import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.SeasonStats
import com.kaiser.promanager.core.rng.DeterministicRng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SaveCodecTest {

    private fun sampleState(): CareerState {
        val rng = DeterministicRng(424242L)
        repeat(13) { rng.stream("match").nextLong() }
        repeat(4) { rng.stream("market").nextInt(1000) }
        return CareerState(
            careerId = "slot-1",
            managerName = "Kaiser Çãõ", // unicode precisa sobreviver ao hex
            currentClubId = ClubId(10L),
            seasonYear = 2027,
            currentDayIndex = 123,
            players = mapOf(
                PlayerId(2L) to PlayerCareerState(
                    playerId = PlayerId(2L),
                    clubId = ClubId(10L),
                    currentOverall = 84,
                    currentPotential = 88,
                    fitness = 92,
                    morale = 71,
                    moraleProgressMilli = 437,
                    form = 66,
                    injury = InjuryState(type = "lesão muscular", daysRemaining = 21),
                    contract = ContractState(
                        untilSeasonYear = 2029,
                        weeklyWageEur = 120_000L,
                        releaseClauseEur = 60_000_000L,
                    ),
                    stats = SeasonStats(
                        appearances = 20, goals = 11, assists = 5,
                        minutesPlayed = 1650, yellowCards = 3, redCards = 0,
                        cleanSheets = 0,
                    ),
                ),
                PlayerId(1L) to PlayerCareerState(
                    playerId = PlayerId(1L),
                    clubId = null, // agente livre
                    currentOverall = 70,
                    currentPotential = 70,
                ),
            ),
            clubs = mapOf(
                ClubId(10L) to ClubCareerState(
                    clubId = ClubId(10L),
                    balanceEur = -5_000_000L, // dívida é estado válido
                    morale = 58,
                    boardConfidence = 64,
                    tacticalPresetId = "pressao_alta",
                ),
                ClubId(11L) to ClubCareerState(
                    clubId = ClubId(11L),
                    balanceEur = 80_000_000L,
                ),
            ),
            rng = rng.snapshot(),
        )
    }

    private fun decodeSuccess(text: String): SaveDecodeResult.Success =
        when (val result = SaveCodec.decode(text)) {
            is SaveDecodeResult.Success -> result
            is SaveDecodeResult.Failure ->
                throw AssertionError("decode deveria funcionar, erro: ${result.error}")
        }

    private fun decodeFailure(text: String): SaveError =
        when (val result = SaveCodec.decode(text)) {
            is SaveDecodeResult.Success ->
                throw AssertionError("decode deveria falhar, mas leu: ${result.state}")
            is SaveDecodeResult.Failure -> result.error
        }

    /**
     * Recalcula o checksum depois de adulterar o payload lógico (save
     * "válido" por fora): expande a camada compacta v10, adultera as
     * linhas lógicas e recompacta.
     */
    private fun withPayload(original: String, transform: (String) -> String): String {
        val headerLines = original.lines().take(5)
        val logical = SaveCodec.expandCompactPayload(original.lines().drop(6))
        val newPayload = SaveCodec.compactLogicalPayload(
            transform(logical.joinToString("\n")).split("\n"),
        ).joinToString("\n")
        return (headerLines + "checksum=${SaveCodec.checksumHex(newPayload)}")
            .joinToString("\n") + "\n" + newPayload
    }

    @Test
    fun `round trip preserva a carreira inteira`() {
        val state = sampleState()
        val decoded = decodeSuccess(SaveCodec.encode(state))
        assertEquals(state, decoded.state)
        assertNull(decoded.migratedFromSchemaVersion)
        assertEquals(SaveCodec.CURRENT_SCHEMA_VERSION, decoded.versions.schemaVersion)
        assertEquals(DeterministicRng.RNG_VERSION, decoded.versions.rngVersion)
    }

    @Test
    fun `encode e deterministico independente da ordem dos mapas`() {
        val state = sampleState()
        val reordered = state.copy(
            players = state.players.entries.reversed()
                .associate { it.key to it.value },
            clubs = state.clubs.entries.reversed()
                .associate { it.key to it.value },
        )
        assertEquals(SaveCodec.encode(state), SaveCodec.encode(reordered))
        assertEquals(SaveCodec.encode(state), SaveCodec.encode(state))
    }

    @Test
    fun `rng continua igual depois de salvar e carregar`() {
        val rng = DeterministicRng(777L)
        repeat(10) { rng.stream("match").nextLong() }
        val state = sampleState().copy(rng = rng.snapshot())
        val expected = List(20) { rng.stream("match").nextLong() }

        val decoded = decodeSuccess(SaveCodec.encode(state)).state
        val restored = DeterministicRng.fromSnapshot(decoded.rng)
        assertEquals(expected, List(20) { restored.stream("match").nextLong() })
    }

    @Test
    fun `checksum corrompido e rejeitado`() {
        val encoded = SaveCodec.encode(sampleState())
        // Adultera um dígito do payload sem tocar no checksum. No v10 a
        // linha vai com delta de prefixo (`1:currentDayIndex=123`).
        val corrupted = encoded.replace("currentDayIndex=123", "currentDayIndex=124")
        assertTrue(corrupted != encoded)
        val error = decodeFailure(corrupted)
        assertTrue("erro=$error", error is SaveError.CorruptedChecksum)
    }

    @Test
    fun `texto que nao e save e rejeitado sem excecao`() {
        assertEquals(SaveError.NotASave, decodeFailure(""))
        assertEquals(SaveError.NotASave, decodeFailure("olá mundo"))
        assertEquals(SaveError.NotASave, decodeFailure("PM-SAVE2\nschemaVersion=1"))
    }

    @Test
    fun `save acima do teto de entrada e recusado antes de validar`() {
        val huge = "PM-SAVE\n" + "x".repeat(SaveCodec.MAX_SAVE_CHARS)
        val error = decodeFailure(huge)
        assertTrue("erro=$error", error is SaveError.Malformed)
    }

    @Test
    fun `versao futura e rejeitada com erro tipado`() {
        val encoded = SaveCodec.encode(sampleState())
        val futureSchema = encoded.replace(
            "schemaVersion=${SaveCodec.CURRENT_SCHEMA_VERSION}",
            "schemaVersion=99",
        )
        val error = decodeFailure(futureSchema)
        assertTrue("erro=$error", error is SaveError.UnsupportedVersion)
        assertEquals("schemaVersion", (error as SaveError.UnsupportedVersion).field)
        assertEquals(99, error.found)

        val futureContent = encoded.replace("contentVersion=1", "contentVersion=99")
        assertTrue(decodeFailure(futureContent) is SaveError.UnsupportedVersion)

        val futureEngine = encoded.replace(
            "engineVersion=${SaveCodec.CURRENT_ENGINE_VERSION}",
            "engineVersion=99",
        )
        assertTrue(decodeFailure(futureEngine) is SaveError.UnsupportedVersion)

        val futureRng = encoded.replace(
            "rngVersion=${DeterministicRng.RNG_VERSION}",
            "rngVersion=99",
        )
        assertTrue(decodeFailure(futureRng) is SaveError.UnsupportedVersion)
    }

    @Test
    fun `sem linha de checksum e campo ausente`() {
        val encoded = SaveCodec.encode(sampleState())
        val withoutChecksum = encoded.lines()
            .filterNot { it.startsWith("checksum=") }
            .joinToString("\n")
        assertEquals(SaveError.MissingField("checksum"), decodeFailure(withoutChecksum))
    }

    @Test
    fun `valor fora da faixa com checksum valido e rejeitado`() {
        val encoded = SaveCodec.encode(sampleState())
        val tampered = withPayload(encoded) { payload ->
            payload.replace("player.2.fitness=92", "player.2.fitness=101")
        }
        val error = decodeFailure(tampered)
        assertTrue("erro=$error", error is SaveError.OutOfBounds)
    }

    @Test
    fun `chave desconhecida com checksum valido e rejeitada`() {
        val encoded = SaveCodec.encode(sampleState())
        val tampered = withPayload(encoded) { payload -> payload + "\nchave.inventada=1" }
        assertTrue(decodeFailure(tampered) is SaveError.Malformed)
    }

    @Test
    fun `contagem de jogadores divergente e rejeitada`() {
        val encoded = SaveCodec.encode(sampleState())
        val tampered = withPayload(encoded) { payload ->
            payload.replace("player.count=2", "player.count=3")
        }
        assertTrue(decodeFailure(tampered) is SaveError.Malformed)
    }

    @Test
    fun `migracao v0 para atual preenche neutros e reconstrói rng da seed`() {
        fun hex(text: String): String =
            text.encodeToByteArray().joinToString("") { byte ->
                (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
            }

        // Payload v0: sem moral/forma do jogador, sem confiança da
        // diretoria, RNG só com seed.
        val payload = listOf(
            "career.id=${hex("slot-antigo")}",
            "career.managerName=${hex("Kaiser")}",
            "career.currentClubId=10",
            "career.seasonYear=2027",
            "career.currentDayIndex=40",
            "rng.seed=555",
            "player.count=1",
            "player.7.clubId=10",
            "player.7.currentOverall=78",
            "player.7.currentPotential=85",
            "player.7.fitness=88",
            "player.7.injuryType=-",
            "player.7.injuryWeeks=0",
            "player.7.contractUntil=2028",
            "player.7.contractWage=90000",
            "player.7.releaseClause=-1",
            "player.7.stats=10,4,2,800,1,0,0",
            "club.count=1",
            "club.10.balanceEur=1000000",
            "club.10.morale=55",
            "club.10.tacticalPresetId=${hex("equilibrado")}",
        ).joinToString("\n")
        val v0Text = listOf(
            "PM-SAVE",
            "schemaVersion=0",
            "contentVersion=1",
            "engineVersion=1",
            "rngVersion=0",
            "checksum=${SaveCodec.checksumHex(payload)}",
            payload,
        ).joinToString("\n")

        val decoded = decodeSuccess(v0Text)
        assertEquals(0, decoded.migratedFromSchemaVersion)
        val player = decoded.state.players.getValue(PlayerId(7L))
        assertEquals(50, player.morale)
        assertEquals(50, player.form)
        assertEquals(78, player.currentOverall)
        val club = decoded.state.clubs.getValue(ClubId(10L))
        assertEquals(50, club.boardConfidence)
        assertEquals(555L, decoded.state.rng.seed)
        assertTrue(decoded.state.rng.streams.isEmpty())

        // Depois de migrado, salvar de novo já é o schema atual e faz round-trip.
        val reEncoded = SaveCodec.encode(decoded.state)
        assertTrue(
            reEncoded.contains("schemaVersion=${SaveCodec.CURRENT_SCHEMA_VERSION}"),
        )
        val roundTrip = decodeSuccess(reEncoded)
        assertNull(roundTrip.migratedFromSchemaVersion)
        assertEquals(decoded.state, roundTrip.state)
    }

    @Test
    fun `plano de escrita atomica nomeia arquivos e ordena passos`() {
        val plan = SaveCodec.planAtomicWrite("carreira-1", sampleState())
        assertEquals("carreira-1.pmsave", plan.finalFileName)
        assertEquals("carreira-1.pmsave.tmp", plan.tempFileName)
        assertEquals("carreira-1.pmsave.bak", plan.backupFileName)
        assertEquals(
            listOf(
                AtomicWriteStep.WRITE_TEMP_FILE,
                AtomicWriteStep.FSYNC_TEMP_FILE,
                AtomicWriteStep.ROTATE_CURRENT_TO_BACKUP,
                AtomicWriteStep.RENAME_TEMP_TO_FINAL,
                AtomicWriteStep.FSYNC_DIRECTORY,
            ),
            plan.steps,
        )
        // O conteúdo do plano é um save válido e o checksum confere.
        assertEquals(sampleState(), decodeSuccess(plan.content).state)
        assertTrue(plan.content.contains("checksum=${plan.checksum}"))
    }

    @Test
    fun `slot com nome invalido e rejeitado`() {
        try {
            SaveCodec.planAtomicWrite("../fuga", sampleState())
            fail("slot com path traversal deveria lançar")
        } catch (expected: IllegalArgumentException) {
            // esperado
        }
    }
}
