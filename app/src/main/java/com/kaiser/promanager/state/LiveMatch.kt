package com.kaiser.promanager.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kaiser.promanager.core.match.AssistedMatchCommandResult
import com.kaiser.promanager.core.match.AssistedMatchSession
import com.kaiser.promanager.core.match.MatchCommand
import com.kaiser.promanager.core.match.MatchCommandError
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.season.ScheduledMatch
import java.util.concurrent.CountDownLatch

/**
 * Partida do usuário em andamento, aberta pelo provedor assistido durante
 * o avanço (ver AppHolder.advance). A sessão é a do núcleo: ajustes
 * re-simulam com a mesma entrada e o mesmo snapshot de RNG, sem reescrever
 * o prefixo já assistido. [finish] libera o avanço, que aplica o detalhe
 * final pela progressão normal — consequência única, sem caminho paralelo.
 */
class LiveMatch(
    val match: ScheduledMatch,
    val session: AssistedMatchSession,
    val competitionName: String?,
    val homeName: String,
    val awayName: String,
    val homeShortName: String,
    val awayShortName: String,
    val homeColorArgb: Int,
    val awayColorArgb: Int,
    val userSide: MatchSide,
    private val doneLatch: CountDownLatch,
) {
    /** Sobe a cada ajuste aceito: a tela reconstrói cena/narração. */
    var detailVersion by mutableStateOf(0)
        private set

    /** Usuário encerrou e o mundo está aplicando o resultado. */
    var applyingResult by mutableStateOf(false)
        private set

    /**
     * Aplica substituição/troca de preset no minuto dado. Devolve o motivo
     * em PT-BR quando o núcleo recusa (sessão intacta) ou `null` no aceite.
     */
    fun applyCommand(command: MatchCommand): String? =
        when (val result = session.apply(command)) {
            is AssistedMatchCommandResult.Accepted -> {
                detailVersion++
                null
            }
            is AssistedMatchCommandResult.Rejected ->
                result.errors.joinToString(" ") { it.messagePt() }
        }

    /** Apito final confirmado pelo usuário: libera a progressão. */
    fun finish() {
        if (applyingResult) return
        applyingResult = true
        doneLatch.countDown()
    }
}

/** Erro tipado do motor em texto de futebol, nunca código cru. */
fun MatchCommandError.messagePt(): String = when (this) {
    is MatchCommandError.InvalidMinute ->
        "Ajuste fora do tempo: o minuto do comando já passou."
    is MatchCommandError.PlayerNotOnPitch ->
        "Quem sai precisa estar em campo neste minuto."
    is MatchCommandError.PlayerNotOnBench ->
        "Quem entra precisa estar no banco."
    is MatchCommandError.PlayerUnavailable ->
        "Jogador indisponível para entrar (lesão ou expulsão)."
    is MatchCommandError.SubstitutionLimitReached ->
        "Limite de substituições da partida já atingido."
    is MatchCommandError.GoalkeeperMustRemain ->
        "O goleiro precisa permanecer: troque por outro goleiro."
}

/** Resultado de um comando de carreira disparado pela tela. */
sealed interface CareerCommandOutcome {
    data class Success(
        val career: com.kaiser.promanager.core.model.CareerState,
        val detail: String? = null,
    ) : CareerCommandOutcome

    data class Failure(val message: String) : CareerCommandOutcome
}
