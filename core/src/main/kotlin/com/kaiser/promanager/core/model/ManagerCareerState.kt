package com.kaiser.promanager.core.model

/**
 * Histórico da carreira do treinador e mercado de treinadores.
 *
 * Duas metades persistíveis:
 * - [ManagerCareerHistory]: identidade, reputação, passagens por clube,
 *   temporadas (posição, título, acesso, rebaixamento), recordes, prêmios
 *   e estatísticas agregadas. Alimentado só por eventos estruturados de
 *   partida/fim de temporada que o coordenador fornece, idempotente por
 *   chave — título contado duas vezes é o tipo de erro que este estado
 *   existe para impedir.
 * - [ManagerMarketState]: quem treina cada clube (usuário e CPU), clubes
 *   vagos, propostas de emprego ao usuário e o pool de treinadores da CPU.
 *   Invariante dura: nenhum clube tem dois treinadores e nenhum treinador
 *   está em dois clubes — cobrado no construtor, portanto em todo decode.
 *
 * Datas são `epochDay` e dinheiro é `Long` em euros, no padrão do pacote
 * `model` (sem depender de `competition`). A integração com
 * [CareerState.currentClubId]/save/progressão é do coordenador: aqui o
 * emprego do usuário é espelhado em [ManagerMarketState.userClubId] e o
 * motor devolve efeitos estruturados para o coordenador aplicar.
 */

// ------------------------------------------------------------- identidade

/** Identidade do treinador do usuário, estável entre clubes e saves. */
data class ManagerIdentity(
    /** ID estável do treinador (o mesmo usado como managerId no mercado). */
    val managerId: String,
    val name: String,
    val nationalityCode: String = "",
    /** Dia de nascimento em epochDay, se informado na criação. */
    val birthEpochDay: Long? = null,
) {
    init {
        require(managerId.isNotBlank()) { "ManagerIdentity.managerId vazio" }
        require(name.isNotBlank()) { "ManagerIdentity.name vazio" }
    }
}

enum class TenureEndReason {
    ONGOING,
    RESIGNED,
    SACKED,
    CONTRACT_ENDED,
    MUTUAL_AGREEMENT,
}

/** Uma passagem do treinador por um clube. */
data class ClubTenure(
    val clubId: ClubId,
    val clubName: String,
    val startedEpochDay: Long,
    /** `null` = passagem vigente. */
    val endedEpochDay: Long? = null,
    val endReason: TenureEndReason = TenureEndReason.ONGOING,
) {
    init {
        require(clubName.isNotBlank()) { "ClubTenure.clubName vazio (id=${clubId.value})" }
        if (endedEpochDay == null) {
            require(endReason == TenureEndReason.ONGOING) {
                "ClubTenure vigente com motivo de saída (id=${clubId.value})"
            }
        } else {
            require(endedEpochDay >= startedEpochDay) {
                "ClubTenure termina antes de começar (id=${clubId.value})"
            }
            require(endReason != TenureEndReason.ONGOING) {
                "ClubTenure encerrada sem motivo (id=${clubId.value})"
            }
        }
    }

    val isOngoing: Boolean get() = endedEpochDay == null
}

/**
 * Resumo de uma temporada do treinador num clube/competição.
 *
 * [key] é a chave de idempotência (ex.: "season:2027:club:12:comp:3"):
 * reenviar o mesmo fim de temporada não duplica título nem reputação.
 * Campeão não implica posição 1 (playoff da MLS/Estaduais decide o título
 * fora da tabela), por isso os dois campos são independentes.
 */
data class ManagerSeasonRecord(
    val key: String,
    /** Ano em que a temporada termina (ex.: 2027 = 2026/27). */
    val seasonYear: Int,
    val clubId: ClubId,
    val clubName: String,
    val competitionId: CompetitionId? = null,
    val competitionName: String = "",
    /** Posição final na tabela; `null` se a competição não tem tabela. */
    val finalPosition: Int? = null,
    val clubCount: Int? = null,
    val champion: Boolean = false,
    val playoffWinner: Boolean = false,
    val promoted: Boolean = false,
    val relegated: Boolean = false,
    val matches: Int = 0,
    val wins: Int = 0,
    val draws: Int = 0,
    val losses: Int = 0,
    val goalsFor: Int = 0,
    val goalsAgainst: Int = 0,
) {
    init {
        require(key.isNotBlank()) { "ManagerSeasonRecord.key vazia" }
        require(seasonYear in 2000..2100) {
            "ManagerSeasonRecord.seasonYear fora de 2000..2100: $seasonYear"
        }
        require(clubName.isNotBlank()) { "ManagerSeasonRecord.clubName vazio (key=$key)" }
        require(!(promoted && relegated)) {
            "ManagerSeasonRecord promovido e rebaixado ao mesmo tempo (key=$key)"
        }
        if (finalPosition != null) {
            require(finalPosition >= 1) {
                "ManagerSeasonRecord.finalPosition inválida: $finalPosition (key=$key)"
            }
            if (clubCount != null) {
                require(finalPosition <= clubCount) {
                    "ManagerSeasonRecord posição fora da tabela: $finalPosition/$clubCount (key=$key)"
                }
            }
        }
        if (clubCount != null) {
            require(clubCount >= 2) { "ManagerSeasonRecord.clubCount inválido: $clubCount" }
        }
        require(matches >= 0 && wins >= 0 && draws >= 0 && losses >= 0) {
            "ManagerSeasonRecord com jogos negativos (key=$key)"
        }
        require(matches == wins + draws + losses) {
            "ManagerSeasonRecord: jogos != V+E+D ($matches != $wins+$draws+$losses, key=$key)"
        }
        require(goalsFor >= 0 && goalsAgainst >= 0) {
            "ManagerSeasonRecord com gols negativos (key=$key)"
        }
    }

    val points: Int get() = wins * 3 + draws
    val goalDifference: Int get() = goalsFor - goalsAgainst
}

/** Prêmio individual do treinador (ex.: treinador do ano), idempotente por [key]. */
data class ManagerAward(
    val key: String,
    val seasonYear: Int,
    val title: String,
    val epochDay: Long,
    val clubId: ClubId? = null,
) {
    init {
        require(key.isNotBlank()) { "ManagerAward.key vazia" }
        require(seasonYear in 2000..2100) {
            "ManagerAward.seasonYear fora de 2000..2100: $seasonYear"
        }
        require(title.isNotBlank()) { "ManagerAward.title vazio (key=$key)" }
    }
}

/**
 * Recorde de carreira (ex.: maior goleada, mais gols num jogo). Uma entrada
 * por [key]; o motor só substitui quando o valor novo supera o guardado.
 */
data class ManagerRecordEntry(
    val key: String,
    val label: String,
    val value: Long,
    val epochDay: Long,
    val clubId: ClubId? = null,
    val detail: String = "",
) {
    init {
        require(key.isNotBlank()) { "ManagerRecordEntry.key vazia" }
        require(label.isNotBlank()) { "ManagerRecordEntry.label vazio (key=$key)" }
    }
}

/**
 * Histórico completo e persistível da carreira do treinador.
 *
 * Estatísticas agregadas ([totalMatches] etc.) têm **uma** fonte por
 * temporada, para não contar duas vezes: ou o coordenador alimenta partida
 * a partida ([processedMatchKeys] trava a repetição) e o resumo da
 * temporada entra só como posição/título, ou ele alimenta só o resumo e
 * pede para somar os números dele ([countedSeasonKeys] registra quais
 * resumos já entraram no agregado). O motor cobra essa escolha na API.
 */
data class ManagerCareerHistory(
    val identity: ManagerIdentity,
    /** Reputação do treinador, 1..100. Evolui por desempenho (motor). */
    val reputation: Int = 50,
    val tenures: List<ClubTenure> = emptyList(),
    val seasons: List<ManagerSeasonRecord> = emptyList(),
    val awards: List<ManagerAward> = emptyList(),
    val records: List<ManagerRecordEntry> = emptyList(),
    /** Chaves de partidas já somadas ao agregado (idempotência). */
    val processedMatchKeys: Set<String> = emptySet(),
    /** Temporadas cujo resumo já foi somado ao agregado. */
    val countedSeasonKeys: Set<String> = emptySet(),
    val totalMatches: Int = 0,
    val totalWins: Int = 0,
    val totalDraws: Int = 0,
    val totalLosses: Int = 0,
    val totalGoalsFor: Int = 0,
    val totalGoalsAgainst: Int = 0,
) {
    init {
        require(reputation in 1..100) {
            "ManagerCareerHistory.reputation fora de 1..100: $reputation"
        }
        require(tenures.count { it.isOngoing } <= 1) {
            "ManagerCareerHistory com mais de uma passagem vigente"
        }
        val orderedTenures = tenures.sortedBy { it.startedEpochDay }
        for (index in 1 until orderedTenures.size) {
            val previous = orderedTenures[index - 1]
            val current = orderedTenures[index]
            require(
                previous.endedEpochDay != null &&
                    current.startedEpochDay >= previous.endedEpochDay,
            ) {
                "ManagerCareerHistory com passagens sobrepostas"
            }
        }
        require(seasons.map { it.key }.distinct().size == seasons.size) {
            "ManagerCareerHistory com temporada duplicada"
        }
        require(awards.map { it.key }.distinct().size == awards.size) {
            "ManagerCareerHistory com prêmio duplicado"
        }
        require(records.map { it.key }.distinct().size == records.size) {
            "ManagerCareerHistory com recorde duplicado"
        }
        require(countedSeasonKeys.all { key -> seasons.any { it.key == key } }) {
            "ManagerCareerHistory: temporada contada sem resumo registrado"
        }
        require(processedMatchKeys.none { it.isBlank() }) {
            "ManagerCareerHistory com chave de partida vazia"
        }
        require(
            totalMatches >= 0 && totalWins >= 0 && totalDraws >= 0 &&
                totalLosses >= 0 && totalGoalsFor >= 0 && totalGoalsAgainst >= 0,
        ) {
            "ManagerCareerHistory com agregado negativo"
        }
        require(totalMatches == totalWins + totalDraws + totalLosses) {
            "ManagerCareerHistory: agregado de jogos não fecha V+E+D"
        }
    }

    /** Clube atual segundo a passagem vigente; `null` = desempregado. */
    val currentClubId: ClubId?
        get() = tenures.firstOrNull { it.isOngoing }?.clubId

    val titles: Int get() = seasons.count { it.champion }
    val playoffTitles: Int get() = seasons.count { it.playoffWinner }
    val promotions: Int get() = seasons.count { it.promoted }
    val relegations: Int get() = seasons.count { it.relegated }
    val sackings: Int get() = tenures.count { it.endReason == TenureEndReason.SACKED }
    val clubsManaged: Int get() = tenures.map { it.clubId }.distinct().size
    val goalDifference: Int get() = totalGoalsFor - totalGoalsAgainst
    val totalPoints: Int get() = totalWins * 3 + totalDraws

    /** Aproveitamento em milésimos (654 = 65,4% dos pontos); 0 sem jogos. */
    val pointsPercentageMilli: Int
        get() = if (totalMatches == 0) {
            0
        } else {
            totalPoints * 1000 / (totalMatches * 3)
        }

    /** Melhor posição final já alcançada; `null` sem temporada com tabela. */
    val bestFinalPosition: Int?
        get() = seasons.mapNotNull { it.finalPosition }.minOrNull()

    fun record(key: String): ManagerRecordEntry? = records.firstOrNull { it.key == key }
}

// ------------------------------------------------------- mercado de técnicos

/** Objetivo resumido que o clube apresenta na proposta de emprego. */
enum class JobObjective {
    AVOID_RELEGATION,
    MID_TABLE,
    TOP_HALF,
    PLAYOFFS,
    PROMOTION,
    TITLE,
}

enum class JobOfferStatus {
    PENDING,
    ACCEPTED,
    DECLINED,
    EXPIRED,
    WITHDRAWN,
}

/**
 * Proposta de emprego ao treinador do usuário.
 *
 * [sourceKey] é a chave do evento-fonte para a mensagem na caixa de
 * entrada: proposta sem fonte não vira notícia, como todo o resto.
 * [expiresEpochDay] é inclusivo, no mesmo padrão das decisões.
 */
data class JobOffer(
    val id: String,
    val clubId: ClubId,
    val clubName: String,
    val offeredEpochDay: Long,
    val expiresEpochDay: Long,
    val weeklySalaryEur: Long,
    val contractYears: Int,
    val objective: JobObjective,
    val objectiveSummary: String,
    /** Reputação do clube (1..100) no momento da proposta. */
    val clubReputation: Int,
    val status: JobOfferStatus = JobOfferStatus.PENDING,
    /** Dia do aceite/recusa/expiração/retirada; `null` enquanto pendente. */
    val decidedEpochDay: Long? = null,
) {
    init {
        require(id.isNotBlank()) { "JobOffer.id vazio" }
        require(clubName.isNotBlank()) { "JobOffer.clubName vazio (id=$id)" }
        require(expiresEpochDay >= offeredEpochDay) {
            "JobOffer expira antes de ser feita (id=$id)"
        }
        require(weeklySalaryEur > 0L) { "JobOffer salário não positivo (id=$id)" }
        require(contractYears in 1..5) {
            "JobOffer.contractYears fora de 1..5: $contractYears (id=$id)"
        }
        require(objectiveSummary.isNotBlank()) { "JobOffer.objectiveSummary vazio (id=$id)" }
        require(clubReputation in 1..100) {
            "JobOffer.clubReputation fora de 1..100: $clubReputation (id=$id)"
        }
        if (status == JobOfferStatus.PENDING) {
            require(decidedEpochDay == null) { "JobOffer pendente com decisão (id=$id)" }
        } else {
            require(decidedEpochDay != null && decidedEpochDay >= offeredEpochDay) {
                "JobOffer decidida sem dia válido (id=$id)"
            }
        }
    }

    /** Chave do evento-fonte para a caixa de entrada. */
    val sourceKey: String get() = "job-offer:$id"

    val isPending: Boolean get() = status == JobOfferStatus.PENDING

    /** Custo salarial total do contrato, para leitura/auditoria. */
    val totalSalaryEur: Long get() = weeklySalaryEur * 52L * contractYears.toLong()
}

/** Treinador da CPU no mercado (empregado ou no pool de desempregados). */
data class CpuManager(
    val managerId: String,
    val name: String,
    /** Reputação 1..100; casa com a reputação do clube na contratação. */
    val reputation: Int,
    /** Clube atual; `null` = desempregado, disponível para vaga. */
    val currentClubId: ClubId? = null,
    val unemployedSinceEpochDay: Long? = null,
) {
    init {
        require(managerId.isNotBlank()) { "CpuManager.managerId vazio" }
        require(name.isNotBlank()) { "CpuManager.name vazio (id=$managerId)" }
        require(reputation in 1..100) {
            "CpuManager.reputation fora de 1..100: $reputation (id=$managerId)"
        }
        require((currentClubId == null) == (unemployedSinceEpochDay != null)) {
            "CpuManager: desemprego inconsistente (id=$managerId)"
        }
    }
}

/**
 * Situação de emprego de um clube: quem treina, ou desde quando está vago.
 * [managerId] é o ID do treinador (usuário ou CPU); `null` = vaga aberta.
 */
data class ClubEmploymentState(
    val clubId: ClubId,
    val clubName: String,
    /** Reputação estrutural do clube, 1..100 (a mesma de `ClubBase`). */
    val clubReputation: Int,
    /** Divisão do clube (1 = primeira); pesa salário e objetivo. */
    val leagueTier: Int = 1,
    val managerId: String? = null,
    /** Desde quando a vaga está aberta; `null` = clube com treinador. */
    val vacancySinceEpochDay: Long? = null,
    val lastManagerChangeEpochDay: Long? = null,
) {
    init {
        require(clubName.isNotBlank()) {
            "ClubEmploymentState.clubName vazio (id=${clubId.value})"
        }
        require(clubReputation in 1..100) {
            "ClubEmploymentState.clubReputation fora de 1..100: $clubReputation"
        }
        require(leagueTier >= 1) { "ClubEmploymentState.leagueTier inválido: $leagueTier" }
        require((managerId == null) == (vacancySinceEpochDay != null)) {
            "ClubEmploymentState: vaga inconsistente (id=${clubId.value})"
        }
        if (managerId != null) {
            require(managerId.isNotBlank()) {
                "ClubEmploymentState.managerId vazio (id=${clubId.value})"
            }
        }
    }

    val isVacant: Boolean get() = managerId == null
}

/**
 * Efeito estruturado do mercado de treinadores para o coordenador aplicar
 * fora deste estado (carreira, confiança, orçamento). Mesmo padrão dos
 * efeitos de decisão da caixa de entrada: o motor decide e declara, o dono
 * de cada estado aplica.
 */
enum class ManagerEffectKind {
    /** [CareerState.currentClubId] passa a ser o clube (ou `null` na saída). */
    CURRENT_CLUB_CHANGED,

    /** Delta na confiança inicial da diretoria do novo clube. */
    BOARD_CONFIDENCE,

    /** Percentual assinado sobre o orçamento de transferência inicial. */
    TRANSFER_BUDGET_PERCENT,

    /** Percentual assinado sobre o teto de folha inicial. */
    WAGE_BUDGET_PERCENT,

    /** Delta na reputação do treinador (já aplicado ao histórico). */
    REPUTATION,
}

data class ManagerCareerEffect(
    val kind: ManagerEffectKind,
    val clubId: ClubId? = null,
    /** Delta de confiança/reputação, ou percentual de orçamento. */
    val delta: Int = 0,
    val offerId: String? = null,
    val detail: String = "",
) {
    init {
        when (kind) {
            ManagerEffectKind.BOARD_CONFIDENCE, ManagerEffectKind.REPUTATION ->
                require(delta in -100..100) { "ManagerCareerEffect $kind fora de -100..100" }
            ManagerEffectKind.TRANSFER_BUDGET_PERCENT,
            ManagerEffectKind.WAGE_BUDGET_PERCENT,
            -> require(delta in -90..200) { "ManagerCareerEffect $kind fora de -90..200" }
            ManagerEffectKind.CURRENT_CLUB_CHANGED -> Unit
        }
    }
}

/**
 * Mercado de treinadores inteiro, persistível.
 *
 * Invariantes cobradas aqui (e em todo decode):
 * - clubes e treinadores da CPU sem ID duplicado;
 * - nenhum treinador em dois clubes, nenhum clube com dois treinadores
 *   (o mapa clube→treinador e o campo do treinador precisam concordar);
 * - o emprego do usuário ([userClubId]) concorda com o clube que o aponta;
 * - proposta pendente só existe para clube vago, no máximo uma por clube
 *   (clube com proposta pendente está reservado para a resposta do usuário
 *   e a CPU não o preenche por baixo).
 */
data class ManagerMarketState(
    /** ID do treinador do usuário (o mesmo de [ManagerIdentity.managerId]). */
    val userManagerId: String,
    val clubs: List<ClubEmploymentState> = emptyList(),
    val cpuManagers: List<CpuManager> = emptyList(),
    val userOffers: List<JobOffer> = emptyList(),
    /** Clube do usuário; `null` = desempregado (sem beco sem saída). */
    val userClubId: ClubId? = null,
    val userUnemployedSinceEpochDay: Long? = null,
    /** Último dia processado pelo motor (idempotência do processamento diário). */
    val lastProcessedEpochDay: Long = Long.MIN_VALUE,
) {
    init {
        require(userManagerId.isNotBlank()) { "ManagerMarketState.userManagerId vazio" }
        requireDistinctBy(clubs, { "ManagerMarketState com clube duplicado" }) {
            it.clubId
        }
        requireDistinctBy(
            cpuManagers,
            { "ManagerMarketState com treinador da CPU duplicado" },
        ) { it.managerId }
        require(cpuManagers.none { it.managerId == userManagerId }) {
            "ManagerMarketState: usuário também está no pool da CPU"
        }
        val clubById = clubs.associateBy { it.clubId }
        // Índices uma vez só: as conferências cruzadas abaixo eram
        // varreduras O(clubes x treinadores) a cada copy().
        val clubByManagerId = HashMap<String, ClubEmploymentState>(clubs.size * 2)
        for (club in clubs) {
            val managerId = club.managerId ?: continue
            require(clubByManagerId.put(managerId, club) == null) {
                "ManagerMarketState: treinador em dois clubes"
            }
        }
        val cpuById = cpuManagers.associateBy { it.managerId }
        for (cpu in cpuManagers) {
            val club = cpu.currentClubId?.let { clubById[it] }
            if (cpu.currentClubId == null) {
                require(cpu.managerId !in clubByManagerId) {
                    "ManagerMarketState: CPU desempregada apontada por clube (${cpu.managerId})"
                }
            } else {
                require(club != null && club.managerId == cpu.managerId) {
                    "ManagerMarketState: clube da CPU não aponta de volta (${cpu.managerId})"
                }
            }
        }
        for (club in clubs) {
            val managerId = club.managerId ?: continue
            require(
                managerId == userManagerId ||
                    cpuById[managerId]?.currentClubId == club.clubId,
            ) {
                "ManagerMarketState: clube com treinador desconhecido (id=${club.clubId.value})"
            }
        }
        require((userClubId == null) == (userUnemployedSinceEpochDay != null)) {
            "ManagerMarketState: desemprego do usuário inconsistente"
        }
        if (userClubId == null) {
            require(clubs.none { it.managerId == userManagerId }) {
                "ManagerMarketState: usuário desempregado apontado por clube"
            }
        } else {
            require(clubById[userClubId]?.managerId == userManagerId) {
                "ManagerMarketState: clube do usuário não aponta para ele"
            }
        }
        requireDistinctBy(
            userOffers,
            { "ManagerMarketState com proposta duplicada" },
        ) { it.id }
        val pendingByClub = userOffers.filter { it.isPending }.groupBy { it.clubId }
        for ((clubId, offers) in pendingByClub) {
            require(offers.size == 1) {
                "ManagerMarketState: mais de uma proposta pendente do mesmo clube"
            }
            require(clubById[clubId]?.isVacant == true) {
                "ManagerMarketState: proposta pendente de clube ocupado"
            }
        }
    }

    val vacantClubs: List<ClubEmploymentState> get() = clubs.filter { it.isVacant }

    val pendingOffers: List<JobOffer> get() = userOffers.filter { it.isPending }

    fun club(clubId: ClubId): ClubEmploymentState? = clubs.firstOrNull { it.clubId == clubId }

    fun offer(offerId: String): JobOffer? = userOffers.firstOrNull { it.id == offerId }
}

// ------------------------------------------------------------ entrevista

/**
 * Entrevista de contratação como dado reutilizável (a identidade do jogo
 * atual que o remaster mantém): perguntas com respostas que mexem na
 * confiança inicial da diretoria e nos orçamentos oferecidos. A mesma
 * estrutura serve para a criação de carreira e para aceitar proposta no
 * meio dela; a UI só apresenta, quem pontua é o motor.
 */
data class InterviewAnswerOption(
    val id: String,
    val label: String,
    /** Efeito na confiança inicial da diretoria, -20..20. */
    val boardConfidenceDelta: Int = 0,
    /** Efeito percentual no orçamento de transferência inicial, -50..50. */
    val transferBudgetDeltaPercent: Int = 0,
    /** Efeito percentual no teto de folha inicial, -50..50. */
    val wageBudgetDeltaPercent: Int = 0,
) {
    init {
        require(id.isNotBlank()) { "InterviewAnswerOption.id vazio" }
        require(label.isNotBlank()) { "InterviewAnswerOption.label vazio (id=$id)" }
        require(boardConfidenceDelta in -20..20) {
            "InterviewAnswerOption.boardConfidenceDelta fora de -20..20 (id=$id)"
        }
        require(transferBudgetDeltaPercent in -50..50) {
            "InterviewAnswerOption.transferBudgetDeltaPercent fora de -50..50 (id=$id)"
        }
        require(wageBudgetDeltaPercent in -50..50) {
            "InterviewAnswerOption.wageBudgetDeltaPercent fora de -50..50 (id=$id)"
        }
    }
}

data class InterviewQuestion(
    val id: String,
    val prompt: String,
    val options: List<InterviewAnswerOption>,
) {
    init {
        require(id.isNotBlank()) { "InterviewQuestion.id vazio" }
        require(prompt.isNotBlank()) { "InterviewQuestion.prompt vazio (id=$id)" }
        require(options.size >= 2) {
            "InterviewQuestion precisa de pelo menos 2 respostas (id=$id)"
        }
        require(options.map { it.id }.distinct().size == options.size) {
            "InterviewQuestion com respostas duplicadas (id=$id)"
        }
    }
}

data class InterviewTemplate(
    val id: String,
    val questions: List<InterviewQuestion>,
) {
    init {
        require(id.isNotBlank()) { "InterviewTemplate.id vazio" }
        require(questions.isNotEmpty()) { "InterviewTemplate sem perguntas (id=$id)" }
        require(questions.map { it.id }.distinct().size == questions.size) {
            "InterviewTemplate com perguntas duplicadas (id=$id)"
        }
    }
}
