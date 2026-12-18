package com.kaiser.promanager.core.match

import com.kaiser.promanager.core.rng.RngStream

/**
 * Sessão de partida assistida: o caminho do ajuste em tempo real.
 *
 * A sessão guarda a entrada completa, o snapshot do stream de RNG do
 * apito inicial e os comandos já aceitos. Cada ajuste novo re-simula a
 * partida inteira com a mesma entrada, o mesmo snapshot restaurado e a
 * lista acumulada de comandos. Como o motor avança em ticks fixos de
 * 1 minuto independentes dos comandos, o prefixo de eventos anterior ao
 * minuto do comando é idêntico ao já assistido — o passado nunca é
 * reescrito, e a sessão confere isso antes de aceitar.
 *
 * Pausar, retomar e velocidade são apresentação (relógio de reprodução)
 * e não passam por aqui: não alteram resultado. Encerrar entrega o
 * [MatchResultDetail] corrente, o mesmo que a progressão consome via
 * provedor de resultados — sem caminho paralelo de consequência.
 *
 * Comando inválido (invariante ou contra o estado em campo no minuto
 * dele) retorna [AssistedMatchCommandResult.Rejected] com erro tipado e
 * a sessão fica exatamente como estava: mesmos comandos, mesmo detalhe.
 */
class AssistedMatchSession private constructor(
    val input: MatchInput,
    /** Nome do stream de RNG da partida (para restaurar o snapshot). */
    val streamName: String,
    /** Snapshot do stream no apito inicial; nunca avança. */
    val rngSnapshot: List<Long>,
    initialDetail: MatchResultDetail,
) {
    /** Comandos já aceitos, em ordem de aplicação. */
    var commands: List<MatchCommand> = emptyList()
        private set

    /** Linha do tempo corrente (eventos, estatísticas e notas). */
    var detail: MatchResultDetail = initialDetail
        private set

    /**
     * Tenta aplicar um ajuste no minuto dele. Comando em minuto anterior
     * ao último já aceito é rejeitado: comando no passado não existe,
     * porque o usuário já assistiu além dele.
     */
    fun apply(command: MatchCommand): AssistedMatchCommandResult {
        val lastMinute = commands.lastOrNull()?.minute
        if (lastMinute != null && command.minute < lastMinute) {
            return AssistedMatchCommandResult.Rejected(
                listOf(MatchCommandError.InvalidMinute(command)),
            )
        }
        val candidate = commands + command
        return when (
            val simulation = MatchEngine.simulateDetailed(
                input = input,
                rng = RngStream.restore(streamName, rngSnapshot),
                commands = candidate,
            )
        ) {
            is MatchSimulationResult.Failure ->
                AssistedMatchCommandResult.Rejected(simulation.errors)

            is MatchSimulationResult.Success -> {
                // Contrato do prefixo: o que já foi assistido antes do
                // minuto do comando é idêntico. Divergir é bug do motor,
                // nunca algo para mostrar ao usuário.
                val previousPrefix = detail.events.filter { it.minute < command.minute }
                val newPrefix = simulation.result.events
                    .filter { it.minute < command.minute }
                check(previousPrefix == newPrefix) {
                    "prefixo da partida assistida divergiu no minuto " +
                        "${command.minute}: passado seria reescrito"
                }
                commands = candidate
                detail = simulation.result
                AssistedMatchCommandResult.Accepted(detail, commands)
            }
        }
    }

    /**
     * Re-simula do zero com os comandos aceitos e confere que produz o
     * mesmo detalhe — a sessão é função pura de entrada + snapshot +
     * comandos, sem estado escondido.
     */
    fun resimulate(): MatchResultDetail =
        when (
            val simulation = MatchEngine.simulateDetailed(
                input = input,
                rng = RngStream.restore(streamName, rngSnapshot),
                commands = commands,
            )
        ) {
            is MatchSimulationResult.Success -> simulation.result
            is MatchSimulationResult.Failure ->
                error("sessão aceita não pode falhar ao re-simular: ${simulation.errors}")
        }

    /** Apito final: o detalhe corrente é o resultado da partida. */
    fun finish(): MatchResultDetail = detail

    companion object {
        /**
         * Abre a sessão capturando o snapshot do stream antes de qualquer
         * sorteio. O stream recebido não é consumido: quem chama decide
         * como avançar o RNG do mundo ao fim da partida.
         */
        fun start(input: MatchInput, rng: RngStream): AssistedMatchSession =
            start(input, rng.name, rng.snapshotState())

        /** Abre a sessão a partir de um snapshot já capturado. */
        fun start(
            input: MatchInput,
            streamName: String,
            rngSnapshot: List<Long>,
        ): AssistedMatchSession {
            val initial = when (
                val simulation = MatchEngine.simulateDetailed(
                    input = input,
                    rng = RngStream.restore(streamName, rngSnapshot),
                )
            ) {
                is MatchSimulationResult.Success -> simulation.result
                is MatchSimulationResult.Failure ->
                    error("partida sem comandos não pode falhar: ${simulation.errors}")
            }
            return AssistedMatchSession(input, streamName, rngSnapshot, initial)
        }
    }
}

/** Resultado de tentar um ajuste na sessão assistida. */
sealed interface AssistedMatchCommandResult {
    /** Ajuste aceito: nova linha do tempo e comandos acumulados. */
    data class Accepted(
        val detail: MatchResultDetail,
        val commands: List<MatchCommand>,
    ) : AssistedMatchCommandResult

    /** Ajuste recusado com erro tipado; a sessão não mudou nada. */
    data class Rejected(
        val errors: List<MatchCommandError>,
    ) : AssistedMatchCommandResult
}
