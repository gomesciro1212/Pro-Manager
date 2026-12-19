package com.kaiser.promanager.core.model

/**
 * Aposentadoria e saída do mundo: o outro lado da fornada.
 *
 * Sem isto o mapa de jogadores só cresce — dispensado da base vira agente
 * livre para sempre e veterano nunca encerra a carreira. As regras vivem
 * em `RetirementEngine`; aqui fica só o estado persistível:
 *
 * - [RetirementAnnouncement]: decisão anunciada com antecedência, valendo
 *   no fim da temporada indicada (nunca no meio de competição);
 * - [PlayerExitRecord]: arquivo de quem saiu — nome, último clube, idade,
 *   overall e estatísticas da última temporada ficam para o histórico,
 *   mesmo com o jogador fora de elenco, mercado e olheiros;
 * - [RetirementState.freeAgentSinceEpochDay]: desde quando cada agente
 *   livre está sem clube, para a regra de saída por tempo sem clube.
 *
 * Datas em epochDay, como no resto do pacote `model`.
 */

/** Por que o jogador saiu do mundo. */
enum class PlayerExitReason {
    /** Encerrou a carreira, anunciado com antecedência. */
    RETIREMENT,

    /** Agente livre por tempo demais sem encontrar clube. */
    LONG_TERM_FREE_AGENT,

    /** Jovem dispensado da base que não evoluiu nem achou clube. */
    RELEASED_YOUTH_NO_PROGRESS,
    ;

    /** Motivo em PT-BR para texto voltado ao usuário. */
    val labelPt: String
        get() = when (this) {
            RETIREMENT -> "aposentadoria"
            LONG_TERM_FREE_AGENT -> "tempo demais sem clube"
            RELEASED_YOUTH_NO_PROGRESS -> "dispensa da base sem evolução"
        }
}

/**
 * Aposentadoria anunciada: o jogador joga até o fim da temporada
 * [effectiveSeasonYear] e sai na virada dela. Anunciar não tira ninguém
 * de campo — é o aviso que permite ao treinador planejar a reposição.
 */
data class RetirementAnnouncement(
    val playerId: PlayerId,
    /** Clube do jogador no anúncio; `null` = agente livre. */
    val clubId: ClubId?,
    val announcedEpochDay: Long,
    /** Temporada ao fim da qual a aposentadoria vale. */
    val effectiveSeasonYear: Int,
    /** Probabilidade calculada no anúncio, em milésimos (auditoria). */
    val probabilityMilli: Int,
    /** Motivo legível derivado dos fatores (idade, minutos, lesão...). */
    val reason: String,
) {
    init {
        require(effectiveSeasonYear in 2000..2100) {
            "RetirementAnnouncement.effectiveSeasonYear inválido: $effectiveSeasonYear"
        }
        require(probabilityMilli in 0..1000) {
            "RetirementAnnouncement.probabilityMilli fora de 0..1000: $probabilityMilli"
        }
        require(reason.isNotBlank()) { "RetirementAnnouncement.reason vazio" }
    }
}

/**
 * Arquivo de um jogador que saiu do mundo. É o que resta para histórico,
 * recordes e harness depois que elenco/mercado/olheiros esquecem dele.
 */
data class PlayerExitRecord(
    val playerId: PlayerId,
    val playerName: String,
    /** Último clube; `null` se saiu como agente livre. */
    val lastClubId: ClubId?,
    val age: Int,
    val overall: Int,
    val reason: PlayerExitReason,
    val exitEpochDay: Long,
    /** Temporada ao fim da qual a saída aconteceu. */
    val seasonYear: Int,
    /** Estatísticas da última temporada, arquivadas como estavam. */
    val finalSeasonStats: SeasonStats = SeasonStats(),
    /** Minutos profissionais acumulados, quando a base acompanhava. */
    val professionalMinutes: Int = 0,
) {
    init {
        require(playerName.isNotBlank()) { "PlayerExitRecord.playerName vazio" }
        require(age in 14..60) { "PlayerExitRecord.age fora de 14..60: $age" }
        require(overall in 1..99) { "PlayerExitRecord.overall fora de 1..99: $overall" }
        require(seasonYear in 2000..2100) {
            "PlayerExitRecord.seasonYear inválido: $seasonYear"
        }
        require(professionalMinutes >= 0) {
            "PlayerExitRecord.professionalMinutes negativo"
        }
    }
}

data class RetirementState(
    /** Aposentadorias anunciadas e ainda não efetivadas, por jogador. */
    val announcements: Map<PlayerId, RetirementAnnouncement> = emptyMap(),
    /** Arquivo de saídas, em ordem cronológica (retenção no motor). */
    val exits: List<PlayerExitRecord> = emptyList(),
    /** Desde quando cada agente livre está sem clube (epochDay). */
    val freeAgentSinceEpochDay: Map<PlayerId, Long> = emptyMap(),
    /** Chaves "temporada:coorte" de anúncio já processadas. */
    val processedAnnouncementKeys: Set<String> = emptySet(),
    /** Chaves "temporada:coorte" de saída já processadas. */
    val processedExitKeys: Set<String> = emptySet(),
) {
    init {
        for ((key, value) in announcements) {
            require(key == value.playerId) {
                "RetirementState.announcements chave divergente: ${key.value}"
            }
        }
        exitsCache.check(exits, exits.size) {
            requireDistinctBy(
                exits,
                { "RetirementState.exits com jogador duplicado" },
            ) { it.playerId }
        }
        processedKeysCache.check2(
            processedAnnouncementKeys, processedAnnouncementKeys.size,
            processedExitKeys, processedExitKeys.size,
        ) {
            require(processedAnnouncementKeys.none { it.isBlank() }) {
                "RetirementState chave de anúncio em branco"
            }
            require(processedExitKeys.none { it.isBlank() }) {
                "RetirementState chave de saída em branco"
            }
        }
    }

    companion object {
        private val exitsCache = ValidationCache()
        private val processedKeysCache = ValidationCache()

        /**
         * Teto do arquivo de saídas no save. ~170 clubes geram da ordem
         * de 600–900 saídas/temporada; 4.000 registros cobrem ~5
         * temporadas de arquivo detalhado sem o save crescer sem fim.
         * Contagens do harness leem o arquivo retido.
         */
        const val MAX_RETAINED_EXITS: Int = 4_000
    }
}
