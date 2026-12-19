package com.kaiser.promanager.core.finance

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.season.CompetitionPrizePolicy

/**
 * Premiação final por competição: as 8 ligas + os 8 Estaduais.
 *
 * A fórmula é a de [CompetitionPrizePolicy]: prêmio =
 * `base + (nº de clubes − posição) × passo + bônus de campeão`.
 *
 * Recalibração de economia anual (17 dez 2026, medida em Python sobre
 * o pacote v1 por `tools/medir_economia_anual.py`): com os valores
 * anteriores o clube mediano lucrava €5,9–90,6 mi/ano antes de
 * transferências e o mundo somava +€5,24 bi/ano — prêmio de desenho
 * enriquecendo o mundo inteiro, sobretudo Premier League/La Liga/
 * Bundesliga. A regra registrada do ajuste: achatar a distribuição
 * (base maior em relação ao passo/bônus onde a dispersão de folha é
 * alta) mirando o quartil inferior perto de zero e a mediana com
 * folga modesta sobre os custos anuais, campeão lucrando, sem tocar
 * em patrocínio/folha da fonte. MLS é a exceção declarada: o prêmio
 * já era baixo e o excedente mediano vem de patrocínio/bilheteria.
 *
 * | Competição    | Último | Campeão | Leitura |
 * |---------------|-------:|--------:|---------|
 * | Premier League| €27,0M |  €56,0M | topo, sem enriquecer a liga inteira |
 * | Serie A       | €34,0M |  €43,7M | base alta contra a folha alta da fonte |
 * | Ligue 1       | €11,0M |  €24,5M | |
 * | Brasileirão   | €11,0M |  €23,6M | + Estadual €0,3M–€1,3M por cima |
 * | La Liga       |  €9,0M |  €18,7M | patrocínio/bilheteria já cobrem a mediana |
 * | Championship  |  €9,0M |  €16,8M | acesso vale o salto para a PL |
 * | Bundesliga    |  €6,0M |  €15,1M | patrocínio/bilheteria já cobrem a mediana |
 * | MLS           |  €2,5M |   €6,0M | liga de teto salarial, prêmio baixo |
 * | Estadual      |  €0,3M |   €1,3M | modesto: aquece o ano, não sustenta clube |
 *
 * A progressão de temporada paga exatamente uma vez por competição/
 * temporada usando esta política (chave de evento própria); o lançamento
 * no ledger financeiro é responsabilidade de quem integra os dois lados.
 */
object PrizePolicies {

    fun defaults(): Map<CompetitionId, CompetitionPrizePolicy> {
        val estadual = CompetitionPrizePolicy(
            basePrizeEur = 300_000L,
            positionStepEur = 100_000L,
            championBonusEur = 500_000L,
        )
        val leagues = mapOf(
            CompetitionDefinitions.PREMIER_LEAGUE.id to CompetitionPrizePolicy(
                basePrizeEur = 27_000_000L,
                positionStepEur = 1_000_000L,
                championBonusEur = 10_000_000L,
            ),
            CompetitionDefinitions.CHAMPIONSHIP.id to CompetitionPrizePolicy(
                basePrizeEur = 9_000_000L,
                positionStepEur = 250_000L,
                championBonusEur = 2_000_000L,
            ),
            CompetitionDefinitions.LA_LIGA.id to CompetitionPrizePolicy(
                basePrizeEur = 9_000_000L,
                positionStepEur = 300_000L,
                championBonusEur = 4_000_000L,
            ),
            CompetitionDefinitions.BUNDESLIGA.id to CompetitionPrizePolicy(
                basePrizeEur = 6_000_000L,
                positionStepEur = 300_000L,
                championBonusEur = 4_000_000L,
            ),
            CompetitionDefinitions.SERIE_A.id to CompetitionPrizePolicy(
                basePrizeEur = 34_000_000L,
                positionStepEur = 300_000L,
                championBonusEur = 4_000_000L,
            ),
            CompetitionDefinitions.LIGUE_1.id to CompetitionPrizePolicy(
                basePrizeEur = 11_000_000L,
                positionStepEur = 500_000L,
                championBonusEur = 5_000_000L,
            ),
            CompetitionDefinitions.BRASILEIRAO.id to CompetitionPrizePolicy(
                basePrizeEur = 11_000_000L,
                positionStepEur = 400_000L,
                championBonusEur = 5_000_000L,
            ),
            CompetitionDefinitions.MLS.id to CompetitionPrizePolicy(
                basePrizeEur = 2_500_000L,
                positionStepEur = 50_000L,
                // 30 clubes: 2,5 + 29 x 0,05 + 2,0 = €5,95M ao campeão,
                // o €6,0M da tabela da recalibração registrada.
                championBonusEur = 2_000_000L,
            ),
        )
        val estaduais = CompetitionDefinitions.ESTADUAIS.associate { it.id to estadual }
        return leagues + estaduais
    }
}
