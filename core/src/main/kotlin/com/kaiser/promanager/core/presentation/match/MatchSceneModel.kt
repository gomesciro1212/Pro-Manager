package com.kaiser.promanager.core.presentation.match

import com.kaiser.promanager.core.match.MatchEvent
import com.kaiser.promanager.core.match.MatchInput
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position

/**
 * Modelo de apresentação 2D da partida (campo horizontal).
 *
 * Contrato central: a apresentação NUNCA decide resultado e NUNCA consome o
 * RNG do mundo. Ela só encena, de forma determinística, os eventos que o
 * motor de partida já produziu ([MatchEvent]).
 * A mesma entrada (escalações, presets e lista de eventos) gera exatamente a
 * mesma cena em qualquer instante, em qualquer aparelho, sem estado acumulado
 * de simulação: buscar (seek) para um evento ou mudar a velocidade não
 * dessincroniza placar nem relógio, porque placar, relógio, escalação em
 * campo e fase exibidos em um instante derivam apenas do prefixo de eventos
 * já culminados até aquele instante.
 *
 * Coordenadas normalizadas do campo horizontal:
 * - `x` 0..1 ao longo do comprimento; o mandante defende o gol da esquerda
 *   (x=0) e ataca para a direita (x=1) durante o jogo inteiro. Não há troca
 *   de lados no intervalo: é uma decisão de legibilidade da apresentação
 *   (placar, escudos e direção de ataque estáveis na tela), não um fato do
 *   motor.
 * - `y` 0..1 ao longo da largura; y=0 é a lateral de cima da tela (flanco
 *   esquerdo do mandante) e y=1 a lateral de baixo.
 *
 * Orçamento de fluidez (Redmi 12, requisito do documento-mestre):
 * - A cena é uma função fechada do instante: avaliar um quadro custa
 *   O(22 agentes + sobreposições de evento ativas), sem integrar física e
 *   sem depender do quadro anterior. Não há tick de simulação de mundo na
 *   apresentação; o relógio de reprodução avança em tempo contínuo e a UI
 *   avalia a função no ritmo de desenho (interpolação é a própria função,
 *   com easing suave em todas as transições).
 * - Para sincronizar comentários/eventos com a cena, a UI deve acumular o
 *   tempo real e processar marcos em tick fixo de
 *   [PresentationBudget.EVENT_TICK_HZ] Hz, desenhando entre ticks com o
 *   instante contínuo (sem esperar o próximo tick para mover os agentes).
 * - O caminho de desenho não aloca: [MatchSceneDirector.fillBuffer] escreve
 *   posições em arrays reutilizáveis de um [SceneBuffer] criado uma vez.
 *   [MatchSceneDirector.sceneAt] aloca objetos imutáveis e serve para
 *   estado de UI/testes, não para o laço de desenho por quadro.
 * - Pré-cálculo (instantes dos eventos, estados por prefixo, ondas de posse
 *   ambiente) acontece uma vez na construção do diretor, fora do caminho de
 *   desenho.
 */
object PresentationBudget {
    /** Tick fixo recomendado para processar marcos de evento/comentário. */
    const val EVENT_TICK_HZ: Int = 30

    /** Agentes em cena: 11 vagas por time, sempre presentes no snapshot. */
    const val AGENT_COUNT: Int = 22

    /**
     * Duração da coreografia de um evento comum, em minutos de jogo.
     * 0,22: com 0,18 quem dá a assistência convergia para o ponto do
     * passe perto do limite de salto entre quadros próximos.
     */
    const val EVENT_WINDOW_MINUTES: Double = 0.22

    /** Duração da acomodação após a culminação de um evento comum. */
    const val EVENT_RECOVERY_MINUTES: Double = 0.22
}

/** Ponto normalizado do campo. Valores sempre dentro de 0..1. */
data class PitchPoint(val x: Double, val y: Double) {
    init {
        require(x in 0.0..1.0) { "PitchPoint.x fora de 0..1: $x" }
        require(y in 0.0..1.0) { "PitchPoint.y fora de 0..1: $y" }
    }

    companion object {
        val CENTER: PitchPoint = PitchPoint(0.5, 0.5)
    }
}

/**
 * Fase de encenação exibida. As fases pedidas no alinhamento são
 * [BUILD_UP] (saída de bola), [POSITIONAL_ATTACK] (ataque posicional),
 * [TRANSITION] (transição), [SET_PIECE] (bola parada),
 * [PENALTY_SHOOTOUT] (pênaltis), [HALF_TIME] (intervalo) e [FULL_TIME]
 * (fim). [KICKOFF], [CHANCE] e [STOPPAGE] cobrem saída inicial/reinício,
 * finalização e paralisações (cartão, lesão, substituição).
 */
enum class MatchPhase {
    KICKOFF,
    BUILD_UP,
    POSITIONAL_ATTACK,
    TRANSITION,
    SET_PIECE,
    CHANCE,
    GOAL_CELEBRATION,
    STOPPAGE,
    HALF_TIME,
    PENALTY_SHOOTOUT,
    FULL_TIME,
}

/** Período do relógio exibido, separado da fase de encenação. */
enum class MatchPeriod {
    FIRST_HALF,
    HALF_TIME,
    SECOND_HALF,
    EXTRA_TIME,
    PENALTY_SHOOTOUT,
    FULL_TIME,
}

/**
 * Situação da vaga em cena. O snapshot sempre traz 22 agentes (11 vagas por
 * time): quem foi expulso ou saiu lesionado sem substituto continua presente
 * como agente fora de jogo junto à lateral, com [ON_PITCH] falso na leitura
 * da UI, em vez de sumir da lista e quebrar índices estáveis de desenho.
 */
enum class AgentStatus {
    ON_PITCH,
    SENT_OFF,
    INJURED_OFF,
}

/** Um agente (vaga) em um instante da cena. */
data class AgentSnapshot(
    /** Índice estável 0..21: 0..10 mandante, 11..21 visitante. */
    val slotIndex: Int,
    val side: MatchSide,
    /** Jogador que ocupa a vaga neste instante (troca na substituição). */
    val playerId: PlayerId,
    /** Função exercida na vaga neste instante. */
    val assignedPosition: Position,
    val position: PitchPoint,
    val status: AgentStatus,
    /** Com a bola nos pés neste instante (leitura de encenação). */
    val hasBall: Boolean,
    /** Caído no gramado durante a coreografia de uma lesão. */
    val isDown: Boolean,
) {
    val isOnPitch: Boolean get() = status == AgentStatus.ON_PITCH
}

/** Bola em um instante da cena. [height] 0..1 é só arco visual do chute. */
data class BallSnapshot(
    val position: PitchPoint,
    /** Altura visual normalizada (0 = no chão). Não é física. */
    val height: Double,
    /** Time com a posse na encenação; `null` com a bola em voo no chute. */
    val ownerSide: MatchSide?,
    /** Jogador com a bola, quando identificável pela proximidade. */
    val ownerPlayerId: PlayerId?,
    val inFlight: Boolean,
)

/**
 * Cena completa em um instante. Placar, relógio, período e escalação vêm do
 * prefixo de eventos culminados até [timeMinute]; posições são a encenação
 * contínua desse estado (ver [MatchSceneDirector]).
 */
data class SceneSnapshot(
    /** Instante na linha do tempo de apresentação, em minutos de jogo. */
    val timeMinute: Double,
    /** Minuto exibido no relógio (0..120, com prorrogação). */
    val clockMinute: Int,
    val period: MatchPeriod,
    val phase: MatchPhase,
    val homeGoals: Int,
    val awayGoals: Int,
    /** Placar da disputa de pênaltis, quando já culminada; senão `null`. */
    val homeShootoutGoals: Int?,
    val awayShootoutGoals: Int?,
    /** Posse na encenação ambiente (não é estatística do motor). */
    val possessionSide: MatchSide?,
    /** Exatamente 22 agentes, na ordem estável das vagas. */
    val agents: List<AgentSnapshot>,
    val ball: BallSnapshot,
    /** Índice do evento em coreografia neste instante, se houver. */
    val activeEventIndex: Int?,
    /**
     * Reposição declarada em curso (bola parada, pênaltis, saída de bola):
     * a UI pode reforçar a transição visual. O movimento continua
     * interpolado; não há teleporte nem mesmo aqui.
     */
    val declaredReset: Boolean,
) {
    init {
        require(agents.size == PresentationBudget.AGENT_COUNT) {
            "SceneSnapshot exige 22 agentes, veio ${agents.size}"
        }
    }
}

/**
 * Entrada da apresentação: a mesma escalação/presets que o motor recebeu e
 * os eventos detalhados que ele produziu. Nada aqui é sorteado de novo.
 */
data class MatchPresentationInput(
    val match: MatchInput,
    val events: List<MatchEvent>,
)

/** Marco de evento na linha do tempo, para salto direto e lista de lances. */
data class EventMarker(
    val eventIndex: Int,
    /** Minuto do evento no motor (0..120, com prorrogação). */
    val minute: Int,
    /** Instante em que a coreografia do evento começa. */
    val startMinute: Double,
    /**
     * Instante em que o evento culmina (gol entra, troca se efetiva etc.).
     * Saltar para o evento leva a este instante: placar e relógio já
     * refletem o evento, sem adiantar o próximo.
     */
    val culminationMinute: Double,
    val kind: EventMarkerKind,
)

enum class EventMarkerKind {
    KICK_OFF,
    CHANCE,
    GOAL,
    YELLOW_CARD,
    RED_CARD,
    INJURY,
    SUBSTITUTION,
    PRESET_CHANGE,
    HALF_TIME,
    PENALTY_SHOOTOUT,
    FULL_TIME,
}

/**
 * Buffers reutilizáveis de desenho. Criar uma vez e reutilizar a cada
 * quadro com [MatchSceneDirector.fillBuffer]: nenhum array novo é alocado
 * no caminho de desenho. Não é seguro para uso concorrente; um buffer por
 * superfície de desenho.
 */
class SceneBuffer {
    /** Posições x dos 22 agentes, na ordem das vagas. */
    val agentX: FloatArray = FloatArray(PresentationBudget.AGENT_COUNT)

    /** Posições y dos 22 agentes, na ordem das vagas. */
    val agentY: FloatArray = FloatArray(PresentationBudget.AGENT_COUNT)

    /** 1 quando a vaga está em jogo, 0 quando expulsa/lesionada fora. */
    val agentOnPitch: IntArray = IntArray(PresentationBudget.AGENT_COUNT)

    /** 1 quando o agente está caído (coreografia de lesão). */
    val agentDown: IntArray = IntArray(PresentationBudget.AGENT_COUNT)

    var ballX: Float = 0.5f
    var ballY: Float = 0.5f
    var ballHeight: Float = 0f
    var ballInFlight: Boolean = false

    var timeMinute: Double = 0.0
    var clockMinute: Int = 0
    var period: MatchPeriod = MatchPeriod.FIRST_HALF
    var phase: MatchPhase = MatchPhase.KICKOFF
    var homeGoals: Int = 0
    var awayGoals: Int = 0
    var possessionSide: MatchSide? = null
    var activeEventIndex: Int? = null
    var declaredReset: Boolean = false

    /** Índice da vaga com a bola, ou -1. */
    var ballOwnerSlot: Int = -1

    // Rascunhos internos do diretor (não fazem parte da API de desenho).
    internal val scratchAgentX: DoubleArray = DoubleArray(PresentationBudget.AGENT_COUNT)
    internal val scratchAgentY: DoubleArray = DoubleArray(PresentationBudget.AGENT_COUNT)
    internal val targetAgentX: DoubleArray = DoubleArray(PresentationBudget.AGENT_COUNT)
    internal val targetAgentY: DoubleArray = DoubleArray(PresentationBudget.AGENT_COUNT)
    internal val ambientAgentX: DoubleArray = DoubleArray(PresentationBudget.AGENT_COUNT)
    internal val ambientAgentY: DoubleArray = DoubleArray(PresentationBudget.AGENT_COUNT)
    internal val ballScratch: DoubleArray = DoubleArray(3)
    internal val ballTarget: DoubleArray = DoubleArray(3)
    internal val ballAmbient: DoubleArray = DoubleArray(3)
    internal val relScratch: DoubleArray = DoubleArray(2)
    internal val celebScratch: DoubleArray = DoubleArray(2)

    /** Pontos de encenação do lance: chute, assistência e fim da bola. */
    internal val spotScratch: DoubleArray = DoubleArray(6)
    internal var stateIndex: Int = 0
    internal var downSlot: Int = -1
}
