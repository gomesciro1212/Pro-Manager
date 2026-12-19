package com.kaiser.promanager.core.save

import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.FinanceLedgerEntry
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.rng.DeterministicRng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Schema v10: camada compacta reversível sobre o payload lógico v9
 * (dicionário de IDs longos, delta de prefixo de chave, hex em
 * base64url). Migração v9->v10 sem perda, round-trip exato com ordem de
 * listas preservada, tamanho menor no mesmo estado e adulteração da
 * camada compacta como erro tipado, nunca estado parcial.
 */
class CompactSaveCodecTest {

    /** IDs no formato real do pacote: hash positivo de 18-19 dígitos. */
    private fun longId(seed: Long): Long =
        4_000_000_000_000_000_000L + seed * 9_876_543_219L

    private fun stateWithLongIds(): CareerState {
        val clubs = (1L..20L).associate { index ->
            val clubId = ClubId(longId(index))
            clubId to ClubCareerState(
                clubId = clubId,
                balanceEur = 10_000_000L + index,
                morale = 55,
                boardConfidence = 60,
                tacticalPresetId = "equilibrado",
            )
        }
        val players = (1L..300L).associate { index ->
            val playerId = PlayerId(longId(1_000L + index))
            playerId to PlayerCareerState(
                playerId = playerId,
                clubId = ClubId(longId(index % 20L + 1L)),
                currentOverall = 60 + (index % 30L).toInt(),
                currentPotential = 65 + (index % 30L).toInt(),
                fitness = 90,
                morale = 60,
                form = 55,
                contract = ContractState(
                    untilSeasonYear = 2029,
                    weeklyWageEur = 50_000L + index,
                ),
            )
        }
        // Ledger fora de ordem alfabética de propósito: a ordem da lista
        // é cronológica e precisa sobreviver ao round-trip como está.
        val ledger = listOf("z-ultimo", "a-primeiro", "m-meio").mapIndexed {
            index, key ->
            FinanceLedgerEntry(
                key = "wages:$key:2026-08-03",
                epochDay = 20_700L + index,
                clubId = ClubId(longId(1L)),
                type = FinanceEntryType.WAGES_PAID,
                amountEur = -1_000L - index,
                balanceAfterEur = 9_000_000L - index,
                playerId = PlayerId(longId(1_001L)),
                detail = "folha semanal do elenco — observação $key",
            )
        }
        return CareerState(
            careerId = "slot-compacto",
            managerName = "Kaiser Çãõ",
            currentClubId = ClubId(longId(1L)),
            seasonYear = 2027,
            currentDayIndex = 76,
            players = players,
            clubs = clubs,
            financeLedger = ledger,
            rng = DeterministicRng(777L).snapshot(),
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

    /** Texto v9 do mesmo estado: payload lógico com header schema 9. */
    private fun asV9Text(encodedV10: String): String {
        val logical = SaveCodec.expandCompactPayload(encodedV10.lines().drop(6))
            .joinToString("\n")
        val header = encodedV10.lines().take(5).map { line ->
            if (line.startsWith("schemaVersion=")) "schemaVersion=9" else line
        }
        return (header + "checksum=${SaveCodec.checksumHex(logical)}")
            .joinToString("\n") + "\n" + logical
    }

    @Test
    fun `v10 e menor que v9 no mesmo estado e faz round trip exato`() {
        val state = stateWithLongIds()
        val encoded = SaveCodec.encode(state)
        assertTrue(encoded.contains("schemaVersion=10"))
        assertTrue(encoded.contains("\nids.0="))
        assertTrue(encoded.contains("\ntok.0="))

        val v9 = asV9Text(encoded)
        val v10Bytes = encoded.encodeToByteArray().size
        val v9Bytes = v9.encodeToByteArray().size
        // Medido no mundo real: ~28-29% do v9. O teto aqui é folgado
        // para não virar teste frágil, mas reprova regressão de formato.
        assertTrue(
            "v10=$v10Bytes v9=$v9Bytes",
            v10Bytes < v9Bytes * 3 / 5,
        )

        val decoded = decodeSuccess(encoded)
        assertNull(decoded.migratedFromSchemaVersion)
        assertEquals(10, decoded.versions.schemaVersion)
        assertEquals(state, decoded.state)
        assertEquals(
            listOf("z-ultimo", "a-primeiro", "m-meio"),
            decoded.state.financeLedger.map {
                it.key.removePrefix("wages:").removeSuffix(":2026-08-03")
            },
        )
        // Determinístico e idempotente: regravar o lido reproduz o texto.
        assertEquals(encoded, SaveCodec.encode(state))
        assertEquals(encoded, SaveCodec.encode(decoded.state))
    }

    @Test
    fun `save v9 migra para v10 sem perder nada`() {
        val state = stateWithLongIds()
        val encodedV10 = SaveCodec.encode(state)
        val decoded = decodeSuccess(asV9Text(encodedV10))
        assertEquals(9, decoded.migratedFromSchemaVersion)
        assertEquals(10, decoded.versions.schemaVersion)
        assertEquals(state, decoded.state)
        // Depois de migrado, salvar de novo já é v10 e byte a byte igual
        // ao encode direto do mesmo estado.
        assertEquals(encodedV10, SaveCodec.encode(decoded.state))
    }

    @Test
    fun `camada compacta adulterada e erro tipado`() {
        val encoded = SaveCodec.encode(stateWithLongIds())

        fun tampered(transform: (MutableList<String>) -> Unit): String {
            val lines = encoded.lines().toMutableList()
            val payload = lines.drop(6).toMutableList()
            transform(payload)
            val newPayload = payload.joinToString("\n")
            return (lines.take(5) + "checksum=${SaveCodec.checksumHex(newPayload)}")
                .joinToString("\n") + "\n" + newPayload
        }

        // Token de ID fora do dicionário.
        val badToken = tampered { payload ->
            val index = payload.indexOfFirst { it.contains("=#") }
            assertTrue(index >= 0)
            payload[index] = payload[index].replace(Regex("=#\\d+"), "=#999999")
        }
        assertTrue(decodeFailure(badToken) is SaveError.Malformed)

        // Delta de prefixo maior que a chave anterior.
        val badDelta = tampered { payload ->
            val index = payload.indexOfFirst { it.first().isDigit() }
            assertTrue(index >= 0)
            payload[index] = "99:" + payload[index].substringAfter(':')
        }
        assertTrue(decodeFailure(badDelta) is SaveError.Malformed)

        // Token de dicionário frequente fora do dicionário.
        val badFrequentToken = tampered { payload ->
            val index = payload.indexOfFirst { it.contains("=@") }
            assertTrue(index >= 0)
            payload[index] = payload[index].replace(Regex("=@\\d+"), "=@999999")
        }
        assertTrue(decodeFailure(badFrequentToken) is SaveError.Malformed)

        // Token base64 inválido no lugar de um texto hex compactado.
        val badBase64 = tampered { payload ->
            val index = payload.indexOfFirst { it.contains("=!") }
            assertTrue(index >= 0)
            payload[index] = payload[index].replace(Regex("=![A-Za-z0-9_-]+"), "=!@@@")
        }
        assertTrue(decodeFailure(badBase64) is SaveError.Malformed)

        // Dicionário com ID duplicado.
        val duplicatedId = tampered { payload ->
            val firstId = payload[0].substringAfter('=').substringBefore(',')
            payload[0] = payload[0].replaceFirst(
                Regex(",\\d+"),
                ",$firstId",
            )
        }
        assertTrue(decodeFailure(duplicatedId) is SaveError.Malformed)

        // Chunk do dicionário fora de ordem.
        val outOfOrder = tampered { payload ->
            assertTrue(payload.size > 2 && payload[1].startsWith("ids.1="))
            payload[1] = payload[1].replaceFirst("ids.1=", "ids.7=")
        }
        assertTrue(decodeFailure(outOfOrder) is SaveError.Malformed)
    }

    @Test
    fun `estado pequeno sem ids longos tambem faz round trip`() {
        val state = CareerState(
            careerId = "slot-1",
            managerName = "Kaiser",
            currentClubId = ClubId(10L),
            seasonYear = 2027,
            currentDayIndex = 1,
            players = mapOf(
                PlayerId(1L) to PlayerCareerState(
                    playerId = PlayerId(1L),
                    clubId = ClubId(10L),
                    currentOverall = 70,
                    currentPotential = 72,
                ),
            ),
            clubs = mapOf(
                ClubId(10L) to ClubCareerState(
                    clubId = ClubId(10L),
                    balanceEur = 1_000_000L,
                ),
            ),
            rng = DeterministicRng(1L).snapshot(),
        )
        val encoded = SaveCodec.encode(state)
        assertTrue(!encoded.contains("\nids."))
        assertEquals(state, decodeSuccess(encoded).state)
        assertEquals(9, decodeSuccess(asV9Text(encoded)).migratedFromSchemaVersion)
    }
}
