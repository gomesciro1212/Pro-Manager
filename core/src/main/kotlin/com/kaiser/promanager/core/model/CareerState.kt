package com.kaiser.promanager.core.model

import com.kaiser.promanager.core.rng.RngStateSnapshot

/**
 * Estado de carreira: tudo o que muda jogando, separado da base imutável
 * ([PlayerBase], [ClubBase], [LeagueBase]).
 *
 * A base é o pacote de dados versionado; o estado é o save. Um jogador é
 * sempre `PlayerBase` (quem ele é) + [PlayerCareerState] (como ele está).
 * Overall/potencial atuais vivem aqui porque evoluem; os da base são o
 * ponto de partida.
 */

/**
 * Lesão em curso, fonte única de verdade. `null` em
 * [PlayerCareerState.injury] = apto. A recuperação anda em dias
 * ([daysRemaining]); [weeksRemaining] é leitura derivada para exibição.
 */
data class InjuryState(
    /** Tipo legível da lesão (ex.: "lesão muscular"). */
    val type: String,
    /** Dias restantes estimados de recuperação, >= 0. */
    val daysRemaining: Int,
    /** Causa legível: carga acumulada, intensidade, choque... */
    val cause: String = "",
    /** Dia (epochDay) em que a lesão aconteceu; -1 = desconhecido (migração). */
    val occurredEpochDay: Long = -1L,
) {
    init {
        require(type.isNotBlank()) { "InjuryState.type vazio" }
        require(daysRemaining >= 0) { "InjuryState.daysRemaining negativo: $daysRemaining" }
    }

    /** Semanas restantes (teto), para exibição. */
    val weeksRemaining: Int get() = (daysRemaining + 6) / 7
}

data class ContractState(
    /** Último ano de temporada do contrato (ex.: 2028 = até o fim de 2027/28). */
    val untilSeasonYear: Int,
    val weeklyWageEur: Long,
    /** Cláusula de rescisão, se existir. */
    val releaseClauseEur: Long? = null,
    /** Percentual de venda futura devido a [sellOnClubId], 0..50. */
    val sellOnPercent: Int = 0,
    val sellOnClubId: ClubId? = null,
) {
    init {
        require(untilSeasonYear in 2000..2100) {
            "ContractState.untilSeasonYear fora de 2000..2100: $untilSeasonYear"
        }
        require(weeklyWageEur >= 0L) { "ContractState.weeklyWageEur negativo: $weeklyWageEur" }
        if (releaseClauseEur != null) {
            require(releaseClauseEur >= 0L) {
                "ContractState.releaseClauseEur negativa: $releaseClauseEur"
            }
        }
        require(sellOnPercent in 0..50) {
            "ContractState.sellOnPercent fora de 0..50: $sellOnPercent"
        }
        require(sellOnPercent == 0 || sellOnClubId != null) {
            "ContractState: sell-on sem clube beneficiário"
        }
    }
}

/** Estatísticas acumuladas da temporada atual; zeradas no fim de temporada. */
data class SeasonStats(
    val appearances: Int = 0,
    val starts: Int = 0,
    val goals: Int = 0,
    val assists: Int = 0,
    val minutesPlayed: Int = 0,
    val yellowCards: Int = 0,
    val redCards: Int = 0,
    val cleanSheets: Int = 0,
    /** Soma das notas em milésimos (7250 = 7.250) nos jogos avaliados. */
    val ratingMilliTotal: Int = 0,
    /** Jogos que entraram na média de nota (minutos mínimos). */
    val ratedAppearances: Int = 0,
) {
    init {
        requireAllInRange(
            "SeasonStats", 0, Int.MAX_VALUE,
            appearances, starts, goals, assists, minutesPlayed,
            yellowCards, redCards, cleanSheets, ratingMilliTotal,
            ratedAppearances,
        )
        require(starts <= appearances) { "SeasonStats.starts maior que appearances" }
        require(ratedAppearances <= appearances) {
            "SeasonStats.ratedAppearances maior que appearances"
        }
    }

    /** Nota média da temporada; 0.0 se ainda não foi avaliado. */
    val averageRating: Double
        get() = if (ratedAppearances == 0) {
            0.0
        } else {
            ratingMilliTotal.toDouble() / 1000.0 / ratedAppearances
        }
}

data class PlayerCareerState(
    val playerId: PlayerId,
    /** Clube atual; `null` = agente livre. */
    val clubId: ClubId?,
    /** Overall atual (evolui); parte do overall da base. 1..99. */
    val currentOverall: Int,
    /** Potencial atual (evolui/é reestimado); parte do potencial da base. 1..99. */
    val currentPotential: Int,
    /** Condição física, 0..100 (100 = inteiro). */
    val fitness: Int = 100,
    /** Moral exibida, 0..100 (50 = neutro). */
    val morale: Int = 50,
    /**
     * Resíduo fracionário da moral, em milésimos (0..999): a moral
     * interna é `morale + moraleProgressMilli / 1000`. Sem ele, delta
     * de partida menor que 0,5 arredondava para zero a cada jogo e
     * salário/papel não moviam ninguém, enquanto desvio de minutos
     * virava degrau inteiro semanal (réplica de moral/forma).
     */
    val moraleProgressMilli: Int = 0,
    /** Forma recente, 0..100 (50 = no esperado para o nível dele). */
    val form: Int = 50,
    val injury: InjuryState? = null,
    val contract: ContractState? = null,
    val stats: SeasonStats = SeasonStats(),
    /** Fadiga acumulada de calendário/preset, 0..100. Recupera com descanso. */
    val accumulatedFatigue: Int = 0,
    /** Suspensões e cartões por competição (fonte única). */
    val suspensions: List<SuspensionState> = emptyList(),
    /** Papel no elenco; alimenta expectativa de minutos e moral. */
    val squadRole: SquadRole = SquadRole.ROTATION,
    /** Minutos por jogo prometidos pelo treinador, se houve promessa. */
    val promisedMinutesPerMatch: Int? = null,
    /** Dívida acumulada de minutos prometidos e não entregues. */
    val promiseDebtMinutes: Int = 0,
    /** Familiaridade com o preset do clube, 0..100. */
    val tacticalFamiliarity: Int = 50,
    /** Empréstimo vigente; o clube atual é quem recebe o jogador. */
    val loan: LoanState? = null,
    /** Listado para transferência pelo clube. */
    val transferListed: Boolean = false,
    /** Listado para empréstimo pelo clube. */
    val loanListed: Boolean = false,
    /**
     * Atributos atuais; `null` em save migrado significa "ainda iguais aos
     * da base" e é materializado na primeira progressão com a base presente.
     */
    val currentAttributes: PlayerAttributes? = null,
    /** Carga aguda recente (treino + partida), em pontos*1000. */
    val acuteLoadMilli: Int = 0,
    /** Carga crônica de referência (treino + partida), em pontos*1000. */
    val chronicLoadMilli: Int = 0,
    /** Progresso fracionário rumo ao próximo ganho/perda de atributo. */
    val developmentProgressMilli: Int = 0,
    /** Último dia de treino processado; -1 = nenhum/migração. */
    val lastTrainingEpochDay: Long = -1L,
) {
    init {
        require(currentOverall in 1..99) {
            "PlayerCareerState.currentOverall fora de 1..99: $currentOverall (id=${playerId.value})"
        }
        require(currentPotential in 1..99) {
            "PlayerCareerState.currentPotential fora de 1..99: $currentPotential (id=${playerId.value})"
        }
        require(fitness in 0..100) { "PlayerCareerState.fitness fora de 0..100: $fitness (id=${playerId.value})" }
        require(morale in 0..100) { "PlayerCareerState.morale fora de 0..100: $morale (id=${playerId.value})" }
        require(moraleProgressMilli in 0..999) {
            "PlayerCareerState.moraleProgressMilli fora de 0..999: $moraleProgressMilli"
        }
        require(form in 0..100) { "PlayerCareerState.form fora de 0..100: $form (id=${playerId.value})" }
        require(accumulatedFatigue in 0..100) {
            "PlayerCareerState.accumulatedFatigue fora de 0..100: $accumulatedFatigue"
        }
        require(suspensions.map { it.competitionId }.distinct().size == suspensions.size) {
            "PlayerCareerState.suspensions com competição duplicada (id=${playerId.value})"
        }
        if (promisedMinutesPerMatch != null) {
            require(promisedMinutesPerMatch in 0..90) {
                "PlayerCareerState.promisedMinutesPerMatch fora de 0..90"
            }
        }
        require(promiseDebtMinutes >= 0) {
            "PlayerCareerState.promiseDebtMinutes negativo: $promiseDebtMinutes"
        }
        require(tacticalFamiliarity in 0..100) {
            "PlayerCareerState.tacticalFamiliarity fora de 0..100: $tacticalFamiliarity"
        }
        if (loan != null) {
            require(clubId != null && loan.parentClubId != clubId) {
                "PlayerCareerState: empréstimo sem clube receptor válido (id=${playerId.value})"
            }
        }
        require(acuteLoadMilli >= 0 && chronicLoadMilli >= 0) {
            "PlayerCareerState carga negativa (id=${playerId.value})"
        }
        require(developmentProgressMilli in -999..999) {
            "PlayerCareerState.developmentProgressMilli fora de -999..999"
        }
    }

    val isInjured: Boolean get() = injury != null

    /** Suspenso para a competição? Lesão bloqueia qualquer escalação. */
    fun isSuspendedFor(competitionId: CompetitionId): Boolean =
        suspensions.firstOrNull { it.competitionId == competitionId }?.isSuspended == true

    /** Pode ser escalado nesta competição (sem lesão e sem suspensão nela)? */
    fun isAvailableFor(competitionId: CompetitionId): Boolean =
        injury == null && !isSuspendedFor(competitionId)
}

data class ClubCareerState(
    val clubId: ClubId,
    /** Saldo em euros; pode ser negativo (dívida tem escada de consequência). */
    val balanceEur: Long,
    /** Moral do elenco/vestiário, 0..100. */
    val morale: Int = 50,
    /** Confiança da diretoria/presidente no treinador, 0..100. */
    val boardConfidence: Int = 50,
    /** Preset tático em uso (ID de [TacticalPreset]). */
    val tacticalPresetId: String = TacticalPresets.BALANCED.id,
    /** Entrosamento coletivo, 0..100. Evolui com minutos juntos no preset. */
    val cohesion: Int = 50,
    /** Familiaridade do elenco com cada preset já usado, 0..100. */
    val presetFamiliarity: Map<String, Int> = emptyMap(),
    /** Último XI titular, para medir continuidade do entrosamento. */
    val lastStartingXi: List<PlayerId> = emptyList(),
    /** Orçamentos, receitas recorrentes e saúde financeira. */
    val finance: ClubFinanceState = ClubFinanceState(),
) {
    init {
        require(morale in 0..100) { "ClubCareerState.morale fora de 0..100: $morale (id=${clubId.value})" }
        require(boardConfidence in 0..100) {
            "ClubCareerState.boardConfidence fora de 0..100: $boardConfidence (id=${clubId.value})"
        }
        require(tacticalPresetId.isNotBlank()) {
            "ClubCareerState.tacticalPresetId vazio (id=${clubId.value})"
        }
        require(cohesion in 0..100) {
            "ClubCareerState.cohesion fora de 0..100: $cohesion (id=${clubId.value})"
        }
        for ((presetId, familiarity) in presetFamiliarity) {
            require(presetId.isNotBlank() && familiarity in 0..100) {
                "ClubCareerState.presetFamiliarity inválida: $presetId=$familiarity"
            }
        }
        require(lastStartingXi.size == lastStartingXi.distinct().size) {
            "ClubCareerState.lastStartingXi com duplicados (id=${clubId.value})"
        }
        require(lastStartingXi.size <= 11) {
            "ClubCareerState.lastStartingXi com mais de 11 (id=${clubId.value})"
        }
    }
}

/**
 * A carreira inteira como estado serializável: quem treina, onde está, em
 * que ponto do calendário, e o estado de todos os jogadores e clubes.
 *
 * Invariantes cobradas aqui (e portanto em todo decode de save):
 * chave do mapa == ID dentro do valor; nenhum jogador/clube duplicado é
 * possível por construção do mapa.
 */
data class CareerState(
    /** ID estável da carreira (slot), gerado na criação. */
    val careerId: String,
    val managerName: String,
    /**
     * Avatar do treinador codificado (`ManagerAvatarSelection.encode`);
     * `null` em carreira antiga/migrada sem avatar escolhido — ausência
     * declarada, nunca aparência inventada.
     */
    val managerAvatar: String? = null,
    /** Id estável do tema visual escolhido; `null` em carreira migrada. */
    val managerThemeId: String? = null,
    /** Clube do treinador; `null` = desempregado (demitido/sem clube). */
    val currentClubId: ClubId?,
    /** Ano em que a temporada atual termina (ex.: 2027 = temporada 2026/27). */
    val seasonYear: Int,
    /** Dia atual dentro do calendário da temporada, 0-based. */
    val currentDayIndex: Int,
    val players: Map<PlayerId, PlayerCareerState>,
    val clubs: Map<ClubId, ClubCareerState>,
    /** Estado do RNG (seed + streams); sem isto o save não é determinístico. */
    val rng: RngStateSnapshot,
    /** Mercado inteiro: negociações, parcelas e histórico. */
    val market: MarketState = MarketState(),
    /** Ledger financeiro único de todos os clubes. */
    val financeLedger: List<FinanceLedgerEntry> = emptyList(),
    /** Treino, base e scout persistidos junto da carreira. */
    val development: DevelopmentState = DevelopmentState(),
    /**
     * Bases de jogadores gerados durante a carreira (fornadas). Jogador da
     * database continua vindo do pacote de dados; gerado precisa viver no
     * save para mercado, partida e scout enxergarem a mesma identidade.
     */
    val generatedPlayers: Map<PlayerId, PlayerBase> = emptyMap(),
    /** Diretoria, comissão técnica, mensagens e carreira do treinador. */
    val management: ManagementState = ManagementState(),
    /**
     * Táticas/escalação escolhidas por clube. Clube sem entrada ainda não
     * teve escalação montada (save migrado/clube novo): o auxiliar monta na
     * primeira necessidade, sem estado fabricado na migração.
     */
    val tactics: Map<ClubId, ClubTacticsState> = emptyMap(),
    /**
     * Aposentadorias anunciadas, arquivo de saídas do mundo e tempo de
     * agente livre. Save antigo migra vazio: ninguém é aposentado
     * retroativamente por migração.
     */
    val retirement: RetirementState = RetirementState(),
) {
    init {
        require(careerId.isNotBlank()) { "CareerState.careerId vazio" }
        require(managerName.isNotBlank()) { "CareerState.managerName vazio" }
        require(managerAvatar == null || managerAvatar.isNotBlank()) {
            "CareerState.managerAvatar em branco"
        }
        require(managerThemeId == null || managerThemeId.isNotBlank()) {
            "CareerState.managerThemeId em branco"
        }
        require(seasonYear in 2000..2100) { "CareerState.seasonYear fora de 2000..2100: $seasonYear" }
        require(currentDayIndex >= 0) { "CareerState.currentDayIndex negativo: $currentDayIndex" }
        // Invariantes O(n) sobre coleções grandes passam pelo cache por
        // identidade: copy() que não troca a coleção não revalida o que
        // já foi validado (ver ValidationCache).
        playersCache.check(players, players.size) {
            for ((key, value) in players) {
                require(key == value.playerId) {
                    "CareerState.players: chave ${key.value} != playerId ${value.playerId.value}"
                }
            }
        }
        clubsCache.check(clubs, clubs.size) {
            for ((key, value) in clubs) {
                require(key == value.clubId) {
                    "CareerState.clubs: chave ${key.value} != clubId ${value.clubId.value}"
                }
            }
        }
        ledgerCache.checkDistinct(
            financeLedger,
            { "CareerState.financeLedger com chaves duplicadas" },
        ) { it.key }
        tacticsCache.check2(tactics, tactics.size, clubs, clubs.size) {
            for (clubId in tactics.keys) {
                require(clubs.containsKey(clubId)) {
                    "CareerState.tactics para clube fora da carreira: ${clubId.value}"
                }
            }
        }
        generatedCache.check2(
            generatedPlayers, generatedPlayers.size, players, players.size,
        ) {
            for ((key, value) in generatedPlayers) {
                require(key == value.id) {
                    "CareerState.generatedPlayers: chave ${key.value} != id ${value.id.value}"
                }
                require(players.containsKey(key)) {
                    "CareerState.generatedPlayers sem estado de carreira: ${key.value}"
                }
            }
        }
        // Anúncio é de jogador vivo; arquivo é de jogador que já saiu.
        // Os dois lados nunca se sobrepõem nem apontam para o vazio.
        retirementCache.check2(retirement, retirement.exits.size, players, players.size) {
            for (playerId in retirement.announcements.keys) {
                require(players.containsKey(playerId)) {
                    "CareerState.retirement anúncio sem jogador: ${playerId.value}"
                }
            }
            for (exit in retirement.exits) {
                require(!players.containsKey(exit.playerId)) {
                    "CareerState.retirement saída ainda no mundo: ${exit.playerId.value}"
                }
            }
            for (playerId in retirement.freeAgentSinceEpochDay.keys) {
                require(players[playerId]?.clubId == null && players.containsKey(playerId)) {
                    "CareerState.retirement tempo de agente livre inválido: ${playerId.value}"
                }
            }
        }
    }

    internal companion object {
        private val playersCache = ValidationCache()
        private val clubsCache = ValidationCache()
        private val ledgerCache = ValidationCache()
        private val tacticsCache = ValidationCache()
        private val generatedCache = ValidationCache()
        private val retirementCache = ValidationCache()

        /**
         * Marca um mapa de jogadores como já validado, sem varrer o
         * mundo de novo na construção da carreira. Só pode ser chamado
         * quando o mapa nasce de um mapa já validado (de uma carreira
         * existente) trocando/substituindo entradas cuja chave é o
         * próprio `playerId` do valor — a invariante é preservada por
         * construção, e a validação completa continua valendo para
         * qualquer mapa montado por outro caminho.
         */
        internal fun markPlayersValidated(players: Map<PlayerId, PlayerCareerState>) {
            playersCache.markValidated(players, players.size)
        }

        /** Idem para clubes: substituição em mapa já validado. */
        internal fun markClubsValidated(clubs: Map<ClubId, ClubCareerState>) {
            clubsCache.markValidated(clubs, clubs.size)
        }

        /**
         * Gerados continuam subconjunto dos jogadores quando o mapa
         * novo só substitui valores (mesmo conjunto de chaves) de um
         * mapa já validado contra os mesmos gerados.
         */
        internal fun markGeneratedSubsetValidated(
            generatedPlayers: Map<PlayerId, PlayerBase>,
            players: Map<PlayerId, PlayerCareerState>,
        ) {
            generatedCache.markValidated2(
                generatedPlayers, generatedPlayers.size, players, players.size,
            )
        }

        /**
         * Táticas continuam apontando para clubes existentes quando o
         * mapa de clubes novo só substitui valores (mesmo conjunto de
         * chaves) de um mapa já validado contra as mesmas táticas.
         */
        internal fun markTacticsSubsetValidated(
            tactics: Map<ClubId, ClubTacticsState>,
            clubs: Map<ClubId, ClubCareerState>,
        ) {
            tacticsCache.markValidated2(tactics, tactics.size, clubs, clubs.size)
        }
    }
}
