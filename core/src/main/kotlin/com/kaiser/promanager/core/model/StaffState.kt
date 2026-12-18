package com.kaiser.promanager.core.model

/**
 * Comissão técnica completa: modelo único e persistível de staff.
 *
 * Papéis: auxiliar, preparador físico, médico/fisioterapeuta, treinador de
 * goleiros, diretor de base e olheiro. Um por papel, exceto olheiros (até
 * [StaffRole.SCOUT.maxPerClub], o mesmo teto do scout existente).
 *
 * Este estado é a fonte única da comissão. Os campos legados de qualidade
 * em [ClubDevelopmentState] (`assistantQuality`, `youthCoachQuality`,
 * `fitnessCoachQuality`, 1..100) e os olheiros em [ScoutState] são
 * espelhos que o coordenador sincroniza a partir daqui — nunca o contrário
 * depois que a comissão existe. Para isso:
 *
 * - auxiliar/preparador/diretor de base têm `quality` na mesma escala
 *   1..100 das qualidades de desenvolvimento (neutro = 60, como nos
 *   motores de treino/base);
 * - olheiro carrega `scoutLevel` 1..5, especialidade e região nos mesmos
 *   termos de [ScoutState], e [StaffMember.toScoutState] espelha sem
 *   perda (o `scoutId` é o próprio [StaffMember.id], estável);
 * - [StaffMember.fromScoutState] importa um olheiro já existente (ex.:
 *   contratado pelo `ScoutingEngine` antes da comissão) sem trocar o ID.
 *
 * Dinheiro é `Long` em euros, datas são `epochDay` e temporadas usam a
 * convenção da carreira: `seasonYear` é o ano em que a temporada termina
 * (2027 = 2026/27) e contrato até `contractUntilSeasonYear` vale até
 * 30 de junho desse ano, como no scout.
 */

/** Papel na comissão técnica, com o teto de vagas por clube. */
enum class StaffRole(val maxPerClub: Int) {
    ASSISTANT(1),
    FITNESS_COACH(1),
    MEDICAL(1),
    GOALKEEPER_COACH(1),
    ACADEMY_DIRECTOR(1),
    SCOUT(8),
    ;

    /** Especialidades aceitas neste papel (invariante de [StaffMember]). */
    val specialties: Set<StaffSpecialty>
        get() = when (this) {
            ASSISTANT -> setOf(
                StaffSpecialty.GENERAL,
                StaffSpecialty.TACTICAL,
                StaffSpecialty.MAN_MANAGEMENT,
            )
            FITNESS_COACH -> setOf(
                StaffSpecialty.GENERAL,
                StaffSpecialty.CONDITIONING,
                StaffSpecialty.INJURY_PREVENTION,
            )
            MEDICAL -> setOf(
                StaffSpecialty.GENERAL,
                StaffSpecialty.PHYSIOTHERAPY,
                StaffSpecialty.REHABILITATION,
                StaffSpecialty.SPORTS_MEDICINE,
            )
            GOALKEEPER_COACH -> setOf(
                StaffSpecialty.GENERAL,
                StaffSpecialty.SHOT_STOPPING,
                StaffSpecialty.DISTRIBUTION,
            )
            ACADEMY_DIRECTOR -> setOf(
                StaffSpecialty.GENERAL,
                StaffSpecialty.YOUTH_DEVELOPMENT,
                StaffSpecialty.TALENT_IDENTIFICATION,
                StaffSpecialty.PLAYER_PATHWAY,
            )
            SCOUT -> setOf(
                StaffSpecialty.GENERAL,
                StaffSpecialty.YOUTH,
                StaffSpecialty.GOALKEEPERS,
                StaffSpecialty.DEFENDERS,
                StaffSpecialty.MIDFIELDERS,
                StaffSpecialty.ATTACKERS,
                StaffSpecialty.TACTICAL_FIT,
            )
        }

    val isScout: Boolean get() = this == SCOUT
}

/**
 * Especialidade do membro da comissão. As de olheiro têm o mesmo nome das
 * de [ScoutSpecialty] de propósito: o espelho é bijetivo (ver
 * [toScoutSpecialty] e [ScoutSpecialty.toStaffSpecialty]). Cada
 * especialidade não-geral reforça um canal de efeito nomeado no motor de
 * staff; `GENERAL` reforça um pouco todos os canais do papel.
 */
enum class StaffSpecialty {
    GENERAL,

    // Auxiliar
    TACTICAL,
    MAN_MANAGEMENT,

    // Preparador físico
    CONDITIONING,
    INJURY_PREVENTION,

    // Médico/fisioterapeuta
    PHYSIOTHERAPY,
    REHABILITATION,
    SPORTS_MEDICINE,

    // Treinador de goleiros
    SHOT_STOPPING,
    DISTRIBUTION,

    // Diretor de base
    YOUTH_DEVELOPMENT,
    TALENT_IDENTIFICATION,
    PLAYER_PATHWAY,

    // Olheiro (espelho de ScoutSpecialty)
    YOUTH,
    GOALKEEPERS,
    DEFENDERS,
    MIDFIELDERS,
    ATTACKERS,
    TACTICAL_FIT,
}

/** Especialidade de scout equivalente, ou `null` se não é de olheiro. */
fun StaffSpecialty.toScoutSpecialty(): ScoutSpecialty? = when (this) {
    StaffSpecialty.GENERAL -> ScoutSpecialty.GENERAL
    StaffSpecialty.YOUTH -> ScoutSpecialty.YOUTH
    StaffSpecialty.GOALKEEPERS -> ScoutSpecialty.GOALKEEPERS
    StaffSpecialty.DEFENDERS -> ScoutSpecialty.DEFENDERS
    StaffSpecialty.MIDFIELDERS -> ScoutSpecialty.MIDFIELDERS
    StaffSpecialty.ATTACKERS -> ScoutSpecialty.ATTACKERS
    StaffSpecialty.TACTICAL_FIT -> ScoutSpecialty.TACTICAL_FIT
    else -> null
}

/** Especialidade de staff equivalente à de scout (sempre existe). */
fun ScoutSpecialty.toStaffSpecialty(): StaffSpecialty = when (this) {
    ScoutSpecialty.GENERAL -> StaffSpecialty.GENERAL
    ScoutSpecialty.YOUTH -> StaffSpecialty.YOUTH
    ScoutSpecialty.GOALKEEPERS -> StaffSpecialty.GOALKEEPERS
    ScoutSpecialty.DEFENDERS -> StaffSpecialty.DEFENDERS
    ScoutSpecialty.MIDFIELDERS -> StaffSpecialty.MIDFIELDERS
    ScoutSpecialty.ATTACKERS -> StaffSpecialty.ATTACKERS
    ScoutSpecialty.TACTICAL_FIT -> StaffSpecialty.TACTICAL_FIT
}

/**
 * Faixas de qualidade 1..100 por nível de olheiro 1..5. O nível é o que o
 * scout existente consome (velocidade de conhecimento e salário); a
 * qualidade é a leitura fina dentro da faixa. As faixas são contíguas e
 * sem sobreposição para a conversão qualidade <-> nível ser coerente nos
 * dois sentidos.
 */
object ScoutQualityBands {
    /** Qualidade mínima da faixa do [level] (1..5). */
    fun minQuality(level: Int): Int {
        require(level in 1..5) { "ScoutQualityBands.minQuality: nível fora de 1..5: $level" }
        return when (level) {
            1 -> 20
            2 -> 40
            3 -> 55
            4 -> 70
            else -> 85
        }
    }

    /** Qualidade máxima da faixa do [level] (1..5). */
    fun maxQuality(level: Int): Int {
        require(level in 1..5) { "ScoutQualityBands.maxQuality: nível fora de 1..5: $level" }
        return when (level) {
            1 -> 39
            2 -> 54
            3 -> 69
            4 -> 84
            else -> 100
        }
    }

    /** Qualidade central da faixa, usada ao importar [ScoutState] sem leitura fina. */
    fun centerQuality(level: Int): Int =
        (minQuality(level) + maxQuality(level)) / 2

    /** Nível 1..5 da faixa em que [quality] (1..100) cai. */
    fun levelForQuality(quality: Int): Int {
        require(quality in 1..100) {
            "ScoutQualityBands.levelForQuality: qualidade fora de 1..100: $quality"
        }
        return when {
            quality >= 85 -> 5
            quality >= 70 -> 4
            quality >= 55 -> 3
            quality >= 40 -> 2
            else -> 1
        }
    }

    fun isQualityInBand(level: Int, quality: Int): Boolean =
        level in 1..5 && quality in minQuality(level)..maxQuality(level)
}

/**
 * Um membro da comissão de um clube. Identidade estável ([id] nunca é
 * reutilizado para outra pessoa), contrato em temporadas e salário semanal
 * em euros. O custo total do contrato é leitura derivada
 * ([totalContractCostEur]), sempre visível antes de assinar.
 *
 * [scoutLevel] e [regionCode] só existem para olheiro e são obrigatórios
 * nele; nos demais papéis são `null` por invariante, para o espelho com
 * [ScoutState] nunca carregar campo órfão.
 */
data class StaffMember(
    val id: String,
    val clubId: ClubId,
    val role: StaffRole,
    val name: String,
    /** Qualidade 1..100 na escala das qualidades de desenvolvimento. */
    val quality: Int,
    val specialty: StaffSpecialty = StaffSpecialty.GENERAL,
    val weeklyWageEur: Long,
    /** Temporada de início do contrato vigente (ano em que ela termina). */
    val contractStartSeasonYear: Int,
    /** Última temporada do contrato, inclusive; vale até 30 de junho. */
    val contractUntilSeasonYear: Int,
    /** Dia da contratação (epochDay); -1 = importado sem data conhecida. */
    val hiredEpochDay: Long = -1L,
    /** Nível 1..5 do olheiro, espelho de [ScoutState.level]. */
    val scoutLevel: Int? = null,
    /** Região de atuação do olheiro, espelho de [ScoutState.regionCode]. */
    val regionCode: String? = null,
) {
    init {
        require(id.isNotBlank()) { "StaffMember.id vazio" }
        require(name.isNotBlank()) { "StaffMember.name vazio (id=$id)" }
        require(quality in 1..100) { "StaffMember.quality fora de 1..100: $quality" }
        require(specialty in role.specialties) {
            "StaffMember.specialty $specialty inválida para $role (id=$id)"
        }
        require(weeklyWageEur >= 0L) { "StaffMember.weeklyWageEur negativo: $weeklyWageEur" }
        require(contractStartSeasonYear in 2000..2100) {
            "StaffMember.contractStartSeasonYear inválido: $contractStartSeasonYear"
        }
        require(contractUntilSeasonYear in contractStartSeasonYear..2100) {
            "StaffMember contrato termina antes de começar: " +
                "$contractStartSeasonYear..$contractUntilSeasonYear"
        }
        require(hiredEpochDay >= -1L) { "StaffMember.hiredEpochDay inválido: $hiredEpochDay" }
        if (role.isScout) {
            val level = scoutLevel
            require(level != null && level in 1..5) {
                "StaffMember olheiro sem scoutLevel 1..5: $scoutLevel (id=$id)"
            }
            require(ScoutQualityBands.isQualityInBand(level, quality)) {
                "StaffMember olheiro qualidade $quality fora da faixa do nível $level"
            }
            require(!regionCode.isNullOrBlank()) {
                "StaffMember olheiro sem regionCode (id=$id)"
            }
            require(specialty.toScoutSpecialty() != null) {
                "StaffMember olheiro com especialidade sem espelho de scout: $specialty"
            }
        } else {
            require(scoutLevel == null && regionCode == null) {
                "StaffMember $role não carrega scoutLevel/regionCode (id=$id)"
            }
        }
    }

    /** Temporadas do contrato vigente, inclusive as duas pontas. */
    val contractSeasonsTotal: Int
        get() = contractUntilSeasonYear - contractStartSeasonYear + 1

    /** Custo total do contrato vigente: salário semanal x 52 x temporadas. */
    val totalContractCostEur: Long
        get() = weeklyWageEur * WEEKS_PER_SEASON * contractSeasonsTotal

    /** Temporadas restantes incluindo [currentSeasonYear]; 0 se já venceu. */
    fun remainingSeasons(currentSeasonYear: Int): Int =
        maxOf(0, contractUntilSeasonYear - currentSeasonYear + 1)

    /**
     * Custo restante em temporadas cheias a partir de [currentSeasonYear]
     * (a temporada corrente conta inteira; a indenização fina por semana
     * é calculada pelo motor de staff na demissão).
     */
    fun remainingContractCostEur(currentSeasonYear: Int): Long =
        weeklyWageEur * WEEKS_PER_SEASON * remainingSeasons(currentSeasonYear)

    fun isExpiredIn(currentSeasonYear: Int): Boolean =
        contractUntilSeasonYear < currentSeasonYear

    /** Espelho exato para o scout existente; `null` se não é olheiro. */
    fun toScoutState(): ScoutState? {
        if (!role.isScout) return null
        return ScoutState(
            scoutId = id,
            clubId = clubId,
            name = name,
            level = scoutLevel ?: ScoutQualityBands.levelForQuality(quality),
            specialty = specialty.toScoutSpecialty() ?: ScoutSpecialty.GENERAL,
            regionCode = regionCode ?: "WORLD",
            weeklyWageEur = weeklyWageEur,
            contractUntilSeasonYear = contractUntilSeasonYear,
        )
    }

    companion object {
        const val WEEKS_PER_SEASON: Long = 52L

        /**
         * Importa um olheiro do scout existente para a comissão, mantendo
         * ID, clube, nome, nível, especialidade, região, salário e fim de
         * contrato. A qualidade fina não existe no [ScoutState]: entra o
         * centro da faixa do nível, salvo [quality] explícita dentro da
         * faixa. [contractStartSeasonYear] e [hiredEpochDay] são o que o
         * coordenador souber do histórico; sem saber, o início é a
         * temporada corrente informada e a data fica -1 (desconhecida).
         */
        fun fromScoutState(
            scout: ScoutState,
            currentSeasonYear: Int,
            quality: Int = ScoutQualityBands.centerQuality(scout.level),
            contractStartSeasonYear: Int = currentSeasonYear,
            hiredEpochDay: Long = -1L,
        ): StaffMember {
            require(contractStartSeasonYear <= scout.contractUntilSeasonYear) {
                "fromScoutState: início $contractStartSeasonYear depois do fim " +
                    "${scout.contractUntilSeasonYear}"
            }
            return StaffMember(
                id = scout.scoutId,
                clubId = scout.clubId,
                role = StaffRole.SCOUT,
                name = scout.name,
                quality = quality,
                specialty = scout.specialty.toStaffSpecialty(),
                weeklyWageEur = scout.weeklyWageEur,
                contractStartSeasonYear = contractStartSeasonYear,
                contractUntilSeasonYear = scout.contractUntilSeasonYear,
                hiredEpochDay = hiredEpochDay,
                scoutLevel = scout.level,
                regionCode = scout.regionCode,
            )
        }
    }
}

/**
 * Memória por clube que impede a CPU de trocar a comissão toda semana:
 * última revisão, última troca, trocas na temporada e última mudança por
 * papel. É estado persistido, não cache — save/load não zera o cooldown.
 */
data class StaffClubMemory(
    val clubId: ClubId,
    /** Última revisão de staff da CPU (epochDay); -1 = nunca. */
    val lastCpuReviewEpochDay: Long = -1L,
    /** Última troca (demissão/substituição) da CPU (epochDay); -1 = nunca. */
    val lastCpuChangeEpochDay: Long = -1L,
    /** Temporada do contador [cpuChangesInSeason]. */
    val cpuChangesSeasonYear: Int = 0,
    /** Substituições/demissões da CPU na temporada (preencher vaga não conta). */
    val cpuChangesInSeason: Int = 0,
    /** Última contratação/demissão/renovação por papel, qualquer ator. */
    val lastChangeEpochDayByRole: Map<StaffRole, Long> = emptyMap(),
) {
    init {
        require(lastCpuReviewEpochDay >= -1L) { "lastCpuReviewEpochDay inválido" }
        require(lastCpuChangeEpochDay >= -1L) { "lastCpuChangeEpochDay inválido" }
        require(cpuChangesSeasonYear == 0 || cpuChangesSeasonYear in 2000..2100) {
            "cpuChangesSeasonYear inválido: $cpuChangesSeasonYear"
        }
        require(cpuChangesInSeason >= 0) { "cpuChangesInSeason negativo" }
        require(lastChangeEpochDayByRole.values.all { it >= 0L }) {
            "lastChangeEpochDayByRole com epochDay negativo"
        }
    }
}

/**
 * Estado inteiro da comissão técnica no save: membros de todos os clubes,
 * sequência de IDs novos e memória da CPU por clube.
 *
 * Invariantes cobradas aqui (e portanto em todo decode de save): chave do
 * mapa == ID do membro; no máximo [StaffRole.maxPerClub] por papel e
 * clube; memória chaveada pelo próprio clube.
 */
data class StaffState(
    val members: Map<String, StaffMember> = emptyMap(),
    /** Sequência monotônica dos IDs gerados pelo motor; nunca reutiliza. */
    val nextStaffSequence: Long = 1L,
    /**
     * Sequência dos efeitos de ledger emitidos (luvas, indenização,
     * bônus de renovação): entra na chave sugerida de cada lançamento
     * para o ledger financeiro único nunca confundir dois eventos do
     * mesmo membro no mesmo dia.
     */
    val nextEffectSequence: Long = 1L,
    val clubMemory: Map<ClubId, StaffClubMemory> = emptyMap(),
) {
    init {
        require(nextStaffSequence >= 1L) { "StaffState.nextStaffSequence inválida" }
        require(nextEffectSequence >= 1L) { "StaffState.nextEffectSequence inválida" }
        membersCache.check(members, members.size) {
            for ((key, value) in members) {
                require(key == value.id) {
                    "StaffState.members chave $key != id ${value.id}"
                }
            }
            val byClubRole = members.values.groupBy { it.clubId to it.role }
            for ((clubRole, group) in byClubRole) {
                require(group.size <= clubRole.second.maxPerClub) {
                    "StaffState: clube ${clubRole.first.value} com ${group.size} " +
                        "em ${clubRole.second} (teto ${clubRole.second.maxPerClub})"
                }
            }
        }
        clubMemoryCache.check(clubMemory, clubMemory.size) {
            for ((key, value) in clubMemory) {
                require(key == value.clubId) {
                    "StaffState.clubMemory chave ${key.value} != clubId ${value.clubId.value}"
                }
            }
        }
    }

    private companion object {
        val membersCache = ValidationCache()
        val clubMemoryCache = ValidationCache()

        /**
         * Índice por clube de uma entrada, por identidade do mapa de
         * membros (mesma convenção/ressalva do ValidationCache). Sem
         * ele, cada leitura de qualidade de staff varria os ~1,3 mil
         * membros da comissão — era ~16% do tempo da simulação no
         * profile, via sincronização diária da gestão.
         */
        var indexedMembersMap: Map<String, StaffMember>? = null
        var indexedMembersSize: Int = -1
        var membersByClub: Map<ClubId, List<StaffMember>> = emptyMap()
    }

    /** Membros agrupados por clube, cada lista em ordem papel/ID. */
    private fun indexedByClub(): Map<ClubId, List<StaffMember>> {
        synchronized(Companion) {
            if (indexedMembersMap === members && indexedMembersSize == members.size) {
                return membersByClub
            }
            val grouped = members.values.groupBy { it.clubId }
                .mapValues { (_, clubMembers) ->
                    java.util.Collections.unmodifiableList(
                        clubMembers.sortedWith(
                            compareBy({ it.role.ordinal }, { it.id }),
                        ),
                    )
                }
            indexedMembersMap = members
            indexedMembersSize = members.size
            membersByClub = grouped
            return grouped
        }
    }

    /** Membros do clube em ordem estável: papel, depois ID. */
    fun membersOf(clubId: ClubId): List<StaffMember> =
        indexedByClub()[clubId] ?: emptyList()

    /** O membro de um papel de vaga única; `null` = vaga aberta. */
    fun memberInRole(clubId: ClubId, role: StaffRole): StaffMember? =
        membersOf(clubId).firstOrNull { it.role == role }

    /** Olheiros do clube, melhor qualidade primeiro (desempate por ID). */
    fun scoutsOf(clubId: ClubId): List<StaffMember> =
        membersOf(clubId)
            .filter { it.role.isScout }
            .sortedWith(compareByDescending<StaffMember> { it.quality }.thenBy { it.id })

    /** Clubes com alguma comissão registrada, em ordem de ID. */
    fun clubIds(): List<ClubId> =
        indexedByClub().keys.sortedBy { it.value }
}
