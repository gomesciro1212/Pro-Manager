package com.kaiser.promanager.core.presentation.match

/**
 * Velocidades de reprodução da partida assistida.
 *
 * [NORMAL] é 1 minuto de jogo a cada 2 segundos reais (partida de 90
 * minutos em cerca de 3 minutos de tela). As demais são múltiplos exatos,
 * para o relógio nunca depender de arredondamento acumulado.
 */
enum class PlaybackSpeed(val matchMinutesPerRealSecond: Double, val label: String) {
    SLOW(0.25, "0,5x"),
    NORMAL(0.5, "1x"),
    FAST(1.0, "2x"),
    VERY_FAST(2.0, "4x"),
    TURBO(4.0, "8x"),
}

/**
 * Relógio de reprodução puro (sem Android, sem quadro de tela).
 *
 * A UI alimenta [advance] com o delta real entre quadros e avalia a cena no
 * instante contínuo resultante; pausar, acelerar ou saltar para um evento só
 * muda o instante, nunca o estado — placar e relógio vêm do prefixo de
 * eventos naquele instante (ver [MatchSceneDirector]), então nenhum salto
 * dessincroniza a cena.
 */
class MatchPlaybackClock(
    val durationMinute: Double,
    private val eventCulminationMinutes: List<Double> = emptyList(),
) {
    init {
        require(durationMinute >= 0.0) {
            "MatchPlaybackClock.durationMinute negativo: $durationMinute"
        }
    }

    var timeMinute: Double = 0.0
        private set

    var speed: PlaybackSpeed = PlaybackSpeed.NORMAL

    var playing: Boolean = false
        private set

    val finished: Boolean get() = timeMinute >= durationMinute

    fun play() {
        if (!finished) playing = true
    }

    fun pause() {
        playing = false
    }

    fun toggle() {
        if (playing) pause() else play()
    }

    /**
     * Avança pelo delta real dado e devolve o novo instante. Delta negativo
     * ou não finito é ignorado (quadro defeituoso não volta o relógio).
     */
    fun advance(realDeltaSeconds: Double): Double {
        if (!playing || realDeltaSeconds <= 0.0 || realDeltaSeconds.isNaN() ||
            realDeltaSeconds.isInfinite()
        ) {
            return timeMinute
        }
        timeMinute = (timeMinute + realDeltaSeconds * speed.matchMinutesPerRealSecond)
            .coerceIn(0.0, durationMinute)
        if (finished) playing = false
        return timeMinute
    }

    /** Salto livre na linha do tempo, limitado à duração. */
    fun seekTo(timeMinute: Double): Double {
        this.timeMinute = timeMinute.coerceIn(0.0, durationMinute)
        if (finished) playing = false
        return this.timeMinute
    }

    /**
     * Salto para a culminação de um evento pelo índice: o placar exibido já
     * inclui o evento e o próximo ainda não entrou.
     */
    fun seekToEvent(eventIndex: Int): Double {
        require(eventIndex in eventCulminationMinutes.indices) {
            "MatchPlaybackClock: índice de evento fora da lista: $eventIndex"
        }
        return seekTo(eventCulminationMinutes[eventIndex])
    }

    fun restart() {
        timeMinute = 0.0
        playing = false
    }
}
