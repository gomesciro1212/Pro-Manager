package com.kaiser.promanager.core.market

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.finance.FinanceEngine
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.FinancialHealth
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.text.PtBrFormat
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Valor de mercado derivado — nunca `overall × constante`.
 *
 * O valor nasce de componentes auditáveis, cada um com uma linha legível em
 * [Estimate.explanation]:
 *
 * 1. **Qualidade**: curva exponencial sobre o overall *atual* (overall 55 ≈
 *    €0,25M; 70 ≈ €2,8M; 80 ≈ €13,7M; 85 ≈ €30M; 90 ≈ €68M; 92 ≈ €93M),
 *    combinada por média geométrica com o valor da base de dados
 *    (Transfermarkt) quando ele existe — a base ancora, a curva impede que
 *    um valor velho congele o jogador para sempre. Potencial acima do
 *    overall adiciona prêmio de projeção enquanto o jogador é jovem.
 * 2. **Idade**: pico entre 24 e 28 anos; veterano desvaloriza rápido.
 *    A idade usada é `PlayerBase.age` — esta API não recebe a idade
 *    corrente da carreira, então ela é uma aproximação documentada: o
 *    integrador pode passar bases já envelhecidas se quiser precisão.
 * 3. **Contrato restante**: contrato longo protege o vendedor; último ano
 *    derruba o preço; agente livre tem valor intrínseco, mas preço pedido
 *    zero (não há taxa).
 * 4. **Desempenho**: nota média e minutos da temporada contra o esperado.
 * 5. **Escassez**: posição (centroavante custa mais que goleiro) e quantos
 *    jogadores comparáveis ou melhores existem no mundo na mesma posição.
 * 6. **Necessidade do comprador**: profundidade e qualidade que ele já tem
 *    na posição — quem precisa paga mais.
 * 7. **Finanças do vendedor**: clube em crise vende mais barato; listado
 *    para transferência também. O *preço pedido* ([Estimate.askingPriceEur])
 *    ainda aplica a postura do vendedor (titular absoluto de clube saudável
 *    pede acima do valor; reserva listada pede abaixo).
 * 8. **Nível do comprador** como proxy da reputação da liga dele: esta API
 *    não recebe `ClubBase`/liga, então o nível é lido da força média do
 *    elenco comprador — clube de elite paga prêmio de mercado, clube
 *    modesto compra com desconto.
 * 9. **Compressão de elite**: acima de €60M o excedente vale 55%. Sem ela,
 *    idade/posição/escassez/postura empilham sobre um valor da fonte que
 *    já precifica esses fatores e o pedido do topo passa de qualquer
 *    orçamento do mundo (réplica sobre a base v1: Haaland €301M contra
 *    orçamento máximo de €160M). Com ela, o topo continua recorde
 *    (€201M) sem congelar o mercado de elite; a mediana não muda.
 */
object PlayerValuation {

    data class Estimate(
        val valueEur: Long,
        val askingPriceEur: Long,
        val explanation: List<String>,
    )

    private const val MIN_VALUE_EUR: Long = 25_000L

    /**
     * Cache de uma entrada das varreduras de mundo de [estimate]
     * (comparáveis por posição e elenco do comprador), por identidade
     * dos mapas de jogadores/bases — mesma ressalva do
     * ValidationCache. Estimativas em rajada sobre o mesmo estado
     * (shortlist da IA, respostas da CPU) varriam o mundo inteiro por
     * jogador; os valores derivados são os mesmos da varredura.
     */
    private var cachedPlayers: Map<PlayerId, com.kaiser.promanager.core.model.PlayerCareerState>? = null
    private var cachedPlayersSize: Int = -1
    private var cachedBases: Map<PlayerId, PlayerBase>? = null
    private var cachedBasesSize: Int = -1
    private var cachedOverallsByPosition: Map<Position, IntArray> = emptyMap()
    private var cachedSquadsByClub:
        Map<ClubId, List<com.kaiser.promanager.core.model.PlayerCareerState>> = emptyMap()

    private fun ensureWorldCache(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
    ) {
        synchronized(this) {
            if (cachedPlayers === career.players &&
                cachedPlayersSize == career.players.size &&
                cachedBases === playerBases &&
                cachedBasesSize == playerBases.size
            ) {
                return
            }
            // Diff contra o mapa cacheado (mesmas bases): entre duas
            // estimativas o mundo muda de poucos jogadores (um acordo
            // executado), e reconstruir comparáveis/elencos varria e
            // ordenava o mundo inteiro por estimativa. Só entradas com
            // referência trocada são ajustadas; mudança em massa ou
            // bases novas caem na reconstrução completa abaixo. As
            // leituras do cache (contagem de comparáveis, tamanho/
            // máximo/top-18 do elenco) não dependem da ordem interna
            // das listas, então substituir no lugar é equivalente.
            val previous = cachedPlayers
            if (previous != null && cachedBases === playerBases &&
                cachedBasesSize == playerBases.size &&
                previous.size == career.players.size
            ) {
                val changed = ArrayList<
                    Pair<
                        com.kaiser.promanager.core.model.PlayerCareerState,
                        com.kaiser.promanager.core.model.PlayerCareerState,
                        >,
                    >()
                var tooMany = false
                for ((playerId, player) in career.players) {
                    val old = previous[playerId]
                    if (old == null) {
                        tooMany = true
                        break
                    }
                    if (old !== player &&
                        (old.clubId != player.clubId ||
                            old.currentOverall != player.currentOverall)
                    ) {
                        changed += old to player
                        if (changed.size > 128) {
                            tooMany = true
                            break
                        }
                    }
                }
                if (!tooMany) {
                    if (changed.isNotEmpty()) {
                        val overalls = HashMap(cachedOverallsByPosition)
                        val squads = HashMap(cachedSquadsByClub)
                        for ((old, player) in changed) {
                            val position =
                                playerBases[player.playerId]?.primaryPosition
                            if (position != null &&
                                old.currentOverall != player.currentOverall
                            ) {
                                val sorted = overalls[position] ?: IntArray(0)
                                overalls[position] = replaceSorted(
                                    sorted, old.currentOverall,
                                    player.currentOverall,
                                )
                            }
                            val oldClub = old.clubId
                            val newClub = player.clubId
                            if (oldClub != null && oldClub == newClub) {
                                val squad = squads[oldClub]?.toMutableList()
                                if (squad != null) {
                                    val index = squad.indexOfFirst { it === old }
                                    if (index >= 0) squad[index] = player
                                    squads[oldClub] = squad
                                }
                            } else {
                                if (oldClub != null) {
                                    val squad = squads[oldClub]?.toMutableList()
                                    if (squad != null) {
                                        val index =
                                            squad.indexOfFirst { it === old }
                                        if (index >= 0) squad.removeAt(index)
                                        squads[oldClub] = squad
                                    }
                                }
                                if (newClub != null) {
                                    val squad = squads[newClub]
                                        ?.toMutableList() ?: mutableListOf()
                                    squad += player
                                    squads[newClub] = squad
                                }
                            }
                        }
                        cachedOverallsByPosition = overalls
                        cachedSquadsByClub = squads
                    }
                    cachedPlayers = career.players
                    cachedPlayersSize = career.players.size
                    return
                }
            }
            val overalls = HashMap<Position, MutableList<Int>>()
            val squads = HashMap<
                ClubId,
                MutableList<com.kaiser.promanager.core.model.PlayerCareerState>,
                >()
            for (player in career.players.values) {
                val playerBase = playerBases[player.playerId]
                if (playerBase != null) {
                    overalls.getOrPut(playerBase.primaryPosition) {
                        mutableListOf()
                    } += player.currentOverall
                }
                val clubId = player.clubId
                if (clubId != null) {
                    squads.getOrPut(clubId) { mutableListOf() } += player
                }
            }
            cachedOverallsByPosition = overalls.mapValues { (_, values) ->
                values.sorted().toIntArray()
            }
            cachedSquadsByClub = squads
            cachedPlayers = career.players
            cachedPlayersSize = career.players.size
            cachedBases = playerBases
            cachedBasesSize = playerBases.size
        }
    }

    /** Array ordenado com uma ocorrência de [oldValue] trocada por [newValue]. */
    private fun replaceSorted(
        sorted: IntArray,
        oldValue: Int,
        newValue: Int,
    ): IntArray {
        val result = IntArray(sorted.size)
        var removed = false
        var write = 0
        for (value in sorted) {
            if (!removed && value == oldValue) {
                removed = true
                continue
            }
            result[write++] = value
        }
        if (!removed) return sorted
        // Insere newValue mantendo a ordem (desloca a cauda maior).
        var insertAt = write
        while (insertAt > 0 && result[insertAt - 1] > newValue) {
            result[insertAt] = result[insertAt - 1]
            insertAt--
        }
        result[insertAt] = newValue
        return result
    }

    /** Quantos valores do array ordenado são >= [threshold]. */
    private fun countAtLeast(sorted: IntArray, threshold: Int): Int {
        var low = 0
        var high = sorted.size
        while (low < high) {
            val mid = (low + high) / 2
            if (sorted[mid] < threshold) low = mid + 1 else high = mid
        }
        return sorted.size - low
    }

    fun estimate(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        playerId: PlayerId,
        buyerClubId: ClubId?,
        date: GameDate,
        seasonYear: Int,
    ): Estimate = estimateInternal(
        career, playerBases, playerId, buyerClubId, date, seasonYear,
        explain = true,
    )

    /**
     * Só o preço pedido, mesma aritmética de [estimate] sem montar as
     * linhas de explicação (formatação PT-BR por estimativa era custo
     * puro nos laços da IA, que nunca leem a explicação).
     */
    internal fun askingPriceEur(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        playerId: PlayerId,
        buyerClubId: ClubId?,
        date: GameDate,
        seasonYear: Int,
    ): Long = estimateInternal(
        career, playerBases, playerId, buyerClubId, date, seasonYear,
        explain = false,
    ).askingPriceEur

    private fun estimateInternal(
        career: CareerState,
        playerBases: Map<PlayerId, PlayerBase>,
        playerId: PlayerId,
        buyerClubId: ClubId?,
        date: GameDate,
        seasonYear: Int,
        explain: Boolean,
    ): Estimate {
        val base = playerBases[playerId]
        val state = career.players[playerId]
        if (base == null || state == null) {
            return Estimate(0L, 0L, listOf("Jogador desconhecido na base ou na carreira."))
        }

        val explanation = mutableListOf<String>()
        val overall = state.currentOverall

        // 1) Qualidade: curva exponencial + âncora da base + projeção.
        val curveValue = 250_000.0 * exp((overall - 55) * 0.16)
        var value = if (base.marketValueEur > 0L) {
            val blended = sqrt(curveValue * base.marketValueEur.toDouble())
            if (explain) explanation += "Qualidade (overall $overall): curva de ${PtBrFormat.eurMillions(curveValue)} " +
                "combinada ao valor da base de ${PtBrFormat.eurMillions(base.marketValueEur.toDouble())}."
            blended
        } else {
            if (explain) explanation += "Qualidade (overall $overall): curva de ${PtBrFormat.eurMillions(curveValue)} " +
                "(sem valor de base para ancorar)."
            curveValue
        }
        val upside = max(0, state.currentPotential - overall)
        if (upside > 0 && base.age <= 27) {
            val youthWeight = when {
                base.age <= 21 -> 1.0
                base.age <= 24 -> 0.7
                else -> 0.4
            }
            val factor = 1.0 + min(0.30, upside * 0.02) * youthWeight
            value *= factor
            if (explain) explanation += "Projeção: potencial ${state.currentPotential} aos ${base.age} anos " +
                "(${percent(factor)})."
        }

        // 2) Idade (aproximação documentada: idade da base).
        val ageFactor = ageFactor(base.age)
        value *= ageFactor
        if (explain) explanation += "Idade ${base.age} anos (${percent(ageFactor)})."

        // 3) Contrato restante.
        val isFreeAgent = state.clubId == null
        val contract = state.contract
        if (isFreeAgent || contract == null) {
            if (explain) explanation += "Sem contrato vigente: valor intrínseco, sem taxa de transferência."
        } else {
            val yearsLeft = contract.untilSeasonYear - seasonYear
            val contractFactor = when {
                yearsLeft >= 4 -> 1.05
                yearsLeft == 3 -> 1.00
                yearsLeft == 2 -> 0.88
                yearsLeft == 1 -> 0.65
                yearsLeft == 0 -> 0.35
                else -> 0.15
            }
            value *= contractFactor
            if (explain) explanation += "Contrato até ${contract.untilSeasonYear} " +
                "(${PtBrFormat.plural(yearsLeft, "temporada restante", "temporadas restantes")}, ${percent(contractFactor)})."
        }

        // 4) Desempenho na temporada.
        val stats = state.stats
        if (stats.ratedAppearances >= 5) {
            val rating = stats.averageRating
            var performanceFactor = 1.0 + (rating - 6.8) * 0.12
            if (stats.appearances >= 15) performanceFactor += 0.03
            performanceFactor = performanceFactor.coerceIn(0.80, 1.25)
            value *= performanceFactor
            if (explain) explanation += "Desempenho: nota média ${PtBrFormat.decimal1(rating)} em " +
                "${stats.appearances} jogos (${percent(performanceFactor)})."
        } else {
            if (explain) explanation += "Desempenho: amostra pequena na temporada " +
                "(${stats.appearances} jogos), sem ajuste."
        }

        // 5) Escassez da posição no mundo.
        val positionFactor = positionFactor(base.primaryPosition)
        value *= positionFactor
        ensureWorldCache(career, playerBases)
        // O próprio jogador está no array da posição e sempre conta
        // (>= overall - 2): desconta 1, como a varredura que o excluía.
        val comparable = countAtLeast(
            cachedOverallsByPosition[base.primaryPosition] ?: IntArray(0),
            overall - 2,
        ) - 1
        val scarcityFactor = when {
            comparable <= 5 -> 1.18
            comparable <= 15 -> 1.10
            comparable <= 30 -> 1.04
            comparable <= 60 -> 1.00
            else -> 0.94
        }
        value *= scarcityFactor
        if (explain) explanation += "Escassez: posição ${base.primaryPosition} (${percent(positionFactor)}); " +
            "$comparable jogador(es) comparável(is) ou melhor(es) no mundo " +
            "(${percent(scarcityFactor)})."

        // 6) Necessidade do comprador + 8) nível do comprador.
        if (buyerClubId != null && buyerClubId != state.clubId) {
            val buyerSquad = cachedSquadsByClub[buyerClubId] ?: emptyList()
            val atPosition = buyerSquad.filter {
                playerBases[it.playerId]?.primaryPosition == base.primaryPosition
            }
            var needFactor = when {
                atPosition.size <= 1 -> 1.15
                atPosition.size == 2 -> 1.07
                atPosition.size >= 4 -> 0.95
                else -> 1.00
            }
            val bestAtPosition = atPosition.maxOfOrNull { it.currentOverall }
            if (bestAtPosition != null) {
                when {
                    overall >= bestAtPosition + 3 -> needFactor += 0.10
                    overall <= bestAtPosition - 5 -> needFactor -= 0.08
                }
            }
            needFactor = needFactor.coerceIn(0.85, 1.30)
            value *= needFactor
            if (explain) explanation += "Necessidade do comprador: ${atPosition.size} jogador(es) na posição" +
                (if (bestAtPosition != null) ", melhor overall $bestAtPosition" else "") +
                " (${percent(needFactor)})."

            val buyerLevel = buyerSquad
                .sortedByDescending { it.currentOverall }
                .take(18)
                .let { top -> if (top.isEmpty()) 65.0 else top.sumOf { it.currentOverall }.toDouble() / top.size }
            val levelFactor = when {
                buyerLevel >= 82.0 -> 1.12
                buyerLevel >= 78.0 -> 1.06
                buyerLevel >= 74.0 -> 1.00
                buyerLevel >= 70.0 -> 0.95
                else -> 0.90
            }
            value *= levelFactor
            if (explain) explanation += "Nível do comprador (força média do elenco " +
                "${PtBrFormat.decimal1(buyerLevel)}): ${percent(levelFactor)}."
        }

        // 7) Finanças e postura do vendedor -> desconto no valor e preço pedido.
        val sellerClubId = state.loan?.parentClubId ?: state.clubId
        var askingFactor = 1.0
        if (sellerClubId != null && career.clubs.containsKey(sellerClubId)) {
            val health = FinanceEngine.healthFor(career, sellerClubId)
            val financeFactor = when (health) {
                FinancialHealth.HEALTHY -> 1.0
                FinancialHealth.WATCH -> 0.98
                FinancialHealth.RESTRICTED -> 0.93
                FinancialHealth.CRISIS -> 0.85
                FinancialHealth.ADMINISTRATION -> 0.78
            }
            if (financeFactor != 1.0) {
                value *= financeFactor
                if (explain) explanation += "Finanças do vendedor ($health): ${percent(financeFactor)}."
            }
            if (state.transferListed) {
                value *= 0.90
                askingFactor = 0.95
                if (explain) explanation += "Listado para transferência: desconto de 10% e pedido abaixo do valor."
            } else {
                askingFactor = when (state.squadRole) {
                    SquadRole.KEY_PLAYER -> 1.25
                    SquadRole.FIRST_TEAM -> 1.12
                    SquadRole.ROTATION -> 1.05
                    SquadRole.BACKUP -> 0.95
                    SquadRole.YOUTH -> 0.95
                }
                if (health == FinancialHealth.HEALTHY && state.squadRole == SquadRole.KEY_PLAYER) {
                    askingFactor += 0.05
                }
                if (explain) explanation += "Postura do vendedor (papel de ${state.squadRole.labelPt}): " +
                    "pede ${percent(askingFactor)} do valor."
            }
        }

        val compressed = compressElite(value)
        if (compressed < value) {
            if (explain) explanation += "Compressão de elite: acima de € 60,0 mi o excedente vale 55% " +
                "(${PtBrFormat.eurMillions(value)} -> ${PtBrFormat.eurMillions(compressed)})."
        }
        val roundedValue = max(MIN_VALUE_EUR, roundMoney(compressed))
        val asking = if (isFreeAgent) {
            0L
        } else {
            max(MIN_VALUE_EUR, roundMoney(roundedValue * askingFactor))
        }
        if (isFreeAgent) {
            if (explain) explanation += "Agente livre: preço pedido ${PtBrFormat.eur(0L)} (só bônus e salário)."
        }
        // A data entra na leitura para o recibo ser datado e auditável.
        if (explain) explanation += "Avaliação em ${PtBrFormat.date(date)} para a temporada $seasonYear."
        return Estimate(roundedValue, asking, explanation)
    }

    /** Fator de idade: pico 24–28, queda acelerada depois dos 30. */
    internal fun ageFactor(age: Int): Double = when {
        age <= 18 -> 0.80
        age == 19 -> 0.88
        age == 20 -> 0.95
        age == 21 -> 1.02
        age <= 23 -> 1.08
        age <= 28 -> 1.12
        age == 29 -> 1.05
        age == 30 -> 0.95
        age == 31 -> 0.82
        age == 32 -> 0.68
        age == 33 -> 0.55
        age == 34 -> 0.43
        age == 35 -> 0.34
        age == 36 -> 0.27
        age == 37 -> 0.21
        else -> 0.16
    }

    /** Fator estrutural da posição: gol e criação custam mais que defender. */
    internal fun positionFactor(position: Position): Double = when (position) {
        Position.GK -> 0.75
        Position.RB, Position.LB, Position.RWB, Position.LWB -> 0.92
        Position.CB -> 0.95
        Position.DM -> 0.98
        Position.CM -> 1.00
        Position.RM, Position.LM -> 1.02
        Position.AM -> 1.05
        Position.RW, Position.LW -> 1.08
        Position.CF -> 1.12
        Position.ST -> 1.15
    }

    /** Compressão progressiva do topo: excedente acima de €60M vale 55%. */
    internal fun compressElite(value: Double): Double =
        if (value <= 60_000_000.0) value
        else 60_000_000.0 + (value - 60_000_000.0) * 0.55

    /** Arredonda para €10 mil (abaixo de €10M) ou €50 mil (acima). */
    internal fun roundMoney(value: Double): Long {
        val step = if (value >= 10_000_000.0) 50_000.0 else 10_000.0
        return (value / step).roundToLong() * step.toLong()
    }

    /** Fator como percentual legível: 1.12 -> "+12%", 0.85 -> "-15%". */
    private fun percent(factor: Double): String {
        val points = ((factor - 1.0) * 100.0).roundToLong()
        return if (points >= 0) "+$points%" else "$points%"
    }
}
